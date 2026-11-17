package com.lockee.myapplication.security

import android.content.Context

data class RateLimitDecision(
    val nextFailedAttempts: Int,
    val lockoutEndTimestamp: Long,
    val triggeredLockout: Boolean
)

object RateLimitManager {

    private const val PREFS_NAME = "rate_limit_prefs"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_END_TIMESTAMP = "lockout_end_timestamp"

    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_DURATION_MS = 300000L // 5 minutes (300,000 ms)

    fun evaluateFailedAttempt(previousAttempts: Int, nowMs: Long): RateLimitDecision {
        val next = previousAttempts + 1
        return if (next >= MAX_ATTEMPTS) {
            RateLimitDecision(
                nextFailedAttempts = 0,
                lockoutEndTimestamp = nowMs + LOCKOUT_DURATION_MS,
                triggeredLockout = true
            )
        } else {
            RateLimitDecision(
                nextFailedAttempts = next,
                lockoutEndTimestamp = 0L,
                triggeredLockout = false
            )
        }
    }

    fun computeRemainingLockoutMs(lockoutEndTimestamp: Long, nowMs: Long): Long {
        return if (lockoutEndTimestamp > nowMs) lockoutEndTimestamp - nowMs else 0L
    }

    fun incrementFailedAttempt(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
        val decision = evaluateFailedAttempt(currentAttempts, System.currentTimeMillis())

        val editor = prefs.edit()
        editor.putInt(KEY_FAILED_ATTEMPTS, decision.nextFailedAttempts)
        if (decision.triggeredLockout) {
            editor.putLong(KEY_LOCKOUT_END_TIMESTAMP, decision.lockoutEndTimestamp)
        }
        editor.commit()

        return isLockedOut(context)
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_END_TIMESTAMP)
            .commit()
    }

    fun isLockedOut(context: Context): Boolean {
        return getRemainingLockoutTime(context) > 0
    }

    fun getMaxAttempts(): Int = MAX_ATTEMPTS

    fun getLockoutDurationMs(): Long = LOCKOUT_DURATION_MS

    fun getFailedAttempts(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
    }

    fun getRemainingLockoutTime(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lockoutEnd = prefs.getLong(KEY_LOCKOUT_END_TIMESTAMP, 0L)
        return computeRemainingLockoutMs(lockoutEnd, System.currentTimeMillis())
    }
}
