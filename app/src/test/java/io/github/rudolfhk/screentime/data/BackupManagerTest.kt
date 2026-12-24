package io.github.rudolfhk.screentime.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

/** Export on one "phone", import on another: everything arrives, nothing is duplicated. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupManagerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun newDb() = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()

    @Test
    fun `json round trip and csv archive`() = runBlocking {
        val settings = SettingsStore(context)
        settings.resetForTest()
        val source = newDb()
        val dao = source.usageDao()
        val t = 1_800_000_000_000L
        dao.upsertTrackingPeriod(TrackingPeriodEntity(t - 1_000_000, null))
        dao.upsertScreenSessions(listOf(ScreenSessionEntity(t, t + 60_000, t + 1_000)))
        dao.upsertAppSessions(listOf(AppSessionEntity("a", t + 2_000, t + 50_000), AppSessionEntity("b, \"quoted\"", t + 50_000, t + 59_000)))
        dao.insertUnlocks(listOf(UnlockEntity(t + 1_000)))
        dao.upsertServiceSessions(listOf(ServiceSessionEntity("music", t, t + 3_600_000)))
        val gid = dao.insertGroup(AppGroupEntity(name = "Social", goalMinutes = 30))
        dao.setGroupMembers(gid, setOf("a"))
        dao.upsertCategoryOverride(CategoryOverrideEntity("a", 4))

        val json = File(context.cacheDir, "backup.json")
        val zip = File(context.cacheDir, "backup.zip")
        val exporter = BackupManager(context, source, settings, StatsRepository(source, settings))
        exporter.exportJson(Uri.fromFile(json))
        exporter.exportCsvZip(Uri.fromFile(zip))

        val target = newDb()
        val importer = BackupManager(context, target, settings, StatsRepository(target, settings))
        val first = importer.import(Uri.fromFile(json))
        assertEquals(1, first.screenSessions)
        assertEquals(2, first.appSessions)
        val tdao = target.usageDao()
        assertEquals(1, tdao.allServiceSessions().size)
        assertEquals(listOf("Social"), tdao.allGroups().map { it.name })
        assertEquals(listOf("a"), tdao.allGroupMembers().map { it.packageName })
        assertEquals(4, tdao.allCategoryOverrides().single().category)

        // Importing the same file again adds nothing.
        assertEquals(0, importer.import(Uri.fromFile(json)).total)
        assertEquals(1, tdao.allGroups().size)

        ZipFile(zip).use { z ->
            val names = z.entries().toList().map { it.name }.toSet()
            assertTrue(names.containsAll(listOf("daily_summary.csv", "app_sessions.csv", "background_sessions.csv", "unlocks.csv")))
            val apps = z.getInputStream(z.getEntry("app_sessions.csv")).bufferedReader().readText()
            assertTrue(apps.contains("\"b, \"\"quoted\"\"\""))
            assertEquals(3, apps.trim().lines().size)
        }
        source.close()
        target.close()
    }
}
