"""
Background jobs (RQ on Redis). Run a worker with:  python -m app.worker

Real jobs arrive in later phases: resume parsing (4), GitHub analysis and question
banks (5), reports (7). Phase 2 ships two jobs that prove the pipeline works.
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
    """Sample job: one tiny Claude call from the worker, to check the key end to end."""
    from app.llm import get_llm

    reply = get_llm().generate("Reply with exactly: Trivio is ready.", effort="low", max_tokens=2000)
    return {"reply": reply.strip()}
