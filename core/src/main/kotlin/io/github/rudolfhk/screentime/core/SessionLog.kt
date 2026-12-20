package io.github.rudolfhk.screentime.core

/** One screen session with everything that happened in it, for the timestamped session log. */
data class LogSession(
    val start: Long,
    val end: Long,
    val unlockAt: Long?,
    /** Apps used in this session in order of opening, clipped to the session. */
    val apps: List<AppSession>,
    /** Notifications received while the screen was on. */
    val notifications: Int,
    /** Time since the previous session ended, or null for the first one of the range. */
    val gapBefore: Long?,
) {
    val unlocked: Boolean get() = unlockAt != null
    val duration: Long get() = end - start
}

object SessionLog {

    /**
     * Builds the log for [range] (typically one day), newest last. Excluded apps (launcher,
     * keyboard, …) are left out of the app lists; sessions themselves are always shown.
     */
    fun build(input: StatsInput, range: TimeRange, excluded: Set<String>): List<LogSession> {
        val screens = input.screenSessions.filter { it.end > range.start && it.start < range.end }.sortedBy { it.start }
        if (screens.isEmpty()) return emptyList()
        val apps = input.appSessions
            .filter { it.packageName !in excluded && it.end > range.start && it.start < range.end }
            .sortedBy { it.start }
        val notifications = input.notifications.map { it.timestamp }.filter { it in range }.sorted().toLongArray()

        var prevEnd: Long? = null
        var appIdx = 0
        return screens.map { s ->
            // Apps are sorted, so skip those that ended before this session.
            while (appIdx < apps.size && apps[appIdx].end <= s.start) appIdx++
            val inSession = ArrayList<AppSession>()
            var j = appIdx
            while (j < apps.size && apps[j].start < s.end) {
                val a = apps[j]
                val st = maxOf(a.start, s.start)
                val en = minOf(a.end, s.end)
                if (en > st) inSession += AppSession(a.packageName, st, en)
                j++
            }
            val n = countBetween(notifications, s.start, s.end)
            LogSession(
                start = s.start,
                end = s.end,
                unlockAt = s.unlockAt,
                apps = inSession,
                notifications = n,
                gapBefore = prevEnd?.let { (s.start - it).coerceAtLeast(0) },
            ).also { prevEnd = s.end }
        }
    }

    private fun countBetween(sorted: LongArray, from: Long, to: Long): Int {
        val a = sorted.binarySearch(from).let { if (it >= 0) it else -it - 1 }
        val b = sorted.binarySearch(to).let { if (it >= 0) it else -it - 1 }
        return (b - a).coerceAtLeast(0)
    }
}
