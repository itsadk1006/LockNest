"""
LockNest Routes Package
"""

from backend.routes.health import health_bp
from backend.routes.recovery import recovery_bp
from backend.routes.auth_compat import auth_compat_bp

__all__ = [
    "health_bp",
    "recovery_bp",
    "auth_compat_bp",
]
