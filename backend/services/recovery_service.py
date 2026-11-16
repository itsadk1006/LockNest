"""
LockNest Recovery Backend - Account Recovery Orchestration Service
"""

from datetime import datetime, timedelta, timezone
from typing import Tuple, Optional, Dict, Any
from sqlalchemy.orm import Session

from backend.models.recovery_email import RecoveryEmail
from backend.models.recovery_auth import RecoveryAuthorization
from backend.models.otp_challenge import OtpChallenge
from backend.models.recovery_audit import RecoveryAudit
from backend.security.hashing import generate_secure_token
from backend.security.validation import normalize_email, is_valid_email
from backend.security.rate_limiter import global_rate_limiter
from backend.services.email_service import EmailService
from backend.services.otp_service import OtpService


class RecoveryService:
    """
    Coordinates account recovery flows:
    - Registration of recovery emails
    - Dispatch of real verification emails via Resend
    - Verification of registration and recovery OTPs
    - Single-use recovery authorization token issuance
    - Atomic recovery finalization with replay prevention
    """

    def __init__(
        self,
        email_service: EmailService,
        otp_service: OtpService,
        otp_expiry_seconds: int = 300,
        resend_cooldown_seconds: int = 60,
        recovery_token_expiry_seconds: int = 900,
        idempotency_window_seconds: int = 900,
        rate_limit_hourly_per_email: int = 5,
        rate_limit_hourly_per_ip: int = 20,
    ):
        self.email_service = email_service
        self.otp_service = otp_service
        self.otp_expiry_seconds = otp_expiry_seconds
        self.resend_cooldown_seconds = resend_cooldown_seconds
        self.recovery_token_expiry_seconds = recovery_token_expiry_seconds
        self.idempotency_window_seconds = idempotency_window_seconds
        self.rate_limit_hourly_per_email = rate_limit_hourly_per_email
        self.rate_limit_hourly_per_ip = rate_limit_hourly_per_ip

    def register_recovery_email(
        self,
        db: Session,
        email: str,
        device_id: Optional[str] = None,
        device_public_key: Optional[str] = None,
    ) -> Tuple[bool, str, Optional[Dict[str, Any]]]:
        """
        Registers an email address in pending state.
        The email is NEVER marked verified here; it requires real OTP verification.
        """
        clean_email = normalize_email(email)
        if not is_valid_email(clean_email):
            return False, "Invalid email address format.", None

        record = db.query(RecoveryEmail).filter(RecoveryEmail.email == clean_email).first()
        if not record:
            record = RecoveryEmail(
                email=clean_email,
                is_verified=False,
                device_id=device_id,
                device_public_key=device_public_key,
            )
            db.add(record)
        else:
            if device_id:
                record.device_id = device_id
            if device_public_key:
                record.device_public_key = device_public_key

        db.commit()
        db.refresh(record)

        return True, "Recovery email registered in pending verification state.", record.to_dict()

    def request_otp(
        self,
        db: Session,
        email: str,
        purpose: str,
        device_id: Optional[str] = None,
        client_ip: Optional[str] = None,
    ) -> Tuple[bool, str, Optional[Dict[str, Any]], int]:
        """
        Dispatches an OTP for registration or PIN recovery.
        Enforces cooldown and hourly rate limits.
        Dispatches real email via Resend.
        Returns: (success, message, payload, status_code).
        """
        clean_email = normalize_email(email)
        if not is_valid_email(clean_email):
            return False, "Invalid email address format.", None, 400

        normalized_purpose = purpose.upper().strip()
        if normalized_purpose not in ("REGISTRATION", "PIN_RECOVERY"):
            return False, "Invalid purpose specified. Must be REGISTRATION or PIN_RECOVERY.", None, 400

        # If PIN recovery, verify that the email is already registered and verified
        if normalized_purpose == "PIN_RECOVERY":
            account = db.query(RecoveryEmail).filter(RecoveryEmail.email == clean_email).first()
            if not account or not account.is_verified:
                return (
                    False,
                    "No verified recovery email is configured for this account. Recovery cannot proceed.",
                    None,
                    404,
                )

        # Rate Limit Check 1: Cooldown (60 seconds)
        allowed, remaining_sec = global_rate_limiter.check_cooldown(
            clean_email, self.resend_cooldown_seconds
        )
        if not allowed:
            return (
                False,
                f"Please wait {remaining_sec} seconds before requesting another code.",
                {"cooldownRemainingSeconds": remaining_sec},
                429,
            )

        # Rate Limit Check 2: Hourly limit per email & IP
        hourly_ok, hourly_err = global_rate_limiter.check_hourly_limit(
            clean_email,
            client_ip,
            max_per_email=self.rate_limit_hourly_per_email,
            max_per_ip=self.rate_limit_hourly_per_ip,
        )
        if not hourly_ok:
            return False, hourly_err or "Rate limit exceeded.", None, 429

        # Generate secure challenge (invalidates prior active challenges)
        raw_otp, session_token, expiry_sec = self.otp_service.create_challenge(
            db,
            clean_email,
            normalized_purpose,
            expiry_seconds=self.otp_expiry_seconds,
            device_id=device_id,
        )

        # Dispatch real email via Resend
        send_ok, send_msg = self.email_service.send_recovery_otp(
            clean_email, raw_otp, expiry_minutes=expiry_sec // 60
        )
        if not send_ok:
            # Clean up the issued challenge if delivery failed from provider
            failed_challenge = (
                db.query(OtpChallenge)
                .filter(OtpChallenge.session_token == session_token)
                .first()
            )
            if failed_challenge:
                failed_challenge.is_invalidated = True
                db.commit()

            return False, f"Failed to deliver verification email: {send_msg}", None, 502

        # Record dispatch timestamp for cooldown & limits
        global_rate_limiter.record_otp_dispatch(clean_email, client_ip)

        response_data = {
            "sessionToken": session_token,
            "expiresInSeconds": expiry_sec,
            "cooldownSeconds": self.resend_cooldown_seconds,
            "purpose": normalized_purpose,
        }

        return True, "Verification code sent successfully.", response_data, 200

    def verify_otp(
        self,
        db: Session,
        email: str,
        otp: str,
        session_token: str,
    ) -> Tuple[bool, str, Optional[Dict[str, Any]], int]:
        """
        Verifies the submitted OTP.
        If purpose is REGISTRATION: marks email as verified in database.
        If purpose is PIN_RECOVERY: generates a single-use RecoveryAuthorization token.
        """
        clean_email = normalize_email(email)
        success, message, challenge = self.otp_service.verify_challenge(
            db, clean_email, otp, session_token
        )

        if not success or not challenge:
            status_code = 401 if "Incorrect" in message or "expired" in message else 400
            if "Maximum attempts" in message or "locked" in message:
                status_code = 429
            return False, message, None, status_code

        # Handling based on purpose
        if challenge.purpose == "REGISTRATION":
            record = db.query(RecoveryEmail).filter(RecoveryEmail.email == clean_email).first()
            now = datetime.now(timezone.utc)
            if not record:
                record = RecoveryEmail(
                    email=clean_email,
                    is_verified=True,
                    verified_at=now,
                    device_id=challenge.device_id,
                )
                db.add(record)
            else:
                record.is_verified = True
                record.verified_at = now
                if challenge.device_id:
                    record.device_id = challenge.device_id

            db.commit()

            return True, "Email verified successfully.", {
                "verified": True,
                "email": clean_email,
                "purpose": "REGISTRATION",
            }, 200

        elif challenge.purpose == "PIN_RECOVERY":
            # Issue single-use recovery authorization token
            now = datetime.now(timezone.utc)
            recovery_token = generate_secure_token(32)
            expires_at = now + timedelta(seconds=self.recovery_token_expiry_seconds)

            auth_record = RecoveryAuthorization(
                recovery_token=recovery_token,
                email=clean_email,
                device_id=challenge.device_id,
                challenge_id=challenge.id,
                is_consumed=False,
                expires_at=expires_at,
                created_at=now,
            )
            db.add(auth_record)

            audit = RecoveryAudit(
                event_type="RECOVERY_AUTH_ISSUED",
                email=clean_email,
                device_id=challenge.device_id,
                details=f"Issued recovery authorization token with expiry {self.recovery_token_expiry_seconds}s",
            )
            db.add(audit)
            db.commit()

            return True, "OTP verified. Recovery authorization granted.", {
                "recoveryToken": recovery_token,
                "expiresInSeconds": self.recovery_token_expiry_seconds,
                "email": clean_email,
                "purpose": "PIN_RECOVERY",
            }, 200

        return False, "Unknown challenge purpose.", None, 400

    def complete_recovery(
        self,
        db: Session,
        recovery_token: str,
        device_id: Optional[str] = None,
        idempotency_key: Optional[str] = None,
        client_ip: Optional[str] = None,
    ) -> Tuple[bool, str, int]:
        """
        Atomically validates and consumes the single-use recovery authorization token.
        Supports safe retry idempotency within the expiry window if idempotency_key and device_id match.
        Rejects expired, invalid, or unauthorized replayed tokens.
        """
        token = (recovery_token or "").strip()
        if not token:
            return False, "Recovery authorization token is required.", 400

        auth_record = (
            db.query(RecoveryAuthorization)
            .filter(RecoveryAuthorization.recovery_token == token)
            .first()
        )

        if not auth_record:
            audit = RecoveryAudit(
                event_type="RECOVERY_FAILED_INVALID_TOKEN",
                email="unknown",
                device_id=device_id,
                client_ip=client_ip,
                details="Attempted recovery with non-existent token",
            )
            db.add(audit)
            db.commit()
            return False, "Invalid recovery authorization token.", 401

        now = datetime.now(timezone.utc)

        # Handle already consumed tokens (Idempotent retries vs Replay attacks)
        if auth_record.is_consumed:
            # Check for valid idempotent retry
            if (
                idempotency_key
                and auth_record.idempotency_key
                and auth_record.idempotency_key == idempotency_key
            ):
                # Verify device association matches
                if auth_record.device_id and device_id and auth_record.device_id != device_id:
                    audit = RecoveryAudit(
                        event_type="RECOVERY_REPLAY_DEVICE_MISMATCH",
                        email=auth_record.email,
                        device_id=device_id,
                        client_ip=client_ip,
                        details="Idempotency key matched but device ID mismatched",
                    )
                    db.add(audit)
                    db.commit()
                    return False, "Device binding mismatch during recovery finalization.", 403

                # Verify idempotency window has not elapsed
                consumed_time = (
                    auth_record.consumed_at
                    if (auth_record.consumed_at and auth_record.consumed_at.tzinfo)
                    else (auth_record.consumed_at.replace(tzinfo=timezone.utc) if auth_record.consumed_at else now)
                )
                if (now - consumed_time).total_seconds() <= self.idempotency_window_seconds:
                    audit = RecoveryAudit(
                        event_type="RECOVERY_IDEMPOTENT_REPLAY",
                        email=auth_record.email,
                        device_id=device_id or auth_record.device_id,
                        client_ip=client_ip,
                        details=f"Safe idempotent retry acknowledged for key {idempotency_key}",
                    )
                    db.add(audit)
                    db.commit()
                    return True, "Recovery authorization already consumed (idempotent success).", 200
                else:
                    return False, "Idempotency window expired for this recovery authorization.", 401

            # Block unauthorized replay attempt
            audit = RecoveryAudit(
                event_type="RECOVERY_REPLAY_BLOCKED",
                email=auth_record.email,
                device_id=device_id or auth_record.device_id,
                client_ip=client_ip,
                details="Replay attempt blocked on already consumed recovery authorization",
            )
            db.add(audit)
            db.commit()
            return False, "Recovery authorization token has already been consumed (replay blocked).", 401

        if auth_record.is_expired():
            auth_record.is_consumed = True
            audit = RecoveryAudit(
                event_type="RECOVERY_EXPIRED",
                email=auth_record.email,
                device_id=device_id or auth_record.device_id,
                client_ip=client_ip,
                details="Recovery token expired before consumption",
            )
            db.add(audit)
            db.commit()
            return False, "Recovery authorization token has expired.", 401

        # Device binding check if present
        if auth_record.device_id and device_id:
            if auth_record.device_id != device_id:
                audit = RecoveryAudit(
                    event_type="RECOVERY_DEVICE_MISMATCH",
                    email=auth_record.email,
                    device_id=device_id,
                    client_ip=client_ip,
                    details=f"Device binding mismatch (expected: {auth_record.device_id}, got: {device_id})",
                )
                db.add(audit)
                db.commit()
                return False, "Device binding mismatch during recovery finalization.", 403

        # Atomically consume authorization token
        auth_record.is_consumed = True
        auth_record.consumed_at = now
        if idempotency_key:
            auth_record.idempotency_key = idempotency_key

        audit = RecoveryAudit(
            event_type="RECOVERY_COMPLETED",
            email=auth_record.email,
            device_id=device_id or auth_record.device_id,
            client_ip=client_ip,
            details=f"Recovery consumed successfully. IdempotencyKey: {idempotency_key or 'none'}",
        )
        db.add(audit)
        db.commit()

        return True, "Recovery authorization successfully consumed.", 200

    def get_email_status(self, db: Session, email: str) -> Tuple[bool, Dict[str, Any], int]:
        """Inspects verification status of a registered email address."""
        clean_email = normalize_email(email)
        if not is_valid_email(clean_email):
            return False, {"error": "Invalid email address format."}, 400

        record = db.query(RecoveryEmail).filter(RecoveryEmail.email == clean_email).first()
        if not record:
            return False, {"isVerified": False, "registered": False, "email": clean_email}, 404

        return True, {
            "email": record.email,
            "registered": True,
            "isVerified": record.is_verified,
            "verifiedAt": record.verified_at.isoformat() if record.verified_at else None,
            "createdAt": record.created_at.isoformat() if record.created_at else None,
        }, 200
