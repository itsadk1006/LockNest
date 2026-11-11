package com.lockee.myapplication.security

import androidx.biometric.BiometricManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiometricStatusEvaluatorTest {

    @Test
    fun `fingerprint-only emulator accurately reports no face hardware`() {
        val summary = BiometricStatusEvaluator.evaluate(
            strongCode = BiometricManager.BIOMETRIC_SUCCESS,
            deviceCredentialReady = true,
            isLockNestEnabled = true,
            hasFingerprint = true,
            hasFace = false,
            hasIris = false
        )

        assertEquals(BiometricHardwareStatus.AVAILABLE_ENROLLED, summary.strongStatus)
        assertTrue(summary.isStrongReady)
        assertTrue(summary.hasFingerprintFeature)
        assertFalse(summary.hasFaceFeature)
        assertFalse(summary.needsOsEnrollment)
        assertTrue(summary.statusDetail.contains("face authentication hardware is not present"))
        assertEquals("Verify your fingerprint to continue", summary.promptSubtitle)
    }

    @Test
    fun `none enrolled prompts OS enrollment without marking strong ready`() {
        val summary = BiometricStatusEvaluator.evaluate(
            strongCode = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            deviceCredentialReady = true,
            isLockNestEnabled = false,
            hasFingerprint = true,
            hasFace = false,
            hasIris = false
        )

        assertEquals(BiometricHardwareStatus.NONE_ENROLLED, summary.strongStatus)
        assertFalse(summary.isStrongReady)
        assertTrue(summary.needsOsEnrollment)
        assertFalse(summary.isLockNestBiometricEnabled)
    }

    @Test
    fun `no hardware and hardware unavailable disable strong biometric gracefully`() {
        val noHw = BiometricStatusEvaluator.evaluate(
            strongCode = BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            deviceCredentialReady = false,
            isLockNestEnabled = true,
            hasFingerprint = false,
            hasFace = false,
            hasIris = false
        )
        assertEquals(BiometricHardwareStatus.NO_HARDWARE, noHw.strongStatus)
        assertFalse(noHw.isStrongReady)
        assertFalse(noHw.needsOsEnrollment)

        val busyHw = BiometricStatusEvaluator.evaluate(
            strongCode = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            deviceCredentialReady = true,
            isLockNestEnabled = true,
            hasFingerprint = true,
            hasFace = false,
            hasIris = false
        )
        assertEquals(BiometricHardwareStatus.HW_UNAVAILABLE, busyHw.strongStatus)
        assertFalse(busyHw.isStrongReady)
        assertFalse(busyHw.needsOsEnrollment)
    }

    @Test
    fun `dual fingerprint and face hardware describes both modalities accurately`() {
        val summary = BiometricStatusEvaluator.evaluate(
            strongCode = BiometricManager.BIOMETRIC_SUCCESS,
            deviceCredentialReady = true,
            isLockNestEnabled = true,
            hasFingerprint = true,
            hasFace = true,
            hasIris = false
        )

        assertEquals("Verify your fingerprint or face biometric to continue", summary.promptSubtitle)
        assertTrue(summary.statusDetail.contains("Fingerprint and face biometric hardware detected"))
    }
}
