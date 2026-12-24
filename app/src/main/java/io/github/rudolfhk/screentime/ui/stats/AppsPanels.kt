package io.github.rudolfhk.screentime.ui.stats

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rudolfhk.screentime.core.AppCategories
import io.github.rudolfhk.screentime.ui.components.StackedBarChart
import io.github.rudolfhk.screentime.ui.components.Sparkline
import io.github.rudolfhk.screentime.ui.components.DonutChart
import io.github.rudolfhk.screentime.ui.components.AppIcon
import io.github.rudolfhk.screentime.core.AppUsage
import androidx.compose.ui.text.style.TextOverflow
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.ui.components.DataRow
import io.github.rudolfhk.screentime.ui.components.DeltaBadge
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.EmptyHint
import io.github.rudolfhk.screentime.ui.components.MetricGrid
import io.github.rudolfhk.screentime.ui.components.MetricTile
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.ProportionBar
import io.github.rudolfhk.screentime.ui.components.SegmentedControl
import io.github.rudolfhk.screentime.ui.components.StackedShareBar
import io.github.rudolfhk.screentime.ui.components.StatusDot
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CategoryPanel(stats: Stats, onSelectCategory: (Int) -> Unit) {
    if (stats.categories.isEmpty()) return
    val total = stats.categories.sumOf { it.total }.coerceAtLeast(1)
    val colorOf = { i: Int -> Palette.series[i % Palette.series.size] }
    Panel("Category mix", subtitle = "Tap a category to filter") {
        StackedShareBar(stats.categories.mapIndexed { i, c -> c.total.toFloat() to colorOf(i) })
        Spacer(Modifier.height(10.dp))
        stats.categories.forEachIndexed { i, c ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelectCategory(c.category) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(colorOf(i))
                Spacer(Modifier.width(10.dp))
                Text(AppCategories.label(c.category), fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("${c.apps} apps", style = MetaStyle, modifier = Modifier.width(56.dp))
                Text(Format.percent(c.total.toDouble() / total), style = MetaStyle.copy(color = Palette.TextDim), modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                Text(Format.duration(c.total), style = NumberStyle.copy(fontSize = 13.sp), modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
            }
        }
    }
}

enum class AppSort(val label: String) { TIME("Time"), LAUNCHES("Opens"), NOTIFICATIONS("Notif."), CHANGE("Δ") }

private const val TOP_N = 5

/** Overview: who gets the time – donut of shares plus per-app change vs. the previous period. */
@Composable
fun TopAppsPanel(
    stats: Stats,
    apps: Map<String, AppInfoEntity>,
    previousApps: Map<String, Long>,
    onOpenApp: (String) -> Unit,
    onSeeAll: () -> Unit,
) {
    if (stats.apps.isEmpty()) return
    val total = stats.apps.sumOf { it.total }.coerceAtLeast(1)
    val top = stats.apps.take(TOP_N)
    val other = total - top.sumOf { it.total }
    Panel(
        "Top apps",
        subtitle = "${stats.apps.size} apps used · ${Format.duration(total)}",
        trailing = {
            Text("ALL APPS →", style = LabelStyle.copy(color = Palette.Accent), modifier = Modifier.clickable(onClick = onSeeAll).padding(6.dp))
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DonutChart(
                shares = top.mapIndexed { i, a -> a.total to Palette.series[i] } + (other to Palette.TextFaint),
                centerValue = Format.percent(top.sumOf { it.total }.toDouble() / total),
                centerLabel = "top $TOP_N",
                size = 128,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                top.forEachIndexed { i, a ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenApp(a.packageName) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(Palette.series[i])
                        Spacer(Modifier.width(7.dp))
                        Text(apps[a.packageName]?.label ?: a.packageName, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(Format.percent(a.total.toDouble() / total), style = MetaStyle.copy(fontSize = 10.sp), modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
                    }
                }
                if (other > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(Palette.TextFaint)
                        Spacer(Modifier.width(7.dp))
                        Text("Other ${stats.apps.size - top.size}", fontSize = 12.sp, color = Palette.TextDim, modifier = Modifier.weight(1f))
                        Text(Format.percent(other.toDouble() / total), style = MetaStyle.copy(fontSize = 10.sp), modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Divider()
        top.forEachIndexed { i, a ->
            if (i > 0) Divider()
            Row(
                Modifier.fillMaxWidth().clickable { onOpenApp(a.packageName) }.padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(a.packageName, 28.dp, label = apps[a.packageName]?.label)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(apps[a.packageName]?.label ?: a.packageName, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${a.launches} opens · ⌀ ${Format.durationPrecise(a.avgSession)}", style = MetaStyle.copy(fontSize = 10.sp))
                }
                Sparkline(a.buckets, Modifier.width(56.dp), color = Palette.series[i])
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(66.dp)) {
                    Text(Format.duration(a.total), style = NumberStyle.copy(fontSize = 13.sp))
                    previousApps[a.packageName]?.let { Format.delta(a.total, it) }?.let { DeltaBadge(it) }
                        ?: Text(if (previousApps.isNotEmpty()) "new" else "", style = MetaStyle.copy(fontSize = 9.sp, color = Palette.Accent))
                }
            }
        }
    }
}

/** Stacked bars: how each top app contributes to every day / hour / week of the period. */
@Composable
fun AppTimelinePanel(stats: Stats, apps: Map<String, AppInfoEntity>) {
    if (stats.apps.isEmpty() || stats.buckets.size < 2) return
    val top = stats.apps.take(TOP_N)
    val n = stats.buckets.size
    val other = LongArray(n) { i -> stats.buckets[i].appTime - top.sumOf { it.buckets.getOrElse(i) { 0 } } }.map { it.coerceAtLeast(0) }.toLongArray()
    val series = top.map { (apps[it.packageName]?.label ?: it.packageName) to it.buckets } + ("Other apps" to other)
    val (labels, detail) = bucketLabels(stats)
    Panel("App usage over time", subtitle = "Top $TOP_N apps, ${unitLabel(stats)}") {
        StackedBarChart(
            series = series,
            colors = Palette.series.take(top.size) + Palette.TextFaint,
            labels = labels,
            detailLabels = detail,
            format = Format::duration,
        )
    }
}

@Composable
fun AppRankingPanel(
    stats: Stats,
    apps: Map<String, AppInfoEntity>,
    previousApps: Map<String, Long>,
    onOpenApp: (String) -> Unit,
) {
    var sort by remember { mutableStateOf(AppSort.TIME) }
    var showAll by remember { mutableStateOf(false) }
    val sorted = when (sort) {
        AppSort.TIME -> stats.apps
        AppSort.LAUNCHES -> stats.apps.sortedByDescending { it.launches }
        AppSort.NOTIFICATIONS -> stats.apps.sortedByDescending { it.notifications }
        AppSort.CHANGE -> stats.apps.sortedByDescending { it.total - (previousApps[it.packageName] ?: 0) }
    }
    val total = stats.apps.sumOf { it.total }.coerceAtLeast(1)
    Panel(
        "All apps",
        subtitle = "${stats.apps.size} apps · ${Format.duration(total)} total · tap for details",
        contentPadding = PaddingValues(top = 6.dp, bottom = 4.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("SORT", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint))
            Spacer(Modifier.width(10.dp))
            SegmentedControl(AppSort.entries.map { it to it.label }, sort, { sort = it }, Modifier.weight(1f), compact = true)
        }
        Spacer(Modifier.height(6.dp))
        if (sorted.isEmpty()) EmptyHint("No app usage in this period.", Modifier.padding(horizontal = 14.dp))
        val shown = if (showAll) sorted else sorted.take(20)
        shown.forEachIndexed { idx, a ->
            Divider()
            AppStatRow(
                rank = idx + 1,
                usage = a,
                label = apps[a.packageName]?.label ?: a.packageName,
                total = total,
                previous = previousApps[a.packageName],
                hasPrevious = previousApps.isNotEmpty(),
                onClick = { onOpenApp(a.packageName) },
            )
        }
        if (sorted.size > 20) {
            Divider()
            Text(
                if (showAll) "SHOW TOP 20" else "SHOW ALL ${sorted.size}",
                style = LabelStyle.copy(color = Palette.Accent),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { showAll = !showAll }.padding(vertical = 12.dp),
            )
        }
    }
}

/** One app with its own mini-dashboard: time, change, share, trend sparkline and key figures. */
@Composable
private fun AppStatRow(
    rank: Int,
    usage: AppUsage,
    label: String,
    total: Long,
    previous: Long?,
    hasPrevious: Boolean,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(rank.toString().padStart(2, '0'), style = MetaStyle.copy(color = Palette.TextFaint), modifier = Modifier.width(24.dp))
            AppIcon(usage.packageName, 34.dp, label = label)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(AppCategories.label(usage.category).uppercase(), style = LabelStyle.copy(fontSize = 8.sp, color = Palette.TextFaint))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Format.duration(usage.total), style = NumberStyle.copy(fontSize = 15.sp))
                when {
                    previous != null -> Format.delta(usage.total, previous)?.let { DeltaBadge(it) }
                    hasPrevious -> Text("NEW", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.Accent))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(start = 24.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProportionBar(usage.total.toFloat() / total, Palette.Accent, Modifier.weight(1f), height = 3.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(Format.percent(usage.total.toDouble() / total), style = MetaStyle.copy(fontSize = 10.sp, color = Palette.TextDim), modifier = Modifier.width(32.dp), textAlign = TextAlign.End)
                }
            }
            Spacer(Modifier.width(12.dp))
            Sparkline(usage.buckets, Modifier.width(72.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.padding(start = 24.dp)) {
            MiniStat("Opens", "${usage.launches}", Modifier.weight(1f))
            MiniStat("Avg", Format.durationPrecise(usage.avgSession), Modifier.weight(1f))
            MiniStat("Peak", usage.peakHour?.let { "${it.toString().padStart(2, '0')}h" } ?: "–", Modifier.weight(0.8f))
            MiniStat("Days", "${usage.activeDays}", Modifier.weight(0.7f))
            MiniStat("Notif.", "${usage.notifications}", Modifier.weight(0.8f))
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label.uppercase(), style = LabelStyle.copy(fontSize = 8.sp, color = Palette.TextFaint))
        Text(value, style = NumberStyle.copy(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), maxLines = 1)
    }
}

/** App detail: facts about one app in the period. */
@Composable
fun AppFactsPanel(stats: Stats, countNotifications: Boolean) {
    val usage = stats.apps.firstOrNull() ?: return
    val zone = ZoneId.systemDefault()
    val tf = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")
    Panel("Usage profile", contentPadding = PaddingValues(0.dp)) {
        MetricGrid(
            listOf(
                { m -> MetricTile("Active days", "${usage.activeDays} / ${stats.days.size}", m, caption = "days with use") },
                { m -> MetricTile("Per active day", Format.duration(if (usage.activeDays > 0) usage.total / usage.activeDays else 0), m, caption = "average") },
                { m -> MetricTile("Median session", Format.durationPrecise(usage.medianSession), m, caption = "longest ${Format.durationPrecise(usage.longestSession)}") },
                { m -> MetricTile("Peak hour", usage.peakHour?.let { "${it.toString().padStart(2, '0')}:00" } ?: "–", m, caption = "most use") },
                { m -> MetricTile("Opens / day", "%.1f".format(if (stats.days.isNotEmpty()) usage.launches.toDouble() / stats.days.size else 0.0), m, caption = "${usage.launches} in total") },
                { m -> MetricTile("Notif. / open", if (countNotifications && usage.launches > 0) "%.1f".format(usage.notifications.toDouble() / usage.launches) else "–", m, caption = "${usage.notifications} received") },
                { m ->
                    val unlocks = stats.unlockBehaviour.sessions
                    MetricTile(
                        "First after unlock", "${usage.firstAfterUnlock}×", m,
                        caption = if (unlocks > 0) "${Format.percent(usage.firstAfterUnlock.toDouble() / unlocks)} of $unlocks unlocks" else "no unlocks",
                    )
                },
                { m -> MetricTile("Background", Format.duration(usage.backgroundTime), m, caption = "music, calls, navigation…") },
            ),
        )
        Divider()
        Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
            DataRow("First use in period", usage.firstUsed?.let { tf.format(Instant.ofEpochMilli(it).atZone(zone)) } ?: "–")
            Divider()
            DataRow("Last used", usage.lastUsed?.let { tf.format(Instant.ofEpochMilli(it).atZone(zone)) } ?: "–")
        }
    }
}

/** Foreground-service time: apps working while you are not looking at them. */
@Composable
fun BackgroundPanel(stats: Stats, apps: Map<String, AppInfoEntity>, onOpenApp: (String) -> Unit) {
    val bg = stats.background
    val onScreen = stats.apps.associate { it.packageName to it.total }
    Panel(
        "Background activity",
        subtitle = "Apps running in the background (music, navigation, calls, sync). Not part of screen time.",
        contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp),
    ) {
        if (bg.isEmpty()) {
            EmptyHint("No background activity recorded in this period (needs Android 10 or newer).", Modifier.padding(horizontal = 14.dp))
            return@Panel
        }
        val max = bg.first().total
        bg.take(12).forEachIndexed { i, b ->
            if (i > 0) Divider(Modifier.padding(start = 14.dp))
            Row(
                Modifier.fillMaxWidth().clickable { onOpenApp(b.packageName) }.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(b.packageName, 30.dp, label = apps[b.packageName]?.label)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(apps[b.packageName]?.label ?: b.packageName.substringAfterLast('.'), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(Format.duration(b.total), style = NumberStyle.copy(fontSize = 13.sp))
                    }
                    Spacer(Modifier.height(4.dp))
                    ProportionBar(b.total.toFloat() / max, Palette.Steel, height = 3.dp)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "${b.sessions}× · longest ${Format.duration(b.longest)} · ${Format.duration(onScreen[b.packageName] ?: 0)} on screen",
                        style = MetaStyle.copy(fontSize = 10.sp),
                    )
                }
            }
        }
    }
}
