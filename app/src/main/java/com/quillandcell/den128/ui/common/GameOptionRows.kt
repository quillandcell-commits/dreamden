package com.quillandcell.den128.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quillandcell.den128.core.GameOptions

/** One emulator setting as a title, a row of choices and a line of help. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameOptionRow(o: GameOptions.Option, selected: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(o.title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            o.choices.forEachIndexed { i, c ->
                FilterChip(selected = selected == i, onClick = { onPick(i) }, label = { Text(c.label) }, modifier = Modifier.focusOutline())
            }
        }
        val help = listOfNotNull(o.help.ifEmpty { null }, if (o.needsRestart) "Applies after a reset." else null).joinToString(" ")
        if (help.isNotEmpty()) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** All settings of one section. [picked] returns the choice in effect. */
@Composable
fun GameOptionSection(section: GameOptions.Section, picked: (GameOptions.Option) -> Int, onPick: (GameOptions.Option, Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(section.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        val all = GameOptions.ALL.filter { it.section == section }
        // Position and size only matter once the little screen is on.
        val hidden = section == GameOptions.Section.CARD && all.first { it.key == "vmu" }.let(picked) == 0
        all.filter { !hidden || it.key == "vmu" || it.key == "vmubeep" }.forEach { o -> GameOptionRow(o, picked(o)) { onPick(o, it) } }
    }
}
