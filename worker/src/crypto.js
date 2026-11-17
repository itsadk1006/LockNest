/**
 * Cryptographic utilities for LockNest Recovery Worker
 * Compatible with Cloudflare Workers (Web Crypto) and Node.js >= 18
 */

const cryptoObj = (typeof crypto !== "undefined" && crypto.subtle)
  ? crypto
  : (typeof require !== "undefined" ? require("crypto").webcrypto : null);

/**
 * Generates a cryptographically secure 6-digit numeric OTP ("000000" - "999999").
 * Uses rejection sampling to ensure unbiased, uniform distribution.
 */
function generateOtp() {
  const maxValid = 4294000000; // largest multiple of 1,000,000 below 2^32
  const buffer = new Uint32Array(1);
  let value;
  do {
    cryptoObj.getRandomValues(buffer);
    value = buffer[0];
  } while (value >= maxValid);

  const otpNumber = value % 1000000;
  return otpNumber.toString().padStart(6, "0");
}

/**
 * Generates high-entropy random bytes formatted as a hex string.
 */
function generateRandomHex(byteCount = 32) {
  const buffer = new Uint8Array(byteCount);
  cryptoObj.getRandomValues(buffer);
  return Array.from(buffer)
    .map(b => b.toString(16).padStart(2, "0"))
    .join("");
}

/**
 * Computes SHA-256 hash of a string, returning a 64-character hex string.
 */
async function hashSha256(input) {
  const enc = new TextEncoder();
  const data = enc.encode(input);
  const hashBuffer = await cryptoObj.subtle.digest("SHA-256", data);
  const hashArray = Array.from(new Uint8Array(hashBuffer));
  return hashArray.map(b => b.toString(16).padStart(2, "0")).join("");
}

/**
 * Computes HMAC-SHA256 of OTP combined with unique salt using server-side HMAC secret.
 * Enforces requirement: Do not rely solely on salted SHA-256 for 6-digit OTP storage.
 */
async function hashOtpWithHmac(otp, salt, hmacSecret) {
  if (!hmacSecret || typeof hmacSecret !== "string") {
    throw new Error("Server HMAC secret is required for secure OTP hashing.");
  }
  const enc = new TextEncoder();
  const keyData = enc.encode(hmacSecret);
  const messageData = enc.encode(`${otp}:${salt}`);

  const key = await cryptoObj.subtle.importKey(
    "raw",
    keyData,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );

  const signature = await cryptoObj.subtle.sign("HMAC", key, messageData);
  const sigArray = Array.from(new Uint8Array(signature));
  return sigArray.map(b => b.toString(16).padStart(2, "0")).join("");
}

/**
 * Constant-time string comparison to prevent timing side-channel attacks.
 */
function timingSafeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") {
    return false;
  }
  if (a.length !== b.length) {
    return false;
  }
  let mismatch = 0;
  for (let i = 0; i < a.length; i++) {
    mismatch |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return mismatch === 0;
}

/**
 * Verifies candidate OTP against stored HMAC hash.
 */
async function verifyOtp(candidateOtp, salt, storedHash, hmacSecret) {
  if (!candidateOtp || candidateOtp.length !== 6 || !/^\d{6}$/.test(candidateOtp)) {
    return false;
  }
  const candidateHash = await hashOtpWithHmac(candidateOtp, salt, hmacSecret);
  return timingSafeEqual(candidateHash, storedHash);
}

module.exports = {
  generateOtp,
  generateRandomHex,
  hashSha256,
  hashOtpWithHmac,
  timingSafeEqual,
  verifyOtp
};
