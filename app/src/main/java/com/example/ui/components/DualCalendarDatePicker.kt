package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.PersianCalendarUtil
import com.example.ui.theme.LocalSmartHomeColors
import java.util.Calendar
import java.util.Locale

/**
 * Date picker dialog that works with both the Jalali (Persian) and Gregorian calendars.
 * Input and output are always ISO Gregorian strings ("yyyy-MM-dd"), so the rest of the app
 * (server schedule payloads, comparisons) stays unchanged.
 *
 * @param initialIso currently selected date (ISO Gregorian)
 * @param minIso     earliest selectable date (ISO Gregorian) or null
 * @param languageCode "fa" opens on the Jalali calendar with Persian labels, anything else opens on Gregorian
 */
@Composable
fun DualCalendarDatePickerDialog(
    initialIso: String,
    minIso: String?,
    languageCode: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val colors = LocalSmartHomeColors.current
    val fa = languageCode == "fa"

    val today = remember { todayYmd() }
    val initial = remember(initialIso) { parseIsoYmd(initialIso) ?: today }
    val minDate = remember(minIso) { minIso?.let(::parseIsoYmd) }

    var selected by remember { mutableStateOf(initial) }
    var mode by remember { mutableStateOf(if (fa) CalendarMode.JALALI else CalendarMode.GREGORIAN) }
    var view by remember { mutableStateOf(viewOf(initial, mode)) }

    val (viewYear, viewMonth) = view
    val isJalali = mode == CalendarMode.JALALI

    fun num(n: Int): String = if (fa) PersianCalendarUtil.toPersianDigits(n) else n.toString()

    val daysInMonth = if (isJalali) {
        PersianCalendarUtil.jalaliMonthLength(viewYear, viewMonth)
    } else {
        PersianCalendarUtil.gregorianMonthLength(viewYear, viewMonth)
    }
    val firstGregorian = if (isJalali) {
        PersianCalendarUtil.jalaliToGregorian(viewYear, viewMonth, 1)
    } else {
        Triple(viewYear, viewMonth, 1)
    }
    val firstDow = Calendar.getInstance().apply {
        clear()
        set(firstGregorian.first, firstGregorian.second - 1, firstGregorian.third)
    }.get(Calendar.DAY_OF_WEEK) // Sunday = 1 ... Saturday = 7
    val offset = if (isJalali) firstDow % 7 else firstDow - 1 // Jalali weeks start on Saturday
    val rowCount = (offset + daysInMonth + 6) / 7

    val monthName = when {
        isJalali && fa -> JALALI_MONTHS_FA[viewMonth - 1]
        isJalali -> JALALI_MONTHS_EN[viewMonth - 1]
        fa -> GREGORIAN_MONTHS_FA[viewMonth - 1]
        else -> GREGORIAN_MONTHS_EN[viewMonth - 1]
    }
    val weekdays = when {
        isJalali && fa -> listOf("ش", "ی", "د", "س", "چ", "پ", "ج")
        isJalali -> listOf("Sa", "Su", "Mo", "Tu", "We", "Th", "Fr")
        fa -> listOf("ی", "د", "س", "چ", "پ", "ج", "ش")
        else -> listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")
    }

    val (selJy, selJm, selJd) = PersianCalendarUtil.gregorianToJalali(selected.y, selected.m, selected.d)
    val jalaliSummary = "${num(selJy)}/${num(selJm).padStartDigits(fa)}/${num(selJd).padStartDigits(fa)}"

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colors.cardGlassSurface,
        title = {
            Text(
                text = if (fa) "انتخاب تاریخ" else "Select date",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Calendar type switch
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalendarModeChip(
                        label = if (fa) "شمسی" else "Jalali",
                        selected = isJalali,
                        modifier = Modifier.weight(1f),
                    ) {
                        mode = CalendarMode.JALALI
                        view = viewOf(selected, mode)
                    }
                    CalendarModeChip(
                        label = if (fa) "میلادی" else "Gregorian",
                        selected = !isJalali,
                        modifier = Modifier.weight(1f),
                    ) {
                        mode = CalendarMode.GREGORIAN
                        view = viewOf(selected, mode)
                    }
                }

                // Month navigation
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { view = shiftMonth(view, -1) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = if (fa) "ماه قبل" else "Previous month",
                            tint = colors.primaryAccent,
                        )
                    }
                    Text(
                        text = "$monthName ${num(viewYear)}",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                    )
                    IconButton(onClick = { view = shiftMonth(view, 1) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = if (fa) "ماه بعد" else "Next month",
                            tint = colors.primaryAccent,
                        )
                    }
                }

                // Day grid: Jalali is always laid out right-to-left, Gregorian left-to-right
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (isJalali) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            weekdays.forEach { label ->
                                Text(
                                    text = label,
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textMuted,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        for (row in 0 until rowCount) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                for (col in 0 until 7) {
                                    val day = row * 7 + col - offset + 1
                                    if (day in 1..daysInMonth) {
                                        val (gy, gm, gd) = if (isJalali) {
                                            PersianCalendarUtil.jalaliToGregorian(viewYear, viewMonth, day)
                                        } else {
                                            Triple(viewYear, viewMonth, day)
                                        }
                                        val cell = Ymd(gy, gm, gd)
                                        DayCell(
                                            label = num(day),
                                            selected = cell == selected,
                                            isToday = cell == today,
                                            enabled = minDate == null || cell >= minDate,
                                        ) { selected = cell }
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // Selected date in both calendars
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.recessedSwitchSurface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = (if (fa) "شمسی: " else "Jalali: ") + jalaliSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                    )
                    Text(
                        text = (if (fa) "میلادی: " else "Gregorian: ") + selected.iso(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected.iso()) }) {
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
private fun CalendarModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalSmartHomeColors.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.primaryAccent.copy(alpha = 0.18f) else colors.recessedSwitchSurface)
            .border(1.dp, if (selected) colors.primaryAccent else colors.glassBorder, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) colors.primaryAccent else colors.textSecondary,
        )
    }
}

@Composable
private fun RowScope.DayCell(
    label: String,
    selected: Boolean,
    isToday: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalSmartHomeColors.current
    Box(
        modifier = Modifier
            .weight(1f)
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(CircleShape)
            .background(if (selected) colors.primaryAccent else Color.Transparent)
            .then(
                if (isToday && !selected) Modifier.border(1.dp, colors.primaryAccent, CircleShape) else Modifier
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            ),
            color = when {
                selected -> colors.primaryBg
                !enabled -> colors.textMuted.copy(alpha = 0.4f)
                else -> colors.textPrimary
            },
        )
    }
}

private enum class CalendarMode { JALALI, GREGORIAN }

private data class Ymd(val y: Int, val m: Int, val d: Int) : Comparable<Ymd> {
    override fun compareTo(other: Ymd): Int = compareValuesBy(this, other, Ymd::y, Ymd::m, Ymd::d)
    fun iso(): String = "%04d-%02d-%02d".format(Locale.US, y, m, d)
}

private fun parseIsoYmd(value: String): Ymd? {
    val parts = value.split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size != 3 || parts[1] !in 1..12 || parts[2] !in 1..31) return null
    return Ymd(parts[0], parts[1], parts[2])
}

private fun todayYmd(): Ymd {
    val c = Calendar.getInstance()
    return Ymd(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

/** Year/month to show for [date] in the given calendar. */
private fun viewOf(date: Ymd, mode: CalendarMode): Pair<Int, Int> =
    if (mode == CalendarMode.JALALI) {
        val (jy, jm, _) = PersianCalendarUtil.gregorianToJalali(date.y, date.m, date.d)
        jy to jm
    } else {
        date.y to date.m
    }

private fun shiftMonth(view: Pair<Int, Int>, delta: Int): Pair<Int, Int> {
    var year = view.first
    var month = view.second + delta
    if (month < 1) {
        month = 12
        year--
    } else if (month > 12) {
        month = 1
        year++
    }
    return year to month
}

/** Pads a one-digit number with a leading zero (works for Latin and Persian digits). */
private fun String.padStartDigits(fa: Boolean): String =
    if (length == 1) (if (fa) "۰" else "0") + this else this

private val JALALI_MONTHS_FA = arrayOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند",
)
private val JALALI_MONTHS_EN = arrayOf(
    "Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar",
    "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand",
)
private val GREGORIAN_MONTHS_FA = arrayOf(
    "ژانویه", "فوریه", "مارس", "آوریل", "مه", "ژوئن",
    "ژوئیه", "اوت", "سپتامبر", "اکتبر", "نوامبر", "دسامبر",
)
private val GREGORIAN_MONTHS_EN = arrayOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)
