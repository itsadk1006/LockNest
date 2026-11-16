"""
LockNest Recovery Backend - Database Base & Session Management
"""

from sqlalchemy import create_engine, inspect, text
from sqlalchemy.orm import declarative_base, sessionmaker, scoped_session

Base = declarative_base()

_engine = None
_session_factory = None
db_session = scoped_session(lambda: _session_factory())


def _migrate_db(engine):
    """
    Non-destructively migrates existing databases to include newly added columns.
    Ensures existing SQLite installations receive the 'idempotency_key' column and index.
    """
    try:
        with engine.begin() as conn:
            inspector = inspect(conn)
            tables = inspector.get_table_names()
            if "recovery_authorizations" in tables:
                columns = [col["name"] for col in inspector.get_columns("recovery_authorizations")]
                if "idempotency_key" not in columns:
                    conn.execute(text("ALTER TABLE recovery_authorizations ADD COLUMN idempotency_key VARCHAR(64)"))
                    conn.execute(
                        text("CREATE INDEX IF NOT EXISTS ix_recovery_authorizations_idempotency_key ON recovery_authorizations (idempotency_key)")
                    )
    except Exception:
        # Prevent migration check failure from interrupting initialization if table is newly created
        pass


def init_db(database_url: str):
    """Initializes the database engine and creates all tables."""
    global _engine, _session_factory
    # SQLite thread handling
    connect_args = {"check_same_thread": False} if database_url.startswith("sqlite") else {}
    _engine = create_engine(database_url, connect_args=connect_args, pool_pre_ping=True)
    _session_factory = sessionmaker(autocommit=False, autoflush=False, bind=_engine)
    db_session.remove()
    Base.metadata.create_all(bind=_engine)
    _migrate_db(_engine)
    return _engine


def get_db():
    """Contextual session generator for route handlers and services."""
    return db_session
