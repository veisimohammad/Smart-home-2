package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors
import java.util.Calendar
import java.util.Locale

/**
 * 24-hour time picker dialog (hour + minute) used by relay schedules and scene schedules.
 * Input and output are "HH:mm" strings, so existing schedule code keeps working unchanged.
 *
 * Interaction: tap the arrows, or drag a number up/down. Quick chips set the minutes
 * (00 / 15 / 30 / 45) or jump to the current time.
 *
 * @param languageCode "fa" shows Persian digits and Persian labels, anything else shows English.
 */
@Composable
fun ScheduleTimePickerDialog(
    initialTime: String,
    languageCode: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalSmartHomeColors.current
    val fa = languageCode == "fa"
    val initial = remember(initialTime) { parseHourMinute(initialTime) }

    var hour by remember { mutableStateOf(initial.first) }
    var minute by remember { mutableStateOf(initial.second) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colors.cardGlassSurface,
        title = {
            Text(
                text = if (fa) "انتخاب ساعت" else "Select time",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Clocks read left-to-right in both languages
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        TimeColumn(
                            value = hour,
                            caption = if (fa) "ساعت" else "Hour",
                            fa = fa,
                            onStep = { hour = ((hour + it) % 24 + 24) % 24 },
                        )
                        Text(
                            text = ":",
                            modifier = Modifier.padding(horizontal = 8.dp),
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.primaryAccent,
                        )
                        TimeColumn(
                            value = minute,
                            caption = if (fa) "دقیقه" else "Minute",
                            fa = fa,
                            onStep = { minute = ((minute + it) % 60 + 60) % 60 },
                        )
                    }
                }

                Text(
                    text = periodLabel(hour, fa),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textSecondary,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(0, 15, 30, 45).forEach { m ->
                        QuickChip(
                            label = digits(m, fa, pad = true),
                            selected = minute == m,
                        ) { minute = m }
                    }
                    QuickChip(
                        label = if (fa) "اکنون" else "Now",
                        selected = false,
                    ) {
                        val now = Calendar.getInstance()
                        hour = now.get(Calendar.HOUR_OF_DAY)
                        minute = now.get(Calendar.MINUTE)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm("%02d:%02d".format(Locale.US, hour, minute)) }) {
                Text(if (fa) "تأیید" else "OK", color = colors.primaryAccent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (fa) "انصراف" else "Cancel", color = colors.textSecondary)
            }
        },
    )
}

@Composable
private fun TimeColumn(
    value: Int,
    caption: String,
    fa: Boolean,
    onStep: (Int) -> Unit,
) {
    val colors = LocalSmartHomeColors.current
    val currentOnStep by rememberUpdatedState(onStep)
    val stepPx = with(LocalDensity.current) { 30.dp.toPx() }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = { onStep(1) }) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = if (fa) "افزایش" else "Increase",
                tint = colors.primaryAccent,
            )
        }
        Box(
            modifier = Modifier
                .size(width = 92.dp, height = 84.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.recessedSwitchSurface)
                .border(1.dp, colors.glassBorder, RoundedCornerShape(22.dp))
                .pointerInput(Unit) {
                    var acc = 0f
                    detectVerticalDragGestures(
                        onDragStart = { acc = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            acc += dragAmount
                            while (acc <= -stepPx) { // drag up -> increase
                                currentOnStep(1)
                                acc += stepPx
                            }
                            while (acc >= stepPx) {
                                currentOnStep(-1)
                                acc -= stepPx
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = digits(value, fa, pad = true),
                style = MaterialTheme.typography.displayMedium.copy(
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
        }
        IconButton(onClick = { onStep(-1) }) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (fa) "کاهش" else "Decrease",
                tint = colors.primaryAccent,
            )
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textMuted,
        )
    }
}

@Composable
private fun RowScope.QuickChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSmartHomeColors.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .weight(1f)
            .clip(shape)
            .background(if (selected) colors.primaryAccent.copy(alpha = 0.18f) else colors.recessedSwitchSurface)
            .border(1.dp, if (selected) colors.primaryAccent else colors.glassBorder, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) colors.primaryAccent else colors.textSecondary,
            maxLines = 1,
        )
    }
}

private fun parseHourMinute(value: String): Pair<Int, Int> {
    val parts = value.trim().split(":")
    val h = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 } ?: 8
    val m = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 0
    return h to m
}

private fun digits(n: Int, fa: Boolean, pad: Boolean): String {
    val raw = if (pad) "%02d".format(Locale.US, n) else n.toString()
    return if (fa) PersianCalendarUtil.toPersianDigits(raw) else raw
}

private fun periodLabel(hour: Int, fa: Boolean): String =
    if (fa) {
        when (hour) {
            in 0..4 -> "بامداد"
            in 5..11 -> "صبح"
            in 12..15 -> "ظهر / بعدازظهر"
            in 16..19 -> "عصر"
            else -> "شب"
        }
    } else {
        if (hour < 12) "AM" else "PM"
    }
