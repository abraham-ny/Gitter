package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.abrahamny.gitter.core.git.GitLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TerminalButton(onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    IconButton(onClick, Modifier.semantics { contentDescription = "Console" }) {
        Canvas(Modifier.size(22.dp)) {
            val u = size.width / 22
            drawLine(color, Offset(3 * u, 5 * u), Offset(9 * u, 11 * u), 2.2f * u)
            drawLine(color, Offset(9 * u, 11 * u), Offset(3 * u, 17 * u), 2.2f * u)
            drawLine(color, Offset(11 * u, 17 * u), Offset(19 * u, 17 * u), 2.2f * u)
        }
    }
}

/** Read-only log. Drag the sheet up to expand it, down to close it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Console(onClose: () -> Unit) {
    val lines by GitLog.lines.collectAsState()
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // Newest first, so the latest entry is visible even when the sheet is half open.
    LaunchedEffect(lines.size) { list.scrollToItem(0) }
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Color(0xFF0D1117), contentColor = Color(0xFFE6EDF3)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Console", style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onClose) { Text("Close") }
        }
        LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.9f).padding(horizontal = 16.dp), state = list) {
            items(lines.asReversed()) { line ->
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(Color(0xFF8B949E))) { append(time.format(Date(line.time)) + "  ") }
                    withStyle(SpanStyle(Color(0xFF79C0FF))) { append(line.command) }
                    val result = line.error?.let { "\n  error: $it" } ?: "  ok"
                    withStyle(SpanStyle(Color(if (line.error == null) 0xFF56D364 else 0xFFFF7B72))) { append(result) }
                }, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
