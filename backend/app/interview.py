"""
Interview engine.

A plan of main questions comes from the question bank (no LLM wait to start). After each answer
the fast model decides: ask a follow-up on the same question, or move on, and writes a short
spoken reaction. Hard limits: MAX_QUESTIONS interviewer questions in total (follow-ups included)
and MAX_FOLLOW_UPS per main question.
"""

from typing import Literal

from pydantic import BaseModel, Field

from app.question_bank import BankQuestion

MAIN_QUESTIONS = 5
MAX_QUESTIONS = 10          # problem statement: at most 10 questions in one interview
MAX_FOLLOW_UPS = 2

PERSONAS = {
    "senior": {
        "title": "Senior Engineer",
        "voice": "ash",
        "style": "You are a senior software engineer. Direct and curious. You push on trade-offs and ask 'why' "
                 "until the answer is concrete. You follow up when an answer is vague or skips a key point.",
        "tts": "A calm, confident senior engineer interviewing a candidate. Natural pace, warm but serious.",
    },
    "hr": {
        "title": "HR Interviewer",
        "voice": "coral",
        "style": "You are a friendly HR interviewer. You care about the candidate's story, teamwork and "
                 "motivation. You follow up to get a concrete example (situation, action, result).",
        "tts": "A warm, encouraging HR interviewer. Friendly, upbeat and clear.",
    },
    "intern": {
        "title": "Internship Interviewer",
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


def make_plan(bank_questions: list[dict]) -> list[dict]:
    """Up to MAIN_QUESTIONS questions spread across the bank, easier first."""
    qs = [BankQuestion.model_validate(q) for q in bank_questions]
    order = {"easy": 0, "medium": 1, "hard": 2}
    qs.sort(key=lambda q: order.get(q.difficulty, 1))
    if len(qs) > MAIN_QUESTIONS:
        step = len(qs) / MAIN_QUESTIONS
        qs = [qs[int(i * step)] for i in range(MAIN_QUESTIONS)]
    return [q.model_dump() for q in qs]


def opening_line(first_name: str | None, pid: str, category: str, first_question: str, total: int) -> str:
    who = persona(pid)["title"]
    hello = f"Hi {first_name}!" if first_name else "Hi!"
    return (f"{hello} I'm your {who.lower()} interviewer today. We'll go through {total} questions on "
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
        description="If decision is follow_up: one specific follow-up question (max 35 words), else null."
    )


DECISION_SYSTEM = """You are conducting a live spoken mock interview. {style}
Speak like a real person in conversation: short sentences, no lists, no markdown.
Decide what to do after the candidate's latest answer to the current question."""


def decide(pid: str, question: dict, exchange: list[dict], follow_ups_left: int) -> TurnDecision:
    """exchange = this question's turns so far (question, answers, follow-ups)."""
    from app.llm import get_llm

    q = BankQuestion.model_validate(question)
    convo = "\n".join(f"{'Interviewer' if t['role'] == 'interviewer' else 'Candidate'}: {t['text']}" for t in exchange)
    prompt = (
        f"Current question: {q.question}\n"
        f"A strong answer covers: {'; '.join(q.expected_points)}\n"
        f"Possible follow-ups: {'; '.join(q.follow_ups)}\n"
        f"Follow-ups you may still ask on this question: {follow_ups_left}"
        f"{' (you must choose next)' if follow_ups_left == 0 else ''}\n\n"
        f"Conversation on this question:\n{convo}"
    )
    llm = get_llm()
    d = llm.structured(prompt, TurnDecision, system=DECISION_SYSTEM.format(style=persona(pid)["style"]),
                       model=llm.live_model, effort=llm.live_effort, max_tokens=600)
    if follow_ups_left <= 0 or not d.follow_up:
        d.decision = "next"
    return d
