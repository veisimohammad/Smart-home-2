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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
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
import com.example.domain.model.EventLogItem
import com.example.domain.model.EventType
import com.example.ui.components.GlassmorphicCard
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors

@Composable
fun LogsScreen(
    logs: List<EventLogItem>,
    languageCode: String,
    onClearHistory: () -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var selectedType by remember { mutableStateOf<EventType?>(null) }
    var todayOnly by remember { mutableStateOf(false) }
    var showClearConfirmation by remember { mutableStateOf(false) }

    val todayKey = remember { PersianCalendarUtil.formatDateKey(System.currentTimeMillis()) }

    val filteredLogs = remember(logs, selectedType, todayOnly) {
        logs.filter { log ->
            val typeOk = selectedType == null || log.type == selectedType
            val dateOk = !todayOnly || PersianCalendarUtil.formatDateKey(log.timestamp) == todayKey
            typeOk && dateOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("logs_screen"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(strings.logsTitle, style = MaterialTheme.typography.titleMedium, color = smartColors.textPrimary)
            IconButton(onClick = { showClearConfirmation = true }, modifier = Modifier.testTag("clear_history_button")) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = "پاک‌کردن تاریخچه", tint = smartColors.error)
            }
        }

        // Date & Event Type Filter Bars
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = !todayOnly,
                        onClick = { todayOnly = false },
                        label = { Text(strings.filterAll) },
                    )
                }
                item {
                    FilterChip(
                        selected = todayOnly,
                        onClick = { todayOnly = true },
                        label = { Text(strings.filterToday) },
                    )
                }
                items(EventType.entries) { type ->
                    FilterChip(
                        selected = selectedType == type,
                        onClick = { selectedType = if (selectedType == type) null else type },
                        label = { Text(type.key.replace("_", " ")) },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (filteredLogs.isEmpty()) {
                item {
                    GlassmorphicCard {
                        Text(
                            text = strings.noLogsMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = smartColors.textSecondary,
                        )
                    }
                }
            } else {
                items(filteredLogs, key = { it.id }) { log ->
                    val (icon, tint) = when (log.type) {
                        EventType.RELAY_CHANGE -> Icons.Rounded.PowerSettingsNew to smartColors.onState
                        EventType.USER_ACTION -> Icons.Rounded.Person to smartColors.primaryAccent
                        EventType.SCENE_EXECUTION -> Icons.Rounded.AutoAwesome to smartColors.primaryAccent
                        EventType.SECURITY_ALERT -> Icons.Rounded.Security to smartColors.error
                        EventType.SENSOR_ALERT -> Icons.Rounded.Sensors to smartColors.warning
                        EventType.CONNECTION_LOST -> Icons.Rounded.WifiOff to smartColors.error
                        EventType.CONNECTION_RESTORED -> Icons.Rounded.Wifi to smartColors.onState
                        EventType.COMMAND_FAILED, EventType.SYSTEM_ERROR -> Icons.Rounded.Error to smartColors.error
                    }

                    GlassmorphicCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(imageVector = icon, contentDescription = null, tint = tint)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = log.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = smartColors.textPrimary,
                                )
                                if (log.details.isNotBlank()) {
                                    Text(
                                        text = log.details,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = smartColors.textSecondary,
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = PersianCalendarUtil.formatDateTime(log.timestamp, languageCode),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = smartColors.textMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("پاک‌کردن تاریخچه رویدادها") },
            text = { Text("تمام گزارش‌های ذخیره‌شده روی سرور و این دستگاه پاک می‌شوند. این عملیات قابل بازگشت نیست. ادامه می‌دهید؟") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirmation = false
                    onClearHistory()
                }) { Text("پاک‌کردن تاریخچه") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) { Text(strings.cancel) }
            },
        )
    }
}
