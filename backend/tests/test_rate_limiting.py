"""
LockNest Backend Test Suite - Rate Limiting & Provider Error Handling Tests
"""

from unittest.mock import MagicMock
from backend.services.email_service import EmailService


def test_cooldown_enforcement(client, mock_email_service):
    """Verifies that requesting an OTP within 60 seconds triggers HTTP 429 cooldown error."""
    email = "cooldown.user@locknest.app"

    # First request succeeds
    res1 = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "REGISTRATION"},
    )
    assert res1.status_code == 200

    # Immediate second request triggers cooldown rate limit
    res2 = client.post(
        "/api/v1/recovery/otp/send",
        json={"email": email, "purpose": "REGISTRATION"},
    )
    assert res2.status_code == 429
    data = res2.get_json()
    assert data["success"] is False
    assert "Please wait" in data["error"]
    assert "cooldownRemainingSeconds" in data


def test_provider_rejection_does_not_falsely_report_success(client, app):
    """
    Critical security test:
    If the Resend email provider rejects the request or encounters an error,
    the backend must return HTTP 502 and NEVER report successful delivery.
    """
    mock = MagicMock(spec=EmailService)
    mock.is_configured.return_value = True
    mock.send_recovery_otp.return_value = (
        False,
        "Resend API error: domain not verified or invalid API key",
    )

    original = app.config["EMAIL_SERVICE"]
    app.config["EMAIL_SERVICE"] = mock
    app.config["RECOVERY_SERVICE"].email_service = mock

    try:
        res = client.post(
            "/api/v1/recovery/otp/send",
            json={"email": "delivery.fail@locknest.app", "purpose": "REGISTRATION"},
        )
        assert res.status_code == 502
        data = res.get_json()
        assert data["success"] is False
        assert "Failed to deliver verification email" in data["error"]
    finally:
        app.config["EMAIL_SERVICE"] = original
        app.config["RECOVERY_SERVICE"].email_service = original
