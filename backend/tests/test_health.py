"""Smoke tests. Need `docker compose up -d` running (Postgres + Redis)."""

from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health_reports_services():
    r = client.get("/health")
    assert r.status_code == 200
    body = r.json()
    assert body["status"] == "ok", body
    assert body["database"] is True
    assert body["redis"] is True
    assert "llm_configured" in body


def test_unknown_job_is_404():
    r = client.get("/dev/jobs/does-not-exist")
    assert r.status_code == 404
