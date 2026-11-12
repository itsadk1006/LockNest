package com.lockee.myapplication.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinManagerTest {

    @Test
    fun `createSaltAndHash creates unique salts and verifies matching PIN using PBKDF2`() {
        val (salt1, hash1) = PinManager.createSaltAndHash("482910")
        val (salt2, hash2) = PinManager.createSaltAndHash("482910")

        assertEquals(32, salt1.length)
        assertTrue(hash1.startsWith("pbkdf2:10000:"))
        assertNotEquals(salt1, salt2)
        assertNotEquals(hash1, hash2)

        assertTrue(PinManager.verifyPinHash("482910", salt1, hash1))
        assertTrue(PinManager.verifyPinHash("482910", salt2, hash2))
    }

    @Test
    fun `backward compatibility verifies legacy SHA-256 hashes accurately`() {
        val (legacySalt, legacyHash) = PinManager.createLegacySaltAndHash("951357")

        assertEquals(32, legacySalt.length)
        assertEquals(64, legacyHash.length)
        assertFalse(legacyHash.startsWith("pbkdf2:"))

        // Verify that PinManager can verify legacy SHA-256 hash without failing
        assertTrue(PinManager.verifyPinHash("951357", legacySalt, legacyHash))
        assertFalse(PinManager.verifyPinHash("951358", legacySalt, legacyHash))
    }

    @Test
    fun `verifyPinHash rejects incorrect PIN and malformed inputs`() {
        val (salt, hash) = PinManager.createSaltAndHash("123456")

        assertFalse(PinManager.verifyPinHash("654321", salt, hash))
        assertFalse(PinManager.verifyPinHash("12345", salt, hash))
        assertFalse(PinManager.verifyPinHash("123456", "", hash))
        assertFalse(PinManager.verifyPinHash("123456", salt, ""))
        assertFalse(PinManager.verifyPinHash("123456", "abc", hash))
    }
}
