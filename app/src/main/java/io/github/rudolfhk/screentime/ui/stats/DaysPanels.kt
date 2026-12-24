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
import io.github.rudolfhk.screentime.ui.components.AppIcon
import androidx.compose.ui.text.style.TextOverflow
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.MetricGrid
import io.github.rudolfhk.screentime.ui.components.MetricTile
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.ProportionBar
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import java.time.format.DateTimeFormatter

@Composable
fun HighlightsPanel(stats: Stats) {
    val i = stats.insights
    val df = DateTimeFormatter.ofPattern("EEE d MMM")
    Panel("Highlights", contentPadding = NoPadding) {
        MetricGrid(
            listOf(
                { m -> MetricTile("Busiest day", i.busiestDay?.let { Format.duration(it.screenTime) } ?: "–", m, caption = i.busiestDay?.date?.let(df::format), valueColor = Palette.Accent) },
                { m -> MetricTile("Quietest day", i.quietestDay?.let { Format.duration(it.screenTime) } ?: "–", m, caption = i.quietestDay?.date?.let(df::format), valueColor = Palette.Good) },
                { m -> MetricTile("Tracked days", "${i.trackedDays}", m, caption = "in this period") },
                { m -> MetricTile("Avg / day", Format.duration(stats.summary.avgPerDay), m, caption = "%.1f unlocks / day".format(i.avgUnlocksPerDay)) },
            ),
        )
    }
}

@Composable
fun DailyLogPanel(
    stats: Stats,
    goalMs: Long,
    apps: Map<String, AppInfoEntity> = emptyMap(),
    onOpenDay: ((java.time.LocalDate) -> Unit)? = null,
) {
    var showAll by remember { mutableStateOf(false) }
    val days = stats.days.reversed()
    val maxT = days.maxOfOrNull { it.screenTime }?.coerceAtLeast(1) ?: 1
    val df = DateTimeFormatter.ofPattern("EEE dd.MM")
    val countHeader = if (stats.filtered) "Opens" else "Unl."
    Panel(
        "Daily log",
        subtitle = (if (stats.filtered) "Newest first" else "Newest first · top apps per day") + if (onOpenDay != null) " · tap a day for its sessions" else "",
        contentPadding = PaddingValues(bottom = 4.dp),
    ) {
        TableHeader(listOf("Date" to 1.25f, "Time" to 1.15f, countHeader to 0.6f, "First" to 0.75f, "Last" to 0.75f))
        val shown = if (showAll) days else days.take(31)
        shown.forEachIndexed { idx, d ->
            if (idx > 0) Divider()
            val over = goalMs > 0 && !stats.filtered && d.screenTime > goalMs
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (onOpenDay != null) Modifier.clickable { onOpenDay(d.date) } else Modifier)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(df.format(d.date), style = MetaStyle.copy(color = Palette.Text, fontSize = 12.sp), modifier = Modifier.weight(1.25f))
                    Text(Format.duration(d.screenTime), style = NumberStyle.copy(fontSize = 13.sp, color = if (over) Palette.Bad else Palette.Text), modifier = Modifier.weight(1.15f))
                    Text("${if (stats.filtered) d.launches else d.unlocks}", style = NumberStyle.copy(fontSize = 12.sp, color = Palette.TextDim), modifier = Modifier.weight(0.6f))
                    Text(d.firstUseMinute?.let(Format::minuteOfDay) ?: "–", style = MetaStyle.copy(fontSize = 12.sp, color = Palette.TextDim), modifier = Modifier.weight(0.75f))
                    Text(d.lastUseMinute?.let(Format::minuteOfDay) ?: "–", style = MetaStyle.copy(fontSize = 12.sp, color = Palette.TextDim), modifier = Modifier.weight(0.75f))
                }
                Spacer(Modifier.height(5.dp))
                ProportionBar(d.screenTime.toFloat() / maxT, if (over) Palette.Bad else Palette.Accent, height = 2.dp)
                if (!stats.filtered && d.topApps.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        d.topApps.forEach { (pkg, t) ->
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(pkg, 16.dp, label = apps[pkg]?.label)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    apps[pkg]?.label ?: pkg.substringAfterLast('.'),
                                    style = MetaStyle.copy(fontSize = 10.sp, color = Palette.TextDim),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(Format.duration(t), style = NumberStyle.copy(fontSize = 10.sp, color = Palette.Text, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), maxLines = 1)
                            }
                        }
                        repeat(3 - d.topApps.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (days.size > 31) {
            Divider()
            Text(
                if (showAll) "SHOW LAST 31 DAYS" else "SHOW ALL ${days.size} DAYS",
                style = LabelStyle.copy(color = Palette.Accent),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clickable { showAll = !showAll }.padding(vertical = 12.dp),
            )
        }
    }
}
