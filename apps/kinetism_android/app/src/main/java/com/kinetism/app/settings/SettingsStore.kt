package com.kinetism.app.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kinetism.data.backend.ProfileCache
import com.kinetism.data.model.ProfileRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "kinetism-settings")

data class Settings(
    val reminderEnabled: Boolean = false,
    val reminderHour: Int = 18,
    val reminderMinute: Int = 0,
    val voiceEnabled: Boolean = true,
    val preferredSource: String = "",
    val udpPort: Int = 4210,
    val view3d: Boolean = true,
)

/** Device preferences (not patient data). */
class SettingsStore(
    private val context: Context,
) {
    private object Keys {
        val reminderEnabled = booleanPreferencesKey("reminder_enabled")
        val reminderHour = intPreferencesKey("reminder_hour")
        val reminderMinute = intPreferencesKey("reminder_minute")
        val voiceEnabled = booleanPreferencesKey("voice_enabled")
        val preferredSource = stringPreferencesKey("preferred_source")
        val udpPort = intPreferencesKey("udp_port")
        val view3d = booleanPreferencesKey("view_3d")
    }

    val settings: Flow<Settings> =
        context.dataStore.data.map { p ->
            Settings(
                reminderEnabled = p[Keys.reminderEnabled] ?: false,
                reminderHour = p[Keys.reminderHour] ?: 18,
                reminderMinute = p[Keys.reminderMinute] ?: 0,
                voiceEnabled = p[Keys.voiceEnabled] ?: true,
                preferredSource = p[Keys.preferredSource] ?: "",
                udpPort = p[Keys.udpPort] ?: 4210,
                view3d = p[Keys.view3d] ?: true,
            )
        }

    suspend fun current(): Settings = settings.first()

    private suspend fun <T> set(
        key: Preferences.Key<T>,
        value: T,
    ) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun setReminder(
        enabled: Boolean,
        hour: Int,
        minute: Int,
    ) {
        context.dataStore.edit {
            it[Keys.reminderEnabled] = enabled
            it[Keys.reminderHour] = hour.coerceIn(0, 23)
            it[Keys.reminderMinute] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setVoice(enabled: Boolean) = set(Keys.voiceEnabled, enabled)

    suspend fun setPreferredSource(source: String) = set(Keys.preferredSource, source)

    suspend fun setUdpPort(port: Int) = set(Keys.udpPort, port.coerceIn(1024, 65535))

    suspend fun setView3d(enabled: Boolean) = set(Keys.view3d, enabled)
}

/** Remembers the signed-in user's role and name so the right screens open offline. */
class PrefsProfileCache(
    context: Context,
) : ProfileCache {
    private val prefs = context.getSharedPreferences("kinetism-profile", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(userId: String): ProfileRow? = prefs
        .getString("profile-$userId", null)
        ?.let { runCatching { json.decodeFromString(ProfileRow.serializer(), it) }.getOrNull() }

    override fun save(profile: ProfileRow) {
        prefs.edit().putString("profile-${profile.id}", json.encodeToString(ProfileRow.serializer(), profile)).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }
}
