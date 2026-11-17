const { test, describe } = require("node:test");
const assert = require("node:assert");
const {
  hashToken,
  generateSecureToken,
  validateAuthContext,
  evaluateRateLimit,
  evaluateFinalization,
  RECOVERY_TOKEN_LIFETIME_MS,
  RATE_LIMIT_COOLDOWN_MS,
  RATE_LIMIT_MAX_ATTEMPTS,
  RATE_LIMIT_WINDOW_MS
} = require("../recoveryCore");

describe("Cloud Functions Recovery Core Unit Tests", () => {
  test("hashToken generates valid 64-char SHA-256 hex string", () => {
    const raw = "test-raw-token-12345";
    const hash = hashToken(raw);
    assert.strictEqual(hash.length, 64);
    assert.strictEqual(hash, hashToken(raw)); // Deterministic
    assert.notStrictEqual(hash, hashToken("different-token"));
  });

  test("generateSecureToken generates high-entropy 64-char hex string", () => {
    const token1 = generateSecureToken();
    const token2 = generateSecureToken();
    assert.strictEqual(token1.length, 64);
    assert.strictEqual(token2.length, 64);
    assert.notStrictEqual(token1, token2);
  });

  describe("validateAuthContext", () => {
    test("throws unauthenticated if no context or auth", () => {
      assert.throws(() => validateAuthContext(null), { code: "unauthenticated" });
      assert.throws(() => validateAuthContext({ auth: null }), { code: "unauthenticated" });
      assert.throws(() => validateAuthContext({ auth: {} }), { code: "unauthenticated" });
    });

    test("throws permission-denied if email is not verified", () => {
      const context = {
        auth: {
          uid: "user123",
          token: { email_verified: false, auth_time: Math.floor(Date.now() / 1000) }
        }
      };
      assert.throws(() => validateAuthContext(context), { code: "permission-denied" });
    });

    test("throws unauthenticated if recent auth is required but older than 10 minutes", () => {
      const oldAuthTime = Math.floor(Date.now() / 1000) - 601;
      const context = {
        auth: {
          uid: "user123",
          token: { email_verified: true, auth_time: oldAuthTime }
        }
      };
      assert.throws(() => validateAuthContext(context, true), { code: "unauthenticated" });
    });

    test("allows older auth if requireRecentAuth is false", () => {
      const oldAuthTime = Math.floor(Date.now() / 1000) - 1200; // 20 min ago
      const context = {
        auth: {
          uid: "user123",
          token: { email_verified: true, auth_time: oldAuthTime }
        }
      };
      const uid = validateAuthContext(context, false);
      assert.strictEqual(uid, "user123");
    });

    test("passes with recent auth and verified email", () => {
      const recentAuthTime = Math.floor(Date.now() / 1000) - 30; // 30 sec ago
      const context = {
        auth: {
          uid: "user123",
          token: { email_verified: true, auth_time: recentAuthTime }
        }
      };
      const uid = validateAuthContext(context, true);
      assert.strictEqual(uid, "user123");
    });
  });

  describe("evaluateRateLimit", () => {
    const now = 1_000_000;

    test("allows first request and initializes window", () => {
      const result = evaluateRateLimit(null, now);
      assert.strictEqual(result.allowed, true);
      assert.strictEqual(result.newAttempts, 1);
      assert.strictEqual(result.windowStart, now);
      assert.strictEqual(result.lastRequestTime, now);
    });

    test("blocks request within cooldown period (60 seconds)", () => {
      const record = {
        attempts: 1,
        windowStart: now,
        lastRequestTime: now
      };
      const result = evaluateRateLimit(record, now + 30_000); // 30s later
      assert.strictEqual(result.allowed, false);
      assert.match(result.reason, /Rate limit cooldown in effect/);
    });

    test("allows request after cooldown and increments attempts", () => {
      const record = {
        attempts: 2,
        windowStart: now,
        lastRequestTime: now
      };
      const result = evaluateRateLimit(record, now + 65_000); // 65s later
      assert.strictEqual(result.allowed, true);
      assert.strictEqual(result.newAttempts, 3);
    });

    test("blocks request when max attempts (5) reached within 1-hour window", () => {
      const record = {
        attempts: 5,
        windowStart: now,
        lastRequestTime: now + 500_000
      };
      const result = evaluateRateLimit(record, now + 600_000); // past cooldown, but still in window
      assert.strictEqual(result.allowed, false);
      assert.match(result.reason, /Maximum recovery authorization attempts reached/);
    });

    test("resets window and attempts after 1 hour passes", () => {
      const record = {
        attempts: 5,
        windowStart: now,
        lastRequestTime: now + 500_000
      };
      const result = evaluateRateLimit(record, now + RATE_LIMIT_WINDOW_MS + 10_000);
      assert.strictEqual(result.allowed, true);
      assert.strictEqual(result.newAttempts, 1);
    });
  });

  describe("evaluateFinalization", () => {
    const now = 2_000_000;
    const validToken = {
      uid: "user-alpha",
      deviceId: "device-xyz",
      expiresAt: now + RECOVERY_TOKEN_LIFETIME_MS,
      consumed: false,
      consumedAt: null,
      idempotencyKey: null
    };

    test("throws not-found when tokenData is null", () => {
      assert.throws(
        () => evaluateFinalization({ tokenData: null, callerUid: "user-alpha", deviceId: "device-xyz", idempotencyKey: "idem-1" }),
        { code: "not-found" }
      );
    });

    test("throws permission-denied when callerUid does not match token uid", () => {
      assert.throws(
        () => evaluateFinalization({ tokenData: validToken, callerUid: "user-bravo", deviceId: "device-xyz", idempotencyKey: "idem-1" }),
        { code: "permission-denied" }
      );
    });

    test("throws permission-denied when deviceId does not match token deviceId", () => {
      assert.throws(
        () => evaluateFinalization({ tokenData: validToken, callerUid: "user-alpha", deviceId: "device-other", idempotencyKey: "idem-1" }),
        { code: "permission-denied" }
      );
    });

    test("throws deadline-exceeded when unconsumed token has expired", () => {
      const expiredToken = {
        ...validToken,
        expiresAt: now - 10_000
      };
      assert.throws(
        () => evaluateFinalization({ tokenData: expiredToken, callerUid: "user-alpha", deviceId: "device-xyz", idempotencyKey: "idem-1", nowMs: now }),
        { code: "deadline-exceeded" }
      );
    });

    test("returns CONSUME_NOW for fresh valid token", () => {
      const result = evaluateFinalization({
        tokenData: validToken,
        callerUid: "user-alpha",
        deviceId: "device-xyz",
        idempotencyKey: "idem-1",
        nowMs: now
      });
      assert.strictEqual(result.status, "CONSUME_NOW");
      assert.strictEqual(result.consumedAt, now);
    });

    test("returns IDEMPOTENT_SUCCESS when already consumed with matching UID, deviceId, and idempotencyKey", () => {
      const consumedToken = {
        ...validToken,
        consumed: true,
        consumedAt: now - 50_000,
        idempotencyKey: "idem-1",
        expiresAt: now - 10_000 // Even if token expired later!
      };
      const result = evaluateFinalization({
        tokenData: consumedToken,
        callerUid: "user-alpha",
        deviceId: "device-xyz",
        idempotencyKey: "idem-1",
        nowMs: now
      });
      assert.strictEqual(result.status, "IDEMPOTENT_SUCCESS");
      assert.strictEqual(result.finalizedAt, now - 50_000);
    });

    test("throws failed-precondition when consumed token is replayed with different idempotencyKey", () => {
      const consumedToken = {
        ...validToken,
        consumed: true,
        consumedAt: now - 50_000,
        idempotencyKey: "idem-1"
      };
      assert.throws(
        () => evaluateFinalization({ tokenData: consumedToken, callerUid: "user-alpha", deviceId: "device-xyz", idempotencyKey: "idem-different", nowMs: now }),
        { code: "failed-precondition" }
      );
    });

    test("throws failed-precondition when consumed token is replayed with different deviceId", () => {
      const consumedToken = {
        ...validToken,
        consumed: true,
        consumedAt: now - 50_000,
        idempotencyKey: "idem-1"
      };
      assert.throws(
        () => evaluateFinalization({ tokenData: consumedToken, callerUid: "user-alpha", deviceId: "device-different", idempotencyKey: "idem-1", nowMs: now }),
        { code: "failed-precondition" }
      );
    });
  });
});
