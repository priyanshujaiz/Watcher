import random

from app.interview import MAIN_QUESTIONS, make_plan, opening_line, single_question


def test_follow_up_keeps_only_first_question():
    text = "A list leaves it unclear. What would you do with it? How would you start?"
    assert single_question(text) == "A list leaves it unclear. What would you do with it?"
    assert single_question("Why Redis?") == "Why Redis?"


def bank(n: int = 10) -> list[dict]:
    levels = ["easy"] * 4 + ["medium"] * 4 + ["hard"] * 2
    return [
        {"question": f"Q{i}?", "topic": f"T{i}", "difficulty": levels[i % len(levels)], "source": "General",
         "expected_points": ["a"], "follow_ups": ["b?"]}
        for i in range(n)
    ]


def questions(plan: list[dict]) -> list[str]:
    return [q["question"] for q in plan]


def test_plan_mixes_difficulty_easiest_first():
    plan = make_plan(bank(), rng=random.Random(1))
    levels = [q["difficulty"] for q in plan]
    assert len(plan) == MAIN_QUESTIONS
    assert levels == sorted(levels, key=["easy", "medium", "hard"].index)
    assert levels.count("easy") == 1 and levels.count("medium") == 3 and levels.count("hard") == 1


def test_level_changes_the_mix():
    easy = [q["difficulty"] for q in make_plan(bank(), rng=random.Random(4), level="easy")]
    hard = [q["difficulty"] for q in make_plan(bank(), rng=random.Random(4), level="hard")]
    assert "hard" not in easy and easy.count("easy") == 3
    assert "easy" not in hard and hard.count("hard") == 2   # the bank only has 2 hard: medium fills in


def test_job_match_drops_invented_quotes_and_caps_edits():
    from app.job_match import JobMatchResult, Suggestion, tidy

    resume = "Built a FastAPI service handling 6,000 events per second with Kafka and Redis."
    s = lambda cur: Suggestion(section="X", current=cur, suggested="y", reason="r", keywords=[])  # noqa: E731
    r = JobMatchResult(role="SDE", company=None, score_before=50, score_after=40, summary="", matched=[], missing=[],
                       suggestions=[s("Built a FastAPI service handling 6,000 events per second"),
                                    s("Led a team of 12 engineers at Google")] + [s("")] * 6, gaps=[])
    out = tidy(r, resume)
    assert len(out.suggestions) == 5 and out.suggestions[0].current.startswith("Built")
    assert all("Google" not in x.current for x in out.suggestions)
    assert out.score_after >= out.score_before


def test_second_interview_uses_fresh_questions():
    first = questions(make_plan(bank(), rng=random.Random(2)))
    second = questions(make_plan(bank(), {q: 1 for q in first}, rng=random.Random(2)))
    assert not set(first) & set(second)


def test_used_up_bank_brings_back_least_asked():
    b = bank()
    asked = {q["question"]: 2 for q in b}
    asked["Q3?"] = 1
    assert "Q3?" in questions(make_plan(b, asked, rng=random.Random(3)))


def test_small_bank_uses_everything():
    assert len(make_plan(bank(3))) == 3


def test_opening_line_names_interviewer_once():
    line = opening_line("Asha", "intern", "dsa", "Q?", 5)
    assert "internship interviewer today" in line and "interviewer interviewer" not in line
