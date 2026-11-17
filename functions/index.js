const functions = require("firebase-functions");
const admin = require("firebase-admin");
const {
  RECOVERY_TOKEN_LIFETIME_MS,
  hashToken,
  generateSecureToken,
  validateAuthContext,
  validateAppCheck,
  evaluateRateLimit,
  evaluateFinalization
} = require("./recoveryCore");

admin.initializeApp();
const db = admin.firestore();

const ENFORCE_APP_CHECK = process.env.ENFORCE_APP_CHECK === "true";

/**
 * Callable Function: authorizeMasterPinRecovery
 *
 * Enforces:
 * - Firebase Auth (context.auth.uid)
 * - Verified email (context.auth.token.email_verified)
 * - Recent re-authentication (auth_time <= 10 min)
 * - App Check (if enforced in production)
 * - Device and UID atomic rate limiting via Firestore transaction
 * - Generates secure random token, stores only SHA-256 hash in Firestore
 */
exports.authorizeMasterPinRecovery = functions
  .region("us-central1")
  .runWith({ enforceAppCheck: ENFORCE_APP_CHECK })
  .https.onCall(async (data, context) => {
    // 1. Verify Authentication & Email Verification & Recent Auth
    const uid = validateAuthContext(context, true);
    validateAppCheck(context, ENFORCE_APP_CHECK);

    const deviceId = data && data.deviceId ? String(data.deviceId).trim() : "";
    if (!deviceId) {
      throw new functions.https.HttpsError(
        "invalid-argument",
        "A valid deviceId must be provided."
      );
    }

    const nowMs = Date.now();
    const uidRateLimitRef = db.collection("recovery_rate_limits").doc(`uid_${uid}`);
    const deviceRateLimitRef = db.collection("recovery_rate_limits").doc(`device_${deviceId}`);

    // 2. Atomic Rate-Limiting Transaction (Reads first, then writes)
    await db.runTransaction(async (transaction) => {
      const uidDoc = await transaction.get(uidRateLimitRef);
      const deviceDoc = await transaction.get(deviceRateLimitRef);

      const uidLimit = evaluateRateLimit(uidDoc.exists ? uidDoc.data() : null, nowMs);
      if (!uidLimit.allowed) {
        throw new functions.https.HttpsError("resource-exhausted", uidLimit.reason);
      }

      const deviceLimit = evaluateRateLimit(deviceDoc.exists ? deviceDoc.data() : null, nowMs);
      if (!deviceLimit.allowed) {
        throw new functions.https.HttpsError("resource-exhausted", deviceLimit.reason);
      }

      // Write updated counters atomically
      transaction.set(uidRateLimitRef, {
        attempts: uidLimit.newAttempts,
        windowStart: uidLimit.windowStart,
        lastRequestTime: uidLimit.lastRequestTime,
        uid: uid,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      }, { merge: true });

      transaction.set(deviceRateLimitRef, {
        attempts: deviceLimit.newAttempts,
        windowStart: deviceLimit.windowStart,
        lastRequestTime: deviceLimit.lastRequestTime,
        deviceId: deviceId,
        updatedAt: admin.firestore.FieldValue.serverTimestamp()
      }, { merge: true });
    });

    // 3. Generate secure token and compute SHA-256 hash
    const rawToken = generateSecureToken();
    const tokenHash = hashToken(rawToken);
    const expiresAt = nowMs + RECOVERY_TOKEN_LIFETIME_MS;

    const tokenDocRef = db.collection("recovery_tokens").doc(tokenHash);
    await tokenDocRef.set({
      tokenHash: tokenHash,
      uid: uid,
      deviceId: deviceId,
      createdAt: admin.firestore.FieldValue.serverTimestamp(),
      createdAtMs: nowMs,
      expiresAt: expiresAt,
      consumed: false,
      consumedAt: null,
      idempotencyKey: null
    });

    return {
      recoveryToken: rawToken,
      expiresInSeconds: Math.floor(RECOVERY_TOKEN_LIFETIME_MS / 1000)
    };
  });

/**
 * Callable Function: finalizeMasterPinRecovery
 *
 * Enforces:
 * - Firebase Auth (context.auth.uid)
 * - Verified email (context.auth.token.email_verified)
 * - App Check (if enforced in production)
 * - SHA-256 token lookup
 * - Atomic transaction for single-use token consumption & idempotency
 * - Device and UID binding
 */
exports.finalizeMasterPinRecovery = functions
  .region("us-central1")
  .runWith({ enforceAppCheck: ENFORCE_APP_CHECK })
  .https.onCall(async (data, context) => {
    // 1. Verify Authentication & Email Verification
    const uid = validateAuthContext(context, false);
    validateAppCheck(context, ENFORCE_APP_CHECK);

    const rawToken = data && data.recoveryToken ? String(data.recoveryToken).trim() : "";
    const deviceId = data && data.deviceId ? String(data.deviceId).trim() : "";
    const idempotencyKey = data && data.idempotencyKey ? String(data.idempotencyKey).trim() : "";

    if (!rawToken || !deviceId || !idempotencyKey) {
      throw new functions.https.HttpsError(
        "invalid-argument",
        "recoveryToken, deviceId, and idempotencyKey are all required."
      );
    }

    const tokenHash = hashToken(rawToken);
    const tokenDocRef = db.collection("recovery_tokens").doc(tokenHash);
    const auditDocRef = db.collection("recovery_audit_logs").doc();

    const result = await db.runTransaction(async (transaction) => {
      const tokenDoc = await transaction.get(tokenDocRef);
      const tokenData = tokenDoc.exists ? tokenDoc.data() : null;

      let decision;
      try {
        decision = evaluateFinalization({
          tokenData,
          callerUid: uid,
          deviceId,
          idempotencyKey,
          nowMs: Date.now()
        });
      } catch (err) {
        const httpsErrorCode =
          err.code === "not-found" ? "not-found" :
          err.code === "permission-denied" ? "permission-denied" :
          err.code === "deadline-exceeded" ? "deadline-exceeded" :
          err.code === "failed-precondition" ? "failed-precondition" :
          "internal";
        throw new functions.https.HttpsError(httpsErrorCode, err.message);
      }

      if (decision.status === "IDEMPOTENT_SUCCESS") {
        return {
          success: true,
          message: decision.message,
          finalizedAt: decision.finalizedAt
        };
      }

      // Consume the token atomically
      transaction.update(tokenDocRef, {
        consumed: true,
        consumedAt: decision.consumedAt,
        idempotencyKey: idempotencyKey,
        finalizedByUid: uid
      });

      // Write immutable audit log
      transaction.set(auditDocRef, {
        uid: uid,
        deviceId: deviceId,
        idempotencyKey: idempotencyKey,
        tokenHash: tokenHash,
        action: "MASTER_PIN_RECOVERED",
        timestamp: admin.firestore.FieldValue.serverTimestamp(),
        timestampMs: decision.consumedAt
      });

      return {
        success: true,
        message: "Master PIN recovery finalized successfully.",
        finalizedAt: decision.consumedAt
      };
    });

    return result;
  });
