from sqlalchemy import create_engine, event
from sqlalchemy.orm import DeclarativeBase, sessionmaker

from .config import settings


class Base(DeclarativeBase):
    pass


def _make_engine():
    url = settings.database_url
    kwargs = {"pool_pre_ping": True, "future": True}
    if settings.is_mysql:
        kwargs.update(
            pool_recycle=1800,
            connect_args={"connect_timeout": 10, "init_command": "SET time_zone = '+08:00'"},
        )
    else:
        kwargs.update(connect_args={"check_same_thread": False})
    engine = create_engine(url, **kwargs)
    if not settings.is_mysql:
        @event.listens_for(engine, "connect")
        def _fk_on(dbapi_conn, _record):
            cur = dbapi_conn.cursor()
            cur.execute("PRAGMA foreign_keys=ON")
            cur.close()
    return engine


engine = _make_engine()
SessionLocal = sessionmaker(bind=engine, autoflush=False, autocommit=False, expire_on_commit=False)


def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()


def init_db():
    from . import models  # noqa: F401

    Base.metadata.create_all(bind=engine)
    migrate_lightweight()


def migrate_lightweight():
    """Small additive patches for existing tables (keeps MySQL 5.7 / SQLite happy)."""
    from sqlalchemy import inspect, text

    inspector = inspect(engine)
    patches = {
        "events": {
            "anchor_month": "SMALLINT NULL",
            "anchor_day": "SMALLINT NULL",
            "purchased_on": "DATE NULL",
            "mode": "VARCHAR(16) NOT NULL DEFAULT 'reminder'",
        },
        "notification_logs": {
            "attempts": "INTEGER NOT NULL DEFAULT 0",
            "updated_at": "DATETIME NULL",
        },
    }
    for table, columns in patches.items():
        if not inspector.has_table(table):
            continue
        existing = {c["name"] for c in inspector.get_columns(table)}
        for name, ddl in columns.items():
            if name in existing:
                continue
            try:
                with engine.begin() as conn:
                    conn.execute(text(f"ALTER TABLE {table} ADD COLUMN {name} {ddl}"))
            except Exception:
                pass
