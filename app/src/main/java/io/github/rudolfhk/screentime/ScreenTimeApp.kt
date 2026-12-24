package io.github.rudolfhk.screentime

import android.app.Application
import android.content.Context
import io.github.rudolfhk.screentime.data.AppDatabase
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.data.BackupManager
import io.github.rudolfhk.screentime.data.SettingsStore
import io.github.rudolfhk.screentime.data.StatsRepository
import io.github.rudolfhk.screentime.tracking.AppInfoResolver
import io.github.rudolfhk.screentime.tracking.TrackingManager
import io.github.rudolfhk.screentime.tracking.UsageEventSource
import io.github.rudolfhk.screentime.tracking.Permissions
import io.github.rudolfhk.screentime.tracking.WorkManagerScheduling
import io.github.rudolfhk.screentime.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class ScreenTimeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual dependency container – the app is small enough not to need a DI framework. */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val db: AppDatabase by lazy { AppDatabase.create(app) }
    val settings = SettingsStore(app)
    val appInfo = AppInfoResolver(app)
    val stats: StatsRepository by lazy { StatsRepository(db, settings) }
    val widgets = WidgetUpdater(app) { stats }
    val tracking: TrackingManager by lazy {
        TrackingManager(
            db = db,
            settings = settings,
            source = UsageEventSource(app),
            appInfo = appInfo,
            scheduler = WorkManagerScheduling(app),
            hasUsageAccess = { Permissions.hasUsageAccess(app) },
            onDataChanged = { widgets.updateAll() },
        )
    }
    val backup: BackupManager by lazy { BackupManager(app, db, settings, stats) }

    /** Apps to offer in pickers: those seen in usage data, launchable apps on the device, and [extra]. */
    suspend fun pickableApps(extra: Set<String> = emptySet()): List<AppInfoEntity> = withContext(Dispatchers.IO) {
        val known = db.usageDao().apps().first().associateBy { it.packageName }.toMutableMap()
        val now = System.currentTimeMillis()
        (appInfo.launchablePackages() + extra).forEach { pkg ->
            if (pkg !in known) known[pkg] = appInfo.resolve(pkg, now) ?: appInfo.fallback(pkg, now)
        }
        known.values.toList()
    }
}

val Context.container: AppContainer get() = (applicationContext as ScreenTimeApp).container
