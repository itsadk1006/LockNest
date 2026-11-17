/**
 * LockNest Cloudflare Worker: Master PIN Recovery Service
 *
 * REST Endpoints:
 * - GET  /health
 * - POST /recovery/request-otp
 * - POST /recovery/verify-otp
 * - POST /recovery/complete
 */

import { verifyFirebaseIdToken } from "./auth.js";
import {
  handleRequestOtp,
  handleVerifyOtp,
  handleCompleteRecovery
} from "./recovery.js";

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
  "Content-Type": "application/json"
};

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: CORS_HEADERS
  });
}

function errorResponse(err) {
  const status = err.status || 500;
  const message = err.message || "Internal server error";
  return new Response(JSON.stringify({ error: message }), {
    status,
    headers: CORS_HEADERS
  });
}

function extractBearerToken(request) {
  const authHeader = request.headers.get("Authorization") || "";
  if (authHeader.startsWith("Bearer ")) {
    return authHeader.slice(7).trim();
  }
  return null;
}

async function handleFetch(request, env, _ctx) {
  const url = new URL(request.url);

  // Handle CORS preflight
  if (request.method === "OPTIONS") {
    return new Response(null, {
      status: 204,
      headers: CORS_HEADERS
    });
  }

  // Health check endpoint
  if (url.pathname === "/health" && request.method === "GET") {
    return jsonResponse({
      status: "ok",
      service: "locknest-recovery-worker",
      timestamp: new Date().toISOString()
    });
  }

  // Only POST allowed for recovery endpoints
  if (request.method !== "POST") {
    return errorResponse({ status: 405, message: `Method '${request.method}' not allowed.` });
  }

  const projectId = env.FIREBASE_PROJECT_ID || "locknest-d24e9";
  const hmacSecret = env.OTP_HMAC_SECRET || "locknest-default-dev-hmac-secret-change-in-prod";
  const resendApiKey = env.RESEND_API_KEY || "mock_resend_key";
  const senderEmail = env.SENDER_EMAIL;
  const db = env.DB || env.locknest_recovery_d1;

  if (!db) {
    return errorResponse({ status: 500, message: "Database binding (env.DB) is not configured." });
  }

  try {
    let body = {};
    if (request.headers.get("Content-Type")?.includes("application/json")) {
      try {
        body = await request.json();
      } catch (_e) {
        return errorResponse({ status: 400, message: "Invalid JSON request body." });
      }
    }

    // 1. Request OTP
    if (url.pathname === "/recovery/request-otp") {
      const token = extractBearerToken(request);
      // Require recent authentication (<= 10 min) and verified email
      const auth = await verifyFirebaseIdToken(token, projectId, true);

      const result = await handleRequestOtp(db, {
        uid: auth.sub,
        email: auth.email,
        deviceId: body.deviceId,
        hmacSecret,
        resendApiKey,
        senderEmail
      });
      return jsonResponse(result);
    }

    // 2. Verify OTP
    if (url.pathname === "/recovery/verify-otp") {
      const token = extractBearerToken(request);
      const auth = await verifyFirebaseIdToken(token, projectId, false);

      const result = await handleVerifyOtp(db, {
        uid: auth.sub,
        sessionToken: body.sessionToken,
        otp: body.otp,
        deviceId: body.deviceId,
        hmacSecret
      });
      return jsonResponse(result);
    }

    // 3. Complete Recovery
    if (url.pathname === "/recovery/complete") {
      const token = extractBearerToken(request);
      const auth = await verifyFirebaseIdToken(token, projectId, false);

      const result = await handleCompleteRecovery(db, {
        uid: auth.sub,
        recoveryToken: body.recoveryToken,
        deviceId: body.deviceId,
        idempotencyKey: body.idempotencyKey
      });
      return jsonResponse(result);
    }

    return errorResponse({ status: 404, message: `Endpoint '${url.pathname}' not found.` });
  } catch (err) {
    return errorResponse(err);
  }
}

export default {
  async fetch(request, env, ctx) {
    return handleFetch(request, env, ctx);
  }
};

export { handleFetch };
