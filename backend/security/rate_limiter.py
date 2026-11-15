"""
LockNest Recovery Backend - Rate Limiter
"""

import time
from collections import defaultdict
from threading import Lock


class RateLimiter:
    """
    In-memory thread-safe rate limiter implementing sliding-window tracking
    for OTP dispatch requests, IP limits, and cooldown checks.
    """

    def __init__(self):
        self._lock = Lock()
        # email -> list of request timestamps (seconds)
        self._email_requests = defaultdict(list)
        # ip -> list of request timestamps (seconds)
        self._ip_requests = defaultdict(list)
        # email -> timestamp of last dispatched OTP (seconds)
        self._email_last_sent = {}

    def check_cooldown(self, email: str, cooldown_seconds: int = 60) -> tuple[bool, int]:
        """
        Checks if the email is within the resend cooldown window.
        Returns (is_allowed, remaining_seconds).
        """
        with self._lock:
            now = time.time()
            last_sent = self._email_last_sent.get(email)
            if last_sent is not None:
                elapsed = now - last_sent
                if elapsed < cooldown_seconds:
                    remaining = int(cooldown_seconds - elapsed) + 1
                    return False, remaining
            return True, 0

    def record_otp_dispatch(self, email: str, ip: str | None = None):
        """Records an OTP dispatch event for cooldown and hourly limits."""
        with self._lock:
            now = time.time()
            self._email_last_sent[email] = now
            self._email_requests[email].append(now)
            if ip:
                self._ip_requests[ip].append(now)

    def check_hourly_limit(
        self,
        email: str,
        ip: str | None = None,
        max_per_email: int = 5,
        max_per_ip: int = 20,
        window_seconds: int = 3600,
    ) -> tuple[bool, str | None]:
        """
        Enforces maximum requests within the sliding window.
        Returns (is_allowed, error_reason).
        """
        with self._lock:
            now = time.time()
            cutoff = now - window_seconds

            # Filter old records
            self._email_requests[email] = [t for t in self._email_requests[email] if t > cutoff]
            if len(self._email_requests[email]) >= max_per_email:
                return False, f"Too many OTP requests for this email. Maximum {max_per_email} per hour."

            if ip:
                self._ip_requests[ip] = [t for t in self._ip_requests[ip] if t > cutoff]
                if len(self._ip_requests[ip]) >= max_per_ip:
                    return False, "Too many requests from this network address. Please wait an hour."

            return True, None

    def reset_for_email(self, email: str):
        """Resets tracking for an email (used in test fixtures)."""
        with self._lock:
            self._email_requests.pop(email, None)
            self._email_last_sent.pop(email, None)

    def reset_all(self):
        """Clears all rate limit memory (used in test suite)."""
        with self._lock:
            self._email_requests.clear()
            self._ip_requests.clear()
            self._email_last_sent.clear()


# Global rate limiter instance
global_rate_limiter = RateLimiter()
