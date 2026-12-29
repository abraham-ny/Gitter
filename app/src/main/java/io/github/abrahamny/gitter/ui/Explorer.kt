package io.github.abrahamny.gitter.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.abrahamny.gitter.core.git.GitService
import io.github.abrahamny.gitter.core.git.HeadRef
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Entry(val file: File, val folder: Boolean, val branch: String?)

/** Null when the folder isn't a repository root. */
private fun branchOf(dir: File): String? {
    val git = File(dir, ".git")
    return when {
        git.isFile -> "Linked repository"
        git.isDirectory -> runCatching { HeadRef.describe(File(git, "HEAD").readText()) }.getOrNull()
        else -> null
    }
}

@Composable
fun FolderIcon(repo: Boolean) {
    val color = if (repo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    val mark = MaterialTheme.colorScheme.surface
    Canvas(Modifier.size(28.dp, 22.dp)) {
        val u = size.width / 28
        drawRoundRect(color, size = Size(12 * u, 8 * u), cornerRadius = CornerRadius(2 * u))
        drawRoundRect(color, Offset(0f, 4 * u), Size(28 * u, 18 * u), CornerRadius(3 * u))
        if (repo) {
            // A small branch glyph marks repositories.
            drawLine(mark, Offset(10 * u, 9 * u), Offset(10 * u, 18 * u), 1.6f * u)
            drawLine(mark, Offset(10 * u, 15 * u), Offset(18 * u, 10 * u), 1.6f * u)
            listOf(Offset(10 * u, 9 * u), Offset(10 * u, 18 * u), Offset(18 * u, 10 * u))
                .forEach { drawCircle(mark, 2.2f * u, it) }
        }
    }
}

fun hasFileAccess(context: Context) =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

@Composable
fun Explorer(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        granted = hasFileAccess(context)
        refresh++
        onPauseOrDispose {}
    }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    if (!granted) {
        Column(Modifier.padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Browse your files", style = MaterialTheme.typography.headlineSmall)
            Text("Gitter needs file access to find and open repositories where they already are.")
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= 30) context.startActivity(Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + context.packageName)))
                else legacy.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }) { Text("Allow file access") }
        }
        return
    }
    val home = remember { Environment.getExternalStorageDirectory() }
    var path by rememberSaveable { mutableStateOf(home.path) }
    var hidden by rememberSaveable { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmInit by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val git = remember { GitService(File(context.filesDir, "workspaces")) }
    val dir = File(path)
    var query by rememberSaveable { mutableStateOf("") }
    var finding by rememberSaveable { mutableStateOf(false) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    val entries by produceState<List<Entry>?>(null, path, hidden, refresh, query, finding) {
        value = null
        searching = true
        value = withContext(Dispatchers.IO) {
            val deep = finding || query.isNotBlank()
            val found = mutableListOf<Entry>()
            val files = dir.walkTopDown().maxDepth(if (deep) 8 else 1).onEnter {
                it == dir || ((hidden || !it.name.startsWith(".")) && !(deep && it.path == home.path + "/Android"))
            }
            for (file in files) {
                ensureActive()
                if (file == dir || (!hidden && file.name.startsWith("."))) continue
                if (query.isNotBlank() && !file.name.contains(query.trim(), ignoreCase = true)) continue
                val folder = file.isDirectory
                val branch = if (folder) branchOf(file) else null
                if (finding && branch == null) continue
                found.add(Entry(file, folder, branch))
                if (deep && found.size == 200) break
            }
            found.sortedWith(compareBy({ !it.folder }, { it.file.name.lowercase() }))
        }
        searching = false
    }
    val repoRoot = remember(path, refresh) { generateSequence(dir) { it.parentFile }.firstOrNull { branchOf(it) != null } }
    BackHandler(viewing != null || path != home.path) {
        if (viewing != null) viewing = null else path = dir.parent ?: home.path
    }
    viewing?.let { (name, text) ->
        Column {
            TextButton(onClick = { viewing = null }) { Text("Back") }
            Text(name, style = MaterialTheme.typography.titleSmall)
            CodeView(text)
        }
        return
    }
    Column {
        Text(path, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(onClick = { path = dir.parent ?: home.path }, enabled = path != home.path) { Text("Up") }
            TextButton(onClick = { hidden = !hidden }) { Text(if (hidden) "Hide hidden" else "Show hidden") }
            if (repoRoot != null) TextButton(onClick = { onOpen(repoRoot.path) }) { Text("Open repo") }
            else TextButton(onClick = { confirmInit = true }) { Text("Init Git here") }
        }
        Field("Search names in this folder", query) { query = it }
        Row {
            TextButton(onClick = { finding = !finding }) { Text(if (finding) "Stop Repo Finder" else "Find repos here") }
            moving?.let { from ->
                TextButton(onClick = {
                    error = move(File(from), File(dir, File(from).name))
                    moving = null; refresh++
                }) { Text("Move here") }
                TextButton(onClick = { moving = null }) { Text("Cancel move") }
            }
        }
        if (finding || query.isNotBlank()) Text("Up to 200 results, 8 folders deep.",
            style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val list = entries
        if (list == null || searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (list.isEmpty()) Text("Nothing found.")
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            items(list.orEmpty(), key = { it.file.path }) { entry ->
                ListItem(
                    modifier = Modifier.clickable {
                        error = null
                        if (entry.folder) { path = entry.file.path; query = ""; finding = false }
                        else scope.launch {
                            try { viewing = entry.file.name to git.read(entry.file.parent!!, entry.file.name) }
                            catch (e: Throwable) { error = e.message }
                        }
                    },
                    leadingContent = { if (entry.folder) FolderIcon(entry.branch != null) else FileIcon(entry.file.name) },
                    headlineContent = { Text(entry.file.name) },
                    supportingContent = {
                        Text(listOfNotNull(entry.branch, if (finding || query.isNotBlank()) entry.file.parent else null)
                            .joinToString("\n"))
                    },
                    trailingContent = {
                        Row {
                            if (entry.branch != null) TextButton(onClick = { onOpen(entry.file.path) }) { Text("Open") }
                            FileMenu(entry.file, onMove = { moving = entry.file.path }) { error = it; refresh++ }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
    if (confirmInit) AlertDialog(
        onDismissRequest = { confirmInit = false },
        title = { Text("Initialize Git here?") },
        text = { Text("A .git folder will be created in " + path) },
        confirmButton = { TextButton(onClick = {
            confirmInit = false
            scope.launch {
                try { git.initHere(dir); refresh++ } catch (e: Throwable) { error = e.message }
            }
        }) { Text("Initialize") } },
        dismissButton = { TextButton(onClick = { confirmInit = false }) { Text("Cancel") } },
    )
}
