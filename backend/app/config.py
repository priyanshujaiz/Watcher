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

    # Claude. Put your key in backend/.env as ANTHROPIC_API_KEY=...
    anthropic_api_key: str | None = None
    # Strong model for resume/GitHub analysis, question banks and reports.
    llm_model: str = "claude-opus-5-5"
    # Model + effort for the live interview loop (tuned for latency in Phase 8).
    llm_live_model: str = "claude-opus-5-5"
    llm_live_effort: str = "low"

    @property
    def llm_configured(self) -> bool:
        return bool(self.anthropic_api_key)


@lru_cache
def get_settings() -> Settings:
    return Settings()
