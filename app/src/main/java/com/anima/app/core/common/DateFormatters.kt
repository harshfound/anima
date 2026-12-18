package com.anima.app.core.common

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Thread-safe, zero-per-call-allocation date parsing and formatting helpers (`minSdk = 24`).
 */
object DateFormatters {
    private val utcZone: TimeZone = TimeZone.getTimeZone("UTC")

    private val isoUtcFormatters: List<ThreadLocal<SimpleDateFormat>> = listOf(
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd",
    ).map { pattern ->
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = utcZone
                    isLenient = false
                }
        }
    }

    private val utcMonthDayFormatter = threadLocalDateFormat("MMM d", Locale.US, utcZone)
    private val localShortDateTimeFormatter = threadLocalDateFormat("MMM d · HH:mm", Locale.getDefault())
    private val scheduleDayKeyFormatter = threadLocalDateFormat("yyyy-MM-dd", Locale.US)
    private val scheduleDayLabelFormatter = threadLocalDateFormat("EEE, MMM d", Locale.getDefault())
    private val scheduleTimeFormatter = threadLocalDateFormat("HH:mm", Locale.getDefault())
    private val airTimeUsFormatter = threadLocalDateFormat("HH:mm", Locale.US)
    private val airTime12hFormatter = threadLocalDateFormat("h:mm a", Locale.US)

    private fun threadLocalDateFormat(
        pattern: String,
        locale: Locale,
        zone: TimeZone? = null,
    ): ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat(pattern, locale).apply {
                if (zone != null) timeZone = zone
            }
    }

    fun parseIsoUtcEpochMs(raw: String?): Long? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        for (tl in isoUtcFormatters) {
            val formatter = tl.get() ?: continue
            val parsed = runCatching { formatter.parse(trimmed)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun formatUtcMonthDay(epochMs: Long): String =
        utcMonthDayFormatter.get()?.format(Date(epochMs)).orEmpty()

    fun formatLocalDateTimeShort(epochMs: Long): String =
        localShortDateTimeFormatter.get()?.format(Date(epochMs)).orEmpty()

    fun formatScheduleDayKey(epochSeconds: Long): String =
        scheduleDayKeyFormatter.get()?.format(Date(epochSeconds * 1000L)).orEmpty()

    fun formatScheduleDayLabel(epochSeconds: Long): String =
        scheduleDayLabelFormatter.get()?.format(Date(epochSeconds * 1000L)).orEmpty()

    fun formatScheduleTime(epochSeconds: Long): String =
        scheduleTimeFormatter.get()?.format(Date(epochSeconds * 1000L)).orEmpty()

    fun formatAiringCountdown(secondsUntil: Long): String? {
        if (secondsUntil <= 0L) return null
        val days = secondsUntil / 86_400L
        val hours = (secondsUntil % 86_400L) / 3_600L
        val mins = (secondsUntil % 3_600L) / 60L
        return when {
            days > 0L -> "Airs in ${days}d ${hours}h"
            hours > 0L -> "Airs in ${hours}h ${mins}m"
            else -> "Airs in ${mins.coerceAtLeast(1)}m"
        }
    }

    fun todayStartEpochMs(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    /** Converts a UTC midnight date millis from DatePickerDialog into local midnight millis. */
    fun utcPickerMillisToLocalDayStart(utcMillis: Long): Long {
        val utcCal = Calendar.getInstance(utcZone).apply {
            timeInMillis = utcMillis
        }
        val localCal = Calendar.getInstance().apply {
            set(
                utcCal.get(Calendar.YEAR),
                utcCal.get(Calendar.MONTH),
                utcCal.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0,
            )
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    fun formatAirTime(airingAtEpochSec: Long): String =
        airTimeUsFormatter.get()?.format(Date(airingAtEpochSec * 1000L))
            ?: formatScheduleTime(airingAtEpochSec)

    fun formatAirTime12h(airingAtEpochSec: Long): String =
        airTime12hFormatter.get()?.format(Date(airingAtEpochSec * 1000L))
            ?: formatAirTime(airingAtEpochSec)

    fun formatScheduleCountdown(airingAtEpochSec: Long, nowEpochSec: Long): String {
        val diff = airingAtEpochSec - nowEpochSec
        if (diff <= 0L) return "Aired"
        val days = diff / 86_400L
        val hours = (diff % 86_400L) / 3_600L
        val minutes = (diff % 3_600L) / 60L
        return when {
            days > 0 -> "in ${days}d ${hours}h"
            hours > 0 -> "in ${hours}h ${minutes}m"
            minutes > 0 -> "in ${minutes}m"
            else -> "Airing now"
        }
    }
}
