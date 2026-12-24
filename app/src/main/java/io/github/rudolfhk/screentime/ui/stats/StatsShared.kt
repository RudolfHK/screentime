package io.github.rudolfhk.screentime.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rudolfhk.screentime.core.Granularity
import io.github.rudolfhk.screentime.core.Stats
import io.github.rudolfhk.screentime.core.TimeRanges
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal val NoPadding = PaddingValues(0.dp)

/** Short axis labels and long detail labels for the buckets of [stats]. */
fun bucketLabels(stats: Stats): Pair<List<String>, List<String>> {
    val zone = ZoneId.systemDefault()
    val short = stats.buckets.map { TimeRanges.bucketLabel(it.start, stats.granularity, zone) }
    val long = stats.buckets.map { b ->
        val z = Instant.ofEpochMilli(b.start).atZone(zone)
        when (stats.granularity) {
            Granularity.HOUR -> DateTimeFormatter.ofPattern("HH:00").format(z)
            Granularity.DAY -> DateTimeFormatter.ofPattern("EEE d MMM").format(z)
            Granularity.WEEK -> "Week of " + DateTimeFormatter.ofPattern("d MMM").format(z)
            Granularity.MONTH -> DateTimeFormatter.ofPattern("MMMM yyyy").format(z)
        }
    }
    return short to long
}

fun currentBucket(stats: Stats): Int? {
    val now = System.currentTimeMillis()
    return stats.buckets.indexOfFirst { now >= it.start && now < it.end }.takeIf { it >= 0 }
}

fun unitLabel(stats: Stats) = when (stats.granularity) {
    Granularity.HOUR -> "per hour"
    Granularity.DAY -> "per day"
    Granularity.WEEK -> "per week"
    Granularity.MONTH -> "per month"
}

@Composable
internal fun TableHeader(columns: List<Pair<String, Float>>) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.Start,
    ) {
        columns.forEach { (label, w) ->
            Text(label.uppercase(), style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint), modifier = Modifier.weight(w))
        }
    }
    Divider()
}
