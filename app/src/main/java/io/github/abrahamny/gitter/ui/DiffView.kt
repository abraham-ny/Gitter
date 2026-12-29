package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.abrahamny.gitter.core.git.Cell
import io.github.abrahamny.gitter.core.git.DiffText
import io.github.abrahamny.gitter.core.git.Token

@Composable
fun CodeView(text: String) {
    val lines = remember(text) { text.split("\n").map { Cell(it, ' ') } }
    if (text.isEmpty()) Text("Empty file.")
    Lines(lines)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiffView(patch: String) {
    var split by rememberSaveable { mutableStateOf(Prefs.splitDiff) }
    val rows = remember(patch) { DiffText.rows(patch) }
    if (patch.isEmpty()) {
        Text("No text differences.")
        return
    }
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!split, { split = false }, label = { Text("Unified") })
            FilterChip(split, { split = true }, label = { Text("Split") })
        }
        if (!split) Lines(remember(rows) { DiffText.unified(rows) })
        else LazyColumn(Modifier.fillMaxSize()) {
            items(rows.take(3000)) { row ->
                val full = row.left?.kind == 'h' || row.left?.kind == '@'
                Row {
                    Line(row.left, Modifier.weight(1f), wrap = true)
                    if (!full) Line(row.right, Modifier.weight(1f).padding(start = 4.dp), wrap = true)
                }
            }
            if (rows.size > 3000) item { Text("Cut off after 3000 lines.") }
        }
    }
}

@Composable
private fun Lines(cells: List<Cell>) = LazyColumn(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
    items(cells.take(3000)) { Line(it, Modifier, wrap = false) }
    if (cells.size > 3000) item { Text("Cut off after 3000 lines.") }
}

@Composable
private fun Line(cell: Cell?, modifier: Modifier, wrap: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tint = when (cell?.kind) { '+' -> Color(0xFF2DA44E); '-' -> Color(0xFFD1242F); else -> Color.Transparent }
    val text = buildAnnotatedString {
        if (cell == null) return@buildAnnotatedString
        append(cell.text)
        if (cell.kind != 'h' && cell.kind != '@') DiffText.tokens(cell.text).forEach { (range, token) ->
            val color = when (token) {
                Token.COMMENT -> Color(0xFF8B949E)
                Token.STRING -> Color(0xFF0A8F6A)
                Token.NUMBER -> Color(0xFFBF8700)
                Token.KEYWORD -> Color(0xFF8250DF)
            }
            addStyle(SpanStyle(color = color), range.first, range.last + 1)
        }
        cell.changed?.takeIf { !it.isEmpty() }?.let {
            addStyle(SpanStyle(background = tint.copy(alpha = 0.38f)), it.first, it.last + 1)
        }
    }
    Text(text, modifier.background(tint.copy(alpha = 0.14f)), fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.bodySmall, softWrap = wrap,
        color = if (cell?.kind == '@') colors.primary else colors.onSurface)
}
