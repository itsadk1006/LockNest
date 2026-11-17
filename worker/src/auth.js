/**
 * Firebase ID Token Verification via Google JWKS & Web Crypto
 * Validates: signature (RS256), issuer, audience, expiry, email_verified, and recent authentication
 */

const cryptoObj = (typeof crypto !== "undefined" && crypto.subtle)
  ? crypto
  : (typeof require !== "undefined" ? require("crypto").webcrypto : null);

const GOOGLE_JWKS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const MAX_AUTH_AGE_SECONDS = 600; // 10 minutes recent authentication requirement

// In-memory cache for Google public JWKs
let cachedJwks = null;
let jwksCacheExpiresAt = 0;

/**
 * Base64URL decode helper
 */
function base64UrlDecode(str) {
  let base64 = str.replace(/-/g, "+").replace(/_/g, "/");
  while (base64.length % 4 !== 0) {
    base64 += "=";
  }
  if (typeof atob === "function") {
    const raw = atob(base64);
    const bytes = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) {
      bytes[i] = raw.charCodeAt(i);
    }
    return bytes;
  } else {
    return Buffer.from(base64, "base64");
  }
}

/**
 * Parses and decodes JWT header and payload without signature check
 */
function parseJwt(token) {
  const parts = token.split(".");
  if (parts.length !== 3) {
    throw new Error("Malformed JWT token.");
  }

  const dec = new TextDecoder();
  const headerBytes = base64UrlDecode(parts[0]);
  const payloadBytes = base64UrlDecode(parts[1]);

  let header;
  let payload;
  try {
    header = JSON.parse(dec.decode(headerBytes));
    payload = JSON.parse(dec.decode(payloadBytes));
  } catch (_e) {
    throw new Error("Invalid JWT JSON payload.");
  }

  return {
    header,
    payload,
    signedContent: parts[0] + "." + parts[1],
    signatureBytes: base64UrlDecode(parts[2])
  };
}

/**
 * Fetches Google's public JWK set for Firebase Auth tokens
 */
async function fetchGoogleJwks() {
  const now = Date.now();
  if (cachedJwks && now < jwksCacheExpiresAt) {
    return cachedJwks;
  }

  const response = await fetch(GOOGLE_JWKS_URL);
  if (!response.ok) {
    throw new Error(`Failed to fetch Google public JWKS: ${response.status}`);
  }

  const data = await response.json();
  if (!data || !Array.isArray(data.keys)) {
    throw new Error("Invalid JWKS response structure from Google.");
  }

  // Parse Cache-Control max-age or default to 1 hour
  let maxAge = 3600;
  const cacheControl = response.headers.get("cache-control");
  if (cacheControl) {
    const match = cacheControl.match(/max-age=(\d+)/);
    if (match) {
      maxAge = parseInt(match[1], 10);
    }
  }

  cachedJwks = data.keys;
  jwksCacheExpiresAt = now + (maxAge * 1000);
  return cachedJwks;
}

/**
 * Allows injecting custom JWKS for automated offline unit tests
 */
function setTestJwks(keys) {
  cachedJwks = keys;
  jwksCacheExpiresAt = Date.now() + 86400000;
}

/**
 * Verifies a Firebase ID token.
 *
 * @param {string} token Raw JWT token string
 * @param {string} projectId Expected Firebase project ID (e.g., "locknest-d24e9")
 * @param {boolean} requireRecentAuth Whether to require auth_time within last 10 minutes
 * @param {number} [nowSecondsOverride] Optional timestamp for deterministic testing
 * @returns {Promise<object>} Decoded token payload if valid
 */
async function verifyFirebaseIdToken(token, projectId, requireRecentAuth = true, nowSecondsOverride = null) {
  if (!token || typeof token !== "string") {
    const err = new Error("Bearer authentication token is required.");
    err.status = 401;
    throw err;
  }

  const { header, payload, signedContent, signatureBytes } = parseJwt(token);

  if (header.alg !== "RS256") {
    const err = new Error(`Unsupported token algorithm '${header.alg}'. Expected RS256.`);
    err.status = 401;
    throw err;
  }

  if (!header.kid) {
    const err = new Error("Token header missing key identifier (kid).");
    err.status = 401;
    throw err;
  }

  const nowSeconds = nowSecondsOverride !== null ? nowSecondsOverride : Math.floor(Date.now() / 1000);

  // 1. Verify Claims
  const expectedIssuer = `https://securetoken.google.com/${projectId}`;
  if (payload.iss !== expectedIssuer) {
    const err = new Error(`Token issuer mismatch. Expected '${expectedIssuer}', got '${payload.iss}'.`);
    err.status = 401;
    throw err;
  }

  if (payload.aud !== projectId) {
    const err = new Error(`Token audience mismatch. Expected '${projectId}', got '${payload.aud}'.`);
    err.status = 401;
    throw err;
  }

  if (!payload.sub || typeof payload.sub !== "string" || payload.sub.trim() === "") {
    const err = new Error("Token subject (UID) is missing or invalid.");
    err.status = 401;
    throw err;
  }

  if (!payload.exp || payload.exp <= nowSeconds) {
    const err = new Error("Firebase ID token has expired. Please refresh your session.");
    err.status = 401;
    throw err;
  }

  if (payload.iat && payload.iat > (nowSeconds + 300)) {
    const err = new Error("Token issued in the future (clock skew exceeded).");
    err.status = 401;
    throw err;
  }

  // 2. Email verification enforcement
  if (!payload.email_verified) {
    const err = new Error("Email must be verified before performing Master PIN recovery.");
    err.status = 403;
    throw err;
  }

  // 3. Recent re-authentication requirement (<= 10 minutes)
  if (requireRecentAuth) {
    const authTime = payload.auth_time;
    if (!authTime || (nowSeconds - authTime) > MAX_AUTH_AGE_SECONDS) {
      const err = new Error("Recent re-authentication required. Please re-enter your password to proceed.");
      err.status = 401;
      throw err;
    }
  }

  // 4. Cryptographic RS256 signature verification via JWKS
  const jwkKeys = await fetchGoogleJwks();
  const matchedJwk = jwkKeys.find(k => k.kid === header.kid);
  if (!matchedJwk) {
    const err = new Error(`No matching public key found for kid '${header.kid}'.`);
    err.status = 401;
    throw err;
  }

  const cryptoKey = await cryptoObj.subtle.importKey(
    "jwk",
    matchedJwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );

  const enc = new TextEncoder();
  const signedBytes = enc.encode(signedContent);
  const isValid = await cryptoObj.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    signatureBytes,
    signedBytes
  );

  if (!isValid) {
    const err = new Error("Firebase ID token signature verification failed.");
    err.status = 401;
    throw err;
  }

  return payload;
}

module.exports = {
  verifyFirebaseIdToken,
  parseJwt,
  setTestJwks,
  MAX_AUTH_AGE_SECONDS
};
