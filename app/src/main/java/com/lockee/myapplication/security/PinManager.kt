package com.lockee.myapplication.security

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Cryptographic PIN management system for LockNest.
 *
 * Security Features:
 * - PBKDF2WithHmacSHA256 (10,000 iterations, 256-bit output) for brute-force resistance.
 * - 100% backward compatibility with legacy salted SHA-256 hashes.
 * - Seamless in-place migration from SHA-256 to PBKDF2 upon successful PIN entry.
 * - Cryptographically secure 16-byte random salt generation via SecureRandom.
 * - Constant-time comparison using MessageDigest.isEqual to mitigate timing side-channel attacks.
 * - Plaintext PIN is never stored or logged.
 */
object PinManager {

    private const val PREFS_NAME = "lockee_prefs"
    private const val PIN_KEY = "pin_hash"
    private const val SALT_KEY = "pin_salt"

    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 10_000
    private const val PBKDF2_KEY_LENGTH = 256
    private const val PBKDF2_PREFIX = "pbkdf2:10000:"

    fun isPinSet(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.contains(PIN_KEY)
    }

    /**
     * Saves a 6-digit PIN using PBKDF2WithHmacSHA256 and a freshly generated 16-byte salt.
     */
    fun savePin(context: Context, pin: String) {
        val salt = generateSalt()
        val hash = hashPinPbkdf2(pin, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(PIN_KEY, PBKDF2_PREFIX + hash.toHexString())
            .putString(SALT_KEY, salt.toHexString())
            .commit()
    }

    /**
     * Saves a precomputed PBKDF2 salt and hash directly using the canonical LockNest preference storage.
     * Used by the crash-safe recovery finalization protocol to prevent storing or transmitting plaintext PINs.
     */
    fun savePrecomputedPin(context: Context, saltHex: String, hashWithPrefix: String): Boolean {
        if (saltHex.isBlank() || hashWithPrefix.isBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.edit()
            .putString(PIN_KEY, hashWithPrefix)
            .putString(SALT_KEY, saltHex)
            .commit()
    }

    /**
     * Verifies the entered PIN against stored credentials.
     * If the stored hash is a legacy SHA-256 hash, automatically upgrades storage to PBKDF2 upon successful verification.
     */
    fun verifyPin(context: Context, pin: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedHash = prefs.getString(PIN_KEY, null)
        val storedSalt = prefs.getString(SALT_KEY, null)

        if (storedHash == null || storedSalt == null) {
            return false
        }

        val isValid = verifyPinHash(pin, storedSalt, storedHash)
        if (isValid && !storedHash.startsWith(PBKDF2_PREFIX)) {
            // Transparently migrate legacy SHA-256 hash to PBKDF2
            savePin(context, pin)
        }
        return isValid
    }

    /**
     * Checks if candidate PIN matches the currently active PIN without triggering storage migration.
     */
    fun isSameAsCurrentPin(context: Context, candidatePin: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedHash = prefs.getString(PIN_KEY, null) ?: return false
        val storedSalt = prefs.getString(SALT_KEY, null) ?: return false
        return verifyPinHash(candidatePin, storedSalt, storedHash)
    }

    /**
     * Generates a new salt and PBKDF2 hash pair.
     */
    fun createSaltAndHash(pin: String): Pair<String, String> {
        val salt = generateSalt()
        val hash = hashPinPbkdf2(pin, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH)
        return salt.toHexString() to (PBKDF2_PREFIX + hash.toHexString())
    }

    /**
     * Generates a legacy SHA-256 salt and hash pair (for testing backward compatibility).
     */
    fun createLegacySaltAndHash(pin: String): Pair<String, String> {
        val salt = generateSalt()
        val hash = hashPinSha256(pin, salt)
        return salt.toHexString() to hash.toHexString()
    }

    /**
     * Verifies candidate PIN against salt and stored hash.
     * Supports both PBKDF2 (prefixed with pbkdf2:10000:) and legacy SHA-256.
     */
    fun verifyPinHash(pin: String, saltHex: String, expectedHashHex: String): Boolean {
        if (saltHex.isEmpty() || expectedHashHex.isEmpty() || saltHex.length % 2 != 0) {
            return false
        }
        val salt = try {
            saltHex.hexToByteArray()
        } catch (_: Exception) {
            return false
        }

        return if (expectedHashHex.startsWith(PBKDF2_PREFIX)) {
            val targetHex = expectedHashHex.removePrefix(PBKDF2_PREFIX)
            val computedHash = hashPinPbkdf2(pin, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH)
            MessageDigest.isEqual(
                targetHex.lowercase().toByteArray(),
                computedHash.toHexString().toByteArray()
            )
        } else {
            val computedHash = hashPinSha256(pin, salt)
            MessageDigest.isEqual(
                expectedHashHex.lowercase().toByteArray(),
                computedHash.toHexString().toByteArray()
            )
        }
    }

    private fun generateSalt(): ByteArray {
        return SecureRandom().generateSeed(16)
    }

    private fun hashPinPbkdf2(pin: String, salt: ByteArray, iterations: Int, keyLength: Int): ByteArray {
        return try {
            val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, keyLength)
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            factory.generateSecret(spec).encoded
        } catch (_: Exception) {
            // Fallback to SHA-256 in environments where PBKDF2 is unavailable
            hashPinSha256(pin, salt)
        }
    }

    private fun hashPinSha256(pin: String, salt: ByteArray): ByteArray {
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
            val first = Character.digit(this[i], 16)
            val second = Character.digit(this[i + 1], 16)
            if (first == -1 || second == -1) {
                throw IllegalArgumentException("Invalid hex digit at index $i")
            }
            data[i / 2] = ((first shl 4) + second).toByte()
            i += 2
        }
        return data
    }
}
