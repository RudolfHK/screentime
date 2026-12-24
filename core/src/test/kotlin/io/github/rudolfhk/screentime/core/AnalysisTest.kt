package io.github.rudolfhk.screentime.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class AnalysisTest {

    private val zone: ZoneId = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 3, 2) // Monday
    private val d0 = TimeRanges.startOfDay(day, zone)
    private val m = 60_000L
    private val h = 60 * m
    private val d = 24 * h

    private fun input(screens: List<ScreenSession> = emptyList(), apps: List<AppSession> = emptyList()) = StatsInput(
        screenSessions = screens,
        appSessions = apps,
        unlocks = screens.mapNotNull { it.unlockAt },
        notifications = listOf(NotificationEvent("a", d0 + 10 * h), NotificationEvent("a", d0 + 20 * h)),
        trackingPeriods = listOf(TrackingPeriod(d0 - 30 * d, null)),
        gaps = emptyList(),
    )

    @Test
    fun `time window clips sessions and handles midnight`() {
        val screens = listOf(
            ScreenSession(d0 + 8 * h, d0 + 10 * h, d0 + 8 * h),       // 08–10: 1h inside 09–17
            ScreenSession(d0 + 22 * h, d0 + 25 * h, d0 + 22 * h),     // 22–01 next day
        )
        val r = TimeRanges.dayRange(day, zone)
        val work = TimeWindowFilter.apply(input(screens), TimeWindow.WORK, r, zone)
        assertEquals(listOf(ScreenSession(d0 + 9 * h, d0 + 10 * h, d0 + 9 * h)), work.screenSessions)
        assertEquals(listOf(NotificationEvent("a", d0 + 10 * h)), work.notifications)

        val night = TimeWindowFilter.apply(input(screens), TimeWindow.NIGHT, TimeRange(d0, d0 + 2 * d), zone)
        assertEquals(listOf(ScreenSession(d0 + 23 * h, d0 + 25 * h, d0 + 23 * h)), night.screenSessions)
        // The night of the previous evening reaching into the first day is part of the window.
        assertEquals(TimeRange(d0, d0 + 6 * h), TimeWindowFilter.intervals(TimeWindow.NIGHT, TimeRange(d0, d0 + d), zone).first())
        assertEquals(7, TimeWindow.NIGHT.hours)
    }

    @Test
    fun `unlock after a window piece ends belongs to the later piece only`() {
        val s = ScreenSession(d0 + 16 * h, d0 + 18 * h, d0 + 17 * h + 30 * m)
        val out = TimeWindowFilter.apply(input(listOf(s)), TimeWindow(9, 17), TimeRanges.dayRange(day, zone), zone)
        assertNull(out.screenSessions.single().unlockAt)
    }

    @Test
    fun `group usage sums members and checks the limit`() {
        val apps = listOf(
            AppSession("insta", d0 + 9 * h, d0 + 10 * h),
            AppSession("tiktok", d0 + 11 * h, d0 + 11 * h + 30 * m),
            AppSession("insta", d0 + d + 9 * h, d0 + d + 9 * h + 20 * m),
            AppSession("mail", d0 + 12 * h, d0 + 13 * h),
        )
        val group = AppGroup(1, "Social", setOf("insta", "tiktok"), goalMs = h)
        val week = TimeRanges.resolve(PeriodSelection(RangeKind.WEEK, day), zone, 0, d0 + 3 * d)
        val s = StatsCalculator.calculate(input(apps = apps), StatsQuery(week, zone, d0 + 3 * d, groups = listOf(group)))
        val g = s.groups.single()
        assertEquals(110 * m, g.total)
        assertEquals(3, g.launches)
        assertEquals(listOf(90 * m, 20 * m, 0L), g.daily.toList())
        assertEquals(1, g.daysOverGoal)
        assertEquals(2, g.activeApps)
        assertEquals(90 * m, g.buckets[0])
    }

    @Test
    fun `moving average and trend`() {
        assertEquals(listOf(10L, 15L, 25L, 35L), Trend.movingAverage(listOf(10L, 20L, 30L, 40L), 2))
        assertNull(Trend.relativeChange(listOf(1L, 2L)))
        val falling = (0 until 14).map { (100 - it * 5).toLong() }
        assertTrue(Trend.relativeChange(falling)!! < -0.5)
        assertEquals(0.0, Trend.relativeChange(List(10) { 50L })!!, 1e-9)
    }

    @Test
    fun `insights describe the period`() {
        val screens = (0 until 7).flatMap { i ->
            // Two unlocks per day, the second at night.
            listOf(
                ScreenSession(d0 + i * d + 9 * h, d0 + i * d + 10 * h, d0 + i * d + 9 * h),
                ScreenSession(d0 + i * d + 23 * h + 10 * m, d0 + i * d + 23 * h + 50 * m, d0 + i * d + 23 * h + 10 * m),
            )
        }
        val apps = screens.map { AppSession("insta", it.start + 1_000, it.end) }
        val week = TimeRanges.resolve(PeriodSelection(RangeKind.WEEK, day), zone, 0, d0 + 8 * d)
        val q = StatsQuery(week, zone, d0 + 8 * d)
        val stats = StatsCalculator.calculate(input(screens, apps), q)
        val prev = stats.summary.copy(screenTime = stats.summary.screenTime * 2, unlocks = stats.summary.unlocks)
        // A comparison period with half the tracked days but the same total = double per day.
        val halfTracked = stats.summary.copy(trackedDays = stats.summary.trackedDays / 2)
        val perDay = InsightGenerator.generate(stats, halfTracked, emptyMap(), { "Instagram" }, goalMs = 0).map { it.text }
        assertTrue(perDay.any { it.startsWith("Screen time per day is") && it.contains("lower") })
        val insights = InsightGenerator.generate(stats, prev, mapOf("insta" to 0L), { "Instagram" }, goalMs = 0)
        val texts = insights.map { it.text }
        assertNotNull(texts.firstOrNull { it.startsWith("Screen time per day is 50 % lower") })
        assertEquals(InsightKind.GOOD, insights.first { it.text.startsWith("Screen time") }.kind)
        assertTrue(texts.any { it.startsWith("Instagram takes 100 %") })
        assertTrue(texts.any { it.contains("at night") })
        assertTrue(insights.size <= 6)
        assertEquals(insights.sortedByDescending { it.priority }, insights)
    }

    @Test
    fun `a still running today does not drag averages down`() {
        // Mon..Wed 2h each; "now" is Wednesday 09:00 with only 10 minutes so far.
        val screens = (0 until 2).map { i -> ScreenSession(d0 + i * d + 9 * h, d0 + i * d + 11 * h, d0 + i * d + 9 * h) } +
            ScreenSession(d0 + 2 * d + 8 * h, d0 + 2 * d + 8 * h + 10 * m, d0 + 2 * d + 8 * h)
        val week = TimeRanges.resolve(PeriodSelection(RangeKind.WEEK, day), zone, 0, d0 + 2 * d + 9 * h)
        val s = StatsCalculator.calculate(input(screens), StatsQuery(week, zone, d0 + 2 * d + 9 * h))
        assertEquals(2, s.insights.completeDays)
        assertEquals(3, s.days.size)
        assertEquals(2 * h, s.insights.weekdayAvg)
        assertEquals(0L, s.insights.weekdayAverages[2]) // Wednesday not finished: no average yet
    }
}
