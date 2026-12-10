"""
Job match endpoints: the resume checked against a job description.

POST   /matches        job description -> analysis starts in the background (poll GET /matches/{id})
GET    /matches        past analyses, newest first
GET    /matches/{id}   one analysis with its suggested edits
DELETE /matches/{id}
"""

import uuid
from datetime import datetime

from fastapi import APIRouter, Depends, HTTPException, Response
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.orm import Session

from app import jobs
from app.db import get_db
from app.demo import get_current_user
from app.job_match import MAX_DESCRIPTION, MIN_DESCRIPTION
from app.models import JobMatch, Resume, ResumeStatus, User

router = APIRouter(prefix="/matches", tags=["job match"])


class MatchIn(BaseModel):
    description: str


class MatchSummaryOut(BaseModel):
    id: uuid.UUID
    status: str
    role: str | None = None
    company: str | None = None
    score_before: int | None = None
    score_after: int | None = None
    created_at: datetime


class MatchDetailOut(BaseModel):
    id: uuid.UUID
    status: str
    error: str | None = None
    created_at: datetime
    result: dict | None = None


def _summary(m: JobMatch) -> MatchSummaryOut:
    r = m.result or {}
    return MatchSummaryOut(id=m.id, status=m.status, role=r.get("role"), company=r.get("company"),
                           score_before=r.get("score_before"), score_after=r.get("score_after"),
                           created_at=m.created_at)


def _get(db: Session, user: User, match_id: uuid.UUID) -> JobMatch:
    m = db.get(JobMatch, match_id)
    if m is None or m.user_id != user.id:
        raise HTTPException(status_code=404, detail="Job match not found.")
    return m


@router.post("", response_model=MatchSummaryOut, status_code=202)
def create_match(body: MatchIn, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> MatchSummaryOut:
    text = body.description.strip()
    if len(text) < MIN_DESCRIPTION:
        raise HTTPException(status_code=422, detail="Paste the full job description (responsibilities and "
                                                    "requirements), not just the title.")
    if len(text) > MAX_DESCRIPTION:
        raise HTTPException(status_code=422, detail="That job description is too long. Paste just the role's "
                                                    "description and requirements.")
    has_resume = db.scalar(select(Resume.id).where(Resume.user_id == user.id, Resume.status == ResumeStatus.READY))
    if has_resume is None:
        raise HTTPException(status_code=409, detail="Upload your resume in Profile first.")
    m = JobMatch(user_id=user.id, description=text, status=ResumeStatus.PROCESSING)
    db.add(m)
    db.commit()
    db.refresh(m)
    jobs.get_queue().enqueue(jobs.build_job_match_job, str(m.id), job_timeout=300)
    return _summary(m)


@router.get("", response_model=list[MatchSummaryOut])
def list_matches(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> list[MatchSummaryOut]:
    rows = db.scalars(select(JobMatch).where(JobMatch.user_id == user.id)
                      .order_by(JobMatch.created_at.desc()).limit(30)).all()
    return [_summary(m) for m in rows]


@router.get("/{match_id}", response_model=MatchDetailOut)
def get_match(match_id: uuid.UUID, db: Session = Depends(get_db),
              user: User = Depends(get_current_user)) -> MatchDetailOut:
    m = _get(db, user, match_id)
    return MatchDetailOut(id=m.id, status=m.status, error=m.error, created_at=m.created_at, result=m.result)


@router.delete("/{match_id}", status_code=204)
def delete_match(match_id: uuid.UUID, db: Session = Depends(get_db),
                 user: User = Depends(get_current_user)) -> Response:
    db.delete(_get(db, user, match_id))
    db.commit()
    return Response(status_code=204)
