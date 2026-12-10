"""
Trivio API.

Run (from backend/, venv active):  uvicorn app.main:app --reload --host 0.0.0.0 --port 8000
Docs: http://localhost:8000/docs
"""

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel
from rq.job import Job

from app import jobs
from app.api_interview import progress_router
from app.api_interview import router as interview_router
from app.api_match import router as match_router
from app.api_opensource import router as opensource_router
from app.api_quests import router as quests_router
from app.api_profile import router as profile_router
from app.config import get_settings
from app.db import ping_db

settings = get_settings()
app = FastAPI(title=settings.app_name, version="0.1.0")
app.include_router(profile_router)
app.include_router(interview_router)
app.include_router(progress_router)
app.include_router(match_router)
app.include_router(quests_router)
app.include_router(opensource_router)


class HealthResponse(BaseModel):
    status: str           # "ok" when the database and Redis respond, otherwise "degraded"
    database: bool
    redis: bool
    llm_configured: bool  # True when the selected provider has an API key
    llm_provider: str     # "openai" or "claude"
    llm_model: str
    version: str


@app.get("/health", response_model=HealthResponse)
def health() -> HealthResponse:
    database = ping_db()
    redis = jobs.ping_redis()
    return HealthResponse(
        status="ok" if database and redis else "degraded",
        database=database,
        redis=redis,
        llm_configured=settings.llm_configured,
        llm_provider=settings.llm_provider,
        llm_model=settings.llm_model,
        version=app.version,
    )


# ----- background job checks (dev tools; real job endpoints come with their features) -----

class JobCreated(BaseModel):
    job_id: str


class JobStatus(BaseModel):
    job_id: str
    status: str
    result: dict | None = None
    error: str | None = None


@app.post("/dev/jobs/ping", response_model=JobCreated)
def enqueue_ping(message: str = "pong") -> JobCreated:
    job = jobs.get_queue().enqueue(jobs.ping_job, message)
    return JobCreated(job_id=job.id)


@app.post("/dev/jobs/llm-ping", response_model=JobCreated)
def enqueue_llm_ping() -> JobCreated:
    if not settings.llm_configured:
        raise HTTPException(status_code=503, detail=f"No API key for provider '{settings.llm_provider}' in backend/.env")
    job = jobs.get_queue().enqueue(jobs.llm_ping_job, job_timeout=120)
    return JobCreated(job_id=job.id)


@app.get("/dev/jobs/{job_id}", response_model=JobStatus)
def job_status(job_id: str) -> JobStatus:
    try:
        job = Job.fetch(job_id, connection=jobs.get_redis())
    except Exception:
        raise HTTPException(status_code=404, detail="Job not found")
    status = job.get_status()
    error = None
    if status == "failed":
        latest = job.latest_result()
        error = (latest.exc_string or "").strip().splitlines()[-1] if latest and latest.exc_string else "failed"
    return JobStatus(job_id=job.id, status=status.value, result=job.return_value(), error=error)
