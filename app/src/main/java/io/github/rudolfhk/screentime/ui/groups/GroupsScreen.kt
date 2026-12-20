package io.github.rudolfhk.screentime.ui.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.rudolfhk.screentime.AppContainer
import io.github.rudolfhk.screentime.container
import io.github.rudolfhk.screentime.core.AppGroup
import io.github.rudolfhk.screentime.core.Format
import io.github.rudolfhk.screentime.data.AppGroupEntity
import io.github.rudolfhk.screentime.data.AppInfoEntity
import io.github.rudolfhk.screentime.ui.components.AppIcon
import io.github.rudolfhk.screentime.ui.components.ControlShape
import io.github.rudolfhk.screentime.ui.components.Divider
import io.github.rudolfhk.screentime.ui.components.EmptyHint
import io.github.rudolfhk.screentime.ui.components.Gutter
import io.github.rudolfhk.screentime.ui.components.NavRow
import io.github.rudolfhk.screentime.ui.components.Panel
import io.github.rudolfhk.screentime.ui.components.PrimaryButton
import io.github.rudolfhk.screentime.ui.components.StatusDot
import io.github.rudolfhk.screentime.ui.stats.AppPickerSheet
import io.github.rudolfhk.screentime.ui.theme.LabelStyle
import io.github.rudolfhk.screentime.ui.theme.MetaStyle
import io.github.rudolfhk.screentime.ui.theme.NumberStyle
import io.github.rudolfhk.screentime.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GroupsViewModel(private val c: AppContainer) : ViewModel() {
    private val dao = c.db.usageDao()

    val groups: StateFlow<List<AppGroup>> = c.stats.groups.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val apps: StateFlow<List<AppInfoEntity>> = dao.apps().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(group: AppGroup) = viewModelScope.launch {
        val entity = AppGroupEntity(group.id, group.name.trim().ifEmpty { "Group" }, group.color, (group.goalMs / 60_000L).toInt())
        if (group.id == 0L) {
            val id = dao.insertGroup(entity.copy(id = 0))
            dao.setGroupMembers(id, group.packages)
        } else {
            dao.upsertGroup(entity)
            dao.setGroupMembers(group.id, group.packages)
        }
    }

    fun delete(id: Long) = viewModelScope.launch { dao.deleteGroup(id) }

    /** Apps seen in usage data plus launchable apps on the device. */
    suspend fun pickerApps(): List<AppInfoEntity> = withContext(Dispatchers.IO) {
        val known = dao.apps().first().associateBy { it.packageName }.toMutableMap()
        val now = System.currentTimeMillis()
        c.appInfo.launchablePackages().forEach { pkg ->
            if (pkg !in known) known[pkg] = c.appInfo.resolve(pkg, now) ?: c.appInfo.fallback(pkg, now)
        }
        known.values.toList()
    }
}

@Composable
fun GroupsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: GroupsViewModel = viewModel { GroupsViewModel(context.container) }
    val groups by vm.groups.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<AppGroup?>(null) }
    var picking by remember { mutableStateOf<Pair<AppGroup, List<AppInfoEntity>>?>(null) }
    var deleting by remember { mutableStateOf<AppGroup?>(null) }

    GroupsContent(
        groups = groups,
        apps = apps.associateBy { it.packageName },
        onBack = onBack,
        onNew = { editing = AppGroup(0, "", emptySet(), 0, groups.size % Palette.series.size) },
        onEdit = { editing = it },
        onEditApps = { g -> scope.launch { picking = g to vm.pickerApps() } },
        onDelete = { deleting = it },
    )

    editing?.let { g ->
        GroupEditDialog(
            group = g,
            onDismiss = { editing = null },
            onSave = { updated ->
                editing = null
                if (updated.id == 0L) {
                    // New group: choose its apps right away.
                    scope.launch { picking = updated to vm.pickerApps() }
                } else vm.save(updated)
            },
        )
    }
    picking?.let { (g, list) ->
        AppPickerSheet(
            title = "Apps in \"${g.name.ifBlank { "Group" }}\"",
            apps = list,
            initial = g.packages,
            applyLabel = "Save",
            onDismiss = { picking = null; if (g.id == 0L) vm.save(g) },
            onApply = { vm.save(g.copy(packages = it)); picking = null },
        )
    }
    deleting?.let { g ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${g.name}\"?") },
            text = { Text("Only the group is removed – the usage data of its apps stays.") },
            confirmButton = { TextButton(onClick = { vm.delete(g.id); deleting = null }) { Text("DELETE", color = Palette.Bad) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("CANCEL", color = Palette.TextDim) } },
            containerColor = Palette.Surface,
            shape = ControlShape,
        )
    }
}

@Composable
fun GroupsContent(
    groups: List<AppGroup>,
    apps: Map<String, AppInfoEntity>,
    onBack: () -> Unit,
    onNew: () -> Unit,
    onEdit: (AppGroup) -> Unit,
    onEditApps: (AppGroup) -> Unit,
    onDelete: (AppGroup) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(end = Gutter, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Palette.Text) }
            Column(Modifier.weight(1f)) {
                Text("App groups", fontSize = 22.sp, color = Palette.Text)
                Text("Combine apps and give them a daily limit", style = MetaStyle.copy(color = Palette.TextDim))
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (groups.isEmpty()) {
                Panel { EmptyHint("No groups yet. Create one, e.g. \"Social\" with Instagram, TikTok and Snapchat.") }
            }
            groups.forEach { g ->
                val color = Palette.series[g.color % Palette.series.size]
                Panel(contentPadding = PaddingValues(0.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(color, size = 12.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, fontSize = 16.sp, color = Palette.Text)
                            Text(
                                "${g.packages.size} apps · " + if (g.goalMs > 0) "limit ${Format.duration(g.goalMs)}/day" else "no limit",
                                style = MetaStyle,
                            )
                        }
                        TextButton(onClick = { onDelete(g) }) { Text("DELETE", style = LabelStyle.copy(color = Palette.Bad)) }
                    }
                    if (g.packages.isNotEmpty()) {
                        Row(Modifier.padding(horizontal = 14.dp).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            g.packages.take(9).forEach { AppIcon(it, 26.dp, label = apps[it]?.label) }
                            if (g.packages.size > 9) Text("+${g.packages.size - 9}", style = MetaStyle.copy(color = Palette.TextDim), modifier = Modifier.align(Alignment.CenterVertically))
                        }
                    }
                    Divider()
                    NavRow("Choose apps", "${g.packages.size} selected", onClick = { onEditApps(g) })
                    Divider()
                    NavRow("Name, colour and limit", null, onClick = { onEdit(g) })
                }
            }
            PrimaryButton("New group", onClick = onNew, icon = Icons.Filled.Add)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GroupEditDialog(group: AppGroup, onDismiss: () -> Unit, onSave: (AppGroup) -> Unit) {
    var name by remember { mutableStateOf(group.name) }
    var color by remember { mutableStateOf(group.color) }
    var goalMin by remember { mutableStateOf((group.goalMs / 60_000L).toInt()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (group.id == 0L) "New group" else "Edit group") },
        text = {
            Column {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(30) },
                    label = { Text("Name") }, singleLine = true, shape = ControlShape,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Accent, unfocusedBorderColor = Palette.Outline, cursorColor = Palette.Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Text("COLOUR", style = LabelStyle)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Palette.series.take(8).forEachIndexed { i, c ->
                        Box(
                            Modifier
                                .size(24.dp)
                                .background(c, ControlShape)
                                .border(2.dp, if (i == color) Palette.Text else androidx.compose.ui.graphics.Color.Transparent, ControlShape)
                                .clickable { color = i },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text("DAILY LIMIT", style = LabelStyle)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (goalMin == 0) "OFF" else Format.duration(goalMin * 60_000L), style = NumberStyle.copy(fontSize = 20.sp), modifier = Modifier.weight(1f))
                    TextButton(onClick = { goalMin = (goalMin - 15).coerceAtLeast(0) }) { Text("−", color = Palette.Text, fontSize = 18.sp) }
                    TextButton(onClick = { goalMin = (goalMin + 15).coerceAtMost(16 * 60) }) { Text("+", color = Palette.Text, fontSize = 18.sp) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(group.copy(name = name.trim(), color = color, goalMs = goalMin * 60_000L)) }) {
                Text(if (group.id == 0L) "NEXT: CHOOSE APPS" else "SAVE", color = Palette.Accent)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("CANCEL", color = Palette.TextDim) } },
        containerColor = Palette.Surface,
        shape = ControlShape,
    )
}
