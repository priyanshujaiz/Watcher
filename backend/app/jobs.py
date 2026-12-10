"""
Background jobs (RQ on Redis). Run a worker with:  python -m app.worker

Jobs: parse_resume_job (resume upload). Later: GitHub analysis, question banks, reports.
ping_job / llm_ping_job are small checks that the pipeline and the AI key work.
"""

import time

from redis import Redis
from rq import Queue

from app.config import get_settings

QUEUE_NAME = "trivio"


def get_redis() -> Redis:
    return Redis.from_url(get_settings().redis_url)


def get_queue() -> Queue:
    return Queue(QUEUE_NAME, connection=get_redis())


def ping_redis() -> bool:
    try:
        return bool(get_redis().ping())
    except Exception:
        return False


# ----- jobs -----

def ping_job(message: str = "pong") -> dict:
    """Sample job: proves a worker picks jobs up and returns results."""
    time.sleep(1)
    return {"message": message, "finished_at": time.time()}


def llm_ping_job() -> dict:
    """Sample job: one tiny AI call from the worker, to check the key end to end."""
    from app.llm import get_llm

    llm = get_llm()
    start = time.perf_counter()
    reply = llm.generate("Reply with exactly: Trivio is ready.", effort="low", max_tokens=2000)
    return {
        "provider": llm.provider,
        "model": llm.model,
        "reply": reply.strip(),
        "seconds": round(time.perf_counter() - start, 2),
    }


def parse_resume_job(resume_id: str) -> dict:
    """Reads the stored PDF, asks the AI for a structured profile, saves it on the resume row."""
    import logging
    import uuid
    from datetime import UTC, datetime
    from pathlib import Path

    from app.db import SessionLocal
    from app.models import Resume, ResumeStatus, User
    from app.resume import MIN_TEXT_CHARS, extract_text, parse_resume

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        resume = db.get(Resume, uuid.UUID(resume_id))
        if resume is None:
            return {"error": "resume not found"}
        start = time.perf_counter()
        try:
            pdf = Path(resume.stored_path).read_bytes()
            text = extract_text(pdf)
            resume.raw_text = text if len(text) >= MIN_TEXT_CHARS else None
            profile = parse_resume(pdf, text)
        except Exception:
            log.exception("Resume parsing failed for %s", resume_id)
            resume.status = ResumeStatus.FAILED
            resume.error = "We couldn't read this resume. Try another PDF, or export it again from your editor."
            db.commit()
            raise

        resume.parsed = profile.model_dump()
        resume.status = ResumeStatus.READY
        resume.error = None
        resume.parsed_at = datetime.now(UTC)
        user = db.get(User, resume.user_id)
        if user is not None:
            user.name = profile.name
            user.target_role = profile.target_role
        db.commit()
        return {"resume_id": resume_id, "seconds": round(time.perf_counter() - start, 1),
                "skills": len(profile.skills), "projects": len(profile.projects)}
    finally:
        db.close()
