package io.github.rudolfhk.screentime.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class BehaviourTest {

    private val zone = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 3, 2)
    private val d0 = TimeRanges.startOfDay(day, zone)
    private val m = 60_000L
    private val h = 60 * m

    private fun input(
        screens: List<ScreenSession>,
        apps: List<AppSession>,
        notifications: List<NotificationEvent> = emptyList(),
        services: List<ServiceSession> = emptyList(),
    ) = StatsInput(
        screenSessions = screens,
        appSessions = apps,
        unlocks = screens.mapNotNull { it.unlockAt },
        notifications = notifications,
        trackingPeriods = listOf(TrackingPeriod(d0 - 10 * 24 * h, null)),
        gaps = emptyList(),
        serviceSessions = services,
    )

    private fun query(packages: Set<String>? = null) = StatsQuery(
        range = TimeRanges.dayRange(day, zone), zone = zone, now = d0 + 48 * h,
        packages = packages, excluded = setOf("launcher"),
    )

    // Three unlocks: insta → chat; insta → news → chat; launcher only (no real app).
    private val screens = listOf(
        ScreenSession(d0 + 8 * h, d0 + 8 * h + 10 * m, d0 + 8 * h + 1_000),
        ScreenSession(d0 + 12 * h, d0 + 12 * h + 10 * m, d0 + 12 * h + 1_000),
        ScreenSession(d0 + 20 * h, d0 + 20 * h + m, d0 + 20 * h + 1_000),
    )
    private val apps = listOf(
        AppSession("launcher", d0 + 8 * h + 1_500, d0 + 8 * h + 3_000),
        AppSession("insta", d0 + 8 * h + 3_000, d0 + 8 * h + 5 * m),
        AppSession("chat", d0 + 8 * h + 5 * m, d0 + 8 * h + 9 * m),
        AppSession("insta", d0 + 12 * h + 2_000, d0 + 12 * h + 3 * m),
        AppSession("news", d0 + 12 * h + 3 * m, d0 + 12 * h + 6 * m),
        AppSession("chat", d0 + 12 * h + 6 * m, d0 + 12 * h + 9 * m),
        AppSession("launcher", d0 + 20 * h + 2_000, d0 + 20 * h + 50_000),
    )

    @Test
    fun `first app after unlock and chains`() {
        val s = StatsCalculator.calculate(input(screens, apps), query())
        val b = s.unlockBehaviour
        assertEquals(3, b.sessions)
        assertEquals(1, b.withoutApp)
        assertEquals(listOf("insta" to 2), b.firstApps)
        assertEquals(listOf(listOf("insta", "chat") to 1, listOf("insta", "news", "chat") to 1).toSet(), b.chains.toSet())
        assertEquals(5.0 / 3, b.avgAppsPerSession, 1e-9)
        assertEquals(2, s.apps.first { it.packageName == "insta" }.firstAfterUnlock)
        assertEquals(0, s.apps.first { it.packageName == "chat" }.firstAfterUnlock)
    }

    @Test
    fun `background usage per app`() {
        val services = listOf(
            AppSession("music", d0 + 9 * h, d0 + 11 * h),
            AppSession("music", d0 + 18 * h, d0 + 19 * h),
            AppSession("launcher", d0, d0 + h),
        )
        val s = StatsCalculator.calculate(input(screens, apps, services = services), query())
        assertEquals(listOf(BackgroundUsage("music", 3 * h, 2, 2 * h)), s.background)
    }

    @Test
    fun `session log lists apps per session with gaps and notifications`() {
        val n = listOf(NotificationEvent("chat", d0 + 8 * h + 2 * m), NotificationEvent("chat", d0 + 10 * h))
        val log = SessionLog.build(input(screens, apps, n), TimeRanges.dayRange(day, zone), setOf("launcher"))
        assertEquals(3, log.size)
        assertNull(log[0].gapBefore)
        assertEquals(listOf("insta", "chat"), log[0].apps.map { it.packageName })
        assertEquals(1, log[0].notifications)
        assertEquals(4 * h - 10 * m, log[1].gapBefore)
        assertEquals(listOf("insta", "news", "chat"), log[1].apps.map { it.packageName })
        assertTrue(log[2].apps.isEmpty())
    }

    @Test
    fun `a year of heavy use is computed quickly`() {
        // ~150 unlocks and ~600 app sessions per day for a year: ~220k app sessions.
        val screens = ArrayList<ScreenSession>()
        val apps = ArrayList<AppSession>()
        val start = d0 - 365 * 24 * h
        var t = start
        var k = 0
        while (t < d0) {
            screens += ScreenSession(t, t + 8 * m, t + 1_000)
            for (j in 0 until 4) apps += AppSession("app${(k + j) % 40}", t + 2_000 + j * 2 * m, t + (j + 1) * 2 * m)
            t += 10 * m
            k++
        }
        val input = input(screens, apps)
        val all = TimeRange(start, d0 + 24 * h)
        val q = StatsQuery(all, zone, d0 + 12 * h, excluded = setOf("launcher"))
        StatsCalculator.calculate(input, q) // warm-up
        val began = System.nanoTime()
        val stats = StatsCalculator.calculate(input, q)
        val ms = (System.nanoTime() - began) / 1_000_000
        assertEquals(40, stats.apps.size)
        assertEquals(366, stats.days.size)
        assertTrue("all-time stats took $ms ms", ms < 4_000)
    }
}
