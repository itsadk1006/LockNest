package com.lockee.myapplication.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RateLimitManagerTest {

    @Test
    fun `first four failed attempts do not trigger lockout`() {
        var attempts = 0
        for (i in 1..4) {
            val decision = RateLimitManager.evaluateFailedAttempt(attempts, nowMs = 1_000L)
            assertFalse(decision.triggeredLockout)
            assertEquals(i, decision.nextFailedAttempts)
            assertEquals(0L, decision.lockoutEndTimestamp)
            attempts = decision.nextFailedAttempts
        }
    }

    @Test
    fun `fifth failed attempt triggers 30 second lockout and resets counter`() {
        val now = 100_000L
        val decision = RateLimitManager.evaluateFailedAttempt(previousAttempts = 4, nowMs = now)

        assertTrue(decision.triggeredLockout)
        assertEquals(0, decision.nextFailedAttempts)
        assertEquals(now + RateLimitManager.getLockoutDurationMs(), decision.lockoutEndTimestamp)
    }

    @Test
    fun `computeRemainingLockoutMs returns remaining window and clamps at zero`() {
        assertEquals(12_500L, RateLimitManager.computeRemainingLockoutMs(130_000L, 117_500L))
        assertEquals(0L, RateLimitManager.computeRemainingLockoutMs(130_000L, 130_000L))
        assertEquals(0L, RateLimitManager.computeRemainingLockoutMs(130_000L, 145_000L))
    }
}
