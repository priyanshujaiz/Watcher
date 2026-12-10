"""
Daily codebase-exploration quests.

GET  /quests/today?tz=Asia/Kolkata   today's quest (made in the background on first request) + streak
POST /quests/today/another?tz=...    an extra quest today, once the current one is done
GET  /quests/{id}                    one quest (poll while generating / grading)
POST /quests/{id}/answer             submit the explanation; graded in the background
GET  /quests                         recent quests + streak
"""

import uuid
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app import jobs
from app.db import get_db
from app.demo import get_current_user
from app.models import GitHubAccount, Quest, QuestStatus, ResumeStatus, User
from app.quests import streaks

router = APIRouter(prefix="/quests", tags=["quests"])

MIN_ANSWER = 40      # characters


class Step(BaseModel):
    file: str
    what: str


class QuestOut(BaseModel):
    id: uuid.UUID
    day: date
    status: str                      # generating | open | grading | done | failed
    error: str | None = None
    repo: str | None = None
    repo_url: str | None = None
    title: str | None = None
    task: str | None = None
    difficulty: str | None = None
    start_hint: str | None = None
    answer: str | None = None
    # After grading: the reference answer is revealed.
    score: int | None = None
    verdict: str | None = None
    got_right: list[str] = []
    missed: list[str] = []
    feedback: str | None = None
    summary: str | None = None
    steps: list[Step] = []


class TodayOut(BaseModel):
    quest: QuestOut | None
    streak: int
    best_streak: int
    total_done: int
    done_today: bool
    week: list[bool]                 # the last 7 days, oldest first: was a quest completed that day?


class AnswerIn(BaseModel):
    answer: str


def _today(tz: str | None) -> date:
    try:
        return datetime.now(ZoneInfo(tz)).date() if tz else datetime.now().date()
    except ZoneInfoNotFoundError:
        return datetime.now().date()


def _out(q: Quest) -> QuestOut:
    spec = q.quest or {}
    g = q.grade or {}
    done = q.status == QuestStatus.DONE
    return QuestOut(
        id=q.id, day=q.day, status=q.status, error=q.error, repo=q.repo,
        repo_url=f"https://github.com/{q.repo}" if q.repo else None,
        title=spec.get("title"), task=spec.get("task"), difficulty=spec.get("difficulty"),
        start_hint=spec.get("start_hint"), answer=q.answer,
        score=q.score if done else None, verdict=g.get("verdict"), got_right=g.get("got_right", []),
        missed=g.get("missed", []), feedback=g.get("feedback"),
        summary=spec.get("summary") if done else None,
        steps=[Step(**s) for s in spec.get("steps", [])] if done else [],
    )


def _get(db: Session, user: User, quest_id: uuid.UUID) -> Quest:
    q = db.get(Quest, quest_id)
    if q is None or q.user_id != user.id:
        raise HTTPException(status_code=404, detail="Quest not found.")
    return q


def _summary(db: Session, user: User, today: date, quest: Quest | None) -> TodayOut:
    done_days = set(db.scalars(select(Quest.day).where(Quest.user_id == user.id,
                                                       Quest.status == QuestStatus.DONE)).all())
    total = db.scalar(select(func.count()).select_from(Quest)
                      .where(Quest.user_id == user.id, Quest.status == QuestStatus.DONE))
    current, best = streaks(done_days, today)
    week = [today - timedelta(days=i) in done_days for i in range(6, -1, -1)]
    return TodayOut(quest=_out(quest) if quest else None, streak=current, best_streak=best,
                    total_done=total or 0, done_today=today in done_days, week=week)


def _new_quest(db: Session, user: User, day: date) -> Quest:
    account = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == user.id))
    if account is None or account.status != ResumeStatus.READY or not account.repos:
        raise HTTPException(status_code=409, detail="Connect GitHub in Profile to get daily code quests.")
    q = Quest(user_id=user.id, day=day, status=QuestStatus.GENERATING)
    db.add(q)
    db.commit()
    db.refresh(q)
    jobs.get_queue().enqueue(jobs.build_quest_job, str(q.id), job_timeout=300)
    return q


@router.get("/today", response_model=TodayOut)
def today(tz: str | None = None, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> TodayOut:
    day = _today(tz)
    q = db.scalars(select(Quest).where(Quest.user_id == user.id, Quest.day == day)
                   .order_by(Quest.created_at.desc())).first()
    if q is None or (q.status == QuestStatus.FAILED and q.quest is None):  # retry a failed preparation
        if q is not None:
            db.delete(q)
            db.commit()
        q = _new_quest(db, user, day)
    return _summary(db, user, day, q)


@router.post("/today/another", response_model=TodayOut)
def another(tz: str | None = None, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> TodayOut:
    day = _today(tz)
    latest = db.scalars(select(Quest).where(Quest.user_id == user.id, Quest.day == day)
                        .order_by(Quest.created_at.desc())).first()
    if latest is not None and latest.status in (QuestStatus.GENERATING, QuestStatus.OPEN, QuestStatus.GRADING):
        raise HTTPException(status_code=409, detail="Finish the current quest first.")
    return _summary(db, user, day, _new_quest(db, user, day))


@router.get("", response_model=TodayOut)
def history(tz: str | None = None, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> TodayOut:
    return _summary(db, user, _today(tz), None)


@router.get("/{quest_id}", response_model=QuestOut)
def get_quest(quest_id: uuid.UUID, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> QuestOut:
    return _out(_get(db, user, quest_id))


@router.post("/{quest_id}/answer", response_model=QuestOut)
def answer(quest_id: uuid.UUID, body: AnswerIn, db: Session = Depends(get_db),
           user: User = Depends(get_current_user)) -> QuestOut:
    q = _get(db, user, quest_id)
    if q.status not in (QuestStatus.OPEN,):
        raise HTTPException(status_code=409, detail="This quest can't take an answer right now.")
    text = body.answer.strip()
    if len(text) < MIN_ANSWER:
        raise HTTPException(status_code=422, detail="Explain a bit more: which files, functions and steps are involved?")
    q.answer, q.status, q.error = text[:6000], QuestStatus.GRADING, None
    db.commit()
    jobs.get_queue().enqueue(jobs.grade_quest_job, str(q.id), job_timeout=300)
    return _out(q)
