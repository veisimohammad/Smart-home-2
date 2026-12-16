package com.example.data.remote

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class WsRelayCommand(
    val type: String = "command",
    val id: String,
    val device: String = "relay",
    val channel: Int? = null,
    val action: String,
)

@JsonClass(generateAdapter = true)
data class WsHeartbeat(
    val type: String = "ping",
    val id: String,
    val timestamp: Long = System.currentTimeMillis(),
)

@JsonClass(generateAdapter = true)
data class WsStatusRequest(
    val type: String = "status_request",
    val id: String,
)

@JsonClass(generateAdapter = true)
data class WsAuthChallengeRequest(
    val type: String = "auth_challenge_request",
    val id: String,
    val username: String,
)

@JsonClass(generateAdapter = true)
data class WsAuthRequest(
    val type: String = "auth",
    val id: String,
    val username: String,
    val proof: String,
    val nonce: String,
)

@JsonClass(generateAdapter = true)
data class WsAuthResumeRequest(
    val type: String = "auth_resume",
    val id: String,
    val session_token: String,
)

@JsonClass(generateAdapter = true)
data class WsLogout(
    val type: String = "logout",
)

@JsonClass(generateAdapter = true)
data class WsSceneExecute(
    val type: String = "scene_execute",
    val id: String,
    val scene_id: String,
    val scene_name: String,
    val targets: Map<String, String>,
    val command_delays_seconds: Map<String, Int> = emptyMap(),
)

@JsonClass(generateAdapter = true)
data class WsSceneScheduleConfig(
    val enabled: Boolean = false,
    val start_date: String = "",
    val start_time: String = "",
    val end_time: String = "23:59",
    val end_date: String = "",
    val days: List<Int> = emptyList(),
    val timezone_id: String = "UTC",
)

@JsonClass(generateAdapter = true)
data class WsSceneScheduleStateDto(
    val scene_id: String,
    val enabled: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class WsSceneDto(
    val scene_id: String,
    val name: String,
    val icon: String = "home",
    val targets: Map<String, String> = emptyMap(),
    val command_delays_seconds: Map<String, Int> = emptyMap(),
    val schedule: WsSceneScheduleConfig? = null,
    val updated_at: Long? = null,
)

@JsonClass(generateAdapter = true)
data class WsSceneUpsert(
    val type: String = "scene_upsert",
    val id: String,
    val scene_id: String,
    val name: String,
    val icon: String,
    val targets: Map<String, String>,
    val command_delays_seconds: Map<String, Int> = emptyMap(),
    val schedule: WsSceneScheduleConfig? = null,
)

@JsonClass(generateAdapter = true)
data class WsSceneDelete(
    val type: String = "scene_delete",
    val id: String,
    val scene_id: String,
)

@JsonClass(generateAdapter = true)
data class WsSecurityCommand(
    val type: String = "security_command",
    val id: String,
    val action: String, // ARM_HOME, ARM_AWAY, DISARM, ACK_ALARM
    val sensor_ids: List<String>? = null,
)

@JsonClass(generateAdapter = true)
data class WsPasswordChange(
    val type: String = "password_change",
    val id: String,
    val username: String,
    val proof: String,
    val nonce: String,
    val new_password_hash: String,
    val new_salt: String,
)

@JsonClass(generateAdapter = true)
data class WsRelayConfigUpdate(
    val type: String = "relay_config_update",
    val id: String,
    val active_relay_count: Int,
)

@JsonClass(generateAdapter = true)
data class WsLogsClear(
    val type: String = "logs_clear",
    val id: String,
)

@JsonClass(generateAdapter = true)
data class WsUserCommand(
    val type: String = "user_command",
    val id: String,
    val action: String, // LIST, CREATE, UPDATE, DELETE
    val user_id: String? = null,
    val username: String? = null,
    val display_name: String? = null,
    val role: String? = null,
    val password_hash: String? = null,
    val salt: String? = null,
    val is_active: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class WsRelayScheduleUpsert(
    val type: String = "relay_schedule_upsert",
    val id: String,
    val schedule_id: String,
    val channel: Int,
    val action: String,
    val time: String,
    val days: List<Int>,
    val enabled: Boolean = true,
    val timezone_id: String = "UTC",
)

@JsonClass(generateAdapter = true)
data class WsRelayScheduleDelete(
    val type: String = "relay_schedule_delete",
    val id: String,
    val schedule_id: String,
)

@JsonClass(generateAdapter = true)
data class WsRelayScheduleList(
    val type: String = "relay_schedule_list",
    val id: String,
)

@JsonClass(generateAdapter = true)
data class WsRelayScheduleDto(
    val schedule_id: String,
    val channel: Int,
    val action: String,
    val time: String,
    val days: List<Int> = emptyList(),
    val enabled: Boolean = true,
    val timezone_id: String = "UTC",
)

@JsonClass(generateAdapter = true)
data class WsRelayDto(
    val channel: Int,
    val state: String, // "ON" or "OFF"
    val updated_at: Long? = null,
)

@JsonClass(generateAdapter = true)
data class WsSensorDto(
    val id: String,
    val name: String,
    val category: String,
    val location: String,
    val value: String? = null,
    val unit: String = "",
    val online: Boolean = false,
    val alert: Boolean = false,
    val updated_at: Long? = null,
)

@JsonClass(generateAdapter = true)
data class WsAlertDto(
    val id: String,
    val title: String,
    val source: String,
    val severity: String,
    val timestamp: Long,
    val acknowledged: Boolean,
    val acknowledged_by: String? = null,
)

@JsonClass(generateAdapter = true)
data class WsHardwareDto(
    val mode: String = "unknown",
    val simulation: Boolean? = null,
    val gpio_available: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class WsPowerDto(
    val grid_online: Boolean? = null,
    val ups_supported: Boolean = false,
    val ups_on_battery: Boolean? = null,
    val ups_battery_percent: Int? = null,
    val ups_load_percent: Int? = null,
    val voltage: Float? = null,
    val updated_at: Long? = null,
)

@JsonClass(generateAdapter = true)
data class WsUserDto(
    val id: String,
    val username: String,
    val display_name: String,
    val role: String,
    val can_control_relays: Boolean = true,
    val can_execute_scenes: Boolean = true,
    val can_manage_security: Boolean = false,
    val can_manage_users: Boolean = false,
    val is_active: Boolean = true,
    val last_login_at: Long? = null,
)

@JsonClass(generateAdapter = true)
data class WsBatchChannelResult(
    val channel: Int,
    val state: String,
    val success: Boolean,
    val error: String? = null,
    val simulated: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class WsLogDto(
    val id: String,
    val timestamp: Long,
    val event_type: String,
    val title: String,
    val details: String,
    val actor: String? = null,
    val channel: Int? = null,
)

@JsonClass(generateAdapter = true)
data class WsIncomingEnvelope(
    val type: String,
    val id: String? = null,
    val success: Boolean? = null,
    val error: String? = null,
    val session_token: String? = null,
    // Auth
    val salt: String? = null,
    val nonce: String? = null,
    val iterations: Int? = null,
    val username: String? = null,
    val display_name: String? = null,
    val role: String? = null,
    val can_manage_security: Boolean? = null,
    val can_manage_users: Boolean? = null,
    // Relay single / batch
    val channel: Int? = null,
    val state: String? = null,
    val updated_at: Long? = null,
    val simulated: Boolean? = null,
    val hardware: WsHardwareDto? = null,
    val relays: List<WsRelayDto>? = null,
    val active_relay_count: Int? = null,
    val schedules: List<WsRelayScheduleDto>? = null,
    val results: List<WsBatchChannelResult>? = null,
    // Scene
    val scene_id: String? = null,
    val scenes: List<WsSceneDto>? = null,
    val scene_schedules: List<WsSceneScheduleStateDto>? = null,
    val scene_name: String? = null,
    val completed: Int? = null,
    val total: Int? = null,
    val succeeded_channels: List<Int>? = null,
    val failed_channels: List<Int>? = null,
    // Security
    val security_mode: String? = null,
    val active_alerts: List<WsAlertDto>? = null,
    val alert_history: List<WsAlertDto>? = null,
    val arm_home_sensor_ids: List<String>? = null,
    val arm_away_sensor_ids: List<String>? = null,
    val updated_by: String? = null,
    // Sensors & Power
    val sensors: List<WsSensorDto>? = null,
    val sensor: WsSensorDto? = null,
    val power: WsPowerDto? = null,
    // Users & Logs
    val users: List<WsUserDto>? = null,
    val logs: List<WsLogDto>? = null,
    val log: WsLogDto? = null,
)
