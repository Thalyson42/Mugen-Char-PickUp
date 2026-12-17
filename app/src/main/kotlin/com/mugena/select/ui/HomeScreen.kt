package com.mugena.select.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** First screen after picking the game folder. */
@Composable
fun HomeScreen(
    folderName: String,
    onCharacters: () -> Unit,
    onStages: () -> Unit,
    onMatches: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Folder: $folderName",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        )
        Button(onClick = onCharacters, modifier = Modifier.fillMaxWidth()) { Text("Character Selection") }
        Hint("Arrange the character grid: order, removal and new characters. Set each one's stage, music and order.")
        OutlinedButton(onClick = onStages, modifier = Modifier.fillMaxWidth()) { Text("Stage Selection") }
        Hint("See the stages listed in select.def, add new ones from the stages folder or remove them.")
        OutlinedButton(onClick = onMatches, modifier = Modifier.fillMaxWidth()) { Text("Arcade Matches Config") }
        Hint("Edit arcade.maxmatches and team.maxmatches.")
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
}
