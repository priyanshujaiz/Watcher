"""
Interview endpoints.

POST /interviews                         start (category + persona) -> first interviewer turn
POST /interviews/{id}/answer             candidate's answer (text)  -> next interviewer turn
POST /interviews/{id}/end                end early (or after the last turn); report is written in the background
GET  /interviews/{id}/turns/{n}/audio    the interviewer's voice for turn n (MP3 stream)
GET  /interviews                         history
GET  /interviews/{id}                    one interview with its report
"""

import uuid
from datetime import UTC, datetime

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.orm import Session

from app import jobs
from app.db import get_db
from app.demo import get_current_user
from app.interview import (
    LEVELS, MAX_FOLLOW_UPS, MAX_QUESTIONS, PERSONAS, REACTIONS, closing_line, decide, greeting, make_hint,
    make_plan, persona,
)
from app import tts
from app.models import Interview, InterviewStatus, QuestionBank, User
from app.question_bank import CATEGORIES
from app.report import InterviewReport

router = APIRouter(prefix="/interviews", tags=["interviews"])


class StartIn(BaseModel):
    category: str
    persona: str
    level: str = "medium"


class HintIn(BaseModel):
    partial: str = ""      # what the candidate has said so far


class HintOut(BaseModel):
    text: str
    used: int              # hints used in this interview
    left: int              # questions still without a hint


class AnswerIn(BaseModel):
    text: str


class TurnOut(BaseModel):
    interview_id: uuid.UUID
    turn: int                 # index used for the audio URL
    text: str                 # what the interviewer says
    kind: str                 # question | follow_up | closing
    question_number: int      # 1-based main question
    total_questions: int
    asked: int                # interviewer questions asked so far (max MAX_QUESTIONS)
    done: bool


class InterviewSummaryOut(BaseModel):
    id: uuid.UUID
    category: str
    persona: str
    persona_title: str
    title: str
    started_at: datetime
    duration_min: int
    questions_answered: int
    report_status: str | None
    score: int | None


class InterviewDetailOut(InterviewSummaryOut):
    report: InterviewReport | None


# ------------------------------------------------------------------ helpers

def _now() -> datetime:
    return datetime.now(UTC)


def _asked(iv: Interview) -> int:
    return sum(1 for t in iv.turns if t["role"] == "interviewer" and t["kind"] in ("question", "follow_up"))


def _add_turn(iv: Interview, role: str, text: str, kind: str,
              speech: list[tuple[str, bool]] | None = None) -> int:
    """speech: how an interviewer turn is voiced, as (text, cacheable) clips in order."""
    turn = {"role": role, "text": text, "kind": kind, "q": iv.current, "at": _now().isoformat()}
    if speech:
        turn["speech"] = [{"text": t, "cache": c} for t, c in speech if t.strip()]
    iv.turns = [*iv.turns, turn]
    return len(iv.turns) - 1


def _say(iv: Interview, kind: str, parts: list[tuple[str, bool]]) -> int:
    """Adds an interviewer turn made of (text, cacheable) parts."""
    parts = [(t.strip(), c) for t, c in parts if t and t.strip()]
    return _add_turn(iv, "interviewer", " ".join(t for t, _ in parts), kind, speech=parts)


def _voice(iv: Interview, idx: int, speech: tts.TurnSpeech, already: set[str] = frozenset()) -> None:
    """Adds the turn's clips (except those already added early) and closes it."""
    p = persona(iv.persona)
    t = iv.turns[idx]
    try:
        for s in t.get("speech") or [{"text": t["text"], "cache": False}]:
            if s["text"] not in already:
                speech.add(tts.clip(s["text"], p["voice"], p["tts"], cache=s["cache"]))
    except tts.TTSNotConfigured:
        pass  # the audio endpoint reports it; the app falls back to the phone's voice
    finally:
        speech.close()


def _prepare_speech(iv: Interview, idx: int) -> tts.TurnSpeech:
    """Starts voicing a turn now, so the audio is (nearly) ready when the app asks for it."""
    speech = tts.open_turn(iv.id, idx)
    _voice(iv, idx, speech)
    return speech


def _turn_out(iv: Interview, idx: int) -> TurnOut:
    t = iv.turns[idx]
    return TurnOut(
        interview_id=iv.id, turn=idx, text=t["text"], kind=t["kind"],
        question_number=min(t["q"], len(iv.plan) - 1) + 1, total_questions=len(iv.plan),
        asked=_asked(iv), done=t["kind"] == "closing",
    )


def _get(db: Session, user: User, interview_id: uuid.UUID) -> Interview:
    iv = db.get(Interview, interview_id)
    if iv is None or iv.user_id != user.id:
        raise HTTPException(status_code=404, detail="Interview not found.")
    return iv


def _finish(db: Session, iv: Interview) -> None:
    iv.status = InterviewStatus.COMPLETED
    iv.ended_at = _now()
    if any(t["role"] == "candidate" for t in iv.turns):
        iv.report_status = "generating"
        db.commit()
        jobs.get_queue().enqueue(jobs.build_report_job, str(iv.id), job_timeout=300)
    else:
        db.commit()


def _first_name(user: User) -> str | None:
    return user.name.split()[0] if user.name else None


def _summary(iv: Interview) -> dict:
    end = iv.ended_at or _now()
    first_topic = iv.plan[0]["topic"] if iv.plan else ""
    return dict(
        id=iv.id, category=iv.category, persona=iv.persona, persona_title=persona(iv.persona)["title"],
        title=_title(iv.category, first_topic),
        started_at=iv.started_at, duration_min=max(1, round((end - iv.started_at).total_seconds() / 60)),
        questions_answered=len({t["q"] for t in iv.turns if t["role"] == "candidate"}),
        report_status=iv.report_status, score=iv.score,
    )


def _title(category: str, topic: str) -> str:
    names = {"projects": "Project deep dive", "dsa": "DSA", "system_design": "System design",
             "architecture": "Architecture", "behavioral": "Behavioral"}
    base = names.get(category, category.title())
    return f"{base}: {topic}" if topic else base


def _asked_before(db: Session, user: User, category: str) -> dict[str, int]:
    """How many past interviews in this category actually asked each bank question."""
    counts: dict[str, int] = {}
    past = db.scalars(select(Interview).where(Interview.user_id == user.id, Interview.category == category))
    for iv in past:
        for q in (iv.plan or [])[: (iv.current or 0) + 1]:
            counts[q["question"]] = counts.get(q["question"], 0) + 1
    return counts


# ------------------------------------------------------------------ endpoints

@router.post("", response_model=TurnOut)
def start_interview(body: StartIn, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> TurnOut:
    if body.category not in CATEGORIES:
        raise HTTPException(status_code=422, detail="Unknown interview category.")
    if body.persona not in PERSONAS:
        raise HTTPException(status_code=422, detail="Unknown interviewer.")
    bank = db.scalar(select(QuestionBank).where(QuestionBank.user_id == user.id))
    questions = ((bank.categories or {}).get(body.category, {}) if bank else {}).get("questions") or []
    if not questions:
        raise HTTPException(status_code=409, detail="Your questions for this topic aren't ready yet. "
                                                    "Upload your resume in Profile and try again in a minute.")
    level = body.level if body.level in LEVELS else "medium"
    plan = make_plan(questions, _asked_before(db, user, body.category), level=level)
    iv = Interview(user_id=user.id, category=body.category, persona=body.persona, level=level, plan=plan,
                   turns=[], hints=[], current=0, follow_ups=0, status=InterviewStatus.ACTIVE)
    db.add(iv)
    name = _first_name(user)
    idx = _say(iv, "question", [(greeting(name, body.persona, body.category, len(plan)), True),
                                (plan[0]["question"], True)])
    db.commit()
    _prepare_speech(iv, idx)
    try:
        from app.llm import get_llm

        get_llm().warm()   # the first answer / hint won't wait for a fresh connection
    except Exception:
        pass
    # Voice the rest of the plan in the background, so "next question" turns only wait for the reaction.
    p = persona(body.persona)
    tts.warm([q["question"] for q in plan[1:]] + [closing_line(name), *REACTIONS.values()], p["voice"], p["tts"])
    return _turn_out(iv, idx)


@router.post("/{interview_id}/answer", response_model=TurnOut)
def answer(interview_id: uuid.UUID, body: AnswerIn, db: Session = Depends(get_db),
           user: User = Depends(get_current_user)) -> TurnOut:
    iv = _get(db, user, interview_id)
    if iv.status != InterviewStatus.ACTIVE:
        raise HTTPException(status_code=409, detail="This interview has already ended.")
    text = body.text.strip()
    if not text:
        raise HTTPException(status_code=422, detail="The answer is empty.")
    _add_turn(iv, "candidate", text[:4000], "answer")

    exchange = [t for t in iv.turns if t["q"] == iv.current]
    left = min(MAX_FOLLOW_UPS - iv.follow_ups, MAX_QUESTIONS - _asked(iv))
    # The reply will be the next turn. The app starts streaming its audio right away; the reaction is
    # voiced as soon as the model has written it, before the rest of the decision is complete.
    p = persona(iv.persona)
    reply = len(iv.turns)
    speech = tts.open_turn(iv.id, reply)
    early: set[str] = set()

    def on_reaction(text: str) -> None:
        try:
            speech.add(tts.clip(text, p["voice"], p["tts"], cache=True))  # recorded once per voice
            early.add(text)
        except tts.TTSNotConfigured:
            pass

    try:
        d = decide(iv.persona, iv.plan[iv.current], exchange, follow_ups_left=max(0, left), on_reaction=on_reaction)
    except Exception:
        speech.close()
        tts.forget_turn(iv.id, reply)
        raise

    if d.decision == "follow_up" and left > 0:
        iv.follow_ups += 1
        idx = _say(iv, "follow_up", [(d.reaction_text, True), (d.follow_up or "", False)])
    elif iv.current + 1 < len(iv.plan) and _asked(iv) < MAX_QUESTIONS:
        iv.current += 1
        iv.follow_ups = 0
        idx = _say(iv, "question", [(d.reaction_text, True), (iv.plan[iv.current]["question"], True)])
    else:
        idx = _say(iv, "closing", [(d.reaction_text, True), (closing_line(_first_name(user)), True)])
        _finish(db, iv)
        _voice(iv, idx, speech, early)
        return _turn_out(iv, idx)
    db.commit()
    _voice(iv, idx, speech, early)
    return _turn_out(iv, idx)


@router.post("/{interview_id}/hint", response_model=HintOut)
def hint(interview_id: uuid.UUID, body: HintIn, db: Session = Depends(get_db),
         user: User = Depends(get_current_user)) -> HintOut:
    """
    One nudge per interviewer question, follow-ups included (asking again on the same question
    returns the same one). The report notes where hints were used.
    """
    iv = _get(db, user, interview_id)
    if iv.status != InterviewStatus.ACTIVE:
        raise HTTPException(status_code=409, detail="This interview has already ended.")
    turn = max((i for i, t in enumerate(iv.turns) if t["role"] == "interviewer"), default=0)
    hints = list(iv.hints or [])
    existing = next((h for h in hints if h.get("turn") == turn), None)
    if existing is None:
        try:
            text = make_hint(iv.turns[turn]["text"] if iv.turns else iv.plan[iv.current]["question"],
                             iv.plan[iv.current], body.partial)
        except Exception:
            raise HTTPException(status_code=503, detail="Couldn't get a hint right now. Try again in a moment.")
        existing = {"q": iv.current, "turn": turn, "text": text, "at": _now().isoformat()}
        iv.hints = [*hints, existing]
        db.commit()
    used = len(iv.hints)
    return HintOut(text=existing["text"], used=used, left=max(0, MAX_QUESTIONS - used))


@router.post("/{interview_id}/end", response_model=InterviewSummaryOut)
def end_interview(interview_id: uuid.UUID, db: Session = Depends(get_db),
                  user: User = Depends(get_current_user)) -> InterviewSummaryOut:
    iv = _get(db, user, interview_id)
    if iv.status == InterviewStatus.ACTIVE:
        _finish(db, iv)
    return InterviewSummaryOut(**_summary(iv))


@router.get("/{interview_id}/turns/{turn}/audio")
def turn_audio(interview_id: uuid.UUID, turn: int, db: Session = Depends(get_db),
               user: User = Depends(get_current_user)) -> StreamingResponse:
    iv = _get(db, user, interview_id)
    # The app may ask for a reply's audio before the reply exists (right after sending the answer):
    # wait briefly for that turn to be opened.
    speech = tts.find_turn(iv.id, turn, wait=0 if turn < len(iv.turns) else 10)
    if speech is None:
        db.refresh(iv)
        if not 0 <= turn < len(iv.turns) or iv.turns[turn]["role"] != "interviewer":
            raise HTTPException(status_code=404, detail="No audio for this turn.")
    try:
        speech = speech or _prepare_speech(iv, turn)
        stream = speech.stream()
        first = next(stream)  # fail before headers are sent if the TTS call fails
    except tts.TTSNotConfigured as e:
        raise HTTPException(status_code=503, detail=str(e))
    except Exception:
        raise HTTPException(status_code=502, detail="The interviewer's voice isn't available right now.")

    def body():
        yield first
        yield from stream

    return StreamingResponse(body(), media_type="audio/mpeg")


@router.get("", response_model=list[InterviewSummaryOut])
def list_interviews(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> list[InterviewSummaryOut]:
    rows = db.scalars(
        select(Interview).where(Interview.user_id == user.id, Interview.status == InterviewStatus.COMPLETED,
                                Interview.report_status.is_not(None))
        .order_by(Interview.started_at.desc()).limit(50)
    ).all()
    return [InterviewSummaryOut(**_summary(iv)) for iv in rows]


@router.get("/{interview_id}", response_model=InterviewDetailOut)
def get_interview(interview_id: uuid.UUID, db: Session = Depends(get_db),
                  user: User = Depends(get_current_user)) -> InterviewDetailOut:
    iv = _get(db, user, interview_id)
    report = InterviewReport.model_validate(iv.report) if iv.report else None
    return InterviewDetailOut(**_summary(iv), report=report)


# ------------------------------------------------------------------ progress (weakness tracker)

progress_router = APIRouter(tags=["progress"])


class TopicOut(BaseModel):
    topic: str
    category: str
    score: int                 # latest score
    previous: int | None       # score the time before, if any
    trend: str                 # up | flat | down | new
    sessions: int


class CategoryOut(BaseModel):
    category: str
    average: int
    latest: int
    interviews: int


class ProgressOut(BaseModel):
    topics: list[TopicOut]          # weakest first
    categories: list[CategoryOut]


TREND_POINTS = 5


@progress_router.get("/progress", response_model=ProgressOut)
def progress(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> ProgressOut:
    """Weakness tracker: every topic's latest score and trend, aggregated from all reports."""
    rows = db.scalars(
        select(Interview).where(Interview.user_id == user.id, Interview.report_status == "ready")
        .order_by(Interview.started_at.asc())
    ).all()
    topics: dict[str, dict] = {}
    cats: dict[str, list[int]] = {}
    for iv in rows:
        if iv.score is not None:
            cats.setdefault(iv.category, []).append(iv.score)
        for t in (iv.report or {}).get("topics", []):
            name = (t.get("topic") or "").strip()
            if not name:
                continue
            entry = topics.setdefault(name.lower(), {"topic": name, "category": iv.category, "scores": []})
            entry["scores"].append(max(0, min(100, int(t.get("score", 0)))))
            entry["category"] = iv.category

    out = []
    for e in topics.values():
        sc = e["scores"]
        prev = sc[-2] if len(sc) > 1 else None
        if prev is None:
            trend = "new"
        elif sc[-1] - prev >= TREND_POINTS:
            trend = "up"
        elif prev - sc[-1] >= TREND_POINTS:
            trend = "down"
        else:
            trend = "flat"
        out.append(TopicOut(topic=e["topic"], category=e["category"], score=sc[-1], previous=prev,
                            trend=trend, sessions=len(sc)))
    out.sort(key=lambda t: t.score)
    return ProgressOut(
        topics=out,
        categories=[CategoryOut(category=c, average=round(sum(v) / len(v)), latest=v[-1], interviews=len(v))
                    for c, v in cats.items()],
    )
