package com.example.ui.i18n

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object PersianCalendarUtil {
    private val persianMonths = arrayOf(
        "فروردین", "اردیبهشت", "خرداد",
        "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر",
        "دی", "بهمن", "اسفند"
    )

    private val persianWeekDays = arrayOf(
        "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه", "شنبه"
    )

    fun formatDateTime(epochMillis: Long, languageCode: String): String {
        if (epochMillis <= 0L) return if (languageCode == "fa") "نامشخص" else "Unknown"
        val date = Date(epochMillis)
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(date)
        if (languageCode != "fa") {
            val enDate = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.US).format(date)
            return enDate
        }
        val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
        val gy = cal.get(Calendar.YEAR)
        val gm = cal.get(Calendar.MONTH) + 1
        val gd = cal.get(Calendar.DAY_OF_MONTH)
        val dow = cal.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sunday
        val (jy, jm, jd) = gregorianToJalali(gy, gm, gd)
        val dayName = persianWeekDays.getOrElse(dow) { "" }
        val monthName = persianMonths.getOrElse(jm - 1) { "" }
        return "$dayName، ${toPersianDigits(jd)} $monthName ${toPersianDigits(jy)} • ${toPersianDigits(timeStr)}"
    }

    fun formatTimeOnly(epochMillis: Long?, languageCode: String): String {
        if (epochMillis == null || epochMillis <= 0L) {
            return if (languageCode == "fa") "ثبت نشده" else "Not synced"
        }
        val raw = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(epochMillis))
        return if (languageCode == "fa") toPersianDigits(raw) else raw
    }

    fun formatScheduleDate(isoDate: String, languageCode: String): String {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
        val date = runCatching { parser.parse(isoDate) }.getOrNull() ?: return isoDate
        if (languageCode != "fa") return SimpleDateFormat("MMM dd, yyyy", Locale.US).format(date)
        val cal = Calendar.getInstance().apply { time = date }
        val (jy, jm, jd) = gregorianToJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        return "${toPersianDigits(jy)}/${toPersianDigits(jm.toString().padStart(2, '0'))}/${toPersianDigits(jd.toString().padStart(2, '0'))}"
    }
    fun formatDateDual(isoDate: String): String {
        val parts = isoDate.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3 || parts[1] !in 1..12 || parts[2] !in 1..31) return isoDate
        val (jy, jm, jd) = gregorianToJalali(parts[0], parts[1], parts[2])
        val jalali = "${toPersianDigits(jy)}/${toPersianDigits(jm.toString().padStart(2, '0'))}/${toPersianDigits(jd.toString().padStart(2, '0'))}"
        return "میلادی: $isoDate  •  شمسی: $jalali"
    }

    fun formatDateKey(epochMillis: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))
    }

    fun toPersianDigits(input: String): String {
        val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(persianDigits[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toPersianDigits(number: Int): String = toPersianDigits(number.toString())

    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + (365 * gy) + ((gy2 + 3) / 4) - ((gy2 + 99) / 100) + ((gy2 + 399) / 400) + gd + gdm[gm - 1]
        var jy = -1595 + (33 * (days / 12053))
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + (days / 31)
            jd = 1 + (days % 31)
        } else {
            jm = 7 + ((days - 186) / 30)
            jd = 1 + ((days - 186) % 30)
        }
        return Triple(jy, jm, jd)
    }

    /** Converts a Jalali (Persian) date to Gregorian. Returns Triple(year, month, day). */
    fun jalaliToGregorian(jy: Int, jm: Int, jd: Int): Triple<Int, Int, Int> {
        val jy2 = jy + 1595
        var days = -355668 + (365 * jy2) + ((jy2 / 33) * 8) + (((jy2 % 33) + 3) / 4) + jd +
            (if (jm < 7) (jm - 1) * 31 else ((jm - 7) * 30) + 186)
        var gy = 400 * (days / 146097)
        days %= 146097
        if (days > 36524) {
            days--
            gy += 100 * (days / 36524)
            days %= 36524
            if (days >= 365) days++
        }
        gy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            gy += (days - 1) / 365
            days = (days - 1) % 365
        }
        var gd = days + 1
        val monthLengths = intArrayOf(0, 31, if (isGregorianLeap(gy)) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        var gm = 0
        while (gm < 13 && gd > monthLengths[gm]) {
            gd -= monthLengths[gm]
            gm++
        }
        return Triple(gy, gm, gd)
    }

    fun isGregorianLeap(gy: Int): Boolean = (gy % 4 == 0 && gy % 100 != 0) || gy % 400 == 0

    fun gregorianMonthLength(gy: Int, gm: Int): Int = when (gm) {
        2 -> if (isGregorianLeap(gy)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    fun jalaliMonthLength(jy: Int, jm: Int): Int = when {
        jm <= 6 -> 31
        jm <= 11 -> 30
        else -> {
            val (gy, gm, gd) = jalaliToGregorian(jy, 12, 30)
            if (gregorianToJalali(gy, gm, gd) == Triple(jy, 12, 30)) 30 else 29
        }
    }
}
