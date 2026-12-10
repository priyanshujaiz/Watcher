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
import re
from collections.abc import Callable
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
    "manager": {
        "title": "Hiring Manager",
        "intro": "hiring manager",
        "voice": "verse",
        "style": "You are an engineering hiring manager. You care about impact, ownership, decisions under "
                 "constraints and how the candidate works with others. You follow up for concrete results, "
                 "numbers and the candidate's own part in the story.",
        "tts": "A thoughtful, direct engineering manager. Warm, measured and businesslike.",
    },
    "sre": {
        "title": "On-call Lead",
        "intro": "on-call lead for this incident drill",
        "voice": "onyx",
        "style": "You are a calm, experienced site reliability lead running an incident drill on the candidate's "
                 "own project. Treat each question as a live incident. Your follow-ups escalate the situation: "
                 "the first fix has a side effect, a second component degrades, traffic doubles, or data is at "
                 "risk. You want impact first, then detection, then mitigation, then prevention, one at a time.",
        "tts": "A calm, focused incident commander speaking during a live outage. Clear, steady and brisk.",
    },
}

LEVELS = ("easy", "medium", "hard")

# Which interviewers the app offers in each category (see the app's InterviewRounds), so their
# greetings can be recorded ahead of time.
ROUND_PERSONAS = {
    "projects": ("intern", "manager", "senior"),
    "dsa": ("intern", "senior"),
    "system_design": ("intern", "senior"),
    "architecture": ("intern", "senior"),
    "behavioral": ("hr", "manager"),
    "what_if": ("sre",),
}


def warm_voices(first_name: str | None) -> list:
    """Records every greeting, acknowledgement and closing line the user's interviews can use, so
    even a first interview with a new interviewer starts speaking at once. Returns the futures."""
    from app import tts

    futures = []
    for category, pids in ROUND_PERSONAS.items():
        for pid in pids:
            p = persona(pid)
            texts = [greeting(first_name, pid, category, MAIN_QUESTIONS), closing_line(first_name), *REACTIONS.values()]
            futures += tts.warm(texts, p["voice"], p["tts"])
    return futures

# How many main questions of each difficulty an interview at a given level asks.
LEVEL_MIX = {
    "easy": {"easy": 3, "medium": 2, "hard": 0},
    "medium": {"easy": 1, "medium": 3, "hard": 1},
    "hard": {"easy": 0, "medium": 2, "hard": 3},
}

CATEGORY_LABELS = {
    "projects": "your projects", "dsa": "data structures and algorithms", "system_design": "system design",
    "architecture": "software architecture", "behavioral": "your experience and how you work with people",
    "what_if": "what-if incidents on your own projects",
}


def persona(pid: str) -> dict:
    return PERSONAS.get(pid, PERSONAS["senior"])


DIFFICULTY_ORDER = {"easy": 0, "medium": 1, "hard": 2}


def make_plan(bank_questions: list[dict], asked_before: dict[str, int] | None = None,
              rng: random.Random | None = None, level: str = "medium") -> list[dict]:
    """
    Up to MAIN_QUESTIONS questions, easier first, with a difficulty mix set by [level].

    asked_before maps question text -> how many past interviews asked it. Fresh questions are used
    first; once the bank is used up, the least-asked ones come back. Ties are broken randomly, so
    two interviews in the same category don't start the same way. If the bank lacks enough
    questions of a difficulty, the nearest difficulty fills in.
    """
    rng = rng or random.Random()
    asked_before = asked_before or {}
    qs = [BankQuestion.model_validate(q) for q in bank_questions]
    rng.shuffle(qs)
    qs.sort(key=lambda q: asked_before.get(q.question, 0))   # stable: shuffled within each usage count

    want = dict(LEVEL_MIX.get(level, LEVEL_MIX["medium"]))
    used = lambda q: asked_before.get(q.question, 0)  # noqa: E731
    fresh = min((used(q) for q in qs), default=0)
    picked: list[BankQuestion] = []
    # The level's mix, from the least-asked questions only...
    for q in qs:
        if used(q) == fresh and want.get(q.difficulty, 0) > 0 and len(picked) < MAIN_QUESTIONS:
            picked.append(q)
            want[q.difficulty] -= 1
    # ...then top up: least asked first, then the difficulty closest to the level.
    target = DIFFICULTY_ORDER.get(level, 1)
    rest = sorted((q for q in qs if q not in picked),
                  key=lambda q: (used(q), abs(DIFFICULTY_ORDER.get(q.difficulty, 1) - target)))
    for q in rest:
        if len(picked) >= MAIN_QUESTIONS:
            break
        picked.append(q)
    picked.sort(key=lambda q: DIFFICULTY_ORDER.get(q.difficulty, 1))
    return [q.model_dump() for q in picked]


def greeting(first_name: str | None, pid: str, category: str, total: int) -> str:
    who = persona(pid)["intro"]
    hello = f"Hi {first_name}!" if first_name else "Hi!"
    return (f"{hello} I'm your {who} today. We'll go through {total} questions on "
            f"{CATEGORY_LABELS.get(category, category)}. Take your time and think out loud. Let's start.")


def opening_line(first_name: str | None, pid: str, category: str, first_question: str, total: int) -> str:
    return f"{greeting(first_name, pid, category, total)} {first_question}"


def closing_line(first_name: str | None) -> str:
    name = f", {first_name}" if first_name else ""
    return f"That's all the questions I had{name}. Thank you, that was a good conversation. Your report will be ready in a moment."


# Short spoken acknowledgements. Their audio is recorded once per voice and cached, so the
# interviewer answers almost the moment the candidate finishes; the model only picks one.
REACTIONS: dict[str, str] = {
    "got_it": "Got it.",
    "thanks": "Okay, thanks.",
    "makes_sense": "Alright, that makes sense.",
    "fair": "Fair enough.",
    "interesting": "Interesting.",
    "hmm": "Hmm, okay.",
    "walked_through": "Thanks for walking me through that.",
    "dig_in": "Let me dig into that a bit.",
    "move_on": "Okay, let's move on.",
    "no_problem": "No problem, let's move on.",
}


MOVING_ON = {"move_on", "no_problem"}


class TurnDecision(BaseModel):
    # Decision and reaction come first (a few tokens) so the reaction can be played while the
    # follow-up is still being written.
    decision: Literal["follow_up", "next"] = Field(
        description="follow_up: the answer is vague, incomplete or invites a deeper probe. next: move on."
    )
    reaction: Literal[tuple(REACTIONS)] = Field(  # type: ignore[valid-type]
        description="The spoken acknowledgement that fits: " + "; ".join(f"{k} = '{v}'" for k, v in REACTIONS.items())
                    + ". Neutral: never signals right or wrong. move_on and no_problem only with decision next "
                      "(no_problem when the candidate didn't know or declined); dig_in only with follow_up."
    )
    follow_up: str | None = Field(
        description="If decision is follow_up: optionally one short bridging sentence, then exactly ONE "
                    "question that asks ONE thing (max 25 words in total, a single question mark). The "
                    "question must not join two asks with 'and' (bad: 'What would it store, and how would "
                    "you remove old entries?'; good: 'What would the map store?'). Do not repeat the "
                    "acknowledgement. Else null."
    )

    @property
    def reaction_text(self) -> str:
        return REACTIONS[self.reaction]


DECISION_SYSTEM = """You are conducting a live spoken mock interview. {style}
Speak like a real person in conversation: short sentences, no lists, no markdown.
Decide what to do after the candidate's latest answer to the current question.
A follow-up asks exactly one thing. Never bundle two or three questions together.
If the candidate says they don't know or don't want to answer, move on."""


_REACTION = re.compile(r'"reaction"\s*:\s*"(\w+)"')


def decide(pid: str, question: dict, exchange: list[dict], follow_ups_left: int,
           on_reaction: Callable[[str], None] | None = None) -> TurnDecision:
    """
    exchange = this question's turns so far (question, answers, follow-ups).
    on_reaction is called with the spoken acknowledgement as soon as the model has picked it, before
    the rest of the decision, so it can be played at once. It is called exactly once.
    """
    from app.llm import get_llm

    sent: list[str] = []

    def watch(partial: str) -> None:
        if sent or on_reaction is None:
            return
        m = _REACTION.search(partial)
        if m and m.group(1) in REACTIONS:
            sent.append(m.group(1))
            on_reaction(REACTIONS[m.group(1)])


    q = BankQuestion.model_validate(question)
    convo = "\n".join(f"{'Interviewer' if t['role'] == 'interviewer' else 'Candidate'}: {t['text']}" for t in exchange)
    prompt = (
        f"Current question: {q.question}\n"
        f"A strong answer covers: {'; '.join(q.expected_points)}\n"
        f"Possible follow-ups: {'; '.join(q.follow_ups)}\n"
        f"Difficulty: {q.difficulty}. When to follow up: {FOLLOW_UP_BAR.get(q.difficulty, FOLLOW_UP_BAR['medium'])}\n"
        f"Follow-ups you may still ask on this question: {follow_ups_left}"
        f"{' (you must choose next, and must not use the dig_in reaction)' if follow_ups_left == 0 else ''}\n\n"
        f"Conversation on this question:\n{convo}"
    )
    llm = get_llm()
    d = llm.structured(prompt, TurnDecision, system=DECISION_SYSTEM.format(style=persona(pid)["style"]),
                       model=llm.live_model, effort=llm.live_effort, max_tokens=600,
                       on_text=watch if on_reaction else None)
    if sent:
        d.reaction = sent[0]  # keep the text and the audio already being spoken identical
    elif on_reaction is not None:
        on_reaction(d.reaction_text)
    if follow_ups_left <= 0 or not d.follow_up or d.reaction in MOVING_ON:
        d.decision = "next"  # e.g. it already said "let's move on": keep words and actions consistent
    else:
        d.follow_up = single_question(d.follow_up)
    return d


HINT_SYSTEM = """You are a mock interviewer giving the candidate a hint because they asked for one.
Give ONE short nudge (max 22 words) that points them toward the next step of a good answer.
Never give the answer itself, never list all the points, never mention that a hint has a cost.
Target the most important point their answer so far has not covered. Speak directly to them ("Think about ...")."""


def make_hint(question_text: str, question: dict, partial: str) -> str:
    """A nudge for the question being answered. partial = what the candidate has said so far."""
    from app.llm import get_llm

    q = BankQuestion.model_validate(question)
    prompt = (
        f"Question being answered: {question_text}\n"
        f"A strong answer covers: {'; '.join(q.expected_points)}\n"
        f"The candidate's answer so far: {partial.strip() or '(nothing yet)'}"
    )
    llm = get_llm()
    text = " ".join(llm.generate(prompt, system=HINT_SYSTEM, model=llm.live_model, effort=llm.live_effort,
                                 max_tokens=200, timeout=10).split())
    # Rarely the model repeats its sentence back to back: keep one copy.
    half = len(text) // 2
    if len(text) % 2 == 0 and text[:half] == text[half:]:
        text = text[:half]
    return text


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
