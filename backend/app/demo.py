"""
The built-in demo user. There is no sign-in yet, so every request acts as this one user.
When sign-in arrives, replace get_current_user() with a real auth dependency.
"""

from fastapi import Depends
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db import get_db
from app.models import User

DEMO_EMAIL = "demo@trivio.local"


def get_or_create_demo_user(db: Session) -> User:
    user = db.scalar(select(User).where(User.email == DEMO_EMAIL))
    if user is None:
        user = User(email=DEMO_EMAIL)
        db.add(user)
        db.commit()
        db.refresh(user)
    return user


def get_current_user(db: Session = Depends(get_db)) -> User:
    """FastAPI dependency: the user making the request (always the demo user for now)."""
    return get_or_create_demo_user(db)
