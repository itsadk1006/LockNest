package com.lockee.myapplication.security

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lockee.myapplication.security.model.Profile

object ProfileManager {

    private const val PREFS_NAME = "lockee_profile_prefs"
    private const val PROFILES_KEY = "profiles_list"
    private const val ACTIVE_PROFILE_KEY = "active_profile_name"

    private val gson = Gson()

    fun getProfiles(context: Context): MutableList<Profile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(PROFILES_KEY, null)
        return if (json != null) {
            val type = object : TypeToken<MutableList<Profile>>() {}.type
            gson.fromJson(json, type)
        } else {
            mutableListOf()
        }
    }

    fun saveProfiles(context: Context, profiles: List<Profile>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = gson.toJson(profiles)
        prefs.edit().putString(PROFILES_KEY, json).commit()
    }

    fun revokeAllProfileAppLocks(context: Context) {
        val currentProfiles = getProfiles(context)
        val updatedProfiles = currentProfiles.map { it.copy(lockedApps = emptyList()) }
        saveProfiles(context, updatedProfiles)
    }

    fun setActiveProfile(context: Context, profileName: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ACTIVE_PROFILE_KEY, profileName).commit()

        if (profileName != null) {
            val profiles = getProfiles(context)
            profiles.find { it.name == profileName }?.let {
                it.lastUsed = System.currentTimeMillis()
                saveProfiles(context, profiles)
            }
        }
    }

    fun getActiveProfile(context: Context): Profile? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val activeProfileName = prefs.getString(ACTIVE_PROFILE_KEY, null)
        return if (activeProfileName != null) {
            getProfiles(context).find { it.name == activeProfileName }
        } else {
            null
        }
    }
}