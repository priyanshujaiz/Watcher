"""
One place for every AI call. Pick the provider with LLM_PROVIDER in backend/.env
("openai" or "claude"); the rest of the app never imports a provider SDK directly.

Three ways to call the model:
- generate()   -> full text answer
- stream()     -> text chunks as they arrive (live interview, Phase 6/8)
- structured() -> a validated Pydantic object (resume parsing, question banks, reports)

`effort` is "low" | "medium" | "high": how much the model reasons before answering.
"""

import base64
from abc import ABC, abstractmethod
from collections.abc import Callable, Iterator
from typing import TypeVar

from pydantic import BaseModel

from app.config import get_settings

T = TypeVar("T", bound=BaseModel)


class LLMNotConfigured(RuntimeError):
    pass


class LLMRefused(RuntimeError):
    pass


class LLM(ABC):
    provider: str
    model: str        # strong model: analysis, question banks, reports
    live_model: str   # fast model: live interview turns
    live_effort: str

    def warm(self) -> None:
        """Optional: prepare the connection before a latency-sensitive call."""

    @abstractmethod
    def generate(self, prompt: str, *, system: str | None = None, model: str | None = None,
                 effort: str = "medium", max_tokens: int = 16000, timeout: float | None = None) -> str:
        """timeout: seconds before giving up (no retries), for calls the user is waiting on."""

    @abstractmethod
    def stream(self, messages: list[dict], *, system: str | None = None, model: str | None = None,
               effort: str | None = None, max_tokens: int = 4000) -> Iterator[str]:
        """messages: [{"role": "user" | "assistant", "content": "..."}]. Defaults to the live model."""

    @abstractmethod
    def structured(self, prompt: str, schema: type[T], *, system: str | None = None,
                   model: str | None = None, effort: str = "medium", max_tokens: int = 16000,
                   pdf: bytes | None = None, on_text: Callable[[str], None] | None = None) -> T:
        """
        pdf: optional PDF file sent alongside the prompt (e.g. a scanned resume).
        on_text: optional callback with the JSON written so far, to act on early fields (where supported).
        """


# ---------------------------------------------------------------- OpenAI (Responses API)

class OpenAILLM(LLM):
    provider = "openai"

    def __init__(self) -> None:
        from openai import OpenAI

        s = get_settings()
        if not s.openai_api_key:
            raise LLMNotConfigured("Set OPENAI_API_KEY in backend/.env")
        self._client = OpenAI(api_key=s.openai_api_key)
        self.model, self.live_model, self.live_effort = s.openai_model, s.openai_live_model, s.llm_live_effort

    @staticmethod
    def _refusal(response) -> str | None:
        for item in response.output or []:
            for part in getattr(item, "content", None) or []:
                if getattr(part, "type", None) == "refusal":
                    return part.refusal
        return None

    def warm(self) -> None:
        """Opens the HTTPS connection in the background (no tokens used), so the first live call
        of an interview doesn't pay for the handshake."""
        import threading

        threading.Thread(target=lambda: self._client.models.retrieve(self.live_model), daemon=True).start()

    def generate(self, prompt, *, system=None, model=None, effort="medium", max_tokens=16000, timeout=None):
        client = self._client.with_options(timeout=timeout, max_retries=0) if timeout else self._client
        r = client.responses.create(
            model=model or self.model,
            instructions=system,
            input=prompt,
            reasoning={"effort": effort},
            max_output_tokens=max_tokens,
        )
        if (why := self._refusal(r)) is not None:
            raise LLMRefused(why)
        return r.output_text

    def stream(self, messages, *, system=None, model=None, effort=None, max_tokens=4000):
        with self._client.responses.stream(
            model=model or self.live_model,
            instructions=system,
            input=messages,
            reasoning={"effort": effort or self.live_effort},
            max_output_tokens=max_tokens,
        ) as s:
            for event in s:
                if event.type == "response.output_text.delta":
                    yield event.delta
            if (why := self._refusal(s.get_final_response())) is not None:
                raise LLMRefused(why)

    def structured(self, prompt, schema, *, system=None, model=None, effort="medium", max_tokens=16000, pdf=None,
                   on_text=None):
        if pdf is not None:
            data = base64.standard_b64encode(pdf).decode()
            input_ = [{"role": "user", "content": [
                {"type": "input_file", "filename": "document.pdf", "file_data": f"data:application/pdf;base64,{data}"},
                {"type": "input_text", "text": prompt},
            ]}]
        else:
            input_ = prompt
        kwargs = dict(model=model or self.model, instructions=system, input=input_, text_format=schema,
                      reasoning={"effort": effort}, max_output_tokens=max_tokens)
        if on_text is None:
            r = self._client.responses.parse(**kwargs)
        else:
            # Stream the JSON as it is written so the caller can act on early fields.
            text = ""
            with self._client.responses.stream(**kwargs) as s:
                for ev in s:
                    if ev.type == "response.output_text.delta":
                        text += ev.delta
                        on_text(text)
                r = s.get_final_response()
        if r.output_parsed is None:
            raise LLMRefused(self._refusal(r) or "No structured output returned")
        return r.output_parsed


# ---------------------------------------------------------------- Claude (Anthropic API)

_FALLBACK_BETA = "server-side-fallback-2026-07-01"


class ClaudeLLM(LLM):
    """Refusal fallbacks are on: a declined request is re-run on a fallback model in the same call."""

    provider = "claude"

    def __init__(self) -> None:
        import anthropic

        s = get_settings()
        if not s.anthropic_api_key:
            raise LLMNotConfigured("Set ANTHROPIC_API_KEY in backend/.env")
        self._client = anthropic.Anthropic(api_key=s.anthropic_api_key)
        self.model, self.live_model, self.live_effort = s.claude_model, s.claude_live_model, s.llm_live_effort

    def _common(self, model, effort, system) -> dict:
        kwargs = {
            "model": model or self.model,
            "betas": [_FALLBACK_BETA],
            "fallbacks": "default",
            "output_config": {"effort": effort},
        }
        if system:
            kwargs["system"] = system
        return kwargs

    @staticmethod
    def _check(message) -> None:
        if message.stop_reason == "refusal":
            raise LLMRefused(getattr(message.stop_details, "explanation", None) or "Request declined")

    def generate(self, prompt, *, system=None, model=None, effort="medium", max_tokens=16000, timeout=None):
        client = self._client.with_options(timeout=timeout, max_retries=0) if timeout else self._client
        m = client.beta.messages.create(
            max_tokens=max_tokens, messages=[{"role": "user", "content": prompt}],
            **self._common(model, effort, system),
        )
        self._check(m)
        return "".join(b.text for b in m.content if b.type == "text")

    def stream(self, messages, *, system=None, model=None, effort=None, max_tokens=4000):
        kwargs = self._common(model or self.live_model, effort or self.live_effort, system)
        with self._client.beta.messages.stream(max_tokens=max_tokens, messages=messages, **kwargs) as s:
            yield from s.text_stream
            self._check(s.get_final_message())

    def structured(self, prompt, schema, *, system=None, model=None, effort="medium", max_tokens=16000, pdf=None,
                   on_text=None):
        # on_text (early partial output) is not used here: the result arrives in one piece.
        content = prompt
        if pdf is not None:
            content = [
                {"type": "document", "source": {"type": "base64", "media_type": "application/pdf",
                                                "data": base64.standard_b64encode(pdf).decode()}},
                {"type": "text", "text": prompt},
            ]
        m = self._client.beta.messages.parse(
            max_tokens=max_tokens, messages=[{"role": "user", "content": content}],
            output_format=schema, **self._common(model, effort, system),
        )
        self._check(m)
        return m.parsed_output


# ---------------------------------------------------------------- factory

_llm: LLM | None = None


def get_llm() -> LLM:
    """Shared client for the configured provider, created on first use."""
    global _llm
    if _llm is None:
        provider = get_settings().llm_provider
        if provider == "openai":
            _llm = OpenAILLM()
        elif provider == "claude":
            _llm = ClaudeLLM()
        else:
            raise LLMNotConfigured(f"Unknown LLM_PROVIDER '{provider}' (use 'openai' or 'claude')")
    return _llm
