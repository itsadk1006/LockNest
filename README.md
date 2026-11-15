# LockNest – Secure Android App Locker Application

LockNest is an advanced, privacy-first Android application locker designed with enterprise-grade cryptographic security, Material 3 Jetpack Compose UI, anti-tamper device administration, multi-profile isolation, and an end-to-end real email OTP recovery architecture.

---

## Architecture Overview

- **Android Client:** Kotlin, Jetpack Compose, Material 3, AndroidX Biometric, AndroidX Security Crypto, SQLCipher.
- **Master PIN Storage:** PBKDF2WithHmacSHA256 (10,000 iterations, 256-bit key length, 16-byte random salt, constant-time compare).
- **Anti-Tamper Protection:** Device Administrator integration preventing unauthorized uninstallations.
- **Multi-Profile Isolation:** Profiles with independent app subsets (`lockedApps`), custom colors, and activity audit logging.
- **Account Recovery Backend:** Python 3.12+ Flask REST API (`backend/`) utilizing SQLAlchemy, keyed HMAC-SHA256 OTP hashing, and transactional email delivery via the Resend API.

---

## Real Email OTP Recovery Backend Setup

The LockNest account recovery system uses a dedicated, secure backend service located in the `backend/` directory. The mobile application never stores API keys or SMTP passwords.

### 1. Prerequisites
- Python 3.10+
- A Resend account ([resend.com](https://resend.com))

### 2. Quickstart
```bash
# Navigate to backend directory
cd backend

# Create and activate virtual environment
python -m venv venv
# On Windows PowerShell:
.\venv\Scripts\Activate.ps1
# On macOS/Linux:
source venv/bin/activate

# Install dependencies
pip install -r requirements.txt

# Configure environment variables
cp .env.example .env
```

### 3. Environment Configuration (`backend/.env`)
Edit `backend/.env` with your values:
```ini
FLASK_ENV=production
DEBUG=False
PORT=5000
HOST=0.0.0.0

# Generate via: python -c "import secrets; print(secrets.token_hex(32))"
APP_SECRET_KEY=your_cryptographically_secure_32_byte_secret_key

# SQLite (default) or PostgreSQL
DATABASE_URL=sqlite:///locknest_recovery.db

# Resend API Key from https://resend.com/api-keys
RESEND_API_KEY=re_your_actual_key_here

# Verified sending domain or onboarding@resend.dev (for initial testing)
RESEND_FROM_EMAIL=LockNest Security <recovery@yourdomain.com>

OTP_EXPIRY_SECONDS=300
RESEND_COOLDOWN_SECONDS=60
MAX_FAILED_OTP_ATTEMPTS=5
RECOVERY_TOKEN_EXPIRY_SECONDS=600
```

### 4. Running the Server
```bash
python app.py
```
By default, the server runs on `http://0.0.0.0:5000`.

### 5. Running Backend Automated Tests
```bash
pytest backend/tests -v
```

---

## Connecting the Android App to the Backend

1. **Android Emulator:**
   - Use `http://10.0.2.2:5000` as the backend URL in LockNest Settings -> **Recovery Backend & Email**.
2. **Physical Android Device on Local Wi-Fi:**
   - Use `http://<YOUR_PC_LAN_IP>:5000` (ensure your PC firewall permits inbound traffic on port 5000).
3. **Production Deployment:**
   - Deploy the backend using Gunicorn / Docker / Cloud Run behind HTTPS (e.g., `https://api.yourdomain.com`).
   - Configure `https://api.yourdomain.com` in LockNest Settings.

---

## Security Guarantees

1. **No Fake OTPs / No Bypass:**
   - An email is only marked verified after real OTP verification through the backend.
   - The insecure "Proceed with Unverified Email" bypass has been completely removed.
2. **Keyed Hashing:**
   - OTPs are never stored in plaintext on disk or in the database.
   - Stored using HMAC-SHA256 keyed with `APP_SECRET_KEY` and challenge salts.
3. **Single-Use Recovery Authorization:**
   - Verified OTP issues a short-lived (10-minute) single-use authorization token (`recoveryToken`).
   - Consumed atomically on the server when the Master PIN reset completes.
   - Replay attacks are rejected.
4. **Master PIN & Profile Isolation:**
   - The Master PIN is never sent to the backend or email provider.
   - PIN recovery does not modify, delete, or reset profiles or blocked-app lists.
