package io.github.abrahamny.gitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

private data class Mark(val symbol: String, val label: String, val color: Color)

/** libgit2 git_status_t bits: 1..16 are staged, 128 and above are working tree. */
private fun mark(flags: Int) = when {
    flags and 32768 != 0 -> Mark("!", "Conflicted", Color(0xFFD1242F))
    flags and (4 or 512) != 0 -> Mark("D", "Deleted", Color(0xFFD1242F))
    flags and 128 != 0 -> Mark("U", "Untracked", Color(0xFF2DA44E))
    flags and 1 != 0 -> Mark("A", "Added", Color(0xFF2DA44E))
    flags and 31 != 0 -> Mark("S", "Staged", Color(0xFF8250DF))
    else -> Mark("M", "Modified", Color(0xFFBF8700))
}

@Composable
fun ColumnScope.RepoFiles(model: RepoViewModel, folder: String, onIgnore: (String) -> Unit, onFolder: (String) -> Unit) {
    val changes = model.status?.changes.orEmpty().associateBy { it.path }
    val ignored = model.status?.ignored.orEmpty()
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    // Deleted files are gone from disk but still belong in the list.
    val entries = (model.files + changes.keys).asSequence().filter { it.startsWith(prefix) }
        .map { val rest = it.removePrefix(prefix); rest.substringBefore('/') to ('/' in rest) }
        .filter { it.first.isNotEmpty() }.distinct()
        .sortedWith(compareBy({ !it.second }, { it.first.lowercase() })).toList()
    if (folder.isNotEmpty()) TextButton(onClick = { onFolder(folder.substringBeforeLast('/', "")) }) { Text("‹ $folder") }
    LazyColumn(Modifier.weight(1f)) {
        items(entries) { (name, isFolder) ->
            val path = prefix + name
            val change = changes[path]
            val skipped = ignored.any { path == it.trimEnd('/') || (it.endsWith('/') && path.startsWith(it)) }
            val inside = if (isFolder) changes.keys.count { it.startsWith("$path/") } else 0
            val mark = change?.let { mark(it.flags) }
            ListItem(
                modifier = Modifier.clickable { if (isFolder) onFolder(path) else if (name == ".gitignore") onIgnore(path) else model.openFile(path) },
                leadingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (change != null) Checkbox(path !in model.excluded, { on ->
                            model.excluded = if (on) model.excluded - path else model.excluded + path
                            model.partial = model.partial - path
                        })
                        if (isFolder) FolderIcon(repo = false) else FileIcon(name)
                    }
                },
                headlineContent = {
                    Text(if (isFolder) "$name/" else name,
                        color = mark?.color ?: if (skipped) MaterialTheme.colorScheme.outline else Color.Unspecified)
                },
                supportingContent = {
                    Text(mark?.label ?: if (skipped) "Ignored" else if (inside > 0) "$inside changed" else "")
                },
                trailingContent = {
                    Text(mark?.symbol ?: if (skipped) "I" else if (inside > 0) "●" else "",
                        color = mark?.color ?: MaterialTheme.colorScheme.outline, fontWeight = FontWeight.Bold)
                },
            )
        }
    }
}

@Composable
fun ColumnScope.FileDetail(model: RepoViewModel, viewer: Viewer) {
    var contents by remember(viewer.file) { mutableStateOf(false) }
    var doomed by remember { mutableStateOf(false) }
    val changed = model.status?.changes.orEmpty().any { it.path == viewer.file }
    Text(viewer.file, style = MaterialTheme.typography.titleSmall)
    Text(viewer.info, style = MaterialTheme.typography.bodySmall)
    Row {
        TextButton(onClick = { contents = false; model.viewer = viewer.copy(blame = null) }) { Text(if (changed) "Uncommitted changes" else "Last change") }
        if (viewer.text != null) TextButton(onClick = { contents = true; model.viewer = viewer.copy(blame = null) }) { Text("Contents") }
        if (viewer.text != null && viewer.info != "Never committed")
            TextButton(onClick = { model.blame(viewer.file) }, enabled = !model.busy) { Text("Blame") }
        if (changed) TextButton(onClick = { doomed = true }, enabled = !model.busy) { Text("Discard") }
    }
    // Hunks can only be picked for plain modifications.
    val flags = model.status?.changes.orEmpty().firstOrNull { it.path == viewer.file }?.flags ?: 0
    val partly = changed && flags and (1 or 4 or 128 or 512 or 32768) == 0 && "\n@@" in viewer.diff
    if (viewer.blame != null) CodeView(viewer.blame) else if (contents) CodeView(viewer.text.orEmpty()) else if (partly) Hunks(model, viewer.file, viewer.diff)
    else DiffView(viewer.diff)
    if (doomed) Confirm("Discard changes to ${viewer.file}?", "The changes are lost for good. A new file is deleted.",
        { doomed = false }) { model.viewer = null; model.discard(viewer.file) }
}

/** A page with a folded corner, tinted by file type. */
@Composable
fun FileIcon(name: String) {
    val color = when (name.substringAfterLast('.', "").lowercase()) {
        "kt", "java", "c", "h", "cpp", "go", "cs", "py", "rs" -> Color(0xFF8250DF)
        "js", "ts", "json", "yml", "yaml", "toml", "xml", "gradle", "kts" -> Color(0xFFBF8700)
        "html", "css", "md", "txt" -> Color(0xFF0969DA)
        "png", "jpg", "jpeg", "gif", "webp", "svg" -> Color(0xFF2DA44E)
        else -> Color(0xFF8C959F)
    }
    Canvas(Modifier.size(28.dp, 22.dp)) {
        val u = size.height / 22
        val page = Path().apply {
            moveTo(6 * u, 0f); lineTo(17 * u, 0f); lineTo(23 * u, 6 * u)
            lineTo(23 * u, 22 * u); lineTo(6 * u, 22 * u); close()
        }
        drawPath(page, color)
        drawPath(Path().apply { moveTo(17 * u, 0f); lineTo(17 * u, 6 * u); lineTo(23 * u, 6 * u); close() },
            Color.White.copy(alpha = 0.55f))
        listOf(10f, 14f, 18f).forEach {
            drawLine(Color.White.copy(alpha = 0.85f), Offset(9 * u, it * u), Offset(20 * u, it * u), 1.4f * u)
        }
    }
}
