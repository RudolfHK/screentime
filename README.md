# Screentime Diagnostics

An Android app that records detailed screen time data that built-in tools summarise away: screen sessions, unlocks, glances, per-app sessions with timestamps, and (opt-in) notification counts. **All data stays on the device.** The app has no `INTERNET` permission.

## Features

- **Tracker tab**: status panel with today's screen time, goal progress and the start/stop action; today's metrics (unlocks, glances, sessions, first unlock, notifications), a 24-hour session timeline, top apps and system status.
- **Statistics tab**: day, week, month, all-time or custom range with ‹ › navigation; filter by apps and category. Four sections:
  - *Overview*: 10 KPIs with change vs. the previous period, trend chart (time or unlocks) with min/avg/max/total and goal line, top apps (donut of shares, per-app sparkline and change vs. the previous period), a period comparison table, and data-quality coverage
  - *Apps*: category mix, stacked "app usage over time" chart (tap a bar for the per-app split of that hour/day/week), and every app with its own mini-dashboard: time, change, share, trend sparkline, opens, average session, peak hour, active days and notifications; sortable by time, opens, notifications or change
  - *Patterns*: hour-of-day profile, notifications (per day, by hour, by app – including apps never opened –, share that led to opening the app), weekday × hour heatmap, weekday averages (weekdays vs. weekend), habits (first/last use, night use, median gap, longest phone-free stretch), session lengths, and goal streaks
  - *Days*: busiest/quietest day highlights and a daily log (time, unlocks, first and last use, top three apps of each day)
- **Insights** (*Overview*): short plain-language observations about the period – e.g. "Screen time per day is 13 % lower than in the comparison period", "After 34 % of unlocks, Instagram is the first app you open", "Daily use is trending down", night use, quick checks, groups over their limit.
- **Long-term trend** (*Overview*, 14+ days): daily totals with 7- and 30-day moving averages and the overall direction.
- **Compare with**: the previous period (like-for-like while running), the same period last year, a custom date range, or nothing.
- **Time-of-day filter**: restrict every number to all day, morning, work hours, evening, night or a custom window such as 22:00–06:00.
- **App groups** (Settings → App groups, *Apps* tab): your own groups like "Social" or "Work" with combined time, share, trend and an optional daily limit; tap a group to filter all statistics by it.
- **Category override**: tap the category under an app's name to set your own; it applies everywhere.
- **Calendar** (*Days*): the period as a calendar (month grid, or year-style grid for long ranges) coloured by daily use, days over the goal outlined; tap a day for its session log.
- **Session log** (Tracker → Timeline → *Session log*, or tap a day in *Days*): every screen session of a day with exact timestamps – screen on/off, unlocked or just a glance, unlock delay, notifications received, time since the previous session, and each app opened with its start time and duration.
- **After unlocking** (*Patterns*): which app you open first after unlocking, the most common app sequences (e.g. WhatsApp → Instagram), how often you unlock without opening any app, apps per unlock and time to the first app.
- **Background activity** (*Apps*, and per app): time apps run in the background with a foreground service (music, navigation, calls, sync), shown separately from screen time (Android 10+).
- **App detail** (tap any app): the same analysis for one app over any day/week/month/all-time/custom range – summary with changes, usage profile (active days, per active day, median and longest session, peak hour, opens per day, notifications per open, first and last use), time/opens trend, period comparison, hour-of-day profile, weekday × hour heatmap, weekday averages, session lengths and a daily log.
- **Settings**:
  - sync interval and daily goal
  - retention and excluded apps (launcher, keyboard and system UI are excluded by default)
  - notification counter (opt-in) and biometric/PIN app lock
  - JSON backup export and import (merging), and CSV ZIP export for spreadsheets
  - delete all data
- **Home-screen widget**: today's time, unlocks and goal bar.
- **Backfill**: the first start imports whatever history Android still holds (usually 7–10 days).

## Screenshots

Rendered from sample data by the screenshot tests (`./gradlew :app:testDebugUnitTest`, output in `app/build/outputs/roborazzi/`).

| Tracker | Statistics: overview | Statistics: patterns |
| --- | --- | --- |
| ![Tracker](docs/screenshots/01_tracker.png) | ![Overview](docs/screenshots/03_stats_overview.png) | ![Patterns](docs/screenshots/05_stats_patterns.png) |

| Statistics: apps | App detail | Statistics: days |
| --- | --- | --- |
| ![Apps](docs/screenshots/04_stats_apps.png) | ![App detail](docs/screenshots/07_app_detail.png) | ![Days](docs/screenshots/06_stats_days.png) |

| Session log | Overview (month) | App groups |
| --- | --- | --- |
| ![Session log](docs/screenshots/09_session_log.png) | ![Overview month](docs/screenshots/03b_stats_overview_month.png) | ![App groups](docs/screenshots/10_groups.png) |

## How it works (battery)

Android already records the events needed in its usage log (`UsageStatsManager`): screen on/off, keyguard hidden (unlock), activity resumed/paused, shutdown/startup. The app does **not** run a background service. A periodic WorkManager job (default every 30 minutes, and whenever the app opens) reads only the new events and stores derived sessions in Room. Each run takes milliseconds.

Several apps can be on screen at once (split screen, picture-in-picture): each visible app is counted, so the sum of app times can exceed screen time. On Android 10+ the app uses activity-stopped events to keep counting a paused but still visible app (e.g. a video in PiP).

Open sessions are stored provisionally. The next sync re-reads from their start and replaces them (natural primary keys), so re-syncs and imports are idempotent. If the app falls behind the system's retention window, the gap is recorded and shown under "Data quality".

### Data quality

*Tracking coverage* is the share of a period during which tracking was switched on (from the start/stop log), minus any data the system log had already discarded. It does **not** depend on how long the app itself is open: all phone use is read from Android's log on every sync. The *Data quality* panel shows a timeline of the period (on / off / lost), the last sync and how many syncs ran in the last 24 h, and a tracking log (started, stopped, history backfilled, data lost, backup imported).

### Comparisons

Comparison insights use per-day rates (per tracked day), so a comparison period that was only partly tracked doesn't distort them.

While a period is still running (today, this week, …) it is compared with the *same elapsed part* of the previous period, e.g. Monday–Wednesday 14:00 against last Monday–Wednesday 14:00, so a half-finished week doesn't look like a drop.

## Project layout

| Module | Contents |
| --- | --- |
| `core/` | Pure Kotlin/JVM: `SessionBuilder` (events → sessions), `StatsCalculator`, `Insights`, `TimeWindow`, `TimeRanges`, `BackupCodec`. Fully unit-tested. |
| `app/` | Android: Room DB, `TrackingManager` + `SyncWorker`, `NotificationCounterService`, widget, Compose UI. |

## Build & test

Requirements: JDK 17+ and the Android SDK (API 35).

```bash
./gradlew :core:test               # pure-Kotlin logic: sessions, stats, insights, backup format
./gradlew :app:testDebugUnitTest   # Robolectric: sync pipeline, repository, migrations, backup, screenshots
./gradlew :app:lintDebug           # Android lint (CI fails on errors)
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

The screenshot tests render every screen from sample data into `app/build/outputs/roborazzi/`.
The CI workflow (`.github/workflows/android.yml`) runs all of the above, builds debug and release APKs and uploads APKs, screenshots and reports as artifacts.

### Where things live

| Area | Files |
| --- | --- |
| Events → sessions, background services | `core/…/SessionBuilder.kt` |
| All statistics, unlock behaviour, groups | `core/…/StatsCalculator.kt` |
| Insights and trend maths | `core/…/Insights.kt` |
| Time-of-day windows | `core/…/TimeWindow.kt` |
| Sync, backfill, tracking log | `app/…/tracking/TrackingManager.kt` |
| Database (Room, schema in `app/schemas/`) | `app/…/data/Database.kt` |
| Statistics for a screen (filters, comparisons) | `app/…/data/StatsRepository.kt` |
| Statistics panels, one file per tab | `app/…/ui/stats/*Panels.kt` |

Schema changes: bump the database version, add an `AutoMigration` (or a manual migration) and a case in `MigrationTest`.

## Permissions

| Permission | Why | Required |
| --- | --- | --- |
| Usage access (`PACKAGE_USAGE_STATS`) | read the system usage log | yes, granted in system settings |
| Notification access | count notifications per app (package + time only) | optional |
| Biometric | app lock | optional |

Battery optimisation can stay on; syncs are then simply a little less punctual.

## Moving to a new phone

Settings → *Export full backup* → copy the `.json` file → on the new phone, Settings → *Import backup*. Imports merge and never overwrite existing rows.
