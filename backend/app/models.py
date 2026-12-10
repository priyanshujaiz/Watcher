"""Database tables. New tables are added phase by phase, each with an Alembic migration."""

import uuid
from datetime import datetime

from sqlalchemy import DateTime, ForeignKey, Integer, String, Text, func
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import Mapped, mapped_column

from app.db import Base


class User(Base):
    """A Trivio user. For the demo there is one built-in user (see app/demo.py)."""

    __tablename__ = "users"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    email: Mapped[str] = mapped_column(String(320), unique=True, index=True)
    name: Mapped[str | None] = mapped_column(String(200))
    target_role: Mapped[str | None] = mapped_column(String(200))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())


class ResumeStatus:
    PROCESSING = "processing"
    READY = "ready"
    FAILED = "failed"


class Resume(Base):
    """An uploaded resume PDF and what the AI extracted from it."""

    __tablename__ = "resumes"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    filename: Mapped[str] = mapped_column(String(255))        # name shown to the user
    stored_path: Mapped[str] = mapped_column(String(500))     # file on disk (backend/uploads/...)
    size_bytes: Mapped[int] = mapped_column(Integer)
    status: Mapped[str] = mapped_column(String(20), default=ResumeStatus.PROCESSING)
    error: Mapped[str | None] = mapped_column(Text)            # user-facing reason when status=failed
    raw_text: Mapped[str | None] = mapped_column(Text)         # text pulled from the PDF
    parsed: Mapped[dict | None] = mapped_column(JSONB)         # ResumeProfile as JSON
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    parsed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class GitHubAccount(Base):
    """A connected GitHub username (public repos only) and the AI's profile of each analysed repo."""

    __tablename__ = "github_accounts"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), unique=True)
    username: Mapped[str] = mapped_column(String(39))
    status: Mapped[str] = mapped_column(String(20), default=ResumeStatus.PROCESSING)  # processing|ready|failed
    error: Mapped[str | None] = mapped_column(Text)
    repos: Mapped[list | None] = mapped_column(JSONB)        # list[RepoProfile]
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    analysed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class BankStatus:
    GENERATING = "generating"
    READY = "ready"
    FAILED = "failed"


class QuestionBank(Base):
    """Interview questions prepared in the background, per category.

    categories = {"projects": {"status": "ready", "questions": [BankQuestion, ...]}, ...}
    """

    __tablename__ = "question_banks"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), unique=True)
    status: Mapped[str] = mapped_column(String(20), default=BankStatus.GENERATING)
    categories: Mapped[dict] = mapped_column(JSONB, default=dict)
    error: Mapped[str | None] = mapped_column(Text)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())


class InterviewStatus:
    ACTIVE = "active"
    COMPLETED = "completed"


class Interview(Base):
    """One mock interview: the plan, every spoken turn, and the report written afterwards.

    plan  = [BankQuestion, ...]  (main questions, in order)
    turns = [{"role": "interviewer"|"candidate", "text": str, "kind": "question"|"follow_up"|"closing"|"answer",
              "q": int (index into plan), "at": iso time}, ...]
    """

    __tablename__ = "interviews"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    category: Mapped[str] = mapped_column(String(30))
    persona: Mapped[str] = mapped_column(String(20))
    level: Mapped[str] = mapped_column(String(10), default="medium")   # easy | medium | hard
    status: Mapped[str] = mapped_column(String(20), default=InterviewStatus.ACTIVE)
    plan: Mapped[list] = mapped_column(JSONB)
    turns: Mapped[list] = mapped_column(JSONB, default=list)
    current: Mapped[int] = mapped_column(Integer, default=0)          # index of the main question in play
    follow_ups: Mapped[int] = mapped_column(Integer, default=0)       # follow-ups asked on the current question
    hints: Mapped[list] = mapped_column(JSONB, default=list)          # [{"q": int, "text": str, "at": iso}]
    started_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    ended_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    report_status: Mapped[str | None] = mapped_column(String(20))      # generating | ready | failed
    report: Mapped[dict | None] = mapped_column(JSONB)
    score: Mapped[int | None] = mapped_column(Integer)


class JobMatch(Base):
    """The resume checked against one job description: a few precise edits to fit the role."""

    __tablename__ = "job_matches"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    description: Mapped[str] = mapped_column(Text)                  # the pasted job description
    status: Mapped[str] = mapped_column(String(20), default=ResumeStatus.PROCESSING)  # processing|ready|failed
    error: Mapped[str | None] = mapped_column(Text)
    result: Mapped[dict | None] = mapped_column(JSONB)               # JobMatchResult as JSON
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
