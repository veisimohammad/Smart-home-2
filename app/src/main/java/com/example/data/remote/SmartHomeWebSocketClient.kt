package com.example.data.remote

import com.example.domain.model.ConnectionStatus
import com.example.domain.model.ServerConfig
import com.example.domain.model.SceneScheduleConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class SmartHomeWebSocketClient(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val envelopeAdapter = moshi.adapter(WsIncomingEnvelope::class.java)
    private val relayCommandAdapter = moshi.adapter(WsRelayCommand::class.java)
    private val heartbeatAdapter = moshi.adapter(WsHeartbeat::class.java)
    private val statusRequestAdapter = moshi.adapter(WsStatusRequest::class.java)
    private val authChallengeAdapter = moshi.adapter(WsAuthChallengeRequest::class.java)
    private val authRequestAdapter = moshi.adapter(WsAuthRequest::class.java)
    private val authResumeAdapter = moshi.adapter(WsAuthResumeRequest::class.java)
    private val logoutAdapter = moshi.adapter(WsLogout::class.java)
    private val sceneExecuteAdapter = moshi.adapter(WsSceneExecute::class.java)
    private val sceneUpsertAdapter = moshi.adapter(WsSceneUpsert::class.java)
    private val sceneDeleteAdapter = moshi.adapter(WsSceneDelete::class.java)
    private val relayScheduleUpsertAdapter = moshi.adapter(WsRelayScheduleUpsert::class.java)
    private val relayScheduleDeleteAdapter = moshi.adapter(WsRelayScheduleDelete::class.java)
    private val relayScheduleListAdapter = moshi.adapter(WsRelayScheduleList::class.java)
    private val securityCommandAdapter = moshi.adapter(WsSecurityCommand::class.java)
    private val userCommandAdapter = moshi.adapter(WsUserCommand::class.java)
    private val passwordChangeAdapter = moshi.adapter(WsPasswordChange::class.java)

    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private val _lastConnectionError = MutableStateFlow<String?>(null)
    val lastConnectionError: StateFlow<String?> = _lastConnectionError.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<WsIncomingEnvelope>(extraBufferCapacity = 128)
    val incomingMessages: SharedFlow<WsIncomingEnvelope> = _incomingMessages.asSharedFlow()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var sessionToken: String? = null
    private val socketGeneration = AtomicInteger(0)
    private var currentConfig: ServerConfig = ServerConfig()
    private val shouldAutoReconnect = AtomicBoolean(false)
    private var reconnectJob: Job? = null
    private var heartbeatJob: Job? = null
    private var reconnectAttempt = 0

    fun connect(config: ServerConfig, autoReconnect: Boolean = true) {
        currentConfig = config
        shouldAutoReconnect.set(autoReconnect)
        reconnectAttempt = 0
        reconnectJob?.cancel()
        openSocket()
    }

    fun disconnect() {
        shouldAutoReconnect.set(false)
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        val socket = webSocket
        if (socket != null && !sessionToken.isNullOrBlank() && _connectionStatus.value == ConnectionStatus.CONNECTED) {
            socket.send(logoutAdapter.toJson(WsLogout()))
        }
        sessionToken = null
        socketGeneration.incrementAndGet()
        socket?.close(1000, "Client logout")
        webSocket = null
        _connectionStatus.value = ConnectionStatus.DISCONNECTED
    }

    fun close() {
        disconnect()
        scope.coroutineContext[Job]?.cancel()
    }

    private fun openSocket() {
        heartbeatJob?.cancel()
        webSocket?.cancel()
        val generation = socketGeneration.incrementAndGet()
        _connectionStatus.value = if (reconnectAttempt > 0) {
            ConnectionStatus.RECONNECTING
        } else {
            ConnectionStatus.CONNECTING
        }
        _lastConnectionError.value = null

        val url = try {
            currentConfig.toWebSocketUrl()
        } catch (e: Exception) {
            _connectionStatus.value = ConnectionStatus.ERROR
            _lastConnectionError.value = e.message ?: "Invalid server URL"
            return
        }

        val request = try {
            Request.Builder().url(url).build()
        } catch (e: Exception) {
            _connectionStatus.value = ConnectionStatus.ERROR
            _lastConnectionError.value = e.message ?: "Invalid server URL"
            return
        }

        val tokenForResume = sessionToken
        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (generation != socketGeneration.get()) {
                    webSocket.cancel()
                    return
                }
                _lastConnectionError.value = null
                if (tokenForResume.isNullOrBlank()) {
                    _connectionStatus.value = ConnectionStatus.CONNECTED
                    startHeartbeatLoop()
                } else {
                    val requestId = UUID.randomUUID().toString()
                    val sent = webSocket.send(
                        authResumeAdapter.toJson(WsAuthResumeRequest(id = requestId, session_token = tokenForResume))
                    )
                    if (!sent) {
                        sessionToken = null
                        _lastConnectionError.value = "Could not resume the authenticated session."
                        _connectionStatus.value = ConnectionStatus.ERROR
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (generation != socketGeneration.get()) return
                runCatching {
                    envelopeAdapter.fromJson(text)
                }.onSuccess { envelope ->
                    if (envelope != null) {
                        when (envelope.type) {
                            "auth_result" -> if (envelope.success == true) {
                                sessionToken = envelope.session_token
                                reconnectAttempt = 0
                            }
                            "auth_resume_result" -> {
                                if (envelope.success == true) {
                                    sessionToken = envelope.session_token ?: tokenForResume
                                    reconnectAttempt = 0
                                    _lastConnectionError.value = null
                                    _connectionStatus.value = ConnectionStatus.CONNECTED
                                    startHeartbeatLoop()
                                } else {
                                    sessionToken = null
                                    heartbeatJob?.cancel()
                                    _lastConnectionError.value = envelope.error ?: "Session expired; sign in again."
                                    _connectionStatus.value = ConnectionStatus.ERROR
                                }
                            }
                            "password_change_result" -> if (envelope.success == true) {
                                sessionToken = envelope.session_token ?: sessionToken
                            }
                            "auth_required" -> {
                                sessionToken = null
                                heartbeatJob?.cancel()
                                _lastConnectionError.value = envelope.error ?: "Authentication is required again."
                                _connectionStatus.value = ConnectionStatus.ERROR
                            }
                        }
                        _incomingMessages.tryEmit(envelope)
                    }
                }.onFailure { err ->
                    _lastConnectionError.value = "Malformed server payload: ${err.message}"
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                if (generation == socketGeneration.get()) webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (generation != socketGeneration.get()) return
                heartbeatJob?.cancel()
                if (shouldAutoReconnect.get()) {
                    scheduleReconnect()
                } else {
                    _connectionStatus.value = ConnectionStatus.DISCONNECTED
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (generation != socketGeneration.get()) return
                heartbeatJob?.cancel()
                _lastConnectionError.value = t.message ?: "WebSocket connection failed"
                if (shouldAutoReconnect.get()) {
                    _connectionStatus.value = ConnectionStatus.RECONNECTING
                    scheduleReconnect()
                } else {
                    _connectionStatus.value = ConnectionStatus.ERROR
                }
            }
        })
    }

    private fun scheduleReconnect() {
        if (!shouldAutoReconnect.get()) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            reconnectAttempt += 1
            val delayMs = (2_000L * (1 shl (reconnectAttempt - 1).coerceAtMost(3))).coerceAtMost(20_000L)
            _connectionStatus.value = ConnectionStatus.RECONNECTING
            delay(delayMs)
            if (isActive && shouldAutoReconnect.get()) {
                openSocket()
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && _connectionStatus.value == ConnectionStatus.CONNECTED) {
                delay(15_000L)
                val ping = WsHeartbeat(id = UUID.randomUUID().toString())
                sendRaw(heartbeatAdapter.toJson(ping))
            }
        }
    }

    private fun sendRaw(json: String): Boolean {
        val socket = webSocket ?: return false
        if (_connectionStatus.value != ConnectionStatus.CONNECTED) return false
        return socket.send(json)
    }

    fun sendRelayCommand(commandId: String, channel: Int, action: String): Boolean {
        val cmd = WsRelayCommand(
            id = commandId,
            device = "relay",
            channel = channel,
            action = action,
        )
        return sendRaw(relayCommandAdapter.toJson(cmd))
    }

    fun sendMasterRelayCommand(commandId: String, action: String): Boolean {
        val cmd = WsRelayCommand(
            id = commandId,
            device = "relay_all",
            channel = null,
            action = action,
        )
        return sendRaw(relayCommandAdapter.toJson(cmd))
    }

    fun updateActiveRelayCount(count: Int, requestId: String = UUID.randomUUID().toString()): Boolean {
        val safeCount = count.coerceIn(1, 16)
        return sendRaw("""{"type":"relay_config_update","id":"$requestId","active_relay_count":$safeCount}""")
    }

    fun clearEventLogs(requestId: String = UUID.randomUUID().toString()): Boolean {
        return sendRaw("""{"type":"logs_clear","id":"$requestId"}""")
    }

    fun sendStatusRequest(requestId: String = UUID.randomUUID().toString()): Boolean {
        return sendRaw(statusRequestAdapter.toJson(WsStatusRequest(id = requestId)))
    }

    fun sendAuthChallengeRequest(username: String, requestId: String = UUID.randomUUID().toString()): Boolean {
        return sendRaw(
            authChallengeAdapter.toJson(
                WsAuthChallengeRequest(id = requestId, username = username)
            )
        )
    }

    fun sendAuthProof(
        username: String,
        proof: String,
        nonce: String,
        requestId: String = UUID.randomUUID().toString(),
    ): Boolean {
        return sendRaw(
            authRequestAdapter.toJson(
                WsAuthRequest(
                    id = requestId,
                    username = username,
                    proof = proof,
                    nonce = nonce,
                )
            )
        )
    }

    fun sendSceneExecute(
        commandId: String,
        sceneId: String,
        sceneName: String,
        targets: Map<Int, Boolean>,
        commandDelaysSeconds: Map<Int, Int> = emptyMap(),
    ): Boolean {
        val mapped = targets.entries.associate { (ch, state) ->
            ch.toString() to if (state) "ON" else "OFF"
        }
        return sendRaw(
            sceneExecuteAdapter.toJson(
                WsSceneExecute(
                    id = commandId,
                    scene_id = sceneId,
                    scene_name = sceneName,
                    targets = mapped,
                    command_delays_seconds = commandDelaysSeconds.mapKeys { it.key.toString() },
                )
            )
        )
    }

    fun sendSceneUpsert(
        commandId: String,
        sceneId: String,
        name: String,
        iconKey: String,
        targets: Map<Int, Boolean>,
        commandDelaysSeconds: Map<Int, Int> = emptyMap(),
        schedule: SceneScheduleConfig? = null,
    ): Boolean {
        val mapped = targets.entries.associate { (ch, state) ->
            ch.toString() to if (state) "ON" else "OFF"
        }
        return sendRaw(
            sceneUpsertAdapter.toJson(
                WsSceneUpsert(
                    id = commandId,
                    scene_id = sceneId,
                    name = name,
                    icon = iconKey,
                    targets = mapped,
                    command_delays_seconds = commandDelaysSeconds.mapKeys { it.key.toString() },
                    schedule = schedule?.let {
                        WsSceneScheduleConfig(
                            enabled = it.enabled,
                            start_date = it.startDate,
                            start_time = it.startTime,
                            end_time = it.endTime,
                            end_date = it.endDate,
                            days = it.days,
                            timezone_id = it.timezoneId,
                        )
                    },
                )
            )
        )
    }

    fun sendSceneDelete(commandId: String, sceneId: String): Boolean {
        return sendRaw(sceneDeleteAdapter.toJson(WsSceneDelete(id = commandId, scene_id = sceneId)))
    }

    fun requestRelaySchedules(requestId: String = UUID.randomUUID().toString()): Boolean =
        sendRaw(relayScheduleListAdapter.toJson(WsRelayScheduleList(id = requestId)))

    fun upsertRelaySchedule(
        commandId: String,
        scheduleId: String,
        channel: Int,
        turnOn: Boolean,
        time: String,
        days: List<Int>,
        enabled: Boolean,
        timezoneId: String = java.util.TimeZone.getDefault().id,
    ): Boolean = sendRaw(
        relayScheduleUpsertAdapter.toJson(
            WsRelayScheduleUpsert(
                id = commandId,
                schedule_id = scheduleId,
                channel = channel,
                action = if (turnOn) "ON" else "OFF",
                time = time,
                days = days,
                enabled = enabled,
                timezone_id = timezoneId,
            )
        )
    )

    fun deleteRelaySchedule(commandId: String, scheduleId: String): Boolean =
        sendRaw(relayScheduleDeleteAdapter.toJson(WsRelayScheduleDelete(id = commandId, schedule_id = scheduleId)))

    fun sendSecurityCommand(commandId: String, action: String, sensorIds: List<String>? = null): Boolean {
        return sendRaw(
            securityCommandAdapter.toJson(
                WsSecurityCommand(id = commandId, action = action, sensor_ids = sensorIds)
            )
        )
    }

    fun sendPasswordChange(
        commandId: String,
        username: String,
        proof: String,
        nonce: String,
        newPasswordHash: String,
        newSalt: String,
    ): Boolean = sendRaw(
        passwordChangeAdapter.toJson(
            WsPasswordChange(
                id = commandId,
                username = username,
                proof = proof,
                nonce = nonce,
                new_password_hash = newPasswordHash,
                new_salt = newSalt,
            )
        )
    )

    fun sendUserCommand(
        commandId: String,
        action: String,
        userId: String? = null,
        username: String? = null,
        displayName: String? = null,
        role: String? = null,
        passwordHash: String? = null,
        salt: String? = null,
        isActive: Boolean? = null,
    ): Boolean {
        return sendRaw(
            userCommandAdapter.toJson(
                WsUserCommand(
                    id = commandId,
                    action = action,
                    user_id = userId,
                    username = username,
                    display_name = displayName,
                    role = role,
                    password_hash = passwordHash,
                    salt = salt,
                    is_active = isActive,
                )
            )
        )
    }
}
