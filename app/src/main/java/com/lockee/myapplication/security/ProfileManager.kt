package com.lockee.myapplication.security

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.lockee.myapplication.LockStateManager
import com.lockee.myapplication.security.model.ActivityLogEntry
import com.lockee.myapplication.security.model.Profile

sealed class ProfileNameValidation {
    data class Valid(val normalizedName: String) : ProfileNameValidation()
    data class Invalid(val errorMessage: String) : ProfileNameValidation()
}

sealed class CreateProfileResult {
    data class Success(val profile: Profile) : CreateProfileResult()
    data class Failure(val errorMessage: String) : CreateProfileResult()
}

sealed class RenameProfileResult {
    data class Success(val updatedProfile: Profile) : RenameProfileResult()
    data class Failure(val errorMessage: String) : RenameProfileResult()
}

sealed class DeleteProfileResult {
    data class Success(val deletedProfileName: String, val removedAppsCount: Int) : DeleteProfileResult()
    data class Failure(val errorMessage: String) : DeleteProfileResult()
}

object ProfileManager {

    private const val PREFS_NAME = "lockee_profile_prefs"
    private const val PROFILES_KEY = "profiles_list"
    private const val ACTIVE_PROFILE_KEY = "active_profile_name"
    private const val MAX_PROFILE_NAME_LENGTH = 40

    private val gson = Gson()

    fun validateProfileName(
        rawName: String,
        existingNames: Collection<String>,
        ignoreCurrentName: String? = null
    ): ProfileNameValidation {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return ProfileNameValidation.Invalid("Please enter a profile name.")
        }
        if (trimmed.length > MAX_PROFILE_NAME_LENGTH) {
            return ProfileNameValidation.Invalid(
                "Profile name must be $MAX_PROFILE_NAME_LENGTH characters or less."
            )
        }
        val isDuplicate = existingNames.any { existing ->
            val sameAsIgnored = ignoreCurrentName != null && existing.equals(ignoreCurrentName, ignoreCase = true)
            !sameAsIgnored && existing.trim().equals(trimmed, ignoreCase = true)
        }
        if (isDuplicate) {
            return ProfileNameValidation.Invalid("A profile with this name already exists.")
        }
        return ProfileNameValidation.Valid(trimmed)
    }

    fun removeProfileFromList(profiles: List<Profile>, profileName: String): List<Profile> {
        return profiles.filterNot { it.name == profileName }
    }

    fun getProfiles(context: Context): MutableList<Profile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(PROFILES_KEY, null)
        return if (json != null) {
            val type = object : TypeToken<MutableList<Profile>>() {}.type
            gson.fromJson<MutableList<Profile>>(json, type) ?: mutableListOf()
        } else {
            mutableListOf()
        }
    }

    fun saveProfiles(context: Context, profiles: List<Profile>): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = gson.toJson(profiles)
        return prefs.edit().putString(PROFILES_KEY, json).commit()
    }

    fun createProfile(context: Context, rawName: String, color: Int): CreateProfileResult {
        return try {
            val currentProfiles = getProfiles(context)
            val validation = validateProfileName(rawName, currentProfiles.map { it.name })
            if (validation is ProfileNameValidation.Invalid) {
                return CreateProfileResult.Failure(validation.errorMessage)
            }
            val cleanName = (validation as ProfileNameValidation.Valid).normalizedName
            val newProfile = Profile(
                name = cleanName,
                lockedApps = emptyList(),
                color = color,
                lastUsed = System.currentTimeMillis()
            )
            val saved = saveProfiles(context, currentProfiles + newProfile)
            if (!saved) {
                return CreateProfileResult.Failure("Failed to persist the new profile.")
            }
            ActivityLogManager.logEvent(
                context,
                ActivityLogEntry(
                    profileName = cleanName,
                    appName = "Profile Created",
                    packageName = context.packageName,
                    timestamp = System.currentTimeMillis(),
                    successful = true
                )
            )
            CreateProfileResult.Success(newProfile)
        } catch (e: Exception) {
            CreateProfileResult.Failure(e.localizedMessage ?: "Failed to create profile.")
        }
    }

    fun renameProfile(context: Context, oldName: String, rawNewName: String): RenameProfileResult {
        return try {
            val currentProfiles = getProfiles(context)
            val target = currentProfiles.find { it.name == oldName }
                ?: return RenameProfileResult.Failure("Profile '$oldName' was not found.")
            val validation = validateProfileName(
                rawName = rawNewName,
                existingNames = currentProfiles.map { it.name },
                ignoreCurrentName = oldName
            )
            if (validation is ProfileNameValidation.Invalid) {
                return RenameProfileResult.Failure(validation.errorMessage)
            }
            val newName = (validation as ProfileNameValidation.Valid).normalizedName
            val updatedProfile = target.copy(name = newName)
            val updatedList = currentProfiles.map { if (it.name == oldName) updatedProfile else it }
            val wasActive = getActiveProfile(context)?.name == oldName

            if (!saveProfiles(context, updatedList)) {
                return RenameProfileResult.Failure("Unable to save updated profile name.")
            }
            if (wasActive) {
                val activeSaved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(ACTIVE_PROFILE_KEY, newName)
                    .commit()
                if (!activeSaved) {
                    saveProfiles(context, currentProfiles)
                    return RenameProfileResult.Failure("Unable to update active profile reference.")
                }
            }
            RenameProfileResult.Success(updatedProfile)
        } catch (e: Exception) {
            RenameProfileResult.Failure(e.localizedMessage ?: "Failed to rename profile.")
        }
    }

    /**
     * Transactionally deletes a single profile and cleans up its protected-app assignments
     * and LockStateManager session entries. Rolls back on persistence errors.
     */
    fun deleteProfile(context: Context, profileName: String): DeleteProfileResult {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousProfiles = getProfiles(context)
        val targetProfile = previousProfiles.find { it.name == profileName }
            ?: return DeleteProfileResult.Failure("Profile '$profileName' no longer exists.")
        val previousActiveName = prefs.getString(ACTIVE_PROFILE_KEY, null)
        val updatedProfiles = removeProfileFromList(previousProfiles, profileName)

        return try {
            val profilesSaved = saveProfiles(context, updatedProfiles)
            if (!profilesSaved) {
                return DeleteProfileResult.Failure("Could not save updated profiles to storage.")
            }

            if (previousActiveName == profileName) {
                val activeCleared = prefs.edit().remove(ACTIVE_PROFILE_KEY).commit()
                if (!activeCleared) {
                    saveProfiles(context, previousProfiles)
                    return DeleteProfileResult.Failure("Could not clear active profile state.")
                }
            }

            // Clear any unlocked session state associated with this profile's protected apps
            val removedPackages = targetProfile.lockedApps.map { it.packageName }
            if (removedPackages.isNotEmpty()) {
                LockStateManager.clearSessions(removedPackages)
            }

            ActivityLogManager.logEvent(
                context,
                ActivityLogEntry(
                    profileName = targetProfile.name,
                    appName = "Profile Deleted",
                    packageName = context.packageName,
                    timestamp = System.currentTimeMillis(),
                    successful = true
                )
            )

            DeleteProfileResult.Success(
                deletedProfileName = targetProfile.name,
                removedAppsCount = removedPackages.size
            )
        } catch (e: Exception) {
            // Attempt rollback to preserve transactional integrity
            runCatching {
                saveProfiles(context, previousProfiles)
                if (previousActiveName != null) {
                    prefs.edit().putString(ACTIVE_PROFILE_KEY, previousActiveName).commit()
                }
            }
            DeleteProfileResult.Failure(e.localizedMessage ?: "Profile deletion failed during cleanup.")
        }
    }

    fun revokeAllProfileAppLocks(context: Context) {
        revokeAllProfileAppLocksTransactional(context)
    }

    /**
     * Atomically clears lockedApps across all stored profiles.
     * Returns true if persisted successfully, false otherwise.
     */
    fun revokeAllProfileAppLocksTransactional(context: Context): Boolean {
        val currentProfiles = getProfiles(context)
        val updatedProfiles = currentProfiles.map { it.copy(lockedApps = emptyList()) }
        return saveProfiles(context, updatedProfiles)
    }

    fun setActiveProfile(context: Context, profileName: String?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (profileName == null) {
            prefs.edit().remove(ACTIVE_PROFILE_KEY).commit()
            return
        }
        prefs.edit().putString(ACTIVE_PROFILE_KEY, profileName).commit()

        val profiles = getProfiles(context)
        profiles.find { it.name == profileName }?.let {
            it.lastUsed = System.currentTimeMillis()
            saveProfiles(context, profiles)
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
