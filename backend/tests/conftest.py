"""
LockNest Backend Test Suite - Pytest Fixtures
"""

import pytest
from unittest.mock import MagicMock
from backend.app import create_app
from backend.config import TestConfig
from backend.models.base import init_db, db_session, Base
from backend.security.rate_limiter import global_rate_limiter
from backend.services.email_service import EmailService


@pytest.fixture(scope="session")
def app():
    """Creates a test application instance."""
    test_app = create_app(TestConfig)
    return test_app


@pytest.fixture(autouse=True)
def clean_db_and_limits(app):
    """Resets database tables and rate limiter before each test."""
    engine = init_db(TestConfig.DATABASE_URL)
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)
    global_rate_limiter.reset_all()

    yield

    db_session.remove()
    Base.metadata.drop_all(bind=engine)
    global_rate_limiter.reset_all()


@pytest.fixture
def client(app):
    """Test HTTP client."""
    return app.test_client()


@pytest.fixture
def mock_email_service(app):
    """Mocks email delivery to inspect dispatched emails without hitting Resend API."""
    mock = MagicMock(spec=EmailService)
    mock.is_configured.return_value = True
    mock.send_recovery_otp.return_value = (True, "Mock email queued successfully")

    original = app.config["EMAIL_SERVICE"]
    app.config["EMAIL_SERVICE"] = mock
    app.config["RECOVERY_SERVICE"].email_service = mock

    yield mock

    app.config["EMAIL_SERVICE"] = original
    app.config["RECOVERY_SERVICE"].email_service = original
