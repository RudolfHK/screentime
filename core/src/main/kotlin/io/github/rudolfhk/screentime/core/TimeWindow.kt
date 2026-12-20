package io.github.rudolfhk.screentime.core

import java.time.LocalDate
import java.time.ZoneId

/**
 * A daily time-of-day window, e.g. 09–17 or 22–06 (crossing midnight). [endHour] is exclusive;
 * start == end means the whole day.
 */
data class TimeWindow(val startHour: Int, val endHour: Int) {
    init {
        require(startHour in 0..23 && endHour in 0..24)
    }

    val allDay: Boolean get() = startHour == endHour % 24
    val hours: Int get() = if (allDay) 24 else ((endHour - startHour) + 24) % 24
    val crossesMidnight: Boolean get() = !allDay && startHour + hours > 24

    fun label(): String = if (allDay) "All day" else "${startHour.pad()}–${(endHour % 24).pad()}"

    private fun Int.pad() = toString().padStart(2, '0') + ":00"

    companion object {
        val MORNING = TimeWindow(6, 12)
        val WORK = TimeWindow(9, 17)
        val EVENING = TimeWindow(18, 23)
        val NIGHT = TimeWindow(23, 6)
        val PRESETS = listOf("Morning" to MORNING, "Work hours" to WORK, "Evening" to EVENING, "Night" to NIGHT)
    }
}

/** Restricts all usage data to the parts that fall into a daily time window. */
object TimeWindowFilter {

    /** The window's intervals for every local day overlapping [range]. */
    fun intervals(window: TimeWindow, range: TimeRange, zone: ZoneId): List<TimeRange> {
        if (window.allDay) return listOf(range)
        val out = ArrayList<TimeRange>()
        // Start a day early so a window crossing midnight into the first day is included.
        var d: LocalDate = TimeRanges.localDate(range.start, zone).minusDays(1)
        val last = TimeRanges.localDate(range.end - 1, zone)
        while (!d.isAfter(last)) {
            val startZ = d.atStartOfDay(zone).plusHours(window.startHour.toLong())
            val s = startZ.toInstant().toEpochMilli()
            val e = startZ.plusHours(window.hours.toLong()).toInstant().toEpochMilli()
            val cs = maxOf(s, range.start)
            val ce = minOf(e, range.end)
            if (ce > cs) out += TimeRange(cs, ce)
            d = d.plusDays(1)
        }
        return out
    }

    /**
     * Cuts sessions to the window. A session spanning the window's edge is split; the piece keeps
     * its unlock only if the unlock happened before the piece ends.
     */
    fun apply(input: StatsInput, window: TimeWindow, range: TimeRange, zone: ZoneId): StatsInput {
        if (window.allDay) return input
        val iv = intervals(window, range, zone) // sorted, non-overlapping
        val ends = LongArray(iv.size) { iv[it].end }
        /** Index of the first interval ending after [ts]. */
        fun firstAfter(ts: Long) = ends.binarySearch(ts).let { if (it >= 0) it + 1 else -it - 1 }
        fun inside(ts: Long): Boolean = firstAfter(ts).let { it < iv.size && ts >= iv[it].start }
        fun <T> pieces(start: Long, end: Long, make: (Long, Long) -> T): List<T> {
            val out = ArrayList<T>(1)
            var i = firstAfter(start)
            while (i < iv.size && iv[i].start < end) {
                val a = maxOf(start, iv[i].start)
                val b = minOf(end, iv[i].end)
                if (b > a) out += make(a, b)
                i++
            }
            return out
        }
        return input.copy(
            screenSessions = input.screenSessions.flatMap { s ->
                pieces(s.start, s.end) { a, b ->
                    ScreenSession(a, b, s.unlockAt?.takeIf { it < b }?.let { maxOf(it, a) })
                }
            },
            appSessions = input.appSessions.flatMap { a -> pieces(a.start, a.end) { s, e -> AppSession(a.packageName, s, e) } },
            serviceSessions = input.serviceSessions.flatMap { a -> pieces(a.start, a.end) { s, e -> AppSession(a.packageName, s, e) } },
            unlocks = input.unlocks.filter(::inside),
            notifications = input.notifications.filter { inside(it.timestamp) },
        )
    }
}
