package io.github.rudolfhk.screentime.ui.stats

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.core.Granularity
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.core.Summary
import io.github.rudolfhk.screentime.core.TimeRange
import io.github.rudolfhk.screentime.ui.components.BarChart
import io.github.rudolfhk.screentime.ui.components.DeltaBadge
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.MetricGrid
import io.github.rudolfhk.screentime.ui.components.MetricTile
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.SegmentedControl
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun SummaryPanel(stats: Stats, previous: Summary?, countNotifications: Boolean) {
    val s = stats.summary
    val p = previous
    val i = stats.insights
    val notif = if (countNotifications) s.notifications.toString() else "off"
    val notifDelta = p?.takeIf { countNotifications }?.let { Format.delta(s.notifications.toLong(), it.notifications.toLong()) }
    Panel(if (stats.filtered) "App summary" else "Summary", subtitle = if (p != null) "Change vs. previous period" else null, contentPadding = NoPadding) {
        val items: List<@Composable (Modifier) -> Unit> = if (stats.filtered) listOf(
            { m -> MetricTile("App time", Format.duration(s.appTime), m, delta = p?.let { Format.delta(s.appTime, it.appTime) }, large = true) },
            { m -> MetricTile("Avg / day", Format.duration(s.avgPerDay), m, delta = p?.let { Format.delta(s.avgPerDay, it.avgPerDay) }, large = true) },
            { m -> MetricTile("Launches", s.appLaunches.toString(), m, delta = p?.let { Format.delta(s.appLaunches.toLong(), it.appLaunches.toLong()) }) },
            { m -> MetricTile("Avg session", Format.durationPrecise(if (s.appLaunches > 0) s.appTime / s.appLaunches else 0), m) },
            { m -> MetricTile("Notifications", notif, m, delta = notifDelta) },
            { m -> MetricTile("Share of screen", if (s.screenTime > 0) Format.percent(s.appTime.toDouble() / s.screenTime) else "–", m, caption = "of ${Format.duration(s.screenTime)}") },
        ) else listOf(
            { m -> MetricTile("Screen time", Format.duration(s.screenTime), m, delta = p?.let { Format.delta(s.screenTime, it.screenTime) }, large = true) },
            { m -> MetricTile("Avg / day", Format.duration(s.avgPerDay), m, delta = p?.let { Format.delta(s.avgPerDay, it.avgPerDay) }, large = true) },
            { m -> MetricTile("Unlocks", s.unlocks.toString(), m, delta = p?.let { Format.delta(s.unlocks.toLong(), it.unlocks.toLong()) }) },
            { m -> MetricTile("Unlocks / day", "%.1f".format(i.avgUnlocksPerDay), m, caption = "${i.trackedDays} tracked days") },
            { m -> MetricTile("Avg session", Format.durationPrecise(s.avgSession), m, delta = p?.let { Format.delta(s.avgSession, it.avgSession) }) },
            { m -> MetricTile("Longest session", Format.durationPrecise(stats.longestSession), m, caption = "median ${Format.durationPrecise(stats.medianSession)}") },
            { m -> MetricTile("Glances", s.glances.toString(), m, caption = "of ${s.wakes} screen wakes") },
            { m -> MetricTile("Notifications", notif, m, delta = notifDelta) },
            { m -> MetricTile("Screen on", Format.duration(s.screenOnTime), m, caption = "incl. lock screen") },
            { m -> MetricTile("App time", Format.duration(s.appTime), m, caption = "${s.appLaunches} launches") },
        )
        MetricGrid(items)
    }
}

@Composable
fun TrendPanel(stats: Stats, goalMs: Long) {
    var showCount by remember { mutableStateOf(false) }
    val countLabel = if (stats.filtered) "Opens" else "Unlocks"
    Panel(
        "Trend",
        subtitle = unitLabel(stats),
        trailing = {
            SegmentedControl(listOf(false to "Time", true to countLabel), showCount, { showCount = it }, Modifier.width(150.dp), compact = true)
        },
    ) {
        val (labels, detail) = bucketLabels(stats)
        val current = currentBucket(stats)
        if (showCount) {
            val counts = if (stats.filtered) {
                stats.buckets.indices.map { i -> stats.apps.sumOf { it.launchBuckets.getOrElse(i) { 0 } }.toLong() }
            } else stats.buckets.map { it.unlocks.toLong() }
            BarChart(counts, labels, { "$it" }, color = Palette.Steel, highlight = current, detailLabels = detail)
        } else {
            BarChart(
                values = stats.buckets.map { if (stats.filtered) it.appTime else it.screenTime },
                labels = labels,
                format = Format::duration,
                goal = goalMs.takeIf { it > 0 && stats.granularity == Granularity.DAY && !stats.filtered },
                highlight = current,
                detailLabels = detail,
            )
        }
        if (goalMs > 0 && !stats.filtered && stats.granularity != Granularity.HOUR) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Goal exceeded on ${stats.daysOverGoal} of ${stats.days.size} days",
                style = MetaStyle.copy(color = Palette.TextDim),
            )
        }
    }
}

/** Side-by-side table of this period vs. the previous one. */
@Composable
fun ComparisonPanel(
    stats: Stats,
    previous: Summary?,
    previousRange: TimeRange? = null,
    partial: Boolean = false,
    countNotifications: Boolean = true,
) {
    if (previous == null) return
    val s = stats.summary
    data class Line(val label: String, val now: Long, val prev: Long, val fmt: (Long) -> String, val increaseIsBad: Boolean = true)
    val lines = buildList {
        if (stats.filtered) {
            add(Line("App time", s.appTime, previous.appTime, Format::duration))
            add(Line("Launches", s.appLaunches.toLong(), previous.appLaunches.toLong(), { "$it" }))
            add(Line("Avg / day", s.avgPerDay, previous.avgPerDay, Format::duration))
        } else {
            add(Line("Screen time", s.screenTime, previous.screenTime, Format::duration))
            add(Line("Avg / day", s.avgPerDay, previous.avgPerDay, Format::duration))
            add(Line("Unlocks", s.unlocks.toLong(), previous.unlocks.toLong(), { "$it" }))
            add(Line("Avg session", s.avgSession, previous.avgSession, Format::durationPrecise))
            add(Line("Glances", s.glances.toLong(), previous.glances.toLong(), { "$it" }))
            add(Line("App launches", s.appLaunches.toLong(), previous.appLaunches.toLong(), { "$it" }))
        }
        if (countNotifications) add(Line("Notifications", s.notifications.toLong(), previous.notifications.toLong(), { "$it" }))
    }
    val zone = ZoneId.systemDefault()
    val df = DateTimeFormatter.ofPattern("EEE d MMM HH:mm")
    val window = previousRange?.let {
        df.format(Instant.ofEpochMilli(it.start).atZone(zone)) + " → " + df.format(Instant.ofEpochMilli(it.end).atZone(zone))
    }
    Panel(
        "Period comparison",
        subtitle = if (partial) "Still running · vs. the same elapsed time before" else "This period vs. the one before",
        contentPadding = NoPadding,
    ) {
        if (window != null) {
            Text("PREV. = $window", style = MetaStyle.copy(fontSize = 10.sp), modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 8.dp))
        }
        TableHeader(listOf("Metric" to 1.4f, "Now" to 1f, "Prev." to 1f, "Δ" to 0.9f))
        lines.forEachIndexed { idx, l ->
            if (idx > 0) Divider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(l.label, fontSize = 13.sp, color = Palette.Text, modifier = Modifier.weight(1.4f))
                Text(l.fmt(l.now), style = NumberStyle.copy(fontSize = 13.sp), modifier = Modifier.weight(1f))
                Text(l.fmt(l.prev), style = NumberStyle.copy(fontSize = 13.sp, color = Palette.TextDim), modifier = Modifier.weight(1f))
                Row(Modifier.weight(0.9f)) {
                    when {
                        l.prev == 0L && l.now > 0 -> Text("NEW", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.Accent))
                        else -> Format.delta(l.now, l.prev)?.let { DeltaBadge(it, l.increaseIsBad) } ?: Text("–", style = MetaStyle)
                    }
                }
            }
        }
    }
}
