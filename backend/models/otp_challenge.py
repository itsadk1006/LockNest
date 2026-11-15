"""
LockNest Recovery Backend - OTP Challenge Model
"""

from datetime import datetime, timezone
from sqlalchemy import Column, Integer, String, Boolean, DateTime
from backend.models.base import Base


class OtpChallenge(Base):
    """
    Stores cryptographically protected OTP challenges.
    Security Guarantees:
    - Never stores plaintext OTPs (keyed HMAC-SHA256 hash).
    - Hard expiry after 5 minutes.
    - Max 5 failed attempts before challenge lock.
    - Single-use consumption.
    - Invalidation on new OTP request (resend).
    """

    __tablename__ = "otp_challenges"

    id = Column(Integer, primary_key=True, autoincrement=True)
    session_token = Column(String(64), unique=True, nullable=False, index=True)
    email = Column(String(255), nullable=False, index=True)
    otp_hash = Column(String(128), nullable=False)
    salt = Column(String(64), nullable=False)
    purpose = Column(String(32), nullable=False)  # "REGISTRATION" or "PIN_RECOVERY"
    device_id = Column(String(255), nullable=True)

    attempts_count = Column(Integer, default=0, nullable=False)
    max_attempts = Column(Integer, default=5, nullable=False)

    is_consumed = Column(Boolean, default=False, nullable=False)
    is_invalidated = Column(Boolean, default=False, nullable=False)

    expires_at = Column(DateTime, nullable=False)
    created_at = Column(DateTime, default=lambda: datetime.now(timezone.utc), nullable=False)

    def is_expired(self) -> bool:
        now = datetime.now(timezone.utc)
        # Ensure timezone-aware comparison
        exp = self.expires_at if self.expires_at.tzinfo else self.expires_at.replace(tzinfo=timezone.utc)
        return now > exp

    def is_locked(self) -> bool:
        return self.attempts_count >= self.max_attempts

    def is_active(self) -> bool:
        return (not self.is_consumed) and (not self.is_invalidated) and (not self.is_locked()) and (not self.is_expired())
