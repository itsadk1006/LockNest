-- ==============================================================================
-- LockNest Cloudflare D1 Database Schema
-- Serverless Storage for Master PIN Recovery OTPs, Rate Limits, and Single-Use Grants
-- ==============================================================================

-- 1. Active and Historical OTP Challenges
CREATE TABLE IF NOT EXISTS otp_challenges (
    session_token TEXT PRIMARY KEY,
    uid TEXT NOT NULL,
    email TEXT NOT NULL,
    device_id TEXT NOT NULL,
    otp_hash TEXT NOT NULL,
    otp_salt TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL DEFAULT 5,
    consumed INTEGER NOT NULL DEFAULT 0,
    consumed_at INTEGER
);

CREATE INDEX IF NOT EXISTS idx_challenges_uid_device ON otp_challenges (uid, device_id);
CREATE INDEX IF NOT EXISTS idx_challenges_expires ON otp_challenges (expires_at);

-- 2. Single-Use Server Recovery Grants (Issued upon OTP Verification)
CREATE TABLE IF NOT EXISTS recovery_grants (
    token_hash TEXT PRIMARY KEY,
    uid TEXT NOT NULL,
    device_id TEXT NOT NULL,
    created_at INTEGER NOT NULL,
    expires_at INTEGER NOT NULL,
    consumed INTEGER NOT NULL DEFAULT 0,
    consumed_at INTEGER,
    idempotency_key TEXT
);

CREATE INDEX IF NOT EXISTS idx_grants_uid ON recovery_grants (uid);
CREATE INDEX IF NOT EXISTS idx_grants_expires ON recovery_grants (expires_at);

-- 3. Distributed Rate Limits (per UID and per Device ID)
CREATE TABLE IF NOT EXISTS rate_limits (
    rate_key TEXT PRIMARY KEY,
    attempts INTEGER NOT NULL DEFAULT 0,
    window_start INTEGER NOT NULL,
    last_request_time INTEGER NOT NULL
);

-- 4. Immutable Recovery Audit Trail
CREATE TABLE IF NOT EXISTS recovery_audit_logs (
    id TEXT PRIMARY KEY,
    uid TEXT NOT NULL,
    device_id TEXT NOT NULL,
    token_hash TEXT NOT NULL,
    idempotency_key TEXT NOT NULL,
    action TEXT NOT NULL,
    timestamp INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_uid ON recovery_audit_logs (uid, timestamp);
