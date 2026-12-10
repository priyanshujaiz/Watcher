"""
GitHub analysis without sign-in: reads a user's public repositories and turns each one into a
short "project profile" an interviewer can use (what it does, stack, architecture, what to probe).

API budget: unauthenticated GitHub allows 60 requests/hour per IP. We use ~3 API calls per repo
(readme, languages, tree) + 1 for the repo list; file contents come from raw.githubusercontent.com,
which doesn't count. Set GITHUB_TOKEN in backend/.env to raise the limit to 5,000/hour.
"""

import re
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime

import httpx
from pydantic import BaseModel, Field

from app.config import get_settings

API = "https://api.github.com"
RAW = "https://raw.githubusercontent.com"
MAX_REPOS = 6
README_CHARS = 6_000
FILE_CHARS = 3_500
MAX_TREE_PATHS = 150

MANIFESTS = (
    "package.json", "requirements.txt", "pyproject.toml", "build.gradle.kts", "app/build.gradle.kts",
    "build.gradle", "go.mod", "Cargo.toml", "pom.xml", "docker-compose.yml",
)
ENTRY_HINTS = re.compile(
    r"(^|/)(main|app|server|index|api|routes?|MainActivity|App|manage|worker|engine|service)\.(py|ts|tsx|js|kt|go|rs|java)$",
    re.IGNORECASE,
)
SKIP_DIRS = re.compile(r"(^|/)(node_modules|dist|build|vendor|\.venv|venv|__pycache__|\.git|test|tests)/")


class GitHubError(RuntimeError):
    """User-facing message."""


class RepoProfile(BaseModel):
    name: str
    url: str
    summary: str = Field(description="One or two sentences: what the project does and for whom")
    stack: list[str] = Field(description="Main languages, frameworks, databases and services")
    architecture: str = Field(description="How it is structured: main components and how data flows, 2-3 sentences")
    notable_decisions: list[str] = Field(description="Interesting technical choices visible in the code or README")
    interview_angles: list[str] = Field(
        description="Specific things an interviewer should probe: trade-offs, weak spots, scaling, testing, edge cases"
    )


class _RepoAnalysis(BaseModel):
    """What the model fills in; name and url are added from GitHub data."""
    summary: str
    stack: list[str]
    architecture: str
    notable_decisions: list[str]
    interview_angles: list[str]


SYSTEM_PROMPT = """You are a senior engineer preparing to interview the author of a GitHub repository.
From the repository data, describe the project accurately and concisely. Use only what the data shows;
if something is unclear, say less rather than guess. interview_angles must be specific to this code
(name files, components or choices), 3-5 items."""


def _client() -> httpx.Client:
    headers = {"Accept": "application/vnd.github+json", "User-Agent": "trivio-app"}
    token = get_settings().github_token
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return httpx.Client(headers=headers, timeout=20.0, follow_redirects=True)


def _check(r: httpx.Response, what: str) -> None:
    if r.status_code == 404:
        raise GitHubError(f"GitHub {what} not found.")
    if r.status_code in (403, 429):
        raise GitHubError("GitHub's hourly limit was reached. Try again later, or set GITHUB_TOKEN on the server.")
    r.raise_for_status()


def list_repos(client: httpx.Client, username: str) -> list[dict]:
    r = client.get(f"{API}/users/{username}/repos", params={"per_page": 100, "sort": "pushed"})
    _check(r, f"user '{username}'")
    return r.json()


def user_exists(username: str) -> bool:
    with _client() as c:
        r = c.get(f"{API}/users/{username}")
        if r.status_code == 404:
            return False
        _check(r, "user")
        return True


def _norm(s: str) -> str:
    return re.sub(r"[^a-z0-9]", "", s.lower())


def pick_repos(repos: list[dict], resume_project_names: list[str]) -> list[dict]:
    """Own (non-fork, non-archived, non-empty) repos; resume projects first, then most recently pushed."""
    wanted = [_norm(n.split("--")[0]) for n in resume_project_names if n.strip()]

    def score(repo: dict) -> tuple:
        name = _norm(repo["name"])
        on_resume = any(w and (w in name or name in w) for w in wanted)
        return (on_resume, repo.get("pushed_at") or "")

    own = [r for r in repos if not r["fork"] and not r.get("archived") and r.get("size", 0) > 0]
    return sorted(own, key=score, reverse=True)[:MAX_REPOS]


def _repo_context(client: httpx.Client, repo: dict) -> str:
    full, branch = repo["full_name"], repo.get("default_branch") or "main"
    parts = [f"Repository: {full}", f"Description: {repo.get('description') or '-'}",
             f"Primary language: {repo.get('language') or '-'}", f"Topics: {', '.join(repo.get('topics') or []) or '-'}"]

    langs = client.get(f"{API}/repos/{full}/languages")
    if langs.status_code == 200:
        parts.append("Languages (bytes): " + ", ".join(f"{k} {v}" for k, v in langs.json().items()))

    readme = client.get(f"{API}/repos/{full}/readme", headers={"Accept": "application/vnd.github.raw+json"})
    if readme.status_code == 200:
        parts.append("README:\n" + readme.text[:README_CHARS])

    tree = client.get(f"{API}/repos/{full}/git/trees/{branch}", params={"recursive": "1"})
    paths: list[str] = []
    if tree.status_code == 200:
        paths = [t["path"] for t in tree.json().get("tree", []) if t.get("type") == "blob" and not SKIP_DIRS.search(t["path"])]
        parts.append("Files:\n" + "\n".join(paths[:MAX_TREE_PATHS]))

    # Raw file contents (not rate-limited): one manifest + up to 3 likely entry points.
    chosen = [p for p in MANIFESTS if p in paths][:1]
    chosen += sorted((p for p in paths if ENTRY_HINTS.search(p)), key=lambda p: p.count("/"))[:3]
    for path in chosen:
        f = client.get(f"{RAW}/{full}/{branch}/{path}")
        if f.status_code == 200:
            parts.append(f"--- {path} ---\n{f.text[:FILE_CHARS]}")
    return "\n\n".join(parts)


def analyse_repo(client: httpx.Client, repo: dict) -> RepoProfile:
    from app.llm import get_llm

    llm = get_llm()
    context = _repo_context(client, repo)
    a = llm.structured(context, _RepoAnalysis, system=SYSTEM_PROMPT, model=llm.live_model, effort=llm.live_effort,
                       max_tokens=3000)
    return RepoProfile(name=repo["name"], url=repo["html_url"], **a.model_dump())


def analyse_user(username: str, resume_project_names: list[str]) -> list[RepoProfile]:
    with _client() as client:
        repos = pick_repos(list_repos(client, username), resume_project_names)
        if not repos:
            raise GitHubError("No public repositories of your own were found on this account.")
        # Repos are independent: analyse them in parallel.
        with ThreadPoolExecutor(max_workers=len(repos)) as pool:
            results = list(pool.map(lambda r: _safe_analyse(client, r), repos))
    profiles = [p for p in results if p is not None]
    if not profiles:
        raise GitHubError("Couldn't analyse any repository. Try again in a minute.")
    return profiles


def _safe_analyse(client: httpx.Client, repo: dict) -> RepoProfile | None:
    try:
        return analyse_repo(client, repo)
    except Exception:
        import logging

        logging.getLogger("trivio.github").exception("Analysing %s failed", repo.get("full_name"))
        return None


def parse_pushed(repo: dict) -> datetime | None:
    v = repo.get("pushed_at")
    return datetime.fromisoformat(v.replace("Z", "+00:00")) if v else None
