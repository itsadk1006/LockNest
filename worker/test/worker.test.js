const { test, describe, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");

const {
  generateOtp,
  generateRandomHex,
  hashSha256,
  hashOtpWithHmac,
  verifyOtp
} = require("../src/crypto");

const {
  verifyFirebaseIdToken,
  setTestJwks,
  parseJwt
} = require("../src/auth");

const {
  checkAndUpdateRateLimit,
  handleRequestOtp,
  handleVerifyOtp,
  handleCompleteRecovery
} = require("../src/recovery");

const { fetch: workerFetch } = require("../src/index");
const { MockD1 } = require("./mockD1");

const TEST_PROJECT_ID = "locknest-d24e9";
const TEST_HMAC_SECRET = "test-super-secret-hmac-key-12345";
const TEST_UID = "firebase-user-aditya-1006";
const TEST_EMAIL = "aditya@example.com";
const TEST_DEVICE_ID = "locknest-dev-test-uuid";

// Generate test RSA Key Pair for JWT signing
let testKeyPair;
let testPublicKeyJwk;

async function setupTestKeys() {
  testKeyPair = await crypto.webcrypto.subtle.generateKey(
    {
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256"
    },
    true,
    ["sign", "verify"]
  );

  testPublicKeyJwk = await crypto.webcrypto.subtle.exportKey("jwk", testKeyPair.publicKey);
  testPublicKeyJwk.kid = "test-kid-1";
  testPublicKeyJwk.alg = "RS256";

  setTestJwks([testPublicKeyJwk]);
}

function base64UrlEncode(buffer) {
  let base64;
  if (typeof buffer === "string") {
    base64 = Buffer.from(buffer).toString("base64");
  } else {
    base64 = Buffer.from(buffer).toString("base64");
  }
  return base64.replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function createSignedFirebaseToken({
  uid = TEST_UID,
  email = TEST_EMAIL,
  email_verified = true,
  projectId = TEST_PROJECT_ID,
  authAgeSeconds = 60,
  expOffsetSeconds = 3600
}) {
  const now = Math.floor(Date.now() / 1000);
  const header = {
    alg: "RS256",
    kid: "test-kid-1",
    typ: "JWT"
  };

  const payload = {
    iss: `https://securetoken.google.com/${projectId}`,
    aud: projectId,
    auth_time: now - authAgeSeconds,
    user_id: uid,
    sub: uid,
    iat: now - authAgeSeconds,
    exp: now + expOffsetSeconds,
    email: email,
    email_verified: email_verified,
    firebase: {
      identities: { email: [email] },
      sign_in_provider: "password"
    }
  };

  const encHeader = base64UrlEncode(JSON.stringify(header));
  const encPayload = base64UrlEncode(JSON.stringify(payload));
  const signedContent = `${encHeader}.${encPayload}`;

  const enc = new TextEncoder();
  const signatureBuffer = await crypto.webcrypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    testKeyPair.privateKey,
    enc.encode(signedContent)
  );

  const encSignature = base64UrlEncode(new Uint8Array(signatureBuffer));
  return `${signedContent}.${encSignature}`;
}

describe("1. Cryptographic Security Tests", () => {
  test("generateOtp generates uniform 6-digit string", () => {
    for (let i = 0; i < 20; i++) {
      const otp = generateOtp();
      assert.equal(otp.length, 6);
      assert.match(otp, /^\d{6}$/);
    }
  });

  test("hashOtpWithHmac requires secret and generates 64-character hex", async () => {
    await assert.rejects(async () => {
      await hashOtpWithHmac("123456", "salt", null);
    }, /Server HMAC secret is required/);

    const hash1 = await hashOtpWithHmac("123456", "salt1", TEST_HMAC_SECRET);
    assert.equal(hash1.length, 64);

    // Different secret or salt produces different hash
    const hash2 = await hashOtpWithHmac("123456", "salt2", TEST_HMAC_SECRET);
    const hash3 = await hashOtpWithHmac("123456", "salt1", "different-secret");
    assert.notEqual(hash1, hash2);
    assert.notEqual(hash1, hash3);
  });

  test("verifyOtp correctly validates OTP and rejects wrong or malformed OTP", async () => {
    const salt = "salt-xyz";
    const hash = await hashOtpWithHmac("456789", salt, TEST_HMAC_SECRET);

    assert.equal(await verifyOtp("456789", salt, hash, TEST_HMAC_SECRET), true);
    assert.equal(await verifyOtp("000000", salt, hash, TEST_HMAC_SECRET), false);
    assert.equal(await verifyOtp("45678", salt, hash, TEST_HMAC_SECRET), false);
    assert.equal(await verifyOtp("abcdef", salt, hash, TEST_HMAC_SECRET), false);
  });

  test("hashSha256 produces valid 64-char hex string", async () => {
    const hash = await hashSha256("test-token-value");
    assert.equal(hash.length, 64);
    assert.match(hash, /^[0-9a-f]{64}$/);
  });
});

describe("2. Firebase Token Verification Tests", () => {
  beforeEach(async () => {
    await setupTestKeys();
  });

  test("valid token with verified email and recent auth passes verification", async () => {
    const token = await createSignedFirebaseToken({ authAgeSeconds: 120 });
    const payload = await verifyFirebaseIdToken(token, TEST_PROJECT_ID, true);
    assert.equal(payload.sub, TEST_UID);
    assert.equal(payload.email, TEST_EMAIL);
    assert.equal(payload.email_verified, true);
  });

  test("rejects token when email is not verified", async () => {
    const token = await createSignedFirebaseToken({ email_verified: false });
    await assert.rejects(async () => {
      await verifyFirebaseIdToken(token, TEST_PROJECT_ID, true);
    }, (err) => err.status === 403 && /Email must be verified/.test(err.message));
  });

  test("rejects token when auth_time is older than 10 minutes (600s)", async () => {
    const token = await createSignedFirebaseToken({ authAgeSeconds: 650 });
    await assert.rejects(async () => {
      await verifyFirebaseIdToken(token, TEST_PROJECT_ID, true);
    }, (err) => err.status === 401 && /Recent re-authentication required/.test(err.message));
  });

  test("allows older auth when requireRecentAuth is false", async () => {
    const token = await createSignedFirebaseToken({ authAgeSeconds: 650 });
    const payload = await verifyFirebaseIdToken(token, TEST_PROJECT_ID, false);
    assert.equal(payload.sub, TEST_UID);
  });

  test("rejects expired token", async () => {
    const token = await createSignedFirebaseToken({ expOffsetSeconds: -10 });
    await assert.rejects(async () => {
      await verifyFirebaseIdToken(token, TEST_PROJECT_ID, false);
    }, (err) => err.status === 401 && /token has expired/.test(err.message));
  });

  test("rejects token with mismatched audience or issuer", async () => {
    const token = await createSignedFirebaseToken({ projectId: "malicious-project" });
    await assert.rejects(async () => {
      await verifyFirebaseIdToken(token, TEST_PROJECT_ID, false);
    }, (err) => err.status === 401 && /issuer mismatch/.test(err.message));
  });
});

describe("3. D1 Recovery & Rate-Limiting State Machine Tests", () => {
  let db;

  beforeEach(() => {
    db = new MockD1();
  });

  test("checkAndUpdateRateLimit enforces 60s cooldown and max 5 requests per hour", async () => {
    const rateKey = "uid:test-user-1";
    const now = 10000000;

    // First request: allowed
    const r1 = await checkAndUpdateRateLimit(db, rateKey, now);
    assert.equal(r1.allowed, true);

    // Request within 60s: blocked by cooldown
    const r2 = await checkAndUpdateRateLimit(db, rateKey, now + 30000);
    assert.equal(r2.allowed, false);
    assert.match(r2.reason, /cooldown in effect/);

    // Request after 61s: allowed
    const r3 = await checkAndUpdateRateLimit(db, rateKey, now + 61000);
    assert.equal(r3.allowed, true);

    // Fast-forward attempts to reach limit
    await checkAndUpdateRateLimit(db, rateKey, now + 125000);
    await checkAndUpdateRateLimit(db, rateKey, now + 190000);
    await checkAndUpdateRateLimit(db, rateKey, now + 260000);

    // 6th request within hour: blocked by max attempts
    const r6 = await checkAndUpdateRateLimit(db, rateKey, now + 330000);
    assert.equal(r6.allowed, false);
    assert.match(r6.reason, /Maximum recovery requests reached/);

    // Request after 1 hour: window resets and allowed
    const rAfterHour = await checkAndUpdateRateLimit(db, rateKey, now + 3700000);
    assert.equal(rAfterHour.allowed, true);
  });

  test("handleRequestOtp creates challenge in D1 and invalidates previous challenge", async () => {
    const now = 1000000;
    const res1 = await handleRequestOtp(db, {
      uid: TEST_UID,
      email: TEST_EMAIL,
      deviceId: TEST_DEVICE_ID,
      hmacSecret: TEST_HMAC_SECRET,
      resendApiKey: "mock_key",
      nowMs: now
    });

    assert.equal(res1.success, true);
    assert.equal(typeof res1.sessionToken, "string");
    assert.equal(res1.expiresInSeconds, 300);

    const storedChallenge1 = db.otpChallenges.get(res1.sessionToken);
    assert.ok(storedChallenge1);
    assert.equal(storedChallenge1.consumed, 0);

    // Next request after cooldown invalidates previous challenge
    const res2 = await handleRequestOtp(db, {
      uid: TEST_UID,
      email: TEST_EMAIL,
      deviceId: TEST_DEVICE_ID,
      hmacSecret: TEST_HMAC_SECRET,
      resendApiKey: "mock_key",
      nowMs: now + 65000
    });

    assert.notEqual(res1.sessionToken, res2.sessionToken);
    assert.equal(storedChallenge1.consumed, 1); // Previous invalidated
    const storedChallenge2 = db.otpChallenges.get(res2.sessionToken);
    assert.equal(storedChallenge2.consumed, 0);
  });

  test("handleVerifyOtp verifies correct OTP and rejects wrong attempts", async () => {
    const now = 2000000;
    // Set up a test challenge directly
    const sessionToken = "session-test-token-1";
    const otp = "849201";
    const salt = "salt-test-1";
    const otpHash = await hashOtpWithHmac(otp, salt, TEST_HMAC_SECRET);

    db.otpChallenges.set(sessionToken, {
      session_token: sessionToken,
      uid: TEST_UID,
      email: TEST_EMAIL,
      device_id: TEST_DEVICE_ID,
      otp_hash: otpHash,
      otp_salt: salt,
      created_at: now,
      expires_at: now + 300000,
      attempts: 0,
      max_attempts: 5,
      consumed: 0
    });

    // Device mismatch rejected
    await assert.rejects(async () => {
      await handleVerifyOtp(db, {
        uid: TEST_UID,
        sessionToken,
        otp,
        deviceId: "wrong-device",
        hmacSecret: TEST_HMAC_SECRET,
        nowMs: now + 1000
      });
    }, (err) => err.status === 403 && /Device binding mismatch/.test(err.message));

    // Wrong OTP increments attempts
    await assert.rejects(async () => {
      await handleVerifyOtp(db, {
        uid: TEST_UID,
        sessionToken,
        otp: "000000",
        deviceId: TEST_DEVICE_ID,
        hmacSecret: TEST_HMAC_SECRET,
        nowMs: now + 2000
      });
    }, (err) => err.status === 401 && /4 attempts remaining/.test(err.message));

    assert.equal(db.otpChallenges.get(sessionToken).attempts, 1);

    // Correct OTP succeeds and issues single-use recovery grant
    const result = await handleVerifyOtp(db, {
      uid: TEST_UID,
      sessionToken,
      otp,
      deviceId: TEST_DEVICE_ID,
      hmacSecret: TEST_HMAC_SECRET,
      nowMs: now + 3000
    });

    assert.equal(result.success, true);
    assert.equal(typeof result.recoveryToken, "string");
    assert.equal(result.expiresInSeconds, 900);
    assert.equal(db.otpChallenges.get(sessionToken).consumed, 1);

    // Replay of consumed OTP challenge rejected
    await assert.rejects(async () => {
      await handleVerifyOtp(db, {
        uid: TEST_UID,
        sessionToken,
        otp,
        deviceId: TEST_DEVICE_ID,
        hmacSecret: TEST_HMAC_SECRET,
        nowMs: now + 4000
      });
    }, (err) => err.status === 400 && /already been used/.test(err.message));
  });

  test("handleVerifyOtp locks session after 5 failed attempts", async () => {
    const now = 3000000;
    const sessionToken = "session-test-token-lockout";
    const salt = "salt-test-lockout";
    const otpHash = await hashOtpWithHmac("111111", salt, TEST_HMAC_SECRET);

    db.otpChallenges.set(sessionToken, {
      session_token: sessionToken,
      uid: TEST_UID,
      email: TEST_EMAIL,
      device_id: TEST_DEVICE_ID,
      otp_hash: otpHash,
      otp_salt: salt,
      created_at: now,
      expires_at: now + 300000,
      attempts: 4, // 4 failed attempts already
      max_attempts: 5,
      consumed: 0
    });

    // 5th failed attempt invalidates session
    await assert.rejects(async () => {
      await handleVerifyOtp(db, {
        uid: TEST_UID,
        sessionToken,
        otp: "000000",
        deviceId: TEST_DEVICE_ID,
        hmacSecret: TEST_HMAC_SECRET,
        nowMs: now + 1000
      });
    }, (err) => err.status === 401 && /Too many failed attempts/.test(err.message));

    assert.equal(db.otpChallenges.get(sessionToken).consumed, 1);
  });

  test("handleCompleteRecovery enforces single-use grant and handles idempotency replay", async () => {
    const now = 4000000;
    const rawRecoveryToken = "raw-recovery-token-for-finalization";
    const tokenHash = await hashSha256(rawRecoveryToken);
    const idempotencyKey = "idempotency-key-uuid-1234";

    db.recoveryGrants.set(tokenHash, {
      token_hash: tokenHash,
      uid: TEST_UID,
      device_id: TEST_DEVICE_ID,
      created_at: now,
      expires_at: now + 900000,
      consumed: 0,
      consumed_at: null,
      idempotency_key: null
    });

    // 1. First finalization succeeds
    const res1 = await handleCompleteRecovery(db, {
      uid: TEST_UID,
      recoveryToken: rawRecoveryToken,
      deviceId: TEST_DEVICE_ID,
      idempotencyKey,
      nowMs: now + 1000
    });

    assert.equal(res1.success, true);
    assert.equal(db.recoveryGrants.get(tokenHash).consumed, 1);
    assert.equal(db.auditLogs.length, 1);

    // 2. Idempotent replay with same deviceId and idempotencyKey succeeds
    const resIdempotent = await handleCompleteRecovery(db, {
      uid: TEST_UID,
      recoveryToken: rawRecoveryToken,
      deviceId: TEST_DEVICE_ID,
      idempotencyKey,
      nowMs: now + 2000
    });

    assert.equal(resIdempotent.success, true);
    assert.match(resIdempotent.message, /already finalized successfully/);

    // 3. Replay with different idempotency key fails
    await assert.rejects(async () => {
      await handleCompleteRecovery(db, {
        uid: TEST_UID,
        recoveryToken: rawRecoveryToken,
        deviceId: TEST_DEVICE_ID,
        idempotencyKey: "different-idempotency-key",
        nowMs: now + 3000
      });
    }, (err) => err.status === 400 && /already been consumed/.test(err.message));

    // 4. Replay from different deviceId fails
    await assert.rejects(async () => {
      await handleCompleteRecovery(db, {
        uid: TEST_UID,
        recoveryToken: rawRecoveryToken,
        deviceId: "attacker-device",
        idempotencyKey,
        nowMs: now + 4000
      });
    }, (err) => err.status === 400 && /already been consumed/.test(err.message));
  });

  test("handleCompleteRecovery rejects expired recovery grant", async () => {
    const now = 5000000;
    const rawRecoveryToken = "expired-recovery-token";
    const tokenHash = await hashSha256(rawRecoveryToken);

    db.recoveryGrants.set(tokenHash, {
      token_hash: tokenHash,
      uid: TEST_UID,
      device_id: TEST_DEVICE_ID,
      created_at: now - 1000000,
      expires_at: now - 1000, // Expired
      consumed: 0,
      consumed_at: null,
      idempotency_key: null
    });

    await assert.rejects(async () => {
      await handleCompleteRecovery(db, {
        uid: TEST_UID,
        recoveryToken: rawRecoveryToken,
        deviceId: TEST_DEVICE_ID,
        idempotencyKey: "key-1",
        nowMs: now
      });
    }, (err) => err.status === 410 && /expired/.test(err.message));
  });
});

describe("4. Cloudflare Worker HTTP Endpoint Integration Tests", () => {
  let db;
  let env;

  beforeEach(async () => {
    await setupTestKeys();
    db = new MockD1();
    env = {
      DB: db,
      FIREBASE_PROJECT_ID: TEST_PROJECT_ID,
      OTP_HMAC_SECRET: TEST_HMAC_SECRET,
      RESEND_API_KEY: "mock_test_key",
      SENDER_EMAIL: "LockNest Security <onboarding@resend.dev>"
    };
  });

  test("GET /health returns 200 OK", async () => {
    const request = new Request("https://recovery.locknest.app/health", { method: "GET" });
    const response = await workerFetch(request, env);
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.status, "ok");
    assert.equal(body.service, "locknest-recovery-worker");
  });

  test("OPTIONS returns 204 with CORS headers", async () => {
    const request = new Request("https://recovery.locknest.app/recovery/request-otp", { method: "OPTIONS" });
    const response = await workerFetch(request, env);
    assert.equal(response.status, 204);
    assert.ok(response.headers.get("access-control-allow-origin"));
  });

  test("End-to-End Recovery Flow via Worker HTTP Endpoints", async () => {
    const idToken = await createSignedFirebaseToken({ authAgeSeconds: 30 });

    // 1. POST /recovery/request-otp
    const req1 = new Request("https://recovery.locknest.app/recovery/request-otp", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${idToken}`
      },
      body: JSON.stringify({ deviceId: TEST_DEVICE_ID })
    });

    const res1 = await workerFetch(req1, env);
    assert.equal(res1.status, 200);
    const body1 = await res1.json();
    assert.equal(body1.success, true);
    assert.ok(body1.sessionToken);
    assert.equal(body1.expiresInSeconds, 300);

    // Retrieve the generated challenge from MockD1 and set a known OTP hash for fast deterministic test
    const challenge = db.otpChallenges.get(body1.sessionToken);
    assert.ok(challenge);
    const knownOtp = "739104";
    challenge.otp_hash = await hashOtpWithHmac(knownOtp, challenge.otp_salt, TEST_HMAC_SECRET);

    // 2. POST /recovery/verify-otp
    const req2 = new Request("https://recovery.locknest.app/recovery/verify-otp", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${idToken}`
      },
      body: JSON.stringify({
        sessionToken: body1.sessionToken,
        otp: knownOtp,
        deviceId: TEST_DEVICE_ID
      })
    });

    const res2 = await workerFetch(req2, env);
    assert.equal(res2.status, 200);
    const body2 = await res2.json();
    assert.equal(body2.success, true);
    assert.ok(body2.recoveryToken);

    // 3. POST /recovery/complete
    const idempotencyKey = "client-idempotency-key-7788";
    const req3 = new Request("https://recovery.locknest.app/recovery/complete", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${idToken}`
      },
      body: JSON.stringify({
        recoveryToken: body2.recoveryToken,
        deviceId: TEST_DEVICE_ID,
        idempotencyKey
      })
    });

    const res3 = await workerFetch(req3, env);
    assert.equal(res3.status, 200);
    const body3 = await res3.json();
    assert.equal(body3.success, true);
    assert.match(body3.message, /finalized successfully/);
  });
});
