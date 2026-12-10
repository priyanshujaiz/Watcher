"""
Daily codebase-exploration quests.

Each day the user gets one quest in one of their own GitHub repositories, e.g. "Trace what happens
when a resume is uploaded, from the API to the database". They explore the code (on GitHub or
locally) and explain the implementation in their own words. Trivio grades the explanation against
a reference written from the real code.

Making a quest:
  1. pick a repo (the one used least so far) and read its file tree (1 GitHub API call)
  2. the fast model picks a theme not used before and the 3-6 files that answer it
  3. those files are read from raw.githubusercontent.com (not rate-limited)
  4. the main model writes the task and a reference answer grounded in those files
"""

import re
from typing import Literal

import httpx
from pydantic import BaseModel, Field

from app.github import API, RAW, SKIP_DIRS, GitHubError, RepoProfile, _check, _client

MAX_TREE = 400            # paths shown to the planner
MAX_FILES = 6
FILE_CHARS = 7_000

THEMES = {
    "trace_request": "Trace one request or user action end to end: entry point, validation, business logic, storage, response",
    "find_feature": "Find where a specific feature lives (e.g. authentication, scoring, file upload) and explain how it works",
    "error_handling": "Find how errors and failures are handled along one path and what the user sees",
    "background_work": "Explain how background or async work (jobs, queues, workers, streams, schedulers) is processed",
    "data_model": "Explain the main data model: where it is defined, how it is stored, how it changes over time",
    "risk": "Find a potential bug, race condition, security or performance risk and explain why it matters",
    "config": "Explain how configuration, secrets and environment differences are handled",
}


class QuestPlan(BaseModel):
    theme: Literal[tuple(THEMES)] = Field(description="Which kind of quest")  # type: ignore[valid-type]
    focus: str = Field(description="The specific flow, feature or risk in this repo, in a few words")
    files: list[str] = Field(description=f"3-{MAX_FILES} paths from the file list that together answer the quest")


class FlowStep(BaseModel):
    file: str = Field(description="Path of the file this step happens in")
    what: str = Field(description="What happens here, one sentence, naming the function/class")


class QuestSpec(BaseModel):
    title: str = Field(description="Short quest title, max 6 words, e.g. 'Trace a resume upload'")
    task: str = Field(description="ONE focused goal in 1-2 sentences (max 40 words), speaking to the user as "
                                  "'you', e.g. 'Trace what happens from the moment a chat request arrives until "
                                  "the first event is streamed back.' Answerable in 4-6 sentences. Do not reveal "
                                  "the answer, name the files, or mention excerpts")
    difficulty: Literal["easy", "medium", "hard"]
    start_hint: str = Field(description="One sentence nudge on where to start looking (a folder or entry "
                                        "point), without giving the answer away")
    key_points: list[str] = Field(description="3-5 short points (max 15 words each) a complete explanation covers")
    steps: list[FlowStep] = Field(description="The reference walkthrough, 3-6 steps in order, grounded in the code")
    summary: str = Field(description="The reference answer in 2-3 sentences")


class QuestGrade(BaseModel):
    score: int = Field(description="0-100 against the key points; vague or wrong explanations score low")
    verdict: str = Field(description="One short line, e.g. 'Solid trace, missed the retry path'")
    got_right: list[str] = Field(description="0-3 things the explanation got right, max 15 words each")
    missed: list[str] = Field(description="0-3 key points missing or wrong, max 18 words each")
    feedback: str = Field(description="1-2 sentences: the single most useful thing to look at next")


PLAN_SYSTEM = """You design codebase-exploration exercises for a developer, in their OWN repository.
From the repository summary and its file list, pick ONE theme (avoid the themes and focuses already used)
and the files that together answer it. Only use paths that appear in the file list."""

SPEC_SYSTEM = """You write one codebase-exploration quest for a developer in their own repository, and the
reference answer. Use ONLY what the code excerpts show: name real files, functions and classes from them.
The task must be answerable by reading the repository. Do not reveal the answer in the task or the hint.
Keep it to one focused goal a developer can finish in 10-15 minutes."""

GRADE_SYSTEM = """You grade a developer's explanation of part of their own codebase against a reference answer
written from the real code. Be fair and specific: credit correct ideas even if worded differently; penalise
claims that contradict the code. Speak to the developer as "you". Keep every item short and concrete."""


def repo_full_name(url: str) -> str:
    m = re.search(r"github\.com/([^/]+/[^/#?]+)", url)
    if not m:
        raise GitHubError("This repository isn't on GitHub.")
    return m.group(1).removesuffix(".git")


def _tree(client: httpx.Client, full: str) -> list[str]:
    r = client.get(f"{API}/repos/{full}/git/trees/HEAD", params={"recursive": "1"})
    _check(r, f"repository '{full}'")
    return [t["path"] for t in r.json().get("tree", []) if t.get("type") == "blob" and not SKIP_DIRS.search(t["path"])]


def _read(client: httpx.Client, full: str, paths: list[str]) -> str:
    parts = []
    for p in paths[:MAX_FILES]:
        f = client.get(f"{RAW}/{full}/HEAD/{p}")
        if f.status_code == 200 and f.text.strip():
            text = f.text if len(f.text) <= FILE_CHARS else f.text[:FILE_CHARS] + "\n… (truncated)"
            parts.append(f"--- {p} ---\n{text}")
    return "\n\n".join(parts)


def pick_repo(repos: list[RepoProfile], used: dict[str, int]) -> RepoProfile:
    """The repository with the fewest quests so far (ties: the order GitHub analysis ranked them)."""
    return min(repos, key=lambda r: used.get(repo_full_name(r.url), 0))


def make_quest(repo: RepoProfile, past: list[str]) -> tuple[str, QuestSpec, str]:
    """Returns (owner/name, quest, code excerpts). past = earlier quest titles/focuses in any repo."""
    from app.llm import get_llm

    llm = get_llm()
    full = repo_full_name(repo.url)
    with _client() as client:
        paths = _tree(client, full)
        if not paths:
            raise GitHubError(f"{full} has no readable files.")
        plan = llm.structured(
            f"Repository {full}: {repo.summary}\nArchitecture: {repo.architecture}\nStack: {', '.join(repo.stack)}\n"
            f"Already used (avoid): {'; '.join(past[-12:]) or 'none'}\n\nFiles:\n" + "\n".join(paths[:MAX_TREE]),
            QuestPlan, system=PLAN_SYSTEM, model=llm.live_model, effort=llm.live_effort, max_tokens=800,
        )
        chosen = [p for p in plan.files if p in set(paths)] or paths[:3]
        context = _read(client, full, chosen)
    if not context:
        raise GitHubError(f"Couldn't read the files of {full}.")
    spec = llm.structured(
        f"Repository {full}: {repo.summary}\nQuest theme: {THEMES[plan.theme]}\nFocus: {plan.focus}\n\n"
        f"Code excerpts:\n{context}",
        QuestSpec, system=SPEC_SYSTEM, effort="low", max_tokens=4000,
    )
    spec.steps = [s for s in spec.steps if s.file in chosen] or spec.steps
    return full, spec, context


def grade(spec: dict, context: str, answer: str) -> QuestGrade:
    from app.llm import get_llm

    q = QuestSpec.model_validate(spec)
    walkthrough = "\n".join(f"{i}. {s.file}: {s.what}" for i, s in enumerate(q.steps, 1))
    prompt = (
        f"Quest: {q.title}\n{q.task}\n\nKey points: {'; '.join(q.key_points)}\n"
        f"Reference answer: {q.summary}\nReference walkthrough:\n{walkthrough}\n\n"
        f"Code excerpts (for checking claims):\n{context[:20_000]}\n\n"
        f"The developer's explanation:\n{answer.strip()}"
    )
    g = get_llm().structured(prompt, QuestGrade, system=GRADE_SYSTEM, effort="low", max_tokens=2000)
    g.score = max(0, min(100, g.score))
    return g


def streaks(days_done: set, today) -> tuple[int, int]:
    """(current streak, best streak) from the set of days with a completed quest. A streak survives
    until the end of the next day, so today not being done yet doesn't break it."""
    from datetime import timedelta

    current = 0
    d = today if today in days_done else today - timedelta(days=1)
    while d in days_done:
        current += 1
        d -= timedelta(days=1)
    best = run = 0
    prev = None
    for day in sorted(days_done):
        run = run + 1 if prev is not None and day - prev == timedelta(days=1) else 1
        best = max(best, run)
        prev = day
    return current, best
