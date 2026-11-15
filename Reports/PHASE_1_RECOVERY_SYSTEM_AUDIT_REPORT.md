# LockNest – Phase 1: Existing Recovery System Audit Report
**Date:** November 16, 2026  
**Auditor:** Antigravity AI Security Assistant  
**Target:** LockNest – Secure Android App Locker (`com.lockee.myapplication`)  
**Git Checkpoint:** `pre-real-otp-checkpoint` (Commit `433e447`)

---

## 1. Executive Summary

This audit evaluates the current account recovery architecture of **LockNest**, specifically examining recovery email registration, OTP verification, Forgot PIN flows, and integration with core security managers (`PinManager`, `RateLimitManager`, `ProfileManager`, `SecureKeyManager`).

The objective is to eliminate all insecure/unverified recovery fallbacks, remove mock/local verification paths, and establish an end-to-end production-grade email OTP recovery system powered by a Python Flask REST backend and transactional email delivery via the Resend API.

---

## 2. Component-by-Component Security Audit

### 2.1 Master PIN Architecture (`PinManager.kt`)
- **Algorithm:** PBKDF2WithHmacSHA256 (10,000 iterations, 256-bit output length).
- **Salt Generation:** 16-byte cryptographically secure random salt generated via `java.security.SecureRandom`.
- **Comparison:** Constant-time byte comparison using `MessageDigest.isEqual` to prevent timing attacks.
- **Storage:** Persisted in `lockee_prefs` (`pin_hash`, `pin_salt`). Plaintext PIN is never stored or logged.
- **Scope Analysis:** The Master PIN is **GLOBAL** across the entire device installation. Profiles do not maintain separate PINs; profiles manage distinct subsets of locked applications (`lockedApps`).
- **Audit Verdict:** Highly secure cryptographic implementation. Must be preserved entirely during recovery. Recovery must update this PIN hash without weakening iterations or salt entropy.

### 2.2 Rate Limiting & Brute-Force Protection (`RateLimitManager.kt`)
- **Policy:** Maximum 5 failed attempts before triggering a 30-second lockout (`30,000 ms`).
- **Lockout Tracking:** Stored in `rate_limit_prefs` (`failed_attempts`, `lockout_end_timestamp`).
- **Recovery Requirement:** Successful Master PIN recovery must securely reset these lockout counters (`RateLimitManager.reset(context)`), restoring user access after verified recovery.
- **Audit Verdict:** Fully operational and safe.

### 2.3 Profile & App Data Isolation (`ProfileManager.kt`)
- **Structure:** `Profile` data class stores `name`, `lockedApps: List<LockedApp>`, `color: Int`, `lastUsed: Long`.
- **State Storage:** Persisted in `lockee_profile_prefs` as JSON.
- **Security Scope:** Recovery must **never** modify, delete, or reset profiles or their configured `lockedApps`. It must only reset the authentication credential (the Master PIN) and brute-force lockout counters.
- **Audit Verdict:** The separation between authentication credentials (`PinManager`) and policy profiles (`ProfileManager`) is clean. Profile isolation is preserved by design if recovery strictly targets `PinManager`.

### 2.4 Android Keystore Security (`SecureKeyManager.kt`)
- **Hardware Backing:** Generates an AES-256 GCM key in `AndroidKeyStore` (`KEY_ALIAS = "abhinithwoona"`).
- **Audit Verdict:** Key is non-exportable and protected by hardware/TEE where available. We can extend hardware-backed cryptographic identity for device-bound recovery verification.

### 2.5 Existing Recovery & Registration Screens
#### A. `SecuritySetupScreen.kt` (Onboarding Step 2: REGISTER_EMAIL)
- **Vulnerability Found (CRITICAL):**
  - Lines 574–596 contain a fallback prompt: `"Proceed with Unverified Email"` when `BackendConfig.isConfigured()` is false.
  - Tapping this saved the email with `verified = false` (`AccountSecurityManager.saveRegisteredEmail(context, email, verified = false)`) and advanced the setup wizard to Step 3 (Biometrics).
  - This allows an unverified email to be recorded into persistent preferences.
- **Remediation Plan:** Completely remove the "Proceed with Unverified Email" bypass. An email must never be saved as a recovery channel without successful real OTP verification from the backend. The setup wizard must require backend availability or provide clear instructions on configuring the backend endpoint before proceeding.

#### B. `ResetPinScreen.kt` (Forgot PIN & Recovery Workflow)
- **Flow:**
  1. `EMAIL_VERIFICATION`: Prompt user for email, send OTP via backend, verify OTP.
  2. `ENTER_NEW_PIN`: Enter new 6-digit PIN.
  3. `CONFIRM_NEW_PIN`: Confirm 6-digit PIN.
  4. `BIOMETRIC_VERIFY`: Biometric check or verified-email fallback.
  5. `PIN_CHANGED_SUCCESS`: Success message & "Login Again".
- **Issues Identified:**
  - `AccountSecurityManager.issueRecoveryToken(activity)` generates a local UUID and stores it in SharedPreferences. This is client-controlled and not validated or signed by a remote server.
  - If the client calls `verifyOtp`, the backend must issue an unpredictable, single-use, server-tracked authorization token. Then, when resetting the PIN, the client must submit this token to the backend (`/api/v1/recovery/complete`) so the server atomically marks it consumed.
  - The email input field defaults to the stored email, but the prompt requires that if no verified email exists, recovery must show a clear explanation and **refuse to offer email recovery**. Furthermore, the registered email displayed should be masked (e.g., `u***r@d***n.com`) for privacy.

#### C. `AndroidManifest.xml` (Network Permissions)
- **Critical Deficiency Found:**
  - `AndroidManifest.xml` only declares `<uses-permission android:name="android.permission.USE_BIOMETRIC" />`.
  - Missing: `<uses-permission android:name="android.permission.INTERNET" />`.
  - Without `android.permission.INTERNET`, any HTTP/HTTPS network calls to the Flask backend result in `java.lang.SecurityException: Permission denied (missing INTERNET permission)`.
- **Remediation Plan:** Add `android.permission.INTERNET` to `AndroidManifest.xml` and add a network security configuration for development emulator (`10.0.2.2`) vs production HTTPS.

---

## 3. Existing Network Interfaces & Models

| File | Existing State | Required Update |
|---|---|---|
| `BackendConfig.kt` | SharedPreferences storage for `backend_base_url` | Add validation, default local dev IP, and clear status inspection |
| `BackendModels.kt` | `OtpSession`, `VerificationToken`, `BackendResult` | Expand to include Device Binding metadata, recovery completion request/response models |
| `EmailVerificationBackend.kt` | Interface with `checkStatus`, `requestOtp`, `verifyOtp` | Add `completeRecovery(token, ...)` and `checkEmailStatus(email)` methods |
| `HttpEmailVerificationBackend.kt` | Direct `HttpURLConnection` calls | Wire up full REST endpoints, error parsing, and device-bound token headers |
| `LockNestBackendProvider.kt` | Injection provider for automated testing | Retain test injection capability while defaulting to production HTTP client |

---

## 4. Phase-by-Phase Roadmap

1. **Phase 2 – Flask Backend:** Create `backend/` directory with production-ready structure (`app.py`, `config.py`, `models/`, `routes/`, `services/`, `security/`, `tests/`, `requirements.txt`, `.env.example`).
2. **Phase 3 – Resend Email Integration:** Implement `EmailService` utilizing Resend API with HTML/plain-text LockNest branding and strict error handling.
3. **Phase 4 – OTP Security:** Implement 6-digit CSPRNG OTP generation, 5-minute expiry, single-use state, HMAC-SHA256 hashed storage, max 5 attempts, and 60-second cooldown.
4. **Phase 5 – Secure Recovery Authorization:** Server-issued, device-bound, short-lived single-use recovery authorization token consumed atomically on completion.
5. **Phase 6 & 7 – Android UI & Recovery Engine:** Remove unverified email options; implement masked email display; wire up real backend calls, device binding, and atomic PIN reset.
6. **Phase 8 & 9 – Profile & Network Security:** Verify profile isolation; enforce `android.permission.INTERNET` and strict HTTPS policies.
7. **Phase 10 & 11 – Testing & Deployment:** Execute backend test suite, run Android unit tests and APK build, and document deployment & Resend DNS setup.
8. **Phase 12 – Comprehensive Implementation Report & Documentation.**
