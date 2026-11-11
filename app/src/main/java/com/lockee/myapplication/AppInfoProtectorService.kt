package com.lockee.myapplication

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class AppInfoProtectorService : AccessibilityService() {

    private val TAG = "AppInfoProtector"

    private val targetAppName: String by lazy {
        try {
            getString(R.string.app_name)
        } catch (_: Exception) {
            "LockNest"
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName == null) return

        val packageName = event.packageName.toString()

        if (packageName == applicationContext.packageName) return

        if (packageName.contains("settings") || packageName.contains("packageinstaller")) {

            val rootNode = rootInActiveWindow ?: return

            if (isProtectedPage(rootNode)) {

                if (!ProtectionState.isAppInfoUnlocked) {
                    showLockScreen()
                }
            }
        }
        else {
            if (ProtectionState.isAppInfoUnlocked) {
                ProtectionState.isAppInfoUnlocked = false
            }
        }
    }

    private fun isProtectedPage(rootNode: AccessibilityNodeInfo): Boolean {

        val appNameList = rootNode.findAccessibilityNodeInfosByText(targetAppName)
        if (appNameList.isNullOrEmpty()) return false


        val triggers = listOf(
            "Force stop", "Uninstall", "Disable", "Remove", "Delete","Clear storage", "Clear cache", "Clear data",
            "Manage space", "Manage storage", "Storage", "Storage & cache","Permissions", "App permissions", "Set as default", "Stop", "End", "Close"

        )

        for (trigger in triggers) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(trigger)
            if (!nodes.isNullOrEmpty()) {
                return true
            }
        }

        return false
    }

    private fun showLockScreen() {
        try {
            if (ProtectionState.isAppInfoUnlocked) return

            val intent = Intent(this, LockScreenActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            intent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            startActivity(intent)
        } catch (e: Exception) {
        }
    }

    override fun onInterrupt() { }
}