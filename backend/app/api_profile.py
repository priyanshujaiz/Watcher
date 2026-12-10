"""
Profile + resume endpoints.

GET    /profile        -> everything the Profile screen shows (resume, GitHub, question bank status)
POST   /resume         -> upload a PDF; parsing runs in the background, poll GET /profile for status
POST   /github         -> connect a GitHub username (public repos); analysis runs in the background
DELETE /github         -> disconnect GitHub
GET    /question-bank  -> the prepared questions, per category
"""

import re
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
from app.github import GitHubError, RepoProfile, user_exists
from app.models import GitHubAccount, QuestionBank, Resume, ResumeStatus, User
from app.question_bank import CATEGORIES, BankQuestion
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


class GitHubInfo(BaseModel):
    username: str
    status: str          # processing | ready | failed
    error: str | None
    repos: list[RepoProfile]
    analysed_at: datetime | None


class BankSummary(BaseModel):
    status: str                      # generating | ready | failed
    ready: dict[str, int]            # category -> number of questions ready
    generating: list[str]            # categories still being written
    updated_at: datetime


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
    github: GitHubInfo | None
    question_bank: BankSummary | None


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
        github=_github_info(db, user),
        question_bank=_bank_summary(db, user),
    )


def _github_info(db: Session, user: User) -> GitHubInfo | None:
    a = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == user.id))
    if a is None:
        return None
    return GitHubInfo(username=a.username, status=a.status, error=a.error,
                      repos=[RepoProfile.model_validate(r) for r in (a.repos or [])], analysed_at=a.analysed_at)


def _bank_summary(db: Session, user: User) -> BankSummary | None:
    b = db.scalar(select(QuestionBank).where(QuestionBank.user_id == user.id))
    if b is None:
        return None
    cats = b.categories or {}
    return BankSummary(
        status=b.status,
        ready={c: len(v.get("questions", [])) for c, v in cats.items() if v.get("questions")},
        generating=[c for c, v in cats.items() if v.get("status") == "generating"],
        updated_at=b.updated_at,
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


# ------------------------------------------------------------------ GitHub

class GitHubConnect(BaseModel):
    username: str


_USERNAME = re.compile(r"^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$")


@router.post("/github", response_model=ProfileOut)
def connect_github(body: GitHubConnect, db: Session = Depends(get_db),
                   user: User = Depends(get_current_user)) -> ProfileOut:
    username = body.username.strip().removeprefix("@")
    if "github.com/" in username:  # accept a pasted profile link
        username = username.rstrip("/").split("github.com/")[-1].split("/")[0]
    if not _USERNAME.match(username):
        raise HTTPException(status_code=422, detail="That doesn't look like a GitHub username.")
    try:
        if not user_exists(username):
            raise HTTPException(status_code=404, detail=f"No GitHub user called '{username}'.")
    except GitHubError as e:
        raise HTTPException(status_code=503, detail=str(e))

    account = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == user.id))
    if account is None:
        account = GitHubAccount(user_id=user.id, username=username)
        db.add(account)
    account.username, account.status, account.error = username, ResumeStatus.PROCESSING, None
    db.commit()
    jobs.get_queue().enqueue(jobs.analyse_github_job, str(user.id), job_timeout=300)
    return _profile_out(db, user)


@router.delete("/github", response_model=ProfileOut)
def disconnect_github(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> ProfileOut:
    account = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == user.id))
    if account is not None:
        db.delete(account)
        db.commit()
        jobs.get_queue().enqueue(jobs.build_question_bank_job, str(user.id), job_timeout=300)
    return _profile_out(db, user)


# ------------------------------------------------------------------ question bank

class BankCategory(BaseModel):
    status: str
    questions: list[BankQuestion]


class BankOut(BaseModel):
    status: str
    categories: dict[str, BankCategory]
    updated_at: datetime


@router.get("/question-bank", response_model=BankOut | None)
def get_question_bank(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> BankOut | None:
    b = db.scalar(select(QuestionBank).where(QuestionBank.user_id == user.id))
    if b is None:
        return None
    cats = b.categories or {}
    return BankOut(
        status=b.status,
        categories={c: BankCategory(status=cats.get(c, {}).get("status", "missing"),
                                    questions=cats.get(c, {}).get("questions", [])) for c in CATEGORIES},
        updated_at=b.updated_at,
    )
