package com.lockee.myapplication.security.admin

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import com.lockee.myapplication.R

/**
 * Manages Device Administrator and Device Owner state queries and activation intents for LockNest.
 */
object DeviceAdminManager {

    /**
     * Safe 16-bit request code for Device Administrator activation.
     * Legacy Android and FragmentActivity require request codes to fit strictly within the lower 16 bits (0 <= requestCode <= 65535).
     */
    const val REQUEST_CODE_ENABLE_ADMIN: Int = 10001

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
        val componentName = getDeviceAdminComponent(context)
        val explanation = context.getString(R.string.device_admin_explanation)
        Log.d("LockNestDeviceAdmin", "createEnableAdminIntent: ComponentName=$componentName, explanation=$explanation")
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, explanation)
        }
        val activity = findActivity(context)
        if (activity == null) {
            Log.d("LockNestDeviceAdmin", "createEnableAdminIntent: context is not Activity, adding FLAG_ACTIVITY_NEW_TASK")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Log.d("LockNestDeviceAdmin", "createEnableAdminIntent: context is Activity (${activity::class.java.simpleName}), omitting FLAG_ACTIVITY_NEW_TASK for result launcher")
        }
        return intent
    }

    /**
     * Launches the Device Administrator activation screen safely using a 16-bit compliant request code.
     * Uses activity.startActivityForResult with REQUEST_CODE_ENABLE_ADMIN when an Activity context is available.
     */
    fun launchDeviceAdminActivation(context: Context): Boolean {
        val activity = findActivity(context)
        val intent = createEnableAdminIntent(context)
        return if (activity != null) {
            Log.d("LockNestDeviceAdmin", "Launching Device Administrator via activity.startActivityForResult with 16-bit requestCode=$REQUEST_CODE_ENABLE_ADMIN")
            activity.startActivityForResult(intent, REQUEST_CODE_ENABLE_ADMIN)
            true
        } else {
            Log.w("LockNestDeviceAdmin", "Activity context not found; falling back to startActivity with FLAG_ACTIVITY_NEW_TASK")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }
    }

    fun findActivity(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
