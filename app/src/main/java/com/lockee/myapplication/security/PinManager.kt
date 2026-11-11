package com.lockee.myapplication.security

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

object PinManager {

    private const val PREFS_NAME = "lockee_prefs"
    private const val PIN_KEY = "pin_hash"
    private const val SALT_KEY = "pin_salt"

    fun isPinSet(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.contains(PIN_KEY)
    }

    fun savePin(context: Context, pin: String) {
        val salt = generateSalt()
        val hash = hashPin(pin, salt)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(PIN_KEY, hash.toHexString())
            .putString(SALT_KEY, salt.toHexString())
            .commit()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedHash = prefs.getString(PIN_KEY, null)
        val storedSalt = prefs.getString(SALT_KEY, null)

        if (storedHash == null || storedSalt == null) {
            return false
        }

        return verifyPinHash(pin, storedSalt, storedHash)
    }

    fun createSaltAndHash(pin: String): Pair<String, String> {
        val salt = generateSalt()
        val hash = hashPin(pin, salt)
        return salt.toHexString() to hash.toHexString()
    }

    fun verifyPinHash(pin: String, saltHex: String, expectedHashHex: String): Boolean {
        if (saltHex.isEmpty() || expectedHashHex.isEmpty() || saltHex.length % 2 != 0) {
            return false
        }
        val salt = saltHex.hexToByteArray()
        val hash = hashPin(pin, salt)
        return MessageDigest.isEqual(expectedHashHex.lowercase().toByteArray(), hash.toHexString().toByteArray())
    }

    private fun generateSalt(): ByteArray {
        return SecureRandom().generateSeed(16)
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        return digest.digest(pin.toByteArray())
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { eachByte -> "%02x".format(eachByte) }

    private fun String.hexToByteArray(): ByteArray {
        val len = length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(this[i], 16) shl 4) + Character.digit(this[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }
}
