package com.lockee.myapplication

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.lockee.myapplication.security.ActivityLogManager
import com.lockee.myapplication.security.model.ActivityLogEntry

/**
 * Accessibility service that intercepts attempts to open LockNest's App Info,
 * trigger Force Stop, clear application data, uninstall LockNest, or deactivate
 * its Device Administrator.
 */
class AppInfoProtectorService : AccessibilityService() {

    private val targetAppName: String by lazy {
        try {
            getString(R.string.app_name)
        } catch (_: Exception) {
            "LockNest"
        }
    }

    private var lastInterceptedPackage: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.packageName == null) return

        val packageName = event.packageName.toString()

        if (packageName == applicationContext.packageName) return

        if (ProtectionState.isDeviceAdminActivationInProgress) {
            Log.d("LockNestDeviceAdmin", "AppInfoProtectorService: Device Admin activation in progress, bypassing interception")
            return
        }

        val isTargetSystemPackage = packageName.contains("settings", ignoreCase = true) ||
            packageName.contains("packageinstaller", ignoreCase = true) ||
            packageName.contains("permissioncontroller", ignoreCase = true)

        if (isTargetSystemPackage) {
            val rootNode = rootInActiveWindow ?: return

            if (isProtectedPage(rootNode)) {
                if (!ProtectionState.isAppInfoUnlocked) {
                    lastInterceptedPackage = packageName
                    showLockScreen()
                }
            }
        } else {
            if (ProtectionState.isAppInfoUnlocked) {
                ProtectionState.isAppInfoUnlocked = false
            }
        }
    }

    private fun isProtectedPage(rootNode: AccessibilityNodeInfo): Boolean {
        val targets = listOf(targetAppName, applicationContext.packageName)
        val hasAppReference = targets.any { target ->
            val byText = rootNode.findAccessibilityNodeInfosByText(target)
            if (!byText.isNullOrEmpty()) return@any true
            containsTextOrContentDescription(rootNode, target)
        }

        if (!hasAppReference) return false

        // Never intercept the Device Administrator ACTIVATION screen
        val isActivationScreen = containsTextOrContentDescription(rootNode, "Activate this device admin app") ||
            (containsTextOrContentDescription(rootNode, "Activate") && !containsTextOrContentDescription(rootNode, "Deactivate"))

        if (isActivationScreen) {
            Log.d("LockNestDeviceAdmin", "AppInfoProtectorService: Detected Device Administrator activation screen, bypassing interception")
            return false
        }

        val triggers = listOf(
            "Force stop", "Uninstall", "Disable", "Remove", "Delete",
            "Clear storage", "Clear cache", "Clear data",
            "Manage space", "Manage storage", "Storage & cache",
            "Permissions", "App permissions",
            "Deactivate", "Deactivate this device admin app"
        )

        for (trigger in triggers) {
            val nodes = rootNode.findAccessibilityNodeInfosByText(trigger)
            if (!nodes.isNullOrEmpty()) {
                return true
            }
            if (containsTextOrContentDescription(rootNode, trigger)) {
                return true
            }
        }

        return false
    }

    private fun containsTextOrContentDescription(node: AccessibilityNodeInfo, query: String): Boolean {
        val text = node.text?.toString()
        if (text != null && text.contains(query, ignoreCase = true)) return true

        val desc = node.contentDescription?.toString()
        if (desc != null && desc.contains(query, ignoreCase = true)) return true

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val matched = containsTextOrContentDescription(child, query)
            if (matched) return true
        }
        return false
    }

    private fun showLockScreen() {
        try {
            if (ProtectionState.isAppInfoUnlocked) return

            val intent = Intent(this, LockScreenActivity::class.java).apply {
                putExtra("LOCKED_APP_PACKAGE", lastInterceptedPackage ?: packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            startActivity(intent)

            ActivityLogManager.logEvent(
                applicationContext,
                ActivityLogEntry(
                    profileName = "AntiTamper",
                    appName = "Tamper Attempt Intercepted",
                    packageName = applicationContext.packageName,
                    timestamp = System.currentTimeMillis(),
                    successful = false
                )
            )
        } catch (_: Exception) {
        }
    }

    override fun onInterrupt() { }
}
