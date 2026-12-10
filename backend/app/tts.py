"""
Text-to-speech for the interviewer's voice (OpenAI gpt-4o-mini-tts, streamed as MP3).

Audio is only ever produced for text the server itself wrote (an interview turn), never for
arbitrary text from a request, so the endpoint can't be used as a free TTS proxy.
"""

from collections.abc import Iterator

from app.config import get_settings

TTS_MODEL = "gpt-4o-mini-tts"


class TTSNotConfigured(RuntimeError):
    pass


def stream_speech(text: str, voice: str, style: str) -> Iterator[bytes]:
    from openai import OpenAI

    key = get_settings().openai_api_key
    if not key:
        raise TTSNotConfigured("Set OPENAI_API_KEY in backend/.env for the interviewer voice")
    client = OpenAI(api_key=key)
    with client.audio.speech.with_streaming_response.create(
        model=TTS_MODEL, voice=voice, input=text, instructions=style, response_format="mp3",
    ) as r:
        yield from r.iter_bytes(8192)
