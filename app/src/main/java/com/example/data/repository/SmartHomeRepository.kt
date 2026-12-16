package com.example.data.repository

import com.example.data.local.db.EventLogDao
import com.example.data.local.db.EventLogEntity
import com.example.data.local.db.RelayMetadataDao
import com.example.data.local.db.RelayMetadataEntity
import com.example.data.local.db.SceneDao
import com.example.data.local.db.SceneEntity
import com.example.data.local.prefs.AppPreferencesSnapshot
import com.example.data.local.prefs.SettingsDataStore
import com.example.data.notifications.SmartHomeNotifier
import com.example.data.remote.SmartHomeWebSocketClient
import com.example.data.remote.WsIncomingEnvelope
import com.example.data.security.Pbkdf2Helper
import com.example.BuildConfig
import com.example.domain.model.AppLanguage
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.EventLogItem
import com.example.domain.model.EventType
import com.example.domain.model.HardwareStatus
import com.example.domain.model.NotificationPrefs
import com.example.domain.model.PowerTelemetry
import com.example.domain.model.RelayChannel
import com.example.domain.model.RelayIconType
import com.example.domain.model.RelaySchedule
import com.example.domain.model.SceneExecutionProgress
import com.example.domain.model.SceneScheduleConfig
import com.example.domain.model.SecurityAlert
import com.example.domain.model.SecurityArmMode
import com.example.domain.model.SecurityStatus
import com.example.domain.model.SensorCategory
import com.example.domain.model.SensorDevice
import com.example.domain.model.ServerConfig
import com.example.domain.model.SmartScene
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class SmartHomeRepository(
    private val relayMetadataDao: RelayMetadataDao,
    private val sceneDao: SceneDao,
    private val eventLogDao: EventLogDao,
    private val settingsDataStore: SettingsDataStore,
    private val wsClient: SmartHomeWebSocketClient,
    private val notifier: SmartHomeNotifier,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val targetsMapAdapter = moshi.adapter<Map<String, Boolean>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Boolean::class.javaObjectType)
    )
    private val delaysMapAdapter = moshi.adapter<Map<String, Int>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Int::class.javaObjectType)
    )
    private val sceneScheduleAdapter = moshi.adapter(SceneScheduleConfig::class.java)

    private data class ConfirmedRelayState(
        val confirmedState: Boolean? = null,
        val pendingTargetState: Boolean? = null,
        val isPending: Boolean = false,
        val lastUpdatedAt: Long? = null,
        val lastError: String? = null,
        val isSynced: Boolean = false,
    )

    private val serverRelayStates = MutableStateFlow<Map<Int, ConfirmedRelayState>>(
        (1..16).associateWith { ConfirmedRelayState() }
    )

    private val _authSession = MutableStateFlow(AuthSession())
    val authSession: StateFlow<AuthSession> = _authSession.asStateFlow()

    private val _securityStatus = MutableStateFlow(SecurityStatus())
    val securityStatus: StateFlow<SecurityStatus> = _securityStatus.asStateFlow()

    private val _sensors = MutableStateFlow<List<SensorDevice>>(emptyList())
    val sensors: StateFlow<List<SensorDevice>> = _sensors.asStateFlow()

    private val _powerTelemetry = MutableStateFlow(PowerTelemetry())
    val powerTelemetry: StateFlow<PowerTelemetry> = _powerTelemetry.asStateFlow()

    private val _hardwareStatus = MutableStateFlow(HardwareStatus())
    val hardwareStatus: StateFlow<HardwareStatus> = _hardwareStatus.asStateFlow()

    private val _users = MutableStateFlow<List<UserAccount>>(emptyList())
    val users: StateFlow<List<UserAccount>> = _users.asStateFlow()

    private val _sceneProgress = MutableStateFlow<SceneExecutionProgress?>(null)
    val sceneProgress: StateFlow<SceneExecutionProgress?> = _sceneProgress.asStateFlow()

    private val _relaySchedules = MutableStateFlow<List<RelaySchedule>>(emptyList())
    val relaySchedules: StateFlow<List<RelaySchedule>> = _relaySchedules.asStateFlow()

    private val _operationBannerMessage = MutableStateFlow<String?>(null)
    val operationBannerMessage: StateFlow<String?> = _operationBannerMessage.asStateFlow()

    val connectionStatus: StateFlow<ConnectionStatus> = wsClient.connectionStatus
    val lastConnectionError: StateFlow<String?> = wsClient.lastConnectionError

    val preferences: StateFlow<AppPreferencesSnapshot> = settingsDataStore.preferencesFlow
        .stateIn(scope, SharingStarted.Eagerly, AppPreferencesSnapshot())

    val relays: StateFlow<List<RelayChannel>> = combine(
        relayMetadataDao.observeAll(),
        serverRelayStates,
        preferences,
    ) { metadataList, stateMap, prefs ->
        val metaByChannel = metadataList.associateBy { it.channel }
        (1..prefs.activeRelayCount.coerceIn(1, 16)).map { ch ->
            val meta = metaByChannel[ch]
            val st = stateMap[ch] ?: ConfirmedRelayState()
            RelayChannel(
                channel = ch,
                code = "RELAY_%02d".format(ch),
                customName = meta?.customName ?: defaultRelayName(ch),
                icon = RelayIconType.fromKey(meta?.iconKey ?: defaultRelayIcon(ch).key),
                confirmedState = st.confirmedState,
                pendingTargetState = st.pendingTargetState,
                isPending = st.isPending,
                lastUpdatedAt = st.lastUpdatedAt,
                lastError = st.lastError,
                isSynced = st.isSynced,
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val scenes: StateFlow<List<SmartScene>> = sceneDao.observeAll()
        .map { entities ->
            entities.map { entity ->
                val rawMap = runCatching { targetsMapAdapter.fromJson(entity.relayTargetsJson) }.getOrNull()
                    ?: emptyMap()
                SmartScene(
                    id = entity.id,
                    name = entity.name,
                    iconKey = entity.iconKey,
                    relayTargets = rawMap.entries.mapNotNull { (k, v) ->
                        k.toIntOrNull()?.let { it to v }
                    }.toMap(),
                    isBuiltIn = entity.isBuiltIn,
                    updatedAt = entity.updatedAt,
                    commandDelaysSeconds = (runCatching { delaysMapAdapter.fromJson(entity.commandDelaysJson) }.getOrNull()
                        ?: emptyMap()).mapNotNull { (k, v) -> k.toIntOrNull()?.let { it to v.coerceAtLeast(0) } }.toMap(),
                    schedule = runCatching { sceneScheduleAdapter.fromJson(entity.scheduleJson) }.getOrNull(),
                )
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val eventLogs: Flow<List<EventLogItem>> = eventLogDao.observeRecent().map { list ->
        list.map {
            EventLogItem(
                id = it.id,
                timestamp = it.timestamp,
                type = EventType.fromKey(it.typeKey),
                title = it.title,
                details = it.details,
                actor = it.actor,
                channel = it.channel,
            )
        }
    }

    private val pendingCommandTimeouts = ConcurrentHashMap<String, Job>()
    private val pendingSceneDeleteCommands = ConcurrentHashMap<String, CompletableDeferred<WsIncomingEnvelope>>()
    private val pendingSceneUpsertCommands = ConcurrentHashMap<String, CompletableDeferred<WsIncomingEnvelope>>()
    private val activeChannelCommandIds = ConcurrentHashMap<Int, String>()
    private val notifiedSecurityAlertIds = ConcurrentHashMap.newKeySet<String>()
    private var pendingSceneExecutionTimeout: Job? = null
    private var pendingAuthChallenge: CompletableDeferred<WsIncomingEnvelope>? = null
    private var pendingAuthResult: CompletableDeferred<WsIncomingEnvelope>? = null
    private var pendingPasswordChangeResult: CompletableDeferred<WsIncomingEnvelope>? = null
    private var previousConnStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED
    private var lastRequestedServerConfig: ServerConfig? = null

    init {
        scope.launch { seedDefaultsIfEmpty() }
        scope.launch { observeWebSocketMessages() }
        scope.launch { observeConnectionTransitions() }
    }

    private suspend fun seedDefaultsIfEmpty() {
        if (relayMetadataDao.count() == 0) {
            val defaults = (1..16).map { ch ->
                RelayMetadataEntity(
                    channel = ch,
                    customName = defaultRelayName(ch),
                    iconKey = defaultRelayIcon(ch).key,
                )
            }
            relayMetadataDao.upsertAll(defaults)
        }
        if (!settingsDataStore.haveDefaultScenesBeenSeeded()) {
            if (sceneDao.count() == 0) {
                val now = System.currentTimeMillis()
            val defaultScenes = listOf(
                createSceneEntity("scene_home", "ورود به منزل (Home)", "home", mapOf(1 to true, 2 to true, 3 to true, 16 to true), true, now),
                createSceneEntity("scene_away", "خروج از منزل (Away)", "away", (1..15).associateWith { false } + mapOf(16 to true), true, now - 1),
                createSceneEntity("scene_sleep", "حالت خواب (Sleep)", "sleep", (1..16).associateWith { false } + mapOf(14 to true), true, now - 2),
                createSceneEntity("scene_party", "مهمانی (Party)", "party", mapOf(1 to true, 2 to true, 3 to true, 4 to true, 5 to true, 11 to true, 12 to true), true, now - 3),
                createSceneEntity("scene_vacation", "مسافرت (Vacation)", "vacation", (1..16).associateWith { false } + mapOf(12 to true), true, now - 4),
                createSceneEntity("scene_all_off", "خاموشی کامل (All OFF)", "all_off", (1..16).associateWith { false }, true, now - 5),
            )
                sceneDao.upsertAll(defaultScenes)
            }
            // Persist the one-time initialization even if the user later deletes every scene.
            settingsDataStore.markDefaultScenesSeeded()
        }
    }

    private fun createSceneEntity(
        id: String,
        name: String,
        iconKey: String,
        targets: Map<Int, Boolean>,
        isBuiltIn: Boolean,
        updatedAt: Long,
        commandDelaysSeconds: Map<Int, Int> = emptyMap(),
        schedule: SceneScheduleConfig? = null,
    ): SceneEntity {
        val json = targetsMapAdapter.toJson(targets.mapKeys { it.key.toString() })
        val delaysJson = delaysMapAdapter.toJson(commandDelaysSeconds.mapKeys { it.key.toString() })
        val scheduleJson = sceneScheduleAdapter.toJson(schedule ?: SceneScheduleConfig())
        return SceneEntity(
            id = id,
            name = name,
            iconKey = iconKey,
            relayTargetsJson = json,
            isBuiltIn = isBuiltIn,
            updatedAt = updatedAt,
            commandDelaysJson = delaysJson,
            scheduleJson = scheduleJson,
        )
    }

    private suspend fun observeConnectionTransitions() {
        wsClient.connectionStatus.collect { status ->
            if (status == previousConnStatus) return@collect
            val prefs = preferences.value.notificationPrefs
            val isFa = preferences.value.language == AppLanguage.PERSIAN

            when {
                status == ConnectionStatus.ERROR && _authSession.value.isLoggedIn && !_authSession.value.isOfflinePreview -> {
                    expireAuthenticatedSession(
                        if (isFa) "نشست ورود معتبر نیست؛ لطفاً دوباره وارد شوید."
                        else "Your authenticated session is no longer valid. Please sign in again."
                    )
                }
                status == ConnectionStatus.CONNECTED &&
                    (previousConnStatus == ConnectionStatus.RECONNECTING || previousConnStatus == ConnectionStatus.ERROR) -> {
                    recordLocalEvent(
                        type = EventType.CONNECTION_RESTORED,
                        title = if (isFa) "اتصال سرور برقرار شد" else "Server Connection Restored",
                        details = preferences.value.serverConfig.toWebSocketUrl(),
                    )
                    if (prefs.connectionChanges) {
                        notifier.notifyAlert(
                            id = 2001,
                            title = if (isFa) "اتصال خانه هوشمند" else "Smart Home Connected",
                            message = if (isFa) "ارتباط با سرور برقرار شد." else "Server connection restored.",
                        )
                    }
                    if (_authSession.value.isLoggedIn && !_authSession.value.isOfflinePreview) {
                        wsClient.sendStatusRequest()
                    }
                }
                (status == ConnectionStatus.DISCONNECTED || status == ConnectionStatus.ERROR || status == ConnectionStatus.RECONNECTING) &&
                    previousConnStatus == ConnectionStatus.CONNECTED -> {
                    // Mark relays un-synced until server re-confirms
                    serverRelayStates.update { map ->
                        map.mapValues { (_, st) -> st.copy(isPending = false, pendingTargetState = null, isSynced = false) }
                    }
                    recordLocalEvent(
                        type = EventType.CONNECTION_LOST,
                        title = if (isFa) "قطع ارتباط با سرور" else "Server Disconnected",
                        details = wsClient.lastConnectionError.value ?: preferences.value.serverConfig.toWebSocketUrl(),
                    )
                    if (prefs.connectionChanges) {
                        notifier.notifyAlert(
                            id = 2002,
                            title = if (isFa) "قطع ارتباط سرور" else "Server Disconnected",
                            message = if (isFa) "ارتباط با سرور قطع شد." else "Server connection lost.",
                            isCritical = true,
                        )
                    }
                }
            }
            previousConnStatus = status
        }
    }

    private suspend fun observeWebSocketMessages() {
        wsClient.incomingMessages.collect { msg ->
            when (msg.type) {
                "auth_challenge" -> pendingAuthChallenge?.complete(msg)
                "auth_result" -> pendingAuthResult?.complete(msg)
                "auth_resume_result" -> {
                    if (msg.success == true) {
                        val role = UserRole.fromKey(msg.role ?: _authSession.value.role.key)
                        _authSession.update { current ->
                            if (current.isLoggedIn) current.copy(
                                username = msg.username ?: current.username,
                                displayName = msg.display_name ?: current.displayName,
                                role = role,
                                canManageSecurity = msg.can_manage_security ?: (role == UserRole.ADMIN),
                                canManageUsers = msg.can_manage_users ?: (role == UserRole.ADMIN),
                                errorMessage = null,
                            ) else current
                        }
                    } else {
                        expireAuthenticatedSession(
                            msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                                "نشست منقضی شده است؛ دوباره وارد شوید."
                            else "Session expired; please sign in again."
                        )
                    }
                }
                "auth_required" -> expireAuthenticatedSession(
                    msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                        "دسترسی این حساب تغییر کرده است؛ دوباره وارد شوید."
                    else "This account's access changed; please sign in again."
                )
                "password_change_result" -> {
                    msg.id?.let { pendingPasswordChangeResult?.complete(msg) }
                    _operationBannerMessage.value = if (msg.success == true) {
                        if (preferences.value.language == AppLanguage.PERSIAN) "رمز عبور با موفقیت تغییر کرد." else "Password changed successfully."
                    } else {
                        msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN) "تغییر رمز عبور انجام نشد." else "Password change failed."
                    }
                }
                "status_response" -> {
                    applyFullStatus(msg)
                    msg.scene_schedules.orEmpty().forEach { scheduleState ->
                        scope.launch {
                            applySceneScheduleEnabled(scheduleState.scene_id, scheduleState.enabled)
                        }
                    }
                }
                "relay_schedule_ack" -> {
                    if (msg.success == false) {
                        _operationBannerMessage.value = msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                            "ذخیره زمان‌بندی کلید ناموفق بود." else "Failed to save relay schedule."
                    } else if (msg.success == true) {
                        _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                            "زمان‌بندی کلید در سرور ذخیره شد." else "Relay schedule saved on the server."
                    }
                }
                "scene_ack" -> {
                    msg.id?.let { pendingSceneDeleteCommands.remove(it) }?.complete(msg)
                    msg.id?.let { pendingSceneUpsertCommands.remove(it) }?.complete(msg)
                    if (msg.success == false) {
                        _operationBannerMessage.value = msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                            "ذخیره یا حذف سناریو ناموفق بود." else "Failed to save or delete scene."
                    }
                }
                "scene_schedule_disabled" -> {
                    val sceneId = msg.scene_id
                    if (!sceneId.isNullOrBlank()) {
                        scope.launch { applySceneScheduleEnabled(sceneId, false) }
                    }
                    _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                        "زمان‌بندی سناریو به پایان رسید و به‌صورت خودکار غیرفعال شد."
                    else "Scene schedule ended and was automatically disabled."
                }
                "relay_config_ack" -> {
                    if (msg.success == true) {
                        msg.active_relay_count?.let { settingsDataStore.updateActiveRelayCount(it.coerceIn(1, 16)) }
                        _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                            "تعداد کلیدهای فعال به‌روزرسانی شد."
                        else "Active key count updated."
                    } else {
                        _operationBannerMessage.value = msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                            "تغییر تعداد کلیدها انجام نشد."
                        else "Active key count was not changed."
                    }
                }
                "logs_clear_ack" -> {
                    if (msg.success == true) {
                        eventLogDao.clearAll()
                        _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                            "تاریخچه رویدادها توسط مدیر پاک شد."
                        else "Event history cleared by administrator."
                    } else {
                        _operationBannerMessage.value = msg.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                            "پاک‌سازی تاریخچه ناموفق بود."
                        else "Failed to clear event history."
                    }
                }
                "relay_schedules" -> {
                    _relaySchedules.value = msg.schedules.orEmpty().map { dto ->
                        RelaySchedule(
                            scheduleId = dto.schedule_id,
                            channel = dto.channel,
                            turnOn = dto.action.equals("ON", ignoreCase = true),
                            time = dto.time,
                            days = dto.days,
                            enabled = dto.enabled,
                            timezoneId = dto.timezone_id,
                        )
                    }
                }
                "command_ack" -> handleCommandAck(msg)
                "batch_command_ack" -> handleBatchCommandAck(msg)
                "relay_update" -> handleRelayUpdate(msg)
                "scene_progress" -> handleSceneProgress(msg)
                "scene_result" -> handleSceneResult(msg)
                "security_update", "alarm_event" -> handleSecurityUpdate(msg)
                "sensor_update" -> handleSensorUpdate(msg)
                "power_update" -> msg.power?.let { applyPowerDto(it) }
                "users_list" -> handleUsersList(msg)
                "logs_list" -> handleLogsList(msg)
                "event_log" -> msg.log?.let { dto ->
                    eventLogDao.insert(
                        EventLogEntity(
                            id = dto.id,
                            timestamp = dto.timestamp,
                            typeKey = dto.event_type,
                            title = dto.title,
                            details = dto.details,
                            actor = dto.actor,
                            channel = dto.channel,
                        )
                    )
                    eventLogDao.pruneOld(500)
                }
                "error" -> {
                    val errText = msg.error ?: "Server error"
                    _operationBannerMessage.value = errText
                    recordLocalEvent(
                        type = EventType.SYSTEM_ERROR,
                        title = if (preferences.value.language == AppLanguage.PERSIAN) "خطای سرور" else "Server Error",
                        details = errText,
                    )
                }
            }
        }
    }

    private fun expireAuthenticatedSession(message: String) {
        if (!_authSession.value.isLoggedIn || _authSession.value.isOfflinePreview) return
        wsClient.disconnect()
        pendingSceneExecutionTimeout?.cancel()
        pendingSceneExecutionTimeout = null
        pendingCommandTimeouts.values.forEach { it.cancel() }
        pendingCommandTimeouts.clear()
        activeChannelCommandIds.clear()
        serverRelayStates.update { map ->
            map.mapValues { (_, state) ->
                state.copy(isPending = false, pendingTargetState = null, isSynced = false)
            }
        }
        _sensors.value = emptyList()
        _securityStatus.value = SecurityStatus()
        _powerTelemetry.value = PowerTelemetry()
        _hardwareStatus.value = HardwareStatus()
        _users.value = emptyList()
        _relaySchedules.value = emptyList()
        _sceneProgress.value = null
        _authSession.value = AuthSession(errorMessage = message)
        _operationBannerMessage.value = message
    }

    private suspend fun applySceneScheduleEnabled(sceneId: String, enabled: Boolean) {
        val entity = sceneDao.getById(sceneId) ?: return
        val currentSchedule = runCatching {
            sceneScheduleAdapter.fromJson(entity.scheduleJson)
        }.getOrNull() ?: SceneScheduleConfig()
        if (currentSchedule.enabled != enabled) {
            sceneDao.upsert(
                entity.copy(
                    scheduleJson = sceneScheduleAdapter.toJson(currentSchedule.copy(enabled = enabled)),
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    suspend fun login(username: String, password: String): Boolean {
        val cleanUser = username.trim()
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (cleanUser.isEmpty() || password.isEmpty()) {
            _authSession.update {
                it.copy(
                    isAuthenticating = false,
                    errorMessage = if (isFa) "نام کاربری و رمز عبور را وارد کنید." else "Enter username and password."
                )
            }
            return false
        }

        _authSession.update { it.copy(isAuthenticating = true, errorMessage = null) }
        val config = preferences.value.serverConfig

        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            lastRequestedServerConfig = config
            wsClient.connect(config, autoReconnect = true)
            val connected = withTimeoutOrNull(5_500L) {
                wsClient.connectionStatus.first {
                    it == ConnectionStatus.CONNECTED || it == ConnectionStatus.ERROR
                }
            }
            if (connected != ConnectionStatus.CONNECTED) {
                val msg = if (isFa) {
                    "اتصال به سرور (${config.host}:${config.port}) برقرار نشد."
                } else {
                    "Unable to connect to server (${config.host}:${config.port})."
                }
                _authSession.update { it.copy(isAuthenticating = false, errorMessage = msg) }
                recordLocalEvent(EventType.SYSTEM_ERROR, if (isFa) "خطای اتصال ورود" else "Login Connection Failed", msg)
                return false
            }
        }

        val challengeDeferred = CompletableDeferred<WsIncomingEnvelope>()
        pendingAuthChallenge = challengeDeferred
        wsClient.sendAuthChallengeRequest(cleanUser)
        val challenge = withTimeoutOrNull(5_000L) { challengeDeferred.await() }
        pendingAuthChallenge = null

        if (challenge == null || challenge.salt.isNullOrBlank() || challenge.nonce.isNullOrBlank()) {
            val msg = challenge?.error ?: if (isFa) "پاسخ احراز هویت از سرور دریافت نشد." else "Authentication challenge timed out."
            _authSession.update { it.copy(isAuthenticating = false, errorMessage = msg) }
            return false
        }

        // PBKDF2 is intentionally computed off the main thread.
        val challengeSalt = challenge.salt
        val challengeNonce = challenge.nonce
        val challengeIterations = challenge.iterations ?: Pbkdf2Helper.LEGACY_ITERATIONS
        val proof = withContext(Dispatchers.Default) {
            Pbkdf2Helper.deriveChallengeProof(
                password = password,
                saltBase64 = challengeSalt,
                nonce = challengeNonce,
                iterations = challengeIterations,
            )
        }

        val resultDeferred = CompletableDeferred<WsIncomingEnvelope>()
        pendingAuthResult = resultDeferred
        wsClient.sendAuthProof(username = cleanUser, proof = proof, nonce = challengeNonce)
        val authRes = withTimeoutOrNull(5_000L) { resultDeferred.await() }
        pendingAuthResult = null

        return if (authRes?.success == true) {
            settingsDataStore.updateLastUsername(cleanUser)
            val role = UserRole.fromKey(authRes.role ?: "user")
            _authSession.value = AuthSession(
                isLoggedIn = true,
                isOfflinePreview = false,
                username = authRes.username ?: cleanUser,
                displayName = authRes.display_name ?: cleanUser,
                role = role,
                canManageSecurity = authRes.can_manage_security ?: (role == UserRole.ADMIN),
                canManageUsers = authRes.can_manage_users ?: (role == UserRole.ADMIN),
                isAuthenticating = false,
                errorMessage = null,
            )
            wsClient.sendStatusRequest()
            wsClient.requestRelaySchedules()
            recordLocalEvent(
                type = EventType.USER_ACTION,
                title = if (isFa) "ورود موفق کاربر" else "User Authenticated",
                details = cleanUser,
                actor = cleanUser,
            )
            true
        } else {
            val err = authRes?.error ?: if (isFa) "نام کاربری یا رمز عبور نادرست است." else "Invalid username or password."
            _authSession.update { it.copy(isAuthenticating = false, errorMessage = err) }
            recordLocalEvent(EventType.USER_ACTION, if (isFa) "ورود ناموفق" else "Failed Login", "$cleanUser: $err")
            false
        }
    }

    fun enterOfflinePreview(username: String) {
        wsClient.disconnect()
        pendingCommandTimeouts.values.forEach { it.cancel() }
        pendingCommandTimeouts.clear()
        activeChannelCommandIds.clear()
        val label = username.trim().ifEmpty { "کاربر پیش‌نمایش" }
        _authSession.value = AuthSession(
            isLoggedIn = true,
            isOfflinePreview = true,
            username = label,
            displayName = label,
            role = UserRole.GUEST,
            canManageSecurity = false,
            canManageUsers = false,
            isAuthenticating = false,
            errorMessage = null,
        )
    }

    fun logout() {
        wsClient.disconnect()
        pendingSceneExecutionTimeout?.cancel()
        pendingSceneExecutionTimeout = null
        pendingCommandTimeouts.values.forEach { it.cancel() }
        pendingCommandTimeouts.clear()
        activeChannelCommandIds.clear()
        serverRelayStates.value = (1..16).associateWith { ConfirmedRelayState() }
        _sensors.value = emptyList()
        _securityStatus.value = SecurityStatus()
        _powerTelemetry.value = PowerTelemetry()
        _hardwareStatus.value = HardwareStatus()
        _users.value = emptyList()
        _sceneProgress.value = null
        _relaySchedules.value = emptyList()
        _authSession.value = AuthSession()
    }

    fun close() {
        pendingSceneExecutionTimeout?.cancel()
        pendingSceneExecutionTimeout = null
        pendingCommandTimeouts.values.forEach { it.cancel() }
        pendingCommandTimeouts.clear()
        activeChannelCommandIds.clear()
        wsClient.close()
        scope.coroutineContext[Job]?.cancel()
    }

    fun toggleRelay(channel: Int) {
        val activeCount = preferences.value.activeRelayCount.coerceIn(1, 16)
        if (channel !in 1..activeCount) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "این کانال در پیکربندی فعلی غیرفعال است."
            else "This relay channel is disabled in the current configuration."
            return
        }
        if (_authSession.value.isOfflinePreview) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "حالت آفلاین فقط نمایشی است؛ فرمانی به کلید ارسال نشد."
            else "Offline preview only; no key command was sent."
            return
        }
        val current = serverRelayStates.value[channel] ?: ConfirmedRelayState()
        // Duplicate command protection while pending
        if (current.isPending) return

        val desiredState = !(current.confirmedState ?: false)
        sendRelayCommandInternal(channel, desiredState)
    }

    fun setAllRelays(turnOn: Boolean) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (_authSession.value.isOfflinePreview) {
            _operationBannerMessage.value = if (isFa) "حالت آفلاین فقط نمایشی است؛ فرمان گروهی ارسال نشد." else "Offline preview only; no master command was sent."
            return
        }
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            val err = if (isFa) "سرور متصل نیست؛ فرمان گروهی به سخت‌افزار ارسال نشد." else "Server disconnected; master command not sent."
            _operationBannerMessage.value = err
            scope.launch {
                recordLocalEvent(EventType.COMMAND_FAILED, if (isFa) "خطای فرمان گروهی" else "Master Command Failed", err)
            }
            return
        }

        val action = if (turnOn) "ON" else "OFF"
        val commandId = "batch_${UUID.randomUUID()}"
        val activeChannels = (1..preferences.value.activeRelayCount.coerceIn(1, 16)).toList()
        serverRelayStates.update { currentMap ->
            currentMap.mapValues { (ch, st) ->
                if (ch in activeChannels) {
                    activeChannelCommandIds[ch] = commandId
                    st.copy(isPending = true, pendingTargetState = turnOn, lastError = null)
                } else {
                    st
                }
            }
        }

        val sent = wsClient.sendMasterRelayCommand(commandId, action)
        if (!sent) {
            restoreChannelsAfterFailure(activeChannels, if (isFa) "ارسال فرمان گروهی ناموفق بود." else "Failed to transmit master command.")
            return
        }

        val timeoutJob = scope.launch {
            delay(6_000L)
            val unresolved = activeChannels.filter { channel ->
                activeChannelCommandIds[channel] == commandId &&
                    serverRelayStates.value[channel]?.isPending == true
            }
            if (unresolved.isNotEmpty()) {
                restoreChannelsAfterFailure(
                    unresolved,
                    if (isFa) "پاسخ تایید سرور برای تمام کانال‌های فعال دریافت نشد." else "Server confirmation timeout for active relay channels."
                )
            }
        }
        pendingCommandTimeouts[commandId] = timeoutJob
    }

    private fun sendRelayCommandInternal(channel: Int, targetOn: Boolean) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (channel !in 1..preferences.value.activeRelayCount.coerceIn(1, 16)) {
            _operationBannerMessage.value = if (isFa) "این کانال در پیکربندی فعلی غیرفعال است." else "This relay channel is disabled in the current configuration."
            return
        }
        if (_authSession.value.isOfflinePreview) {
            _operationBannerMessage.value = if (isFa) "حالت آفلاین فقط نمایشی است؛ فرمانی به رله ارسال نشد." else "Offline preview only; no relay command was sent."
            return
        }
        val commandId = "cmd_${channel}_${UUID.randomUUID()}"

        // Move to pending ONLY — confirmedState stays untouched until server confirms!
        activeChannelCommandIds[channel] = commandId
        serverRelayStates.update { map ->
            val prev = map[channel] ?: ConfirmedRelayState()
            map + (channel to prev.copy(
                isPending = true,
                pendingTargetState = targetOn,
                lastError = null,
            ))
        }

        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            scope.launch {
                // Brief tactile delay so user sees press -> pending -> authentic server error rollback
                delay(450L)
                restoreChannelsAfterFailure(
                    listOf(channel),
                    if (isFa) "سرور متصل نیست؛ تغییر وضعیت تایید نشد." else "Server disconnected; state change unconfirmed."
                )
            }
            return
        }

        val sent = wsClient.sendRelayCommand(commandId, channel, if (targetOn) "ON" else "OFF")
        if (!sent) {
            restoreChannelsAfterFailure(
                listOf(channel),
                if (isFa) "ارسال فرمان به وب‌سوکت ناموفق بود." else "Failed to send command over WebSocket."
            )
            return
        }

        val timeoutJob = scope.launch {
            delay(5_000L)
            if (activeChannelCommandIds[channel] == commandId) {
                restoreChannelsAfterFailure(
                    listOf(channel),
                    if (isFa) "عدم دریافت پاسخ تایید از سرور." else "Server confirmation timeout."
                )
            }
        }
        pendingCommandTimeouts[commandId] = timeoutJob
    }

    private fun restoreChannelsAfterFailure(channels: List<Int>, reason: String) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        channels.forEach { ch ->
            activeChannelCommandIds.remove(ch)?.let { id ->
                pendingCommandTimeouts.remove(id)?.cancel()
            }
        }
        serverRelayStates.update { map ->
            val mutable = map.toMutableMap()
            channels.forEach { ch ->
                val prev = mutable[ch] ?: ConfirmedRelayState()
                mutable[ch] = prev.copy(
                    isPending = false,
                    pendingTargetState = null,
                    lastError = reason,
                )
            }
            mutable
        }
        _operationBannerMessage.value = reason
        scope.launch {
            recordLocalEvent(
                type = EventType.COMMAND_FAILED,
                title = if (isFa) "خطای اجرای فرمان کلید" else "Relay Command Failed",
                details = reason,
                channel = channels.firstOrNull(),
                actor = _authSession.value.username.ifEmpty { null },
            )
        }
        if (preferences.value.notificationPrefs.failedCommands) {
            notifier.notifyAlert(
                id = 3000 + (channels.firstOrNull() ?: 0),
                title = if (isFa) "خطای فرمان کلید" else "Relay Command Error",
                message = reason,
            )
        }
    }

    private suspend fun handleCommandAck(msg: WsIncomingEnvelope) {
        msg.simulated?.let(::updateHardwareSimulation)
        val cmdId = msg.id
        if (cmdId != null) {
            pendingCommandTimeouts.remove(cmdId)?.cancel()
        }
        val ch = msg.channel ?: return
        val expectedCmdId = activeChannelCommandIds[ch]
        if (cmdId != null && expectedCmdId != null && cmdId != expectedCmdId) {
            return
        }
        activeChannelCommandIds.remove(ch)

        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (msg.success == true) {
            val confirmed = msg.state.equals("ON", ignoreCase = true)
            val ts = msg.updated_at ?: System.currentTimeMillis()
            serverRelayStates.update { map ->
                map + (ch to ConfirmedRelayState(
                    confirmedState = confirmed,
                    pendingTargetState = null,
                    isPending = false,
                    lastUpdatedAt = ts,
                    lastError = null,
                    isSynced = true,
                ))
            }
            val metaName = relays.value.firstOrNull { it.channel == ch }?.customName ?: "RELAY_%02d".format(ch)
            val stateLabel = if (confirmed) {
                if (isFa) "روشن" else "ON"
            } else {
                if (isFa) "خاموش" else "OFF"
            }
            recordLocalEvent(
                type = EventType.RELAY_CHANGE,
                title = "$metaName • $stateLabel",
                details = "RELAY_%02d -> $stateLabel".format(ch),
                actor = _authSession.value.username.ifEmpty { null },
                channel = ch,
            )
            if (preferences.value.notificationPrefs.relayChanges) {
                notifier.notifyAlert(
                    id = 1000 + ch,
                    title = metaName,
                    message = if (isFa) "وضعیت تایید شده: $stateLabel" else "Confirmed state: $stateLabel",
                )
            }
        } else {
            val err = msg.error ?: if (isFa) "فرمان توسط سرور رد شد." else "Command rejected by server."
            restoreChannelsAfterFailure(listOf(ch), err)
        }
    }

    private suspend fun handleBatchCommandAck(msg: WsIncomingEnvelope) {
        val results = msg.results?.takeIf { it.isNotEmpty() } ?: return
        results.firstOrNull { it.simulated != null }?.simulated?.let(::updateHardwareSimulation)
        val commandId = msg.id
        if (commandId != null) pendingCommandTimeouts.remove(commandId)?.cancel()
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        val now = System.currentTimeMillis()
        var failedCount = 0
        var appliedCount = 0

        serverRelayStates.update { map ->
            val mutable = map.toMutableMap()
            results.forEach { res ->
                val expectedCommandId = activeChannelCommandIds[res.channel]
                if (commandId != null && expectedCommandId != commandId) return@forEach
                activeChannelCommandIds.remove(res.channel)
                appliedCount++
                val prev = mutable[res.channel] ?: ConfirmedRelayState()
                if (res.success) {
                    mutable[res.channel] = ConfirmedRelayState(
                        confirmedState = res.state.equals("ON", ignoreCase = true),
                        pendingTargetState = null,
                        isPending = false,
                        lastUpdatedAt = now,
                        lastError = null,
                        isSynced = true,
                    )
                } else {
                    failedCount++
                    mutable[res.channel] = prev.copy(
                        isPending = false,
                        pendingTargetState = null,
                        lastError = res.error ?: if (isFa) "خطا" else "Failed",
                    )
                }
            }
            mutable
        }

        if (appliedCount == 0) return

        if (failedCount > 0) {
            _operationBannerMessage.value = if (isFa) {
                "$failedCount کانال در فرمان گروهی با خطا مواجه شد."
            } else {
                "$failedCount channel(s) failed during master operation."
            }
        }
        recordLocalEvent(
            type = EventType.RELAY_CHANGE,
            title = if (isFa) "اجرای فرمان گروهی کلیدها" else "Master Relay Command",
            details = if (isFa) "تعداد ناموفق: $failedCount" else "Failed: $failedCount",
            actor = _authSession.value.username.ifEmpty { null },
        )
    }

    private fun handleRelayUpdate(msg: WsIncomingEnvelope) {
        msg.simulated?.let(::updateHardwareSimulation)
        val ch = msg.channel ?: return
        val stateStr = msg.state ?: return
        val confirmed = stateStr.equals("ON", ignoreCase = true)
        val ts = msg.updated_at ?: System.currentTimeMillis()
        activeChannelCommandIds.remove(ch)?.let { pendingCommandTimeouts.remove(it)?.cancel() }
        serverRelayStates.update { map ->
            map + (ch to ConfirmedRelayState(
                confirmedState = confirmed,
                pendingTargetState = null,
                isPending = false,
                lastUpdatedAt = ts,
                lastError = null,
                isSynced = true,
            ))
        }
    }

    private fun updateHardwareSimulation(simulated: Boolean) {
        _hardwareStatus.update { current ->
            current.copy(
                mode = if (simulated) "simulation" else "hardware",
                isSimulation = simulated,
            )
        }
    }

    private fun notifyNewSecurityAlerts(
        mode: SecurityArmMode,
        alerts: List<SecurityAlert>,
        isFa: Boolean,
    ) {
        if (mode != SecurityArmMode.ALARM_TRIGGERED || !preferences.value.notificationPrefs.securityEvents) return
        val newlyRaisedAlerts = alerts.filter { !it.acknowledged && notifiedSecurityAlertIds.add(it.id) }
        val nextAlert = newlyRaisedAlerts.firstOrNull() ?: return
        notifier.notifyAlert(
            id = 4001,
            title = if (isFa) "هشدار امنیتی فوری!" else "Security Alarm Triggered!",
            message = if (newlyRaisedAlerts.size == 1) nextAlert.title else
                if (isFa) "${newlyRaisedAlerts.size} هشدار امنیتی فعال است." else "${newlyRaisedAlerts.size} security alerts are active.",
            isCritical = true,
        )
    }

    private suspend fun applyFullStatus(msg: WsIncomingEnvelope) {
        val syncTimestamp = System.currentTimeMillis()
        msg.active_relay_count?.let { settingsDataStore.updateActiveRelayCount(it.coerceIn(1, 16)) }
        msg.hardware?.let { hardware ->
            _hardwareStatus.value = HardwareStatus(
                mode = hardware.mode,
                isSimulation = hardware.simulation ?: hardware.mode.equals("simulation", ignoreCase = true),
                gpioAvailable = hardware.gpio_available,
            )
        }
        msg.relays?.let { dtoList ->
            val now = syncTimestamp
            serverRelayStates.update { map ->
                val mutable = map.toMutableMap()
                dtoList.forEach { dto ->
                    if (dto.channel in 1..16) {
                        mutable[dto.channel] = ConfirmedRelayState(
                            confirmedState = dto.state.equals("ON", ignoreCase = true),
                            pendingTargetState = null,
                            isPending = false,
                            lastUpdatedAt = dto.updated_at ?: now,
                            lastError = null,
                            isSynced = true,
                        )
                    }
                }
                mutable
            }
        }

        msg.scenes?.let { remoteScenes ->
            val now = System.currentTimeMillis()
            val existingScenes = sceneDao.getAllOnce().associateBy { it.id }
            val remoteIds = remoteScenes.map { it.scene_id }.toSet()
            val entities = remoteScenes.mapNotNull { dto ->
                val targets = dto.targets.mapNotNull { (rawChannel, rawAction) ->
                    val channel = rawChannel.toIntOrNull()
                    val action = rawAction.uppercase()
                    if (channel != null && channel in 1..16 && action in setOf("ON", "OFF", "TRUE", "FALSE")) {
                        channel to (action == "ON" || action == "TRUE")
                    } else null
                }.toMap()
                if (targets.isEmpty()) return@mapNotNull null
                val schedule = dto.schedule?.let {
                    com.example.domain.model.SceneScheduleConfig(
                        enabled = it.enabled,
                        startDate = it.start_date,
                        startTime = it.start_time,
                        endTime = it.end_time,
                        endDate = it.end_date,
                        days = it.days,
                        timezoneId = it.timezone_id,
                    )
                }
                createSceneEntity(
                    id = dto.scene_id,
                    name = dto.name,
                    iconKey = dto.icon,
                    targets = targets,
                    isBuiltIn = existingScenes[dto.scene_id]?.isBuiltIn ?: false,
                    updatedAt = dto.updated_at ?: syncTimestamp,
                    commandDelaysSeconds = dto.command_delays_seconds.mapNotNull { (key, value) ->
                        key.toIntOrNull()?.let { it to value.coerceAtLeast(0) }
                    }.toMap(),
                    schedule = schedule,
                )
            }
            if (entities.isNotEmpty()) sceneDao.upsertAll(entities)
            if (remoteIds.isEmpty()) sceneDao.deleteAllCustom()
            else sceneDao.deleteCustomExcept(remoteIds.toList())
        }

        msg.sensors?.let { dtoList ->
            _sensors.value = dtoList.map { it.toDomain() }
        }

        if (msg.security_mode != null || msg.active_alerts != null || msg.alert_history != null) {
            val mode = SecurityArmMode.fromKey(msg.security_mode ?: "disarmed")
            val activeAlerts = msg.active_alerts?.map { it.toDomain() } ?: emptyList()
            _securityStatus.value = SecurityStatus(
                mode = mode,
                isSynced = true,
                activeAlerts = activeAlerts,
                alertHistory = msg.alert_history?.map { it.toDomain() } ?: emptyList(),
                armHomeSensorIds = msg.arm_home_sensor_ids.orEmpty(),
                armAwaySensorIds = msg.arm_away_sensor_ids.orEmpty(),
                lastUpdatedBy = msg.updated_by,
                lastUpdatedAt = msg.updated_at ?: System.currentTimeMillis(),
            )
            notifyNewSecurityAlerts(mode, activeAlerts, preferences.value.language == AppLanguage.PERSIAN)
        }

        msg.power?.let { applyPowerDto(it) }
        msg.users?.let { list -> _users.value = list.map { it.toDomain() } }
        msg.logs?.let { handleLogsList(msg) }
    }

    private fun handleSceneProgress(msg: WsIncomingEnvelope) {
        _sceneProgress.value = SceneExecutionProgress(
            sceneId = msg.scene_id ?: "",
            sceneName = msg.scene_name ?: "",
            isRunning = true,
            totalCount = msg.total ?: 0,
            completedCount = msg.completed ?: 0,
            succeededChannels = msg.succeeded_channels ?: emptyList(),
            failedChannels = msg.failed_channels ?: emptyList(),
        )
    }

    private suspend fun handleSceneResult(msg: WsIncomingEnvelope) {
        pendingSceneExecutionTimeout?.cancel()
        pendingSceneExecutionTimeout = null
        val succeeded = msg.succeeded_channels ?: emptyList()
        val failed = msg.failed_channels ?: emptyList()
        val total = msg.total ?: (succeeded.size + failed.size)
        _sceneProgress.value = SceneExecutionProgress(
            sceneId = msg.scene_id ?: "",
            sceneName = msg.scene_name ?: "",
            isRunning = false,
            totalCount = total,
            completedCount = total,
            succeededChannels = succeeded,
            failedChannels = failed,
            statusMessage = msg.error,
        )
        msg.relays?.let { dtoList ->
            val now = System.currentTimeMillis()
            serverRelayStates.update { map ->
                val mutable = map.toMutableMap()
                dtoList.forEach { dto ->
                    mutable[dto.channel] = ConfirmedRelayState(
                        confirmedState = dto.state.equals("ON", ignoreCase = true),
                        isPending = false,
                        lastUpdatedAt = dto.updated_at ?: now,
                        isSynced = true,
                    )
                }
                mutable
            }
        }
        recordLocalEvent(
            type = EventType.SCENE_EXECUTION,
            title = msg.scene_name ?: "Scene",
            details = "Succeeded: ${succeeded.size}, Failed: ${failed.size}",
            actor = _authSession.value.username.ifEmpty { null },
        )
    }

    private suspend fun handleSecurityUpdate(msg: WsIncomingEnvelope) {
        val mode = msg.security_mode?.let(SecurityArmMode::fromKey) ?: _securityStatus.value.mode
        val alerts = msg.active_alerts?.map { it.toDomain() } ?: _securityStatus.value.activeAlerts
        val history = msg.alert_history?.map { it.toDomain() } ?: _securityStatus.value.alertHistory
        val previous = _securityStatus.value
        _securityStatus.value = SecurityStatus(
            mode = mode,
            isSynced = true,
            activeAlerts = alerts,
            alertHistory = history,
            armHomeSensorIds = msg.arm_home_sensor_ids ?: previous.armHomeSensorIds,
            armAwaySensorIds = msg.arm_away_sensor_ids ?: previous.armAwaySensorIds,
            lastUpdatedBy = msg.updated_by ?: previous.lastUpdatedBy,
            lastUpdatedAt = msg.updated_at ?: System.currentTimeMillis(),
        )
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (msg.error != null) {
            _operationBannerMessage.value = msg.error
        }
        notifyNewSecurityAlerts(mode, alerts, isFa)
        recordLocalEvent(
            type = EventType.SECURITY_ALERT,
            title = if (isFa) "بروزرسانی امنیت: ${mode.key}" else "Security: ${mode.key}",
            details = msg.error ?: (msg.updated_by ?: "Server"),
            actor = msg.updated_by,
        )
    }

    private suspend fun handleSensorUpdate(msg: WsIncomingEnvelope) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        msg.sensors?.let { list ->
            _sensors.value = list.map { it.toDomain() }
        }
        msg.sensor?.let { single ->
            val domain = single.toDomain()
            _sensors.update { current ->
                val filtered = current.filterNot { it.id == domain.id }
                (filtered + domain).sortedBy { it.name }
            }
            if (domain.isAlert && preferences.value.notificationPrefs.sensorAlerts) {
                notifier.notifyAlert(
                    id = 5000 + domain.id.hashCode(),
                    title = if (isFa) "هشدار سنسور: ${domain.name}" else "Sensor Alert: ${domain.name}",
                    message = "${domain.location} • ${domain.currentValue ?: "?"} ${domain.unit}",
                    isCritical = true,
                )
            }
        }
    }

    private fun applyPowerDto(dto: com.example.data.remote.WsPowerDto) {
        _powerTelemetry.value = PowerTelemetry(
            gridOnline = dto.grid_online,
            upsSupported = dto.ups_supported,
            upsOnBattery = dto.ups_on_battery,
            upsBatteryPercent = dto.ups_battery_percent,
            upsLoadPercent = dto.ups_load_percent,
            voltage = dto.voltage,
            lastUpdatedAt = dto.updated_at ?: System.currentTimeMillis(),
        )
    }

    private fun handleUsersList(msg: WsIncomingEnvelope) {
        msg.users?.let { list ->
            _users.value = list.map { it.toDomain() }
        }
        msg.error?.let { _operationBannerMessage.value = it }
    }

    private suspend fun handleLogsList(msg: WsIncomingEnvelope) {
        val logs = msg.logs ?: return
        eventLogDao.insertAll(
            logs.map { dto ->
                EventLogEntity(
                    id = dto.id,
                    timestamp = dto.timestamp,
                    typeKey = dto.event_type,
                    title = dto.title,
                    details = dto.details,
                    actor = dto.actor,
                    channel = dto.channel,
                )
            }
        )
        eventLogDao.pruneOld(500)
    }

    suspend fun updateRelayMetadata(channel: Int, customName: String, icon: RelayIconType) {
        relayMetadataDao.upsert(
            RelayMetadataEntity(
                channel = channel,
                customName = customName.trim().ifEmpty { defaultRelayName(channel) },
                iconKey = icon.key,
            )
        )
    }

    fun updateActiveRelayCount(count: Int) {
        val safeCount = count.coerceIn(1, 16)
        // Built-in example scenes are templates, not persisted user configurations.
        // They must not block an administrator from reducing the active key count.
        val hasLocalSceneReferences = scenes.value.any { scene ->
            !scene.isBuiltIn && scene.relayTargets.keys.any { channel -> channel > safeCount }
        }
        val hasLocalScheduleReferences = relaySchedules.value.any { it.channel > safeCount }
        if (hasLocalSceneReferences || hasLocalScheduleReferences) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "ابتدا کلیدهای بالاتر از تعداد انتخابی را از سناریوها و زمان‌بندی‌ها حذف یا اصلاح کنید."
            else "First remove or edit scene and schedule references to keys above the selected count."
            return
        }
        if (_authSession.value.role != UserRole.ADMIN || _authSession.value.isOfflinePreview) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "فقط مدیر سیستم می‌تواند تعداد کلیدها را تغییر دهد."
            else "Only the administrator can change the active key count."
            return
        }
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED ||
            !wsClient.updateActiveRelayCount(safeCount)
        ) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "برای تغییر تعداد کلیدها باید به سرور متصل باشید."
            else "Connect to the server to change the active key count."
        }
    }

    fun clearEventHistory() {
        if (_authSession.value.role != UserRole.ADMIN || _authSession.value.isOfflinePreview) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "فقط مدیر سیستم می‌تواند تاریخچه را پاک کند."
            else "Only the administrator can clear event history."
            return
        }
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED || !wsClient.clearEventLogs()) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "ارتباط با سرور برقرار نیست؛ تاریخچه پاک نشد."
            else "Server is disconnected; history was not cleared."
        }
    }

    fun refreshRelaySchedules() {
        if (!_authSession.value.isOfflinePreview && wsClient.connectionStatus.value == ConnectionStatus.CONNECTED) {
            wsClient.requestRelaySchedules()
        }
    }

    fun saveRelaySchedule(schedule: RelaySchedule) {
        if (_authSession.value.isOfflinePreview || wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "برای ذخیره زمان‌بندی باید به سرور متصل باشید."
            else "Connect to the server to save schedules."
            return
        }
        val sent = wsClient.upsertRelaySchedule(
            commandId = UUID.randomUUID().toString(),
            scheduleId = schedule.scheduleId,
            channel = schedule.channel,
            turnOn = schedule.turnOn,
            time = schedule.time,
            days = schedule.days,
            enabled = schedule.enabled,
            timezoneId = schedule.timezoneId,
        )
        if (!sent) _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
            "ارسال زمان‌بندی به سرور ناموفق بود." else "Failed to send schedule to server."
    }

    fun deleteRelaySchedule(scheduleId: String) {
        if (_authSession.value.isOfflinePreview || wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "برای حذف زمان‌بندی باید به سرور متصل باشید."
            else "Connect to the server to delete schedules."
            return
        }
        wsClient.deleteRelaySchedule(UUID.randomUUID().toString(), scheduleId)
    }

    suspend fun saveScene(scene: SmartScene) {
        val entity = createSceneEntity(
            id = scene.id,
            name = scene.name.trim(),
            iconKey = scene.iconKey,
            targets = scene.relayTargets,
            isBuiltIn = scene.isBuiltIn,
            updatedAt = System.currentTimeMillis(),
            commandDelaysSeconds = scene.commandDelaysSeconds,
            schedule = scene.schedule,
        )
        val commandId = UUID.randomUUID().toString()
        val acknowledgement = CompletableDeferred<WsIncomingEnvelope>()
        pendingSceneUpsertCommands[commandId] = acknowledgement
        val sentToServer = wsClient.sendSceneUpsert(
            commandId = commandId,
            sceneId = entity.id,
            name = entity.name,
            iconKey = entity.iconKey,
            targets = scene.relayTargets,
            commandDelaysSeconds = scene.commandDelaysSeconds,
            schedule = scene.schedule,
        )
        if (!sentToServer) {
            pendingSceneUpsertCommands.remove(commandId)
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "اتصال به سرور برقرار نیست؛ سناریو و زمان‌بندی آن ذخیره نشد."
            else "The server is disconnected; the scene and its schedule were not saved."
            return
        }
        val ack = withTimeoutOrNull(8_000L) { acknowledgement.await() }
        pendingSceneUpsertCommands.remove(commandId)
        if (ack?.success != true) {
            _operationBannerMessage.value = ack?.error ?: if (preferences.value.language == AppLanguage.PERSIAN)
                "تأیید ذخیره سناریو از سرور دریافت نشد؛ تغییرات محلی ثبت نشد."
            else "The server did not confirm the scene update; local changes were not saved."
            return
        }
        sceneDao.upsert(entity)
    }

    suspend fun deleteScene(sceneId: String) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (_authSession.value.isOfflinePreview || wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            _operationBannerMessage.value = if (isFa)
                "برای حذف سناریو باید به سرور متصل باشید."
            else "Connect to the server to delete scenes."
            return
        }

        val commandId = UUID.randomUUID().toString()
        val acknowledgement = CompletableDeferred<WsIncomingEnvelope>()
        pendingSceneDeleteCommands[commandId] = acknowledgement
        if (!wsClient.sendSceneDelete(commandId, sceneId)) {
            pendingSceneDeleteCommands.remove(commandId)
            _operationBannerMessage.value = if (isFa) "ارسال درخواست حذف سناریو ناموفق بود."
                else "Failed to send scene deletion request."
            return
        }

        val response = try {
            withTimeoutOrNull(5_000L) { acknowledgement.await() }
        } finally {
            pendingSceneDeleteCommands.remove(commandId)
        }

        if (response?.success == true) {
            sceneDao.deleteById(sceneId)
            _operationBannerMessage.value = if (isFa) "سناریو با موفقیت حذف شد."
                else "Scene deleted successfully."
        } else {
            _operationBannerMessage.value = response?.error ?: if (isFa)
                "سرور حذف سناریو را تأیید نکرد؛ فهرست محلی تغییر نکرد."
            else "The server did not confirm deletion; the local scene list was not changed."
        }
    }

    fun executeScene(scene: SmartScene) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (_sceneProgress.value?.isRunning == true) {
            _operationBannerMessage.value = if (isFa) "یک سناریوی دیگر در حال اجراست؛ ابتدا نتیجه آن را دریافت کنید." else "Another scene is already running; wait for its result first."
            return
        }
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            val err = if (isFa) {
                "اجرای سناریو نیازمند اتصال به سرور است."
            } else {
                "Scene execution requires an active server connection."
            }
            _sceneProgress.value = SceneExecutionProgress(
                sceneId = scene.id,
                sceneName = scene.name,
                isRunning = false,
                totalCount = scene.relayTargets.size,
                completedCount = 0,
                failedChannels = scene.relayTargets.keys.toList(),
                statusMessage = err,
            )
            _operationBannerMessage.value = err
            return
        }

        val activeTargets = scene.relayTargets.filterKeys { it in 1..preferences.value.activeRelayCount }
        val activeDelays = scene.commandDelaysSeconds.filterKeys { it in activeTargets.keys }
        if (activeTargets.isEmpty()) {
            _operationBannerMessage.value = if (preferences.value.language == AppLanguage.PERSIAN)
                "این سناریو هیچ کلید فعالی برای اجرا ندارد."
            else "This scene has no active keys to execute."
            return
        }
        _sceneProgress.value = SceneExecutionProgress(
            sceneId = scene.id,
            sceneName = scene.name,
            isRunning = true,
            totalCount = activeTargets.size,
            completedCount = 0,
        )
        val sent = wsClient.sendSceneExecute(
            commandId = "scene_${UUID.randomUUID()}",
            sceneId = scene.id,
            sceneName = scene.name,
            targets = activeTargets,
            commandDelaysSeconds = activeDelays,
        )
        if (!sent) {
            _sceneProgress.value = SceneExecutionProgress(
                sceneId = scene.id,
                sceneName = scene.name,
                isRunning = false,
                totalCount = activeTargets.size,
                completedCount = 0,
                failedChannels = activeTargets.keys.toList(),
                statusMessage = if (isFa) "ارسال فرمان سناریو ناموفق بود؛ هیچ تأییدی از سرور دریافت نشد." else "Scene command could not be sent; no server confirmation was received.",
            )
            _operationBannerMessage.value = _sceneProgress.value?.statusMessage
            return
        }

        val maxDelaySeconds = activeDelays.values.maxOrNull() ?: 0
        val timeoutMs = maxDelaySeconds * 1_000L + activeTargets.size * 5_000L + 30_000L
        pendingSceneExecutionTimeout?.cancel()
        pendingSceneExecutionTimeout = scope.launch {
            delay(timeoutMs)
            val current = _sceneProgress.value
            if (current?.sceneId == scene.id && current.isRunning) {
                val timeoutMessage = if (isFa)
                    "برای پایان سناریو در مهلت مورد انتظار، تأیید سرور دریافت نشد."
                else "No server completion confirmation was received within the expected time."
                _sceneProgress.value = current.copy(isRunning = false, statusMessage = timeoutMessage)
                _operationBannerMessage.value = timeoutMessage
            }
        }
    }

    fun clearSceneProgress() {
        pendingSceneExecutionTimeout?.cancel()
        pendingSceneExecutionTimeout = null
        _sceneProgress.value = null
    }

    fun sendSecurityAction(action: String, sensorIds: List<String>? = null) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (_authSession.value.role != UserRole.ADMIN && !_authSession.value.canManageSecurity) {
            _operationBannerMessage.value = if (isFa) "برای تغییر تنظیمات امنیتی دسترسی مدیر لازم است." else "Administrator permission is required to change security settings."
            return
        }
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            _operationBannerMessage.value = if (isFa) {
                "ارتباط با سرور برقرار نیست؛ تغییر وضعیت امنیتی تایید نشد."
            } else {
                "Server disconnected; security command not confirmed."
            }
            return
        }
        val sent = wsClient.sendSecurityCommand(UUID.randomUUID().toString(), action, sensorIds)
        if (!sent) {
            _operationBannerMessage.value = if (isFa) "ارسال فرمان امنیتی به سرور ناموفق بود." else "Failed to send the security command to the server."
        }
    }

    fun refreshUsers() {
        wsClient.sendUserCommand(UUID.randomUUID().toString(), action = "LIST")
    }

    fun createUser(username: String, displayName: String, role: UserRole, password: String) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            _operationBannerMessage.value = if (isFa) "سرور متصل نیست." else "Server not connected."
            return
        }
        scope.launch(Dispatchers.Default) {
            val salt = Pbkdf2Helper.generateSaltBase64()
            val hash = Pbkdf2Helper.deriveHashHex(
                password,
                android.util.Base64.decode(salt, android.util.Base64.DEFAULT),
            )
            wsClient.sendUserCommand(
                commandId = UUID.randomUUID().toString(),
                action = "CREATE",
                username = username.trim(),
                displayName = displayName.trim(),
                role = role.key,
                passwordHash = hash,
                salt = salt,
                isActive = true,
            )
        }
    }

    fun updateUser(userId: String, displayName: String, role: UserRole, isActive: Boolean, newPassword: String = "") {
        scope.launch(Dispatchers.Default) {
            val salt = newPassword.takeIf { it.isNotBlank() }?.let { Pbkdf2Helper.generateSaltBase64() }
            val hash = if (salt != null) {
                Pbkdf2Helper.deriveHashHex(
                    newPassword,
                    android.util.Base64.decode(salt, android.util.Base64.DEFAULT),
                )
            } else null
            wsClient.sendUserCommand(
                commandId = UUID.randomUUID().toString(),
                action = "UPDATE",
                userId = userId,
                displayName = displayName.trim(),
                role = role.key,
                isActive = isActive,
                passwordHash = hash,
                salt = salt,
            )
        }
    }

    suspend fun changeOwnPassword(currentPassword: String, newPassword: String): Boolean {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        val username = _authSession.value.username
        if (_authSession.value.isOfflinePreview || !_authSession.value.isLoggedIn) {
            _operationBannerMessage.value = if (isFa) "تغییر رمز در حالت پیش‌نمایش امکان‌پذیر نیست." else "Password change is unavailable in preview mode."
            return false
        }
        if (wsClient.connectionStatus.value != ConnectionStatus.CONNECTED) {
            _operationBannerMessage.value = if (isFa) "سرور متصل نیست." else "Server not connected."
            return false
        }
        if (currentPassword.isBlank() || newPassword.length < 8) {
            _operationBannerMessage.value = if (isFa) "رمز جدید باید حداقل ۸ نویسه داشته باشد." else "New password must be at least 8 characters."
            return false
        }

        val challengeDeferred = CompletableDeferred<WsIncomingEnvelope>()
        pendingAuthChallenge = challengeDeferred
        wsClient.sendAuthChallengeRequest(username)
        val challenge = withTimeoutOrNull(8_000L) { challengeDeferred.await() }
        pendingAuthChallenge = null
        if (challenge == null || challenge.salt.isNullOrBlank() || challenge.nonce.isNullOrBlank()) {
            _operationBannerMessage.value = challenge?.error ?: if (isFa) "دریافت اطلاعات تأیید رمز فعلی ناموفق بود." else "Could not obtain current-password challenge."
            return false
        }

        val proof = withContext(Dispatchers.Default) {
            Pbkdf2Helper.deriveChallengeProof(
                currentPassword,
                challenge.salt!!,
                challenge.nonce!!,
                challenge.iterations ?: Pbkdf2Helper.LEGACY_ITERATIONS,
            )
        }
        val newSalt = Pbkdf2Helper.generateSaltBase64()
        val newHash = withContext(Dispatchers.Default) {
            Pbkdf2Helper.deriveHashHex(
                newPassword,
                android.util.Base64.decode(newSalt, android.util.Base64.DEFAULT),
            )
        }
        val requestId = UUID.randomUUID().toString()
        val resultDeferred = CompletableDeferred<WsIncomingEnvelope>()
        pendingPasswordChangeResult = resultDeferred
        if (!wsClient.sendPasswordChange(requestId, username, proof, challenge.nonce!!, newHash, newSalt)) {
            pendingPasswordChangeResult = null
            _operationBannerMessage.value = if (isFa) "ارسال درخواست تغییر رمز ناموفق بود." else "Could not send password change request."
            return false
        }
        val result = withTimeoutOrNull(8_000L) { resultDeferred.await() }
        pendingPasswordChangeResult = null
        if (result == null) {
            _operationBannerMessage.value = if (isFa) "پاسخ سرور برای تغییر رمز دریافت نشد." else "No response received for password change."
        }
        return result?.success == true
    }

    fun deleteUser(userId: String) {
        wsClient.sendUserCommand(
            commandId = UUID.randomUUID().toString(),
            action = "DELETE",
            userId = userId,
        )
    }

    fun requestFullRefresh() {
        wsClient.sendStatusRequest()
    }

    fun clearBannerMessage() {
        _operationBannerMessage.value = null
    }

    fun connectToServerOnStartup(config: ServerConfig) {
        if (_authSession.value.isOfflinePreview) return
        val status = wsClient.connectionStatus.value
        if (lastRequestedServerConfig == config &&
            status in setOf(ConnectionStatus.CONNECTING, ConnectionStatus.CONNECTED, ConnectionStatus.RECONNECTING)
        ) return
        lastRequestedServerConfig = config
        wsClient.connect(config, autoReconnect = true)
    }

    suspend fun updateServerConfig(config: ServerConfig, reconnectNow: Boolean) {
        val isFa = preferences.value.language == AppLanguage.PERSIAN
        if (!BuildConfig.DEBUG && !config.useWss) {
            _operationBannerMessage.value = if (isFa)
                "نسخه انتشار فقط از اتصال امن WSS پشتیبانی می‌کند. ابتدا WSS را فعال کنید."
            else "Release builds require secure WSS. Enable WSS before saving this connection."
            return
        }
        if (config.host.isBlank() || config.port !in 1..65535 || !config.path.startsWith("/")) {
            _operationBannerMessage.value = if (isFa) "نشانی سرور، پورت یا مسیر WebSocket معتبر نیست."
                else "The server host, port, or WebSocket path is invalid."
            return
        }
        lastRequestedServerConfig = config
        settingsDataStore.updateServerConfig(config)
        if (reconnectNow) {
            wsClient.connect(config, autoReconnect = true)
        }
        _operationBannerMessage.value = if (isFa) "تنظیمات اتصال ذخیره شد؛ وضعیت اتصال را بررسی کنید."
            else "Connection settings saved; verify the connection status."
    }

    suspend fun updateLanguage(language: AppLanguage) {
        settingsDataStore.updateLanguage(language)
    }

    suspend fun updateDarkTheme(darkTheme: Boolean) {
        settingsDataStore.updateDarkTheme(darkTheme)
    }

    suspend fun updateNotificationPrefs(prefs: NotificationPrefs) {
        settingsDataStore.updateNotificationPrefs(prefs)
    }

    private suspend fun recordLocalEvent(
        type: EventType,
        title: String,
        details: String,
        actor: String? = null,
        channel: Int? = null,
    ) {
        eventLogDao.insert(
            EventLogEntity(
                id = UUID.randomUUID().toString(),
                timestamp = System.currentTimeMillis(),
                typeKey = type.key,
                title = title,
                details = details,
                actor = actor,
                channel = channel,
            )
        )
        eventLogDao.pruneOld(500)
    }

    private fun com.example.data.remote.WsSensorDto.toDomain() = SensorDevice(
        id = id,
        name = name,
        category = SensorCategory.fromKey(category),
        location = location,
        currentValue = value,
        unit = unit,
        isOnline = online,
        isAlert = alert,
        lastUpdatedAt = updated_at,
    )

    private fun com.example.data.remote.WsAlertDto.toDomain() = SecurityAlert(
        id = id,
        title = title,
        source = source,
        severity = severity,
        timestamp = timestamp,
        acknowledged = acknowledged,
        acknowledgedBy = acknowledged_by,
    )

    private fun com.example.data.remote.WsUserDto.toDomain() = UserAccount(
        id = id,
        username = username,
        displayName = display_name,
        role = UserRole.fromKey(role),
        canControlRelays = can_control_relays,
        canExecuteScenes = can_execute_scenes,
        canManageSecurity = can_manage_security,
        canManageUsers = can_manage_users,
        isActive = is_active,
        lastLoginAt = last_login_at,
    )

    companion object {
        fun defaultRelayName(channel: Int): String = when (channel) {
            1 -> "روشنایی سالن اصلی"
            2 -> "لوستر پذیرایی"
            3 -> "روشنایی آشپزخانه"
            4 -> "اتاق خواب مستر"
            5 -> "اتاق خواب کودک"
            6 -> "نورپردازی مخفی"
            7 -> "سیستم تهویه مطبوع"
            8 -> "پکیج و گرمایش"
            9 -> "پریز هوشمند تلویزیون"
            10 -> "پرده برقی پذیرایی"
            11 -> "نور حیاط و محوطه"
            12 -> "نمای ساختمان"
            13 -> "پمپ آب خانگی"
            14 -> "چراغ راهرو"
            15 -> "پارکینگ و جک برقی"
            16 -> "قفل هوشمند ورودی"
            else -> "کلید $channel"
        }

        fun defaultRelayIcon(channel: Int): RelayIconType = when (channel) {
            1, 6, 14 -> RelayIconType.LIGHT
            2 -> RelayIconType.CHANDELIER
            3, 12 -> RelayIconType.SPOTLIGHT
            4, 5 -> RelayIconType.LIGHT
            7 -> RelayIconType.AIR_CONDITIONER
            8 -> RelayIconType.HEATER
            9 -> RelayIconType.TV
            10 -> RelayIconType.CURTAIN
            11 -> RelayIconType.GARDEN
            13 -> RelayIconType.PUMP
            15 -> RelayIconType.OUTLET
            16 -> RelayIconType.LOCK
            else -> RelayIconType.LIGHT
        }
    }
}
