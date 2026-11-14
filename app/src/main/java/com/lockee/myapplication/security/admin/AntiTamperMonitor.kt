package com.lockee.myapplication.security.admin

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.lockee.myapplication.AppLockService
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.model.ActivityLogEntry

/**
 * Monitors and detects permission and administrator state changes across application launches.
 */
object AntiTamperMonitor {

    private const val PREFS_NAME = "locknest_antitamper_prefs"
    private const val KEY_LAST_ADMIN_STATE = "last_admin_state"
    private const val KEY_LAST_ACCESSIBILITY_STATE = "last_accessibility_state"

    fun checkAndLogStateChanges(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val currentAdminActive = DeviceAdminManager.isDeviceAdminActive(context)
        val currentAccessibilityActive = isAccessibilityServiceEnabled(context)

        val hasRecordedBefore = prefs.contains(KEY_LAST_ADMIN_STATE)

        if (hasRecordedBefore) {
            val prevAdminActive = prefs.getBoolean(KEY_LAST_ADMIN_STATE, false)
            val prevAccessibilityActive = prefs.getBoolean(KEY_LAST_ACCESSIBILITY_STATE, false)

            if (prevAdminActive && !currentAdminActive) {
                ActivityLogManager.logEvent(
                    context,
                    ActivityLogEntry(
                        profileName = "Security",
                        appName = "State Alert: Device Admin Disabled",
                        packageName = context.packageName,
                        timestamp = System.currentTimeMillis(),
                        successful = false
                    )
                )
            }

            if (prevAccessibilityActive && !currentAccessibilityActive) {
                ActivityLogManager.logEvent(
                    context,
                    ActivityLogEntry(
                        profileName = "Security",
                        appName = "State Alert: Accessibility Service Disabled",
                        packageName = context.packageName,
                        timestamp = System.currentTimeMillis(),
                        successful = false
                    )
                )
            }
        }

        prefs.edit()
            .putBoolean(KEY_LAST_ADMIN_STATE, currentAdminActive)
            .putBoolean(KEY_LAST_ACCESSIBILITY_STATE, currentAccessibilityActive)
            .apply()
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val serviceId = ComponentName(context, AppLockService::class.java).flattenToString()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        return enabledServices?.contains(serviceId) == true
    }
}
