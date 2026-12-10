"""
Open source: follow Google Summer of Code organisations and keep up with their new issues.

- The organisation list comes from the public GSoC programme API (cached for a day).
- Each organisation's GitHub owner is read from its source-code link.
- New issues are found with GitHub's issue search (`org:<owner> is:issue is:open created:>=...`).
- A "how to start" brief for one issue is written on request from the issue and the repo's file list.
"""

import json
import logging
import re
import threading
import time
from datetime import UTC, datetime, timedelta
from pathlib import Path

import httpx
from pydantic import BaseModel, Field

from app.github import API, GitHubError, _check, _client

GSOC_API = "https://summerofcode.withgoogle.com/api/program/{year}/organizations/"
CACHE = Path(__file__).resolve().parent.parent / "cache" / "gsoc_orgs.json"
CACHE_HOURS = 24
FIRST_LOOK_DAYS = 7          # when following an org, show issues from the past week
PER_CHECK = 20
BEGINNER_LABELS = re.compile(r"good.?first|beginner|easy|starter|help.?wanted|gsoc", re.I)
log = logging.getLogger("trivio.opensource")

_lock = threading.Lock()
_orgs: list[dict] | None = None
_loaded_at = 0.0


class GSoCOrg(BaseModel):
    slug: str
    name: str
    tagline: str
    logo_url: str | None
    website_url: str | None
    tech_tags: list[str]
    topic_tags: list[str]
    owner: str | None          # GitHub organisation/user, None if the code isn't on GitHub
    ideas_link: str | None
    year: int


def github_owner(source_code: str | None) -> str | None:
    m = re.match(r"https?://(?:www\.)?github\.com/([A-Za-z0-9-]+)", source_code or "")
    return m.group(1) if m else None


def _fetch_orgs() -> list[dict]:
    year = datetime.now(UTC).year
    with httpx.Client(timeout=20, headers={"User-Agent": "trivio-app"}) as c:
        for y in (year, year - 1):
            r = c.get(GSOC_API.format(year=y))
            if r.status_code == 200 and r.json():
                return [
                    GSoCOrg(slug=o["slug"], name=o["name"], tagline=o.get("tagline") or "",
                            logo_url=o.get("logo_url"), website_url=o.get("website_url"),
                            tech_tags=o.get("tech_tags") or [], topic_tags=o.get("topic_tags") or [],
                            owner=github_owner(o.get("source_code")), ideas_link=o.get("ideas_link"), year=y,
                            ).model_dump()
                    for o in r.json()
                ]
    raise GitHubError("Couldn't load the Google Summer of Code organisations right now.")


def orgs() -> list[GSoCOrg]:
    """All GSoC organisations of the latest programme (memory + disk cache, refreshed daily)."""
    global _orgs, _loaded_at
    with _lock:
        fresh = _orgs is not None and time.time() - _loaded_at < CACHE_HOURS * 3600
        if not fresh:
            if CACHE.exists() and time.time() - CACHE.stat().st_mtime < CACHE_HOURS * 3600:
                _orgs = json.loads(CACHE.read_text(encoding="utf-8"))
            else:
                try:
                    _orgs = _fetch_orgs()
                    CACHE.parent.mkdir(parents=True, exist_ok=True)
                    CACHE.write_text(json.dumps(_orgs), encoding="utf-8")
                except Exception:
                    if not CACHE.exists():
                        raise
                    log.warning("GSoC refresh failed; using the cached list")
                    _orgs = json.loads(CACHE.read_text(encoding="utf-8"))
            _loaded_at = time.time()
        return [GSoCOrg.model_validate(o) for o in _orgs]


def find(slug: str) -> GSoCOrg | None:
    return next((o for o in orgs() if o.slug == slug), None)


def search(query: str | None) -> list[GSoCOrg]:
    all_orgs = orgs()
    q = (query or "").strip().lower()
    if not q:
        return sorted(all_orgs, key=lambda o: o.name.lower())

    def score(o: GSoCOrg) -> int:
        tags = [t.lower() for t in o.tech_tags + o.topic_tags]
        return (3 * (q in o.name.lower())) + (2 * any(q == t for t in tags)) + any(q in t for t in tags) + (q in o.tagline.lower())

    return sorted((o for o in all_orgs if score(o) > 0), key=lambda o: (-score(o), o.name.lower()))


class Issue(BaseModel):
    github_id: int
    repo: str
    number: int
    title: str
    url: str
    labels: list[str]
    opened_at: datetime


def new_issues(owner: str, since: datetime, client: httpx.Client | None = None) -> list[Issue]:
    """Open issues created in the owner's repositories since [since], newest first."""
    own = client is None
    client = client or _client()
    try:
        stamp = since.astimezone(UTC).strftime("%Y-%m-%dT%H:%M:%SZ")
        for qualifier in ("org", "user"):           # GSoC "organisations" are sometimes personal accounts
            r = client.get(f"{API}/search/issues", params={
                "q": f"{qualifier}:{owner} is:issue is:open created:>={stamp}",
                "sort": "created", "order": "desc", "per_page": PER_CHECK,
            })
            if r.status_code == 422 and qualifier == "org":
                continue
            _check(r, f"organisation '{owner}'")
            items = r.json().get("items", [])
            return [
                Issue(github_id=i["id"], repo=i["repository_url"].split("/repos/", 1)[1], number=i["number"],
                      title=i["title"], url=i["html_url"], labels=[lb["name"] for lb in i.get("labels", [])],
                      opened_at=datetime.fromisoformat(i["created_at"].replace("Z", "+00:00")))
                for i in items
            ]
        return []
    finally:
        if own:
            client.close()


def is_beginner_friendly(labels: list[str]) -> bool:
    return any(BEGINNER_LABELS.search(lb) for lb in labels)


def first_look_since() -> datetime:
    return datetime.now(UTC) - timedelta(days=FIRST_LOOK_DAYS)


class IssueBrief(BaseModel):
    summary: str = Field(description="What the issue asks for, in 1-2 plain sentences")
    difficulty: str = Field(description="'Beginner friendly', 'Intermediate' or 'Advanced', judged from the issue")
    skills: list[str] = Field(description="2-5 skills or technologies needed (short labels)")
    where_to_look: list[str] = Field(description="2-5 file or folder paths from the file list most likely involved")
    steps: list[str] = Field(description="3-5 concrete first steps to work on it (reproduce, read, change, test)")
    comment: str = Field(description="A short, polite first comment the user could post on the issue to ask "
                                     "to work on it or ask a clarifying question (2-3 sentences, no flattery)")


BRIEF_SYSTEM = """You help a student contributor get started on an open-source issue (for example before
Google Summer of Code). Be concrete and honest; only name paths that appear in the file list. If the issue
is unclear, say what to ask the maintainers."""


def write_brief(repo: str, number: int) -> IssueBrief:
    from app.llm import get_llm

    with _client() as c:
        r = c.get(f"{API}/repos/{repo}/issues/{number}")
        _check(r, f"issue {repo}#{number}")
        issue = r.json()
        tree = c.get(f"{API}/repos/{repo}/git/trees/HEAD", params={"recursive": "1"})
        paths = [t["path"] for t in tree.json().get("tree", []) if t.get("type") == "blob"][:500] \
            if tree.status_code == 200 else []
    prompt = (
        f"Repository: {repo}\nIssue #{number}: {issue.get('title')}\n"
        f"Labels: {', '.join(lb['name'] for lb in issue.get('labels', [])) or '-'}\n\n"
        f"{(issue.get('body') or '(no description)')[:6000]}\n\nFiles:\n" + "\n".join(paths)
    )
    llm = get_llm()
    b = llm.structured(prompt, IssueBrief, system=BRIEF_SYSTEM, model=llm.live_model, effort=llm.live_effort,
                       max_tokens=1500)
    known = set(paths)
    b.where_to_look = [p for p in b.where_to_look if not known or p.rstrip("/") in known
                       or any(k.startswith(p.rstrip("/") + "/") for k in known)]
    return b
