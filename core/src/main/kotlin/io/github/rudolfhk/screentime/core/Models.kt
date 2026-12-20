package io.github.rudolfhk.screentime.core

/**
 * Platform-independent view of a usage event. The Android layer maps
 * `UsageEvents.Event` types onto these so all session logic stays testable on the JVM.
 */
data class RawEvent(
    val type: EventType,
    val timestamp: Long,
    val packageName: String? = null,
    /** Activity or service class; distinguishes several activities / services of one app. */
    val className: String? = null,
)

enum class EventType {
    SCREEN_ON,
    SCREEN_OFF,
    /** Keyguard dismissed – the user unlocked the device. */
    UNLOCK,
    APP_RESUMED,
    APP_PAUSED,
    /** Activity no longer visible (API 29+). Lets paused-but-visible apps (PiP, split screen) keep counting. */
    APP_STOPPED,
    /** A foreground service started / stopped: the app works in the background (music, navigation, …). */
    SERVICE_START,
    SERVICE_STOP,
    SHUTDOWN,
    STARTUP,
}

/**
 * One continuous period with the display on.
 * [unlockAt] is the first unlock within the session, or null if the screen was only woken
 * (a "glance" at the lock screen / notifications).
 */
data class ScreenSession(
    val start: Long,
    val end: Long,
    val unlockAt: Long?,
) {
    val unlocked: Boolean get() = unlockAt != null
}

data class AppSession(
    val packageName: String,
    val start: Long,
    val end: Long,
)

/** Time an app ran a foreground service (background activity), keyed like [AppSession]. */
typealias ServiceSession = AppSession

data class NotificationEvent(
    val packageName: String,
    val timestamp: Long,
)

/** Period during which tracking was switched on. [end] is null while still active. */
data class TrackingPeriod(
    val start: Long,
    val end: Long?,
    val backfilled: Boolean = false,
)

/** A span where tracking was on but no data could be collected (system log expired). */
data class DataGap(
    val start: Long,
    val end: Long,
)
