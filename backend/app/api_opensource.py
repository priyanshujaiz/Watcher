"""
Open source (GSoC organisations).

GET    /opensource/orgs?q=          GSoC organisations (search by name or tech), with followed flag
POST   /opensource/follow           {slug} follow an organisation (loads its issues from the past week)
DELETE /opensource/follow/{slug}
GET    /opensource/feed             followed organisations + their issues, newest first
POST   /opensource/check            look for new issues now; returns only the new ones (for notifications)
POST   /opensource/seen             mark every issue as seen
POST   /opensource/issues/{id}/brief   AI "how to start" brief for one issue (cached)
"""

import logging
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, datetime

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel
from sqlalchemy import func, select, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.orm import Session

from app import opensource as oss
from app.db import get_db
from app.demo import get_current_user
from app.github import GitHubError
from app.models import FollowedOrg, OrgIssue, User

router = APIRouter(prefix="/opensource", tags=["open source"])
log = logging.getLogger("trivio.opensource")
MAX_FOLLOWED = 10
FEED_LIMIT = 80


class OrgOut(BaseModel):
    slug: str
    name: str
    tagline: str
    logo_url: str | None
    tech_tags: list[str]
    on_github: bool
    followed: bool
    ideas_link: str | None
    year: int


class FollowIn(BaseModel):
    slug: str


class FollowedOut(BaseModel):
    slug: str
    name: str
    owner: str
    logo_url: str | None
    unseen: int
    last_checked_at: datetime | None


class IssueOut(BaseModel):
    id: uuid.UUID
    org: str                  # organisation name
    org_logo: str | None
    repo: str
    number: int
    title: str
    url: str
    labels: list[str]
    beginner: bool
    opened_at: datetime
    seen: bool


class FeedOut(BaseModel):
    orgs: list[FollowedOut]
    issues: list[IssueOut]
    unseen: int


class CheckOut(BaseModel):
    new: list[IssueOut]
    error: str | None = None


class BriefOut(BaseModel):
    summary: str
    difficulty: str
    skills: list[str]
    where_to_look: list[str]
    steps: list[str]
    comment: str


def _issue_out(i: OrgIssue, org: FollowedOrg) -> IssueOut:
    return IssueOut(id=i.id, org=org.name, org_logo=org.logo_url, repo=i.repo, number=i.number, title=i.title,
                    url=i.url, labels=i.labels or [], beginner=oss.is_beginner_friendly(i.labels or []),
                    opened_at=i.opened_at, seen=i.seen)


def _store(db: Session, user: User, org: FollowedOrg, issues: list[oss.Issue], seen: bool) -> list[uuid.UUID]:
    """Inserts issues not stored yet; returns the ids of the new rows."""
    if not issues:
        return []
    rows = [dict(id=uuid.uuid4(), user_id=user.id, org_id=org.id, github_id=i.github_id, repo=i.repo,
                 number=i.number, title=i.title[:1000], url=i.url, labels=i.labels, opened_at=i.opened_at,
                 seen=seen) for i in issues]
    stmt = insert(OrgIssue).values(rows).on_conflict_do_nothing(constraint="uq_org_issues_user_issue") \
        .returning(OrgIssue.id)
    return list(db.scalars(stmt).all())


def _followed(db: Session, user: User) -> list[FollowedOrg]:
    return list(db.scalars(select(FollowedOrg).where(FollowedOrg.user_id == user.id)
                           .order_by(FollowedOrg.created_at)).all())


@router.get("/orgs", response_model=list[OrgOut])
def list_orgs(q: str | None = None, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> list[OrgOut]:
    try:
        found = oss.search(q)
    except GitHubError as e:
        raise HTTPException(status_code=503, detail=str(e))
    followed = {f.slug for f in _followed(db, user)}
    # Followed first, then organisations whose code is on GitHub (their issues can be tracked).
    found.sort(key=lambda o: (o.slug not in followed, o.owner is None))
    return [OrgOut(slug=o.slug, name=o.name, tagline=o.tagline, logo_url=o.logo_url, tech_tags=o.tech_tags[:6],
                   on_github=o.owner is not None, followed=o.slug in followed, ideas_link=o.ideas_link, year=o.year)
            for o in found]


@router.post("/follow", response_model=FollowedOut)
def follow(body: FollowIn, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> FollowedOut:
    org = oss.find(body.slug)
    if org is None:
        raise HTTPException(status_code=404, detail="Organisation not found.")
    if org.owner is None:
        raise HTTPException(status_code=422, detail=f"{org.name} doesn't host its code on GitHub, so its issues "
                                                    "can't be tracked here.")
    existing = db.scalar(select(FollowedOrg).where(FollowedOrg.user_id == user.id, FollowedOrg.slug == org.slug))
    if existing is None:
        if len(_followed(db, user)) >= MAX_FOLLOWED:
            raise HTTPException(status_code=409, detail=f"You can follow up to {MAX_FOLLOWED} organisations.")
        existing = FollowedOrg(user_id=user.id, slug=org.slug, name=org.name, owner=org.owner, logo_url=org.logo_url)
        db.add(existing)
        db.flush()
        try:
            # The past week's issues show in the feed right away (not notified: they aren't new to you).
            _store(db, user, existing, oss.new_issues(org.owner, oss.first_look_since()), seen=False)
            existing.last_checked_at = datetime.now(UTC)
        except GitHubError as e:
            log.warning("First look at %s failed: %s", org.owner, e)
        db.commit()
    return _followed_out(db, existing)


def _followed_out(db: Session, f: FollowedOrg) -> FollowedOut:
    unseen = db.scalar(select(func.count()).select_from(OrgIssue).where(OrgIssue.org_id == f.id, OrgIssue.seen.is_(False)))
    return FollowedOut(slug=f.slug, name=f.name, owner=f.owner, logo_url=f.logo_url, unseen=unseen or 0,
                       last_checked_at=f.last_checked_at)


@router.delete("/follow/{slug}", status_code=204)
def unfollow(slug: str, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> None:
    f = db.scalar(select(FollowedOrg).where(FollowedOrg.user_id == user.id, FollowedOrg.slug == slug))
    if f is not None:
        db.delete(f)
        db.commit()


@router.get("/feed", response_model=FeedOut)
def feed(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> FeedOut:
    orgs = _followed(db, user)
    by_id = {o.id: o for o in orgs}
    rows = db.scalars(select(OrgIssue).where(OrgIssue.user_id == user.id)
                      .order_by(OrgIssue.opened_at.desc()).limit(FEED_LIMIT)).all()
    issues = [_issue_out(i, by_id[i.org_id]) for i in rows if i.org_id in by_id]
    unseen = db.scalar(select(func.count()).select_from(OrgIssue)
                       .where(OrgIssue.user_id == user.id, OrgIssue.seen.is_(False))) or 0
    return FeedOut(orgs=[_followed_out(db, o) for o in orgs], issues=issues, unseen=unseen)


@router.post("/check", response_model=CheckOut)
def check(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> CheckOut:
    """Looks for issues opened since each organisation was last checked (organisations in parallel)."""
    orgs = _followed(db, user)
    if not orgs:
        return CheckOut(new=[])
    started = datetime.now(UTC)

    def look(o: FollowedOrg):
        try:
            return o, oss.new_issues(o.owner, o.last_checked_at or oss.first_look_since()), None
        except GitHubError as e:
            return o, [], str(e)

    with ThreadPoolExecutor(max_workers=min(4, len(orgs))) as pool:
        results = list(pool.map(look, orgs))
    new_ids: list[uuid.UUID] = []
    error = None
    for o, issues, err in results:
        if err:
            error = err
            continue
        new_ids += _store(db, user, o, issues, seen=False)
        o.last_checked_at = started
    db.commit()
    by_id = {o.id: o for o in orgs}
    rows = db.scalars(select(OrgIssue).where(OrgIssue.id.in_(new_ids)).order_by(OrgIssue.opened_at.desc())).all() \
        if new_ids else []
    return CheckOut(new=[_issue_out(i, by_id[i.org_id]) for i in rows], error=error)


@router.post("/seen", status_code=204)
def mark_seen(db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> None:
    db.execute(update(OrgIssue).where(OrgIssue.user_id == user.id, OrgIssue.seen.is_(False)).values(seen=True))
    db.commit()


@router.post("/issues/{issue_id}/brief", response_model=BriefOut)
def brief(issue_id: uuid.UUID, db: Session = Depends(get_db), user: User = Depends(get_current_user)) -> BriefOut:
    i = db.get(OrgIssue, issue_id)
    if i is None or i.user_id != user.id:
        raise HTTPException(status_code=404, detail="Issue not found.")
    if i.brief is None:
        try:
            i.brief = oss.write_brief(i.repo, i.number).model_dump()
        except GitHubError as e:
            raise HTTPException(status_code=503, detail=str(e))
        except Exception:
            log.exception("Brief failed for %s#%s", i.repo, i.number)
            raise HTTPException(status_code=503, detail="Couldn't write a brief right now. Try again.")
        i.seen = True
        db.commit()
    return BriefOut(**i.brief)
