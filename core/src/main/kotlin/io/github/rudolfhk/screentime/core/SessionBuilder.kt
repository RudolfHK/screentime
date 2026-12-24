package io.github.rudolfhk.screentime.core

/**
 * Turns a raw stream of usage events into screen sessions, app sessions and unlocks.
 *
 * Sync model: every sync re-reads the system log from [BuildResult.nextQueryFrom] of the previous
 * run (the start of anything that was still open), so open sessions are emitted with a provisional
 * end of `until` and simply get replaced by the next sync (they are keyed by start time).
 *
 * App sessions: every app with at least one visible activity is "open", so two apps in split
 * screen, or a video in picture-in-picture next to another app, are both counted. When the log
 * contains activity-stopped events (Android 10+), a paused activity counts as visible until it is
 * stopped; without them an app ends at its pause as soon as another app comes to the front.
 */
object SessionBuilder {

    /** A pause followed by a stop within this time is a normal switch: the app ended at the pause. */
    const val STOP_GRACE_MS = 2_000L

    data class BuildResult(
        val screenSessions: List<ScreenSession>,
        val appSessions: List<AppSession>,
        val unlocks: List<Long>,
        /** Where the next sync should start reading so open sessions are rebuilt completely. */
        val nextQueryFrom: Long,
        /** Timestamp of the earliest event seen, or null if none. */
        val firstEventAt: Long?,
        /** The events contained activity-stopped events. */
        val stopEventsSeen: Boolean = false,
    )

    private class OpenApp(val start: Long) {
        /** activity class → pause time, or null while resumed. */
        val activities = HashMap<String, Long?>()
        val allPaused get() = activities.isNotEmpty() && activities.values.all { it != null }
        val lastPause get() = activities.values.filterNotNull().maxOrNull()
    }

    /**
     * @param events events in any order; they are sorted by timestamp (stable).
     * @param clipFrom nothing before this instant is reported (start of the tracking period).
     * @param until the instant the log was read up to; open sessions end here provisionally.
     * @param stopEventsKnown the device is known to report activity-stopped events. Otherwise this
     *   is detected from [events]; a window that happens to contain none would fall back to the
     *   older rules and could end the same session differently than the previous sync did.
     */
    fun build(events: List<RawEvent>, clipFrom: Long, until: Long, stopEventsKnown: Boolean = false): BuildResult {
        val sorted = events.filter { it.timestamp <= until }.sortedBy { it.timestamp }
        val stopsReported = stopEventsKnown || sorted.any { it.type == EventType.APP_STOPPED }

        val screens = ArrayList<ScreenSession>()
        val apps = ArrayList<AppSession>()
        val unlocks = ArrayList<Long>()

        var screenStart: Long? = null
        var unlockAt: Long? = null
        var implicitUnlock = false
        val open = LinkedHashMap<String, OpenApp>()
        var lastEventTs: Long? = null

        fun closeApp(pkg: String, end: Long) {
            val app = open.remove(pkg) ?: return
            if (end > app.start) apps += AppSession(pkg, app.start, end)
        }

        /** End of an app that is closed at [at] because the screen went off / the window ends. */
        fun endAt(app: OpenApp, at: Long): Long =
            if (app.allPaused && !stopsReported) minOf(app.lastPause ?: at, at) else at

        fun closeAllApps(at: Long) {
            for (pkg in open.keys.toList()) closeApp(pkg, endAt(open.getValue(pkg), at))
        }

        fun closeScreen(at: Long) {
            val start = screenStart ?: return
            if (at > start) screens += ScreenSession(start, at, unlockAt)
            screenStart = null
            unlockAt = null
            implicitUnlock = false
        }

        for (e in sorted) {
            val ts = e.timestamp
            when (e.type) {
                EventType.SCREEN_ON -> {
                    // A missing SCREEN_OFF means we lost an event; end the old session here.
                    closeAllApps(ts)
                    closeScreen(ts)
                    screenStart = ts
                }
                EventType.UNLOCK -> {
                    unlocks += ts
                    if (screenStart == null) screenStart = ts
                    if (unlockAt == null || implicitUnlock) unlockAt = ts
                    implicitUnlock = false
                }
                EventType.APP_RESUMED -> {
                    val pkg = e.packageName ?: continue
                    if (screenStart == null) {
                        // Log window started mid-session: an app in the foreground implies usage.
                        screenStart = ts
                        unlockAt = ts
                    } else if (unlockAt == null) {
                        // Devices without a lock screen never report KEYGUARD_HIDDEN: an app coming to
                        // the foreground still means the phone is in use. Replaced by a real unlock.
                        unlockAt = ts
                        implicitUnlock = true
                    }
                    if (!stopsReported) {
                        // Without stop events, an app whose activities are all paused has lost the
                        // foreground to this one: it ended at its pause.
                        for ((other, app) in open.entries.toList()) {
                            if (other != pkg && app.allPaused) closeApp(other, app.lastPause ?: ts)
                        }
                    }
                    open.getOrPut(pkg) { OpenApp(ts) }.activities[e.className ?: ""] = null
                }
                EventType.APP_PAUSED -> {
                    val app = e.packageName?.let { open[it] } ?: continue
                    app.activities[e.className ?: ""] = ts
                }
                EventType.APP_STOPPED -> {
                    val pkg = e.packageName ?: continue
                    val app = open[pkg] ?: continue
                    val cls = e.className ?: ""
                    val pausedAt = app.activities[cls]
                    if (cls !in app.activities) continue
                    app.activities.remove(cls)
                    if (app.activities.isEmpty()) {
                        // Stopped right after pausing = ordinary switch; much later = it stayed visible.
                        val end = if (pausedAt != null && ts - pausedAt <= STOP_GRACE_MS) pausedAt else ts
                        closeApp(pkg, end)
                    }
                }
                EventType.SCREEN_OFF, EventType.SHUTDOWN -> {
                    closeAllApps(ts)
                    closeScreen(ts)
                }
                EventType.STARTUP -> {
                    // Device rebooted without a shutdown event: close at the last thing we saw.
                    val at = lastEventTs ?: ts
                    closeAllApps(at)
                    closeScreen(at)
                }
                EventType.SERVICE_START, EventType.SERVICE_STOP -> Unit // see ServiceTracker
            }
            if (e.type != EventType.SERVICE_START && e.type != EventType.SERVICE_STOP) lastEventTs = ts
        }

        // Open sessions at the end of the window are provisional.
        var nextQueryFrom = until
        screenStart?.let { nextQueryFrom = minOf(nextQueryFrom, it) }
        for ((pkg, app) in open) {
            nextQueryFrom = minOf(nextQueryFrom, app.start)
            val end = endAt(app, until)
            if (end > app.start) apps += AppSession(pkg, app.start, end)
        }
        screenStart?.let { start -> if (until > start) screens += ScreenSession(start, until, unlockAt) }

        return BuildResult(
            screenSessions = screens.mapNotNull { it.clip(clipFrom) },
            appSessions = apps.mapNotNull { it.clip(clipFrom) }.sortedBy { it.start },
            unlocks = unlocks.filter { it >= clipFrom },
            nextQueryFrom = nextQueryFrom,
            firstEventAt = sorted.firstOrNull()?.timestamp,
            stopEventsSeen = stopsReported,
        )
    }

    private fun ScreenSession.clip(from: Long): ScreenSession? {
        if (end <= from) return null
        if (start >= from) return this
        return copy(start = from, unlockAt = unlockAt?.let { maxOf(it, from) })
    }

    private fun AppSession.clip(from: Long): AppSession? {
        if (end <= from) return null
        return if (start >= from) this else copy(start = from)
    }
}

/**
 * Background activity: foreground-service time per app. Unlike screen sessions these can run for
 * days, so instead of re-reading the log this keeps the open services as explicit state that the
 * caller persists between syncs, and only applies events newer than the last cursor.
 */
object ServiceTracker {

    /** An app with running foreground services, since [start]. */
    data class Open(val packageName: String, val start: Long, val services: Set<String>)

    data class Result(
        /** Finished sessions plus provisional ones for still-running services (end = until). */
        val sessions: List<ServiceSession>,
        val open: List<Open>,
    )

    fun apply(open: List<Open>, events: List<RawEvent>, cursor: Long, until: Long, clipFrom: Long): Result {
        val state = open.associateBy({ it.packageName }, { it.start to it.services.toMutableSet() }).toMutableMap()
        val out = ArrayList<ServiceSession>()
        var lastTs: Long? = null
        fun close(pkg: String, at: Long) {
            val (start, _) = state.remove(pkg) ?: return
            if (at > start) out += ServiceSession(pkg, start, at)
        }
        for (e in events.filter { it.timestamp > cursor && it.timestamp <= until }.sortedBy { it.timestamp }) {
            when (e.type) {
                EventType.SERVICE_START -> {
                    val pkg = e.packageName ?: continue
                    state.getOrPut(pkg) { e.timestamp to mutableSetOf() }.second += e.className ?: ""
                }
                EventType.SERVICE_STOP -> {
                    val pkg = e.packageName ?: continue
                    val entry = state[pkg] ?: continue
                    entry.second -= e.className ?: ""
                    if (entry.second.isEmpty() || e.className == null) close(pkg, e.timestamp)
                }
                EventType.SHUTDOWN -> state.keys.toList().forEach { close(it, e.timestamp) }
                EventType.STARTUP -> state.keys.toList().forEach { close(it, lastTs ?: e.timestamp) }
                else -> Unit
            }
            lastTs = e.timestamp
        }
        val provisional = state.map { (pkg, v) -> ServiceSession(pkg, v.first, until) }.filter { it.end > it.start }
        return Result(
            sessions = (out + provisional).mapNotNull { s ->
                when {
                    s.end <= clipFrom -> null
                    s.start < clipFrom -> s.copy(start = clipFrom)
                    else -> s
                }
            },
            open = state.map { (pkg, v) -> Open(pkg, v.first, v.second) },
        )
    }
}
