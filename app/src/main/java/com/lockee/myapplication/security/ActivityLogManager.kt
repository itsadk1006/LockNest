package com.lockee.myapplication.security

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lockee.myapplication.security.model.ActivityLogEntry

object ActivityLogManager {

    private const val PREFS_NAME = "lockee_activity_log_prefs"
    private const val LOG_KEY = "activity_log_list"

    private val gson = Gson()

    fun logEvent(context: Context, entry: ActivityLogEntry) {
        val logs = getLogs(context).toMutableList()
        logs.add(0, entry)
        saveLogs(context, logs)
    }

    fun getLogs(context: Context): List<ActivityLogEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(LOG_KEY, null)
        return if (json != null) {
            val type = object : TypeToken<List<ActivityLogEntry>>() {}.type
            gson.fromJson(json, type)
        } else {
            emptyList()
        }
    }

    private fun saveLogs(context: Context, logs: List<ActivityLogEntry>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = gson.toJson(logs)
        prefs.edit().putString(LOG_KEY, json).apply()
    }
}