"""
Question bank: interview questions prepared in the background from the resume (+ GitHub),
so the live interview only has to pick the next question and write short follow-ups.

One bank per user, split by category. Categories are generated in parallel and saved as each
finishes, so the first ones are usable within seconds.
"""

from typing import Literal

from pydantic import BaseModel, Field

from app.github import RepoProfile
from app.resume import ResumeProfile

CATEGORIES = ("projects", "dsa", "system_design", "architecture", "behavioral", "what_if")
QUESTIONS_PER_CATEGORY = 10


class BankQuestion(BaseModel):
    question: str = Field(description="The question exactly as the interviewer would say it out loud")
    topic: str = Field(description="Short topic tag, e.g. 'Caching', 'Graphs', 'Kafka consumers'")
    difficulty: Literal["easy", "medium", "hard"]
    source: str = Field(description="What it is based on, e.g. 'ImpactIQ', 'NexGrow internship', 'General'")
    expected_points: list[str] = Field(description="3-5 key points a strong answer covers")
    follow_ups: list[str] = Field(description="2 follow-up questions that dig deeper, each asking one thing")


class CategoryQuestions(BaseModel):
    questions: list[BankQuestion]


BRIEFS = {
    "projects": (
        "Project deep-dive questions about the candidate's own projects and internship. Ask why they made "
        "specific choices, how components work, what broke, how they measured results, and what they'd change. "
        "Use the GitHub interview angles where available. Cover every major project."
    ),
    "dsa": (
        "Data structures and algorithms questions pitched at the candidate's level (consider competitive "
        "programming ratings). Mix classic problems with problems framed in the context of their projects. "
        "Questions must be answerable verbally: ask for the approach, not full code. Complexity and edge "
        "cases belong in follow_ups, not in the question itself."
    ),
    "system_design": (
        "System design questions. Half should scale up or extend the candidate's own projects (e.g. 'take "
        "<project> to 1M users'), half classic designs relevant to their stack. Ask for components, data flow, "
        "storage, scaling and trade-offs, one aspect per question (the rest go in follow_ups)."
    ),
    "architecture": (
        "Software architecture questions: patterns, module boundaries, API design, concurrency, testing, "
        "reliability. Ground them in the actual architecture and code of their projects."
    ),
    "behavioral": (
        "Behavioral / HR questions grounded in the candidate's real experience, roles and achievements: "
        "teamwork, ownership, conflict, failure, learning, motivation. Suitable for the STAR method."
    ),
    "what_if": (
        "What-if incident scenarios on the candidate's OWN projects, like an on-call drill. Each question sets up "
        "one concrete situation hitting a named project and a component it really uses (from its stack): the "
        "database goes down, traffic jumps 100x, the cache loses all its data, a third-party API (e.g. an LLM "
        "provider) times out, a queue backs up, a bad deploy ships, a disk fills, a dependency gets slow. "
        "Ask ONE thing: what happens to users / what they would do first. Easy = one component fails in a simple "
        "flow; medium = a failure under load or with data at risk; hard = cascading or combined failures with "
        "trade-offs. expected_points cover impact (blast radius), detection (metrics, alerts, logs), immediate "
        "mitigation, and prevention. follow_ups escalate the incident (e.g. 'Your fix worked, but now ...')."
    ),
}

SYSTEM_PROMPT = """You are an experienced technical interviewer preparing a question bank for one candidate.
Every question must be specific to this candidate where the category allows it: name their projects,
technologies and decisions. Never invent facts about the candidate. Order questions from easier to harder.
Write questions the way they would be spoken in an interview: clear and under 35 words.
Each question asks exactly ONE thing and has a single question mark. Never chain parts like
"how would you X, and what are the costs and edge cases?" or offer a list of options to pick from:
put those extra parts in follow_ups (one thing each) and expected_points instead.
Mix difficulties: about 4 easy, 4 medium and 2 hard."""


def candidate_context(resume: ResumeProfile | None, repos: list[RepoProfile]) -> str:
    lines: list[str] = []
    if resume:
        lines += [
            f"Candidate: {resume.name}. {resume.headline}. Target role: {resume.target_role}.",
            f"Summary: {resume.summary}",
            "Skills: " + ", ".join(s.name for s in resume.skills),
        ]
        for p in resume.projects:
            lines.append(f"Project {p.name} ({', '.join(p.tech)}): {p.summary} Highlights: {'; '.join(p.highlights)}")
        for e in resume.experience:
            lines.append(f"Experience: {e.role} at {e.organization} ({e.period or '-'}): {'; '.join(e.highlights)}")
        for ed in resume.education:
            lines.append(f"Education: {ed.degree}, {ed.institution} {ed.year or ''} {ed.score or ''}".strip())
        if resume.achievements:
            lines.append("Achievements: " + "; ".join(resume.achievements))
    for r in repos:
        lines.append(
            f"GitHub repo {r.name}: {r.summary} Stack: {', '.join(r.stack)}. Architecture: {r.architecture} "
            f"Notable decisions: {'; '.join(r.notable_decisions)}. Interview angles: {'; '.join(r.interview_angles)}"
        )
    return "\n".join(lines)


def generate_category(category: str, context: str) -> list[BankQuestion]:
    from app.llm import get_llm

    prompt = (
        f"Category: {category}\nBrief: {BRIEFS[category]}\n"
        f"Write exactly {QUESTIONS_PER_CATEGORY} questions.\n\nCandidate data:\n{context}"
    )
    result = get_llm().structured(prompt, CategoryQuestions, system=SYSTEM_PROMPT, effort="low", max_tokens=8000)
    return result.questions[:QUESTIONS_PER_CATEGORY]
