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
        user_id = str(resume.user_id)
        result = {"resume_id": resume_id, "seconds": round(time.perf_counter() - start, 1),
                  "skills": len(profile.skills), "projects": len(profile.projects)}
    finally:
        db.close()
    # New resume -> new questions.
    get_queue().enqueue(build_question_bank_job, user_id, job_timeout=300)
    return result


def _ready_resume_profile(db, user_id):
    """Latest successfully parsed resume for a user, as a ResumeProfile (or None)."""
    from sqlalchemy import select

    from app.models import Resume, ResumeStatus
    from app.resume import ResumeProfile

    r = db.scalar(
        select(Resume).where(Resume.user_id == user_id, Resume.status == ResumeStatus.READY)
        .order_by(Resume.created_at.desc()).limit(1)
    )
    return ResumeProfile.model_validate(r.parsed) if r is not None and r.parsed else None


def analyse_github_job(user_id: str) -> dict:
    """Analyses the user's public repos, saves the repo profiles, then rebuilds the question bank."""
    import logging
    import uuid
    from datetime import UTC, datetime

    from sqlalchemy import select

    from app.db import SessionLocal
    from app.github import GitHubError, analyse_user
    from app.models import GitHubAccount, ResumeStatus

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        uid = uuid.UUID(user_id)
        account = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == uid))
        if account is None:
            return {"error": "no account"}
        resume = _ready_resume_profile(db, uid)
        start = time.perf_counter()
        try:
            repos = analyse_user(account.username, [p.name for p in resume.projects] if resume else [])
        except GitHubError as e:
            account.status, account.error = ResumeStatus.FAILED, str(e)
            db.commit()
            return {"error": str(e)}
        except Exception:
            log.exception("GitHub analysis failed for %s", account.username)
            account.status, account.error = ResumeStatus.FAILED, "Couldn't analyse this GitHub account. Try again."
            db.commit()
            raise
        account.repos = [r.model_dump() for r in repos]
        account.status, account.error = ResumeStatus.READY, None
        account.analysed_at = datetime.now(UTC)
        db.commit()
    finally:
        db.close()
    get_queue().enqueue(build_question_bank_job, user_id, job_timeout=300)
    return {"repos": len(repos), "seconds": round(time.perf_counter() - start, 1)}


def build_question_bank_job(user_id: str, only: list[str] | None = None) -> dict:
    """
    Generates every category (or just [only]) in parallel; each is saved as soon as it is ready.
    Categories not being rebuilt keep their questions.
    """
    import logging
    import uuid
    from concurrent.futures import ThreadPoolExecutor, as_completed
    from datetime import UTC, datetime

    from sqlalchemy import select

    from app.db import SessionLocal
    from app.github import RepoProfile
    from app.models import BankStatus, GitHubAccount, QuestionBank, ResumeStatus
    from app.question_bank import CATEGORIES, candidate_context, generate_category

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        uid = uuid.UUID(user_id)
        resume = _ready_resume_profile(db, uid)
        account = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == uid))
        repos = [RepoProfile.model_validate(r) for r in (account.repos or [])] \
            if account is not None and account.status == ResumeStatus.READY else []
        if resume is None and not repos:
            return {"skipped": "no resume or GitHub data"}

        bank = db.scalar(select(QuestionBank).where(QuestionBank.user_id == uid))
        if bank is None:
            bank = QuestionBank(user_id=uid, categories={})
            db.add(bank)
        # Keep old questions visible while new ones generate.
        build = [c for c in (only or CATEGORIES) if c in CATEGORIES]
        bank.categories = {
            **(bank.categories or {}),
            **{c: {**(bank.categories or {}).get(c, {"questions": []}), "status": "generating"} for c in build},
        }
        bank.status, bank.error = BankStatus.GENERATING, None
        bank.updated_at = datetime.now(UTC)
        db.commit()

        context = candidate_context(resume, repos)
        start = time.perf_counter()
        done = failed = 0
        with ThreadPoolExecutor(max_workers=len(build)) as pool:
            futures = {pool.submit(generate_category, c, context): c for c in build}
            for f in as_completed(futures):
                c = futures[f]
                cats = dict(bank.categories)
                try:
                    cats[c] = {"status": "ready", "questions": [q.model_dump() for q in f.result()]}
                    done += 1
                except Exception:
                    log.exception("Question generation failed for %s", c)
                    cats[c] = {**cats[c], "status": "failed"}
                    failed += 1
                bank.categories = cats  # reassign so SQLAlchemy saves the JSONB change
                bank.updated_at = datetime.now(UTC)
                db.commit()

        bank.status = BankStatus.READY if done else BankStatus.FAILED
        bank.error = None if not failed else f"{failed} categor{'y' if failed == 1 else 'ies'} failed"
        db.commit()
        # Record greetings etc. ahead of time (cached on disk; already-recorded ones are skipped).
        try:
            from app.interview import warm_voices
            from app.models import User

            user = db.get(User, uid)   # same name source as the live greeting, so the cache matches
            warm_voices(user.name.split()[0] if user and user.name else None)
        except Exception:
            log.warning("Warming interviewer voices failed", exc_info=True)
        return {"ready": done, "failed": failed, "seconds": round(time.perf_counter() - start, 1)}
    finally:
        db.close()


def build_report_job(interview_id: str) -> dict:
    """Writes the evaluation report for a finished interview."""
    import logging
    import uuid

    from app.db import SessionLocal
    from app.models import Interview
    from app.report import build_report

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        iv = db.get(Interview, uuid.UUID(interview_id))
        if iv is None:
            return {"error": "interview not found"}
        start = time.perf_counter()
        try:
            report = build_report(iv.category, iv.persona, iv.plan, iv.turns, iv.hints)
        except Exception:
            log.exception("Report failed for %s", interview_id)
            iv.report_status = "failed"
            db.commit()
            raise
        iv.report = report.model_dump()
        iv.score = max(0, min(100, report.overall))
        iv.report_status = "ready"
        db.commit()
        return {"score": iv.score, "seconds": round(time.perf_counter() - start, 1)}
    finally:
        db.close()


def build_quest_job(quest_id: str) -> dict:
    """Writes a daily quest from one of the user's repositories."""
    import logging
    import uuid

    from sqlalchemy import select

    from app.db import SessionLocal
    from app.github import GitHubError, RepoProfile
    from app.models import GitHubAccount, Quest, QuestStatus
    from app.quests import make_quest, pick_repo

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        q = db.get(Quest, uuid.UUID(quest_id))
        if q is None:
            return {"error": "quest not found"}
        account = db.scalar(select(GitHubAccount).where(GitHubAccount.user_id == q.user_id))
        repos = [RepoProfile.model_validate(r) for r in (account.repos or [])] if account else []
        if not repos:
            q.status, q.error = QuestStatus.FAILED, "Connect GitHub in Profile to get code quests."
            db.commit()
            return {"error": "no repos"}
        past = db.scalars(select(Quest).where(Quest.user_id == q.user_id, Quest.id != q.id,
                                              Quest.quest.is_not(None))).all()
        used: dict[str, int] = {}
        for p in past:
            used[p.repo] = used.get(p.repo, 0) + 1
        start = time.perf_counter()
        try:
            full, spec, context = make_quest(pick_repo(repos, used), [p.quest["title"] for p in past])
        except GitHubError as e:
            q.status, q.error = QuestStatus.FAILED, str(e)
            db.commit()
            return {"error": str(e)}
        except Exception:
            log.exception("Quest generation failed for %s", quest_id)
            q.status, q.error = QuestStatus.FAILED, "Couldn't prepare today's quest. Try again."
            db.commit()
            raise
        q.repo, q.quest, q.context, q.status = full, spec.model_dump(), context, QuestStatus.OPEN
        db.commit()
        return {"repo": full, "seconds": round(time.perf_counter() - start, 1)}
    finally:
        db.close()


def grade_quest_job(quest_id: str) -> dict:
    """Grades the user's explanation for a quest."""
    import logging
    import uuid
    from datetime import UTC, datetime

    from app.db import SessionLocal
    from app.models import Quest, QuestStatus
    from app.quests import grade

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        q = db.get(Quest, uuid.UUID(quest_id))
        if q is None or not q.answer:
            return {"error": "nothing to grade"}
        try:
            g = grade(q.quest, q.context or "", q.answer)
        except Exception:
            log.exception("Grading failed for %s", quest_id)
            q.status, q.error = QuestStatus.OPEN, "Couldn't grade that. Try submitting again."
            db.commit()
            raise
        q.grade, q.score, q.status, q.error = g.model_dump(), g.score, QuestStatus.DONE, None
        q.completed_at = datetime.now(UTC)
        db.commit()
        return {"score": g.score}
    finally:
        db.close()


def build_job_match_job(match_id: str) -> dict:
    """Compares the latest resume with a job description and stores the suggested edits."""
    import logging
    import uuid

    from sqlalchemy import select

    from app.db import SessionLocal
    from app.job_match import analyse
    from app.models import JobMatch, Resume, ResumeStatus

    log = logging.getLogger("trivio.jobs")
    db = SessionLocal()
    try:
        m = db.get(JobMatch, uuid.UUID(match_id))
        if m is None:
            return {"error": "match not found"}
        resume = db.scalar(select(Resume).where(Resume.user_id == m.user_id, Resume.status == ResumeStatus.READY)
                           .order_by(Resume.created_at.desc()))
        if resume is None or not resume.raw_text:
            m.status, m.error = ResumeStatus.FAILED, "Upload your resume in Profile first."
            db.commit()
            return {"error": "no resume"}
        start = time.perf_counter()
        try:
            result = analyse(resume.raw_text, resume.parsed, m.description)
        except Exception:
            log.exception("Job match failed for %s", match_id)
            m.status, m.error = ResumeStatus.FAILED, "Couldn't analyse this job description. Try again."
            db.commit()
            raise
        m.result, m.status = result.model_dump(), ResumeStatus.READY
        db.commit()
        return {"suggestions": len(result.suggestions), "seconds": round(time.perf_counter() - start, 1)}
    finally:
        db.close()
