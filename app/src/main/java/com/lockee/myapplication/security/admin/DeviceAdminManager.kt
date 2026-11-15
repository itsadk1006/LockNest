package com.lockee.myapplication.security.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.lockee.myapplication.R

/**
 * Manages Device Administrator and Device Owner state queries and activation intents for LockNest.
 */
object DeviceAdminManager {

    /**
     * Returns the ComponentName for LockNest's DeviceAdminReceiver.
     */
    fun getDeviceAdminComponent(context: Context): ComponentName {
        return ComponentName(context.applicationContext, LockNestDeviceAdminReceiver::class.java)
    }

    /**
     * Checks if LockNest is currently an active Device Administrator on the device.
     */
    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.applicationContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        return dpm?.isAdminActive(getDeviceAdminComponent(context)) == true
    }

    /**
     * Checks if LockNest is provisioned as Device Owner (MDM/Enterprise managed).
     */
    fun isDeviceOwner(context: Context): Boolean {
        val dpm = context.applicationContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        return dpm?.isDeviceOwnerApp(context.applicationContext.packageName) == true
    }

    /**
     * Creates an Intent to prompt the user to activate LockNest as a Device Administrator.
     */
    fun createEnableAdminIntent(context: Context): Intent {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, getDeviceAdminComponent(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.device_admin_explanation)
            )
        }
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return intent
    }
}
