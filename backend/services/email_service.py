"""
LockNest Recovery Backend - Transactional Email Service via Resend
"""

import logging
import requests
from typing import Tuple

logger = logging.getLogger("locknest.email")


class EmailServiceError(Exception):
    """Raised when email delivery fails."""


class EmailService:
    """
    Handles real transactional email dispatch using the official Resend API.
    Guarantees:
    - Never masks or fakes delivery if Resend rejects the request.
    - Sends professional LockNest-branded HTML & plain text templates.
    - Excludes Master PINs or unnecessary account secrets.
    """

    def __init__(self, api_key: str, from_email: str):
        self.api_key = (api_key or "").strip()
        self.from_email = (from_email or "").strip()

    def is_configured(self) -> bool:
        return bool(self.api_key and self.from_email)

    def _render_html_template(self, otp_code: str, expiry_minutes: int = 5) -> str:
        """Renders responsive LockNest branded HTML email."""
        return f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>LockNest Recovery Verification Code</title>
  <style>
    body {{
      margin: 0;
      padding: 0;
      background-color: #0b111e;
      font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif;
      color: #e2e8f0;
    }}
    .wrapper {{
      width: 100%;
      table-layout: fixed;
      background-color: #0b111e;
      padding: 40px 0;
    }}
    .container {{
      max-width: 540px;
      margin: 0 auto;
      background-color: #131c2e;
      border-radius: 16px;
      border: 1px solid #1e293b;
      overflow: hidden;
      box-shadow: 0 10px 25px rgba(0, 0, 0, 0.4);
    }}
    .header {{
      background: linear-gradient(135deg, #1e3a8a 0%, #2563eb 100%);
      padding: 32px 24px;
      text-align: center;
    }}
    .header h1 {{
      margin: 0;
      color: #ffffff;
      font-size: 26px;
      font-weight: 800;
      letter-spacing: 0.5px;
    }}
    .header p {{
      margin: 6px 0 0;
      color: #bfdbfe;
      font-size: 14px;
      font-weight: 500;
    }}
    .content {{
      padding: 36px 32px;
    }}
    .intro {{
      font-size: 15px;
      line-height: 1.6;
      color: #cbd5e1;
      margin-bottom: 24px;
    }}
    .code-box {{
      background-color: #0b111e;
      border: 2px dashed #3b82f6;
      border-radius: 12px;
      padding: 20px;
      text-align: center;
      margin: 28px 0;
    }}
    .otp-code {{
      font-family: 'SFMono-Regular', Consolas, 'Liberation Mono', Menlo, monospace;
      font-size: 38px;
      font-weight: 800;
      letter-spacing: 8px;
      color: #60a5fa;
      margin: 0;
    }}
    .expiry-note {{
      margin-top: 10px;
      font-size: 13px;
      color: #94a3b8;
    }}
    .warning-box {{
      background-color: #1e1b2e;
      border-left: 4px solid #f59e0b;
      border-radius: 8px;
      padding: 14px 18px;
      margin: 24px 0 16px;
    }}
    .warning-box p {{
      margin: 0;
      font-size: 13px;
      line-height: 1.5;
      color: #fde68a;
    }}
    .footer {{
      border-top: 1px solid #1e293b;
      padding: 24px 32px;
      font-size: 12px;
      color: #64748b;
      line-height: 1.6;
      background-color: #0d1524;
      text-align: center;
    }}
  </style>
</head>
<body>
  <div class="wrapper">
    <div class="container">
      <div class="header">
        <h1>LOCKNEST</h1>
        <p>Secure App Locker & Access Protection</p>
      </div>
      <div class="content">
        <p class="intro">
          A request was initiated on your device to verify your email address or recover your <strong>LockNest Master PIN</strong>.
        </p>

        <div class="code-box">
          <div class="otp-code">{otp_code}</div>
          <div class="expiry-note">Valid for {expiry_minutes} minutes &bull; Single-use verification</div>
        </div>

        <div class="warning-box">
          <p>
            <strong>Security Alert:</strong> Never share this verification code with anyone. LockNest personnel will never ask for your recovery code or Master PIN.
          </p>
        </div>

        <p class="intro" style="font-size: 13px; color: #94a3b8; margin-top: 20px;">
          If you did not initiate this recovery request, you can safely ignore this email. Your Master PIN and protected applications remain secure.
        </p>
      </div>
      <div class="footer">
        LockNest Security Engine &bull; Cryptographically Bound Account Recovery<br>
        This is an automated security dispatch. Please do not reply directly to this email.
      </div>
    </div>
  </div>
</body>
</html>"""

    def _render_plain_template(self, otp_code: str, expiry_minutes: int = 5) -> str:
        """Renders plain text fallback email."""
        return (
            "LOCKNEST – YOUR RECOVERY VERIFICATION CODE\n"
            "===========================================\n\n"
            f"Your verification code is: {otp_code}\n\n"
            f"This code will expire in {expiry_minutes} minutes and can only be used once.\n\n"
            "SECURITY WARNING:\n"
            "- Never share this code with anyone.\n"
            "- LockNest will never ask for your recovery code or Master PIN.\n\n"
            "If you did not request this code, no action is required and you may safely ignore this message.\n\n"
            "--\nLockNest Security Engine"
        )

    def send_recovery_otp(self, recipient_email: str, otp_code: str, expiry_minutes: int = 5) -> Tuple[bool, str]:
        """
        Sends the OTP verification email via Resend REST API.
        Returns (success: bool, message: str).
        Does NOT report success if the Resend API rejects or encounters an error.
        """
        if not self.is_configured():
            logger.error("Resend API key or sender email is not configured in backend environment.")
            return False, "Email delivery provider is not configured on the server."

        url = "https://api.resend.com/emails"
        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
        }

        payload = {
            "from": self.from_email,
            "to": [recipient_email],
            "subject": "LockNest – Your Recovery Verification Code",
            "html": self._render_html_template(otp_code, expiry_minutes),
            "text": self._render_plain_template(otp_code, expiry_minutes),
        }

        try:
            logger.info("Dispatching recovery OTP email to %s via Resend API", recipient_email)
            response = requests.post(url, json=payload, headers=headers, timeout=12)

            if response.status_code in (200, 201):
                data = response.json()
                email_id = data.get("id", "unknown")
                logger.info("Resend successfully queued email %s to %s", email_id, recipient_email)
                return True, f"Email dispatched successfully (ID: {email_id})"
            else:
                err_data = response.json() if response.content else {}
                err_msg = err_data.get("message") or err_data.get("error") or f"HTTP {response.status_code}"
                logger.error("Resend API rejected email request to %s: %s", recipient_email, err_msg)
                return False, f"Email delivery failed from provider: {err_msg}"

        except requests.exceptions.Timeout:
            logger.error("Timeout connecting to Resend API")
            return False, "Email provider connection timed out. Please try again."
        except requests.exceptions.RequestException as e:
            logger.error("Network error communicating with Resend: %s", str(e))
            return False, f"Network error during email delivery: {str(e)}"
        except Exception as e:
            logger.exception("Unexpected error in Resend email service")
            return False, f"Failed to send verification email: {str(e)}"
