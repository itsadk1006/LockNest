"""
LockNest Recovery Backend - OTP Security & Challenge Lifecycle Service
"""

from datetime import datetime, timedelta, timezone
from typing import Tuple, Optional
from sqlalchemy.orm import Session

from backend.models.otp_challenge import OtpChallenge
from backend.security.hashing import (
    generate_secure_otp,
    generate_salt,
    generate_secure_token,
    hash_otp,
    verify_otp_hash,
)
from backend.security.validation import normalize_email, is_valid_otp


class OtpService:
    """
    Manages the lifecycle of cryptographic OTP challenges.
    Security Guarantees:
    - Never stores plaintext OTPs in the database.
    - Keyed HMAC-SHA256 representation.
    - Previous OTP challenges are invalidated upon issuing a new one.
    - Single-use verification.
    - Strict 5-minute expiration.
    - Maximum 5 attempts per challenge before permanent lock.
    """

    def __init__(self, secret_key: str):
        self.secret_key = secret_key

    def create_challenge(
        self,
        db: Session,
        email: str,
        purpose: str,
        expiry_seconds: int = 300,
        device_id: Optional[str] = None,
    ) -> Tuple[str, str, int]:
        """
        Creates a new OTP challenge and invalidates any previous active challenges for the email.
        Returns: (raw_otp_code, session_token, expiry_seconds).
        The raw_otp_code is returned strictly to be dispatched via email and is NEVER persisted.
        """
        clean_email = normalize_email(email)

        # Invalidate previous active challenges for this email
        active_challenges = (
            db.query(OtpChallenge)
            .filter(
                OtpChallenge.email == clean_email,
                OtpChallenge.is_consumed.is_(False),
                OtpChallenge.is_invalidated.is_(False),
            )
            .all()
        )
        for old in active_challenges:
            old.is_invalidated = True

        raw_otp = generate_secure_otp()
        salt = generate_salt()
        session_token = generate_secure_token(32)
        otp_hash = hash_otp(raw_otp, salt, self.secret_key)

        now = datetime.now(timezone.utc)
        expires_at = now + timedelta(seconds=expiry_seconds)

        challenge = OtpChallenge(
            session_token=session_token,
            email=clean_email,
            otp_hash=otp_hash,
            salt=salt,
            purpose=purpose,
            device_id=device_id,
            attempts_count=0,
            max_attempts=5,
            is_consumed=False,
            is_invalidated=False,
            expires_at=expires_at,
            created_at=now,
        )

        db.add(challenge)
        db.commit()
        db.refresh(challenge)

        return raw_otp, session_token, expiry_seconds

    def verify_challenge(
        self,
        db: Session,
        email: str,
        candidate_otp: str,
        session_token: str,
    ) -> Tuple[bool, str, Optional[OtpChallenge]]:
        """
        Verifies a submitted candidate OTP against the stored challenge session.
        Returns: (is_success, message, challenge_record).
        """
        clean_email = normalize_email(email)
        clean_otp = (candidate_otp or "").strip()

        if not is_valid_otp(clean_otp):
            return False, "Verification code must be exactly 6 digits.", None

        challenge = (
            db.query(OtpChallenge)
            .filter(
                OtpChallenge.session_token == session_token,
                OtpChallenge.email == clean_email,
            )
            .first()
        )

        if not challenge:
            return False, "Invalid or non-existent verification session. Please request a new code.", None

        if challenge.is_invalidated:
            return False, "This verification code has been superseded by a newer request.", None

        if challenge.is_consumed:
            return False, "This verification code has already been used.", None

        if challenge.is_expired():
            challenge.is_invalidated = True
            db.commit()
            return False, "Verification code has expired. Please request a new code.", None

        if challenge.is_locked():
            challenge.is_invalidated = True
            db.commit()
            return False, "Maximum verification attempts exceeded. This session has been locked.", None

        # Increment attempt counter
        challenge.attempts_count += 1

        is_match = verify_otp_hash(clean_otp, challenge.salt, challenge.otp_hash, self.secret_key)

        if not is_match:
            remaining = max(0, challenge.max_attempts - challenge.attempts_count)
            if remaining == 0:
                challenge.is_invalidated = True
                db.commit()
                return False, "Incorrect verification code. Maximum attempts reached. Session invalidated.", None

            db.commit()
            return False, f"Incorrect verification code. ({remaining} attempts remaining)", None

        # OTP is correct -> mark atomically consumed
        challenge.is_consumed = True
        db.commit()

        return True, "Verification successful.", challenge
