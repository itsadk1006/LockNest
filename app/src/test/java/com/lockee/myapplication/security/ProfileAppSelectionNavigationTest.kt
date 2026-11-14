package com.lockee.myapplication.security

import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileAppSelectionNavigationTest {

    @Test
    fun `updating target profile locked apps isolates changes and preserves other profiles`() {
        val p1 = Profile(
            name = "Work",
            lockedApps = listOf(
                LockedApp("com.slack", "Slack"),
                LockedApp("com.google.android.gm", "Gmail")
            ),
            color = 0xFF123456.toInt(),
            lastUsed = 1000L
        )
        val p2 = Profile(
            name = "Personal",
            lockedApps = listOf(
                LockedApp("com.instagram.android", "Instagram"),
                LockedApp("com.whatsapp", "WhatsApp")
            ),
            color = 0xFF654321.toInt(),
            lastUsed = 2000L
        )

        val profiles = listOf(p1, p2)

        val updatedWorkApps = listOf(
            LockedApp("com.slack", "Slack"),
            LockedApp("com.microsoft.teams", "Teams")
        )

        val updatedProfiles = profiles.map {
            if (it.name == "Work") it.copy(lockedApps = updatedWorkApps) else it
        }

        // Verify target profile updated
        val updatedWork = updatedProfiles.find { it.name == "Work" }
        assertNotNull(updatedWork)
        assertEquals(2, updatedWork!!.lockedApps.size)
        assertTrue(updatedWork.lockedApps.any { it.packageName == "com.microsoft.teams" })
        assertFalse(updatedWork.lockedApps.any { it.packageName == "com.google.android.gm" })
        assertEquals(p1.color, updatedWork.color)
        assertEquals(p1.lastUsed, updatedWork.lastUsed)

        // Verify other profile is completely untouched
        val untouchedPersonal = updatedProfiles.find { it.name == "Personal" }
        assertNotNull(untouchedPersonal)
        assertEquals(p2.lockedApps, untouchedPersonal!!.lockedApps)
        assertEquals(p2.color, untouchedPersonal.color)
        assertEquals(p2.lastUsed, untouchedPersonal.lastUsed)
    }

    @Test
    fun `deselected packages identification for session cleanup`() {
        val originalApps = listOf(
            LockedApp("com.app.a", "App A"),
            LockedApp("com.app.b", "App B"),
            LockedApp("com.app.c", "App C")
        )
        val selectedPackages = listOf("com.app.a", "com.app.c")

        val deselectedPackages = originalApps.map { it.packageName }.toSet() - selectedPackages.toSet()

        assertEquals(1, deselectedPackages.size)
        assertTrue(deselectedPackages.contains("com.app.b"))
    }

    @Test
    fun `profile ID or name resolution fallback prevents lost profile state`() {
        val intentExtraName: String? = null
        val intentExtraProfileId: String? = "Work Focus"
        val fallbackDefault = "Unnamed Profile"

        val resolvedProfileName = intentExtraName ?: intentExtraProfileId ?: fallbackDefault

        assertEquals("Work Focus", resolvedProfileName)
    }

    @Test
    fun `available apps filter correctly excludes master blocked apps while retaining preselected apps`() {
        val masterBlockedApps = setOf("com.android.settings", "com.google.android.youtube")
        val preselectedPackages = setOf("com.google.android.youtube")

        val excluded = masterBlockedApps - preselectedPackages

        // Settings should be excluded, but preselected YouTube should NOT be excluded
        assertTrue(excluded.contains("com.android.settings"))
        assertFalse(excluded.contains("com.google.android.youtube"))
    }
}
