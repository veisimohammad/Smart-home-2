package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.db.SmartHomeDatabase
import com.example.data.local.prefs.AppPreferencesSnapshot
import com.example.data.local.prefs.SettingsDataStore
import com.example.data.notifications.SmartHomeNotifier
import com.example.data.remote.SmartHomeWebSocketClient
import com.example.data.repository.SmartHomeRepository
import com.example.domain.model.AppLanguage
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.EventLogItem
import com.example.domain.model.HardwareStatus
import com.example.domain.model.NotificationPrefs
import com.example.domain.model.PowerTelemetry
import com.example.domain.model.RelayChannel
import com.example.domain.model.RelayIconType
import com.example.domain.model.RelaySchedule
import com.example.domain.model.SceneExecutionProgress
import com.example.domain.model.SecurityStatus
import com.example.domain.model.SensorDevice
import com.example.domain.model.ServerConfig
import com.example.domain.model.SmartScene
import com.example.domain.model.UserAccount
import com.example.domain.model.UserRole
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SmartHomeViewModel(application: Application) : AndroidViewModel(application) {

    private val repositoryDelegate = lazy {
        val db = SmartHomeDatabase.getInstance(application)
        SmartHomeRepository(
            relayMetadataDao = db.relayMetadataDao(),
            sceneDao = db.sceneDao(),
            eventLogDao = db.eventLogDao(),
            settingsDataStore = SettingsDataStore(application),
            wsClient = SmartHomeWebSocketClient(),
            notifier = SmartHomeNotifier(application),
        )
    }
    private val repository: SmartHomeRepository by repositoryDelegate

    val authSession: StateFlow<AuthSession> = repository.authSession
    val relays: StateFlow<List<RelayChannel>> = repository.relays
    val scenes: StateFlow<List<SmartScene>> = repository.scenes
    val securityStatus: StateFlow<SecurityStatus> = repository.securityStatus
    val sensors: StateFlow<List<SensorDevice>> = repository.sensors
    val powerTelemetry: StateFlow<PowerTelemetry> = repository.powerTelemetry
    val hardwareStatus: StateFlow<HardwareStatus> = repository.hardwareStatus
    val users: StateFlow<List<UserAccount>> = repository.users
    val sceneProgress: StateFlow<SceneExecutionProgress?> = repository.sceneProgress
    val relaySchedules: StateFlow<List<RelaySchedule>> = repository.relaySchedules
    val connectionStatus: StateFlow<ConnectionStatus> = repository.connectionStatus
    val lastConnectionError: StateFlow<String?> = repository.lastConnectionError
    val preferences: StateFlow<AppPreferencesSnapshot> = repository.preferences
    val operationBannerMessage: StateFlow<String?> = repository.operationBannerMessage

    val eventLogs: StateFlow<List<EventLogItem>> = repository.eventLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun connectToServerOnStartup(config: ServerConfig) {
        repository.connectToServerOnStartup(config)
    }

    fun login(username: String, password: String) {
        viewModelScope.launch {
            repository.login(username, password)
        }
    }

    fun enterOfflinePreview(username: String) {
        repository.enterOfflinePreview(username)
    }

    fun logout() {
        repository.logout()
    }

    fun toggleRelay(channel: Int) {
        repository.toggleRelay(channel)
    }

    fun setAllRelays(turnOn: Boolean) {
        repository.setAllRelays(turnOn)
    }

    fun updateRelayMetadata(channel: Int, customName: String, icon: RelayIconType) {
        viewModelScope.launch {
            repository.updateRelayMetadata(channel, customName, icon)
        }
    }

    fun updateActiveRelayCount(count: Int) {
        repository.updateActiveRelayCount(count)
    }

    fun clearEventHistory() {
        repository.clearEventHistory()
    }

    fun refreshRelaySchedules() {
        repository.refreshRelaySchedules()
    }

    fun saveRelaySchedule(schedule: RelaySchedule) {
        repository.saveRelaySchedule(schedule)
    }

    fun deleteRelaySchedule(scheduleId: String) {
        repository.deleteRelaySchedule(scheduleId)
    }

    fun saveScene(scene: SmartScene) {
        viewModelScope.launch {
            repository.saveScene(scene)
        }
    }

    fun deleteScene(sceneId: String) {
        viewModelScope.launch {
            repository.deleteScene(sceneId)
        }
    }

    fun executeScene(scene: SmartScene) {
        repository.executeScene(scene)
    }

    fun clearSceneProgress() {
        repository.clearSceneProgress()
    }

    fun sendSecurityAction(action: String, sensorIds: List<String>? = null) {
        repository.sendSecurityAction(action, sensorIds)
    }

    fun refreshUsers() {
        repository.refreshUsers()
    }

    fun createUser(username: String, displayName: String, role: UserRole, password: String) {
        repository.createUser(username, displayName, role, password)
    }

    fun updateUser(userId: String, displayName: String, role: UserRole, isActive: Boolean, newPassword: String = "") {
        repository.updateUser(userId, displayName, role, isActive, newPassword)
    }

    suspend fun changeOwnPassword(currentPassword: String, newPassword: String): Boolean =
        repository.changeOwnPassword(currentPassword, newPassword)

    fun deleteUser(userId: String) {
        repository.deleteUser(userId)
    }

    fun requestFullRefresh() {
        repository.requestFullRefresh()
    }

    fun clearBannerMessage() {
        repository.clearBannerMessage()
    }

    fun updateServerConfig(config: ServerConfig, reconnectNow: Boolean) {
        viewModelScope.launch {
            repository.updateServerConfig(config, reconnectNow)
        }
    }

    fun updateLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.updateLanguage(language)
        }
    }

    fun updateDarkTheme(darkTheme: Boolean) {
        viewModelScope.launch {
            repository.updateDarkTheme(darkTheme)
        }
    }

    fun updateNotificationPrefs(prefs: NotificationPrefs) {
        viewModelScope.launch {
            repository.updateNotificationPrefs(prefs)
        }
    }

    override fun onCleared() {
        if (repositoryDelegate.isInitialized()) repository.close()
        super.onCleared()
    }
}
