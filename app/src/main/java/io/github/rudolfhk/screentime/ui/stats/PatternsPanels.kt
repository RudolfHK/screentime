package io.github.rudolfhk.screentime.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rudolfhk.screentime.ui.components.AppIcon
import androidx.compose.ui.text.style.TextOverflow
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.ui.components.BarChart
import io.github.rudolfhk.screentime.ui.components.DataRow
import io.github.rudolfhk.screentime.ui.components.DistBar
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.EmptyHint
import io.github.rudolfhk.screentime.ui.components.Heatmap
import io.github.rudolfhk.screentime.ui.components.HorizontalBars
import io.github.rudolfhk.screentime.ui.components.MetricGrid
import io.github.rudolfhk.screentime.ui.components.MetricTile
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.ProportionBar
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the phone gets unlocked for: first app, sequences, unlocks without any app. */
@Composable
fun UnlockBehaviourPanel(stats: Stats, apps: Map<String, AppInfoEntity>, onOpenApp: (String) -> Unit) {
    val b = stats.unlockBehaviour
    if (stats.filtered || b.sessions == 0) return
    val withApp = b.sessions - b.withoutApp
    Panel("After unlocking", subtitle = "What you unlock the phone for", contentPadding = PaddingValues(0.dp)) {
        MetricGrid(
            listOf(
                { m -> MetricTile("Unlocks", "${b.sessions}", m, caption = "${withApp} opened an app") },
                { m -> MetricTile("Just checking", Format.percent(b.withoutApp.toDouble() / b.sessions), m, caption = "${b.withoutApp}× no app opened") },
                { m -> MetricTile("Apps / unlock", "%.1f".format(b.avgAppsPerSession), m, caption = "different apps") },
                { m -> MetricTile("To first app", Format.durationPrecise(b.medianTimeToFirstApp), m, caption = "median after unlock") },
            ),
        )
        if (b.firstApps.isNotEmpty()) {
            Divider()
            Text("FIRST APP AFTER UNLOCK", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint), modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp))
            val max = b.firstApps.first().second
            b.firstApps.take(8).forEachIndexed { i, (pkg, count) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenApp(pkg) }.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(pkg, 26.dp, label = apps[pkg]?.label)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(apps[pkg]?.label ?: pkg.substringAfterLast('.'), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("${count}×", style = NumberStyle.copy(fontSize = 13.sp))
                            Text(Format.percent(count.toDouble() / withApp.coerceAtLeast(1)), style = MetaStyle.copy(fontSize = 10.sp), modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                        }
                        Spacer(Modifier.height(4.dp))
                        ProportionBar(count.toFloat() / max, Palette.series[i % Palette.series.size], height = 3.dp)
                    }
                }
            }
        }
        if (b.chains.isNotEmpty()) {
            Divider(Modifier.padding(top = 6.dp))
            Text("COMMON SEQUENCES", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint), modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp))
            b.chains.take(6).forEach { (chain, count) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    chain.forEachIndexed { i, pkg ->
                        if (i > 0) Text("→", style = MetaStyle.copy(color = Palette.TextDim), modifier = Modifier.padding(horizontal = 4.dp))
                        AppIcon(pkg, 22.dp, label = apps[pkg]?.label)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        chain.joinToString(" → ") { apps[it]?.label ?: it.substringAfterLast('.') },
                        style = MetaStyle.copy(fontSize = 11.sp, color = Palette.TextDim),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${count}×", style = NumberStyle.copy(fontSize = 12.sp))
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
fun HourlyPanel(stats: Stats) {
    val peak = stats.insights.peakHour
    Panel("Hour of day", subtitle = if (peak != null) "Peak at ${peak.toString().padStart(2, '0')}:00" else "Total use per hour") {
        BarChart(
            values = stats.hourly.toList(),
            labels = (0 until 24).map { it.toString().padStart(2, '0') },
            detailLabels = (0 until 24).map { "${it.toString().padStart(2, '0')}:00 – ${(it + 1).toString().padStart(2, '0')}:00" },
            format = Format::duration,
            highlight = peak,
            height = 130,
            totalLabel = null,
        )
        Spacer(Modifier.height(8.dp))
        DataRow(
            "Night-time use", Format.duration(stats.nightTime),
            hint = "23:00 – 05:00" + if (stats.summary.screenTime > 0 && !stats.filtered) " · ${Format.percent(stats.nightTime.toDouble() / stats.summary.screenTime)} of total" else "",
        )
    }
}

@Composable
fun HeatmapPanel(stats: Stats) {
    Panel("Weekly rhythm", subtitle = "Weekday × hour") {
        if (stats.heatmap.all { row -> row.all { it == 0L } }) EmptyHint("No usage in this period.")
        else Heatmap(stats.heatmap)
    }
}

@Composable
fun NotificationsPanel(stats: Stats, apps: Map<String, AppInfoEntity>, enabled: Boolean) {
    if (!enabled) {
        Panel("Notifications", subtitle = "Not counted") {
            Text(
                "Turn on \"Count notifications\" in Settings and grant notification access to see how many " +
                    "notifications each app sends, when they arrive and how often they pull you into an app.",
                fontSize = 12.sp, color = Palette.TextDim,
            )
        }
        return
    }
    val n = stats.notifications
    val opened = stats.apps.associateBy { it.packageName }
    Panel("Notifications", subtitle = "${n.total} received · ${n.byApp.size} apps", contentPadding = PaddingValues(0.dp)) {
        MetricGrid(
            listOf(
                { m -> MetricTile("Per day", "%.1f".format(n.perDay), m, caption = "average") },
                { m -> MetricTile("Led to opening", Format.percent(n.openedWithin10Min), m, caption = "app opened ≤ 10 min after") },
                { m -> MetricTile("Per app open", "%.2f".format(n.perLaunch), m, caption = "notifications / launch") },
                { m -> MetricTile("Busiest hour", n.hourly.indices.maxByOrNull { n.hourly[it] }?.takeIf { n.hourly[it] > 0 }?.let { "${it.toString().padStart(2, '0')}:00" } ?: "–", m, caption = "most notifications") },
            ),
        )
        if (n.total == 0) {
            EmptyHint("No notifications in this period.", Modifier.padding(horizontal = 14.dp))
            return@Panel
        }
        Divider()
        Column(Modifier.padding(14.dp)) {
            val (labels, detail) = bucketLabels(stats)
            Text("RECEIVED ${unitLabel(stats).uppercase()}", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint))
            BarChart(
                values = stats.buckets.map { it.notifications.toLong() },
                labels = labels,
                detailLabels = detail,
                format = { "$it" },
                color = Palette.Amber,
                highlight = currentBucket(stats),
                height = 110,
            )
            Spacer(Modifier.height(14.dp))
            Text("BY HOUR OF DAY", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint))
            BarChart(
                values = n.hourly.map { it.toLong() },
                labels = (0 until 24).map { it.toString().padStart(2, '0') },
                detailLabels = (0 until 24).map { "${it.toString().padStart(2, '0')}:00" },
                format = { "$it" },
                color = Palette.Amber,
                height = 90,
                showFooter = false,
            )
        }
        Divider()
        Text("BY APP", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint), modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 6.dp))
        val maxN = n.byApp.firstOrNull()?.second ?: 1
        n.byApp.take(10).forEach { (pkg, count) ->
            val usage = opened[pkg]
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(pkg, 26.dp, label = apps[pkg]?.label)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(apps[pkg]?.label ?: pkg.substringAfterLast('.'), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("$count", style = NumberStyle.copy(fontSize = 13.sp))
                    }
                    Spacer(Modifier.height(4.dp))
                    ProportionBar(count.toFloat() / maxN, Palette.Amber, height = 3.dp)
                    Text(
                        if (usage == null) "never opened in this period" else "${usage.launches} opens · %.1f notif. per open".format(count.toDouble() / usage.launches.coerceAtLeast(1)),
                        style = MetaStyle.copy(fontSize = 10.sp, color = if (usage == null) Palette.Accent else Palette.TextFaint),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun WeekdayPanel(stats: Stats) {
    val i = stats.insights
    if (stats.days.size < 2) return
    Panel("Weekday averages", subtitle = "Average per tracked day") {
        BarChart(
            values = i.weekdayAverages.toList(),
            labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
            detailLabels = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
            format = Format::duration,
            color = Palette.Accent,
            height = 120,
            showFooter = false,
        )
        Spacer(Modifier.height(8.dp))
        HorizontalBars(
            listOf(
                DistBar("Weekdays", i.weekdayAvg.toFloat(), Format.duration(i.weekdayAvg), "per day"),
                DistBar("Weekend", i.weekendAvg.toFloat(), Format.duration(i.weekendAvg), "per day"),
            ),
            colors = listOf(Palette.Accent, Palette.Steel),
        )
    }
}

@Composable
fun HabitsPanel(stats: Stats) {
    val zone = ZoneId.systemDefault()
    val tf = DateTimeFormatter.ofPattern("EEE HH:mm")
    Panel("Habits", contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
        if (!stats.filtered) {
            DataRow("Avg first unlock", stats.avgFirstUseMinute?.let(Format::minuteOfDay) ?: "–", hint = "When your phone day starts")
            Divider()
            DataRow("Avg last use", stats.avgLastUseMinute?.let(Format::minuteOfDay) ?: "–", hint = "Last screen-off after an unlock")
            Divider()
        }
        DataRow("Median session", Format.durationPrecise(stats.medianSession))
        Divider()
        DataRow("Longest session", Format.durationPrecise(stats.longestSession))
        Divider()
        DataRow("Median gap between uses", Format.durationPrecise(stats.medianGapBetweenUnlocks), hint = "Screen-off → next unlock")
        Divider()
        DataRow(
            "Longest phone-free stretch",
            stats.longestBreak?.let { Format.duration(it.duration) } ?: "–",
            hint = stats.longestBreak?.let {
                tf.format(Instant.ofEpochMilli(it.start).atZone(zone)) + " → " + tf.format(Instant.ofEpochMilli(it.end).atZone(zone))
            },
        )
    }
}

@Composable
fun SessionLengthPanel(stats: Stats) {
    val total = stats.sessionDistribution.sumOf { it.count }
    Panel("Session lengths", subtitle = if (total > 0) "$total sessions" else null) {
        if (total == 0) {
            EmptyHint("No sessions in this period.")
            return@Panel
        }
        HorizontalBars(
            stats.sessionDistribution.map {
                DistBar(it.label, it.count.toFloat(), "${it.count}", Format.percent(it.count.toDouble() / total))
            },
            labelWidth = 64,
            valueWidth = 48,
        )
        Spacer(Modifier.height(12.dp))
        val short = stats.sessionDistribution.take(3).sumOf { it.count }
        val longTime = stats.sessionDistribution.drop(5).sumOf { it.total }
        val allTime = stats.sessionDistribution.sumOf { it.total }.coerceAtLeast(1)
        DataRow("Quick checks (< 1 min)", Format.percent(short.toDouble() / total), hint = "Share of sessions")
        DataRow("Long sessions (> 15 min)", Format.percent(longTime.toDouble() / allTime), hint = "Share of total time")
    }
}

@Composable
fun GoalPanel(stats: Stats, goalMs: Long) {
    if (goalMs <= 0 || stats.filtered) return
    val i = stats.insights
    Panel("Daily goal", subtitle = "Limit ${Format.duration(goalMs)} per day", contentPadding = NoPadding) {
        MetricGrid(
            listOf(
                { m -> MetricTile("Current streak", "${i.currentGoalStreak} d", m, caption = "days within goal", valueColor = if (i.currentGoalStreak > 0) Palette.Good else Palette.Text) },
                { m -> MetricTile("Best streak", "${i.bestGoalStreak} d", m, caption = "in this period") },
                { m -> MetricTile("Over goal", "${stats.daysOverGoal} d", m, caption = "of ${stats.days.size} days", valueColor = if (stats.daysOverGoal > 0) Palette.Bad else Palette.Text) },
                { m -> MetricTile("Avg vs goal", Format.percent(stats.summary.avgPerDay.toDouble() / goalMs), m, caption = "${Format.duration(stats.summary.avgPerDay)} / day") },
            ),
        )
    }
}
