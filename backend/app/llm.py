"""
One place for every Claude call.

Three ways to call the model:
- generate()   -> full text answer
- stream()     -> text chunks as they arrive (live interview, Phase 6/8)
- structured() -> a validated Pydantic object (resume parsing, question banks, reports)

Refusal fallbacks are on by default: if the model declines for a safety reason, the API
re-runs the same request on a fallback model inside the same call.
"""

from collections.abc import Iterator
from typing import TypeVar

import anthropic
from pydantic import BaseModel

from app.config import get_settings

T = TypeVar("T", bound=BaseModel)

_FALLBACK_BETA = "server-side-fallback-2026-07-01"


class LLMNotConfigured(RuntimeError):
    pass


class LLMRefused(RuntimeError):
    pass


class LLM:
    def __init__(self) -> None:
        s = get_settings()
        if not s.anthropic_api_key:
            raise LLMNotConfigured("Set ANTHROPIC_API_KEY in backend/.env")
        self._client = anthropic.Anthropic(api_key=s.anthropic_api_key)
        self.model = s.llm_model
        self.live_model = s.llm_live_model
        self.live_effort = s.llm_live_effort

    def _common(self, model: str | None, effort: str) -> dict:
        return {
            "model": model or self.model,
            "betas": [_FALLBACK_BETA],
            "fallbacks": "default",
            "output_config": {"effort": effort},
        }

    @staticmethod
    def _check(message) -> None:
        if message.stop_reason == "refusal":
            raise LLMRefused(getattr(message.stop_details, "explanation", None) or "Request declined")

    def generate(
        self,
        prompt: str,
        *,
        system: str | None = None,
        model: str | None = None,
        effort: str = "medium",
        max_tokens: int = 16000,
    ) -> str:
        kwargs = self._common(model, effort)
        if system:
            kwargs["system"] = system
        message = self._client.beta.messages.create(
            max_tokens=max_tokens,
            messages=[{"role": "user", "content": prompt}],
            **kwargs,
        )
        self._check(message)
        return "".join(b.text for b in message.content if b.type == "text")

    def stream(
        self,
        messages: list[dict],
        *,
        system: str | None = None,
        model: str | None = None,
        effort: str | None = None,
        max_tokens: int = 4000,
    ) -> Iterator[str]:
        """Yields text as it is generated. Defaults to the live-interview model and effort."""
        kwargs = self._common(model or self.live_model, effort or self.live_effort)
        if system:
            kwargs["system"] = system
        with self._client.beta.messages.stream(max_tokens=max_tokens, messages=messages, **kwargs) as s:
            yield from s.text_stream
            self._check(s.get_final_message())

    def structured(
        self,
        prompt: str,
        schema: type[T],
        *,
        system: str | None = None,
        model: str | None = None,
        effort: str = "medium",
        max_tokens: int = 16000,
    ) -> T:
        kwargs = self._common(model, effort)
        if system:
            kwargs["system"] = system
        message = self._client.beta.messages.parse(
            max_tokens=max_tokens,
            messages=[{"role": "user", "content": prompt}],
            output_format=schema,
            **kwargs,
        )
        self._check(message)
        return message.parsed_output


_llm: LLM | None = None


def get_llm() -> LLM:
    """Shared client, created on first use (so the API can start without a key)."""
    global _llm
    if _llm is None:
        _llm = LLM()
    return _llm
