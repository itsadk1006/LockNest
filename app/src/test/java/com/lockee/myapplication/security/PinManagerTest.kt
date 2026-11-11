package com.lockee.myapplication.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinManagerTest {

    @Test
    fun `createSaltAndHash creates unique salts and verifies matching PIN`() {
        val (salt1, hash1) = PinManager.createSaltAndHash("482910")
        val (salt2, hash2) = PinManager.createSaltAndHash("482910")

        assertEquals(32, salt1.length)
        assertEquals(64, hash1.length)
        assertNotEquals(salt1, salt2)
        assertNotEquals(hash1, hash2)

        assertTrue(PinManager.verifyPinHash("482910", salt1, hash1))
        assertTrue(PinManager.verifyPinHash("482910", salt2, hash2))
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
