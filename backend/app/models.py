"""Database tables. New tables are added phase by phase, each with an Alembic migration."""

import uuid
from datetime import date, datetime

from sqlalchemy import BigInteger, Boolean, Date, DateTime, ForeignKey, Integer, String, Text, UniqueConstraint, func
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


class QuestStatus:
    GENERATING = "generating"
    OPEN = "open"
    GRADING = "grading"
    DONE = "done"
    FAILED = "failed"


class Quest(Base):
    """A daily codebase-exploration quest in one of the user's repositories, and how they did."""

    __tablename__ = "quests"

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    day: Mapped[date] = mapped_column(Date)                         # the user's local day
    repo: Mapped[str | None] = mapped_column(String(200))           # owner/name
    status: Mapped[str] = mapped_column(String(20), default=QuestStatus.GENERATING)
    error: Mapped[str | None] = mapped_column(Text)
    quest: Mapped[dict | None] = mapped_column(JSONB)               # QuestSpec (task + reference answer)
    context: Mapped[str | None] = mapped_column(Text)               # code excerpts the quest is based on
    answer: Mapped[str | None] = mapped_column(Text)
    grade: Mapped[dict | None] = mapped_column(JSONB)               # QuestGrade
    score: Mapped[int | None] = mapped_column(Integer)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    completed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))


class FollowedOrg(Base):
    """A Google Summer of Code organisation the user follows for new issues."""

    __tablename__ = "followed_orgs"
    __table_args__ = (UniqueConstraint("user_id", "slug", name="uq_followed_orgs_user_slug"),)

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    slug: Mapped[str] = mapped_column(String(100))                  # GSoC slug
    name: Mapped[str] = mapped_column(String(200))
    owner: Mapped[str] = mapped_column(String(100))                 # GitHub organisation / user
    logo_url: Mapped[str | None] = mapped_column(String(500))
    last_checked_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())


class OrgIssue(Base):
    """An open issue from a followed organisation's repositories."""

    __tablename__ = "org_issues"
    __table_args__ = (UniqueConstraint("user_id", "github_id", name="uq_org_issues_user_issue"),)

    id: Mapped[uuid.UUID] = mapped_column(primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    org_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("followed_orgs.id", ondelete="CASCADE"))
    github_id: Mapped[int] = mapped_column(BigInteger)
    repo: Mapped[str] = mapped_column(String(200))                  # owner/name
    number: Mapped[int] = mapped_column(Integer)
    title: Mapped[str] = mapped_column(Text)
    url: Mapped[str] = mapped_column(String(500))
    labels: Mapped[list] = mapped_column(JSONB, default=list)
    opened_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    seen: Mapped[bool] = mapped_column(Boolean, default=False)
    brief: Mapped[dict | None] = mapped_column(JSONB)               # AI "how to start" brief, made on request
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())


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
