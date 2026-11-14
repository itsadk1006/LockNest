package com.lockee.myapplication.security.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.lockee.myapplication.R
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.model.ActivityLogEntry

/**
 * Device Administrator Receiver for LockNest.
 *
 * Provides system-level protection against unauthorized uninstallation.
 * While this administrator is active, Android OS system_server blocks package uninstallation
 * in Settings and PackageInstaller, even if LockNest application processes are force-stopped.
 */
class LockNestDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        ActivityLogManager.logEvent(
            context,
            ActivityLogEntry(
                profileName = "Security",
                appName = "Device Administrator: Activated",
                packageName = context.packageName,
                timestamp = System.currentTimeMillis(),
                successful = true
            )
        )
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return context.getString(R.string.device_admin_disable_warning)
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        ActivityLogManager.logEvent(
            context,
            ActivityLogEntry(
                profileName = "Security",
                appName = "Device Administrator: Deactivated",
                packageName = context.packageName,
                timestamp = System.currentTimeMillis(),
                successful = false
            )
        )
    }
}
