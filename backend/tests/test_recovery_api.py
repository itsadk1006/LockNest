"""
LockNest Backend Test Suite - End-to-End Recovery REST API Integration Tests
"""

from unittest.mock import patch
from datetime import datetime, timedelta, timezone
from backend.models.base import db_session
from backend.models.recovery_auth import RecoveryAuthorization
from backend.security.rate_limiter import global_rate_limiter


def test_health_check_endpoints(client):
    """Tests GET /health and GET /api/v1/auth/health."""
    for path in ("/health", "/api/v1/auth/health"):
        res = client.get(path)
        assert res.status_code == 200
        data = res.get_json()
        assert data["status"] == "ok"
        assert "LockNest" in data["service"]


def test_register_recovery_email_validation(client):
    """Tests POST /api/v1/recovery/register validation."""
    # Invalid emails
    for invalid in ("", "plainaddress", "missing@domain", "@nodomain.com"):
        res = client.post("/api/v1/recovery/register", json={"email": invalid})
        assert res.status_code == 400
        assert res.get_json()["success"] is False

    # Valid registration
    res = client.post(
        "/api/v1/recovery/register",
        json={
            "email": "Aditya.Kumar@LockNest.org",
            "deviceId": "dev-pixel-9-pro-uuid",
        },
    )
    assert res.status_code == 200
    data = res.get_json()
    assert data["success"] is True
    assert data["data"]["email"] == "aditya.kumar@locknest.org"
    assert data["data"]["is_verified"] is False


def test_complete_registration_and_otp_verification_lifecycle(client, mock_email_service):
    """Tests complete registration flow: register -> request OTP -> verify -> check verified status."""
    email = "security.user@locknest.app"

    # Step 1: Register email
    reg_res = client.post("/api/v1/recovery/register", json={"email": email, "deviceId": "dev-001"})
    assert reg_res.status_code == 200

    # Step 2: Check initial status (should be unverified)
    status_res1 = client.get(f"/api/v1/recovery/status?email={email}")
    assert status_res1.status_code == 200
    assert status_res1.get_json()["isVerified"] is False

    # Step 3: Request registration OTP
    send_res = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "REGISTRATION", "deviceId": "dev-001"},
    )
    assert send_res.status_code == 200
    send_data = send_res.get_json()
    assert send_data["success"] is True
    session_token = send_data["sessionToken"]
    assert session_token

    # Ensure Resend email service was called
    assert mock_email_service.send_recovery_otp.called
    dispatched_args = mock_email_service.send_recovery_otp.call_args[0]
    assert dispatched_args[0] == email
    dispatched_otp = dispatched_args[1]
    assert len(dispatched_otp) == 6

    # Step 4: Verify with wrong OTP
    wrong_res = client.post(
        "/api/v1/recovery/otp/verify",
        json={"email": email, "otp": "000000", "sessionToken": session_token},
    )
    assert wrong_res.status_code == 401
    assert wrong_res.get_json()["success"] is False

    # Step 5: Verify with real received OTP
    verify_res = client.post(
        "/api/v1/recovery/otp/verify",
        json={"email": email, "otp": dispatched_otp, "sessionToken": session_token},
    )
    assert verify_res.status_code == 200
    verify_data = verify_res.get_json()
    assert verify_data["success"] is True
    assert verify_data["verified"] is True

    # Step 6: Status should now report isVerified = True
    status_res2 = client.get(f"/api/v1/recovery/status?email={email}")
    assert status_res2.status_code == 200
    assert status_res2.get_json()["isVerified"] is True


def test_pin_recovery_rejected_for_unverified_email(client, mock_email_service):
    """Forgot PIN OTP request MUST fail if the email is not registered or not verified."""
    unverified_email = "unverified@locknest.app"

    # Not registered at all
    res1 = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": unverified_email, "purpose": "PIN_RECOVERY"},
    )
    assert res1.status_code == 404
    assert "No verified recovery email" in res1.get_json()["error"]

    # Registered but unverified
    client.post("/api/v1/recovery/register", json={"email": unverified_email})
    res2 = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": unverified_email, "purpose": "PIN_RECOVERY"},
    )
    assert res2.status_code == 404
    assert "No verified recovery email" in res2.get_json()["error"]
    assert mock_email_service.send_recovery_otp.call_count == 0


def test_forgot_pin_recovery_flow_and_atomic_token_consumption(client, mock_email_service):
    """
    Tests complete Forgot PIN recovery:
    1. Register & verify recovery email
    2. Request Forgot PIN OTP
    3. Verify OTP -> obtain short-lived single-use recoveryToken
    4. Complete PIN recovery with recoveryToken
    5. Replay attempt with same recoveryToken (MUST FAIL)
    """
    email = "recovery.admin@locknest.app"

    # Setup: Register & verify email
    client.post("/api/v1/recovery/register", json={"email": email, "deviceId": "dev-secure-1"})
    reg_send = client.post("/api/v1/recovery/otp/send", json={"email": email, "purpose": "REGISTRATION"})
    reg_otp = mock_email_service.send_recovery_otp.call_args[0][1]
    client.post(
        "/api/v1/recovery/otp/verify",
        json={"email": email, "otp": reg_otp, "sessionToken": reg_send.get_json()["sessionToken"]},
    )

    # Reset cooldown before second OTP request in automated test
    global_rate_limiter.reset_for_email(email)

    # 1. User taps "Forgot PIN" and requests OTP
    rec_send = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "PIN_RECOVERY", "deviceId": "dev-secure-1"},
    )
    assert rec_send.status_code == 200
    rec_session = rec_send.get_json()["sessionToken"]
    rec_otp = mock_email_service.send_recovery_otp.call_args[0][1]

    # 2. User submits OTP
    rec_verify = client.post(
        "/api/v1/recovery/otp/verify",
        json={"email": email, "otp": rec_otp, "sessionToken": rec_session},
    )
    assert rec_verify.status_code == 200
    verify_data = rec_verify.get_json()
    assert verify_data["success"] is True
    recovery_token = verify_data.get("recoveryToken")
    assert recovery_token

    # 3. User submits new PIN on Android; Android calls /api/v1/recovery/complete
    complete_res = client.post(
        "/api/v1/recovery/complete",
        json={"recoveryToken": recovery_token, "deviceId": "dev-secure-1"},
    )
    assert complete_res.status_code == 200
    assert complete_res.get_json()["success"] is True

    # 4. Replay Attack Attempt: Submitting same recoveryToken a second time MUST FAIL without matching idempotencyKey
    replay_res = client.post(
        "/api/v1/recovery/complete",
        json={"recoveryToken": recovery_token, "deviceId": "dev-secure-1"},
    )
    assert replay_res.status_code == 401
    assert "already been consumed" in replay_res.get_json()["error"]


def test_idempotent_recovery_completion_and_audit(client, mock_email_service):
    """
    Tests crash-safe idempotent recovery retry:
    1. Complete with idempotencyKey -> 200 OK.
    2. Retry with SAME idempotencyKey & deviceId -> 200 OK (idempotent success).
    3. Retry with DIFFERENT idempotencyKey -> 401 Replay blocked.
    4. Retry with SAME idempotencyKey but DIFFERENT deviceId -> 403 Device mismatch.
    5. Verifies RecoveryAudit records were created.
    """
    from backend.models.recovery_audit import RecoveryAudit

    email = "idempotent.user@locknest.app"
    device_id = "device-pixel-8-unique"
    idempotency_key = "idemp-key-abc-12345"

    # Setup verified email
    client.post("/api/v1/recovery/register", json={"email": email, "deviceId": device_id})
    reg_send = client.post("/api/v1/recovery/otp/send", json={"email": email, "purpose": "REGISTRATION"})
    reg_otp = mock_email_service.send_recovery_otp.call_args[0][1]
    client.post(
        "/api/v1/recovery/otp/verify",
        json={"email": email, "otp": reg_otp, "sessionToken": reg_send.get_json()["sessionToken"]},
    )
    global_rate_limiter.reset_for_email(email)

    # Request recovery OTP
    rec_send = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "PIN_RECOVERY", "deviceId": device_id},
    )
    rec_session = rec_send.get_json()["sessionToken"]
    rec_otp = mock_email_service.send_recovery_otp.call_args[0][1]

    # Verify recovery OTP -> token
    rec_verify = client.post(
        "/api/v1/recovery/otp/verify",
        json={"email": email, "otp": rec_otp, "sessionToken": rec_session},
    )
    recovery_token = rec_verify.get_json()["recoveryToken"]

    # 1. First completion request with idempotencyKey
    res1 = client.post(
        "/api/v1/recovery/complete",
        json={
            "recoveryToken": recovery_token,
            "deviceId": device_id,
            "idempotencyKey": idempotency_key,
        },
    )
    assert res1.status_code == 200
    assert res1.get_json()["success"] is True

    # 2. Retrying with SAME idempotencyKey & deviceId (simulating crash recovery) -> 200 OK
    res2 = client.post(
        "/api/v1/recovery/complete",
        json={
            "recoveryToken": recovery_token,
            "deviceId": device_id,
            "idempotencyKey": idempotency_key,
        },
    )
    assert res2.status_code == 200
    assert "idempotent" in res2.get_json()["message"].lower()

    # 3. Retrying with DIFFERENT idempotencyKey -> 401 Replay blocked
    res3 = client.post(
        "/api/v1/recovery/complete",
        json={
            "recoveryToken": recovery_token,
            "deviceId": device_id,
            "idempotencyKey": "different-key-67890",
        },
    )
    assert res3.status_code == 401
    assert "already been consumed" in res3.get_json()["error"]

    # 4. Retrying with SAME idempotencyKey but DIFFERENT deviceId -> 403 Device mismatch
    res4 = client.post(
        "/api/v1/recovery/complete",
        json={
            "recoveryToken": recovery_token,
            "deviceId": "other-attacker-device",
            "idempotencyKey": idempotency_key,
        },
    )
    assert res4.status_code == 403
    assert "Device binding mismatch" in res4.get_json()["error"]

    # 5. Check persistent RecoveryAudit trail
    audits = db_session.query(RecoveryAudit).filter(RecoveryAudit.email == email).all()
    event_types = [a.event_type for a in audits]
    assert "RECOVERY_AUTH_ISSUED" in event_types
    assert "RECOVERY_COMPLETED" in event_types
    assert "RECOVERY_IDEMPOTENT_REPLAY" in event_types
    assert "RECOVERY_REPLAY_BLOCKED" in event_types
    assert "RECOVERY_REPLAY_DEVICE_MISMATCH" in event_types


def test_recovery_token_expiration(client):
    """Verifies that expired recovery authorization tokens cannot be consumed."""
    db = db_session
    now = datetime.now(timezone.utc)
    expired_token = "expired_auth_token_xyz_999"

    # Insert an already-expired token directly
    record = RecoveryAuthorization(
        recovery_token=expired_token,
        email="user@locknest.app",
        device_id="dev-test",
        is_consumed=False,
        expires_at=now - timedelta(seconds=10),
        created_at=now - timedelta(seconds=610),
    )
    db.add(record)
    db.commit()

    res = client.post(
        "/api/v1/recovery/complete",
        json={"recoveryToken": expired_token, "deviceId": "dev-test"},
    )
    assert res.status_code == 401
    assert "expired" in res.get_json()["error"].lower()


def test_invalid_recovery_token(client):
    """Submitting a non-existent or forged token fails."""
    res = client.post(
        "/api/v1/recovery/complete",
        json={"recoveryToken": "completely-bogus-token-uuid-12345"},
    )
    assert res.status_code == 401
    assert "Invalid recovery authorization token" in res.get_json()["error"]


def test_sqlite_migration_adds_idempotency_key_to_legacy_table(tmp_path):
    """
    Verifies that an existing SQLite database with a legacy schema
    automatically receives the idempotency_key column without dropping data.
    """
    import sqlite3
    from backend.models.base import init_db
    from sqlalchemy import inspect

    db_file = tmp_path / "legacy_test.db"
    db_url = f"sqlite:///{db_file}"

    # 1. Create a legacy table without idempotency_key
    conn = sqlite3.connect(str(db_file))
    conn.execute(
        """
        CREATE TABLE recovery_authorizations (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            recovery_token VARCHAR(64) NOT NULL,
            email VARCHAR(255) NOT NULL,
            device_id VARCHAR(255),
            challenge_id INTEGER,
            is_consumed BOOLEAN NOT NULL DEFAULT 0,
            consumed_at DATETIME,
            expires_at DATETIME NOT NULL,
            created_at DATETIME NOT NULL
        )
        """
    )
    conn.commit()
    conn.close()

    # 2. Run init_db which executes _migrate_db
    engine = init_db(db_url)
    inspector = inspect(engine)
    columns = [c["name"] for c in inspector.get_columns("recovery_authorizations")]
    assert "idempotency_key" in columns
    engine.dispose()
