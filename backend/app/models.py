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
