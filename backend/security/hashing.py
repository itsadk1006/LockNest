"""
LockNest Recovery Backend - Cryptographic Hashing & Token Generation
"""

import hmac
import hashlib
import secrets


def generate_secure_otp() -> str:
    """Generates a cryptographically secure 6-digit numeric OTP."""
    code_int = secrets.randbelow(1_000_000)
    return f"{code_int:06d}"


def generate_salt(nbytes: int = 16) -> str:
    """Generates a secure random hex salt."""
    return secrets.token_hex(nbytes)


def generate_secure_token(nbytes: int = 32) -> str:
    """Generates a cryptographically secure URL-safe random token."""
    return secrets.token_urlsafe(nbytes)


def hash_otp(otp: str, salt: str, secret_key: str) -> str:
    """
    Computes a keyed HMAC-SHA256 hash over the OTP and salt using the server's master secret key.
    Ensures that even with direct database read access, an attacker cannot recover or offline-bruteforce OTPs.
    """
    key_bytes = secret_key.encode("utf-8")
    message = f"{salt}:{otp}".encode("utf-8")
    return hmac.new(key_bytes, message, hashlib.sha256).hexdigest()


def verify_otp_hash(candidate_otp: str, salt: str, stored_hash: str, secret_key: str) -> bool:
    """
    Verifies candidate OTP using constant-time comparison (mitigates timing side-channel attacks).
    """
    computed = hash_otp(candidate_otp, salt, secret_key)
    return hmac.compare_digest(computed.lower(), stored_hash.lower())
