# LockNest – Production Email OTP Recovery Backend

A production-grade Python Flask REST API providing real email OTP dispatch and cryptographic account recovery for **LockNest – Secure Android App Locker**.

---

## 1. Key Features & Security Architecture

1. **Real Transactional Email via Resend:**
   - Dispatches branded HTML and plain-text emails via the official Resend API (`https://api.resend.com/emails`).
   - Server-side only: Mobile client never holds API keys or provider secrets.
   - Provider errors are accurately surfaced (never fakes successful delivery).

2. **Cryptographic OTP Generation & Keyed Storage:**
   - 6-digit numeric OTP generated via Python's `secrets` module (CSPRNG).
   - Strict 5-minute expiration (`OTP_EXPIRY_SECONDS=300`).
   - Keyed HMAC-SHA256 hashed storage with per-challenge salt: Plaintext OTPs are **never** stored in the database.
   - Single-use verification.
   - Previous OTP challenges are automatically invalidated upon requesting a new one.

3. **Rate Limiting & Anti-Abuse:**
   - 60-second cooldown between resend requests.
   - Sliding-window rate limiting per email (max 5/hr) and per IP (max 20/hr).
   - Maximum 5 incorrect verification attempts per challenge before permanent lockout.

4. **Secure Single-Use Recovery Authorization:**
   - Upon successful OTP verification for PIN recovery, backend issues a short-lived (10 min) single-use authorization token (`recoveryToken`).
   - Bound to device installation and verified email.
   - Consumed atomically via `POST /api/v1/recovery/complete` when new PIN is set on Android.
   - Token reuse and replay attacks are strictly blocked.

---

## 2. Directory Structure

```
backend/
├── app.py                     # Flask application factory
├── config.py                  # Environment-driven configuration
├── requirements.txt           # Python dependencies
├── .env.example               # Configuration template
├── models/
│   ├── base.py                # SQLAlchemy DB setup & session management
│   ├── recovery_email.py      # Registered & verified email addresses
│   ├── otp_challenge.py       # Cryptographically protected OTP challenges
│   └── recovery_auth.py       # Single-use recovery authorization tokens
├── services/
│   ├── email_service.py       # Resend email client & LockNest templates
│   ├── otp_service.py         # OTP generation, keyed hashing, & validation
│   └── recovery_service.py    # Complete recovery lifecycle orchestration
├── security/
│   ├── hashing.py             # Keyed HMAC-SHA256 & CSPRNG token utilities
│   ├── rate_limiter.py        # Sliding-window rate limiter & cooldown tracker
│   └── validation.py          # Email, OTP, and input schema validation
├── routes/
│   ├── health.py              # Health check endpoint (/health, /api/v1/auth/health)
│   ├── recovery.py            # Primary recovery REST API (/api/v1/recovery/*)
│   └── auth_compat.py         # Client compatibility routes (/api/v1/auth/*)
└── tests/
    ├── conftest.py            # Pytest fixtures & mock email provider
    ├── test_otp_service.py    # OTP cryptographic security unit tests
    ├── test_recovery_api.py   # Integration tests for complete recovery API
    └── test_rate_limiting.py  # Rate limiting & provider error tests
```

---

## 3. Setup and Installation

### Prerequisites
- Python 3.10+ (tested with Python 3.12 / 3.13 / 3.14)
- A Resend account from [resend.com](https://resend.com)

### Step 1: Create Virtual Environment
```bash
cd backend
python -m venv venv

# On Windows (PowerShell):
.\venv\Scripts\Activate.ps1

# On Linux/macOS:
source venv/bin/activate
```

### Step 2: Install Dependencies
```bash
pip install -r requirements.txt
```

### Step 3: Configure Environment Variables
Copy the template to `.env`:
```bash
cp .env.example .env
```
Edit `.env` and fill in:
- `RESEND_API_KEY`: Your real Resend API key (e.g. `re_123456789...`).
- `RESEND_FROM_EMAIL`: Your verified sending domain address (e.g. `LockNest Security <recovery@yourdomain.com>`) or `onboarding@resend.dev` for sandbox testing.
- `APP_SECRET_KEY`: A 64-character random hex key generated via:
  ```bash
  python -c "import secrets; print(secrets.token_hex(32))"
  ```
- `DATABASE_URL`: `sqlite:///locknest_recovery.db` (local dev) or PostgreSQL connection string (production).

---

## 4. Running the Server

### Local Development
```bash
python app.py
```
Server starts on `http://0.0.0.0:5000`.

- Access health check: `http://localhost:5000/api/v1/auth/health`
- From Android Emulator: use `http://10.0.2.2:5000`
- From Physical Android Device: use `http://<YOUR_PC_LAN_IP>:5000` (ensure PC firewall allows port 5000).

### Production Deployment (Gunicorn)
```bash
gunicorn -w 4 -b 0.0.0.0:5000 "backend.app:create_app()"
```

---

## 5. Running Automated Backend Tests

```bash
pytest backend/tests -v
```

All tests execute against an in-memory SQLite database and test fixtures.

---

## 6. REST API Specification

| Endpoint | Method | Description |
|---|---|---|
| `/api/v1/auth/health` | GET | Health and provider status |
| `/api/v1/recovery/register` | POST | Register recovery email (pending verification) |
| `/api/v1/recovery/otp/send` | POST | Request OTP (purpose: `REGISTRATION` or `PIN_RECOVERY`) |
| `/api/v1/recovery/otp/verify` | POST | Verify OTP (marks email verified or issues `recoveryToken`) |
| `/api/v1/recovery/complete` | POST | Atomically consumes `recoveryToken` upon Master PIN reset |
| `/api/v1/recovery/status` | GET | Query verified status for an email |
| `/api/v1/recovery/otp/resend`| POST | Resend OTP with 60-second cooldown |
