"""
LockNest Recovery Backend - Database Base & Session Management
"""

from sqlalchemy import create_engine
from sqlalchemy.orm import declarative_base, sessionmaker, scoped_session

Base = declarative_base()

_engine = None
_session_factory = None
db_session = scoped_session(lambda: _session_factory())


def init_db(database_url: str):
    """Initializes the database engine and creates all tables."""
    global _engine, _session_factory
    # SQLite thread handling
    connect_args = {"check_same_thread": False} if database_url.startswith("sqlite") else {}
    _engine = create_engine(database_url, connect_args=connect_args, pool_pre_ping=True)
    _session_factory = sessionmaker(autocommit=False, autoflush=False, bind=_engine)
    db_session.remove()
    Base.metadata.create_all(bind=_engine)
    return _engine


def get_db():
    """Contextual session generator for route handlers and services."""
    return db_session
