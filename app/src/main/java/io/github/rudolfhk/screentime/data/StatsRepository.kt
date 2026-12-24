package io.github.rudolfhk.screentime.data

import io.github.rudolfhk.screentime.core.AppGroup
import io.github.rudolfhk.screentime.core.AppSession
import io.github.rudolfhk.screentime.core.Insight
import io.github.rudolfhk.screentime.core.InsightGenerator
import io.github.rudolfhk.screentime.core.TimeWindow
import io.github.rudolfhk.screentime.core.TimeWindowFilter
import io.github.rudolfhk.screentime.core.LogSession
import io.github.rudolfhk.screentime.core.SessionLog
import io.github.rudolfhk.screentime.core.DataGap
import io.github.rudolfhk.screentime.core.NotificationEvent
import io.github.rudolfhk.screentime.core.PeriodSelection
import io.github.rudolfhk.screentime.core.RangeKind
import io.github.rudolfhk.screentime.core.ScreenSession
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.core.StatsCalculator
import io.github.rudolfhk.screentime.core.StatsInput
import io.github.rudolfhk.screentime.core.StatsQuery
import io.github.rudolfhk.screentime.core.Summary
import io.github.rudolfhk.screentime.core.TimeRange
import io.github.rudolfhk.screentime.core.TimeRanges
import io.github.rudolfhk.screentime.core.TrackingPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What to compare the selected period with. */
enum class CompareMode(val label: String) {
    PREVIOUS("Previous period"),
    LAST_YEAR("Same period last year"),
    CUSTOM("Custom range"),
    NONE("No comparison"),
}

/** Everything that defines a statistics view. */
data class StatsRequest(
    val selection: PeriodSelection,
    val packages: Set<String>? = null,
    val category: Int? = null,
    /** Show only the apps of this group (takes precedence over [packages]). */
    val groupId: Long? = null,
    /** Restrict all numbers to this time of day. */
    val window: TimeWindow? = null,
    val compare: CompareMode = CompareMode.PREVIOUS,
    val compareStart: LocalDate? = null,
    val compareEnd: LocalDate? = null,
)

data class StatsBundle(
    val selection: PeriodSelection,
    val stats: Stats,
    val previous: Summary?,
    val apps: Map<String, AppInfoEntity>,
    val settings: Settings,
    val firstTrackedAt: Long?,
    /** The window the comparison numbers come from. */
    val previousRange: TimeRange? = null,
    /** True when the current period is still running and only its elapsed part is compared. */
    val partialComparison: Boolean = false,
    /** Tracking log: start/stop/backfill/gaps (all time) and syncs of the last 30 days, newest first. */
    val log: List<TrackingLogEntity> = emptyList(),
    /** Time per app in the previous period, for per-app change badges. */
    val previousApps: Map<String, Long> = emptyMap(),
    /** Every screen session with its apps – only filled for single-day ranges. */
    val sessionLog: List<LogSession> = emptyList(),
    /** Screen sessions (start, end, unlocked) – only filled for single-day ranges. */
    val timeline: List<Triple<Long, Long, Boolean>> = emptyList(),
    val request: StatsRequest = StatsRequest(selection),
    /** All user-defined app groups. */
    val groups: List<AppGroup> = emptyList(),
    val insights: List<Insight> = emptyList(),
)

data class TodaySnapshot(val screenTime: Long, val unlocks: Int, val goalMs: Long, val tracking: Boolean)

/** Reactive stats: recomputed whenever the underlying tables change (i.e. after each sync). */
class StatsRepository(private val db: AppDatabase, private val settingsStore: SettingsStore) {

    private val dao = db.usageDao()

    private data class Config(
        val goalMinutes: Int,
        val excluded: Set<String>,
        val firstTrackedAt: Long?,
        val settings: Settings,
        val groups: List<AppGroup>,
    )

    /** User-defined groups with their members. */
    val groups: Flow<List<AppGroup>> = combine(dao.groups(), dao.groupMembers()) { groups, members ->
        val byGroup = members.groupBy({ it.groupId }, { it.packageName })
        groups.map { AppGroup(it.id, it.name, byGroup[it.id].orEmpty().toSet(), it.goalMinutes * 60_000L, it.color) }
    }

    fun stats(selection: PeriodSelection, packages: Set<String>?, category: Int?): Flow<StatsBundle> =
        stats(StatsRequest(selection, packages, category))

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    fun stats(request: StatsRequest): Flow<StatsBundle> =
        combine(settingsStore.settings, dao.firstTrackedAt(), groups) { s, first, g -> Config(s.dailyGoalMinutes, s.excludedPackages, first, s, g) }
            .distinctUntilChanged { a, b ->
                a.goalMinutes == b.goalMinutes && a.excluded == b.excluded && a.firstTrackedAt == b.firstTrackedAt &&
                    a.settings.trackingEnabled == b.settings.trackingEnabled && a.settings.countNotifications == b.settings.countNotifications &&
                    a.groups == b.groups
            }
            .flatMapLatest { cfg ->
                val selection = request.selection
                val zone = ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val range = TimeRanges.resolve(selection, zone, cfg.firstTrackedAt ?: now, now)
                val (compareRange, partial) = compareRange(request, range, cfg.firstTrackedAt ?: now, zone, now)
                val packages = request.groupId?.let { id -> cfg.groups.firstOrNull { it.id == id }?.packages } ?: request.packages
                val compareFlow = compareRange?.let { inputFlow(it.start, it.end) } ?: flowOf(null)
                combine(inputFlow(range.start, range.end), compareFlow, dao.log(now - LOG_SYNC_WINDOW_MS)) { data, cmp, log -> Triple(data, cmp, log) }
                    // A sync writes several tables in one transaction and each table's query re-emits
                    // separately: wait for them to settle so the statistics are computed once per change.
                    .debounce(SETTLE_MS)
                    .map { (data, cmp, log) ->
                    val (raw, apps) = data
                    val window = request.window?.takeIf { !it.allDay }
                    val input = window?.let { TimeWindowFilter.apply(raw, it, range, zone) } ?: raw
                    val q = StatsQuery(
                        range = range,
                        zone = zone,
                        now = System.currentTimeMillis(),
                        packages = packages,
                        category = request.category,
                        excluded = cfg.excluded,
                        dailyGoalMs = cfg.goalMinutes * 60_000L,
                        groups = cfg.groups,
                    )
                    val stats = StatsCalculator.calculate(input, q)
                    val cmpRange = compareRange
                    val compareInput = if (cmp == null || cmpRange == null) null
                    else window?.let { TimeWindowFilter.apply(cmp.first, it, cmpRange, zone) } ?: cmp.first
                    val previous = compareInput?.let { StatsCalculator.summarize(it, q.copy(range = cmpRange!!)) }
                    val previousApps = compareInput?.let { StatsCalculator.appTotals(it, q.copy(range = cmpRange!!)) } ?: emptyMap()
                    StatsBundle(
                        selection = selection,
                        stats = stats,
                        previous = previous,
                        previousApps = previousApps,
                        previousRange = compareRange,
                        partialComparison = partial,
                        log = log,
                        apps = apps,
                        settings = cfg.settings,
                        firstTrackedAt = cfg.firstTrackedAt,
                        sessionLog = if (selection.kind == RangeKind.DAY) SessionLog.build(raw, range, cfg.excluded) else emptyList(),
                        timeline = if (selection.kind == RangeKind.DAY) {
                            raw.screenSessions
                                .filter { it.end > range.start && it.start < range.end }
                                .map { Triple(it.start, it.end, it.unlockAt != null) }
                        } else emptyList(),
                        request = request,
                        groups = cfg.groups,
                        insights = InsightGenerator.generate(
                            stats, previous, previousApps,
                            label = { pkg -> apps[pkg]?.label ?: pkg.substringAfterLast('.') },
                            goalMs = cfg.goalMinutes * 60_000L,
                        ),
                    )
                }
            }
            .flowOn(Dispatchers.Default)

    /** The comparison window for [request] and whether it was cut to the elapsed part of [range]. */
    private fun compareRange(request: StatsRequest, range: TimeRange, firstTracked: Long, zone: ZoneId, now: Long): Pair<TimeRange?, Boolean> {
        val full: TimeRange? = when (request.compare) {
            CompareMode.NONE -> null
            CompareMode.PREVIOUS -> TimeRanges.previous(request.selection)?.let { TimeRanges.resolve(it, zone, firstTracked, now) }
            CompareMode.LAST_YEAR -> if (request.selection.kind == RangeKind.ALL) null else TimeRange(
                Instant.ofEpochMilli(range.start).atZone(zone).minusYears(1).toInstant().toEpochMilli(),
                Instant.ofEpochMilli(range.end).atZone(zone).minusYears(1).toInstant().toEpochMilli(),
            )
            CompareMode.CUSTOM -> {
                val s = request.compareStart ?: return null to false
                val e = request.compareEnd ?: s
                TimeRanges.resolve(PeriodSelection(RangeKind.CUSTOM, s, s, e), zone, firstTracked, now)
            }
        }
        if (full == null) return null to false
        if (request.compare == CompareMode.CUSTOM) return full to false
        val cut = TimeRanges.comparablePrevious(range, full, now)
        return cut to (cut != full)
    }

    private fun inputFlow(from: Long, to: Long): Flow<Pair<StatsInput, Map<String, AppInfoEntity>>> {
        val sessions = combine(
            dao.screenSessions(from, to),
            dao.appSessions(from, to),
            dao.unlocks(from, to),
            dao.notifications(from, to),
            dao.serviceSessions(from, to),
        ) { screens, apps, unlocks, notifications, services ->
            Raw(screens, apps, unlocks, notifications, services)
        }
        return combine(sessions, dao.trackingPeriods(), dao.gaps(), dao.apps(), dao.categoryOverrides()) { q, periods, gaps, apps, overrides ->
            // The user's own categories replace Android's everywhere.
            val override = overrides.associate { it.packageName to it.category }
            val appMap = apps.associate { a -> a.packageName to (override[a.packageName]?.let { a.copy(category = it) } ?: a) }
            StatsInput(
                screenSessions = q.a.map { ScreenSession(it.start, it.end, it.unlockAt) },
                appSessions = q.b.map { AppSession(it.packageName, it.start, it.end) },
                unlocks = q.c,
                notifications = q.d.map { NotificationEvent(it.packageName, it.ts) },
                trackingPeriods = periods.map { TrackingPeriod(it.start, it.end, it.backfilled) },
                gaps = gaps.map { DataGap(it.start, it.end) },
                categories = appMap.mapValues { it.value.category } + override,
                serviceSessions = q.e.map { AppSession(it.packageName, it.start, it.end) },
            ) to appMap
        }
    }

    suspend fun todaySnapshot(): TodaySnapshot {
        val zone = ZoneId.systemDefault()
        val s = settingsStore.current()
        val bundle = stats(PeriodSelection(RangeKind.DAY, LocalDate.now(zone)), null, null).first()
        return TodaySnapshot(
            screenTime = bundle.stats.summary.screenTime,
            unlocks = bundle.stats.summary.unlocks,
            goalMs = s.dailyGoalMinutes * 60_000L,
            tracking = s.trackingEnabled,
        )
    }

    /** Whole-history stats for the CSV daily summary. */
    suspend fun allTime(): Stats {
        val now = System.currentTimeMillis()
        val first = dao.firstTrackedAt().first() ?: now
        val zone = ZoneId.systemDefault()
        val range: TimeRange = TimeRanges.resolve(PeriodSelection(RangeKind.ALL, LocalDate.now(zone)), zone, first, now)
        val (input, _) = inputFlow(range.start, range.end).first()
        val s = settingsStore.current()
        return StatsCalculator.calculate(
            input,
            StatsQuery(range, zone, now, excluded = s.excludedPackages, dailyGoalMs = s.dailyGoalMinutes * 60_000L),
        )
    }

    companion object {
        private const val LOG_SYNC_WINDOW_MS = 30 * 86_400_000L
        private const val SETTLE_MS = 120L
    }

    private data class Raw<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
