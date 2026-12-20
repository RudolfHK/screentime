package io.github.rudolfhk.screentime.ui.stats

import androidx.compose.foundation.background
import java.time.format.DateTimeFormatter
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Folder
import io.github.rudolfhk.screentime.data.StatsRequest
import io.github.rudolfhk.screentime.data.CompareMode
import io.github.rudolfhk.screentime.core.TimeWindow
import io.github.rudolfhk.screentime.core.AppGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rudolfhk.screentime.AppContainer
import io.github.rudolfhk.screentime.container
import io.github.rudolfhk.screentime.core.AppCategories
import io.github.rudolfhk.screentime.core.PeriodSelection
import io.github.rudolfhk.screentime.core.RangeKind
import io.github.rudolfhk.screentime.core.TimeRanges
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.data.StatsBundle
import io.github.rudolfhk.screentime.ui.components.AppIcon
import io.github.rudolfhk.screentime.ui.components.ControlShape
import io.github.rudolfhk.screentime.ui.components.EmptyHint
import io.github.rudolfhk.screentime.ui.components.FilterChip
import io.github.rudolfhk.screentime.ui.components.Gutter
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.ScreenHeader
import io.github.rudolfhk.screentime.ui.components.SectionTabs
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.ZoneId

data class StatsFilter(
    val selection: PeriodSelection = PeriodSelection(RangeKind.WEEK, LocalDate.now()),
    val packages: Set<String>? = null,
    val category: Int? = null,
    val groupId: Long? = null,
    val window: TimeWindow? = null,
    val compare: CompareMode = CompareMode.PREVIOUS,
    val compareStart: LocalDate? = null,
    val compareEnd: LocalDate? = null,
) {
    fun toRequest() = StatsRequest(selection, packages, category, groupId, window, compare, compareStart, compareEnd)
    val anyFilter: Boolean get() = packages != null || category != null || groupId != null || (window != null && !window.allDay)
}

enum class StatsSection(val label: String) { OVERVIEW("Overview"), APPS("Apps"), PATTERNS("Patterns"), DAYS("Days") }

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(c: AppContainer) : ViewModel() {
    val filter = MutableStateFlow(StatsFilter())

    val bundle: StateFlow<StatsBundle?> = filter
        .flatMapLatest { c.stats.stats(it.toRequest()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val apps: StateFlow<List<AppInfoEntity>> = c.db.usageDao().apps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var knownToday = LocalDate.now()

    fun select(sel: PeriodSelection) = filter.update { it.copy(selection = sel) }

    /** After midnight, a selection that was anchored on "today" moves on to the new day. */
    fun rollDay() {
        val today = LocalDate.now()
        if (today == knownToday) return
        filter.update { f ->
            if (f.selection.kind != RangeKind.CUSTOM && f.selection.anchor == knownToday) f.copy(selection = f.selection.copy(anchor = today)) else f
        }
        knownToday = today
    }
    fun setPackages(p: Set<String>?) = filter.update { it.copy(packages = p?.takeIf { s -> s.isNotEmpty() }, groupId = null) }
    fun setCategory(c: Int?) = filter.update { it.copy(category = c) }
    fun update(f: StatsFilter) { filter.value = f }
}

@Composable
fun StatsScreen(onOpenApp: (String, PeriodSelection) -> Unit, onOpenDay: (LocalDate) -> Unit, onManageGroups: () -> Unit = {}) {
    val context = LocalContext.current
    val vm: StatsViewModel = viewModel { StatsViewModel(context.container) }
    val filter by vm.filter.collectAsStateWithLifecycle()
    val bundle by vm.bundle.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.rollDay() }
    StatsContent(
        filter = filter,
        bundle = bundle,
        allApps = apps,
        onSelectPeriod = vm::select,
        onSetPackages = vm::setPackages,
        onSetCategory = vm::setCategory,
        onOpenApp = { onOpenApp(it, filter.selection) },
        onOpenDay = onOpenDay,
        onUpdateFilter = vm::update,
        onManageGroups = onManageGroups,
    )
}

@Composable
fun StatsContent(
    filter: StatsFilter,
    bundle: StatsBundle?,
    allApps: List<AppInfoEntity>,
    onSelectPeriod: (PeriodSelection) -> Unit,
    onSetPackages: (Set<String>?) -> Unit,
    onSetCategory: (Int?) -> Unit,
    onOpenApp: (String) -> Unit,
    initialSection: StatsSection = StatsSection.OVERVIEW,
    onOpenDay: (LocalDate) -> Unit = {},
    onUpdateFilter: (StatsFilter) -> Unit = {},
    onManageGroups: () -> Unit = {},
) {
    var section by rememberSaveable { mutableStateOf(initialSection) }
    var showAppPicker by remember { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            "Statistics",
            subtitle = bundle?.stats?.range?.let { TimeRanges.label(filter.selection, it, zone, LocalDate.now(zone)) },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PeriodControls(filter.selection, bundle?.stats?.range, onSelect = onSelectPeriod)
            FilterRow(
                filter, allApps, bundle?.groups.orEmpty(),
                onPickApps = { showAppPicker = true },
                onCategory = onSetCategory,
                onUpdate = onUpdateFilter,
                onManageGroups = onManageGroups,
                onClear = { onUpdateFilter(filter.copy(packages = null, category = null, groupId = null, window = null)) },
            )
            SectionTabs(StatsSection.entries.map { it to it.label }, section, { section = it })

            val b = bundle
            when {
                b == null -> EmptyHint("Loading…")
                b.firstTrackedAt == null -> Panel { EmptyHint("No data yet. Start tracking in the Tracker tab.") }
                else -> {
                    val st = b.stats
                    val goal = b.settings.dailyGoalMinutes * 60_000L
                    when (section) {
                        StatsSection.OVERVIEW -> {
                            SummaryPanel(st, b.previous, b.settings.countNotifications)
                            InsightsPanel(b.insights)
                            TrendPanel(st, goal)
                            LongTermTrendPanel(st)
                            TopAppsPanel(st, b.apps, b.previousApps, onOpenApp, onSeeAll = { section = StatsSection.APPS })
                            ComparisonPanel(st, b.previous, b.previousRange, b.partialComparison, b.settings.countNotifications)
                            CoveragePanel(st.coverage, st.range, b.log, b.settings)
                        }
                        StatsSection.APPS -> {
                            GroupsPanel(st, onOpenGroup = { onUpdateFilter(filter.copy(groupId = it, packages = null)) }, onManage = onManageGroups)
                            if (filter.category == null) CategoryPanel(st, onSelectCategory = onSetCategory)
                            AppTimelinePanel(st, b.apps)
                            AppRankingPanel(st, b.apps, b.previousApps, onOpenApp)
                            BackgroundPanel(st, b.apps, onOpenApp)
                        }
                        StatsSection.PATTERNS -> {
                            UnlockBehaviourPanel(st, b.apps, onOpenApp)
                            HourlyPanel(st)
                            HeatmapPanel(st)
                            NotificationsPanel(st, b.apps, b.settings.countNotifications)
                            WeekdayPanel(st)
                            HabitsPanel(st)
                            SessionLengthPanel(st)
                            GoalPanel(st, goal)
                        }
                        StatsSection.DAYS -> {
                            HighlightsPanel(st)
                            CalendarPanel(st, goal, onOpenDay)
                            DailyLogPanel(st, goal, b.apps, onOpenDay = onOpenDay)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showAppPicker) {
        AppPickerSheet(
            title = "Filter by apps",
            apps = allApps,
            initial = filter.packages ?: emptySet(),
            onDismiss = { showAppPicker = false },
            onApply = { onSetPackages(it); showAppPicker = false },
        )
    }
}

@Composable
private fun FilterRow(
    filter: StatsFilter,
    apps: List<AppInfoEntity>,
    groups: List<AppGroup>,
    onPickApps: () -> Unit,
    onCategory: (Int?) -> Unit,
    onUpdate: (StatsFilter) -> Unit,
    onManageGroups: () -> Unit,
    onClear: () -> Unit,
) {
    var catMenu by remember { mutableStateOf(false) }
    var groupMenu by remember { mutableStateOf(false) }
    var timeMenu by remember { mutableStateOf(false) }
    var compareMenu by remember { mutableStateOf(false) }
    var customWindow by remember { mutableStateOf(false) }
    var customCompare by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val pk = filter.packages
        val group = groups.firstOrNull { it.id == filter.groupId }
        val appLabel = when {
            pk == null -> "All apps"
            pk.size == 1 -> apps.firstOrNull { it.packageName == pk.first() }?.label ?: pk.first()
            else -> "${pk.size} apps"
        }
        FilterChip(appLabel, pk != null, icon = Icons.Filled.Apps, onClick = onPickApps)
        Box {
            FilterChip(group?.name ?: "Group", group != null, icon = Icons.Filled.Folder) { groupMenu = true }
            DropdownMenu(expanded = groupMenu, onDismissRequest = { groupMenu = false }, containerColor = Palette.SurfaceHigh, shape = ControlShape) {
                DropdownMenuItem(text = { Text("No group filter") }, onClick = { onUpdate(filter.copy(groupId = null)); groupMenu = false })
                groups.forEach { g ->
                    DropdownMenuItem(text = { Text(g.name) }, onClick = { onUpdate(filter.copy(groupId = g.id, packages = null)); groupMenu = false })
                }
                DropdownMenuItem(text = { Text("Manage groups…", color = Palette.Accent) }, onClick = { groupMenu = false; onManageGroups() })
            }
        }
        Box {
            FilterChip(filter.category?.let(AppCategories::label) ?: "All categories", filter.category != null, icon = Icons.Filled.Category) { catMenu = true }
            DropdownMenu(expanded = catMenu, onDismissRequest = { catMenu = false }, containerColor = Palette.SurfaceHigh, shape = ControlShape) {
                DropdownMenuItem(text = { Text("All categories") }, onClick = { onCategory(null); catMenu = false })
                AppCategories.all.forEach { c ->
                    DropdownMenuItem(text = { Text(AppCategories.label(c)) }, onClick = { onCategory(c); catMenu = false })
                }
            }
        }
        Box {
            val w = filter.window?.takeIf { !it.allDay }
            FilterChip(w?.label() ?: "All day", w != null, icon = Icons.Filled.Schedule) { timeMenu = true }
            DropdownMenu(expanded = timeMenu, onDismissRequest = { timeMenu = false }, containerColor = Palette.SurfaceHigh, shape = ControlShape) {
                DropdownMenuItem(text = { Text("All day") }, onClick = { onUpdate(filter.copy(window = null)); timeMenu = false })
                TimeWindow.PRESETS.forEach { (name, preset) ->
                    DropdownMenuItem(text = { Text("$name  ${preset.label()}") }, onClick = { onUpdate(filter.copy(window = preset)); timeMenu = false })
                }
                DropdownMenuItem(text = { Text("Custom…", color = Palette.Accent) }, onClick = { timeMenu = false; customWindow = true })
            }
        }
        Box {
            val cmpLabel = when (filter.compare) {
                CompareMode.PREVIOUS -> "vs previous"
                CompareMode.LAST_YEAR -> "vs last year"
                CompareMode.NONE -> "No comparison"
                CompareMode.CUSTOM -> "vs " + (filter.compareStart?.let { DateTimeFormatter.ofPattern("d MMM").format(it) } ?: "custom")
            }
            FilterChip(cmpLabel, filter.compare != CompareMode.PREVIOUS, icon = Icons.AutoMirrored.Filled.CompareArrows) { compareMenu = true }
            DropdownMenu(expanded = compareMenu, onDismissRequest = { compareMenu = false }, containerColor = Palette.SurfaceHigh, shape = ControlShape) {
                listOf(CompareMode.PREVIOUS, CompareMode.LAST_YEAR, CompareMode.NONE).forEach { mode ->
                    DropdownMenuItem(text = { Text(mode.label) }, onClick = { onUpdate(filter.copy(compare = mode)); compareMenu = false })
                }
                DropdownMenuItem(text = { Text("Custom range…", color = Palette.Accent) }, onClick = { compareMenu = false; customCompare = true })
            }
        }
        if (filter.anyFilter) {
            FilterChip("Clear", false, icon = Icons.Filled.Close, onClick = onClear)
        }
    }
    if (customWindow) {
        TimeWindowDialog(
            initial = filter.window ?: TimeWindow(9, 17),
            onDismiss = { customWindow = false },
            onApply = { onUpdate(filter.copy(window = it)); customWindow = false },
        )
    }
    if (customCompare) {
        DateRangeDialog(
            title = "Compare with",
            initialStart = filter.compareStart,
            initialEnd = filter.compareEnd,
            onDismiss = { customCompare = false },
            onApply = { s, e ->
                onUpdate(filter.copy(compare = CompareMode.CUSTOM, compareStart = s, compareEnd = e))
                customCompare = false
            },
        )
    }
}

/** Pick a daily time window by hour (e.g. 22:00 – 06:00). */
@Composable
private fun TimeWindowDialog(initial: TimeWindow, onDismiss: () -> Unit, onApply: (TimeWindow) -> Unit) {
    var start by remember { mutableStateOf(initial.startHour) }
    var end by remember { mutableStateOf(initial.endHour % 24) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Time of day") },
        text = {
            Column {
                Text("Only usage inside this window is counted, every day.", fontSize = 12.sp, color = Palette.TextDim)
                Spacer(Modifier.height(12.dp))
                HourStepper("From", start) { start = it }
                HourStepper("Until", end) { end = it }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (start == end) "Whole day" else "${TimeWindow(start, end).hours} hours per day",
                    style = MetaStyle,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onApply(TimeWindow(start, end)) }) { Text("APPLY", color = Palette.Accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = Palette.TextDim) } },
        containerColor = Palette.Surface,
        shape = ControlShape,
    )
}

@Composable
private fun HourStepper(label: String, hour: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label.uppercase(), style = LabelStyle, modifier = Modifier.weight(1f))
        TextButton(onClick = { onChange((hour + 23) % 24) }) { Text("−", color = Palette.Text, fontSize = 18.sp) }
        Text(hour.toString().padStart(2, '0') + ":00", style = NumberStyle.copy(fontSize = 18.sp), modifier = Modifier.width(72.dp), textAlign = TextAlign.Center)
        TextButton(onClick = { onChange((hour + 1) % 24) }) { Text("+", color = Palette.Text, fontSize = 18.sp) }
    }
}

/** Multi-select list of apps with search. Used for filters and exclusions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerSheet(
    title: String,
    apps: List<AppInfoEntity>,
    initial: Set<String>,
    onDismiss: () -> Unit,
    onApply: (Set<String>) -> Unit,
    applyLabel: String = "Apply",
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selected by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = Palette.Surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
    ) {
        Column(Modifier.padding(horizontal = Gutter)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("${selected.size} selected", style = MetaStyle)
                }
                TextButton(onClick = { selected = emptySet() }) { Text("NONE", color = Palette.TextDim) }
                TextButton(onClick = { onApply(selected) }) { Text(applyLabel.uppercase(), color = Palette.Accent) }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text("Search apps") },
                singleLine = true,
                shape = ControlShape,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Outline, cursorColor = Palette.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            val list = apps
                .filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
                .sortedWith(compareByDescending<AppInfoEntity> { it.packageName in initial }.thenBy { it.label.lowercase() })
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
                items(list, key = { it.packageName }) { app ->
                    val checked = app.packageName in selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { selected = if (checked) selected - app.packageName else selected + app.packageName }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.packageName, 32.dp, label = app.label)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(app.label, fontSize = 14.sp)
                            Text(app.packageName, style = MetaStyle.copy(fontSize = 10.sp))
                        }
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selected = if (it) selected + app.packageName else selected - app.packageName },
                            colors = CheckboxDefaults.colors(checkedColor = Palette.Accent, checkmarkColor = Palette.Bg, uncheckedColor = Palette.TextFaint),
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp).background(Palette.Surface))
        }
    }
}
