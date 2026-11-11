package com.lockee.myapplication.security

import com.lockee.myapplication.security.model.LockedApp
import com.lockee.myapplication.security.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileManagerTest {

    @Test
    fun `validateProfileName trims whitespace and accepts valid unique name`() {
        val result = ProfileManager.validateProfileName(
            rawName = "  Work Focus  ",
            existingNames = listOf("Personal", "Weekend")
        )
        assertTrue(result is ProfileNameValidation.Valid)
        assertEquals("Work Focus", (result as ProfileNameValidation.Valid).normalizedName)
    }

    @Test
    fun `validateProfileName rejects blank or whitespace-only name`() {
        val result = ProfileManager.validateProfileName(
            rawName = "   ",
            existingNames = emptyList()
        )
        assertTrue(result is ProfileNameValidation.Invalid)
    }

    @Test
    fun `validateProfileName rejects duplicate name case-insensitively`() {
        val result = ProfileManager.validateProfileName(
            rawName = "personal",
            existingNames = listOf("Personal", "Gaming")
        )
        assertTrue(result is ProfileNameValidation.Invalid)
    }

    @Test
    fun `validateProfileName allows keeping same name during rename`() {
        val result = ProfileManager.validateProfileName(
            rawName = "Personal",
            existingNames = listOf("Personal", "Gaming"),
            ignoreCurrentName = "Personal"
        )
        assertTrue(result is ProfileNameValidation.Valid)
    }

    @Test
    fun `validateProfileName rejects names longer than 40 characters`() {
        val overLimit = "A".repeat(41)
        val result = ProfileManager.validateProfileName(
            rawName = overLimit,
            existingNames = emptyList()
        )
        assertTrue(result is ProfileNameValidation.Invalid)
    }

    @Test
    fun `removeProfileFromList removes only exact target profile`() {
        val p1 = Profile("Work", listOf(LockedApp("com.slack", "Slack")), 0xFF377DFF.toInt())
        val p2 = Profile("Personal", listOf(LockedApp("com.whatsapp", "WhatsApp")), 0xFF10B981.toInt())
        val remaining = ProfileManager.removeProfileFromList(listOf(p1, p2), "Work")

        assertEquals(1, remaining.size)
        assertEquals("Personal", remaining.first().name)
    }
}
