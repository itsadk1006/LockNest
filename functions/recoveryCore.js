const crypto = require("crypto");

const RECOVERY_TOKEN_LIFETIME_MS = 15 * 60 * 1000; // 15 minutes
const MAX_AUTH_AGE_SECONDS = 600; // 10 minutes recent re-authentication requirement
const RATE_LIMIT_WINDOW_MS = 3600 * 1000; // 1 hour
const RATE_LIMIT_MAX_ATTEMPTS = 5; // max 5 recovery requests per hour
const RATE_LIMIT_COOLDOWN_MS = 60 * 1000; // 60-second cooldown between requests

function hashToken(rawToken) {
  return crypto.createHash("sha256").update(rawToken).digest("hex");
}

function generateSecureToken() {
  return crypto.randomBytes(32).toString("hex");
}

/**
 * Validates authentication context.
 */
function validateAuthContext(context, requireRecentAuth = true) {
  if (!context || !context.auth || !context.auth.uid) {
    const error = new Error("Authentication required.");
    error.code = "unauthenticated";
    throw error;
  }

  const token = context.auth.token || {};
  if (!token.email_verified) {
    const error = new Error("Email must be verified before performing Master PIN recovery.");
    error.code = "permission-denied";
    throw error;
  }

  if (requireRecentAuth) {
    const authTime = token.auth_time; // in seconds
    const nowSeconds = Math.floor(Date.now() / 1000);
    if (!authTime || (nowSeconds - authTime) > MAX_AUTH_AGE_SECONDS) {
      const error = new Error("Recent re-authentication required. Please re-enter your password.");
      error.code = "unauthenticated";
      throw error;
    }
  }

  return context.auth.uid;
}

/**
 * Checks App Check verification if enforced.
 */
function validateAppCheck(context, enforce = false) {
  if (enforce && (!context || !context.app)) {
    const error = new Error("App Check verification failed.");
    error.code = "failed-precondition";
    throw error;
  }
}

/**
 * Evaluates rate limiting logic for a given record.
 */
function evaluateRateLimit(record, nowMs) {
  if (!record) {
    return {
      allowed: true,
      newAttempts: 1,
      windowStart: nowMs,
      lastRequestTime: nowMs
    };
  }

  const lastTime = record.lastRequestTime || 0;
  if (nowMs - lastTime < RATE_LIMIT_COOLDOWN_MS) {
    return {
      allowed: false,
      reason: `Rate limit cooldown in effect. Please wait ${Math.ceil((RATE_LIMIT_COOLDOWN_MS - (nowMs - lastTime)) / 1000)} seconds.`
    };
  }

  const windowStart = record.windowStart || nowMs;
  let attempts = record.attempts || 0;

  if (nowMs - windowStart > RATE_LIMIT_WINDOW_MS) {
    // Window expired, reset window
    return {
      allowed: true,
      newAttempts: 1,
      windowStart: nowMs,
      lastRequestTime: nowMs
    };
  }

  if (attempts >= RATE_LIMIT_MAX_ATTEMPTS) {
    return {
      allowed: false,
      reason: "Maximum recovery authorization attempts reached for this hour. Please try again later."
    };
  }

  return {
    allowed: true,
    newAttempts: attempts + 1,
    windowStart: windowStart,
    lastRequestTime: nowMs
  };
}

/**
 * Pure evaluation for finalizeMasterPinRecovery logic.
 */
function evaluateFinalization({ tokenData, callerUid, deviceId, idempotencyKey, nowMs = Date.now() }) {
  if (!tokenData) {
    const error = new Error("Invalid or nonexistent recovery authorization.");
    error.code = "not-found";
    throw error;
  }

  // 1. Verify UID binding FIRST
  if (tokenData.uid !== callerUid) {
    const error = new Error("Recovery authorization does not belong to the authenticated user.");
    error.code = "permission-denied";
    throw error;
  }

  // 2. Check if already consumed (Idempotency handling)
  if (tokenData.consumed === true) {
    if (tokenData.deviceId === deviceId && tokenData.idempotencyKey === idempotencyKey) {
      // Exactly matches previous successful finalization
      return {
        status: "IDEMPOTENT_SUCCESS",
        finalizedAt: tokenData.consumedAt,
        message: "Recovery already finalized successfully."
      };
    } else {
      const error = new Error("This recovery token has already been consumed.");
      error.code = "failed-precondition";
      throw error;
    }
  }

  // 3. Verify device binding
  if (tokenData.deviceId !== deviceId) {
    const error = new Error("Device binding mismatch.");
    error.code = "permission-denied";
    throw error;
  }

  // 4. Enforce expiration for unconsumed token
  if (nowMs > tokenData.expiresAt) {
    const error = new Error("Recovery authorization has expired. Please restart recovery.");
    error.code = "deadline-exceeded";
    throw error;
  }

  return {
    status: "CONSUME_NOW",
    consumedAt: nowMs
  };
}

module.exports = {
  RECOVERY_TOKEN_LIFETIME_MS,
  MAX_AUTH_AGE_SECONDS,
  RATE_LIMIT_WINDOW_MS,
  RATE_LIMIT_MAX_ATTEMPTS,
  RATE_LIMIT_COOLDOWN_MS,
  hashToken,
  generateSecureToken,
  validateAuthContext,
  validateAppCheck,
  evaluateRateLimit,
  evaluateFinalization
};
