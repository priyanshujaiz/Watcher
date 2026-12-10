"""
Interview engine.

A plan of main questions comes from the question bank (no LLM wait to start). Questions the
candidate was already asked are skipped until the bank runs out, so repeat interviews differ.
After each answer the fast model decides: ask one follow-up on the same question, or move on, and
writes a short spoken reaction. How readily it follows up depends on the question's difficulty.
Hard limits: MAX_QUESTIONS interviewer questions in total (follow-ups included) and
MAX_FOLLOW_UPS per main question, so a topic gets at most two questions.
"""

import random
from typing import Literal

from pydantic import BaseModel, Field

from app.question_bank import BankQuestion

MAIN_QUESTIONS = 5
MAX_QUESTIONS = 10          # problem statement: at most 10 questions in one interview
MAX_FOLLOW_UPS = 1          # main question + one follow-up per topic

# When a follow-up is worth asking, by the main question's difficulty.
FOLLOW_UP_BAR = {
    "easy": "Only follow up if the answer missed the core idea or was too vague to judge. "
            "A reasonable answer moves on.",
    "medium": "Follow up if the answer skipped one of the key points or stayed generic.",
    "hard": "Follow up on the most important gap or trade-off, unless the answer was already thorough.",
}

PERSONAS = {
    "senior": {
        "title": "Senior Engineer",
        "intro": "senior engineer interviewer",
        "voice": "ash",
        "style": "You are a senior software engineer. Direct and curious. You push on trade-offs and ask 'why' "
                 "until the answer is concrete. You follow up when an answer is vague or skips a key point.",
        "tts": "A calm, confident senior engineer interviewing a candidate. Natural pace, warm but serious.",
    },
    "hr": {
        "title": "HR Interviewer",
        "intro": "HR interviewer",
        "voice": "coral",
        "style": "You are a friendly HR interviewer. You care about the candidate's story, teamwork and "
                 "motivation. You follow up to get a concrete example (situation, action, result).",
        "tts": "A warm, encouraging HR interviewer. Friendly, upbeat and clear.",
    },
    "intern": {
        "title": "Internship Interviewer",
        "intro": "internship interviewer",
        "voice": "sage",
        "style": "You interview internship candidates. Patient and supportive; you check fundamentals and how "
                 "they think. If they are stuck, your follow-up gives a small hint.",
        "tts": "A patient, supportive interviewer speaking to a student. Gentle and clear.",
    },
}

CATEGORY_LABELS = {
    "projects": "your projects", "dsa": "data structures and algorithms", "system_design": "system design",
    "architecture": "software architecture", "behavioral": "your experience and how you work with people",
}


def persona(pid: str) -> dict:
    return PERSONAS.get(pid, PERSONAS["senior"])


DIFFICULTY_ORDER = {"easy": 0, "medium": 1, "hard": 2}


def make_plan(bank_questions: list[dict], asked_before: dict[str, int] | None = None,
              rng: random.Random | None = None) -> list[dict]:
    """
    Up to MAIN_QUESTIONS questions, easier first, mixing difficulties.

    asked_before maps question text -> how many past interviews asked it. Fresh questions are used
    first; once the bank is used up, the least-asked ones come back. Ties are broken randomly, so
    two interviews in the same category don't start the same way.
    """
    rng = rng or random.Random()
    asked_before = asked_before or {}
    qs = [BankQuestion.model_validate(q) for q in bank_questions]
    rng.shuffle(qs)
    qs.sort(key=lambda q: asked_before.get(q.question, 0))   # stable: shuffled within each usage count

    # Fill a difficulty mix (about 2 easy, 2 medium, 1 hard), then top up from whatever is left.
    want = {"easy": 2, "medium": 2, "hard": 1}
    picked: list[BankQuestion] = []
    for q in qs:
        if want.get(q.difficulty, 0) > 0 and len(picked) < MAIN_QUESTIONS:
            picked.append(q)
            want[q.difficulty] -= 1
    for q in qs:
        if len(picked) >= MAIN_QUESTIONS:
            break
        if q not in picked:
            picked.append(q)
    picked.sort(key=lambda q: DIFFICULTY_ORDER.get(q.difficulty, 1))
    return [q.model_dump() for q in picked]


def opening_line(first_name: str | None, pid: str, category: str, first_question: str, total: int) -> str:
    who = persona(pid)["intro"]
    hello = f"Hi {first_name}!" if first_name else "Hi!"
    return (f"{hello} I'm your {who} today. We'll go through {total} questions on "
            f"{CATEGORY_LABELS.get(category, category)}. Take your time and think out loud. "
            f"Let's start. {first_question}")


def closing_line(first_name: str | None) -> str:
    name = f", {first_name}" if first_name else ""
    return f"That's all the questions I had{name}. Thank you, that was a good conversation. Your report will be ready in a moment."


class TurnDecision(BaseModel):
    decision: Literal["follow_up", "next"] = Field(
        description="follow_up: the answer is vague, incomplete or invites a deeper probe. next: move on."
    )
    reaction: str = Field(
        description="One short, natural spoken reaction to the answer (max 15 words). Neutral: do not say "
                    "whether it was right or wrong, do not teach, do not repeat the question."
    )
    follow_up: str | None = Field(
        description="If decision is follow_up: exactly ONE short question that asks ONE thing (max 25 words, "
                    "a single question mark, no 'and also', no list of options), else null."
    )


DECISION_SYSTEM = """You are conducting a live spoken mock interview. {style}
Speak like a real person in conversation: short sentences, no lists, no markdown.
Decide what to do after the candidate's latest answer to the current question.
A follow-up asks exactly one thing. Never bundle two or three questions together.
If the candidate says they don't know or don't want to answer, move on."""


def decide(pid: str, question: dict, exchange: list[dict], follow_ups_left: int) -> TurnDecision:
    """exchange = this question's turns so far (question, answers, follow-ups)."""
    from app.llm import get_llm

    q = BankQuestion.model_validate(question)
    convo = "\n".join(f"{'Interviewer' if t['role'] == 'interviewer' else 'Candidate'}: {t['text']}" for t in exchange)
    prompt = (
        f"Current question: {q.question}\n"
        f"A strong answer covers: {'; '.join(q.expected_points)}\n"
        f"Possible follow-ups: {'; '.join(q.follow_ups)}\n"
        f"Difficulty: {q.difficulty}. When to follow up: {FOLLOW_UP_BAR.get(q.difficulty, FOLLOW_UP_BAR['medium'])}\n"
        f"Follow-ups you may still ask on this question: {follow_ups_left}"
        f"{' (you must choose next)' if follow_ups_left == 0 else ''}\n\n"
        f"Conversation on this question:\n{convo}"
    )
    llm = get_llm()
    d = llm.structured(prompt, TurnDecision, system=DECISION_SYSTEM.format(style=persona(pid)["style"]),
                       model=llm.live_model, effort=llm.live_effort, max_tokens=600)
    if follow_ups_left <= 0 or not d.follow_up:
        d.decision = "next"
    else:
        d.follow_up = single_question(d.follow_up)
    return d


def single_question(text: str) -> str:
    """Keeps any lead-in sentence and only the first question, so one turn never asks two things."""
    import re

    sentences = re.split(r"(?<=[.?!])\s+", text.strip())
    kept: list[str] = []
    for s in sentences:
        kept.append(s)
        if s.endswith("?"):
            break
    return " ".join(kept)
