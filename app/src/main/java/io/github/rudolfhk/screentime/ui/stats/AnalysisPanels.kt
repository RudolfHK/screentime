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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.core.Insight
import io.github.rudolfhk.screentime.core.InsightKind
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.core.Trend
import io.github.rudolfhk.screentime.ui.components.CalendarDay
import io.github.rudolfhk.screentime.ui.components.CalendarHeatmap
import io.github.rudolfhk.screentime.ui.components.DataRow
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.PrimaryButton
import io.github.rudolfhk.screentime.ui.components.ProportionBar
import io.github.rudolfhk.screentime.ui.components.Sparkline
import io.github.rudolfhk.screentime.ui.components.StatusDot
import io.github.rudolfhk.screentime.ui.components.TrendLineChart
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** Plain-language observations about the selected period. */
@Composable
fun InsightsPanel(insights: List<Insight>) {
    if (insights.isEmpty()) return
    Panel("Insights", subtitle = "What stands out in this period", contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
        insights.forEachIndexed { i, insight ->
            if (i > 0) Divider()
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
                val (c, mark) = when (insight.kind) {
                    InsightKind.GOOD -> Palette.Good to "▼"
                    InsightKind.BAD -> Palette.Bad to "▲"
                    InsightKind.NEUTRAL -> Palette.Accent to "●"
                }
                Text(mark, style = NumberStyle.copy(fontSize = 11.sp, color = c), modifier = Modifier.width(18.dp).padding(top = 1.dp))
                Text(insight.text, fontSize = 13.sp, color = Palette.Text, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Daily totals with 7- and 30-day moving averages: habits through day-to-day noise. */
@Composable
fun LongTermTrendPanel(stats: Stats) {
    // Finished days only: a still-running today would end every line with a dip.
    val days = stats.days.take(stats.insights.completeDays)
    if (days.size < 14) return
    val daily = days.map { if (stats.filtered) it.appTime else it.screenTime }
    val ma7 = Trend.movingAverage(daily, 7)
    val ma30 = Trend.movingAverage(daily, 30)
    val change = Trend.relativeChange(daily)
    val df = DateTimeFormatter.ofPattern("d MMM")
    Panel(
        "Long-term trend",
        subtitle = change?.let {
            val p = (abs(it) * 100).roundToInt()
            when {
                p < 5 -> "Stable over these ${daily.size} days"
                it < 0 -> "Trending down ${p} % over these ${daily.size} days"
                else -> "Trending up ${p} % over these ${daily.size} days"
            }
        },
    ) {
        TrendLineChart(daily, ma7, ma30, days.map { df.format(it.date) }, Format::duration)
        Spacer(Modifier.height(10.dp))
        Divider()
        Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            listOf(
                "First 7 days" to ma7.getOrNull(6),
                "Last 7 days" to ma7.lastOrNull(),
                "Last 30 days" to ma30.lastOrNull()?.takeIf { daily.size >= 30 },
            ).forEach { (label, v) ->
                Column(Modifier.weight(1f)) {
                    Text(label.uppercase(), style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint))
                    Text(v?.let { Format.duration(it) + "/d" } ?: "–", style = NumberStyle.copy(fontSize = 13.sp))
                }
            }
        }
    }
}

/** User-defined app groups: combined time, limit progress and trend. */
@Composable
fun GroupsPanel(stats: Stats, onOpenGroup: (Long) -> Unit, onManage: () -> Unit) {
    Panel(
        "App groups",
        subtitle = if (stats.groups.isEmpty()) null else "Tap a group to filter all statistics by it",
        trailing = {
            Text("MANAGE →", style = LabelStyle.copy(color = Palette.Accent), modifier = Modifier.clickable(onClick = onManage).padding(6.dp))
        },
        contentPadding = PaddingValues(top = 6.dp, bottom = 6.dp),
    ) {
        if (stats.groups.isEmpty()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text(
                    "Group apps your own way – e.g. \"Work\", \"Social\", \"Games\" – to see their combined time and set a daily limit per group.",
                    fontSize = 12.sp, color = Palette.TextDim,
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton("Create a group", onClick = onManage, outlined = true)
            }
            return@Panel
        }
        val total = stats.apps.sumOf { it.total }.coerceAtLeast(1)
        stats.groups.forEachIndexed { i, g ->
            if (i > 0) Divider(Modifier.padding(start = 14.dp))
            val color = Palette.series[g.group.color % Palette.series.size]
            Column(Modifier.fillMaxWidth().clickable { onOpenGroup(g.group.id) }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(color, size = 9.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(g.group.name, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${g.group.packages.size} apps · ${g.activeApps} used · ${g.launches} opens", style = MetaStyle.copy(fontSize = 10.sp))
                    }
                    Sparkline(g.buckets, Modifier.width(60.dp), color = color)
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(70.dp)) {
                        Text(Format.duration(g.total), style = NumberStyle.copy(fontSize = 14.sp))
                        Text(Format.percent(g.total.toDouble() / total), style = MetaStyle.copy(fontSize = 10.sp), textAlign = TextAlign.End)
                    }
                }
                if (g.group.goalMs > 0) {
                    Spacer(Modifier.height(8.dp))
                    val ratio = g.avgPerDay.toFloat() / g.group.goalMs
                    ProportionBar(ratio, if (ratio > 1f) Palette.Bad else color, height = 4.dp)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "⌀ ${Format.duration(g.avgPerDay)}/day of ${Format.duration(g.group.goalMs)} limit · over on ${g.daysOverGoal} of ${g.daily.size} days",
                        style = MetaStyle.copy(fontSize = 10.sp, color = if (g.daysOverGoal > 0) Palette.Bad else Palette.TextFaint),
                    )
                }
            }
        }
    }
}

/** Calendar of the period coloured by daily use; tap a day for its session log. */
@Composable
fun CalendarPanel(stats: Stats, goalMs: Long, onOpenDay: (LocalDate) -> Unit) {
    if (stats.days.size < 2) return
    val days = stats.days.map { d ->
        val v = if (stats.filtered) d.appTime else d.screenTime
        CalendarDay(d.date, v, goalMs > 0 && !stats.filtered && v > goalMs)
    }
    val active = days.filter { it.value > 0 }
    Panel("Calendar", subtitle = "Daily use · tap a day for its session log") {
        CalendarHeatmap(days, onOpenDay)
        Spacer(Modifier.height(10.dp))
        Divider()
        DataRow("Days with use", "${active.size} / ${days.size}")
        if (goalMs > 0 && !stats.filtered) DataRow("Over goal", "${days.count { it.overGoal }} days", valueColor = if (days.any { it.overGoal }) Palette.Bad else Palette.Good)
    }
}
