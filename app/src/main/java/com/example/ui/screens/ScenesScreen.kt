package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AuthSession
import com.example.domain.model.ConnectionStatus
import com.example.domain.model.RelayChannel
import com.example.domain.model.SceneExecutionProgress
import com.example.domain.model.SmartScene
import com.example.domain.model.SceneScheduleConfig
import com.example.ui.components.GlassmorphicCard
import com.example.ui.components.OfflinePreviewBanner
import com.example.ui.components.Physical3DActionButton
import com.example.ui.i18n.LocalAppStrings
import com.example.ui.components.DualCalendarDatePickerDialog
import com.example.ui.components.ScheduleTimePickerDialog
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun ScenesScreen(
    authSession: AuthSession,
    connectionStatus: ConnectionStatus,
    scenes: List<SmartScene>,
    relays: List<RelayChannel>,
    sceneProgress: SceneExecutionProgress?,
    onExecuteScene: (SmartScene) -> Unit,
    onSaveScene: (SmartScene) -> Unit,
    onDeleteScene: (String) -> Unit,
    onClearProgress: () -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current

    var editingScene by remember { mutableStateOf<SmartScene?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var scenePendingDeletion by remember { mutableStateOf<SmartScene?>(null) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            if (authSession.role.key != "guest") {
                FloatingActionButton(
                    onClick = { creatingNew = true },
                    containerColor = smartColors.primaryAccent,
                    contentColor = smartColors.primaryBg,
                    modifier = Modifier.testTag("add_scene_fab"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = strings.createScene)
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("scenes_screen"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (authSession.isOfflinePreview) {
                item { OfflinePreviewBanner() }
            }

            item {
                Text(
                    text = strings.scenesTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = smartColors.textPrimary,
                )
            }

            if (sceneProgress != null) {
                item {
                    GlassmorphicCard(accentGlow = smartColors.primaryAccent) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = sceneProgress.sceneName,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = smartColors.primaryAccent,
                            )
                            if (!sceneProgress.isRunning) {
                                TextButton(onClick = onClearProgress) {
                                    Text(strings.cancel)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        if (sceneProgress.isRunning) {
                            val ratio = if (sceneProgress.totalCount > 0) {
                                sceneProgress.completedCount.toFloat() / sceneProgress.totalCount
                            } else 0f
                            LinearProgressIndicator(
                                progress = { ratio },
                                color = smartColors.primaryAccent,
                                trackColor = smartColors.switchHousing,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "${strings.sceneRunning} (${sceneProgress.completedCount}/${sceneProgress.totalCount})",
                                style = MaterialTheme.typography.bodySmall,
                                color = smartColors.textSecondary,
                            )
                        } else {
                            Text(
                                text = sceneProgress.statusMessage ?: strings.sceneResultFormat.format(
                                    sceneProgress.succeededChannels.size,
                                    sceneProgress.failedChannels.size,
                                    sceneProgress.totalCount,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (sceneProgress.failedChannels.isEmpty() && sceneProgress.statusMessage == null) {
                                    smartColors.onState
                                } else {
                                    smartColors.error
                                },
                            )
                            if (sceneProgress.failedChannels.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${strings.sceneFailedChannels}: ${sceneProgress.failedChannels.joinToString(", ") { ch -> relays.firstOrNull { it.channel == ch }?.customName ?: if (strings.isRtl) "کانال $ch" else "Channel $ch" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = smartColors.error,
                                )
                            }
                        }
                    }
                }
            }

            items(scenes, key = { it.id }) { scene ->
                val sceneIcon = when (scene.iconKey) {
                    "home" -> Icons.Rounded.Home
                    "away" -> Icons.Rounded.DirectionsWalk
                    "sleep" -> Icons.Rounded.NightsStay
                    "party" -> Icons.Rounded.Celebration
                    "vacation" -> Icons.Rounded.FlightTakeoff
                    "all_off" -> Icons.Rounded.PowerOff
                    else -> Icons.Rounded.AutoAwesome
                }
                val activeChannels = relays.mapTo(mutableSetOf()) { it.channel }
                val activeTargets = scene.relayTargets.filterKeys { it in activeChannels }
                val onCount = activeTargets.values.count { it }
                val offCount = activeTargets.values.count { !it }
                val inactiveCount = scene.relayTargets.keys.count { it !in activeChannels }

                GlassmorphicCard(
                    accentGlow = smartColors.primaryAccent,
                    modifier = Modifier.testTag("scene_card_${scene.id}"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = sceneIcon,
                                contentDescription = null,
                                tint = smartColors.primaryAccent,
                                modifier = Modifier.size(28.dp),
                            )
                            Column {
                                Text(
                                    text = scene.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = smartColors.textPrimary,
                                )
                                Text(
                                    text = "${strings.stateOn}: $onCount • ${strings.stateOff}: $offCount",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = smartColors.textSecondary,
                                )
                                if (inactiveCount > 0) {
                                    Text(
                                        text = if (strings.isRtl) "$inactiveCount فرمان مربوط به کانال غیرفعال ذخیره شده است." else "$inactiveCount commands for inactive channels are saved.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = smartColors.warning,
                                    )
                                }
                                scene.schedule?.takeIf { it.enabled }?.let { schedule ->
                                    Text(
                                        text = if (strings.isRtl) "زمان‌بندی: ${schedule.startDate}، ${schedule.startTime} تا ${schedule.endTime} (پایان ${schedule.endDate})" else "Schedule: ${schedule.startDate}, ${schedule.startTime}–${schedule.endTime} (ends ${schedule.endDate})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = smartColors.primaryAccent,
                                    )
                                }
                            }
                        }

                        Row {
                            if (authSession.role.key != "guest") {
                                IconButton(
                                    onClick = { editingScene = scene },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = strings.editScene,
                                        tint = smartColors.textSecondary,
                                    )
                                }
                            }
                            if (authSession.role.key == "admin") {
                                IconButton(
                                    onClick = { scenePendingDeletion = scene },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = strings.deleteScene,
                                        tint = smartColors.error,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (authSession.role.key != "guest") {
                        Physical3DActionButton(
                            text = strings.executeScene,
                            icon = Icons.Rounded.PlayArrow,
                            accentColor = smartColors.onState,
                            onClick = { onExecuteScene(scene) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("execute_scene_${scene.id}"),
                        )
                    }
                }
            }
        }
    }


    scenePendingDeletion?.let { scene ->
        AlertDialog(
            onDismissRequest = { scenePendingDeletion = null },
            title = { Text(if (strings.isRtl) "حذف سناریو" else "Delete scene") },
            text = { Text(if (strings.isRtl) "آیا از حذف سناریوی «${scene.name}» مطمئن هستید؟" else "Are you sure you want to delete “${scene.name}”?") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteScene(scene.id)
                    scenePendingDeletion = null
                }) { Text(if (strings.isRtl) "حذف" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { scenePendingDeletion = null }) { Text(strings.cancel) }
            },
        )
    }

    if (creatingNew || editingScene != null) {
        SceneEditorDialog(
            initial = editingScene,
            relays = relays,
            canSchedule = !authSession.isOfflinePreview && connectionStatus == ConnectionStatus.CONNECTED,
            canEditSchedule = !authSession.isOfflinePreview,
            onDismiss = {
                creatingNew = false
                editingScene = null
            },
            onSave = { saved ->
                onSaveScene(saved)
                creatingNew = false
                editingScene = null
            },
        )
    }
}

@Composable
private fun SceneEditorDialog(
    initial: SmartScene?,
    relays: List<RelayChannel>,
    canSchedule: Boolean,
    canEditSchedule: Boolean,
    onDismiss: () -> Unit,
    onSave: (SmartScene) -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val languageCode = if (strings.isRtl) "fa" else "en"
    var name by remember { mutableStateOf(initial?.name ?: "") }
    val targetStates = remember {
        mutableStateMapOf<Int, Boolean?>().apply {
            // Keep saved commands for channels that are currently outside the active relay count.
            initial?.relayTargets?.forEach { (channel, state) -> this[channel] = state }
            relays.forEach { relay -> if (!containsKey(relay.channel)) this[relay.channel] = null }
        }
    }
    val delayTexts = remember {
        mutableStateMapOf<Int, String>().apply {
            initial?.commandDelaysSeconds?.forEach { (channel, seconds) -> this[channel] = seconds.toString() }
            relays.forEach { relay -> if (!containsKey(relay.channel)) this[relay.channel] = "0" }
        }
    }
    var scheduleEnabled by remember { mutableStateOf(initial?.schedule?.enabled ?: false) }
    var scheduleConnectionError by remember { mutableStateOf(false) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var startDate by remember(initial?.schedule?.startDate) {
        mutableStateOf(initial?.schedule?.startDate?.takeIf(::isIsoDate) ?: todayIsoDate())
    }
    var startTime by remember { mutableStateOf(initial?.schedule?.startTime?.takeIf { it.matches(Regex("^([01]?\\d|2[0-3]):[0-5]\\d$")) } ?: "08:00") }
    var endTime by remember { mutableStateOf(initial?.schedule?.endTime?.takeIf { it.matches(Regex("^([01]?\\d|2[0-3]):[0-5]\\d$")) } ?: "23:59") }
    var endDate by remember(initial?.schedule?.endDate, startDate) {
        mutableStateOf(initial?.schedule?.endDate?.takeIf(::isIsoDate)?.takeIf { it >= startDate } ?: startDate)
    }
    var scheduleDays by remember { mutableStateOf(initial?.schedule?.days?.toSet() ?: setOf(0, 1, 2, 3, 4, 5, 6)) }
    val dayLabels = if (strings.isRtl) listOf("دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه", "یکشنبه") else listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) strings.createScene else strings.editScene) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(strings.sceneNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = strings.selectRelayTargets,
                    style = MaterialTheme.typography.labelMedium,
                    color = smartColors.textSecondary,
                )
                val activeRelayChannels = relays.mapTo(mutableSetOf()) { it.channel }
                val inactiveTargets = targetStates.entries
                    .filter { (channel, state) -> state != null && channel !in activeRelayChannels }
                    .sortedBy { it.key }
                if (inactiveTargets.isNotEmpty()) {
                    Text(
                        if (strings.isRtl) "فرمان‌های ذخیره‌شده برای کانال‌های غیرفعال" else "Saved commands for inactive channels",
                        style = MaterialTheme.typography.labelMedium,
                        color = smartColors.warning,
                    )
                    Text(
                        if (strings.isRtl) "این فرمان‌ها حذف نمی‌شوند؛ تا زمانی که کانال دوباره فعال نشود، هنگام اجرای سناریو نادیده گرفته می‌شوند." else "These commands are retained but ignored until the channel is active again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.textSecondary,
                    )
                    inactiveTargets.forEach { (channel, current) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                if (strings.isRtl) "کانال $channel (غیرفعال)" else "Channel $channel (inactive)",
                                style = MaterialTheme.typography.bodySmall,
                                color = smartColors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            StateChoiceChip(
                                label = strings.stateOn,
                                selected = current == true,
                                color = smartColors.onState,
                                onClick = { targetStates[channel] = true },
                            )
                            StateChoiceChip(
                                label = strings.stateOff,
                                selected = current == false,
                                color = smartColors.error,
                                onClick = { targetStates[channel] = false },
                            )
                            TextButton(
                                onClick = {
                                    targetStates[channel] = null
                                    delayTexts.remove(channel)
                                },
                            ) {
                                Text(if (strings.isRtl) "حذف" else "Delete")
                            }
                        }
                    }
                }
                relays.forEach { relay ->
                    val current = targetStates[relay.channel]
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(smartColors.switchHousing.copy(alpha = 0.6f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = relay.customName,
                                style = MaterialTheme.typography.bodySmall,
                                color = smartColors.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                StateChoiceChip(
                                    label = strings.stateOn,
                                    selected = current == true,
                                    color = smartColors.onState,
                                    onClick = { targetStates[relay.channel] = if (current == true) null else true },
                                )
                                StateChoiceChip(
                                    label = strings.stateOff,
                                    selected = current == false,
                                    color = smartColors.error,
                                    onClick = { targetStates[relay.channel] = if (current == false) null else false },
                                )
                            }
                        }
                        if (current != null) {
                            OutlinedTextField(
                                value = delayTexts[relay.channel] ?: "0",
                                onValueChange = { delayTexts[relay.channel] = it.filter(Char::isDigit).take(5) },
                                label = { Text(if (strings.isRtl) "تاخیر اجرای این فرمان از شروع سناریو (ثانیه)" else "Delay from scene start (seconds)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(if (strings.isRtl) "زمان‌بندی اجرای سناریو" else "Scene schedule", style = MaterialTheme.typography.titleSmall, color = smartColors.primaryAccent)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = scheduleEnabled,
                        onCheckedChange = { scheduleEnabled = it },
                        enabled = canEditSchedule,
                    )
                    Text(if (strings.isRtl) "فعال‌سازی زمان‌بندی" else "Enable schedule")
                }
                if (!canEditSchedule) {
                    Text(
                        if (strings.isRtl) "در حالت پیش‌نمایش آفلاین، زمان‌بندی قابل تعریف نیست." else "Scheduling is unavailable in offline preview.",
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.warning,
                    )
                } else if (!canSchedule) {
                    Text(
                        if (strings.isRtl) "می‌توانید زمان‌بندی را تنظیم کنید؛ برای ذخیره نهایی باید اتصال سرور برقرار باشد." else "You can configure the schedule, but a server connection is required to save it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.warning,
                    )
                }
                if (scheduleConnectionError) {
                    Text(
                        if (initial?.schedule?.enabled == true && !scheduleEnabled)
                            if (strings.isRtl) "برای غیرفعال‌کردن زمان‌بندی فعال، اتصال به سرور ضروری است؛ پس از اتصال دوباره ذخیره کنید." else "A server connection is required to disable an active schedule. Reconnect and save again."
                        else
                            if (strings.isRtl) "اتصال به سرور برقرار نیست؛ زمان‌بندی ذخیره نشد. پس از اتصال دوباره ذخیره کنید." else "Server disconnected; schedule was not saved. Reconnect and try again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.error,
                    )
                }
                if (scheduleEnabled && canEditSchedule) {
                    OutlinedTextField(
                        value = PersianCalendarUtil.formatScheduleDate(startDate, languageCode),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (strings.isRtl) "تاریخ شروع (شمسی / میلادی)" else "Start date") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = { showStartPicker = true }) {
                                Icon(Icons.Rounded.DateRange, contentDescription = if (strings.isRtl) "انتخاب تاریخ شروع" else "Select start date")
                            }
                        },
                    )
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (strings.isRtl) "ساعت شروع" else "Start time") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = { showTimePicker = true }) {
                                Icon(Icons.Rounded.Schedule, contentDescription = if (strings.isRtl) "انتخاب ساعت شروع" else "Select start time")
                            }
                        },
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (strings.isRtl) "ساعت پایان" else "End time") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = { showEndTimePicker = true }) {
                                Icon(Icons.Rounded.Schedule, contentDescription = if (strings.isRtl) "انتخاب ساعت پایان" else "Select end time")
                            }
                        },
                    )
                    OutlinedTextField(
                        value = PersianCalendarUtil.formatScheduleDate(endDate, languageCode),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(if (strings.isRtl) "تاریخ پایان (شمسی / میلادی)" else "End date") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            IconButton(onClick = { showEndPicker = true }) {
                                Icon(Icons.Rounded.DateRange, contentDescription = if (strings.isRtl) "انتخاب تاریخ پایان" else "Select end date")
                            }
                        },
                    )
                    Text(if (strings.isRtl) "روزهای تکرار" else "Repeat days")
                    dayLabels.forEachIndexed { index, label ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = index in scheduleDays,
                                onCheckedChange = { checked ->
                                    scheduleDays = if (checked) scheduleDays + index else scheduleDays - index
                                },
                            )
                            Text(label)
                        }
                    }
                    Text(
                        if (strings.isRtl) "سناریو فقط در ساعت شروع اجرا می‌شود؛ ساعت پایان فقط آخرین زمان مجاز بازه است و در آن هیچ فرمان خاموش/روشن‌کردنی اجرا نمی‌شود." else "The scene runs only at its start time. The end time is the latest allowed boundary; no commands run then.",
                        style = MaterialTheme.typography.bodySmall,
                        color = smartColors.textSecondary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if ((scheduleEnabled || initial?.schedule?.enabled == true) && (!canSchedule || !canEditSchedule)) {
                        // Both enabling and disabling an already-active schedule must reach the server.
                        // Otherwise a local-only edit could leave the server scheduler running.
                        scheduleConnectionError = true
                    } else {
                        val mapped = targetStates.entries.mapNotNull { (k, v) -> v?.let { k to it } }.toMap()
                        val timePattern = Regex("^([01]?\\d|2[0-3]):[0-5]\\d$")
                        val scheduleForSaveEnabled = scheduleEnabled && canSchedule && canEditSchedule
                        val scheduleValid = !scheduleForSaveEnabled || (
                            isIsoDate(startDate) &&
                                isIsoDate(endDate) &&
                                timePattern.matches(startTime) &&
                                timePattern.matches(endTime) &&
                                endTime > startTime &&
                                endDate >= startDate &&
                                scheduleDays.isNotEmpty()
                            )
                        if (name.isNotBlank() && mapped.isNotEmpty() && scheduleValid) {
                            onSave(
                                SmartScene(
                                    id = initial?.id ?: "scene_${UUID.randomUUID()}",
                                    name = name.trim(),
                                    iconKey = initial?.iconKey ?: "custom",
                                    relayTargets = mapped,
                                    isBuiltIn = initial?.isBuiltIn ?: false,
                                    commandDelaysSeconds = mapped.keys.associateWith { delayTexts[it]?.toIntOrNull()?.coerceIn(0, 86400) ?: 0 },
                                    schedule = if (scheduleForSaveEnabled) SceneScheduleConfig(
                                        enabled = true,
                                        startDate = startDate,
                                        startTime = startTime,
                                        endTime = endTime,
                                        endDate = endDate,
                                        days = scheduleDays.sorted(),
                                        timezoneId = java.util.TimeZone.getDefault().id,
                                    ) else initial?.schedule?.copy(enabled = false),
                                )
                            )
                        }
                    }
                }
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        },
    )

    if (showEndTimePicker) {
        ScheduleTimePickerDialog(
            initialTime = endTime,
            languageCode = languageCode,
            onDismiss = { showEndTimePicker = false },
            onConfirm = { time ->
                endTime = time
                showEndTimePicker = false
            },
        )
    }
    if (showTimePicker) {
        ScheduleTimePickerDialog(
            initialTime = startTime,
            languageCode = languageCode,
            onDismiss = { showTimePicker = false },
            onConfirm = { time ->
                startTime = time
                showTimePicker = false
            },
        )
    }
    if (showStartPicker) {
        DualCalendarDatePickerDialog(
            initialIso = startDate,
            minIso = null,
            languageCode = languageCode,
            onDismiss = { showStartPicker = false },
            onConfirm = { iso ->
                startDate = iso
                if (endDate < iso) endDate = iso
                showStartPicker = false
            },
        )
    }
    if (showEndPicker) {
        DualCalendarDatePickerDialog(
            initialIso = endDate,
            minIso = startDate,
            languageCode = languageCode,
            onDismiss = { showEndPicker = false },
            onConfirm = { iso ->
                endDate = iso
                showEndPicker = false
            },
        )
    }
}


private fun todayIsoDate(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private fun isIsoDate(value: String): Boolean = runCatching {
    val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val position = java.text.ParsePosition(0)
    val parsed = parser.parse(value, position)
    parsed != null && position.index == value.length
}.getOrDefault(false)

private fun parseIsoDate(value: String): Calendar {
    val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
    val date = runCatching { parser.parse(value) }.getOrNull() ?: Date()
    return Calendar.getInstance().apply { time = date }
}

private fun formatIsoDate(year: Int, month: Int, day: Int): String =
    "%04d-%02d-%02d".format(Locale.US, year, month + 1, day)

@Composable
private fun StateChoiceChip(
    label: String,
    selected: Boolean,
    color: Color,
    onClick: () -> Unit,
) {
    val smartColors = LocalSmartHomeColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) color.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, if (selected) color else smartColors.glassBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) color else smartColors.textSecondary,
        )
    }
}
