package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.DoorFront
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SmokeFree
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDamage
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.SensorCategory
import com.example.domain.model.SensorDevice
import com.example.ui.components.GlassmorphicCard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun SensorsScreen(
    sensors: List<SensorDevice>,
    languageCode: String,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sensors_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sensors.isEmpty()) {
            item {
                GlassmorphicCard(accentGlow = smartColors.warning) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = smartColors.warning,
                            modifier = Modifier.size(32.dp),
                        )
                        Column {
                            Text(
                                text = strings.sensorOfflineWarning,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = smartColors.warning,
                            )
                            Text(
                                text = strings.noSensorsMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = smartColors.textSecondary,
                            )
                        }
                    }
                }
            }
        } else {
            items(sensors, key = { it.id }) { sensor ->
                val icon = when (sensor.category) {
                    SensorCategory.DOOR -> Icons.Rounded.DoorFront
                    SensorCategory.WINDOW -> Icons.Rounded.Window
                    SensorCategory.TEMPERATURE -> Icons.Rounded.DeviceThermostat
                    SensorCategory.HUMIDITY -> Icons.Rounded.WaterDrop
                    SensorCategory.WATER_LEAK -> Icons.Rounded.WaterDamage
                    SensorCategory.SMOKE -> Icons.Rounded.SmokeFree
                    SensorCategory.FIRE -> Icons.Rounded.LocalFireDepartment
                    SensorCategory.OTHER -> Icons.Rounded.Sensors
                }
                // Missing or offline sensor data MUST NEVER be interpreted as safe/normal
                val isMissingOrOffline = !sensor.isOnline || sensor.currentValue == null
                val statusColor = when {
                    sensor.isAlert -> smartColors.error
                    isMissingOrOffline -> smartColors.warning
                    else -> smartColors.onState
                }
                val statusLabel = when {
                    sensor.isAlert -> strings.sensorAlertState
                    isMissingOrOffline -> strings.sensorOfflineWarning
                    else -> strings.sensorNormalState
                }

                GlassmorphicCard(accentGlow = statusColor) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(28.dp),
                            )
                            Column {
                                Text(
                                    text = sensor.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = smartColors.textPrimary,
                                )
                                Text(
                                    text = "${strings.sensorLocation}: ${sensor.location}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = smartColors.textSecondary,
                                )
                            }
                        }

                        Surface(
                            color = statusColor.copy(alpha = 0.16f),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (sensor.currentValue != null && sensor.isOnline) {
                                "${sensor.currentValue} ${sensor.unit}".trim()
                            } else {
                                strings.sensorValueUnknown
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isMissingOrOffline) smartColors.warning else smartColors.textPrimary,
                        )
                        Text(
                            text = PersianCalendarUtil.formatTimeOnly(sensor.lastUpdatedAt, languageCode),
                            style = MaterialTheme.typography.labelSmall,
                            color = smartColors.textMuted,
                        )
                    }
                }
            }
        }
    }
}
