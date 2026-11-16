"""
LockNest Recovery Backend - Application Entrypoint & Factory
"""

import logging
from flask import Flask, jsonify
from flask_cors import CORS

from backend.config import Config
from backend.models.base import init_db, db_session
from backend.services.email_service import EmailService
from backend.services.otp_service import OtpService
from backend.services.recovery_service import RecoveryService
from backend.routes.health import health_bp
from backend.routes.recovery import recovery_bp
from backend.routes.auth_compat import auth_compat_bp

# Configure secure structured logging (No secrets or OTPs logged)
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
)
logger = logging.getLogger("locknest.app")


def create_app(config_class=Config) -> Flask:
    """Application factory for LockNest Recovery Backend."""
    app = Flask(__name__)
    app.config.from_object(config_class)

    # Enable CORS for cross-origin management / dashboard access
    CORS(app)

    # Initialize persistent database
    init_db(app.config["DATABASE_URL"])

    # Instantiate services
    email_service = EmailService(
        api_key=app.config["RESEND_API_KEY"],
        from_email=app.config["RESEND_FROM_EMAIL"],
    )
    otp_service = OtpService(secret_key=app.config["APP_SECRET_KEY"])
    recovery_service = RecoveryService(
        email_service=email_service,
        otp_service=otp_service,
        otp_expiry_seconds=app.config["OTP_EXPIRY_SECONDS"],
        resend_cooldown_seconds=app.config["RESEND_COOLDOWN_SECONDS"],
        recovery_token_expiry_seconds=app.config["RECOVERY_TOKEN_EXPIRY_SECONDS"],
        idempotency_window_seconds=app.config.get("IDEMPOTENCY_WINDOW_SECONDS", 900),
        rate_limit_hourly_per_email=app.config["RATE_LIMIT_HOURLY_PER_EMAIL"],
        rate_limit_hourly_per_ip=app.config["RATE_LIMIT_HOURLY_PER_IP"],
    )

    # Attach services to app context
    app.config["EMAIL_SERVICE"] = email_service
    app.config["OTP_SERVICE"] = otp_service
    app.config["RECOVERY_SERVICE"] = recovery_service

    # Register Route Blueprints
    app.register_blueprint(health_bp)
    app.register_blueprint(recovery_bp)
    app.register_blueprint(auth_compat_bp)

    # Clean up database sessions after each request
    @app.teardown_appcontext
    def shutdown_session(exception=None):
        db_session.remove()

    # Generic, safe JSON error handlers (no sensitive stack traces exposed to client)
    @app.errorhandler(400)
    def bad_request(error):
        return jsonify({"success": False, "error": "Bad request"}), 400

    @app.errorhandler(404)
    def not_found(error):
        return jsonify({"success": False, "error": "Endpoint not found"}), 404

    @app.errorhandler(405)
    def method_not_allowed(error):
        return jsonify({"success": False, "error": "Method not allowed"}), 405

    @app.errorhandler(429)
    def rate_limit_exceeded(error):
        return jsonify({"success": False, "error": "Rate limit exceeded"}), 429

    @app.errorhandler(500)
    def internal_error(error):
        logger.exception("Internal server error occurred")
        return jsonify({"success": False, "error": "An internal server error occurred"}), 500

    logger.info("LockNest Recovery Backend initialized successfully.")
    return app


if __name__ == "__main__":
    app = create_app(Config)
    port = app.config.get("PORT", 5000)
    host = app.config.get("HOST", "0.0.0.0")
    debug = app.config.get("DEBUG", False)
    logger.info("Starting LockNest server on %s:%s (debug=%s)", host, port, debug)
    app.run(host=host, port=port, debug=debug)
