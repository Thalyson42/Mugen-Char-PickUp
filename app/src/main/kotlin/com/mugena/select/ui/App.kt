package com.mugena.select.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mugena.select.Face
import com.mugena.select.MainViewModel
import com.mugena.select.core.CellKind
import com.mugena.select.core.isBlankCell

private enum class Dialog { NONE, STAGE, MUSIC, ORDER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    vm: MainViewModel,
    onPickFolder: () -> Unit,
    onPickSelectDef: () -> Unit,
    onPickSystemDef: () -> Unit,
    onPickDef: (Int) -> Unit,
    onPickStage: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    // "home", "select" (Character Selection), "stages" (Stage Selection), "matches" (Arcade Matches Config)
    var screen by rememberSaveable { mutableStateOf("home") }
    var dialog by remember { mutableStateOf(Dialog.NONE) }

    BackHandler(enabled = s.ready && screen != "home") { screen = "home" }
    LaunchedEffect(s.ready, s.loading) { if (!s.ready && !s.loading) screen = "home" }

    LaunchedEffect(s.message) {
        s.message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("MugenA Select Screen") },
                actions = {
                    if (s.hasFolder) {
                        Box {
                            TextButton(onClick = { menuOpen = true }) { Text("Menu") }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Change game folder") },
                                    onClick = { menuOpen = false; onPickFolder() },
                                )
                                if (s.ready && screen != "home") {
                                    DropdownMenuItem(
                                        text = { Text("Back to start") },
                                        onClick = { menuOpen = false; screen = "home" },
                                    )
                                }
                                if (s.ready) {
                                    DropdownMenuItem(
                                        text = { Text("Reload select.def") },
                                        onClick = { menuOpen = false; vm.reload() },
                                    )
                                }
                                if (screen == "select") {
                                    DropdownMenuItem(
                                        text = { Text("Choose select.def…") },
                                        onClick = { menuOpen = false; onPickSelectDef() },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Choose system.def…") },
                                        onClick = { menuOpen = false; onPickSystemDef() },
                                    )
                                    if (s.selectManual || s.systemManual) {
                                        DropdownMenuItem(
                                            text = { Text("Back to automatic detection") },
                                            onClick = { menuOpen = false; vm.useAutoDetection() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (!s.ready) {
                Welcome(hasFolder = s.hasFolder, loading = s.loading, error = s.error, onPickFolder = onPickFolder)
            } else when (screen) {
                "home" -> HomeScreen(
                    folderName = s.folderName,
                    onCharacters = { screen = "select" },
                    onStages = { screen = "stages" },
                    onMatches = { screen = "matches" },
                )
                "stages" -> {
                    StageScreen(
                        stages = s.stages,
                        epoch = s.stageEpoch,
                        loading = s.loading,
                        peekFace = { e, w -> vm.peekStageFace(e, w) },
                        loadFace = { e, w -> vm.stageFace(e, w) },
                        onUpdate = vm::updateStageList,
                        onAdd = onPickStage,
                        onRemove = vm::removeStage,
                    )
                    if (s.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
                "matches" -> MatchesScreen(
                    arcade = s.arcadeMatches,
                    team = s.teamMatches,
                    onSave = vm::setMatches,
                )
                else -> {
                    val cell = s.selected?.let { s.cells.getOrNull(it) }
                    Column(Modifier.fillMaxSize()) {
                        Text(
                            text = "select: ${s.selectPath}${if (s.selectManual) " (manual)" else ""}\n" +
                                "system: ${s.systemPath.ifEmpty { "not found" }}${if (s.systemManual) " (manual)" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        )
                        s.error?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                        SelectGrid(
                            cells = s.cells,
                            columns = s.columns,
                            selected = s.selected,
                            onSelect = vm::select,
                            onSwap = vm::swap,
                            peekFace = vm::peekFace,
                            loadFace = { vm.face(it) },
                            faceEpoch = s.portraitEpoch,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                        BottomBar(
                            selected = s.selected,
                            label = cell?.label,
                            info = cell?.entry?.let { (vm.peekFace(it) as? Face.Image)?.info },
                            blank = cell.isBlankCell(),
                            editable = cell?.charLine() != null,
                            stage = cell?.charLine()?.stage,
                            music = cell?.charLine()?.music,
                            order = cell?.charLine()?.order,
                            kind = cell?.kind,
                            canUndo = s.canUndo,
                            loading = s.loading,
                            onUpdate = vm::updateCharList,
                            onUndo = vm::undo,
                            onAdd = { s.selected?.let(onPickDef) },
                            onRandom = { s.selected?.let(vm::placeRandom) },
                            onRemove = { s.selected?.let(vm::remove) },
                            onStage = { dialog = Dialog.STAGE },
                            onMusic = { dialog = Dialog.MUSIC },
                            onOrder = { dialog = Dialog.ORDER },
                        )
                    }
                    if (s.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))

                    val index = s.selected
                    val line = cell?.charLine()
                    if (index != null && cell != null && line != null) {
                        when (dialog) {
                            Dialog.STAGE -> {
                                val options = buildList {
                                    add(null to "None (game default)")
                                    add("random" to "random")
                                    val listed = s.stages
                                    listed.forEach { add(it to it) }
                                    val cur = line.stage
                                    if (cur != null && !cur.equals("random", true) && listed.none { it.equals(cur, true) }) add(cur to cur)
                                }
                                ChoiceDialog(
                                    title = "Stage for ${cell.label}",
                                    options = options,
                                    current = line.stage,
                                    onPick = { dialog = Dialog.NONE; vm.setCharStage(index, it) },
                                    onDismiss = { dialog = Dialog.NONE },
                                )
                            }
                            Dialog.MUSIC -> {
                                var files by remember { mutableStateOf<List<String>?>(null) }
                                LaunchedEffect(Unit) { files = vm.musicFiles() }
                                val list = files
                                if (list == null) {
                                    AlertDialog(
                                        onDismissRequest = { dialog = Dialog.NONE },
                                        title = { Text("Music for ${cell.label}") },
                                        text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } },
                                        confirmButton = { TextButton(onClick = { dialog = Dialog.NONE }) { Text("Cancel") } },
                                    )
                                } else {
                                    val options = buildList {
                                        add(null to "None (stage music)")
                                        list.forEach { add(it to it) }
                                        val cur = line.music
                                        if (cur != null && list.none { it.equals(cur, true) }) add(cur to cur)
                                    }
                                    ChoiceDialog(
                                        title = "Music for ${cell.label}",
                                        options = options,
                                        current = line.music,
                                        emptyHint = if (list.isEmpty()) "No music files found in the sound folder." else null,
                                        onPick = { dialog = Dialog.NONE; vm.setCharMusic(index, it) },
                                        onDismiss = { dialog = Dialog.NONE },
                                    )
                                }
                            }
                            Dialog.ORDER -> OrderDialog(
                                title = "Order for ${cell.label}",
                                current = line.order,
                                onPick = { dialog = Dialog.NONE; vm.setCharOrder(index, it) },
                                onDismiss = { dialog = Dialog.NONE },
                            )
                            Dialog.NONE -> {}
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Welcome(hasFolder: Boolean, loading: Boolean, error: String?, onPickFolder: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loading) {
            CircularProgressIndicator()
            return@Column
        }
        Text(
            "Pick the game folder (the one that contains \"data\" and \"chars\").",
            style = MaterialTheme.typography.bodyLarge,
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        }
        Button(onClick = onPickFolder, modifier = Modifier.padding(top = 20.dp)) {
            Text(if (hasFolder) "Pick another folder" else "Pick folder")
        }
    }
}

@Composable
private fun BottomBar(
    selected: Int?,
    label: String?,
    info: String?,
    blank: Boolean,
    editable: Boolean,
    stage: String?,
    music: String?,
    order: Int?,
    kind: CellKind?,
    canUndo: Boolean,
    loading: Boolean,
    onUpdate: () -> Unit,
    onUndo: () -> Unit,
    onAdd: () -> Unit,
    onRandom: () -> Unit,
    onRemove: () -> Unit,
    onStage: () -> Unit,
    onMusic: () -> Unit,
    onOrder: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selected != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (blank) "Slot ${selected + 1} (empty)"
                        else "Slot ${selected + 1}: $label" + (info?.let { "\nportrait: $it" } ?: ""),
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (blank) {
                        Button(onClick = onAdd) { Text("Add…") }
                    } else {
                        OutlinedButton(onClick = onRemove) { Text("Remove") }
                    }
                }
                if (blank) {
                    OutlinedButton(onClick = onRandom, modifier = Modifier.fillMaxWidth()) { Text("Add randomselect") }
                } else if (editable) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OptionButton("Stage", stage ?: "default", onStage, Modifier.weight(1f))
                        OptionButton("Music", music?.substringAfterLast('/') ?: "default", onMusic, Modifier.weight(1f))
                        OptionButton("Order", order?.toString() ?: "default", onOrder, Modifier.weight(1f))
                    }
                } else if (kind == CellKind.SLOT) {
                    Text(
                        "Slot blocks move and remove as one; edit their parameters in select.def.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
            } else {
                Text(
                    "Tap a cell to select it. Long-press and drag to move.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onUpdate, enabled = !loading, modifier = Modifier.weight(1f)) {
                    Text("Update char list")
                }
                OutlinedButton(onClick = onUndo, enabled = canUndo) { Text("Undo") }
            }
        }
    }
}

@Composable
private fun OptionButton(title: String, value: String, onClick: () -> Unit, modifier: Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Pick one of [options] (value to label); a null value means "remove the parameter". */
@Composable
private fun ChoiceDialog(
    title: String,
    options: List<Pair<String?, String>>,
    current: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
    emptyHint: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                emptyHint?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp)) }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(options) { (value, text) ->
                        val on = if (value == null) current == null else value.equals(current, ignoreCase = true)
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(value) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = on, onClick = { onPick(value) })
                            Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Order from 1 to 30 (smaller = fought sooner in Arcade Mode). */
@Composable
private fun OrderDialog(title: String, current: Int?, onPick: (Int?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "A smaller number is fought sooner in Arcade Mode. The default is 1.",
                    style = MaterialTheme.typography.bodySmall,
                )
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.heightIn(max = 300.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    gridItems((1..30).toList()) { n ->
                        val on = current == n
                        if (on) Button(onClick = { onPick(n) }, contentPadding = PaddingValues(0.dp)) { Text("$n") }
                        else OutlinedButton(onClick = { onPick(n) }, contentPadding = PaddingValues(0.dp)) { Text("$n") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("Default") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
