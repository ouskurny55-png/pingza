package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "pingza_prefs")

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class AppLanguage {
    BN,
    EN
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.EN,
    val sessionId: String = "",
    val brandDisplayName: String = "Messages",
    val brandLogoDataUrl: String = "",
    val serverBaseUrl: String = "https://pingza.xyz/",
    val lowBandwidthMode: Boolean = true,
    val liveSyncEnabled: Boolean = true,
    val readReceiptsEnabled: Boolean = true,
    val notifiedMessageIds: Set<String> = emptySet(),
    val lastActivityMillis: Long = 0L
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val SESSION_ID = stringPreferencesKey("session_id")
        val BRAND_DISPLAY_NAME = stringPreferencesKey("brand_display_name")
        val BRAND_LOGO_DATA_URL = stringPreferencesKey("brand_logo_data_url")
        val LOW_BANDWIDTH_MODE = booleanPreferencesKey("low_bandwidth_mode")
        val LIVE_SYNC_ENABLED = booleanPreferencesKey("live_sync_enabled")
        val READ_RECEIPTS_ENABLED = booleanPreferencesKey("read_receipts_enabled")
        val NOTIFIED_MESSAGE_IDS = stringSetPreferencesKey("notified_message_ids")
        val LAST_ACTIVITY_MILLIS = longPreferencesKey("last_activity_millis")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val theme = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.DARK
        val lang = AppLanguage.entries.firstOrNull { it.name == prefs[Keys.LANGUAGE] } ?: AppLanguage.EN
        UserSettings(
            themeMode = theme,
            language = lang,
            sessionId = prefs[Keys.SESSION_ID] ?: "",
            brandDisplayName = prefs[Keys.BRAND_DISPLAY_NAME]?.takeIf { it.isNotBlank() } ?: "Messages",
            brandLogoDataUrl = prefs[Keys.BRAND_LOGO_DATA_URL] ?: "",
            serverBaseUrl = PERMANENT_SERVER_URL,
            lowBandwidthMode = prefs[Keys.LOW_BANDWIDTH_MODE] ?: true,
            liveSyncEnabled = prefs[Keys.LIVE_SYNC_ENABLED] ?: true,
            readReceiptsEnabled = prefs[Keys.READ_RECEIPTS_ENABLED] ?: true,
            notifiedMessageIds = prefs[Keys.NOTIFIED_MESSAGE_IDS] ?: emptySet(),
            lastActivityMillis = prefs[Keys.LAST_ACTIVITY_MILLIS] ?: 0L
        )
    }

    suspend fun getOrCreateSessionId(): String {
        val current = settingsFlow.first().sessionId
        if (current.startsWith("inst_") && current.length > 8) return current
        val generated = "inst_" + UUID.randomUUID().toString()
        context.dataStore.edit { it[Keys.SESSION_ID] = generated }
        return generated
    }

    suspend fun getCurrentSettings(): UserSettings {
        val id = getOrCreateSessionId()
        return settingsFlow.first().copy(sessionId = id)
    }

    suspend fun updateBranding(displayName: String, logoDataUrl: String) {
        val normalizedName = displayName.ifBlank { "Messages" }
        context.dataStore.edit { prefs ->
            val currentName = prefs[Keys.BRAND_DISPLAY_NAME]
            val currentLogo = prefs[Keys.BRAND_LOGO_DATA_URL]
            if (currentName != normalizedName) {
                prefs[Keys.BRAND_DISPLAY_NAME] = normalizedName
            }
            if (currentLogo != logoDataUrl) {
                prefs[Keys.BRAND_LOGO_DATA_URL] = logoDataUrl
            }
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setLowBandwidthMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LOW_BANDWIDTH_MODE] = enabled }
    }

    suspend fun setLiveSyncEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_SYNC_ENABLED] = enabled }
    }

    suspend fun setReadReceiptsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.READ_RECEIPTS_ENABLED] = enabled }
    }

    suspend fun markMessagesNotified(ids: Collection<String>) {
        if (ids.isEmpty()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.NOTIFIED_MESSAGE_IDS] ?: emptySet()
            val merged = (current + ids).toList().takeLast(250).toSet()
            prefs[Keys.NOTIFIED_MESSAGE_IDS] = merged
        }
    }

    suspend fun touchLastActivity(timestampMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { it[Keys.LAST_ACTIVITY_MILLIS] = timestampMillis }
    }

    companion object {
        const val PERMANENT_SERVER_URL = "https://pingza.xyz/"
    }
}
