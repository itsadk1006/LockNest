"""
LockNest Recovery Backend - Configuration Module
"""

import os
import secrets
from pathlib import Path
from dotenv import load_dotenv

# Load .env file from the backend directory if present
BASE_DIR = Path(__file__).resolve().parent
load_dotenv(BASE_DIR / ".env")


class Config:
    """Base and production configuration."""

    FLASK_ENV = os.getenv("FLASK_ENV", "production")
    DEBUG = os.getenv("DEBUG", "False").lower() in ("true", "1", "yes")
    PORT = int(os.getenv("PORT", 5000))
    HOST = os.getenv("HOST", "0.0.0.0")

    # Application Secret Key
    APP_SECRET_KEY = os.getenv("APP_SECRET_KEY")
    if not APP_SECRET_KEY:
        if FLASK_ENV == "production":
            # For production safety, fail if secret key is missing, or generate a runtime key with a warning
            # If not explicitly provided, generate a safe runtime random key
            APP_SECRET_KEY = secrets.token_hex(32)
        else:
            APP_SECRET_KEY = "locknest-dev-fallback-secret-key-change-in-production"

    # Database Configuration
    DATABASE_URL = os.getenv("DATABASE_URL", f"sqlite:///{BASE_DIR / 'locknest_recovery.db'}")

    # Resend Email Configuration
    RESEND_API_KEY = os.getenv("RESEND_API_KEY", "")
    RESEND_FROM_EMAIL = os.getenv("RESEND_FROM_EMAIL", "LockNest Security <recovery@locknest.app>")

    # Security & Rate Limiting Constants
    OTP_EXPIRY_SECONDS = int(os.getenv("OTP_EXPIRY_SECONDS", 300))  # 5 minutes
    RESEND_COOLDOWN_SECONDS = int(os.getenv("RESEND_COOLDOWN_SECONDS", 60))  # 60s cooldown
    MAX_FAILED_OTP_ATTEMPTS = int(os.getenv("MAX_FAILED_OTP_ATTEMPTS", 5))
    RECOVERY_TOKEN_EXPIRY_SECONDS = int(os.getenv("RECOVERY_TOKEN_EXPIRY_SECONDS", 900))  # 15 minutes
    IDEMPOTENCY_WINDOW_SECONDS = int(os.getenv("IDEMPOTENCY_WINDOW_SECONDS", 900))  # 15 minutes

    # Rate limits per hour
    RATE_LIMIT_HOURLY_PER_EMAIL = int(os.getenv("RATE_LIMIT_HOURLY_PER_EMAIL", 5))
    RATE_LIMIT_HOURLY_PER_IP = int(os.getenv("RATE_LIMIT_HOURLY_PER_IP", 20))


class TestConfig(Config):
    """Configuration for automated test suite."""

    TESTING = True
    DEBUG = True
    FLASK_ENV = "testing"
    DATABASE_URL = "sqlite:///:memory:"
    APP_SECRET_KEY = "test-secret-key-for-locknest-security-tests"
    RESEND_API_KEY = "re_test_mock_api_key_12345"
    RESEND_FROM_EMAIL = "LockNest Test <test@locknest.app>"
    RESEND_COOLDOWN_SECONDS = 60
    OTP_EXPIRY_SECONDS = 300
    MAX_FAILED_OTP_ATTEMPTS = 5
    RECOVERY_TOKEN_EXPIRY_SECONDS = 600
