package com.lockee.myapplication

import android.content.Context
import com.lockee.myapplication.security.model.LockedApp
import org.json.JSONArray
import org.json.JSONObject

object LockStateManager {

    private val sessionUnlocked = mutableSetOf<String>()

    fun unlockSession(packageName: String) {
        sessionUnlocked.add(packageName)
    }

    fun isSessionUnlocked(packageName: String): Boolean {
        return sessionUnlocked.contains(packageName)
    }

    fun clearSession(packageName: String) {
        sessionUnlocked.remove(packageName)
    }

    fun clearSessions(packageNames: Collection<String>) {
        sessionUnlocked.removeAll(packageNames.toSet())
    }

    fun clearAllSessions() {
        sessionUnlocked.clear()
    }

    private var lockeeUnlocked = false

    var isAwaitingExternalAuth: Boolean = false

    fun setLockeeUnlocked(value: Boolean) {
        lockeeUnlocked = value
    }

    fun isLockeeUnlocked(): Boolean = lockeeUnlocked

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
        clearAllSessions()
    }

    fun isAppGloballyBlocked(context: Context, packageName: String): Boolean {
        return getBlockedApps(context).any { it.packageName == packageName }
    }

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
