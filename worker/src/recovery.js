/**
 * Recovery Business Logic for Cloudflare D1
 * Implements atomic rate limiting, challenge life-cycle, OTP verification, and single-use recovery grants
 */

const {
  generateOtp,
  generateRandomHex,
  hashSha256,
  hashOtpWithHmac,
  verifyOtp
} = require("./crypto");
const { sendOtpEmail } = require("./resend");

const OTP_LIFETIME_MS = 5 * 60 * 1000; // 5 minutes
const GRANT_LIFETIME_MS = 15 * 60 * 1000; // 15 minutes
const RATE_LIMIT_COOLDOWN_MS = 60 * 1000; // 60-second cooldown
const RATE_LIMIT_WINDOW_MS = 60 * 60 * 1000; // 1-hour window
const RATE_LIMIT_MAX_ATTEMPTS = 5; // 5 attempts per window
const MAX_VERIFICATION_ATTEMPTS = 5;

/**
 * Checks and updates rate limits in D1.
 */
async function checkAndUpdateRateLimit(db, rateKey, nowMs) {
  const selectStmt = db.prepare("SELECT attempts, window_start, last_request_time FROM rate_limits WHERE rate_key = ?");
  const record = await selectStmt.bind(rateKey).first();

  if (!record) {
    const insertStmt = db.prepare(
      "INSERT INTO rate_limits (rate_key, attempts, window_start, last_request_time) VALUES (?, 1, ?, ?)"
    );
    await insertStmt.bind(rateKey, nowMs, nowMs).run();
    return { allowed: true };
  }

  const lastTime = record.last_request_time || 0;
  if ((nowMs - lastTime) < RATE_LIMIT_COOLDOWN_MS) {
    const waitSec = Math.ceil((RATE_LIMIT_COOLDOWN_MS - (nowMs - lastTime)) / 1000);
    return {
      allowed: false,
      reason: `Rate limit cooldown in effect. Please wait ${waitSec} seconds.`
    };
  }

  let windowStart = record.window_start || nowMs;
  let attempts = record.attempts || 0;

  if ((nowMs - windowStart) > RATE_LIMIT_WINDOW_MS) {
    // Window expired: reset window
    windowStart = nowMs;
    attempts = 1;
  } else {
    if (attempts >= RATE_LIMIT_MAX_ATTEMPTS) {
      return {
        allowed: false,
        reason: "Maximum recovery requests reached for this hour. Please try again later."
      };
    }
    attempts += 1;
  }

  const updateStmt = db.prepare(
    "UPDATE rate_limits SET attempts = ?, window_start = ?, last_request_time = ? WHERE rate_key = ?"
  );
  await updateStmt.bind(attempts, windowStart, nowMs, rateKey).run();
  return { allowed: true };
}

/**
 * Requests an OTP for Master PIN recovery.
 */
async function handleRequestOtp(db, { uid, email, deviceId, hmacSecret, resendApiKey, senderEmail, nowMs = Date.now() }) {
  if (!deviceId || typeof deviceId !== "string" || deviceId.trim() === "") {
    const err = new Error("A valid deviceId is required.");
    err.status = 400;
    throw err;
  }

  // 1. Enforce rate limiting per UID and per Device
  const uidLimit = await checkAndUpdateRateLimit(db, `uid:${uid}`, nowMs);
  if (!uidLimit.allowed) {
    const err = new Error(uidLimit.reason);
    err.status = 429;
    throw err;
  }

  const devLimit = await checkAndUpdateRateLimit(db, `dev:${deviceId}`, nowMs);
  if (!devLimit.allowed) {
    const err = new Error(devLimit.reason);
    err.status = 429;
    throw err;
  }

  // 2. Invalidate any existing active challenges for this user/device
  const invalidateStmt = db.prepare(
    "UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE uid = ? AND device_id = ? AND consumed = 0"
  );
  await invalidateStmt.bind(nowMs, uid, deviceId).run();

  // 3. Generate secure OTP, salt, and HMAC hash
  const otp = generateOtp();
  const salt = generateRandomHex(16);
  const otpHash = await hashOtpWithHmac(otp, salt, hmacSecret);

  const sessionToken = generateRandomHex(32);
  const expiresAt = nowMs + OTP_LIFETIME_MS;

  // 4. Store challenge in D1
  const insertStmt = db.prepare(`
    INSERT INTO otp_challenges (
      session_token, uid, email, device_id, otp_hash, otp_salt, created_at, expires_at, attempts, max_attempts, consumed
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, 0)
  `);
  await insertStmt.bind(
    sessionToken,
    uid,
    email,
    deviceId,
    otpHash,
    salt,
    nowMs,
    expiresAt,
    MAX_VERIFICATION_ATTEMPTS
  ).run();

  // 5. Dispatch email via Resend
  await sendOtpEmail({
    toEmail: email,
    otp: otp,
    resendApiKey: resendApiKey,
    senderEmail: senderEmail
  });

  return {
    success: true,
    sessionToken: sessionToken,
    expiresInSeconds: Math.floor(OTP_LIFETIME_MS / 1000),
    cooldownSeconds: Math.floor(RATE_LIMIT_COOLDOWN_MS / 1000)
  };
}

/**
 * Verifies OTP and issues a single-use recovery grant.
 */
async function handleVerifyOtp(db, { uid, sessionToken, otp, deviceId, hmacSecret, nowMs = Date.now() }) {
  if (!sessionToken || !otp || !deviceId) {
    const err = new Error("sessionToken, otp, and deviceId are all required.");
    err.status = 400;
    throw err;
  }

  // 1. Fetch challenge
  const selectStmt = db.prepare(`
    SELECT session_token, uid, email, device_id, otp_hash, otp_salt, expires_at, attempts, max_attempts, consumed
    FROM otp_challenges WHERE session_token = ?
  `);
  const challenge = await selectStmt.bind(sessionToken).first();

  if (!challenge || challenge.uid !== uid) {
    const err = new Error("Invalid or nonexistent recovery session.");
    err.status = 404;
    throw err;
  }

  if (challenge.device_id !== deviceId) {
    const err = new Error("Device binding mismatch.");
    err.status = 403;
    throw err;
  }

  if (challenge.consumed === 1) {
    const err = new Error("This verification code has already been used.");
    err.status = 400;
    throw err;
  }

  if (nowMs > challenge.expires_at) {
    await db.prepare("UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE session_token = ?")
      .bind(nowMs, sessionToken).run();
    const err = new Error("Verification code has expired. Please request a new code.");
    err.status = 410;
    throw err;
  }

  if (challenge.attempts >= challenge.max_attempts) {
    await db.prepare("UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE session_token = ?")
      .bind(nowMs, sessionToken).run();
    const err = new Error("Too many failed attempts. This recovery session has been invalidated.");
    err.status = 429;
    throw err;
  }

  // 2. Verify candidate OTP using server HMAC secret
  const isValid = await verifyOtp(otp, challenge.otp_salt, challenge.otp_hash, hmacSecret);

  if (!isValid) {
    const newAttempts = challenge.attempts + 1;
    const isNowLocked = newAttempts >= challenge.max_attempts;

    await db.prepare("UPDATE otp_challenges SET attempts = ?, consumed = ? WHERE session_token = ?")
      .bind(newAttempts, isNowLocked ? 1 : 0, sessionToken).run();

    const remaining = Math.max(0, challenge.max_attempts - newAttempts);
    const err = new Error(
      isNowLocked
        ? "Too many failed attempts. This recovery session has been invalidated."
        : `Invalid verification code. (${remaining} attempts remaining)`
    );
    err.status = 401;
    throw err;
  }

  // 3. Mark challenge consumed atomically
  await db.prepare("UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE session_token = ? AND consumed = 0")
    .bind(nowMs, sessionToken).run();

  // 4. Issue single-use recovery grant
  const rawRecoveryToken = generateRandomHex(32);
  const tokenHash = await hashSha256(rawRecoveryToken);
  const grantExpiresAt = nowMs + GRANT_LIFETIME_MS;

  await db.prepare(`
    INSERT INTO recovery_grants (token_hash, uid, device_id, created_at, expires_at, consumed, idempotency_key)
    VALUES (?, ?, ?, ?, ?, 0, NULL)
  `).bind(tokenHash, uid, deviceId, nowMs, grantExpiresAt).run();

  return {
    success: true,
    recoveryToken: rawRecoveryToken,
    expiresInSeconds: Math.floor(GRANT_LIFETIME_MS / 1000)
  };
}

/**
 * Finalizes recovery grant atomically with idempotency support.
 */
async function handleCompleteRecovery(db, { uid, recoveryToken, deviceId, idempotencyKey, nowMs = Date.now() }) {
  if (!recoveryToken || !deviceId || !idempotencyKey) {
    const err = new Error("recoveryToken, deviceId, and idempotencyKey are all required.");
    err.status = 400;
    throw err;
  }

  const tokenHash = await hashSha256(recoveryToken);
  const grant = await db.prepare(`
    SELECT token_hash, uid, device_id, expires_at, consumed, consumed_at, idempotency_key
    FROM recovery_grants WHERE token_hash = ?
  `).bind(tokenHash).first();

  if (!grant) {
    const err = new Error("Invalid or nonexistent recovery authorization.");
    err.status = 404;
    throw err;
  }

  if (grant.uid !== uid) {
    const err = new Error("Recovery authorization does not belong to the authenticated user.");
    err.status = 403;
    throw err;
  }

  // Idempotency check: if already consumed with same deviceId and idempotencyKey, return success
  if (grant.consumed === 1) {
    if (grant.device_id === deviceId && grant.idempotency_key === idempotencyKey) {
      return {
        success: true,
        message: "Recovery already finalized successfully.",
        finalizedAt: grant.consumed_at
      };
    } else {
      const err = new Error("This recovery token has already been consumed.");
      err.status = 400;
      throw err;
    }
  }

  if (grant.device_id !== deviceId) {
    const err = new Error("Device binding mismatch.");
    err.status = 403;
    throw err;
  }

  if (nowMs > grant.expires_at) {
    const err = new Error("Recovery authorization has expired. Please restart recovery.");
    err.status = 410;
    throw err;
  }

  // Atomically consume grant
  const updateResult = await db.prepare(`
    UPDATE recovery_grants
    SET consumed = 1, consumed_at = ?, idempotency_key = ?
    WHERE token_hash = ? AND consumed = 0
  `).bind(nowMs, idempotencyKey, tokenHash).run();

  // Audit log entry
  const auditId = generateRandomHex(16);
  await db.prepare(`
    INSERT INTO recovery_audit_logs (id, uid, device_id, token_hash, idempotency_key, action, timestamp)
    VALUES (?, ?, ?, ?, ?, 'MASTER_PIN_RECOVERED', ?)
  `).bind(auditId, uid, deviceId, tokenHash, idempotencyKey, nowMs).run();

  return {
    success: true,
    message: "Master PIN recovery finalized successfully.",
    finalizedAt: nowMs
  };
}

module.exports = {
  OTP_LIFETIME_MS,
  GRANT_LIFETIME_MS,
  RATE_LIMIT_COOLDOWN_MS,
  RATE_LIMIT_WINDOW_MS,
  RATE_LIMIT_MAX_ATTEMPTS,
  MAX_VERIFICATION_ATTEMPTS,
  checkAndUpdateRateLimit,
  handleRequestOtp,
  handleVerifyOtp,
  handleCompleteRecovery
};
