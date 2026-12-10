from datetime import date, timedelta

from app import opensource as oss
from app.github import RepoProfile
from app.quests import pick_repo, repo_full_name, streaks

D = date(2026, 12, 10)


def days(*offsets: int) -> set:
    return {D - timedelta(days=o) for o in offsets}


def test_streak_counts_consecutive_days_up_to_today():
    assert streaks(days(0, 1, 2), D) == (3, 3)


def test_streak_survives_until_today_is_done():
    assert streaks(days(1, 2), D) == (2, 2)      # yesterday + before: still alive today


def test_streak_breaks_after_a_missed_day():
    assert streaks(days(2, 3, 4, 5), D) == (0, 4)


def test_no_quests():
    assert streaks(set(), D) == (0, 0)


def test_github_owner_from_gsoc_links():
    assert oss.github_owner("https://github.com/eclipse-sw360/sw360") == "eclipse-sw360"
    assert oss.github_owner("https://github.com/numpy") == "numpy"
    assert oss.github_owner("https://gitlab.com/inkscape/inkscape") is None
    assert oss.github_owner(None) is None


def repo(name: str) -> RepoProfile:
    return RepoProfile(name=name, url=f"https://github.com/me/{name}", summary="", stack=[], architecture="",
                       notable_decisions=[], interview_angles=[])


def test_quest_repo_rotates_to_least_used():
    repos = [repo("a"), repo("b"), repo("c")]
    assert pick_repo(repos, {}).name == "a"
    assert pick_repo(repos, {"me/a": 2, "me/b": 1}).name == "c"
    assert repo_full_name("https://github.com/me/Watcher.git") == "me/Watcher"


def test_beginner_labels():
    assert oss.is_beginner_friendly(["good first issue"])
    assert oss.is_beginner_friendly(["Good-First-Issue", "bug"])
    assert not oss.is_beginner_friendly(["bug", "performance"])


def test_org_search_ranks_name_then_tags(monkeypatch):
    def org(slug, name, tags, tagline=""):
        return oss.GSoCOrg(slug=slug, name=name, tagline=tagline, logo_url=None, website_url=None, tech_tags=tags,
                           topic_tags=[], owner=slug, ideas_link=None, year=2026)

    monkeypatch.setattr(oss, "orgs", lambda: [org("a", "Alpha", ["python"]), org("p", "PyData", ["c"]),
                                              org("z", "Zed", ["rust"])])
    assert [o.slug for o in oss.search("py")] == ["p", "a"]
    assert [o.slug for o in oss.search("rust")] == ["z"]
    assert len(oss.search("")) == 3
