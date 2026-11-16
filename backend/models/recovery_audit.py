"""
LockNest Recovery Backend - Recovery Audit Trail Model
"""

from datetime import datetime, timezone
from sqlalchemy import Column, Integer, String, DateTime
from backend.models.base import Base


class RecoveryAudit(Base):
    """
    Append-only audit log for account recovery security events.
    Records lifecycle events: OTP requests, verification attempts, authorization completions,
    and replay/failure alerts for accountability and abuse monitoring.
    """

    __tablename__ = "recovery_audit_logs"

    id = Column(Integer, primary_key=True, autoincrement=True)
    event_type = Column(String(64), nullable=False, index=True)
    email = Column(String(255), nullable=False, index=True)
    device_id = Column(String(255), nullable=True, index=True)
    client_ip = Column(String(64), nullable=True)
    details = Column(String(500), nullable=True)
    created_at = Column(DateTime, default=lambda: datetime.now(timezone.utc), nullable=False)

    def to_dict(self) -> dict:
        return {
            "id": self.id,
            "event_type": self.event_type,
            "email": self.email,
            "device_id": self.device_id,
            "client_ip": self.client_ip,
            "details": self.details,
            "created_at": self.created_at.isoformat() if self.created_at else None,
        }
