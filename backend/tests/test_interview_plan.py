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
    assert levels.count("easy") == 2 and levels.count("medium") == 2 and levels.count("hard") == 1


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
