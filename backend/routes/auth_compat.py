"""
LockNest Recovery Backend - Client Compatibility Endpoints (/api/v1/auth/*)
"""

from flask import Blueprint
from backend.routes.recovery import send_otp, verify_otp, complete_recovery

auth_compat_bp = Blueprint("auth_compat", __name__, url_prefix="/api/v1/auth")

# Wire compatible routes
auth_compat_bp.add_url_rule("/otp/send", view_func=send_otp, methods=["POST"])
auth_compat_bp.add_url_rule("/otp/verify", view_func=verify_otp, methods=["POST"])
auth_compat_bp.add_url_rule("/recovery/complete", view_func=complete_recovery, methods=["POST"])
