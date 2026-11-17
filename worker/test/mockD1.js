/**
 * In-memory Mock D1 Database for Automated Testing
 */

class MockD1 {
  constructor() {
    this.rateLimits = new Map();
    this.otpChallenges = new Map();
    this.recoveryGrants = new Map();
    this.auditLogs = [];
  }

  reset() {
    this.rateLimits.clear();
    this.otpChallenges.clear();
    this.recoveryGrants.clear();
    this.auditLogs = [];
  }

  prepare(query) {
    const trimmed = query.trim().replace(/\s+/g, " ");
    const db = this;

    return {
      bind(...args) {
        return {
          async first() {
            // Rate limit select
            if (trimmed.startsWith("SELECT attempts, window_start, last_request_time FROM rate_limits WHERE rate_key = ?")) {
              const key = args[0];
              return db.rateLimits.get(key) || null;
            }

            // OTP challenge select
            if (trimmed.startsWith("SELECT session_token, uid, email, device_id, otp_hash, otp_salt, expires_at, attempts, max_attempts, consumed FROM otp_challenges WHERE session_token = ?")) {
              const token = args[0];
              return db.otpChallenges.get(token) || null;
            }

            // Recovery grant select
            if (trimmed.startsWith("SELECT token_hash, uid, device_id, expires_at, consumed, consumed_at, idempotency_key FROM recovery_grants WHERE token_hash = ?")) {
              const tokenHash = args[0];
              return db.recoveryGrants.get(tokenHash) || null;
            }

            return null;
          },

          async run() {
            // Rate limit insert
            if (trimmed.startsWith("INSERT INTO rate_limits (rate_key, attempts, window_start, last_request_time) VALUES (?, 1, ?, ?)")) {
              const [rate_key, window_start, last_request_time] = args;
              db.rateLimits.set(rate_key, {
                attempts: 1,
                window_start,
                last_request_time
              });
              return { success: true };
            }

            // Rate limit update
            if (trimmed.startsWith("UPDATE rate_limits SET attempts = ?, window_start = ?, last_request_time = ? WHERE rate_key = ?")) {
              const [attempts, window_start, last_request_time, rate_key] = args;
              db.rateLimits.set(rate_key, {
                attempts,
                window_start,
                last_request_time
              });
              return { success: true };
            }

            // Invalidate active challenges for uid/device
            if (trimmed.startsWith("UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE uid = ? AND device_id = ? AND consumed = 0")) {
              const [consumed_at, uid, device_id] = args;
              for (const [_, c] of db.otpChallenges) {
                if (c.uid === uid && c.device_id === device_id && c.consumed === 0) {
                  c.consumed = 1;
                  c.consumed_at = consumed_at;
                }
              }
              return { success: true };
            }

            // Insert OTP challenge
            if (trimmed.includes("INSERT INTO otp_challenges")) {
              const [
                session_token, uid, email, device_id, otp_hash, otp_salt, created_at, expires_at, max_attempts
              ] = args;
              db.otpChallenges.set(session_token, {
                session_token,
                uid,
                email,
                device_id,
                otp_hash,
                otp_salt,
                created_at,
                expires_at,
                attempts: 0,
                max_attempts,
                consumed: 0,
                consumed_at: null
              });
              return { success: true };
            }

            // Update OTP challenge consumed
            if (trimmed.startsWith("UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE session_token = ? AND consumed = 0")) {
              const [consumed_at, session_token] = args;
              const c = db.otpChallenges.get(session_token);
              if (c && c.consumed === 0) {
                c.consumed = 1;
                c.consumed_at = consumed_at;
              }
              return { success: true };
            }

            // Update OTP challenge (consumed expiration or lockout)
            if (trimmed.startsWith("UPDATE otp_challenges SET consumed = 1, consumed_at = ? WHERE session_token = ?")) {
              const [consumed_at, session_token] = args;
              const c = db.otpChallenges.get(session_token);
              if (c) {
                c.consumed = 1;
                c.consumed_at = consumed_at;
              }
              return { success: true };
            }

            // Update OTP challenge attempts
            if (trimmed.startsWith("UPDATE otp_challenges SET attempts = ?, consumed = ? WHERE session_token = ?")) {
              const [attempts, consumed, session_token] = args;
              const c = db.otpChallenges.get(session_token);
              if (c) {
                c.attempts = attempts;
                c.consumed = consumed;
              }
              return { success: true };
            }

            // Insert recovery grant
            if (trimmed.includes("INSERT INTO recovery_grants")) {
              const [token_hash, uid, device_id, created_at, expires_at] = args;
              db.recoveryGrants.set(token_hash, {
                token_hash,
                uid,
                device_id,
                created_at,
                expires_at,
                consumed: 0,
                consumed_at: null,
                idempotency_key: null
              });
              return { success: true };
            }

            // Update recovery grant consumed
            if (trimmed.startsWith("UPDATE recovery_grants")) {
              const [consumed_at, idempotency_key, token_hash] = args;
              const g = db.recoveryGrants.get(token_hash);
              if (g && g.consumed === 0) {
                g.consumed = 1;
                g.consumed_at = consumed_at;
                g.idempotency_key = idempotency_key;
              }
              return { success: true };
            }

            // Insert audit log
            if (trimmed.includes("INSERT INTO recovery_audit_logs")) {
              const [id, uid, device_id, token_hash, idempotency_key, action, timestamp] = args;
              db.auditLogs.push({ id, uid, device_id, token_hash, idempotency_key, action, timestamp });
              return { success: true };
            }

            return { success: true };
          }
        };
      }
    };
  }
}

module.exports = { MockD1 };
