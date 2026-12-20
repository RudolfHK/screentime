package io.github.rudolfhk.screentime.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rudolfhk.screentime.core.AppCategories
import io.github.rudolfhk.screentime.core.PeriodSelection
import io.github.rudolfhk.screentime.core.RangeKind
import io.github.rudolfhk.screentime.core.TimeRanges
import io.github.rudolfhk.screentime.core.TimeWindow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** End-to-end: Room → repository → stats, for groups, overrides, time windows and comparisons. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StatsRepositoryTest {

    private val zone = ZoneId.systemDefault()
    private val m = 60_000L
    private val h = 60 * m
    private lateinit var db: AppDatabase
    private lateinit var repo: StatsRepository
    private lateinit var settings: SettingsStore
    // A past, finished day so "running period" truncation doesn't apply.
    private val day: LocalDate = LocalDate.now(zone).minusDays(10)
    private val d0 = TimeRanges.startOfDay(day, zone)

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsStore(context)
        settings.resetForTest()
        repo = StatsRepository(db, settings)
        val dao = db.usageDao()
        dao.upsertTrackingPeriod(TrackingPeriodEntity(d0 - 400 * 24 * h, null))
        // Day: insta 09:00–10:00, mail 20:00–20:30. Same day last year: insta 09:00–09:15.
        val lastYear = TimeRanges.startOfDay(day.minusYears(1), zone)
        dao.upsertScreenSessions(
            listOf(
                ScreenSessionEntity(d0 + 9 * h, d0 + 10 * h, d0 + 9 * h),
                ScreenSessionEntity(d0 + 20 * h, d0 + 20 * h + 30 * m, d0 + 20 * h),
                ScreenSessionEntity(lastYear + 9 * h, lastYear + 9 * h + 15 * m, lastYear + 9 * h),
            ),
        )
        dao.upsertAppSessions(
            listOf(
                AppSessionEntity("insta", d0 + 9 * h, d0 + 10 * h),
                AppSessionEntity("mail", d0 + 20 * h, d0 + 20 * h + 30 * m),
                AppSessionEntity("insta", lastYear + 9 * h, lastYear + 9 * h + 15 * m),
            ),
        )
        dao.upsertApps(listOf(AppInfoEntity("insta", "Instagram", AppCategories.SOCIAL, 0), AppInfoEntity("mail", "Mail", AppCategories.UNDEFINED, 0)))
    }

    @After
    fun tearDown() = db.close()

    private val sel get() = PeriodSelection(RangeKind.DAY, day)

    @Test
    fun `group filter and group usage`() = runBlocking {
        val id = db.usageDao().insertGroup(AppGroupEntity(name = "Social", goalMinutes = 30))
        db.usageDao().setGroupMembers(id, setOf("insta"))
        val b = repo.stats(StatsRequest(sel, groupId = id)).first()
        assertEquals(h, b.stats.summary.appTime)
        val g = b.stats.groups.single()
        assertEquals(h, g.total)
        assertEquals(1, g.daysOverGoal)
    }

    @Test
    fun `category override replaces Android's category`() = runBlocking {
        db.usageDao().upsertCategoryOverride(CategoryOverrideEntity("mail", AppCategories.PRODUCTIVITY))
        val b = repo.stats(StatsRequest(sel, category = AppCategories.PRODUCTIVITY)).first()
        assertEquals(30 * m, b.stats.summary.appTime)
        assertEquals(AppCategories.PRODUCTIVITY, b.apps["mail"]!!.category)
    }

    @Test
    fun `time window keeps only the evening`() = runBlocking {
        val b = repo.stats(StatsRequest(sel, window = TimeWindow.EVENING)).first()
        assertEquals(30 * m, b.stats.summary.screenTime)
        assertEquals(listOf("mail"), b.stats.apps.map { it.packageName })
    }

    @Test
    fun `comparison modes`() = runBlocking {
        val lastYear = repo.stats(StatsRequest(sel, compare = CompareMode.LAST_YEAR)).first()
        assertEquals(15 * m, lastYear.previous!!.screenTime)
        assertEquals(TimeRanges.dayRange(day.minusYears(1), zone).start, lastYear.previousRange!!.start)

        val none = repo.stats(StatsRequest(sel, compare = CompareMode.NONE)).first()
        assertNull(none.previous)

        val custom = repo.stats(StatsRequest(sel, compare = CompareMode.CUSTOM, compareStart = day.minusYears(1), compareEnd = day.minusYears(1))).first()
        assertEquals(15 * m, custom.previous!!.screenTime)

        val previous = repo.stats(StatsRequest(sel)).first()
        assertNotNull(previous.previous)
        assertEquals(0L, previous.previous!!.screenTime)
        assertNotNull(previous.insights)
    }
}
