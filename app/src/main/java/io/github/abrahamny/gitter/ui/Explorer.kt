package io.github.abrahamny.gitter.ui

import android.Manifest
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

@Composable
fun Explorer(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        granted = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
            else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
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
    val entries by produceState<List<Entry>?>(null, path, hidden, refresh) {
        value = null
        value = withContext(Dispatchers.IO) {
            dir.listFiles().orEmpty().filter { hidden || !it.name.startsWith(".") }
                .map { Entry(it, it.isDirectory, if (it.isDirectory) branchOf(it) else null) }
                .sortedWith(compareBy({ !it.folder }, { it.file.name.lowercase() }))
        }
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
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        val list = entries
        if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (list.isEmpty()) Text("This folder is empty.")
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            items(list.orEmpty(), key = { it.file.path }) { entry ->
                ListItem(
                    modifier = Modifier.clickable {
                        error = null
                        if (entry.folder) path = entry.file.path
                        else scope.launch {
                            try { viewing = entry.file.name to git.read(dir.path, entry.file.name) }
                            catch (e: Throwable) { error = e.message }
                        }
                    },
                    leadingContent = if (entry.folder) ({ FolderIcon(entry.branch != null) }) else null,
                    headlineContent = { Text(entry.file.name) },
                    supportingContent = if (entry.branch != null) ({ Text(entry.branch) }) else null,
                    trailingContent = if (entry.branch != null) ({
                        TextButton(onClick = { onOpen(entry.file.path) }) { Text("Open") }
                    }) else null,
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
