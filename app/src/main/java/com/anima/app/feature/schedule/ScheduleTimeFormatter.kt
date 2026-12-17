package com.anima.app.feature.schedule

import com.anima.app.core.common.DateFormatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class ScheduleTimeSlot(val label: String, val rangeLabel: String) {
    MORNING("Morning", "05:00 – 11:59"),
    AFTERNOON("Afternoon", "12:00 – 16:59"),
    EVENING("Evening", "17:00 – 21:59"),
    LATE_NIGHT("Late Night", "22:00 – 04:59"),
}

data class ScheduleDayTab(
    val dayIndex: Int,
    val shortLabel: String,
    val fullLabel: String,
    val startEpochSec: Long,
    val endEpochSec: Long,
    val dayOfMonth: String = "",
    val monthShort: String = "",
    val isToday: Boolean = false,
)

object ScheduleTimeFormatter {
    private val shortDayFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("EEE", Locale.US)
    }

    private val fullDayFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("EEEE, MMM d", Locale.US)
    }

    private val dayOfMonthFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("d", Locale.US)
    }

    private val monthShortFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM", Locale.US)
    }

    private val airTimeUsFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm", Locale.US)
    }

    private val airTime12hFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("h:mm a", Locale.US)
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

    /** Builds the classic 7-day Today..+6 list (kept compatible with unit tests). */
    fun buildWeekDays(nowMs: Long = System.currentTimeMillis()): List<ScheduleDayTab> =
        buildScheduleDays(
            anchorStartMs = todayStartEpochMs(nowMs),
            dayCount = 7,
            nowMs = nowMs,
        )

    /** Builds a multi-day horizon (default 14 days starting yesterday through +12 days). */
    fun buildScheduleDays(
        anchorStartMs: Long = todayStartEpochMs() - 86_400_000L,
        dayCount: Int = 14,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ScheduleDayTab> {
        val todayStartSec = todayStartEpochMs(nowMs) / 1000L
        val cal = Calendar.getInstance().apply {
            timeInMillis = anchorStartMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayFmt = shortDayFormatter.get()!!
        val fullFmt = fullDayFormatter.get()!!
        val domFmt = dayOfMonthFormatter.get()!!
        val monFmt = monthShortFormatter.get()!!

        return (0 until dayCount).map { offset ->
            val startSec = cal.timeInMillis / 1000L
            val endSec = startSec + 86_400L - 1L
            val date = cal.time
            val isToday = startSec == todayStartSec
            val isTomorrow = startSec == todayStartSec + 86_400L
            val isYesterday = startSec == todayStartSec - 86_400L
            val short = when {
                isToday -> "Today"
                isTomorrow -> "Tmrw"
                isYesterday -> "Yest"
                else -> dayFmt.format(date)
            }
            val tab = ScheduleDayTab(
                dayIndex = offset,
                shortLabel = short,
                fullLabel = fullFmt.format(date),
                startEpochSec = startSec,
                endEpochSec = endSec,
                dayOfMonth = domFmt.format(date),
                monthShort = monFmt.format(date),
                isToday = isToday,
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
            tab
        }
    }

    /** Converts a UTC midnight date millis from DatePickerDialog into local midnight millis. */
    fun utcPickerMillisToLocalDayStart(utcMillis: Long): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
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
            ?: DateFormatters.formatScheduleTime(airingAtEpochSec)

    fun formatAirTime12h(airingAtEpochSec: Long): String =
        airTime12hFormatter.get()?.format(Date(airingAtEpochSec * 1000L))
            ?: formatAirTime(airingAtEpochSec)

    fun timeSlotFor(airingAtEpochSec: Long): ScheduleTimeSlot {
        val cal = Calendar.getInstance().apply { timeInMillis = airingAtEpochSec * 1000L }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> ScheduleTimeSlot.MORNING
            in 12..16 -> ScheduleTimeSlot.AFTERNOON
            in 17..21 -> ScheduleTimeSlot.EVENING
            else -> ScheduleTimeSlot.LATE_NIGHT
        }
    }

    fun formatCountdown(airingAtEpochSec: Long, nowEpochSec: Long): String {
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
