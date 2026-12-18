package com.mugena.select.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mugena.select.Face
import com.mugena.select.core.StageFiles

/** Stage Selection: the stages known by select.def, with the picture stored in each stage's .sff. */
@Composable
fun StageScreen(
    stages: List<String>,
    epoch: Int,
    loading: Boolean,
    peekFace: (String, Boolean) -> Face,
    loadFace: suspend (String, Boolean) -> Face,
    onUpdate: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selected by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var listMode by remember { mutableStateOf(false) }
    if (selected != null && selected !in stages) selected = null

    Column(modifier.fillMaxSize()) {
        if (stages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No stages in select.def yet.\nUse \"Update list\" to add the ones in the stages folder.",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
            }
        } else {
            if (listMode) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    listItems(stages, key = { it.lowercase() }) { entry ->
                        StageRow(entry, entry == selected, epoch, peekFace, loadFace) {
                            selected = if (selected == entry) null else entry
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(stages, key = { it.lowercase() }) { entry ->
                        StageCard(entry, entry == selected, epoch, peekFace, loadFace) {
                            selected = if (selected == entry) null else entry
                        }
                    }
                }
            }
        }
        if (!listMode) selected?.let { sel ->
            BigPreview(sel, epoch, peekFace, loadFace)
        }
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = selected?.let { "Selected: $it" } ?: "Tap a stage to select it.",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onUpdate, enabled = !loading, modifier = Modifier.weight(1f)) { Text("Update list") }
                    OutlinedButton(onClick = onAdd, modifier = Modifier.weight(1f)) { Text("Add stage…") }
                    OutlinedButton(onClick = { confirm = true }, enabled = selected != null) { Text("Remove") }
                }
                OutlinedButton(onClick = { listMode = !listMode }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (listMode) "Layout: single column (tap for grid)" else "Layout: grid (tap for single column)")
                }
            }
        }
    }

    val target = selected
    if (confirm && target != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Remove stage?") },
            text = {
                Text(
                    "$target will be removed from [ExtraStages] in select.def.",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; onRemove(target) }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** Enlarged picture of the selected stage, shown above the buttons. */
@Composable
private fun BigPreview(
    entry: String,
    epoch: Int,
    peekFace: (String, Boolean) -> Face,
    loadFace: suspend (String, Boolean) -> Face,
) {
    var face by remember(entry, epoch) { mutableStateOf(peekFace(entry, false)) }
    LaunchedEffect(entry, epoch) { if (face !is Face.Image) face = loadFace(entry, false) }
    Box(
        Modifier.fillMaxWidth().height(240.dp).background(Color(0xFF1A1A1A)),
        contentAlignment = Alignment.Center,
    ) {
        when (val f = face) {
            is Face.Image -> Image(
                bitmap = f.bitmap,
                contentDescription = entry,
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.Low,
                modifier = Modifier.fillMaxSize(),
            )
            Face.Loading -> Text("…", color = Color.White.copy(alpha = 0.5f))
            Face.Missing -> Text("No picture", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
        }
    }
}

/** Single-column layout: a wide picture with much more of the stage (everything the camera can reach). */
@Composable
private fun StageRow(
    entry: String,
    selected: Boolean,
    epoch: Int,
    peekFace: (String, Boolean) -> Face,
    loadFace: suspend (String, Boolean) -> Face,
    onClick: () -> Unit,
) {
    var face by remember(entry, epoch) { mutableStateOf(peekFace(entry, true)) }
    LaunchedEffect(entry, epoch) { if (face !is Face.Image) face = loadFace(entry, true) }
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color(0xFF3A3A3A)), shape)
            .clickable(onClick = onClick),
    ) {
        val ratio = (face as? Face.Image)?.let { it.bitmap.width.toFloat() / it.bitmap.height }?.coerceIn(1f, 3f) ?: (4f / 3f)
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color(0xFF262626)), contentAlignment = Alignment.Center) {
            when (val f = face) {
                is Face.Image -> Image(
                    bitmap = f.bitmap,
                    contentDescription = entry,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier.fillMaxSize(),
                )
                Face.Loading -> Text("…", color = Color.White.copy(alpha = 0.5f))
                Face.Missing -> Text("No picture", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
            }
        }
        Column(Modifier.padding(8.dp)) {
            Text(StageFiles.label(entry, null), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StageCard(
    entry: String,
    selected: Boolean,
    epoch: Int,
    peekFace: (String, Boolean) -> Face,
    loadFace: suspend (String, Boolean) -> Face,
    onClick: () -> Unit,
) {
    var face by remember(entry, epoch) { mutableStateOf(peekFace(entry, false)) }
    LaunchedEffect(entry, epoch) { if (face !is Face.Image) face = loadFace(entry, false) }
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else Color(0xFF3A3A3A)), shape)
            .clickable(onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(Color(0xFF262626)), contentAlignment = Alignment.Center) {
            when (val f = face) {
                is Face.Image -> Image(
                    bitmap = f.bitmap,
                    contentDescription = entry,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize(),
                )
                Face.Loading -> Text("…", color = Color.White.copy(alpha = 0.5f))
                Face.Missing -> Text("No picture", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
            }
        }
        Column(Modifier.padding(8.dp)) {
            Text(StageFiles.label(entry, null), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                entry,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
