package com.example.data.local.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AppLanguage
import com.example.domain.model.NotificationPrefs
import com.example.domain.model.ServerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first

private val Context.smartHomeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smart_home_settings"
)

data class AppPreferencesSnapshot(
    val serverConfig: ServerConfig = ServerConfig(),
    val language: AppLanguage = AppLanguage.PERSIAN,
    val darkTheme: Boolean = true,
    val lastUsername: String = "",
    val activeRelayCount: Int = 16,
    val notificationPrefs: NotificationPrefs = NotificationPrefs(),
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val SERVER_HOST = stringPreferencesKey("server_host")
        val SERVER_PORT = intPreferencesKey("server_port")
        val WS_PATH = stringPreferencesKey("ws_path")
        val USE_WSS = booleanPreferencesKey("use_wss")
        val BUILDING_NAME = stringPreferencesKey("building_name")
        val LANGUAGE = stringPreferencesKey("language_code")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val LAST_USERNAME = stringPreferencesKey("last_username")
        val ACTIVE_RELAY_COUNT = intPreferencesKey("active_relay_count")
        val NOTIF_RELAYS = booleanPreferencesKey("notif_relays")
        val NOTIF_SECURITY = booleanPreferencesKey("notif_security")
        val NOTIF_SENSORS = booleanPreferencesKey("notif_sensors")
        val NOTIF_CONNECTION = booleanPreferencesKey("notif_connection")
        val NOTIF_FAILED_CMDS = booleanPreferencesKey("notif_failed_cmds")
        val DEFAULT_SCENES_SEEDED = booleanPreferencesKey("default_scenes_seeded")
    }

    val preferencesFlow: Flow<AppPreferencesSnapshot> = context.smartHomeDataStore.data.map { prefs ->
        AppPreferencesSnapshot(
            serverConfig = ServerConfig(
                host = prefs[Keys.SERVER_HOST] ?: "192.168.1.100",
                // Preserve a user's explicitly saved legacy port; new installs default to 8766.
            port = prefs[Keys.SERVER_PORT] ?: 8766,
                path = prefs[Keys.WS_PATH] ?: "/ws",
                useWss = prefs[Keys.USE_WSS] ?: false,
                buildingName = (prefs[Keys.BUILDING_NAME] ?: "ساختمان هوشمند رایان و رایمون")
                    .let { if (it == "ساختمان هوشمند آریانا") "ساختمان هوشمند رایان و رایمون" else it },
            ),
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE] ?: "fa"),
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            lastUsername = prefs[Keys.LAST_USERNAME] ?: "",
            activeRelayCount = (prefs[Keys.ACTIVE_RELAY_COUNT] ?: 16).coerceIn(1, 16),
            notificationPrefs = NotificationPrefs(
                relayChanges = prefs[Keys.NOTIF_RELAYS] ?: true,
                securityEvents = prefs[Keys.NOTIF_SECURITY] ?: true,
                sensorAlerts = prefs[Keys.NOTIF_SENSORS] ?: true,
                connectionChanges = prefs[Keys.NOTIF_CONNECTION] ?: true,
                failedCommands = prefs[Keys.NOTIF_FAILED_CMDS] ?: true,
            ),
        )
    }

    suspend fun haveDefaultScenesBeenSeeded(): Boolean {
        return context.smartHomeDataStore.data.map { prefs ->
            prefs[Keys.DEFAULT_SCENES_SEEDED] ?: false
        }.first()
    }

    suspend fun markDefaultScenesSeeded() {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_SCENES_SEEDED] = true
        }
    }

    suspend fun updateServerConfig(config: ServerConfig) {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.SERVER_HOST] = config.host.trim()
            prefs[Keys.SERVER_PORT] = config.port
            prefs[Keys.WS_PATH] = config.path.trim().ifEmpty { "/ws" }
            prefs[Keys.USE_WSS] = config.useWss
            prefs[Keys.BUILDING_NAME] = config.buildingName.trim()
        }
    }

    suspend fun updateActiveRelayCount(count: Int) {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_RELAY_COUNT] = count.coerceIn(1, 16)
        }
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = language.code
        }
    }

    suspend fun updateDarkTheme(darkTheme: Boolean) {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = darkTheme
        }
    }

    suspend fun updateLastUsername(username: String) {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.LAST_USERNAME] = username.trim()
        }
    }

    suspend fun updateNotificationPrefs(notificationPrefs: NotificationPrefs) {
        context.smartHomeDataStore.edit { prefs ->
            prefs[Keys.NOTIF_RELAYS] = notificationPrefs.relayChanges
            prefs[Keys.NOTIF_SECURITY] = notificationPrefs.securityEvents
            prefs[Keys.NOTIF_SENSORS] = notificationPrefs.sensorAlerts
            prefs[Keys.NOTIF_CONNECTION] = notificationPrefs.connectionChanges
            prefs[Keys.NOTIF_FAILED_CMDS] = notificationPrefs.failedCommands
        }
    }
}
