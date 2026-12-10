"""
Profile + resume endpoints.

GET  /profile  -> everything the app's Profile screen shows (latest resume + what the AI extracted)
POST /resume   -> upload a PDF; parsing runs in the background, poll GET /profile for status
"""

import uuid
from datetime import datetime
from pathlib import Path

from fastapi import APIRouter, Depends, File, HTTPException, UploadFile
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.orm import Session

from app import jobs
from app.config import BACKEND_DIR
from app.db import get_db
from app.demo import get_current_user
from app.models import Resume, ResumeStatus, User
from app.resume import MAX_UPLOAD_BYTES, Education, Experience, Project, ResumeProfile, Skill, looks_like_pdf

UPLOAD_DIR = BACKEND_DIR / "uploads"

router = APIRouter(tags=["profile"])


class ResumeInfo(BaseModel):
    id: uuid.UUID
    filename: str
    status: str          # processing | ready | failed
    error: str | None
    uploaded_at: datetime
    parsed_at: datetime | None


class ProfileOut(BaseModel):
    name: str | None
    target_role: str | None
    headline: str | None
    summary: str | None
    resume: ResumeInfo | None
    skills: list[Skill]
    projects: list[Project]
    experience: list[Experience]
    education: list[Education]
    achievements: list[str]


def _latest_resume(db: Session, user: User) -> Resume | None:
    return db.scalar(
        select(Resume).where(Resume.user_id == user.id).order_by(Resume.created_at.desc()).limit(1)
    )


def _last_ready_resume(db: Session, user: User) -> Resume | None:
    return db.scalar(
        select(Resume)
        .where(Resume.user_id == user.id, Resume.status == ResumeStatus.READY)
        .order_by(Resume.created_at.desc())
        .limit(1)
    )


def _profile_out(db: Session, user: User) -> ProfileOut:
    latest = _latest_resume(db, user)
    # While a new resume is processing (or failed), keep showing the last good data.
    ready = latest if latest is not None and latest.status == ResumeStatus.READY else _last_ready_resume(db, user)
    parsed = ResumeProfile.model_validate(ready.parsed) if ready is not None and ready.parsed else None
    return ProfileOut(
        name=user.name,
        target_role=user.target_role,
        headline=parsed.headline if parsed else None,
        summary=parsed.summary if parsed else None,
        resume=ResumeInfo(
            id=latest.id, filename=latest.filename, status=latest.status, error=latest.error,
            uploaded_at=latest.created_at, parsed_at=latest.parsed_at,
        ) if latest else None,
        skills=parsed.skills if parsed else [],
        projects=parsed.projects if parsed else [],
        experience=parsed.experience if parsed else [],
        education=parsed.education if parsed else [],
        achievements=parsed.achievements if parsed else [],
    )


@router.get("/profile", response_model=ProfileOut)
def get_profile(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> ProfileOut:
    return _profile_out(db, user)


@router.post("/resume", response_model=ProfileOut)
async def upload_resume(
    file: UploadFile = File(...),
    db: Session = Depends(get_db),
    user: User = Depends(get_current_user),
) -> ProfileOut:
    data = await file.read(MAX_UPLOAD_BYTES + 1)
    if len(data) > MAX_UPLOAD_BYTES:
        raise HTTPException(status_code=413, detail="This file is larger than 10 MB. Upload a smaller PDF.")
    if not looks_like_pdf(data):
        raise HTTPException(status_code=415, detail="This file isn't a PDF. Upload your resume as a PDF.")

    resume_id = uuid.uuid4()
    user_dir = UPLOAD_DIR / str(user.id)
    user_dir.mkdir(parents=True, exist_ok=True)
    path = user_dir / f"{resume_id}.pdf"
    path.write_bytes(data)

    filename = Path(file.filename or "resume.pdf").name[:255]
    resume = Resume(
        id=resume_id, user_id=user.id, filename=filename, stored_path=str(path),
        size_bytes=len(data), status=ResumeStatus.PROCESSING,
    )
    db.add(resume)
    db.commit()

    jobs.get_queue().enqueue(jobs.parse_resume_job, str(resume_id), job_timeout=180)
    return _profile_out(db, user)
