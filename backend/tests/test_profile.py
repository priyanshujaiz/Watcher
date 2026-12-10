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


def test_github_rejects_bad_username():
    r = client.post("/github", json={"username": "not a valid name!"})
    assert r.status_code == 422


def test_profile_has_github_and_bank_fields():
    body = client.get("/profile").json()
    assert "github" in body and "question_bank" in body


def test_interview_rejects_unknown_category():
    r = client.post("/interviews", json={"category": "cooking", "persona": "senior"})
    assert r.status_code == 422


def test_interview_404_for_unknown_id():
    r = client.get("/interviews/00000000-0000-0000-0000-000000000000")
    assert r.status_code == 404


def test_progress_shape():
    body = client.get("/progress").json()
    assert "topics" in body and "categories" in body
    scores = [t["score"] for t in body["topics"]]
    assert scores == sorted(scores)  # weakest first
