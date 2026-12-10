"""Profile/resume endpoint checks that don't call the AI. Need `docker compose up -d`."""

from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_profile_returns_shape():
    r = client.get("/profile")
    assert r.status_code == 200
    body = r.json()
    for key in ("name", "resume", "skills", "projects", "experience", "education", "achievements"):
        assert key in body


def test_upload_rejects_non_pdf():
    r = client.post("/resume", files={"file": ("notes.txt", b"hello, not a pdf", "text/plain")})
    assert r.status_code == 415


def test_upload_rejects_large_file():
    big = b"%PDF-" + b"0" * (10 * 1024 * 1024)
    r = client.post("/resume", files={"file": ("big.pdf", big, "application/pdf")})
    assert r.status_code == 413
