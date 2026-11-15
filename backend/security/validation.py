"""
LockNest Recovery Backend - Input Validation & Sanitization
"""

import re

EMAIL_REGEX = re.compile(
    r"^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,64}$"
)


def normalize_email(email: str) -> str:
    """Trims whitespace and lowercases the email address."""
    return (email or "").strip().lower()


def is_valid_email(email: str) -> bool:
    """Validates email format against RFC-compliant standard pattern."""
    clean = normalize_email(email)
    if not clean or len(clean) > 254:
        return False
    return bool(EMAIL_REGEX.match(clean))


def is_valid_otp(otp: str) -> bool:
    """Ensures OTP is exactly 6 digits."""
    return bool(otp and len(otp) == 6 and otp.isdigit())


def mask_email(email: str) -> str:
    """
    Masks an email for user-facing privacy display.
    Example: 'aditya.kumar@example.com' -> 'a***r@e***e.com'
    """
    clean = normalize_email(email)
    if not is_valid_email(clean):
        return "***"

    user_part, domain_part = clean.split("@", 1)

    if len(user_part) <= 2:
        masked_user = user_part[0] + "***"
    else:
        masked_user = user_part[0] + "***" + user_part[-1]

    if "." in domain_part:
        d_name, d_ext = domain_part.rsplit(".", 1)
        if len(d_name) <= 2:
            masked_domain = d_name[0] + "***." + d_ext
        else:
            masked_domain = d_name[0] + "***" + d_name[-1] + "." + d_ext
    else:
        masked_domain = domain_part[0] + "***"

    return f"{masked_user}@{masked_domain}"
