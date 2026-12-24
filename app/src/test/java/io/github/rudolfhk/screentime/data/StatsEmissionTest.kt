package io.github.rudolfhk.screentime.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.rudolfhk.screentime.core.PeriodSelection
import io.github.rudolfhk.screentime.core.RangeKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

/** One sync writes several tables in one transaction; statistics should be recomputed once, not per table. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class StatsEmissionTest {
    @Test
    fun `one sync transaction causes one recomputation`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val settings = SettingsStore(context)
        settings.resetForTest()
        val repo = StatsRepository(db, settings)
        val dao = db.usageDao()
        val now = System.currentTimeMillis()
        dao.upsertTrackingPeriod(TrackingPeriodEntity(now - 86_400_000L, null))
        val emissions = AtomicInteger()
        val job = launch(Dispatchers.Default) {
            repo.stats(PeriodSelection(RangeKind.DAY, LocalDate.now()), null, null).collect { emissions.incrementAndGet() }
        }
        delay(1500)
        val before = emissions.get()
        db.withTransaction {
            dao.upsertScreenSessions(listOf(ScreenSessionEntity(now - 60_000, now - 1_000, now - 59_000)))
            dao.upsertAppSessions(listOf(AppSessionEntity("a", now - 58_000, now - 2_000)))
            dao.insertUnlocks(listOf(UnlockEntity(now - 59_000)))
            dao.upsertServiceSessions(listOf(ServiceSessionEntity("m", now - 50_000, now - 3_000)))
            dao.insertLog(TrackingLogEntity(ts = now, type = LogType.SYNC))
        }
        delay(1500)
        val extra = emissions.get() - before
        job.cancel()
        db.close()
        assertTrue("expected 1 recomputation, got $extra", extra == 1)
    }
}
