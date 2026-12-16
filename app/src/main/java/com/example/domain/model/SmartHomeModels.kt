package com.example.domain.model

enum class RelayIconType(val key: String) {
    LIGHT("light"),
    CHANDELIER("chandelier"),
    FAN("fan"),
    AIR_CONDITIONER("ac"),
    HEATER("heater"),
    OUTLET("outlet"),
    CURTAIN("curtain"),
    PUMP("pump"),
    GARDEN("garden"),
    TV("tv"),
    SPOTLIGHT("spotlight"),
    LOCK("lock");

    companion object {
        fun fromKey(key: String): RelayIconType =
            entries.firstOrNull { it.key == key } ?: LIGHT
    }
}

data class RelaySchedule(
    val scheduleId: String,
    val channel: Int,
    val turnOn: Boolean,
    val time: String,
    val days: List<Int>,
    val enabled: Boolean = true,
    val timezoneId: String = java.util.TimeZone.getDefault().id,
)

data class RelayChannel(
    val channel: Int,
    val code: String = "RELAY_%02d".format(channel),
    val customName: String,
    val icon: RelayIconType = RelayIconType.LIGHT,
    val confirmedState: Boolean? = null,
    val pendingTargetState: Boolean? = null,
    val isPending: Boolean = false,
    val lastUpdatedAt: Long? = null,
    val lastError: String? = null,
    val isSynced: Boolean = false,
)

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR,
}

data class ServerConfig(
    val host: String = "192.168.1.100",
    val port: Int = 8766,
    val path: String = "/ws",
    val useWss: Boolean = false,
    val buildingName: String = "ساختمان هوشمند رایان و رایمون",
) {
    fun toWebSocketUrl(): String {
        val scheme = if (useWss) "wss" else "ws"
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        return "$scheme://${host.trim()}:$port$normalizedPath"
    }
}

enum class UserRole(val key: String) {
    ADMIN("admin"),
    USER("user"),
    GUEST("guest");

    companion object {
        fun fromKey(key: String): UserRole =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: GUEST
    }
}

data class UserAccount(
    val id: String,
    val username: String,
    val displayName: String,
    val role: UserRole,
    val canControlRelays: Boolean = true,
    val canExecuteScenes: Boolean = true,
    val canManageSecurity: Boolean = false,
    val canManageUsers: Boolean = false,
    val isActive: Boolean = true,
    val lastLoginAt: Long? = null,
)

data class SceneScheduleConfig(
    val enabled: Boolean = false,
    val startDate: String = "",
    val startTime: String = "",
    val endTime: String = "23:59",
    val endDate: String = "",
    val days: List<Int> = emptyList(),
    val timezoneId: String = java.util.TimeZone.getDefault().id,
)

data class SmartScene(
    val id: String,
    val name: String,
    val iconKey: String,
    val relayTargets: Map<Int, Boolean>,
    val isBuiltIn: Boolean = false,
    val commandDelaysSeconds: Map<Int, Int> = emptyMap(),
    val schedule: SceneScheduleConfig? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

data class SceneExecutionProgress(
    val sceneId: String,
    val sceneName: String,
    val isRunning: Boolean,
    val totalCount: Int,
    val completedCount: Int,
    val succeededChannels: List<Int> = emptyList(),
    val failedChannels: List<Int> = emptyList(),
    val statusMessage: String? = null,
)

enum class SecurityArmMode(val key: String) {
    DISARMED("disarmed"),
    ARMED_HOME("armed_home"),
    ARMED_AWAY("armed_away"),
    ALARM_TRIGGERED("alarm_triggered");

    companion object {
        fun fromKey(key: String): SecurityArmMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DISARMED
    }
}

data class SecurityAlert(
    val id: String,
    val title: String,
    val source: String,
    val severity: String,
    val timestamp: Long,
    val acknowledged: Boolean,
    val acknowledgedBy: String? = null,
)

data class SecurityStatus(
    val mode: SecurityArmMode = SecurityArmMode.DISARMED,
    val isSynced: Boolean = false,
    val activeAlerts: List<SecurityAlert> = emptyList(),
    val alertHistory: List<SecurityAlert> = emptyList(),
    val armHomeSensorIds: List<String> = emptyList(),
    val armAwaySensorIds: List<String> = emptyList(),
    val lastUpdatedBy: String? = null,
    val lastUpdatedAt: Long? = null,
)

enum class SensorCategory(val key: String) {
    DOOR("door"),
    WINDOW("window"),
    TEMPERATURE("temperature"),
    HUMIDITY("humidity"),
    WATER_LEAK("water_leak"),
    SMOKE("smoke"),
    FIRE("fire"),
    OTHER("other");

    companion object {
        fun fromKey(key: String): SensorCategory =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: OTHER
    }
}

data class SensorDevice(
    val id: String,
    val name: String,
    val category: SensorCategory,
    val location: String,
    val currentValue: String?,
    val unit: String = "",
    val isOnline: Boolean = false,
    val isAlert: Boolean = false,
    val lastUpdatedAt: Long? = null,
)

data class PowerTelemetry(
    val gridOnline: Boolean? = null,
    val upsSupported: Boolean = false,
    val upsOnBattery: Boolean? = null,
    val upsBatteryPercent: Int? = null,
    val upsLoadPercent: Int? = null,
    val voltage: Float? = null,
    val lastUpdatedAt: Long? = null,
)

data class HardwareStatus(
    val mode: String = "unknown",
    val isSimulation: Boolean? = null,
    val gpioAvailable: Boolean? = null,
)

enum class EventType(val key: String) {
    RELAY_CHANGE("relay_change"),
    USER_ACTION("user_action"),
    SCENE_EXECUTION("scene_execution"),
    SECURITY_ALERT("security_alert"),
    SENSOR_ALERT("sensor_alert"),
    CONNECTION_LOST("connection_lost"),
    CONNECTION_RESTORED("connection_restored"),
    COMMAND_FAILED("command_failed"),
    SYSTEM_ERROR("system_error");

    companion object {
        fun fromKey(key: String): EventType =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: USER_ACTION
    }
}

data class EventLogItem(
    val id: String,
    val timestamp: Long,
    val type: EventType,
    val title: String,
    val details: String,
    val actor: String? = null,
    val channel: Int? = null,
)

data class NotificationPrefs(
    val relayChanges: Boolean = true,
    val securityEvents: Boolean = true,
    val sensorAlerts: Boolean = true,
    val connectionChanges: Boolean = true,
    val failedCommands: Boolean = true,
)

enum class AppLanguage(val code: String) {
    PERSIAN("fa"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String): AppLanguage =
            if (code.equals("en", ignoreCase = true)) ENGLISH else PERSIAN
    }
}

data class AuthSession(
    val isLoggedIn: Boolean = false,
    val isOfflinePreview: Boolean = false,
    val username: String = "",
    val displayName: String = "",
    val role: UserRole = UserRole.GUEST,
    val canManageSecurity: Boolean = false,
    val canManageUsers: Boolean = false,
    val isAuthenticating: Boolean = false,
    val errorMessage: String? = null,
)
