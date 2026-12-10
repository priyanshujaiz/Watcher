"""
Job match: compares the candidate's resume with one job description and suggests a few precise,
honest edits that make the resume fit the role.

Rules the model must follow:
- At most MAX_SUGGESTIONS edits, most impactful first.
- Every edit rewrites something already in the resume (quoted exactly), using the job's wording
  for things the candidate really did. Nothing is invented: no new tools, numbers, titles or
  experience. Requirements the resume can't honestly meet go in `gaps` instead.
"""

from pydantic import BaseModel, Field

MAX_SUGGESTIONS = 5
MIN_DESCRIPTION = 200          # characters: shorter is unlikely to be a real job description
MAX_DESCRIPTION = 15_000


class Suggestion(BaseModel):
    section: str = Field(description="Where in the resume, e.g. 'Projects · ImpactIQ', 'Experience · NexGrow "
                                     "Digital', 'Skills', 'Summary'")
    current: str = Field(description="The existing line or phrase, copied EXACTLY from the resume text. Empty "
                                     "only when the edit adds a new line built purely from facts already in the "
                                     "resume (e.g. a summary line)")
    suggested: str = Field(description="The replacement text, ready to paste. Same facts, the job's wording")
    reason: str = Field(description="One sentence: which requirement of the job this targets and why it helps")
    keywords: list[str] = Field(description="Job keywords this edit adds or surfaces (1-4)")


class JobMatchResult(BaseModel):
    role: str = Field(description="The job title from the description")
    company: str | None = Field(description="The company, if named")
    score_before: int = Field(description="0-100: how well the resume fits this job as it is now")
    score_after: int = Field(description="0-100: realistic fit after applying the suggestions (no invented "
                                          "qualifications, so gaps still count against it)")
    summary: str = Field(description="1-2 sentences on the fit, speaking to the candidate as 'you'")
    matched: list[str] = Field(description="Up to 10 key requirements the resume already shows, each a short "
                                           "keyword label of 1-3 words (e.g. 'FastAPI', 'Kafka', 'REST APIs')")
    missing: list[str] = Field(description="Up to 8 key requirements the resume does not show yet, each a short "
                                           "keyword label of 1-3 words (e.g. 'Kubernetes', 'Monitoring')")
    suggestions: list[Suggestion] = Field(description=f"3-{MAX_SUGGESTIONS} edits, most impactful first")
    gaps: list[str] = Field(description="Up to 4 requirements that can't be met by rewording because the resume "
                                        "has no evidence for them; one short sentence each on what would close it")


SYSTEM_PROMPT = f"""You are a senior tech recruiter tailoring a candidate's resume to one job description.
Suggest at most {MAX_SUGGESTIONS} high-impact edits, most impactful first.

Hard rules:
- Never invent anything: no new tools, technologies, metrics, titles, employers, dates or experience.
  Only reword, reorder or surface what the resume already says, using the job's terminology for
  things the candidate genuinely did.
- `current` must be copied word for word from the resume text so the candidate can find it.
- If an important requirement has no evidence in the resume, put it in `gaps`, not in an edit.
- Prefer edits that change how strong projects and experience read for THIS job over small skill-list tweaks.
- Keep each suggested line about as long as the original and in resume style (action verb, concrete result).
- Scores are honest: score_after can't exceed what the real experience supports."""


def analyse(resume_text: str, resume_profile: dict | None, description: str) -> JobMatchResult:
    from app.llm import get_llm

    prompt = (
        f"Job description:\n{description.strip()[:MAX_DESCRIPTION]}\n\n"
        f"Resume (full text, quote from this):\n{resume_text.strip()}\n"
    )
    if resume_profile:
        skills = ", ".join(s.get("name", "") for s in resume_profile.get("skills", []))
        prompt += f"\nSkills extracted from the resume: {skills}\n"
    result = get_llm().structured(prompt, JobMatchResult, system=SYSTEM_PROMPT, effort="low", max_tokens=8000)
    return tidy(result, resume_text)


def tidy(result: JobMatchResult, resume_text: str) -> JobMatchResult:
    """Enforces the limits and drops edits whose 'current' text isn't actually in the resume."""
    flat = " ".join(resume_text.split()).lower()
    kept = []
    for s in result.suggestions:
        cur = " ".join(s.current.split())
        if cur and cur.lower() not in flat:
            # Allow small quoting differences (punctuation, trailing words): require most of it to be present.
            words = [w for w in cur.lower().split() if len(w) > 3]
            if not words or sum(w in flat for w in words) / len(words) < 0.8:
                continue
        kept.append(s)
    result.suggestions = kept[:MAX_SUGGESTIONS]
    result.matched = [m for m in result.matched if len(m) <= 32][:10]
    result.missing = [m for m in result.missing if len(m) <= 32][:8]
    result.gaps = result.gaps[:4]
    result.score_before = max(0, min(100, result.score_before))
    result.score_after = max(result.score_before, min(100, result.score_after))
    return result
