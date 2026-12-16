package com.example.ui.screens

import android.app.TimePickerDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.RelayChannel
import com.example.domain.model.RelayIconType
import com.example.domain.model.RelaySchedule
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.OfflinePreviewBanner
import com.example.ui.components.Physical3DActionButton
import com.example.ui.components.RelayIconMapper
import com.example.ui.components.RelayWallSwitchCard
import com.example.ui.components.ScheduleTimePickerDialog
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.theme.LocalSmartHomeColors
import com.example.ui.components.RelayStateButton

@Composable
fun RelaysControlScreen(
    authSession: AuthSession,
    connectionStatus: ConnectionStatus,
    relays: List<RelayChannel>,
    relaySchedules: List<RelaySchedule>,
    languageCode: String,
    onRefreshSchedules: () -> Unit,
    onNavigateHome: () -> Unit,
    onSaveSchedule: (RelaySchedule) -> Unit,
    onDeleteSchedule: (String) -> Unit,
    onToggleRelay: (Int) -> Unit,
    onMasterControl: (Boolean) -> Unit,
    onUpdateRelayMetadata: (Int, String, RelayIconType) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var editingRelay by remember { mutableStateOf<RelayChannel?>(null) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var pendingMasterAction by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(authSession.isOfflinePreview, connectionStatus) {
        if (!authSession.isOfflinePreview && connectionStatus == ConnectionStatus.CONNECTED) {
            onRefreshSchedules()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("relays_screen")
    ) {
        val columns = when {
            maxWidth >= 900.dp -> 4
            maxWidth >= 900.dp -> 4
            maxWidth >= 600.dp -> 3
            maxWidth >= 360.dp -> 2
            else -> 1
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (authSession.isOfflinePreview) {
                item(span = { GridItemSpan(columns) }) {
                    OfflinePreviewBanner()
                }
            }

            // Header & Master Controls
            item(span = { GridItemSpan(columns) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // In Persian RTL layout, schedule is placed at the right edge.
                        TextButton(onClick = { showScheduleDialog = true }) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null)
                            Text(if (strings.isRtl) "زمان‌بندی" else "Schedules")
                        }
                        ConnectionStatusPill(status = connectionStatus)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RelayStateButton(
                            text = strings.turnAllOn,
                            icon = Icons.Rounded.Power,
                            isOn = true,
                            onClick = { pendingMasterAction = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("master_turn_all_on"),
                        )
                        RelayStateButton(
                            text = strings.turnAllOff,
                            icon = Icons.Rounded.PowerOff,
                            isOn = false,
                            onClick = { pendingMasterAction = false },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("master_turn_all_off"),
                        )
                    }
                }
            }

            // 16 Physical 3D Touch Switches
            items(
                items = relays,
                key = { it.channel },
            ) { relay ->
                RelayWallSwitchCard(
                    relay = relay,
                    languageCode = languageCode,
                    onToggle = { onToggleRelay(relay.channel) },
                    onEditClick = { editingRelay = relay },
                )
            }
        }
    }

    if (showScheduleDialog) {
        RelaySchedulesDialog(
            schedules = relaySchedules,
            relays = relays,
            canEdit = !authSession.isOfflinePreview && connectionStatus == ConnectionStatus.CONNECTED,
            onDismiss = { showScheduleDialog = false },
            onSave = onSaveSchedule,
            onDelete = onDeleteSchedule,
        )
    }

    editingRelay?.let { target ->
        EditRelayDialog(
            relay = target,
            onDismiss = { editingRelay = null },
            onSave = { name, icon ->
                onUpdateRelayMetadata(target.channel, name, icon)
                editingRelay = null
            },
        )
    }

    pendingMasterAction?.let { turnOn ->
        AlertDialog(
            onDismissRequest = { pendingMasterAction = null },
            title = { Text(strings.confirmMasterActionTitle) },
            text = {
                Text(if (turnOn) strings.confirmMasterOnMsg else strings.confirmMasterOffMsg)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onMasterControl(turnOn)
                        pendingMasterAction = null
                    }
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMasterAction = null }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}

@Composable
private fun EditRelayDialog(
    relay: RelayChannel,
    onDismiss: () -> Unit,
    onSave: (String, RelayIconType) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    var name by remember { mutableStateOf(relay.customName) }
    var selectedIcon by remember { mutableStateOf(relay.icon) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.renameRelayTitle} • ${relay.customName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.relayNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = strings.selectIconLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = smartColors.textSecondary,
                )
                // 4x3 Icon Picker Grid
                val iconRows = RelayIconType.entries.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    iconRows.forEach { rowIcons ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowIcons.forEach { iconType ->
                                val isSelected = selectedIcon == iconType
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            if (isSelected) smartColors.primaryAccent.copy(alpha = 0.2f)
                                            else smartColors.switchHousing
                                        )
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) smartColors.primaryAccent else smartColors.glassBorder,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .clickable { selectedIcon = iconType },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = RelayIconMapper.iconFor(iconType, isSelected),
                                        contentDescription = iconType.key,
                                        tint = if (isSelected) smartColors.primaryAccent else smartColors.textSecondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, selectedIcon) }) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        },
    )
}


@Composable
private fun RelaySchedulesDialog(
    schedules: List<RelaySchedule>,
    relays: List<RelayChannel>,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    onSave: (RelaySchedule) -> Unit,
    onDelete: (String) -> Unit,
) {
    val context = LocalContext.current
    var selectedChannel by remember { mutableStateOf(relays.firstOrNull()?.channel ?: 1) }
    var channelMenuExpanded by remember { mutableStateOf(false) }
    var timeText by remember { mutableStateOf("08:00") }
    var showTimePicker by remember { mutableStateOf(false) }
    val strings = LocalAppStrings.current
    val languageCode = if (strings.isRtl) "fa" else "en"
    var turnOn by remember { mutableStateOf(true) }
    var selectedDays by remember { mutableStateOf(setOf(0, 1, 2, 3, 4, 5, 6)) }
    val dayLabels = if (strings.isRtl) listOf("دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه", "یکشنبه") else listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    val validChannel = selectedChannel.takeIf { selected -> relays.any { it.channel == selected } }
    val validTime = Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(timeText.trim())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (strings.isRtl) "زمان‌بندی مستقل کلید‌ها" else "Individual switch schedules") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!canEdit) {
                    Text(
                        text = if (strings.isRtl) "برای مدیریت زمان‌بندی باید به سرور متصل باشید؛ در حالت آفلاین فقط نمایش برنامه فعال است." else "Connect to the server to manage schedules. Offline mode is view-only.",
                        color = LocalSmartHomeColors.current.warning,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (schedules.isEmpty()) {
                    Text(if (strings.isRtl) "هنوز زمان‌بندی‌ای از سرور دریافت نشده است." else "No schedules have been received from the server yet.")
                } else {
                    schedules.sortedWith(compareBy<RelaySchedule> { it.channel }.thenBy { it.time }).forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val relayName = relays.firstOrNull { it.channel == item.channel }?.customName ?: if (strings.isRtl) "کلید ${item.channel}" else "Switch ${item.channel}"
                            Column(modifier = Modifier.weight(1f)) {
                                Text("$relayName • ${if (item.turnOn) strings.stateOn else strings.stateOff} • ${item.time}")
                                Text(
                                    item.days.sorted().joinToString("، ") { dayLabels[it] },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LocalSmartHomeColors.current.textSecondary,
                                )
                            }
                            Switch(
                                checked = item.enabled,
                                onCheckedChange = { enabled ->
                                    onSave(item.copy(enabled = enabled))
                                },
                                enabled = canEdit,
                            )
                            IconButton(
                                onClick = { onDelete(item.scheduleId) },
                                enabled = canEdit,
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = if (strings.isRtl) "حذف زمان‌بندی" else "Delete schedule")
                            }
                        }
                    }
                }
                Text(if (strings.isRtl) "افزودن زمان‌بندی" else "Add schedule", style = MaterialTheme.typography.titleSmall)
                Box {
                    OutlinedTextField(
                        value = relays.firstOrNull { it.channel == selectedChannel }?.let { if (strings.isRtl) "کلید ${it.channel} ـ ${it.customName}" else "Switch ${it.channel} — ${it.customName}" } ?: if (strings.isRtl) "انتخاب کلید" else "Select switch",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (strings.isRtl) "انتخاب کلید" else "Select switch") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = { channelMenuExpanded = true }, enabled = canEdit) {
                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = if (strings.isRtl) "نمایش فهرست کلیدها" else "Show switch list")
                            }
                        },
                        enabled = canEdit,
                    )
                    DropdownMenu(
                        expanded = channelMenuExpanded,
                        onDismissRequest = { channelMenuExpanded = false },
                    ) {
                        relays.sortedBy { it.channel }.forEach { relay ->
                            DropdownMenuItem(
                                text = { Text(if (strings.isRtl) "کلید ${relay.channel} ـ ${relay.customName}" else "Switch ${relay.channel} — ${relay.customName}") },
                                onClick = {
                                    selectedChannel = relay.channel
                                    channelMenuExpanded = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = timeText,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(if (strings.isRtl) "ساعت اجرا" else "Execution time") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(
                            onClick = { showTimePicker = true },
                            enabled = canEdit,
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = if (strings.isRtl) "انتخاب ساعت" else "Select time")
                        }
                    },
                    enabled = canEdit,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = turnOn, onClick = { turnOn = true }, enabled = canEdit)
                    Text(strings.stateOn)
                    RadioButton(selected = !turnOn, onClick = { turnOn = false }, enabled = canEdit)
                    Text(strings.stateOff)
                }
                Text(if (strings.isRtl) "روزهای تکرار" else "Repeat days")
                dayLabels.forEachIndexed { index, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = index in selectedDays,
                            onCheckedChange = { checked ->
                                selectedDays = if (checked) selectedDays + index else selectedDays - index
                            },
                            enabled = canEdit,
                        )
                        Text(label)
                    }
                }
                Text(
                    text = if (strings.isRtl) "هر زمان‌بندی یک فرمان مستقل روشن یا خاموش دارد. اجرا حتی با بسته بودن برنامه، توسط سرور انجام می‌شود." else "Each schedule is an independent ON/OFF command executed by the server even when the app is closed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalSmartHomeColors.current.textSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canEdit && validChannel != null && validTime && selectedDays.isNotEmpty(),
                onClick = {
                    onSave(
                        RelaySchedule(
                            scheduleId = "relay_schedule_${java.util.UUID.randomUUID()}",
                            channel = validChannel!!,
                            turnOn = turnOn,
                            time = "%02d:%02d".format(
                                timeText.trim().substringBefore(":").toInt(),
                                timeText.trim().substringAfter(":").toInt(),
                            ),
                            days = selectedDays.sorted(),
                        )
                    )
                },
            ) { Text(strings.save) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (strings.isRtl) "بستن" else "Close") }
        },
    )

    if (showTimePicker) {
        ScheduleTimePickerDialog(
            initialTime = timeText,
            languageCode = languageCode,
            onDismiss = { showTimePicker = false },
            onConfirm = { time ->
                timeText = time
                showTimePicker = false
            },
        )
    }
}
