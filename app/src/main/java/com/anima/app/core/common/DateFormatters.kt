package com.anima.app.core.common

import java.text.SimpleDateFormat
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

    private val utcMonthDayFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MMM d", Locale.US).apply {
                timeZone = utcZone
            }
    }

    private val localShortDateTimeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("MMM d · HH:mm", Locale.getDefault())
    }

    private val scheduleDayKeyFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }

    private val scheduleDayLabelFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    }

    private val scheduleTimeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("HH:mm", Locale.getDefault())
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
}
