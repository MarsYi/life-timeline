import os
import shutil
import tempfile
from pathlib import Path

import pytest

_TMP = Path(tempfile.mkdtemp(prefix="lt-test-"))
os.environ["DATABASE_URL"] = f"sqlite:///{(_TMP / 'test.db').as_posix()}"
os.environ["UPLOAD_DIR"] = str(_TMP / "uploads")
os.environ["SCHEDULER_ENABLED"] = "0"
os.environ["APP_PASSWORD"] = "test-pass-123"
os.environ["COOKIE_SECURE"] = "0"
os.environ["PUBLIC_URL"] = "http://testserver"

from fastapi.testclient import TestClient  # noqa: E402

from app.db import Base, SessionLocal, engine  # noqa: E402
from app.main import app  # noqa: E402
from app.security import login_limiter  # noqa: E402
from app.seed import seed_all  # noqa: E402

CSRF = {"X-Requested-With": "life-timeline"}


@pytest.fixture()
def client():
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)
    db = SessionLocal()
    try:
        seed_all(db)
    finally:
        db.close()
    login_limiter._failures.clear()
    upload = _TMP / "uploads"
    if upload.exists():
        shutil.rmtree(upload)
    with TestClient(app) as c:
        yield c


@pytest.fixture()
def auth_client(client):
    r = client.post("/api/auth/login", json={"username": "admin", "password": "test-pass-123"}, headers=CSRF)
    assert r.status_code == 200, r.text
    return client


def pytest_sessionfinish(session, exitstatus):
    shutil.rmtree(_TMP, ignore_errors=True)
