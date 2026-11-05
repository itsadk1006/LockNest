package com.lockee.myapplication.security

import javax.crypto.SecretKey


import com.lockee.myapplication.security.model.EncryptedBlob
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

object EncryptionUtil {

    fun encrypt(data: ByteArray, key: SecretKey): EncryptedBlob {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(data)
        return EncryptedBlob(ciphertext, iv)
    }

    fun decrypt(blob: EncryptedBlob, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(128, blob.iv)
        cipher.init(Cipher.DECRYPT_MODE, key, spec)
        return cipher.doFinal(blob.ciphertext)
    }
}
