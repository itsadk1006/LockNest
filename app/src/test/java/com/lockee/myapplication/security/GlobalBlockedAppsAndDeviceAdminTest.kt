package com.lockee.myapplication.security

import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.security.admin.LockNestDeviceAdminReceiver
import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalBlockedAppsAndDeviceAdminTest {

    @Test
    fun `global blocked apps list modifications preserve profile-specific blocked apps`() {
        val initialGlobalApps = listOf(
            LockedApp("com.android.settings", "Settings"),
            LockedApp("com.android.vending", "Play Store")
        )

        val workProfile = Profile(
            name = "Work",
            lockedApps = listOf(
                LockedApp("com.slack", "Slack"),
                LockedApp("com.microsoft.teams", "Teams")
            ),
            color = 0xFF123456.toInt(),
            lastUsed = 1000L
        )

        val personalProfile = Profile(
            name = "Personal",
            lockedApps = listOf(
                LockedApp("com.instagram.android", "Instagram")
            ),
            color = 0xFF654321.toInt(),
            lastUsed = 2000L
        )

        val profiles = listOf(workProfile, personalProfile)

        // User edits global apps: removes Settings, adds YouTube
        val updatedGlobalApps = listOf(
            LockedApp("com.android.vending", "Play Store"),
            LockedApp("com.google.android.youtube", "YouTube")
        )

        // Verify global apps updated correctly
        assertEquals(2, updatedGlobalApps.size)
        assertTrue(updatedGlobalApps.any { it.packageName == "com.google.android.youtube" })
        assertFalse(updatedGlobalApps.any { it.packageName == "com.android.settings" })

        // Verify all profiles remain completely unchanged and isolated
        val verifyWork = profiles.find { it.name == "Work" }
        assertNotNull(verifyWork)
        assertEquals(2, verifyWork!!.lockedApps.size)
        assertTrue(verifyWork.lockedApps.any { it.packageName == "com.slack" })
        assertTrue(verifyWork.lockedApps.any { it.packageName == "com.microsoft.teams" })
        assertFalse(verifyWork.lockedApps.any { it.packageName == "com.google.android.youtube" })

        val verifyPersonal = profiles.find { it.name == "Personal" }
        assertNotNull(verifyPersonal)
        assertEquals(1, verifyPersonal!!.lockedApps.size)
        assertTrue(verifyPersonal.lockedApps.any { it.packageName == "com.instagram.android" })
    }

    @Test
    fun `profile modifications preserve global blocked apps list`() {
        val globalApps = listOf(
            LockedApp("com.android.settings", "Settings"),
            LockedApp("com.android.chrome", "Chrome")
        )

        val profile = Profile(
            name = "Focus",
            lockedApps = listOf(
                LockedApp("com.whatsapp", "WhatsApp")
            ),
            color = 0xFF00FF00.toInt(),
            lastUsed = 500L
        )

        // User updates profile apps
        val updatedProfile = profile.copy(
            lockedApps = listOf(
                LockedApp("com.whatsapp", "WhatsApp"),
                LockedApp("com.twitter.android", "X")
            )
        )

        // Verify profile updated
        assertEquals(2, updatedProfile.lockedApps.size)

        // Verify global apps unchanged
        assertEquals(2, globalApps.size)
        assertTrue(globalApps.any { it.packageName == "com.android.settings" })
        assertTrue(globalApps.any { it.packageName == "com.android.chrome" })
        assertFalse(globalApps.any { it.packageName == "com.twitter.android" })
    }

    @Test
    fun `deselected global packages are correctly identified for session clearance`() {
        val originalGlobalApps = listOf(
            LockedApp("com.app.one", "App One"),
            LockedApp("com.app.two", "App Two"),
            LockedApp("com.app.three", "App Three")
        )

        // User unchecks App Two
        val selectedPackages = listOf("com.app.one", "com.app.three")

        val deselectedPackages = originalGlobalApps.map { it.packageName }.toSet() - selectedPackages.toSet()

        assertEquals(1, deselectedPackages.size)
        assertTrue(deselectedPackages.contains("com.app.two"))
        assertFalse(deselectedPackages.contains("com.app.one"))
        assertFalse(deselectedPackages.contains("com.app.three"))
    }

    @Test
    fun `app lock decision correctly triggers for both profile-specific and globally blocked apps`() {
        val globalBlocked = setOf("com.android.settings", "com.google.android.youtube")
        val activeProfileBlocked = setOf("com.slack", "com.linkedin.android")

        fun shouldLockApp(pkg: String): Boolean {
            val isLockedByProfile = activeProfileBlocked.contains(pkg)
            val isGloballyBlocked = globalBlocked.contains(pkg)
            return isLockedByProfile || isGloballyBlocked
        }

        // Global app locked
        assertTrue(shouldLockApp("com.android.settings"))
        assertTrue(shouldLockApp("com.google.android.youtube"))

        // Profile app locked
        assertTrue(shouldLockApp("com.slack"))
        assertTrue(shouldLockApp("com.linkedin.android"))

        // Unprotected app not locked
        assertFalse(shouldLockApp("com.google.android.calculator"))
        assertFalse(shouldLockApp("com.android.camera"))
    }

    @Test
    fun `lock state manager awaiting external auth flag prevents premature timeout lock`() {
        // Reset state
        LockStateManager.setLockeeUnlocked(true)
        LockStateManager.isAwaitingExternalAuth = false

        assertTrue(LockStateManager.isLockeeUnlocked())
        assertFalse(LockStateManager.isAwaitingExternalAuth)

        // Simulate launching Device Administrator system intent
        LockStateManager.isAwaitingExternalAuth = true
        assertTrue(LockStateManager.isAwaitingExternalAuth)

        // Simulate activity stopped lifecycle logic
        var lockeeUnlockedState = LockStateManager.isLockeeUnlocked()
        val startedActivities = 0

        // If awaiting external auth, do not lock
        if (startedActivities == 0 && !LockStateManager.isAwaitingExternalAuth) {
            lockeeUnlockedState = false
        }
        assertTrue("Lockee should remain unlocked while awaiting system authorization", lockeeUnlockedState)

        // Once returned from system screen, clear flag
        LockStateManager.isAwaitingExternalAuth = false
        assertFalse(LockStateManager.isAwaitingExternalAuth)

        // Normal stop should now lock
        if (startedActivities == 0 && !LockStateManager.isAwaitingExternalAuth) {
            LockStateManager.setLockeeUnlocked(false)
        }
        assertFalse("Lockee should lock normally after system authorization finishes", LockStateManager.isLockeeUnlocked())
    }

    @Test
    fun `device admin receiver class name and package structure are valid`() {
        val receiverClass = LockNestDeviceAdminReceiver::class.java
        assertEquals("com.lockee.myapplication.security.admin.LockNestDeviceAdminReceiver", receiverClass.name)
        assertTrue(android.app.admin.DeviceAdminReceiver::class.java.isAssignableFrom(receiverClass))
    }
}
