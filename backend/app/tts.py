"""
Text-to-speech for the interviewer's voice (OpenAI gpt-4o-mini-tts, MP3).

Built for low latency:
- A turn's speech is split into clips (e.g. the short reaction, then the question). Each clip starts
  generating in the background the moment its text is known, and the audio endpoint streams the
  clips back to back while they are still generating. The app asks for a reply's audio as soon as
  the candidate finishes answering, so the reaction plays while the rest is still being decided.
- Text that repeats (greetings, bank questions, closing lines) is cached on disk, so it plays at once
  the next time. The interview's planned questions are warmed in the background when it starts.
- One shared HTTP client, so each clip reuses an open connection.

Audio is only ever produced for text the server itself wrote, never for arbitrary text from a
request, so the endpoint can't be used as a free TTS proxy.
"""

import hashlib
import logging
import threading
import time
from collections import OrderedDict
from collections.abc import Iterator
from concurrent.futures import Future, ThreadPoolExecutor
from pathlib import Path

from app.config import get_settings

TTS_MODEL = "gpt-4o-mini-tts"
CACHE_DIR = Path(__file__).resolve().parent.parent / "cache" / "tts"
CHUNK = 4096
log = logging.getLogger("trivio.tts")


class TTSNotConfigured(RuntimeError):
    pass


_client = None
_client_lock = threading.Lock()


def _openai():
    global _client
    with _client_lock:
        if _client is None:
            from openai import OpenAI

            key = get_settings().openai_api_key
            if not key:
                raise TTSNotConfigured("Set OPENAI_API_KEY in backend/.env for the interviewer voice")
            _client = OpenAI(api_key=key)
        return _client


class Clip:
    """Audio for one piece of text: generated once in the background, readable while it is generated."""

    def __init__(self, text: str, voice: str, style: str, *, cache: bool):
        self.text = text
        self._chunks: list[bytes] = []
        self._done = False
        self._error: Exception | None = None
        self._cond = threading.Condition()
        self._path = CACHE_DIR / f"{hashlib.sha256(f'{TTS_MODEL}|{voice}|{style}|{text}'.encode()).hexdigest()}.mp3" \
            if cache else None
        if self._path is not None and self._path.exists():
            self._chunks, self._done = [self._path.read_bytes()], True
            return
        client = _openai()  # raises TTSNotConfigured right away, before any thread starts
        threading.Thread(target=self._generate, args=(client, voice, style), daemon=True).start()

    def _generate(self, client, voice: str, style: str) -> None:
        try:
            with client.audio.speech.with_streaming_response.create(
                model=TTS_MODEL, voice=voice, input=self.text, instructions=style, response_format="mp3",
            ) as r:
                for b in r.iter_bytes(CHUNK):
                    with self._cond:
                        self._chunks.append(b)
                        self._cond.notify_all()
            if self._path is not None:
                self._path.parent.mkdir(parents=True, exist_ok=True)
                tmp = self._path.with_suffix(".part")
                tmp.write_bytes(b"".join(self._chunks))
                tmp.replace(self._path)
        except Exception as e:  # noqa: BLE001 - reported to the reader
            log.warning("TTS failed for %r: %s", self.text[:60], e)
            self._error = e
        finally:
            with self._cond:
                self._done = True
                self._cond.notify_all()

    def chunks(self, timeout: float = 30) -> Iterator[bytes]:
        i = 0
        while True:
            with self._cond:
                while i >= len(self._chunks) and not self._done:
                    if not self._cond.wait(timeout):
                        raise TimeoutError("TTS took too long")
                if i < len(self._chunks):
                    b = self._chunks[i]
                    i += 1
                elif self._error is not None and i == 0:
                    raise self._error
                else:
                    return
            yield b


# Clips for cacheable text that are still generating, so two requests for the same text share one.
_inflight: dict[str, Clip] = {}
_inflight_lock = threading.Lock()


def clip(text: str, voice: str, style: str, *, cache: bool = False) -> Clip:
    if not cache:
        return Clip(text, voice, style, cache=False)
    key = f"{voice}|{style}|{text}"
    with _inflight_lock:
        c = _inflight.get(key)
        if c is None or c._done:
            c = Clip(text, voice, style, cache=True)
            if not c._done:
                _inflight[key] = c
            else:
                _inflight.pop(key, None)
        return c


_warm_pool = ThreadPoolExecutor(max_workers=4, thread_name_prefix="tts-warm")


def _warm_one(text: str, voice: str, style: str) -> None:
    try:
        for _ in clip(text, voice, style, cache=True).chunks():   # wait until it is recorded
            pass
    except Exception as e:  # noqa: BLE001 - warming is best effort
        log.info("Warming %r failed: %s", text[:40], e)


def warm(texts: list[str], voice: str, style: str) -> list[Future]:
    """Records (and caches) these clips in the background, 4 at a time, e.g. an interview's questions.
    Already-cached text is skipped. Returns the futures, for callers that want to wait."""
    pending = [t for t in dict.fromkeys(texts) if not _cached(t, voice, style)]
    return [_warm_pool.submit(_warm_one, t, voice, style) for t in pending]


def _cached(text: str, voice: str, style: str) -> bool:
    return (CACHE_DIR / f"{hashlib.sha256(f'{TTS_MODEL}|{voice}|{style}|{text}'.encode()).hexdigest()}.mp3").exists()


class TurnSpeech:
    """
    The clips of one interviewer turn, which may still be arriving: the reaction is added while the
    model is still deciding, the question or follow-up after. Readers stream what exists and wait
    for the rest until the turn is closed.
    """

    def __init__(self) -> None:
        self._clips: list[Clip] = []
        self._closed = False
        self._cond = threading.Condition()

    def add(self, c: Clip) -> None:
        with self._cond:
            self._clips.append(c)
            self._cond.notify_all()

    def close(self) -> None:
        with self._cond:
            self._closed = True
            self._cond.notify_all()

    def stream(self, timeout: float = 30) -> Iterator[bytes]:
        """All clips back to back (MP3 frames join cleanly)."""
        i = 0
        while True:
            with self._cond:
                while i >= len(self._clips) and not self._closed:
                    if not self._cond.wait(timeout):
                        raise TimeoutError("The interviewer's turn took too long")
                if i >= len(self._clips):
                    if i == 0:
                        raise RuntimeError("No speech for this turn")
                    return
                c = self._clips[i]
                i += 1
            yield from c.chunks()


# Speech for interview turns, by (interview id, turn index). Bounded, most recent kept.
_turns: "OrderedDict[tuple[str, int], TurnSpeech]" = OrderedDict()
_turns_cond = threading.Condition()
MAX_TURNS = 64


def open_turn(interview_id, turn: int) -> TurnSpeech:
    """Registers a turn whose clips will be added as they become known."""
    t = TurnSpeech()
    with _turns_cond:
        _turns[(str(interview_id), turn)] = t
        _turns.move_to_end((str(interview_id), turn))
        while len(_turns) > MAX_TURNS:
            _turns.popitem(last=False)
        _turns_cond.notify_all()
    return t


def find_turn(interview_id, turn: int, wait: float = 0) -> TurnSpeech | None:
    """The turn's speech; waits up to [wait] seconds for it to be opened (the app may ask early)."""
    key = (str(interview_id), turn)
    deadline = time.monotonic() + wait
    with _turns_cond:
        while key not in _turns:
            left = deadline - time.monotonic()
            if left <= 0:
                return None
            _turns_cond.wait(left)
        return _turns[key]


def forget_turn(interview_id, turn: int) -> None:
    with _turns_cond:
        _turns.pop((str(interview_id), turn), None)
