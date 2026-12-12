package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.SecurityAlert
import com.example.domain.model.SecurityArmMode
import com.example.domain.model.SecurityStatus
import com.example.domain.model.SensorDevice
import com.example.domain.model.UserRole
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.OfflinePreviewBanner
import com.example.ui.components.Physical3DActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun SecurityScreen(
    authSession: AuthSession,
    securityStatus: SecurityStatus,
    sensors: List<SensorDevice>,
    languageCode: String,
    onSecurityAction: (String, List<String>?) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    val isAdmin = authSession.role == UserRole.ADMIN || authSession.canManageSecurity
    val defaultSecuritySensors = sensors
        .filter { it.category.key in setOf("door", "window", "water_leak", "smoke", "fire") }
        .map { it.id }
        .toSet()
    var homeSensorIds by remember(sensors, securityStatus.armHomeSensorIds) {
        mutableStateOf(securityStatus.armHomeSensorIds.toSet().ifEmpty { defaultSecuritySensors })
    }
    var awaySensorIds by remember(sensors, securityStatus.armAwaySensorIds) {
        mutableStateOf(securityStatus.armAwaySensorIds.toSet().ifEmpty { defaultSecuritySensors })
    }
    val modeLabel = when {
        !securityStatus.isSynced -> strings.stateUnknown
        securityStatus.mode == SecurityArmMode.ARMED_HOME -> strings.modeArmedHome
        securityStatus.mode == SecurityArmMode.ARMED_AWAY -> strings.modeArmedAway
        securityStatus.mode == SecurityArmMode.ALARM_TRIGGERED -> strings.modeAlarmTriggered
        else -> strings.modeDisarmed
    }
    val modeColor = when {
        !securityStatus.isSynced -> smartColors.offState
        securityStatus.mode == SecurityArmMode.ALARM_TRIGGERED -> smartColors.error
        securityStatus.mode == SecurityArmMode.DISARMED -> smartColors.primaryAccent
        else -> smartColors.onState
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("security_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (authSession.isOfflinePreview) {
            item { OfflinePreviewBanner() }
        }

        item {
            Text(
                text = strings.securityTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = smartColors.textPrimary,
            )
        }

        // Security Status Hero Card
        item {
            GlassmorphicCard(cornerRadius = 24.dp, accentGlow = modeColor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = if (securityStatus.mode == SecurityArmMode.ALARM_TRIGGERED) {
                            Icons.Rounded.Warning
                        } else {
                            Icons.Rounded.Shield
                        },
                        contentDescription = null,
                        tint = modeColor,
                        modifier = Modifier.size(44.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.securityStatusTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = smartColors.textSecondary,
                        )
                        Text(
                            text = modeLabel,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = modeColor,
                        )
                        Text(
                            text = if (securityStatus.isSynced) {
                                "${strings.lastUpdate}: ${PersianCalendarUtil.formatTimeOnly(securityStatus.lastUpdatedAt, languageCode)}"
                            } else {
                                strings.notSyncedLabel
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = smartColors.textMuted,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Physical3DActionButton(
                        text = strings.armHome,
                        icon = Icons.Rounded.Lock,
                        accentColor = smartColors.primaryAccent,
                        enabled = isAdmin,
                        onClick = { onSecurityAction("ARM_HOME", homeSensorIds.toList()) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("security_arm_home"),
                    )
                    Physical3DActionButton(
                        text = strings.armAway,
                        icon = Icons.Rounded.Lock,
                        accentColor = smartColors.primaryAccent,
                        enabled = isAdmin,
                        onClick = { onSecurityAction("ARM_AWAY", awaySensorIds.toList()) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("security_arm_away"),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Physical3DActionButton(
                        text = strings.disarmSystem,
                        icon = Icons.Rounded.LockOpen,
                        accentColor = smartColors.primaryAccent,
                        enabled = isAdmin,
                        onClick = { onSecurityAction("DISARM", null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("security_disarm"),
                    )
                    Physical3DActionButton(
                        text = strings.acknowledgeAlarm,
                        icon = Icons.Rounded.CheckCircle,
                        accentColor = smartColors.primaryAccent,
                        enabled = isAdmin,
                        onClick = { onSecurityAction("ACK_ALARM", null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("security_ack_alarm"),
                    )
                }

                if (!isAdmin) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = strings.adminRequiredNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.warning,
                    )
                }
            }
        }

        if (isAdmin) {
            item {
                GlassmorphicCard {
                    Text("حسگرهای فعال در حالت حضور در منزل", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = smartColors.textPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    if (sensors.isEmpty()) {
                        Text(strings.noSensorsMessage, color = smartColors.textSecondary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        sensors.forEach { sensor ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Checkbox(
                                    checked = sensor.id in homeSensorIds,
                                    onCheckedChange = { checked ->
                                        homeSensorIds = if (checked) homeSensorIds + sensor.id else homeSensorIds - sensor.id
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sensor.name, color = smartColors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                    if (!sensor.isOnline) Text(strings.sensorOfflineWarning, color = smartColors.textMuted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("حسگرهای فعال در حالت خروج از منزل", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = smartColors.textPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    sensors.forEach { sensor ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(
                                checked = sensor.id in awaySensorIds,
                                onCheckedChange = { checked ->
                                    awaySensorIds = if (checked) awaySensorIds + sensor.id else awaySensorIds - sensor.id
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sensor.name, color = smartColors.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                if (!sensor.isOnline) Text(strings.sensorOfflineWarning, color = smartColors.textMuted, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "انتخاب‌ها هنگام فشردن دکمه مسلح‌سازی روی سرور ذخیره می‌شوند. تا زمان راه‌اندازی درایور فیزیکی سنسورها، این تنظیم به‌تنهایی تشخیص واقعی هشدار را فعال نمی‌کند.",
                        color = smartColors.warning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // Sensor summary inside Security
        item {
            val alertSensors = sensors.count { it.isAlert }
            val offlineSensors = sensors.count { !it.isOnline }
            GlassmorphicCard {
                Text(
                    text = strings.sensorsOverview,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (sensors.isEmpty()) {
                        strings.noSensorsMessage
                    } else {
                        "${strings.sensorAlertState}: $alertSensors • ${strings.sensorOfflineWarning}: $offlineSensors"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (alertSensors > 0) smartColors.error else smartColors.textSecondary,
                )
            }
        }

        item {
            Text(
                text = strings.activeAlertsList,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = smartColors.textPrimary,
            )
        }

        if (securityStatus.activeAlerts.isEmpty()) {
            item {
                GlassmorphicCard {
                    Text(
                        text = strings.noActiveAlerts,
                        style = MaterialTheme.typography.bodyMedium,
                        color = smartColors.textSecondary,
                    )
                }
            }
        } else {
            items(securityStatus.activeAlerts, key = { it.id }) { alert ->
                AlertRowCard(alert = alert, languageCode = languageCode, isActive = true)
            }
        }

        if (securityStatus.alertHistory.isNotEmpty()) {
            item {
                Text(
                    text = strings.alertHistoryList,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
            }
            items(securityStatus.alertHistory, key = { it.id }) { alert ->
                AlertRowCard(alert = alert, languageCode = languageCode, isActive = false)
            }
        }
    }
}

@Composable
private fun AlertRowCard(
    alert: SecurityAlert,
    languageCode: String,
    isActive: Boolean,
) {
    val smartColors = LocalSmartHomeColors.current
    GlassmorphicCard(accentGlow = if (isActive) smartColors.error else null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = if (isActive) smartColors.error else smartColors.textMuted,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = smartColors.textPrimary,
                )
                Text(
                    text = "${alert.source} • ${PersianCalendarUtil.formatDateTime(alert.timestamp, languageCode)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = smartColors.textSecondary,
                )
            }
        }
    }
}
