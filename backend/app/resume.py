"""
Resume parsing: PDF -> text -> structured profile (via the LLM layer).

The AI is told to copy facts from the resume only (never invent) and to leave out contact
details (phone, email, address): the app has no use for them.
"""

import io
from typing import Literal

from pydantic import BaseModel, Field
from pypdf import PdfReader

# A text PDF of a one-page resume has ~2,000+ characters. Much less means it is probably a scan.
MIN_TEXT_CHARS = 300
MAX_UPLOAD_BYTES = 10 * 1024 * 1024

SkillCategory = Literal[
    "language", "framework", "library", "database", "cloud_devops", "ai_ml", "tool", "concept", "soft_skill",
]


class Skill(BaseModel):
    name: str = Field(description="Skill as written, e.g. 'Kotlin', 'FastAPI', 'System design'")
    category: SkillCategory


class Project(BaseModel):
    name: str
    period: str | None = Field(description="Dates as written, e.g. \"Feb'26 - Apr'26\", or null")
    summary: str = Field(description="One sentence: what it is and what it does")
    tech: list[str] = Field(description="Technologies used, as listed")
    highlights: list[str] = Field(description="Key results and contributions, short, keep numbers")


class Experience(BaseModel):
    role: str
    organization: str
    period: str | None
    highlights: list[str]


class Education(BaseModel):
    degree: str
    institution: str
    year: str | None
    score: str | None = Field(description="CGPA or percentage as written, or null")


class ResumeProfile(BaseModel):
    name: str
    headline: str = Field(description="One line describing the candidate, e.g. 'B.Tech student at IIT Kharagpur building AI products'")
    target_role: str = Field(description="Most likely role they are preparing for, e.g. 'Software Engineer Intern'")
    summary: str = Field(description="Two sentences on strengths, based only on the resume")
    skills: list[Skill]
    projects: list[Project]
    experience: list[Experience]
    education: list[Education]
    achievements: list[str] = Field(description="Awards, competitive programming ratings, positions of responsibility")


SYSTEM_PROMPT = """You extract structured data from resumes for an interview-practice app.
Rules:
- Use only facts written in the resume. Never invent or embellish. If something is missing, use null or an empty list.
- Keep the candidate's own wording for names of projects, companies, technologies and numbers.
- Do not include contact details (phone, email, address, profile URLs).
- Write the name in normal capitalisation (e.g. "Asha Verma", not "ASHA VERMA").
- Skills: concrete technical skills only - programming languages, frameworks, libraries, databases, cloud/devops tools,
  AI/ML techniques, and core CS subjects (e.g. "Data Structures", "System Design"). Take them from the skills section,
  projects and experience. No duplicates, no activities or descriptive phrases (not "load generation", "workflow automation",
  "business intelligence"). Include soft skills only if explicitly listed. At most 40, most important first.
- target_role: infer the most likely role from the overall profile (seniority + focus)."""


# PDF exports (LaTeX especially) use typographic hyphens that look odd in the app.
_CHAR_FIXES = str.maketrans({"‐": "-", "‑": "-", "‒": "-", "–": "-", " ": " "})


def extract_text(pdf_bytes: bytes) -> str:
    reader = PdfReader(io.BytesIO(pdf_bytes))
    text = "\n".join((page.extract_text() or "") for page in reader.pages)
    return text.translate(_CHAR_FIXES).strip()


def looks_like_pdf(data: bytes) -> bool:
    return data[:5] == b"%PDF-"


def parse_resume(pdf_bytes: bytes, text: str) -> ResumeProfile:
    """
    Text PDFs send the extracted text; scanned PDFs send the PDF itself so the model can read it.

    Uses the fast model: on a real resume gpt-6-luna was both quickest (~10s vs ~21s) and the most
    complete of gpt-6.2-sol / gpt-6.1-terra / gpt-6-luna. Extraction doesn't need deep reasoning.
    """
    from app.llm import get_llm

    llm = get_llm()
    opts = {"system": SYSTEM_PROMPT, "model": llm.live_model, "effort": llm.live_effort}
    if len(text) >= MIN_TEXT_CHARS:
        profile = llm.structured(f"Resume text:\n\n{text}", ResumeProfile, **opts)
    else:
        profile = llm.structured("The attached PDF is the candidate's resume.", ResumeProfile, pdf=pdf_bytes, **opts)
    return _dedupe_skills(profile)


def _dedupe_skills(profile: ResumeProfile) -> ResumeProfile:
    seen: set[str] = set()
    unique = []
    for skill in profile.skills:
        key = skill.name.strip().lower()
        if key and key not in seen:
            seen.add(key)
            unique.append(skill)
    profile.skills = unique
    return profile
