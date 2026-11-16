"""
LockNest Recovery Backend - Core Recovery REST API Endpoints
"""

from flask import Blueprint, request, jsonify, current_app
from backend.models.base import get_db
from backend.security.validation import normalize_email

recovery_bp = Blueprint("recovery", __name__, url_prefix="/api/v1/recovery")


def _get_client_ip() -> str:
    """Extracts client IP considering potential reverse proxies."""
    if request.headers.get("X-Forwarded-For"):
        return request.headers.get("X-Forwarded-For").split(",")[0].strip()
    return request.remote_addr or "127.0.0.1"


@recovery_bp.route("/register", methods=["POST"])
def register_recovery_email():
    """
    1. Register recovery email endpoint.
    Payload: { "email": "user@example.com", "deviceId": "...", "devicePublicKey": "..." }
    """
    data = request.get_json(silent=True) or {}
    email = data.get("email")
    device_id = data.get("deviceId") or data.get("device_id")
    device_public_key = data.get("devicePublicKey") or data.get("device_public_key")

    if not email:
        return jsonify({"success": False, "error": "Email address is required."}), 400

    recovery_service = current_app.config["RECOVERY_SERVICE"]
    db = get_db()

    success, msg, record = recovery_service.register_recovery_email(
        db, email, device_id=device_id, device_public_key=device_public_key
    )

    if not success:
        return jsonify({"success": False, "error": msg}), 400

    return jsonify({"success": True, "message": msg, "data": record}), 200


@recovery_bp.route("/otp/send", methods=["POST"])
def send_otp():
    """
    2 & 4. Request email verification OTP (for REGISTRATION or PIN_RECOVERY).
    Payload: { "email": "user@example.com", "purpose": "REGISTRATION" | "PIN_RECOVERY", "deviceId": "..." }
    """
    data = request.get_json(silent=True) or {}
    email = data.get("email")
    purpose = data.get("purpose", "REGISTRATION")
    device_id = data.get("deviceId") or data.get("device_id")

    if not email:
        return jsonify({"success": False, "error": "Email address is required."}), 400

    recovery_service = current_app.config["RECOVERY_SERVICE"]
    db = get_db()
    client_ip = _get_client_ip()

    success, msg, payload, status_code = recovery_service.request_otp(
        db, email, purpose, device_id=device_id, client_ip=client_ip
    )

    if not success:
        return jsonify({"success": False, "error": msg, **(payload or {})}), status_code

    return jsonify({"success": True, "message": msg, **payload}), status_code


@recovery_bp.route("/otp/verify", methods=["POST"])
def verify_otp():
    """
    3 & 5. Verify OTP (Registration or PIN Recovery).
    Payload: { "email": "user@example.com", "otp": "123456", "sessionToken": "..." }
    """
    data = request.get_json(silent=True) or {}
    email = data.get("email")
    otp = data.get("otp")
    session_token = data.get("sessionToken") or data.get("session_token")

    if not email or not otp or not session_token:
        return jsonify({
            "success": False,
            "error": "Missing required fields: email, otp, and sessionToken are required."
        }), 400

    recovery_service = current_app.config["RECOVERY_SERVICE"]
    db = get_db()

    success, msg, payload, status_code = recovery_service.verify_otp(
        db, email, otp, session_token
    )

    if not success:
        return jsonify({"success": False, "error": msg}), status_code

    return jsonify({"success": True, "message": msg, **(payload or {})}), status_code


@recovery_bp.route("/complete", methods=["POST"])
def complete_recovery():
    """
    6. Complete Master PIN recovery.
    Payload: { "recoveryToken": "...", "deviceId": "...", "idempotencyKey": "..." }
    Atomically consumes the single-use recovery token.
    """
    data = request.get_json(silent=True) or {}
    recovery_token = data.get("recoveryToken") or data.get("recovery_token")
    device_id = data.get("deviceId") or data.get("device_id")
    idempotency_key = data.get("idempotencyKey") or data.get("idempotency_key")
    client_ip = request.remote_addr

    if not recovery_token:
        return jsonify({"success": False, "error": "recoveryToken is required."}), 400

    recovery_service = current_app.config["RECOVERY_SERVICE"]
    db = get_db()

    success, msg, status_code = recovery_service.complete_recovery(
        db,
        recovery_token,
        device_id=device_id,
        idempotency_key=idempotency_key,
        client_ip=client_ip,
    )

    if not success:
        return jsonify({"success": False, "error": msg}), status_code

    return jsonify({"success": True, "message": msg}), status_code


@recovery_bp.route("/status", methods=["GET"])
def check_recovery_status():
    """
    7. Check recovery email verification status.
    Query: /api/v1/recovery/status?email=user@example.com
    """
    email = request.args.get("email")
    if not email:
        return jsonify({"success": False, "error": "Email parameter is required."}), 400

    recovery_service = current_app.config["RECOVERY_SERVICE"]
    db = get_db()

    success, payload, status_code = recovery_service.get_email_status(db, email)
    return jsonify({"success": success, **payload}), status_code


@recovery_bp.route("/otp/resend", methods=["POST"])
def resend_otp():
    """
    8. Resend OTP with rate limiting.
    Payload: { "email": "user@example.com", "purpose": "REGISTRATION" | "PIN_RECOVERY", "deviceId": "..." }
    """
    # Delegates to send_otp which enforces cooldown, sliding-window limits, and challenge invalidation
    return send_otp()
