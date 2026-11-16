"""
LockNest Recovery Backend - Recovery Authorization Token Model
"""

from datetime import datetime, timezone
from sqlalchemy import Column, Integer, String, Boolean, DateTime
from backend.models.base import Base


class RecoveryAuthorization(Base):
    """
    Short-lived, single-use recovery authorization token issued strictly upon successful OTP verification.
    Guarantees:
    - Token is random and unpredictable.
    - Bound to verified email and device installation.
    - Expires after 10 minutes.
    - Single-use: consumed atomically upon PIN recovery finalization.
    - Replay attempts immediately rejected.
    """

    __tablename__ = "recovery_authorizations"

    id = Column(Integer, primary_key=True, autoincrement=True)
    recovery_token = Column(String(64), unique=True, nullable=False, index=True)
    email = Column(String(255), nullable=False, index=True)
    device_id = Column(String(255), nullable=True, index=True)
    challenge_id = Column(Integer, nullable=True)
    idempotency_key = Column(String(64), nullable=True, index=True)

    is_consumed = Column(Boolean, default=False, nullable=False)
    consumed_at = Column(DateTime, nullable=True)

    expires_at = Column(DateTime, nullable=False)
    created_at = Column(DateTime, default=lambda: datetime.now(timezone.utc), nullable=False)

    def is_expired(self) -> bool:
        now = datetime.now(timezone.utc)
        exp = self.expires_at if self.expires_at.tzinfo else self.expires_at.replace(tzinfo=timezone.utc)
        return now > exp

    def is_valid(self) -> bool:
        return (not self.is_consumed) and (not self.is_expired())
