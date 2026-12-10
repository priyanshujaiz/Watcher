"""App settings, read from environment variables and backend/.env (never committed)."""

from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

BACKEND_DIR = Path(__file__).resolve().parent.parent


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=BACKEND_DIR / ".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_name: str = "Trivio API"
    environment: str = "development"

    # Infrastructure (docker-compose.yml)
    database_url: str = "postgresql+psycopg://trivio:trivio@127.0.0.1:5433/trivio"
    redis_url: str = "redis://127.0.0.1:6379/0"

    # ---- AI provider: "openai" or "claude" ----
    llm_provider: str = "openai"

    # OpenAI. Key in backend/.env as OPENAI_API_KEY=...
    openai_api_key: str | None = None
    openai_model: str = "gpt-6.2-sol"        # analysis, question banks, reports
    openai_live_model: str = "gpt-6-luna"    # live interview loop (fast + cheap)
    openai_live_effort: str = "none"         # measured: ~0.5s to first word (vs ~7s at "low")

    # GitHub (optional): raises the public API limit from 60 to 5,000 requests/hour.
    github_token: str | None = None

    # Claude. Key in backend/.env as ANTHROPIC_API_KEY=...
    anthropic_api_key: str | None = None
    claude_model: str = "claude-opus-5-5"
    claude_live_model: str = "claude-opus-5-5"
    claude_live_effort: str = "low"          # lowest level Claude Opus 5.5 accepts

    @property
    def llm_live_effort(self) -> str:
        return self.openai_live_effort if self.llm_provider == "openai" else self.claude_live_effort

    @property
    def llm_model(self) -> str:
        return self.openai_model if self.llm_provider == "openai" else self.claude_model

    @property
    def llm_live_model(self) -> str:
        return self.openai_live_model if self.llm_provider == "openai" else self.claude_live_model

    @property
    def llm_configured(self) -> bool:
        key = self.openai_api_key if self.llm_provider == "openai" else self.anthropic_api_key
        return bool(key)


@lru_cache
def get_settings() -> Settings:
    return Settings()
