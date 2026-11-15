# LockNest – Real Email OTP Recovery System Implementation Report
**Document:** `Reports/REAL_EMAIL_OTP_RECOVERY_IMPLEMENTATION_REPORT.md`  
**System Version:** LockNest 1.2 (`com.lockee.myapplication`)  
**Backend:** Python 3.13 / Flask 3.1 REST API (`backend/`)  
**Transactional Email Provider:** Resend API (`https://api.resend.com/emails`)  
**Date:** November 16, 2026  
**Git Checkpoint:** Tag `pre-real-otp-checkpoint` (Commit `433e447`)

---

## 1. Original Recovery Architecture Audit

Prior to this implementation, the account recovery flow in LockNest suffered from critical security and architectural limitations:

1. **Unverified Email Bypass ("Proceed with Unverified Email"):**
   - In `SecuritySetupScreen.kt`, when no backend was configured, the app rendered a fallback: `"Proceed with Unverified Email"`.
   - Clicking this button saved the user's email into SharedPreferences with `email_verified = false` and permitted them to advance to the next step.
   - This allowed an unverified email address to reside in persistent application storage and created ambiguity in the security model.
2. **Missing Network Permission:**
   - `AndroidManifest.xml` lacked `<uses-permission android:name="android.permission.INTERNET" />`.
   - Any remote HTTP/HTTPS connection would immediately trigger a `SecurityException: Permission denied (missing INTERNET permission)`.
3. **Client-Trusted Single-Use Recovery Token:**
   - `AccountSecurityManager.issueRecoveryToken` previously generated a local random UUID directly on Android and stored it in private preferences.
   - It lacked server-side binding, server-side tracking, device key binding, and cryptographic consumption verification.
4. **Lack of a Dedicated Backend Service:**
   - The app displayed `"Email verification backend is not configured"`.
   - No server existed to handle cryptographic OTP hashing, transactional email dispatch, or atomic recovery authorization.

---

## 2. Backend Architecture

A modular, production-ready Flask REST backend has been implemented in `backend/` following separation of concerns:

```
backend/
├── app.py                     # Application factory (create_app), CORS, JSON error handlers
├── config.py                  # Environment-driven configuration (Config, TestConfig)
├── requirements.txt           # Python dependencies
├── .env.example               # Template for environment variables
├── models/
│   ├── base.py                # SQLAlchemy scoped session, declarative base, engine
│   ├── recovery_email.py      # Table `recovery_emails` (email, is_verified, device_id)
│   ├── otp_challenge.py       # Table `otp_challenges` (session_token, otp_hash, salt, attempts)
│   └── recovery_auth.py       # Table `recovery_authorizations` (recovery_token, is_consumed)
├── services/
│   ├── email_service.py       # Resend REST API integration, LockNest HTML/text templates
│   ├── otp_service.py         # CSPRNG OTP generation, keyed HMAC hashing, verification
│   └── recovery_service.py    # Complete recovery lifecycle orchestration
├── security/
│   ├── hashing.py             # Keyed HMAC-SHA256, constant-time compare, CSPRNG tokens
│   ├── rate_limiter.py        # Sliding-window rate limiter (cooldown, hourly limits)
│   └── validation.py          # Strict email regex, 6-digit OTP validator, email masking
├── routes/
│   ├── health.py              # GET /health, GET /api/v1/auth/health
│   ├── recovery.py            # Primary REST API (/api/v1/recovery/*)
│   └── auth_compat.py         # Client compatibility routes (/api/v1/auth/*)
└── tests/
    ├── conftest.py            # Pytest fixtures, in-memory SQLite DB, mock email service
    ├── test_otp_service.py    # Unit tests for OTP security, hashing, lockout, replay
    ├── test_recovery_api.py   # Integration tests for complete recovery API
    └── test_rate_limiting.py  # Tests for cooldown, hourly limits, provider errors
```

---

## 3. REST API Endpoints

| Endpoint | HTTP Method | Request Payload | Response (200 / Success) | Description |
|---|---|---|---|---|
| `/api/v1/auth/health` | GET | None | `{"status": "ok", "emailProviderConfigured": bool}` | Server health & readiness probe |
| `/api/v1/recovery/register` | POST | `{"email": "...", "deviceId": "..."}` | `{"success": true, "data": {...}}` | Registers email in pending state |
| `/api/v1/recovery/otp/send` | POST | `{"email": "...", "purpose": "REGISTRATION" \| "PIN_RECOVERY", "deviceId": "..."}` | `{"success": true, "sessionToken": "...", "expiresInSeconds": 300, "cooldownSeconds": 60}` | Dispatches real OTP email via Resend |
| `/api/v1/recovery/otp/verify` | POST | `{"email": "...", "otp": "...", "sessionToken": "...", "deviceId": "..."}` | `{"success": true, "verified": true}` (Registration) or `{"success": true, "recoveryToken": "...", "expiresInSeconds": 600}` (PIN Recovery) | Verifies submitted OTP against keyed hash |
| `/api/v1/recovery/complete` | POST | `{"recoveryToken": "...", "deviceId": "..."}` | `{"success": true, "message": "..."}` | Atomically consumes recovery authorization |
| `/api/v1/recovery/status` | GET | `?email=user@domain.com` | `{"success": true, "isVerified": bool, "registered": bool}` | Queries email verification status |
| `/api/v1/recovery/otp/resend` | POST | `{"email": "...", "purpose": "..."}` | Same as `/otp/send` | Resend OTP with cooldown enforcement |
| `/api/v1/auth/otp/send` | POST | Same as `/recovery/otp/send` | Same | Backward compatibility route |
| `/api/v1/auth/otp/verify` | POST | Same as `/recovery/otp/verify` | Same | Backward compatibility route |

---

## 4. OTP Security Implementation

- **CSPRNG Generation:** Python's `secrets.randbelow(1_000_000)` produces an unpredictable 6-digit numeric string formatted as `f"{code:06d}"`.
- **Keyed HMAC-SHA256 Storage:** Plaintext OTPs are **NEVER** written to disk or database. Storage utilizes `hmac.new(APP_SECRET_KEY, f"{salt}:{otp}".encode(), hashlib.sha256).hexdigest()`.
- **Constant-Time Verification:** Verification uses `hmac.compare_digest` to prevent timing side-channel attacks.
- **Strict 5-Minute Expiration:** All OTP challenges expire after 300 seconds (`OTP_EXPIRY_SECONDS=300`).
- **Maximum 5 Failed Attempts:** After 5 incorrect OTP submissions, the challenge session is permanently locked and invalidated.
- **60-Second Cooldown:** Sliding-window rate limiter blocks repeated dispatches within 60 seconds (`RESEND_COOLDOWN_SECONDS=60`, HTTP 429).
- **Hourly Rate Limiting:** Enforces maximum 5 requests per email/hour and 20 requests per IP/hour.
- **Challenge Invalidation on Resend:** Requesting a new OTP automatically supersedes and invalidates any previous active challenges for that email.
- **Single-Use Verification:** Once verified, the challenge is atomically marked `is_consumed = True`.

---

## 5. Resend Email Integration

- **API Protocol:** Direct TLS HTTP communication with `https://api.resend.com/emails` authenticated by Bearer token (`RESEND_API_KEY`).
- **Templates:**
  - **HTML:** Professional, responsive dark-themed design matching LockNest branding (deep navy/slate blue theme, bold 6-digit code box, 5-minute expiry alert, security warning not to share code, disregard notice).
  - **Plain Text:** Clean fallback for non-HTML email clients.
- **Provider Error Surfacing:** If Resend rejects the API call (e.g., invalid key, unverified domain, rate limit, network timeout), the backend returns HTTP 502 with the exact error. The backend **never** reports fake success.
- **Zero Client Exposure:** The mobile client holds zero SMTP credentials, API keys, or provider tokens.

---

## 6. Database Schema (SQLAlchemy)

### 1. `recovery_emails`
- `id` (INTEGER, PK, Autoincrement)
- `email` (VARCHAR(255), UNIQUE, INDEXED, NOT NULL)
- `is_verified` (BOOLEAN, NOT NULL, DEFAULT False)
- `device_id` (VARCHAR(255), INDEXED, NULLABLE)
- `device_public_key` (VARCHAR(1024), NULLABLE)
- `created_at` (DATETIME UTC, NOT NULL)
- `verified_at` (DATETIME UTC, NULLABLE)
- `updated_at` (DATETIME UTC, NOT NULL)

### 2. `otp_challenges`
- `id` (INTEGER, PK, Autoincrement)
- `session_token` (VARCHAR(64), UNIQUE, INDEXED, NOT NULL)
- `email` (VARCHAR(255), INDEXED, NOT NULL)
- `otp_hash` (VARCHAR(128), NOT NULL)
- `salt` (VARCHAR(64), NOT NULL)
- `purpose` (VARCHAR(32), NOT NULL)
- `device_id` (VARCHAR(255), NULLABLE)
- `attempts_count` (INTEGER, DEFAULT 0, NOT NULL)
- `max_attempts` (INTEGER, DEFAULT 5, NOT NULL)
- `is_consumed` (BOOLEAN, DEFAULT False, NOT NULL)
- `is_invalidated` (BOOLEAN, DEFAULT False, NOT NULL)
- `expires_at` (DATETIME UTC, NOT NULL)
- `created_at` (DATETIME UTC, NOT NULL)

### 3. `recovery_authorizations`
- `id` (INTEGER, PK, Autoincrement)
- `recovery_token` (VARCHAR(64), UNIQUE, INDEXED, NOT NULL)
- `email` (VARCHAR(255), INDEXED, NOT NULL)
- `device_id` (VARCHAR(255), INDEXED, NULLABLE)
- `challenge_id` (INTEGER, NULLABLE)
- `is_consumed` (BOOLEAN, DEFAULT False, NOT NULL)
- `consumed_at` (DATETIME UTC, NULLABLE)
- `expires_at` (DATETIME UTC, NOT NULL)
- `created_at` (DATETIME UTC, NOT NULL)

---

## 7. Android UI & Flow Changes

1. **`SecuritySetupScreen.kt` (Onboarding Step 2):**
   - Completely deleted the insecure "Proceed with Unverified Email" bypass.
   - An email is only saved to storage and marked verified when `backend.verifyOtp()` succeeds.
   - Added in-place Server Endpoint configuration card if the backend is not yet configured.
   - Dispatches real OTP through backend and enforces 60s cooldown timer.
2. **`ResetPinScreen.kt` (Forgot PIN Recovery Flow):**
   - Inspects `AccountSecurityManager.hasVerifiedEmail(activity)`.
   - If **no verified email exists**, renders an explanatory security card explaining that no verified email recovery method has been established and **refuses to offer email recovery**.
   - If a verified email exists, displays the **masked registered email** (`getMaskedRegisteredEmail`, e.g., `a***r@e***e.com`).
   - Dispatches OTP to verified email via backend.
   - Verifies OTP via backend -> receives single-use `recoveryToken`.
   - User inputs new Master PIN twice.
   - Calls `backend.completeRecovery(recoveryToken, deviceId)` to atomically consume the token on the server.
   - Updates Master PIN using `PinManager.savePin(activity, candidateNewPin)`.
   - Resets lockout counters (`RateLimitManager.reset(activity)`).
   - Shows "Master PIN Changed Successfully" screen with "Login Again" button.
3. **`AndroidManifest.xml` & `network_security_config.xml`:**
   - Added `<uses-permission android:name="android.permission.INTERNET" />`.
   - Added `network_security_config.xml` enforcing strict TLS for production while permitting cleartext for local emulator (`10.0.2.2`) and local dev testing.

---

## 8. PinManager & Profile Security Integration

- **`PinManager.kt`:** Untouched and unweakened. Continues using PBKDF2WithHmacSHA256 (10,000 iterations, 16-byte random salt, constant-time compare).
- **Master PIN Scope:** The Master PIN is **global** to the application installation.
- **`ProfileManager.kt` Isolation:**
  - Profiles manage app-lock assignments (`lockedApps`) and color themes.
  - Resetting the Master PIN **does not** modify, delete, or reset profiles.
  - Global and profile-specific blocked app lists remain completely intact.
  - Active profile assignment is preserved across recovery.

---

## 9. Verification & Test Results

### 9.1 Backend Test Suite (Pytest)
Command: `python -m pytest backend/tests -v`
Result: **15 passed in 1.75s**
- `test_otp_format_and_entropy` (PASSED)
- `test_otp_keyed_hmac_hashing` (PASSED)
- `test_otp_challenge_creation_and_previous_invalidation` (PASSED)
- `test_otp_maximum_attempts_lockout` (PASSED)
- `test_otp_single_use_consumption` (PASSED)
- `test_otp_expiration_enforcement` (PASSED)
- `test_cooldown_enforcement` (PASSED)
- `test_provider_rejection_does_not_falsely_report_success` (PASSED)
- `test_health_check_endpoints` (PASSED)
- `test_register_recovery_email_validation` (PASSED)
- `test_complete_registration_and_otp_verification_lifecycle` (PASSED)
- `test_pin_recovery_rejected_for_unverified_email` (PASSED)
- `test_forgot_pin_recovery_flow_and_atomic_token_consumption` (PASSED)
- `test_recovery_token_expiration` (PASSED)
- `test_invalid_recovery_token` (PASSED)

### 9.2 Android Unit Tests (JUnit & Coroutines)
Command: `.\gradlew testDebugUnitTest`
Result: **BUILD SUCCESSFUL (28 tasks executed, all unit tests passed)**
- `AccountSecurityAndRecoveryTest`: email validation, token lifecycle, step progression.
- `OtpVerificationFlowTest`: OTP lifecycle, 5-min expiry, cooldown rate limiting, attempt lockout, atomic `completeRecovery`, replay attack blocking, email masking, profile isolation & app-lock preservation.
- `PinManagerTest`: PBKDF2 hashing, salt generation, legacy SHA-256 upgrade.
- `RateLimitManagerTest`: 5 attempts lockout, 30s duration, reset.
- `ProfileManagerTest`: profile creation, renaming, isolation.

---

## 10. Email Delivery Verification Status

- **Automated Tests:** Verified via `pytest` with mock provider injection ensuring end-to-end endpoint logic, token issuance, and atomic consumption work reliably.
- **Provider Rejection Handling:** Verified that provider failures (HTTP 4xx/5xx from Resend) return HTTP 502 and are never masked as success.
- **Real-World Live Email Delivery:** Awaiting the user's private configuration of their real Resend API key and verified sending domain in `backend/.env`.

---

## 11. Remaining Manual Configuration

To activate live transactional email dispatch, perform the following steps:

1. **Create Resend Account:**
   - Sign up at [resend.com](https://resend.com).
   - Generate an API key from **API Keys** (starts with `re_...`).
2. **Configure Sending Domain (Recommended for Production):**
   - Add your domain (e.g., `locknest.app`) in the Resend Domains dashboard.
   - Configure the required DNS records at your domain registrar:
     - **DKIM:** TXT record (`resend._domainkey`)
     - **SPF:** TXT / MX record (`bounces.yourdomain.com`)
     - **DMARC:** TXT record (`_dmarc.yourdomain.com` -> `v=DMARC1; p=none;`)
   - *Sandbox Note:* If you do not have a custom domain yet, you can test by sending to your own signup email using `onboarding@resend.dev` as `RESEND_FROM_EMAIL`.
3. **Configure Backend `.env`:**
   - In `backend/.env`:
     ```bash
     RESEND_API_KEY=re_your_actual_key_here
     RESEND_FROM_EMAIL=LockNest Security <recovery@yourdomain.com>
     APP_SECRET_KEY=<generate_with_python_secrets>
     DATABASE_URL=sqlite:///locknest_recovery.db
     ```
4. **Point Android to Backend:**
   - Open LockNest Settings -> **Recovery Backend & Email**.
   - For Android Emulator: `http://10.0.2.2:5000`
   - For Physical Device on local Wi-Fi: `http://<YOUR_PC_LAN_IP>:5000`
   - For Production Deployed Server: `https://api.yourdomain.com`
