"""
LockNest Backend Test Suite - OTP Service & Cryptographic Security Tests
"""

import time
from backend.models.base import db_session
from backend.models.otp_challenge import OtpChallenge
from backend.services.otp_service import OtpService
from backend.security.hashing import generate_secure_otp, hash_otp, verify_otp_hash


def test_otp_format_and_entropy():
    """Verifies that generated OTPs are strictly 6 digits with appropriate entropy."""
    otps = {generate_secure_otp() for _ in range(100)}
    assert len(otps) > 90  # High entropy, minimal collisions in small sample
    for otp in otps:
        assert len(otp) == 6
        assert otp.isdigit()


def test_otp_keyed_hmac_hashing():
    """Verifies keyed HMAC hashing and constant-time verification."""
    secret = "test-secret-key-32-bytes-long-123456"
    salt = "random_salt_123"
    otp = "482910"

    h1 = hash_otp(otp, salt, secret)
    h2 = hash_otp(otp, salt, secret)
    assert h1 == h2

    # Verification passes for correct OTP
    assert verify_otp_hash(otp, salt, h1, secret) is True

    # Verification fails for incorrect OTP or wrong secret
    assert verify_otp_hash("000000", salt, h1, secret) is False
    assert verify_otp_hash(otp, salt, h1, "different-secret-key") is False


def test_otp_challenge_creation_and_previous_invalidation():
    """Verifies that creating a new challenge invalidates older challenges for that email."""
    service = OtpService(secret_key="test-key")
    db = db_session

    raw_otp1, session1, _ = service.create_challenge(db, "user@locknest.app", "REGISTRATION")
    c1 = db.query(OtpChallenge).filter(OtpChallenge.session_token == session1).first()
    assert c1.is_invalidated is False
    assert c1.is_consumed is False

    # Issue second challenge for same email
    raw_otp2, session2, _ = service.create_challenge(db, "user@locknest.app", "REGISTRATION")
    c1_updated = db.query(OtpChallenge).filter(OtpChallenge.session_token == session1).first()
    c2 = db.query(OtpChallenge).filter(OtpChallenge.session_token == session2).first()

    assert c1_updated.is_invalidated is True
    assert c2.is_invalidated is False

    # Verifying with old session fails
    ok, msg, _ = service.verify_challenge(db, "user@locknest.app", raw_otp1, session1)
    assert ok is False
    assert "superseded" in msg

    # Verifying with new session succeeds
    ok2, msg2, _ = service.verify_challenge(db, "user@locknest.app", raw_otp2, session2)
    assert ok2 is True


def test_otp_maximum_attempts_lockout():
    """Verifies that exceeding 5 failed attempts locks and invalidates the session."""
    service = OtpService(secret_key="test-key")
    db = db_session

    raw_otp, session_token, _ = service.create_challenge(db, "lockout@locknest.app", "REGISTRATION")

    # 4 failed attempts
    for i in range(1, 5):
        ok, msg, _ = service.verify_challenge(db, "lockout@locknest.app", "000000", session_token)
        assert ok is False
        assert f"{5 - i} attempts remaining" in msg

    # 5th failed attempt triggers invalidation
    ok5, msg5, _ = service.verify_challenge(db, "lockout@locknest.app", "000000", session_token)
    assert ok5 is False
    assert "Maximum attempts reached" in msg5

    # Subsequent verification even with correct OTP must now fail
    ok_final, msg_final, _ = service.verify_challenge(db, "lockout@locknest.app", raw_otp, session_token)
    assert ok_final is False
    assert "locked" in msg_final or "superseded" in msg_final or "invalidated" in msg_final


def test_otp_single_use_consumption():
    """Verifies that a successfully verified OTP cannot be reused (replay protection)."""
    service = OtpService(secret_key="test-key")
    db = db_session

    raw_otp, session_token, _ = service.create_challenge(db, "singleuse@locknest.app", "REGISTRATION")

    # First verification succeeds
    ok1, _, challenge = service.verify_challenge(db, "singleuse@locknest.app", raw_otp, session_token)
    assert ok1 is True
    assert challenge.is_consumed is True

    # Replay attempt must fail
    ok2, msg2, _ = service.verify_challenge(db, "singleuse@locknest.app", raw_otp, session_token)
    assert ok2 is False
    assert "already been used" in msg2


def test_otp_expiration_enforcement():
    """Verifies that expired OTP challenges cannot be verified."""
    service = OtpService(secret_key="test-key")
    db = db_session

    # Create challenge with 1-second expiry
    raw_otp, session_token, _ = service.create_challenge(
        db, "expired@locknest.app", "REGISTRATION", expiry_seconds=1
    )

    time.sleep(1.2)  # Wait for expiration

    ok, msg, _ = service.verify_challenge(db, "expired@locknest.app", raw_otp, session_token)
    assert ok is False
    assert "expired" in msg.lower()
