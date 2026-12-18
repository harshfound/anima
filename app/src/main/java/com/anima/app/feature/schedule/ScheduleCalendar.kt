package com.anima.app.feature.schedule

import com.anima.app.core.common.DateFormatters
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class ScheduleFilter(val label: String) {
    ALL("All"),
    MY_LIST("My List"),
    UPCOMING("Upcoming"),
    AIRED("Aired"),
    DUB_READY("Dub"),
}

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

object ScheduleCalendar {
    private val shortDayFormatter = threadLocalFormat("EEE")
    private val fullDayFormatter = threadLocalFormat("EEEE, MMM d")
    private val dayOfMonthFormatter = threadLocalFormat("d")
    private val monthShortFormatter = threadLocalFormat("MMM")

    private fun threadLocalFormat(pattern: String): ThreadLocal<SimpleDateFormat> =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat = SimpleDateFormat(pattern, Locale.US)
        }

    fun buildWeekDays(nowMs: Long = System.currentTimeMillis()): List<ScheduleDayTab> =
        buildScheduleDays(
            anchorStartMs = DateFormatters.todayStartEpochMs(nowMs),
            dayCount = 7,
            nowMs = nowMs,
        )

    fun buildScheduleDays(
        anchorStartMs: Long = DateFormatters.todayStartEpochMs() - 86_400_000L,
        dayCount: Int = 14,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ScheduleDayTab> {
        val todayStartSec = DateFormatters.todayStartEpochMs(nowMs) / 1000L
        val cal = Calendar.getInstance().apply {
            timeInMillis = anchorStartMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayFmt = shortDayFormatter.get() ?: SimpleDateFormat("EEE", Locale.US)
        val fullFmt = fullDayFormatter.get() ?: SimpleDateFormat("EEEE, MMM d", Locale.US)
        val domFmt = dayOfMonthFormatter.get() ?: SimpleDateFormat("d", Locale.US)
        val monFmt = monthShortFormatter.get() ?: SimpleDateFormat("MMM", Locale.US)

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

    fun timeSlotFor(airingAtEpochSec: Long): ScheduleTimeSlot {
        val cal = Calendar.getInstance().apply { timeInMillis = airingAtEpochSec * 1000L }
        return when (cal.get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> ScheduleTimeSlot.MORNING
            in 12..16 -> ScheduleTimeSlot.AFTERNOON
            in 17..21 -> ScheduleTimeSlot.EVENING
            else -> ScheduleTimeSlot.LATE_NIGHT
        }
    }
}
