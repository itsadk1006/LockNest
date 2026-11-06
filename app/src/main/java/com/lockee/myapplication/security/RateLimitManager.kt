package com.lockee.myapplication.security

import android.content.Context

object RateLimitManager {

    private const val PREFS_NAME = "rate_limit_prefs"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKOUT_END_TIMESTAMP = "lockout_end_timestamp"

    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_DURATION_MS = 30000L

    fun incrementFailedAttempt(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1

        val editor = prefs.edit()
        if (currentAttempts >= MAX_ATTEMPTS) {
            val lockoutEnd = System.currentTimeMillis() + LOCKOUT_DURATION_MS
            editor.putLong(KEY_LOCKOUT_END_TIMESTAMP, lockoutEnd)
            editor.putInt(KEY_FAILED_ATTEMPTS, 0)
        } else {
            editor.putInt(KEY_FAILED_ATTEMPTS, currentAttempts)
        }
        editor.apply()

        return isLockedOut(context)
    }

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_FAILED_ATTEMPTS)
            .remove(KEY_LOCKOUT_END_TIMESTAMP)
            .apply()
    }

    fun isLockedOut(context: Context): Boolean {
        return getRemainingLockoutTime(context) > 0
    }

    fun getMaxAttempts(): Int = MAX_ATTEMPTS

    fun getFailedAttempts(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_FAILED_ATTEMPTS, 0)
    }

    fun getRemainingLockoutTime(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lockoutEnd = prefs.getLong(KEY_LOCKOUT_END_TIMESTAMP, 0L)
        val currentTime = System.currentTimeMillis()

        return if (lockoutEnd > currentTime) {
            lockoutEnd - currentTime
        } else {
            0L
        }
    }
}