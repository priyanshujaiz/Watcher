"""The voice pipeline without calling OpenAI: a fake client streams bytes slowly."""
import threading
import time

import pytest

from app import tts
from app.interview import _REACTION


class FakeResponse:
    def __init__(self, parts: list[bytes], delay: float):
        self.parts, self.delay = parts, delay

    def __enter__(self):
        return self

    def __exit__(self, *a):
        return False

    def iter_bytes(self, _n):
        for p in self.parts:
            time.sleep(self.delay)
            yield p


class FakeClient:
    def __init__(self, delay=0.01):
        self.calls = 0
        self.delay = delay
        outer = self

        class Speech:
            class with_streaming_response:  # noqa: N801 - mirrors the SDK
                @staticmethod
                def create(**kw):
                    outer.calls += 1
                    return FakeResponse([kw["input"].encode()[:3], b"|"], outer.delay)

        class Audio:
            speech = Speech

        self.audio = Audio


@pytest.fixture
def fake(monkeypatch, tmp_path):
    client = FakeClient()
    monkeypatch.setattr(tts, "_client", client)
    monkeypatch.setattr(tts, "CACHE_DIR", tmp_path)
    tts._inflight.clear()
    return client


def test_clips_stream_back_to_back_while_generating(fake):
    turn = tts.open_turn("iv-1", 2)
    turn.add(tts.clip("Hello there", "ash", "calm"))
    turn.add(tts.clip("Question?", "ash", "calm"))
    turn.close()
    assert b"".join(turn.stream()) == b"Hel|Que|"


def test_audio_requested_before_the_reply_exists(fake):
    got = []

    def listener():  # the app asks for turn 4 right after sending its answer
        t = tts.find_turn("iv-2", 4, wait=2)
        got.extend(t.stream())

    th = threading.Thread(target=listener)
    th.start()
    time.sleep(0.05)
    turn = tts.open_turn("iv-2", 4)
    turn.add(tts.clip("Got it.", "ash", "calm"))     # reaction, while the model is still deciding
    time.sleep(0.05)
    turn.add(tts.clip("Next one?", "ash", "calm"))
    turn.close()
    th.join(2)
    assert b"".join(got) == b"Got|Nex|"


def test_unknown_turn_is_not_found(fake):
    assert tts.find_turn("nope", 1, wait=0.01) is None


def test_cacheable_text_is_generated_once(fake):
    a = tts.clip("Same question?", "ash", "calm", cache=True)
    b = tts.clip("Same question?", "ash", "calm", cache=True)   # still generating: shared
    assert a is b
    assert b"".join(a.chunks()) == b"Sam|"
    c = tts.clip("Same question?", "ash", "calm", cache=True)   # now from disk
    assert b"".join(c.chunks()) == b"Sam|"
    assert fake.calls == 1


def test_reader_can_start_before_audio_exists(fake):
    fake.delay = 0.05
    c = tts.clip("Slow", "ash", "calm")
    got = []
    t = threading.Thread(target=lambda: got.extend(c.chunks()))
    t.start()
    t.join(2)
    assert b"".join(got) == b"Slo|"


def test_reaction_is_found_in_partial_json():
    assert _REACTION.search('{"reaction":"got_i') is None
    m = _REACTION.search('{"reaction":"got_it","decis')
    assert m and m.group(1) == "got_it"
