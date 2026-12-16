package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.ToggleOn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.HardwareStatus
import com.example.domain.model.PowerTelemetry
import com.example.domain.model.RelayChannel
import com.example.domain.model.SecurityArmMode
import com.example.domain.model.SecurityStatus
import com.example.domain.model.SensorDevice
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.OfflinePreviewBanner
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    authSession: AuthSession,
    buildingName: String,
    languageCode: String,
    connectionStatus: ConnectionStatus,
    relays: List<RelayChannel>,
    securityStatus: SecurityStatus,
    sensors: List<SensorDevice>,
    powerTelemetry: PowerTelemetry,
    onRefresh: () -> Unit,
    onLogout: () -> Unit,
    onNavigateToRelays: () -> Unit,
    onNavigateToScenes: () -> Unit,
    onNavigateToSecurity: () -> Unit,
    onNavigateToSensors: () -> Unit,
    onNavigateToLogs: () -> Unit,
    onNavigateToUsers: () -> Unit,
    hardwareStatus: HardwareStatus = HardwareStatus(),
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var currentTimeMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            currentTimeMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val activeRelayCount = relays.count { it.confirmedState == true }
    val inactiveRelayCount = relays.count { it.confirmedState == false }
    val unconfirmedCount = relays.count { it.confirmedState == null }
    val sensorAlertCount = sensors.count { it.isAlert }
    val offlineSensorCount = sensors.count { !it.isOnline }
    val totalAlerts = securityStatus.activeAlerts.size + sensorAlertCount

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (authSession.isOfflinePreview) {
            item { OfflinePreviewBanner() }
        }

        val hardwareWarning = when {
            hardwareStatus.isSimulation == true ->
                if (languageCode == "fa") "حالت شبیه‌سازی فعال است؛ فرمان‌ها به رله‌های فیزیکی ارسال نمی‌شوند."
                else "Simulation mode is active; commands are not being sent to physical relays."
            hardwareStatus.mode.equals("hardware", ignoreCase = true) && hardwareStatus.gpioAvailable == false ->
                if (languageCode == "fa") "حالت سخت‌افزار فعال است، اما دسترسی GPIO در دسترس نیست."
                else "Hardware mode is active, but GPIO access is unavailable."
            else -> null
        }
        if (hardwareWarning != null) {
            item {
                GlassmorphicCard(cornerRadius = 18.dp, accentGlow = smartColors.warning) {
                    Text(
                        text = hardwareWarning,
                        color = smartColors.warning,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Hero Greeting & Clock Header
        item {
            GlassmorphicCard(
                cornerRadius = 24.dp,
                accentGlow = smartColors.primaryAccent,
            ) {
                // Row 1: status on one side, actions on the other, so they never squeeze the texts.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ConnectionStatusPill(status = connectionStatus)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.reconnectServer,
                                tint = smartColors.primaryAccent,
                            )
                        }
                        IconButton(
                            onClick = onLogout,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("dashboard_disconnect"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Logout,
                                contentDescription = strings.logoutButton,
                                tint = smartColors.error,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Rows 2-4 use the whole card width, one line each.
                Text(
                    text = buildingName,
                    style = MaterialTheme.typography.labelMedium,
                    color = smartColors.primaryAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${strings.welcomeBack} ${authSession.displayName}",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = PersianCalendarUtil.formatDateTime(currentTimeMillis, languageCode),
                    style = MaterialTheme.typography.bodySmall,
                    color = smartColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Primary Metrics Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DashboardStatCard(
                        title = strings.activeRelays,
                        value = if (languageCode == "fa") PersianCalendarUtil.toPersianDigits(activeRelayCount) else activeRelayCount.toString(),
                        subtitle = if (unconfirmedCount > 0) "${strings.unconfirmedRelays}: $unconfirmedCount" else "کلیدهای مستقل",
                        icon = Icons.Rounded.ToggleOn,
                        accent = smartColors.onState,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToRelays,
                    )
                    DashboardStatCard(
                        title = strings.inactiveRelays,
                        value = if (languageCode == "fa") PersianCalendarUtil.toPersianDigits(inactiveRelayCount) else inactiveRelayCount.toString(),
                        subtitle = strings.stateOff,
                        icon = Icons.Rounded.PowerSettingsNew,
                        accent = smartColors.offState,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToRelays,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val securityLabel = when {
                        !securityStatus.isSynced -> strings.stateUnknown
                        securityStatus.mode == SecurityArmMode.ARMED_HOME -> strings.modeArmedHome
                        securityStatus.mode == SecurityArmMode.ARMED_AWAY -> strings.modeArmedAway
                        securityStatus.mode == SecurityArmMode.ALARM_TRIGGERED -> strings.modeAlarmTriggered
                        else -> strings.modeDisarmed
                    }
                    val secAccent = when {
                        !securityStatus.isSynced -> smartColors.offState
                        securityStatus.mode == SecurityArmMode.ALARM_TRIGGERED -> smartColors.error
                        securityStatus.mode == SecurityArmMode.DISARMED -> smartColors.primaryAccent
                        else -> smartColors.onState
                    }
                    DashboardStatCard(
                        title = strings.securityStatusTitle,
                        value = securityLabel,
                        subtitle = if (securityStatus.isSynced) strings.syncedLabel else strings.notSyncedLabel,
                        icon = Icons.Rounded.Security,
                        accent = secAccent,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToSecurity,
                    )

                    DashboardStatCard(
                        title = strings.activeAlerts,
                        value = if (languageCode == "fa") PersianCalendarUtil.toPersianDigits(totalAlerts) else totalAlerts.toString(),
                        subtitle = if (offlineSensorCount > 0) "${strings.sensorOfflineWarning}: $offlineSensorCount" else strings.sensorsOverview,
                        icon = Icons.Rounded.NotificationsActive,
                        accent = if (totalAlerts > 0) smartColors.error else smartColors.warning,
                        modifier = Modifier.weight(1f),
                        onClick = onNavigateToSensors,
                    )
                }
            }
        }

        // Power & UPS Hardware Telemetry Card
        item {
            GlassmorphicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = smartColors.switchHousing,
                        modifier = Modifier.size(46.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = when (powerTelemetry.gridOnline) {
                                true -> smartColors.onState
                                false -> smartColors.error
                                null -> smartColors.offState
                            },
                            modifier = Modifier.padding(10.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.powerStatusTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = smartColors.textPrimary,
                        )
                        val gridText = when (powerTelemetry.gridOnline) {
                            true -> strings.gridOnline + (powerTelemetry.voltage?.let { " • ${it.toInt()}V" } ?: "")
                            false -> strings.gridOffline
                            null -> strings.powerUnknown
                        }
                        Text(
                            text = gridText,
                            style = MaterialTheme.typography.bodySmall,
                            color = when (powerTelemetry.gridOnline) {
                                true -> smartColors.onState
                                false -> smartColors.error
                                null -> smartColors.textMuted
                            },
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.BatteryChargingFull,
                                contentDescription = null,
                                tint = if (powerTelemetry.upsSupported) smartColors.primaryAccent else smartColors.offState,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = strings.upsStatusTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = smartColors.textPrimary,
                            )
                        }
                        Text(
                            text = if (powerTelemetry.upsSupported && powerTelemetry.upsBatteryPercent != null) {
                                "${strings.upsBattery}: ${powerTelemetry.upsBatteryPercent}%"
                            } else {
                                strings.upsNotConfigured
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = smartColors.textSecondary,
                        )
                    }
                }
            }
        }

        if (authSession.role.key == "admin") {
        // Quick Access Hub
        item {
            Text(
                text = strings.quickActionsTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = smartColors.textPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuickActionTile(
                        title = strings.relaysTitle,
                        icon = Icons.Rounded.ToggleOn,
                        accent = smartColors.primaryAccent,
                        onClick = onNavigateToRelays,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_relays"),
                    )
                    QuickActionTile(
                        title = strings.scenesTitle,
                        icon = Icons.Rounded.AutoAwesome,
                        accent = smartColors.onState,
                        onClick = onNavigateToScenes,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_scenes"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuickActionTile(
                        title = strings.sensorsOverview,
                        icon = Icons.Rounded.Sensors,
                        accent = smartColors.warning,
                        onClick = onNavigateToSensors,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_sensors"),
                    )
                    QuickActionTile(
                        title = strings.eventLogs,
                        icon = Icons.Rounded.History,
                        accent = smartColors.primaryAccent,
                        onClick = onNavigateToLogs,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_logs"),
                    )
                }

                QuickActionTile(
                    title = strings.userManagement,
                    icon = Icons.Rounded.Group,
                    accent = smartColors.textPrimary,
                    onClick = onNavigateToUsers,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quick_users"),
                )
            }
        }
        }
    }
}

@Composable
private fun DashboardStatCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val smartColors = LocalSmartHomeColors.current
    GlassmorphicCard(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = accent.copy(alpha = 0.14f),
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.padding(9.dp),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = smartColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = smartColors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = accent.copy(alpha = 0.95f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val smartColors = LocalSmartHomeColors.current
    GlassmorphicCard(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        cornerRadius = 22.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.padding(8.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = smartColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
