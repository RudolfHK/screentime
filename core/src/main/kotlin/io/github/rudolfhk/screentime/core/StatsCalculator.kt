package io.github.rudolfhk.screentime.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class StatsInput(
    val screenSessions: List<ScreenSession>,
    val appSessions: List<AppSession>,
    val unlocks: List<Long>,
    val notifications: List<NotificationEvent>,
    val trackingPeriods: List<TrackingPeriod>,
    val gaps: List<DataGap>,
    val categories: Map<String, Int> = emptyMap(),
    /** Foreground-service (background activity) sessions. */
    val serviceSessions: List<ServiceSession> = emptyList(),
)

data class StatsQuery(
    val range: TimeRange,
    val zone: ZoneId,
    val now: Long,
    /** Only these packages, or null for all. */
    val packages: Set<String>? = null,
    /** Only this category (see [AppCategories]), or null for all. */
    val category: Int? = null,
    val excluded: Set<String> = emptySet(),
    val dailyGoalMs: Long = 0,
    val granularity: Granularity? = null,
    /** User-defined app groups to report on. */
    val groups: List<AppGroup> = emptyList(),
)

/** A user-defined set of apps ("Work", "Doomscrolling") with an optional daily limit. */
data class AppGroup(
    val id: Long,
    val name: String,
    val packages: Set<String>,
    val goalMs: Long = 0,
    val color: Int = 0,
)

data class GroupUsage(
    val group: AppGroup,
    val total: Long,
    val launches: Int,
    /** Time per bucket of [Stats.buckets]. */
    val buckets: LongArray,
    /** Time per day of [Stats.days]. */
    val daily: LongArray,
    val avgPerDay: Long,
    val daysOverGoal: Int,
    /** Members that were used in the range. */
    val activeApps: Int,
)

/** Headline numbers, also computed for the previous period to show deltas. */
data class Summary(
    val screenTime: Long,
    val screenOnTime: Long,
    val unlocks: Int,
    val wakes: Int,
    val glances: Int,
    val notifications: Int,
    val avgSession: Long,
    val appTime: Long,
    val appLaunches: Int,
    /** Average screen time per tracked day. */
    val avgPerDay: Long,
    /** Days of the range on which tracking was on (the base of every per-day figure). */
    val trackedDays: Int = 0,
)

data class AppUsage(
    val packageName: String,
    val total: Long,
    val launches: Int,
    val avgSession: Long,
    val longestSession: Long,
    val notifications: Int,
    val lastUsed: Long?,
    val category: Int,
    /** Time per bucket of [Stats.buckets]. */
    val buckets: LongArray = LongArray(0),
    /** Launches per bucket of [Stats.buckets]. */
    val launchBuckets: IntArray = IntArray(0),
    /** Time per hour of day (0..23). */
    val hourly: LongArray = LongArray(24),
    val medianSession: Long = 0,
    val firstUsed: Long? = null,
    /** Number of calendar days in the range on which the app was used. */
    val activeDays: Int = 0,
    /** How often this was the first app opened after an unlock. */
    val firstAfterUnlock: Int = 0,
    /** Foreground-service time in the range (music, navigation, …). */
    val backgroundTime: Long = 0,
) {
    val peakHour: Int? get() = hourly.indices.maxByOrNull { hourly[it] }?.takeIf { hourly[it] > 0 }
}

data class CategoryUsage(val category: Int, val total: Long, val apps: Int)

data class Bucket(val start: Long, val end: Long, val screenTime: Long, val unlocks: Int, val appTime: Long, val notifications: Int = 0)

data class DayHabit(
    val date: LocalDate,
    val screenTime: Long,
    val unlocks: Int,
    /** Minutes after local midnight of the first unlock, or null. */
    val firstUseMinute: Int?,
    /** Minutes after local midnight of the last screen-off following an unlock that day. */
    val lastUseMinute: Int?,
    val appTime: Long = 0,
    val launches: Int = 0,
    /** Most used apps that day, (package, time), up to three. */
    val topApps: List<Pair<String, Long>> = emptyList(),
)

data class DistributionBin(val label: String, val maxMs: Long, val count: Int, val total: Long)

data class Coverage(
    /** Share of the elapsed part of the range that tracking was active (0..1). */
    val ratio: Double,
    val trackedMs: Long,
    val elapsedMs: Long,
    val untracked: List<TimeRange>,
    val dataGaps: List<DataGap>,
)

data class Stats(
    val range: TimeRange,
    val granularity: Granularity,
    val summary: Summary,
    val buckets: List<Bucket>,
    /** [weekday 0=Mon..6=Sun][hour] → screen time ms (or app time when filtered). */
    val heatmap: Array<LongArray>,
    val hourly: LongArray,
    val apps: List<AppUsage>,
    val categories: List<CategoryUsage>,
    val days: List<DayHabit>,
    val sessionDistribution: List<DistributionBin>,
    val medianSession: Long,
    val longestSession: Long,
    val medianGapBetweenUnlocks: Long,
    val longestBreak: TimeRange?,
    val nightTime: Long,
    val avgFirstUseMinute: Int?,
    val avgLastUseMinute: Int?,
    val daysOverGoal: Int,
    val coverage: Coverage,
    val filtered: Boolean,
    val insights: Insights = Insights(),
    val notifications: NotificationStats = NotificationStats(),
    val unlockBehaviour: UnlockBehaviour = UnlockBehaviour(),
    /** Usage of each group in [StatsQuery.groups]. Independent of the package / category filter. */
    val groups: List<GroupUsage> = emptyList(),
    /** Background activity per app, most first. */
    val background: List<BackgroundUsage> = emptyList(),
)

/** What happens after an unlock: which app comes first and which apps follow. */
data class UnlockBehaviour(
    /** Unlocked sessions that started in the range. */
    val sessions: Int = 0,
    /** Sessions in which no (non-excluded) app was opened: home screen, notifications, a glance. */
    val withoutApp: Int = 0,
    /** (package, how often it was the first app), most first. */
    val firstApps: List<Pair<String, Int>> = emptyList(),
    /** Most common sequences of the first (up to three) different apps, with counts. */
    val chains: List<Pair<List<String>, Int>> = emptyList(),
    val avgAppsPerSession: Double = 0.0,
    /** Median time from unlock to the first app. */
    val medianTimeToFirstApp: Long = 0,
)

data class BackgroundUsage(val packageName: String, val total: Long, val sessions: Int, val longest: Long)

/** Notification analysis. Includes apps that posted notifications but were never opened. */
data class NotificationStats(
    val total: Int = 0,
    /** (package, count), most first. */
    val byApp: List<Pair<String, Int>> = emptyList(),
    val hourly: IntArray = IntArray(24),
    val perDay: Double = 0.0,
    /** Share of notifications after which the app was opened within 10 minutes. */
    val openedWithin10Min: Double = 0.0,
    /** Notifications per opened app session (all included apps). */
    val perLaunch: Double = 0.0,
)

/** Derived day-level analysis for the "Patterns" view. */
data class Insights(
    /** Average usage per tracked day for Monday..Sunday (index 0 = Monday). */
    val weekdayAverages: LongArray = LongArray(7),
    val weekdayAvg: Long = 0,
    val weekendAvg: Long = 0,
    /** Busiest / quietest fully elapsed tracked day. */
    val busiestDay: DayHabit? = null,
    val quietestDay: DayHabit? = null,
    val trackedDays: Int = 0,
    val avgUnlocksPerDay: Double = 0.0,
    val screenTimePerUnlock: Long = 0,
    val sessions: Int = 0,
    val peakHour: Int? = null,
    /** Consecutive tracked days at or under the goal, ending with the most recent complete day. */
    val currentGoalStreak: Int = 0,
    val bestGoalStreak: Int = 0,
    /** Days of [Stats.days] that are over (all but a still-running today). They come first. */
    val completeDays: Int = 0,
)

object StatsCalculator {

    /** Night window used for "night-time usage": 23:00 – 05:00 local time. */
    val NIGHT_HOURS = setOf(23, 0, 1, 2, 3, 4)

    private val DIST_BINS = listOf(
        "<10s" to 10_000L,
        "10–30s" to 30_000L,
        "30s–1m" to 60_000L,
        "1–5m" to 5 * 60_000L,
        "5–15m" to 15 * 60_000L,
        "15–30m" to 30 * 60_000L,
        "30–60m" to 60 * 60_000L,
        ">1h" to Long.MAX_VALUE,
    )

    fun appIncluded(pkg: String, q: StatsQuery, categories: Map<String, Int>): Boolean {
        if (pkg in q.excluded) return false
        if (q.packages != null && pkg !in q.packages) return false
        if (q.category != null && (categories[pkg] ?: AppCategories.UNDEFINED) != q.category) return false
        return true
    }

    fun summarize(input: StatsInput, q: StatsQuery): Summary {
        val r = q.range
        var screenTime = 0L
        var screenOn = 0L
        var wakes = 0
        var glances = 0
        var unlockedSessions = 0
        for (s in input.screenSessions) {
            screenOn += overlap(s.start, s.end, r.start, r.end)
            s.unlockAt?.let { screenTime += overlap(it, s.end, r.start, r.end) }
            if (s.start in r) {
                wakes++
                if (s.unlockAt == null) glances++
            }
            if (s.unlockAt != null && s.unlockAt in r) unlockedSessions++
        }
        var appTime = 0L
        var launches = 0
        for (a in input.appSessions) {
            if (!appIncluded(a.packageName, q, input.categories)) continue
            appTime += overlap(a.start, a.end, r.start, r.end)
            if (a.start in r) launches++
        }
        val filtered = q.packages != null || q.category != null
        val notifications = input.notifications.count { it.timestamp in r && appIncluded(it.packageName, q, input.categories) }
        val trackedDays = trackedDays(input.trackingPeriods, r, q.zone, q.now)
        return Summary(
            screenTime = screenTime,
            screenOnTime = screenOn,
            unlocks = input.unlocks.count { it in r },
            wakes = wakes,
            glances = glances,
            notifications = notifications,
            avgSession = if (unlockedSessions > 0) screenTime / unlockedSessions else 0,
            appTime = appTime,
            appLaunches = launches,
            avgPerDay = if (trackedDays > 0) (if (filtered) appTime else screenTime) / trackedDays else 0,
            trackedDays = trackedDays,
        )
    }

    /** Time per included app in the query range (for per-app comparisons with another period). */
    fun appTotals(input: StatsInput, q: StatsQuery): Map<String, Long> {
        val out = HashMap<String, Long>()
        for (a in input.appSessions) {
            if (!appIncluded(a.packageName, q, input.categories)) continue
            val o = overlap(a.start, a.end, q.range.start, q.range.end)
            if (o > 0) out[a.packageName] = (out[a.packageName] ?: 0) + o
        }
        return out
    }

    fun calculate(input: StatsInput, q: StatsQuery): Stats {
        val r = q.range
        val zone = q.zone
        val filtered = q.packages != null || q.category != null
        val granularity = q.granularity ?: TimeRanges.granularityFor(r, zone)
        val bounds = TimeRanges.boundaries(r, granularity, zone)
        val nb = bounds.size - 1
        val bScreen = LongArray(nb)
        val bApp = LongArray(nb)
        val bUnlocks = IntArray(nb)

        val includedApps = input.appSessions.filter {
            appIncluded(it.packageName, q, input.categories) && it.end > r.start && it.start < r.end
        }
        val unlockedSessions = input.screenSessions
            .filter { it.unlockAt != null && it.end > r.start && it.unlockAt < r.end }
            .sortedBy { it.unlockAt }

        for (s in unlockedSessions) distribute(s.unlockAt!!, s.end, bounds, bScreen)
        for (a in includedApps) distribute(a.start, a.end, bounds, bApp)
        for (u in input.unlocks) bucketOf(u, bounds).takeIf { it >= 0 }?.let { bUnlocks[it]++ }

        // Notifications (also from apps that were never opened).
        val includedNotifications = input.notifications.filter { it.timestamp in r && appIncluded(it.packageName, q, input.categories) }
        val bNotif = IntArray(nb)
        val notifHourly = IntArray(24)
        for (n in includedNotifications) {
            bucketOf(n.timestamp, bounds).takeIf { it >= 0 }?.let { bNotif[it]++ }
            notifHourly[Instant.ofEpochMilli(n.timestamp).atZone(zone).hour]++
        }
        val buckets = (0 until nb).map { Bucket(bounds[it], bounds[it + 1], bScreen[it], bUnlocks[it], bApp[it], bNotif[it]) }

        // Heatmap & hour-of-day profile (screen time, or app time when a filter is active).
        val heat = Array(7) { LongArray(24) }
        val usageSpans: List<Pair<Long, Long>> =
            if (filtered) includedApps.map { it.start to it.end }
            else unlockedSessions.map { it.unlockAt!! to it.end }
        for ((s, e) in usageSpans) addToHeatmap(maxOf(s, r.start), minOf(e, r.end), zone, heat)
        val hourly = LongArray(24) { h -> heat.sumOf { it[h] } }
        val night = NIGHT_HOURS.sumOf { hourly[it] }

        // Per-app ranking.
        val notifByPkg = input.notifications.filter { it.timestamp in r }.groupingBy { it.packageName }.eachCount()
        val behaviour = unlockBehaviour(unlockedSessions.filter { it.unlockAt!! in r }, input.appSessions, q, filtered)
        val firstCounts = behaviour.firstApps.toMap()
        val background = input.serviceSessions
            .filter { appIncluded(it.packageName, q, input.categories) && it.end > r.start && it.start < r.end }
            .groupBy { it.packageName }
            .map { (pkg, l) ->
                val times = l.map { overlap(it.start, it.end, r.start, r.end) }
                BackgroundUsage(pkg, times.sum(), l.size, times.max())
            }
            .filter { it.total > 0 }
            .sortedByDescending { it.total }
        val backgroundByPkg = background.associate { it.packageName to it.total }
        val apps = includedApps.groupBy { it.packageName }.map { (pkg, list) ->
            val total = list.sumOf { overlap(it.start, it.end, r.start, r.end) }
            val launches = list.count { it.start in r }
            val appBuckets = LongArray(nb)
            val appLaunchBuckets = IntArray(nb)
            val appHeat = Array(7) { LongArray(24) }
            val activeDays = HashSet<LocalDate>()
            for (a in list) {
                distribute(a.start, a.end, bounds, appBuckets)
                bucketOf(a.start, bounds).takeIf { it >= 0 }?.let { appLaunchBuckets[it]++ }
                addToHeatmap(maxOf(a.start, r.start), minOf(a.end, r.end), zone, appHeat)
                if (a.start in r) activeDays += TimeRanges.localDate(a.start, zone)
            }
            val lengths = list.filter { it.start in r }.map { it.end - it.start }.sorted()
            AppUsage(
                packageName = pkg,
                total = total,
                launches = launches,
                avgSession = if (launches > 0) total / launches else total,
                longestSession = list.maxOf { overlap(it.start, it.end, r.start, r.end) },
                notifications = notifByPkg[pkg] ?: 0,
                lastUsed = list.maxOf { it.end },
                category = input.categories[pkg] ?: AppCategories.UNDEFINED,
                buckets = appBuckets,
                launchBuckets = appLaunchBuckets,
                hourly = LongArray(24) { h -> appHeat.sumOf { it[h] } },
                medianSession = median(lengths),
                firstUsed = list.minOf { maxOf(it.start, r.start) },
                activeDays = activeDays.size,
                firstAfterUnlock = firstCounts[pkg] ?: 0,
                backgroundTime = backgroundByPkg[pkg] ?: 0,
            )
        }.filter { it.total > 0 }.sortedByDescending { it.total }

        val categories = apps.groupBy { it.category }
            .map { (c, l) -> CategoryUsage(c, l.sumOf { it.total }, l.size) }
            .sortedByDescending { it.total }

        // Session-level analysis (device sessions, or app sessions when filtered).
        val sessionLengths: List<Long> =
            if (filtered) includedApps.filter { it.start in r }.map { it.end - it.start }
            else unlockedSessions.filter { it.unlockAt!! in r }.map { it.end - it.unlockAt!! }
        val sortedLengths = sessionLengths.sorted()
        val distribution = DIST_BINS.mapIndexed { i, (label, max) ->
            val min = if (i == 0) 0 else DIST_BINS[i - 1].second
            val inBin = sessionLengths.filter { it >= min && it < max }
            DistributionBin(label, max, inBin.size, inBin.sum())
        }

        // Gaps between uses: time between the end of one unlocked session and the next unlock.
        var longestBreak: TimeRange? = null
        val gaps = ArrayList<Long>()
        val gapSource = if (filtered) includedApps.sortedBy { it.start }.map { it.start to it.end }
        else unlockedSessions.map { it.unlockAt!! to it.end }
        for (i in 1 until gapSource.size) {
            val gs = gapSource[i - 1].second
            val ge = gapSource[i].first
            if (ge > gs && !spansUntracked(gs, ge, input.trackingPeriods)) {
                gaps += ge - gs
                if (longestBreak == null || ge - gs > longestBreak.duration) longestBreak = TimeRange(gs, ge)
            }
        }

        val days = dayHabits(input, unlockedSessions, includedApps, q, filtered)
        val trackedDayList = days.filter { isDayTracked(it.date, input.trackingPeriods, zone, q.now) }
        val firstUses = trackedDayList.mapNotNull { it.firstUseMinute }
        val lastUses = trackedDayList.mapNotNull { it.lastUseMinute }
        val daysOverGoal = if (q.dailyGoalMs > 0) trackedDayList.count { it.screenTime > q.dailyGoalMs } else 0
        val summary = summarize(input, q)
        val insights = insights(trackedDayList, summary, sessionLengths.size, hourly, q, filtered)

        return Stats(
            range = r,
            granularity = granularity,
            summary = summary,
            buckets = buckets,
            heatmap = heat,
            hourly = hourly,
            apps = apps,
            categories = categories,
            days = days,
            sessionDistribution = distribution,
            medianSession = median(sortedLengths),
            longestSession = sortedLengths.lastOrNull() ?: 0,
            medianGapBetweenUnlocks = median(gaps.sorted()),
            longestBreak = longestBreak,
            nightTime = night,
            avgFirstUseMinute = firstUses.takeIf { it.isNotEmpty() }?.average()?.toInt(),
            avgLastUseMinute = lastUses.takeIf { it.isNotEmpty() }?.average()?.toInt(),
            daysOverGoal = daysOverGoal,
            coverage = coverage(input.trackingPeriods, input.gaps, r, q.now),
            notifications = notificationStats(includedNotifications, includedApps, notifHourly, days.size),
            unlockBehaviour = behaviour,
            groups = groupUsage(input, q, bounds, days),
            background = background,
            filtered = filtered,
            insights = insights,
        )
    }

    /**
     * For each unlocked session: the apps opened in it, in order. Excluded apps (launcher, keyboard,
     * …) are skipped so the "first app" is the first real one. With a package filter, only sessions
     * whose first app is a filtered one count towards [UnlockBehaviour.firstApps].
     */
    private fun unlockBehaviour(sessions: List<ScreenSession>, allApps: List<AppSession>, q: StatsQuery, filtered: Boolean): UnlockBehaviour {
        if (sessions.isEmpty()) return UnlockBehaviour()
        val apps = allApps.filter { it.packageName !in q.excluded }.sortedBy { it.start }
        val starts = apps.map { it.start }.toLongArray()
        val firsts = HashMap<String, Int>()
        val chains = HashMap<List<String>, Int>()
        val delays = ArrayList<Long>()
        var withoutApp = 0
        var appCount = 0
        for (s in sessions) {
            val from = s.unlockAt!! - 1_000 // an app resumed together with the unlock still counts
            var i = starts.binarySearch(from).let { if (it >= 0) it else -it - 1 }
            val seq = ArrayList<String>()
            var distinct = 0
            while (i < apps.size && apps[i].start < s.end) {
                val pkg = apps[i].packageName
                if (seq.isEmpty()) delays += (apps[i].start - s.unlockAt).coerceAtLeast(0)
                if (pkg !in seq) {
                    distinct++
                    if (seq.size < 3) seq += pkg
                }
                i++
            }
            appCount += distinct
            if (seq.isEmpty()) {
                withoutApp++
                continue
            }
            firsts.merge(seq.first(), 1, Int::plus)
            if (seq.size >= 2) chains.merge(seq, 1, Int::plus)
        }
        val firstApps = firsts.entries
            .filter { !filtered || q.packages == null || it.key in q.packages }
            .sortedByDescending { it.value }.map { it.key to it.value }
        return UnlockBehaviour(
            sessions = sessions.size,
            withoutApp = withoutApp,
            firstApps = firstApps,
            chains = chains.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value },
            avgAppsPerSession = appCount.toDouble() / sessions.size,
            medianTimeToFirstApp = median(delays.sorted()),
        )
    }

    private fun groupUsage(input: StatsInput, q: StatsQuery, bounds: LongArray, days: List<DayHabit>): List<GroupUsage> {
        if (q.groups.isEmpty()) return emptyList()
        val r = q.range
        val nb = bounds.size - 1
        val dayBounds = if (days.isEmpty()) LongArray(0) else LongArray(days.size + 1) { i ->
            if (i < days.size) TimeRanges.startOfDay(days[i].date, q.zone)
            else TimeRanges.startOfDay(days.last().date.plusDays(1), q.zone)
        }
        val completeDays = days.count { TimeRanges.dayRange(it.date, q.zone).end <= q.now }
        val byPkg = input.appSessions.filter { it.packageName !in q.excluded && it.end > r.start && it.start < r.end }
            .groupBy { it.packageName }
        return q.groups.map { g ->
            val sessions = g.packages.flatMap { byPkg[it].orEmpty() }
            val buckets = LongArray(nb)
            val daily = LongArray(maxOf(dayBounds.size - 1, 0))
            for (a in sessions) {
                distribute(a.start, a.end, bounds, buckets)
                if (dayBounds.size > 1) distribute(a.start, a.end, dayBounds, daily)
            }
            GroupUsage(
                group = g,
                total = buckets.sum(),
                launches = sessions.count { it.start in r },
                buckets = buckets,
                daily = daily,
                // Finished days only: today's partial total would make the group look under its limit.
                avgPerDay = daily.take(completeDays).let { if (it.isNotEmpty()) it.sum() / it.size else if (daily.isNotEmpty()) daily.sum() / daily.size else 0 },
                daysOverGoal = if (g.goalMs > 0) daily.count { it > g.goalMs } else 0,
                activeApps = sessions.map { it.packageName }.distinct().size,
            )
        }.sortedByDescending { it.total }
    }

    private fun notificationStats(
        notifications: List<NotificationEvent>,
        apps: List<AppSession>,
        hourly: IntArray,
        days: Int,
    ): NotificationStats {
        if (notifications.isEmpty()) return NotificationStats(hourly = hourly)
        val startsByPkg = apps.groupBy { it.packageName }.mapValues { (_, l) -> l.map { it.start }.sorted().toLongArray() }
        val window = 10 * 60_000L
        val opened = notifications.count { n ->
            val starts = startsByPkg[n.packageName] ?: return@count false
            val i = starts.binarySearch(n.timestamp).let { if (it >= 0) it else -it - 1 }
            i < starts.size && starts[i] - n.timestamp <= window
        }
        val launches = apps.size
        return NotificationStats(
            total = notifications.size,
            byApp = notifications.groupingBy { it.packageName }.eachCount().entries
                .sortedByDescending { it.value }.map { it.key to it.value },
            hourly = hourly,
            perDay = if (days > 0) notifications.size.toDouble() / days else 0.0,
            openedWithin10Min = opened.toDouble() / notifications.size,
            perLaunch = if (launches > 0) notifications.size.toDouble() / launches else 0.0,
        )
    }

    private fun insights(
        days: List<DayHabit>,
        summary: Summary,
        sessions: Int,
        hourly: LongArray,
        q: StatsQuery,
        filtered: Boolean,
    ): Insights {
        val complete = days.filter { TimeRanges.dayRange(it.date, q.zone).end <= q.now }
        // Averages use finished days only: today's partial total would drag its weekday down.
        val basis = complete.ifEmpty { days }
        val byWeekday = Array(7) { ArrayList<Long>() }
        basis.forEach { byWeekday[it.date.dayOfWeek.value - 1] += it.screenTime }
        val weekdayAverages = LongArray(7) { i -> byWeekday[i].takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0 }
        val weekdays = basis.filter { it.date.dayOfWeek.value <= 5 }.map { it.screenTime }
        val weekend = basis.filter { it.date.dayOfWeek.value > 5 }.map { it.screenTime }

        var current = 0
        var best = 0
        var run = 0
        if (q.dailyGoalMs > 0) {
            for (d in complete) {
                if (d.screenTime <= q.dailyGoalMs) {
                    run++
                    best = maxOf(best, run)
                } else run = 0
            }
            current = run
        }
        val total = if (filtered) summary.appTime else summary.screenTime
        return Insights(
            weekdayAverages = weekdayAverages,
            weekdayAvg = weekdays.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0,
            weekendAvg = weekend.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0,
            busiestDay = complete.filter { it.screenTime > 0 }.maxByOrNull { it.screenTime },
            quietestDay = complete.minByOrNull { it.screenTime },
            trackedDays = days.size,
            avgUnlocksPerDay = if (days.isNotEmpty()) summary.unlocks.toDouble() / days.size else 0.0,
            screenTimePerUnlock = if (summary.unlocks > 0) total / summary.unlocks else 0,
            sessions = sessions,
            peakHour = hourly.indices.maxByOrNull { hourly[it] }?.takeIf { hourly[it] > 0 },
            currentGoalStreak = current,
            bestGoalStreak = best,
            completeDays = complete.size,
        )
    }

    /** Per-day figures in one pass over the data (O(sessions + days), not O(sessions × days)). */
    private fun dayHabits(
        input: StatsInput,
        unlocked: List<ScreenSession>,
        apps: List<AppSession>,
        q: StatsQuery,
        filtered: Boolean,
    ): List<DayHabit> {
        val zone = q.zone
        val firstDay = TimeRanges.localDate(q.range.start, zone)
        val lastDay = TimeRanges.localDate(minOf(q.range.end, maxOf(q.now, q.range.start + 1)) - 1, zone)
        if (lastDay.isBefore(firstDay)) return emptyList()
        val bounds = TimeRanges.boundaries(
            TimeRange(TimeRanges.startOfDay(firstDay, zone), TimeRanges.startOfDay(lastDay.plusDays(1), zone)),
            Granularity.DAY, zone,
        )
        val n = bounds.size - 1
        val time = LongArray(n)
        val unlocks = IntArray(n)
        val launches = IntArray(n)
        val first = LongArray(n) { Long.MAX_VALUE }
        val last = LongArray(n) { Long.MIN_VALUE }
        val perApp = Array(n) { HashMap<String, Long>() }

        if (filtered) apps.forEach { distribute(it.start, it.end, bounds, time) }
        else unlocked.forEach { distribute(it.unlockAt!!, it.end, bounds, time) }
        input.unlocks.forEach { u -> bucketOf(u, bounds).takeIf { it >= 0 }?.let { unlocks[it]++ } }

        fun mark(i: Int, s: Long, e: Long) {
            if (i < 0) return
            first[i] = minOf(first[i], s)
            last[i] = maxOf(last[i], e)
        }
        if (filtered) apps.forEach { mark(bucketOf(it.start, bounds), it.start, it.end) }
        else unlocked.forEach { mark(bucketOf(it.unlockAt!!, bounds), it.unlockAt, it.end) }

        for (a in apps) {
            bucketOf(a.start, bounds).takeIf { it >= 0 }?.let { launches[it]++ }
            var i = bucketOf(maxOf(a.start, bounds.first()), bounds)
            while (i in 0 until n && bounds[i] < a.end) {
                val o = overlap(a.start, a.end, bounds[i], bounds[i + 1])
                if (o > 0) perApp[i].merge(a.packageName, o, Long::plus)
                i++
            }
        }

        return (0 until n).map { i ->
            DayHabit(
                date = TimeRanges.localDate(bounds[i], zone),
                screenTime = time[i],
                unlocks = unlocks[i],
                firstUseMinute = first[i].takeIf { it != Long.MAX_VALUE }?.let { minuteOfDay(it, bounds[i]) },
                lastUseMinute = last[i].takeIf { it != Long.MIN_VALUE }?.let { minuteOfDay(it, bounds[i]) },
                appTime = perApp[i].values.sum(),
                launches = launches[i],
                topApps = perApp[i].entries.sortedByDescending { it.value }.take(3).map { it.key to it.value },
            )
        }
    }

    private fun minuteOfDay(ts: Long, dayStart: Long) = ((ts - dayStart) / 60_000L).toInt()

    private fun addToHeatmap(s: Long, e: Long, zone: ZoneId, heat: Array<LongArray>) {
        if (e <= s) return
        var t = Instant.ofEpochMilli(s).atZone(zone)
        var cur = s
        while (cur < e) {
            val hourEnd = t.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
            val segEnd = minOf(hourEnd, e)
            val dow = t.dayOfWeek.value - DayOfWeek.MONDAY.value
            heat[dow][t.hour] += segEnd - cur
            cur = segEnd
            t = Instant.ofEpochMilli(cur).atZone(zone)
        }
    }

    private fun median(sorted: List<Long>): Long = when {
        sorted.isEmpty() -> 0
        sorted.size % 2 == 1 -> sorted[sorted.size / 2]
        else -> (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    }

    private fun spansUntracked(s: Long, e: Long, periods: List<TrackingPeriod>): Boolean =
        periods.isNotEmpty() && periods.none { p -> p.start <= s && (p.end ?: Long.MAX_VALUE) >= e }

    private fun isDayTracked(date: LocalDate, periods: List<TrackingPeriod>, zone: ZoneId, now: Long): Boolean {
        val dr = TimeRanges.dayRange(date, zone)
        return periods.any { overlap(it.start, it.end ?: now, dr.start, dr.end) > 0 }
    }

    fun trackedDays(periods: List<TrackingPeriod>, r: TimeRange, zone: ZoneId, now: Long): Int {
        var d = TimeRanges.localDate(r.start, zone)
        val last = TimeRanges.localDate(minOf(r.end, maxOf(now, r.start + 1)) - 1, zone)
        var n = 0
        while (!d.isAfter(last)) {
            if (isDayTracked(d, periods, zone, now)) n++
            d = d.plusDays(1)
        }
        return n
    }

    fun coverage(periods: List<TrackingPeriod>, gaps: List<DataGap>, r: TimeRange, now: Long): Coverage {
        val elapsedEnd = minOf(r.end, now)
        val elapsed = (elapsedEnd - r.start).coerceAtLeast(0)
        // Merge tracked intervals within the range, minus data gaps.
        val tracked = periods.map { maxOf(it.start, r.start) to minOf(it.end ?: now, elapsedEnd) }
            .filter { it.second > it.first }
            .sortedBy { it.first }
        val merged = ArrayList<Pair<Long, Long>>()
        for (iv in tracked) {
            if (merged.isNotEmpty() && iv.first <= merged.last().second) {
                merged[merged.lastIndex] = merged.last().first to maxOf(merged.last().second, iv.second)
            } else merged += iv
        }
        val gapsIn = gaps.filter { it.end > r.start && it.start < elapsedEnd }
        val gapMs = gapsIn.sumOf { g -> merged.sumOf { overlap(g.start, g.end, it.first, it.second) } }
        val trackedMs = (merged.sumOf { it.second - it.first } - gapMs).coerceAtLeast(0)
        val untracked = ArrayList<TimeRange>()
        var cursor = r.start
        for ((s, e) in merged) {
            if (s > cursor) untracked += TimeRange(cursor, s)
            cursor = maxOf(cursor, e)
        }
        if (cursor < elapsedEnd) untracked += TimeRange(cursor, elapsedEnd)
        return Coverage(
            ratio = if (elapsed > 0) trackedMs.toDouble() / elapsed else 0.0,
            trackedMs = trackedMs,
            elapsedMs = elapsed,
            untracked = untracked,
            dataGaps = gapsIn,
        )
    }
}

/** Mirrors `android.content.pm.ApplicationInfo.CATEGORY_*` values. */
object AppCategories {
    const val UNDEFINED = -1
    const val GAME = 0
    const val AUDIO = 1
    const val VIDEO = 2
    const val IMAGE = 3
    const val SOCIAL = 4
    const val NEWS = 5
    const val MAPS = 6
    const val PRODUCTIVITY = 7
    const val ACCESSIBILITY = 8

    val all = listOf(SOCIAL, VIDEO, GAME, AUDIO, IMAGE, NEWS, MAPS, PRODUCTIVITY, ACCESSIBILITY, UNDEFINED)

    fun label(category: Int): String = when (category) {
        GAME -> "Games"
        AUDIO -> "Music & audio"
        VIDEO -> "Video"
        IMAGE -> "Photos"
        SOCIAL -> "Social"
        NEWS -> "News"
        MAPS -> "Maps & travel"
        PRODUCTIVITY -> "Productivity"
        ACCESSIBILITY -> "Accessibility"
        else -> "Other"
    }
}
