package io.github.kozoapps.kozoplaystore.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.kozoapps.kozoplaystore.BuildConfig
import io.github.kozoapps.kozoplaystore.data.model.RateLimitInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kozo_store_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class UserSettings(
    val githubUsername: String = "",
    val selfRepoOverride: String = "",
    val rateLimit: RateLimitInfo? = null,
    val schemaVersion: Int = SettingsStore.CURRENT_SCHEMA_VERSION,
) {
    val effectiveSelfRepo: String
        get() = selfRepoOverride.trim().ifBlank { BuildConfig.SELF_REPO }

    val hasUsername: Boolean
        get() = githubUsername.isNotBlank()
}

class SettingsStore(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.settingsDataStore)

    val settingsFlow: Flow<UserSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val storedVersion = prefs[KEY_SCHEMA_VERSION] ?: CURRENT_SCHEMA_VERSION
            if (storedVersion != CURRENT_SCHEMA_VERSION) {
                // Safe fallback for future incompatible schema versions without crashing.
                UserSettings(schemaVersion = CURRENT_SCHEMA_VERSION)
            } else {
                val limit = prefs[KEY_RATE_LIMIT]
                val remaining = prefs[KEY_RATE_REMAINING]
                val reset = prefs[KEY_RATE_RESET]
                val updatedAt = prefs[KEY_RATE_UPDATED_AT] ?: 0L
                val rateLimit = if (limit != null && remaining != null && reset != null) {
                    RateLimitInfo(
                        limit = limit,
                        remaining = remaining,
                        resetEpochSeconds = reset,
                        updatedAtEpochMillis = updatedAt,
                    )
                } else {
                    null
                }
                UserSettings(
                    githubUsername = prefs[KEY_GITHUB_USERNAME].orEmpty(),
                    selfRepoOverride = prefs[KEY_SELF_REPO_OVERRIDE].orEmpty(),
                    rateLimit = rateLimit,
                    schemaVersion = storedVersion,
                )
            }
        }

    suspend fun setGithubUsername(username: String) {
        dataStore.edit { prefs ->
            prefs[KEY_SCHEMA_VERSION] = CURRENT_SCHEMA_VERSION
            prefs[KEY_GITHUB_USERNAME] = username.trim()
        }
    }

    suspend fun setSelfRepoOverride(repoSlug: String) {
        dataStore.edit { prefs ->
            prefs[KEY_SCHEMA_VERSION] = CURRENT_SCHEMA_VERSION
            val cleaned = repoSlug.trim()
            if (cleaned.isEmpty() || cleaned == BuildConfig.SELF_REPO) {
                prefs.remove(KEY_SELF_REPO_OVERRIDE)
            } else {
                prefs[KEY_SELF_REPO_OVERRIDE] = cleaned
            }
        }
    }

    suspend fun saveRateLimit(info: RateLimitInfo) {
        dataStore.edit { prefs ->
            prefs[KEY_SCHEMA_VERSION] = CURRENT_SCHEMA_VERSION
            prefs[KEY_RATE_LIMIT] = info.limit
            prefs[KEY_RATE_REMAINING] = info.remaining
            prefs[KEY_RATE_RESET] = info.resetEpochSeconds
            prefs[KEY_RATE_UPDATED_AT] = info.updatedAtEpochMillis
        }
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1

        private val KEY_SCHEMA_VERSION = intPreferencesKey("settings_schema_version")
        private val KEY_GITHUB_USERNAME = stringPreferencesKey("github_username")
        private val KEY_SELF_REPO_OVERRIDE = stringPreferencesKey("self_repo_override")
        private val KEY_RATE_LIMIT = intPreferencesKey("rate_limit_limit")
        private val KEY_RATE_REMAINING = intPreferencesKey("rate_limit_remaining")
        private val KEY_RATE_RESET = longPreferencesKey("rate_limit_reset")
        private val KEY_RATE_UPDATED_AT = longPreferencesKey("rate_limit_updated_at")
    }
}
