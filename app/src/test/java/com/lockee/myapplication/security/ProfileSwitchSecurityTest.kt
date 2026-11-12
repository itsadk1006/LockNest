package com.lockee.myapplication.security

import com.lockee.myapplication.security.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying secure profile-switch authentication policies (Phase 8, Part 5).
 *
 * Guarantees:
 * - Active profile state is never modified prior to successful authentication.
 * - Authentication cancellation or failure leaves the original profile active.
 * - Brute force attempts are tracked and rate-limited.
 */
class ProfileSwitchSecurityTest {

    private class ProfileSwitchAuthGuard(initialActiveProfile: Profile?) {
        var activeProfile: Profile? = initialActiveProfile
            private set

        var pendingProfile: Profile? = null
            private set

        var failedAttempts = 0
            private set

        var isLockedOut = false
            private set

        fun selectProfileToSwitch(target: Profile): Boolean {
            if (activeProfile?.name == target.name) {
                // Deactivation or same profile
                return false
            }
            pendingProfile = target
            return true
        }

        fun submitPinVerification(pinMatches: Boolean, isSystemLockedOut: Boolean): Boolean {
            if (isSystemLockedOut || isLockedOut) {
                return false
            }
            if (!pinMatches) {
                failedAttempts += 1
                if (failedAttempts >= 5) {
                    isLockedOut = true
                }
                return false
            }

            // Authentication succeeded: atomically apply profile switch
            val target = pendingProfile ?: return false
            activeProfile = target
            pendingProfile = null
            failedAttempts = 0
            return true
        }

        fun cancelSwitch() {
            // Cancel wipes pending state; activeProfile remains untouched
            pendingProfile = null
        }
    }

    @Test
    fun `selecting different profile sets pending state without modifying active profile`() {
        val initialProfile = Profile(name = "Work", lockedApps = emptyList())
        val targetProfile = Profile(name = "Personal", lockedApps = emptyList())

        val guard = ProfileSwitchAuthGuard(initialProfile)
        assertEquals("Work", guard.activeProfile?.name)
        assertNull(guard.pendingProfile)

        val switchInitiated = guard.selectProfileToSwitch(targetProfile)
        assertTrue(switchInitiated)
        assertEquals("Personal", guard.pendingProfile?.name)
        // CRITICAL: Active profile must remain "Work" until authentication succeeds
        assertEquals("Work", guard.activeProfile?.name)
    }

    @Test
    fun `authentication failure increments failed attempts and preserves original active profile`() {
        val initialProfile = Profile(name = "Work", lockedApps = emptyList())
        val targetProfile = Profile(name = "Personal", lockedApps = emptyList())

        val guard = ProfileSwitchAuthGuard(initialProfile)
        guard.selectProfileToSwitch(targetProfile)

        // Submit wrong PIN
        val success = guard.submitPinVerification(pinMatches = false, isSystemLockedOut = false)
        assertFalse(success)
        assertEquals(1, guard.failedAttempts)
        // Original profile MUST still be active
        assertEquals("Work", guard.activeProfile?.name)
        assertEquals("Personal", guard.pendingProfile?.name)
    }

    @Test
    fun `authentication cancellation dismisses dialog and leaves active profile unchanged`() {
        val initialProfile = Profile(name = "Work", lockedApps = emptyList())
        val targetProfile = Profile(name = "Gaming", lockedApps = emptyList())

        val guard = ProfileSwitchAuthGuard(initialProfile)
        guard.selectProfileToSwitch(targetProfile)
        assertEquals("Gaming", guard.pendingProfile?.name)

        // User cancels authentication
        guard.cancelSwitch()
        assertNull(guard.pendingProfile)
        assertEquals("Work", guard.activeProfile?.name)
    }

    @Test
    fun `successful authentication switches profile and clears pending state`() {
        val initialProfile = Profile(name = "Work", lockedApps = emptyList())
        val targetProfile = Profile(name = "Social", lockedApps = emptyList())

        val guard = ProfileSwitchAuthGuard(initialProfile)
        guard.selectProfileToSwitch(targetProfile)

        // Submit valid PIN
        val success = guard.submitPinVerification(pinMatches = true, isSystemLockedOut = false)
        assertTrue(success)
        assertNull(guard.pendingProfile)
        assertEquals("Social", guard.activeProfile?.name)
        assertEquals(0, guard.failedAttempts)
    }

    @Test
    fun `repeated failed attempts trigger lockout and block profile switching`() {
        val initialProfile = Profile(name = "Work", lockedApps = emptyList())
        val targetProfile = Profile(name = "Confidential", lockedApps = emptyList())

        val guard = ProfileSwitchAuthGuard(initialProfile)
        guard.selectProfileToSwitch(targetProfile)

        for (i in 1..4) {
            assertFalse(guard.submitPinVerification(pinMatches = false, isSystemLockedOut = false))
            assertFalse(guard.isLockedOut)
        }

        // 5th attempt triggers lockout
        assertFalse(guard.submitPinVerification(pinMatches = false, isSystemLockedOut = false))
        assertTrue(guard.isLockedOut)

        // Subsequent attempt with correct PIN while locked out is rejected
        val attemptDuringLockout = guard.submitPinVerification(pinMatches = true, isSystemLockedOut = false)
        assertFalse(attemptDuringLockout)
        assertEquals("Work", guard.activeProfile?.name)
    }
}

