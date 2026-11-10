package com.lockee.myapplication.security

import android.content.Context
import com.lockee.myapplication.security.model.LockedApp
import org.json.JSONArray
import org.json.JSONObject

object LockStateManager {
    private var isAppLocked = true
    private var temporaryPass: String? = null

    // ---------------- Core Lock Logic ----------------
    fun setLocked(locked: Boolean) {
        isAppLocked = locked
    }

    fun isLocked(): Boolean = isAppLocked

    private val temporaryPassMap = mutableMapOf<String, Long>()
    private const val TEMP_PASS_DURATION = 3000L  // 3 seconds grace time

    fun grantTemporaryPass(packageName: String) {
        temporaryPassMap[packageName] = System.currentTimeMillis()
    }

    fun consumeTemporaryPass(packageName: String): Boolean {
        val savedTime = temporaryPassMap[packageName] ?: return false

        val now = System.currentTimeMillis()
        if (now - savedTime < TEMP_PASS_DURATION) {
            // still valid
            return true
        }

        // expired → remove
        temporaryPassMap.remove(packageName)
        return false
    }


    // ---------------- Blocked Apps (Settings Section) ----------------
    private const val PREFS_NAME = "blocked_apps"
    private const val KEY_APPS = "apps"

    fun getBlockedApps(context: Context): List<LockedApp> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_APPS, "[]") ?: "[]"
        return fromJsonList(json)
    }

    fun saveBlockedApps(context: Context, apps: List<LockedApp>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_APPS, toJsonList(apps)).apply()
    }

    fun clearAllBlockedApps(context: Context) {
        saveBlockedApps(context, emptyList())
    }

    fun isAppGloballyBlocked(context: Context, packageName: String): Boolean {
        return getBlockedApps(context).any { it.packageName == packageName }
    }

    // ---------------- JSON Conversion ----------------
    private fun toJsonList(apps: List<LockedApp>): String {
        val jsonArray = JSONArray()
        for (app in apps) {
            val obj = JSONObject()
            obj.put("packageName", app.packageName)
            obj.put("appName", app.appName)
            jsonArray.put(obj)
        }
        return jsonArray.toString()
    }

    private fun fromJsonList(json: String): List<LockedApp> {
        val list = mutableListOf<LockedApp>()
        val jsonArray = JSONArray(json)
        for (i in 0 until jsonArray.length()) {
            val obj = jsonArray.getJSONObject(i)
            list.add(
                LockedApp(
                    packageName = obj.getString("packageName"),
                    appName = obj.getString("appName")
                )
            )
        }
        return list
    }
}
