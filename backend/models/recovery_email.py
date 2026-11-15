"""
LockNest Recovery Backend - Recovery Email Model
"""

from datetime import datetime, timezone
from sqlalchemy import Column, Integer, String, Boolean, DateTime
from backend.models.base import Base


class RecoveryEmail(Base):
    """
    Stores registered recovery email addresses and verification status.
    An email is only marked is_verified=True when an OTP challenge is successfully completed.
    """

    __tablename__ = "recovery_emails"

    id = Column(Integer, primary_key=True, autoincrement=True)
    email = Column(String(255), unique=True, nullable=False, index=True)
    is_verified = Column(Boolean, default=False, nullable=False)
    device_id = Column(String(255), nullable=True, index=True)
    device_public_key = Column(String(1024), nullable=True)
    created_at = Column(DateTime, default=lambda: datetime.now(timezone.utc), nullable=False)
    verified_at = Column(DateTime, nullable=True)
    updated_at = Column(
        DateTime,
        default=lambda: datetime.now(timezone.utc),
        onupdate=lambda: datetime.now(timezone.utc),
        nullable=False,
    )

    def to_dict(self):
        return {
            "email": self.email,
            "is_verified": self.is_verified,
            "device_id": self.device_id,
            "created_at": self.created_at.isoformat() if self.created_at else None,
            "verified_at": self.verified_at.isoformat() if self.verified_at else None,
        }
