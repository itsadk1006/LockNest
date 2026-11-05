package com.lockee.myapplication.security.model

data class ActivityLogEntry(
    val profileName: String?,
    val appName: String,
    val packageName: String,
    val timestamp: Long,
    val successful: Boolean
)
