package com.mugena.select.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val MAX_ENTRIES = 30
private const val DEFAULT_ENTRIES = 10

/** Arcade Matches Config: the `arcade.maxmatches` and `team.maxmatches` lists of select.def [Options]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchesScreen(
    arcade: List<Int>,
    team: List<Int>,
    onSave: (arcade: List<Int>, team: List<Int>) -> Unit,
    modifier: Modifier = Modifier,
) {
    fun initial(list: List<Int>) = (list + List(maxOf(0, DEFAULT_ENTRIES - list.size)) { 0 }).map { it.toString() }
    val arcadeText = remember(arcade) { mutableStateListOf(*initial(arcade).toTypedArray()) }
    val teamText = remember(team) { mutableStateListOf(*initial(team).toTypedArray()) }

    @Composable
    fun Group(title: String, hint: String, values: androidx.compose.runtime.snapshots.SnapshotStateList<String>) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in values.indices) {
                OutlinedTextField(
                    value = values[i],
                    onValueChange = { values[i] = it.filter(Char::isDigit).take(2) },
                    label = { Text("#${i + 1}") },
                    singleLine = true,
                    modifier = Modifier.width(72.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { if (values.size < MAX_ENTRIES) values.add("0") }, enabled = values.size < MAX_ENTRIES) { Text("Add entry") }
            OutlinedButton(onClick = { if (values.size > 1) values.removeAt(values.lastIndex) }, enabled = values.size > 1) { Text("Remove last") }
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Group(
            "arcade.maxmatches",
            "Matches in Arcade Mode against characters with order 1, 2, 3… (up to $MAX_ENTRIES entries).",
            arcadeText,
        )
        Group(
            "team.maxmatches",
            "Same, for Team Battle.",
            teamText,
        )
        Button(
            onClick = {
                fun toInts(l: List<String>) = l.map { it.toIntOrNull() ?: 0 }
                onSave(toInts(arcadeText), toInts(teamText))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save to select.def") }
    }
}
