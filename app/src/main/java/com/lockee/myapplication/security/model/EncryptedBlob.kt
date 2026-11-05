package com.lockee.myapplication.security.model


data class EncryptedBlob(
    val ciphertext: ByteArray,
    val iv: ByteArray
)
