"""Interview report: an honest, evidence-based evaluation written after the interview."""

from pydantic import BaseModel, Field

from app.interview import CATEGORY_LABELS, persona

AXES = ("Technical correctness", "Depth of understanding", "Communication", "Problem solving")


class Axis(BaseModel):
    name: str = Field(description=f"One of: {', '.join(AXES)}")
    score: int = Field(description="0-100")
    comment: str = Field(description="One sentence explaining the score, referring to what was said")


class Improvement(BaseModel):
    concept: str = Field(description="Short name of the concept or skill, e.g. 'Cache invalidation'")
    tip: str = Field(description="One or two sentences: what to say or do differently next time")


class QuestionReview(BaseModel):
    question: str
    answer_summary: str = Field(description="One sentence: what the candidate actually said")
    score: int = Field(description="0-100")
    went_well: str | None = Field(description="What was good, or null")
    missed: list[str] = Field(description="Key points the answer missed (from the expected points)")
    better_answer: str = Field(description="2-3 sentences showing how a strong answer would sound")


class WeakTopic(BaseModel):
    topic: str = Field(description="Short topic tag, e.g. 'Kafka consumer groups', 'Graph BFS'")
    score: int = Field(description="0-100, how well the candidate handled it")


class InterviewReport(BaseModel):
    overall: int = Field(description="0-100 overall score")
    verdict: str = Field(description="2-4 words, e.g. 'Strong answer set', 'Getting there', 'Needs practice'")
    summary: str = Field(description="Two sentences on overall performance")
    axes: list[Axis]
    strengths: list[str] = Field(description="2-3 specific strengths, citing what they said")
    improvements: list[Improvement] = Field(description="2-3 most important things to improve")
    questions: list[QuestionReview]
    topics: list[WeakTopic] = Field(
        description="One entry per question answered, using that question's Topic tag exactly as given; "
                    "used to track weak areas across interviews"
    )


SYSTEM_PROMPT = f"""You are an experienced interviewer writing a candid evaluation of a mock interview.
Score honestly against the expected points; do not inflate. Very short or "I don't know" answers score low.
Base every judgement on what the candidate actually said in the transcript. Speak to the candidate as "you".
Score these axes exactly: {', '.join(AXES)}.
Score bands: 85+ excellent, 70-84 good, 50-69 fair, below 50 needs work."""


def build_report(category: str, persona_id: str, plan: list[dict], turns: list[dict],
                 hints: list[dict] | None = None) -> InterviewReport:
    from app.llm import get_llm

    hinted: dict[int, str] = {}
    for h in hints or []:  # a question and its follow-up may each have had a hint
        hinted[h["q"]] = f"{hinted[h['q']]}\" and \"{h['text']}" if h["q"] in hinted else h["text"]
    lines = []
    for i, q in enumerate(plan):
        qt = [t for t in turns if t.get("q") == i]
        if not qt:
            continue
        lines.append(f"\n### Question {i + 1} (Topic: {q['topic']}): {q['question']}\n"
                     f"Expected points: {'; '.join(q['expected_points'])}")
        if i in hinted:
            lines.append(f"(The candidate asked for a hint on this question: \"{hinted[i]}\". Note it in "
                         f"went_well/missed and score the parts the hint gave away a little lower.)")
        for t in qt:
            who = "Interviewer" if t["role"] == "interviewer" else "Candidate"
            lines.append(f"{who}: {t['text']}")
    prompt = (f"Interview type: {CATEGORY_LABELS.get(category, category)}, with a {persona(persona_id)['title']}.\n"
              f"Transcript by question:{''.join(chr(10) + l for l in lines)}")
    return get_llm().structured(prompt, InterviewReport, system=SYSTEM_PROMPT, effort="low", max_tokens=12000)
