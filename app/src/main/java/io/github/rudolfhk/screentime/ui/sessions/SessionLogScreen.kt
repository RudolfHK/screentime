package io.github.rudolfhk.screentime.ui.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rudolfhk.screentime.AppContainer
import io.github.rudolfhk.screentime.container
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.core.LogSession
import io.github.rudolfhk.screentime.core.PeriodSelection
import io.github.rudolfhk.screentime.core.RangeKind
import io.github.rudolfhk.screentime.core.TimeRanges
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.data.StatsBundle
import io.github.rudolfhk.screentime.ui.components.AppIcon
import io.github.rudolfhk.screentime.ui.components.ControlShape
import io.github.rudolfhk.screentime.ui.components.DayTimeline
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.EmptyHint
import io.github.rudolfhk.screentime.ui.components.Gutter
import io.github.rudolfhk.screentime.ui.components.Legend
import io.github.rudolfhk.screentime.ui.components.MetricGrid
import io.github.rudolfhk.screentime.ui.components.MetricTile
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.SegmentedControl
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalCoroutinesApi::class)
class SessionLogViewModel(c: AppContainer, initial: LocalDate) : ViewModel() {
    val day = MutableStateFlow(initial)
    val bundle: StateFlow<StatsBundle?> = day
        .flatMapLatest { c.stats.stats(PeriodSelection(RangeKind.DAY, it), null, null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

@Composable
fun SessionLogScreen(initialDay: LocalDate, onBack: () -> Unit, onOpenApp: (String) -> Unit) {
    val context = LocalContext.current
    val vm: SessionLogViewModel = viewModel(key = "sessions-$initialDay") { SessionLogViewModel(context.container, initialDay) }
    val day by vm.day.collectAsStateWithLifecycle()
    val bundle by vm.bundle.collectAsStateWithLifecycle()
    SessionLogContent(day, bundle, onDay = { vm.day.value = it }, onBack = onBack, onOpenApp = onOpenApp)
}

private enum class Filter(val label: String) { ALL("All"), UNLOCKED("Unlocked"), GLANCES("Glances") }

/** Every screen session of one day with timestamps and the apps used in it. */
@Composable
fun SessionLogContent(
    day: LocalDate,
    bundle: StatsBundle?,
    onDay: (LocalDate) -> Unit,
    onBack: () -> Unit,
    onOpenApp: (String) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val log = bundle?.sessionLog.orEmpty()
    val shown = log
        .filter {
            when (filter) {
                Filter.ALL -> true
                Filter.UNLOCKED -> it.unlocked
                Filter.GLANCES -> !it.unlocked
            }
        }
        .let { if (newestFirst) it.reversed() else it }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.padding(end = Gutter, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Palette.Text) }
                Column(Modifier.weight(1f)) {
                    Text("Session log", fontSize = 22.sp, color = Palette.Text)
                    Text("Every screen session with timestamps", style = MetaStyle.copy(color = Palette.TextDim))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = Gutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DayStepper(day, today, onDay)
                if (bundle != null) {
                    val unlocked = log.filter { it.unlocked }
                    val gaps = log.mapNotNull { it.gapBefore }.sorted()
                    Panel(contentPadding = PaddingValues(0.dp)) {
                        MetricGrid(
                            listOf(
                                { m -> MetricTile("Sessions", "${log.size}", m, caption = "${unlocked.size} unlocked · ${log.size - unlocked.size} glances") },
                                { m -> MetricTile("Screen time", Format.duration(bundle.stats.summary.screenTime), m, caption = "unlocked use") },
                                { m -> MetricTile("Longest", Format.durationPrecise(unlocked.maxOfOrNull { it.end - it.unlockAt!! } ?: 0), m, caption = "single session") },
                                { m -> MetricTile("Typical gap", Format.duration(gaps.getOrNull(gaps.size / 2) ?: 0), m, caption = "median between sessions") },
                            ),
                        )
                    }
                    if (bundle.timeline.isNotEmpty()) {
                        val dr = TimeRanges.dayRange(day, zone)
                        Panel("Timeline") {
                            DayTimeline(bundle.timeline, dr.start, dr.end, System.currentTimeMillis())
                            Spacer(Modifier.height(6.dp))
                            Legend(listOf(Palette.Accent to "unlocked", Palette.TextFaint to "glance"))
                        }
                    }
                    SegmentedControl(Filter.entries.map { it to it.label }, filter, { filter = it }, Modifier.fillMaxWidth(), compact = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${shown.size} SESSIONS", style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint), modifier = Modifier.weight(1f))
                        Text(
                            if (newestFirst) "NEWEST FIRST ⇅" else "OLDEST FIRST ⇅",
                            style = LabelStyle.copy(color = Palette.Accent),
                            modifier = Modifier.clickable { newestFirst = !newestFirst }.padding(6.dp),
                        )
                    }
                }
            }
        }
        when {
            bundle == null -> item { EmptyHint("Loading…", Modifier.padding(horizontal = Gutter)) }
            shown.isEmpty() -> item { EmptyHint("No sessions recorded on this day.", Modifier.padding(horizontal = Gutter)) }
            else -> items(shown, key = { it.start }) { s ->
                Column(Modifier.padding(horizontal = Gutter).padding(top = 8.dp)) {
                    SessionCard(s, bundle.apps, onOpenApp)
                }
            }
        }
    }
}

@Composable
private fun DayStepper(day: LocalDate, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val canNext = day.isBefore(today)
    Row(
        Modifier.fillMaxWidth().border(1.dp, Palette.Outline, ControlShape).background(Palette.Surface, ControlShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onDay(day.minusDays(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day", tint = Palette.Text)
        }
        Text(
            when (day) {
                today -> "Today"
                today.minusDays(1) -> "Yesterday"
                else -> DateTimeFormatter.ofPattern("EEEE, d MMM yyyy").format(day)
            },
            style = NumberStyle.copy(fontSize = 13.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onDay(day.plusDays(1)) }, enabled = canNext) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day", tint = if (canNext) Palette.Text else Palette.TextFaint)
        }
    }
}

private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

private fun t(ts: Long): String = TIME.format(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()))

@Composable
private fun SessionCard(s: LogSession, apps: Map<String, AppInfoEntity>, onOpenApp: (String) -> Unit) {
    val accent = if (s.unlocked) Palette.Accent else Palette.TextFaint
    Row(
        Modifier
            .fillMaxWidth()
            .border(1.dp, Palette.Outline, ControlShape)
            .background(Palette.Surface, ControlShape)
            .height(IntrinsicSize.Min),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(accent))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t(s.start), style = NumberStyle.copy(fontSize = 15.sp))
                Text("  →  " + t(s.end), style = MetaStyle.copy(fontSize = 12.sp, color = Palette.TextDim))
                Spacer(Modifier.weight(1f))
                Text(Format.durationPrecise(s.duration), style = NumberStyle.copy(fontSize = 14.sp, color = accent))
            }
            Spacer(Modifier.height(3.dp))
            val meta = buildList {
                add(if (s.unlocked) "UNLOCKED" else "GLANCE")
                // Only worth mentioning when the screen was on a while before unlocking (read, then unlocked).
                s.unlockAt?.let { u -> if (u - s.start >= 3_000) add("unlocked after ${Format.durationPrecise(u - s.start)}") }
                if (s.notifications > 0) add("${s.notifications} notif.")
                s.gapBefore?.let { add("${Format.duration(it)} after previous") }
            }
            Text(meta.joinToString(" · "), style = LabelStyle.copy(fontSize = 9.sp, color = Palette.TextFaint))
            if (s.apps.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                s.apps.forEachIndexed { i, a ->
                    if (i > 0) Divider(Modifier.padding(start = 28.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenApp(a.packageName) }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(a.packageName, 20.dp, label = apps[a.packageName]?.label)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            apps[a.packageName]?.label ?: a.packageName,
                            fontSize = 13.sp, color = Palette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(t(a.start), style = MetaStyle.copy(fontSize = 11.sp, color = Palette.TextDim))
                        Text(
                            Format.durationPrecise(a.end - a.start),
                            style = NumberStyle.copy(fontSize = 12.sp),
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(64.dp),
                        )
                    }
                }
            } else if (s.unlocked) {
                Spacer(Modifier.height(4.dp))
                Text("Unlocked, no app opened (home screen / notifications)", style = MetaStyle.copy(fontSize = 11.sp))
            }
        }
    }
}
