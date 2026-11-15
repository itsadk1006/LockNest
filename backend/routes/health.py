"""
LockNest Recovery Backend - Health & Status Endpoints
"""

from datetime import datetime, timezone
from flask import Blueprint, jsonify, current_app

health_bp = Blueprint("health", __name__)


@health_bp.route("/health", methods=["GET"])
@health_bp.route("/api/v1/auth/health", methods=["GET"])
def health_check():
    """Health check endpoint to test server responsiveness and readiness."""
    email_service = current_app.config.get("EMAIL_SERVICE")
    is_email_ready = email_service.is_configured() if email_service else False

    return jsonify({
        "status": "ok",
        "service": "LockNest Recovery Backend",
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "emailProviderConfigured": is_email_ready,
        "version": "1.0.0",
    }), 200
