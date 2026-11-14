package com.lockee.myapplication.ui.navigation

import android.content.Context
import android.content.Intent
import com.lockee.myapplication.AppListActivity
import com.lockee.myapplication.LockScreenActivity
import com.lockee.myapplication.MainActivity
import com.lockee.myapplication.ui.screens.about.AboutActivity
import com.lockee.myapplication.ui.screens.activitylogs.ActivityLogsActivity
import com.lockee.myapplication.ui.screens.menu.MenuActivity
import com.lockee.myapplication.ui.screens.notifications.NotificationsActivity
import com.lockee.myapplication.ui.screens.profile.ProfileManagerActivity
import com.lockee.myapplication.ui.screens.resetpin.ResetPinActivity
import com.lockee.myapplication.ui.screens.settings.SettingsActivity
import com.lockee.myapplication.ui.screens.terms.TermsAndConditionsActivity

/**
 * Sealed destination hierarchy for in-Compose authentication navigation.
 */
sealed class AuthRoute {
    object MasterPin : AuthRoute()
    object PinSetup : AuthRoute()
    object Biometric : AuthRoute()
    object Lockout : AuthRoute()
    object RecoveryResetPin : AuthRoute()
}

/**
 * Centralized navigation helper for the Lockee application.
 * Connects all authentication and profile activities using documented Intent contracts
 * without creating conflicting or duplicate navigation backstacks.
 */
object AppNavigation {

    fun openLockScreen(context: Context, targetPackage: String? = null) {
        val intent = Intent(context, LockScreenActivity::class.java).apply {
            if (targetPackage != null) {
                putExtra("LOCKED_APP_PACKAGE", targetPackage)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        context.startActivity(intent)
    }

    fun openResetPin(
        context: Context,
        isRecovery: Boolean = false,
        fromLockScreen: Boolean = isRecovery,
        lockedAppPackage: String? = null
    ) {
        val intent = Intent(context, ResetPinActivity::class.java).apply {
            putExtra("IS_RECOVERY", isRecovery)
            putExtra("FROM_LOCK_SCREEN", fromLockScreen)
            if (lockedAppPackage != null) {
                putExtra("LOCKED_APP_PACKAGE", lockedAppPackage)
            }
        }
        context.startActivity(intent)
    }

    fun openSettings(context: Context) {
        val intent = Intent(context, SettingsActivity::class.java)
        context.startActivity(intent)
    }

    fun openMenu(context: Context) {
        val intent = Intent(context, MenuActivity::class.java)
        context.startActivity(intent)
    }

    fun openHome(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(intent)
    }

    fun openActivityLogs(context: Context) {
        val intent = Intent(context, ActivityLogsActivity::class.java)
        context.startActivity(intent)
    }

    fun openNotifications(context: Context) {
        val intent = Intent(context, NotificationsActivity::class.java)
        context.startActivity(intent)
    }

    fun openAbout(context: Context) {
        val intent = Intent(context, AboutActivity::class.java)
        context.startActivity(intent)
    }

    fun openTerms(context: Context) {
        val intent = Intent(context, TermsAndConditionsActivity::class.java)
        context.startActivity(intent)
    }

    fun openAppSelector(context: Context) {
        val intent = Intent(context, AppListActivity::class.java)
        context.startActivity(intent)
    }

    fun openProfileManager(context: Context, profileId: String? = null) {
        val intent = Intent(context, ProfileManagerActivity::class.java).apply {
            if (profileId != null) {
                putExtra("PROFILE_ID", profileId)
                putExtra("profile_name", profileId)
            }
        }
        context.startActivity(intent)
    }
}
