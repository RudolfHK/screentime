package io.github.rudolfhk.screentime.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Moving averages and the overall direction of a daily series. */
object Trend {

    /** Trailing moving average; the first values average over what is available so far. */
    fun movingAverage(values: List<Long>, window: Int): List<Long> {
        require(window > 0)
        val out = ArrayList<Long>(values.size)
        var sum = 0L
        for (i in values.indices) {
            sum += values[i]
            if (i >= window) sum -= values[i - window]
            out += sum / minOf(i + 1, window)
        }
        return out
    }

    /**
     * Change of the least-squares line from the first to the last day, relative to the mean
     * (e.g. -0.12 = the fitted trend fell by 12 % of the average over the period).
     * Null with fewer than 7 values or no usage.
     */
    fun relativeChange(values: List<Long>): Double? {
        val n = values.size
        if (n < 7) return null
        val mean = values.average()
        if (mean <= 0) return null
        val xMean = (n - 1) / 2.0
        var num = 0.0
        var den = 0.0
        values.forEachIndexed { i, v ->
            num += (i - xMean) * (v - mean)
            den += (i - xMean) * (i - xMean)
        }
        val slope = num / den
        return slope * (n - 1) / mean
    }
}

enum class InsightKind { GOOD, BAD, NEUTRAL }

/** A one-line observation about the selected period, most important first. */
data class Insight(val kind: InsightKind, val text: String, val priority: Int)

/**
 * Turns the computed statistics into short plain-language observations. Pure function of the
 * numbers, so it is fully testable; [label] maps package names to app names.
 */
object InsightGenerator {

    fun generate(
        stats: Stats,
        previous: Summary?,
        previousApps: Map<String, Long>,
        label: (String) -> String,
        goalMs: Long,
        max: Int = 6,
    ): List<Insight> {
        val out = ArrayList<Insight>()
        val s = stats.summary
        val total = if (stats.filtered) s.appTime else s.screenTime
        if (total <= 0) return emptyList()
        fun pct(x: Double) = "${(abs(x) * 100).roundToInt()} %"

        // 1. Change against the comparison period – per tracked day, so a comparison period that
        //    was only partly tracked (or is shorter) doesn't distort the result.
        val days = s.trackedDays.coerceAtLeast(1)
        val prevDays = previous?.trackedDays ?: 0
        if (previous != null && prevDays > 0) {
            val prev = if (stats.filtered) previous.appTime else previous.screenTime
            val nowPerDay = total.toDouble() / days
            val prevPerDay = prev.toDouble() / prevDays
            if (prevPerDay > 0) {
                val ch = (nowPerDay - prevPerDay) / prevPerDay
                if (abs(ch) >= 0.1) {
                    out += Insight(
                        if (ch < 0) InsightKind.GOOD else InsightKind.BAD,
                        "${if (stats.filtered) "App time" else "Screen time"} per day is ${pct(ch)} ${if (ch < 0) "lower" else "higher"} than in the comparison period.",
                        100,
                    )
                }
            }
            if (!stats.filtered && previous.unlocks > 0) {
                val ch = (s.unlocks.toDouble() / days - previous.unlocks.toDouble() / prevDays) / (previous.unlocks.toDouble() / prevDays)
                if (abs(ch) >= 0.15) {
                    out += Insight(
                        if (ch < 0) InsightKind.GOOD else InsightKind.BAD,
                        "You unlock your phone ${pct(ch)} ${if (ch < 0) "less" else "more"} often per day.",
                        80,
                    )
                }
            }
        }

        // 2. Biggest riser among apps (per day, scaled to this period's length).
        if (previous != null && prevDays > 0 && previousApps.isNotEmpty()) {
            val scale = days.toDouble() / prevDays
            val riser = stats.apps
                .map { it to (it.total - ((previousApps[it.packageName] ?: 0) * scale).toLong()) }
                .filter { (a, d) -> d >= 30 * 60_000L && (previousApps[a.packageName] ?: 0) * scale * 1.5 < a.total }
                .maxByOrNull { it.second }
            if (riser != null) {
                out += Insight(InsightKind.BAD, "${label(riser.first.packageName)} grew the most: +${Format.duration(riser.second / days)} per day compared with before.", 75)
            }
        }

        // 3. Dominant app.
        val appTotal = stats.apps.sumOf { it.total }
        stats.apps.firstOrNull()?.let { top ->
            val share = top.total.toDouble() / appTotal.coerceAtLeast(1)
            if (!stats.filtered && share >= 0.3) {
                out += Insight(InsightKind.NEUTRAL, "${label(top.packageName)} takes ${pct(share)} of your app time.", 70)
            }
        }

        // 4. What unlocks lead to.
        val b = stats.unlockBehaviour
        if (!stats.filtered && b.sessions >= 10) {
            b.firstApps.firstOrNull()?.let { (pkg, n) ->
                val share = n.toDouble() / b.sessions
                if (share >= 0.25) out += Insight(InsightKind.NEUTRAL, "After ${pct(share)} of unlocks, ${label(pkg)} is the first app you open.", 65)
            }
            val checking = b.withoutApp.toDouble() / b.sessions
            if (checking >= 0.2) {
                out += Insight(InsightKind.NEUTRAL, "${pct(checking)} of unlocks open no app at all – just checking the phone.", 55)
            }
        }

        // 5. Quick checks vs. long sessions.
        val sessions = stats.sessionDistribution.sumOf { it.count }
        if (sessions >= 10) {
            val quick = stats.sessionDistribution.take(3).sumOf { it.count }.toDouble() / sessions
            if (quick >= 0.4) out += Insight(InsightKind.NEUTRAL, "${pct(quick)} of sessions are under a minute: many quick checks.", 50)
            val allTime = stats.sessionDistribution.sumOf { it.total }.coerceAtLeast(1)
            val long = stats.sessionDistribution.drop(5).sumOf { it.total }.toDouble() / allTime
            if (long >= 0.5) out += Insight(InsightKind.NEUTRAL, "${pct(long)} of the time is spent in sessions longer than 15 minutes.", 50)
        }

        // 6. Weekend vs. weekdays.
        val i = stats.insights
        if (stats.days.size >= 7 && i.weekdayAvg > 0 && i.weekendAvg > 0) {
            val diff = (i.weekendAvg - i.weekdayAvg).toDouble() / i.weekdayAvg
            if (abs(diff) >= 0.2) {
                out += Insight(InsightKind.NEUTRAL, "Weekends: ${pct(diff)} ${if (diff > 0) "more" else "less"} use per day than weekdays.", 45)
            }
        }

        // 7. Night use.
        val night = stats.nightTime.toDouble() / total
        if (night >= 0.1) out += Insight(InsightKind.BAD, "${pct(night)} of the use happens at night (23:00 – 05:00).", 60)

        // 8. Trend within the period.
        // Finished days only: today's partial total would always tilt the line downwards.
        Trend.relativeChange(stats.days.take(i.completeDays).map { if (stats.filtered) it.appTime else it.screenTime })?.let { ch ->
            if (abs(ch) >= 0.15) {
                out += Insight(
                    if (ch < 0) InsightKind.GOOD else InsightKind.BAD,
                    "Daily use is trending ${if (ch < 0) "down" else "up"} (${if (ch < 0) "−" else "+"}${pct(ch)} over the period).",
                    85,
                )
            }
        }

        // 9. Goal.
        if (goalMs > 0 && !stats.filtered && stats.days.size >= 3) {
            if (i.currentGoalStreak >= 3) out += Insight(InsightKind.GOOD, "${i.currentGoalStreak} days in a row within your daily goal.", 90)
            else if (stats.daysOverGoal * 2 > stats.days.size) {
                out += Insight(InsightKind.BAD, "Over your daily goal on ${stats.daysOverGoal} of ${stats.days.size} days.", 88)
            }
        }

        // 10. Notification-heavy app.
        val n = stats.notifications
        n.byApp.firstOrNull()?.let { (pkg, count) ->
            if (n.total >= 20 && count.toDouble() / n.total >= 0.3) {
                out += Insight(InsightKind.NEUTRAL, "${label(pkg)} sends ${pct(count.toDouble() / n.total)} of all notifications.", 40)
            }
        }

        // 11. Groups over their limit.
        stats.groups.filter { it.group.goalMs > 0 && it.daysOverGoal > 0 }.maxByOrNull { it.daysOverGoal }?.let { g ->
            out += Insight(InsightKind.BAD, "\"${g.group.name}\" was over its daily limit on ${g.daysOverGoal} of ${g.daily.size} days.", 87)
        }

        return out.sortedByDescending { it.priority }.take(max)
    }
}
