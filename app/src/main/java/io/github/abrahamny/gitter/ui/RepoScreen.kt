package io.github.abrahamny.gitter.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoScreen(name: String, onClose: () -> Unit, model: RepoViewModel = viewModel()) {
    LaunchedEffect(name) { model.load(name) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val viewer = model.viewer
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::loadPatch)
    }
    val back = {
        when {
            model.diff != null -> model.diff = null
            viewer != null -> model.viewer = null
            model.patch != null -> model.patch = null
            else -> onClose()
        }
    }
    BackHandler(onBack = back)
    Scaffold(topBar = {
        TopAppBar(title = { Text(name.substringAfterLast('/')) },
            actions = { BranchMenu(model, viewer == null && model.patch == null) },
            navigationIcon = { TextButton(onClick = back) { Text("Back") } })
    }) { padding ->
        Column(Modifier.padding(padding).imePadding().padding(horizontal = 16.dp).fillMaxSize()) {
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            model.diff?.let { DiffView(it); return@Column }
            if (viewer != null) {
                Text(viewer.file, style = MaterialTheme.typography.titleSmall)
                CodeView(viewer.text)
                return@Column
            }
            model.patch?.let { PatchReview(model, it); return@Column }
            ScrollableTabRow(tab, edgePadding = 0.dp) {
                listOf("Changes", "Files", "History", "Patch", "Remote", "Tags").forEachIndexed { i, label ->
                    Tab(tab == i, { tab = i }, text = { Text(label) })
                }
            }
            val rows = remember(model.history) { layout(model.history) }
            LazyColumn(Modifier.weight(1f)) {
                when (tab) {
                    0 -> {
                        val changes = model.status?.changes.orEmpty()
                        item { if (changes.isEmpty()) Text("Working tree is clean.") }
                        items(changes) { ListItem(modifier = Modifier.clickable { model.showDiff(file = it.path) },
                            headlineContent = { Text(it.path) },
                            supportingContent = { Text(describe(it.flags)) }) }
                        item {
                            Field("Commit message", model.message) { model.message = it }
                            Field("Author name", model.author) { model.author = it }
                            Field("Author email", model.email) { model.email = it }
                            Button(onClick = model::commit, enabled = !model.busy && changes.isNotEmpty() &&
                                listOf(model.message, model.author, model.email).none { it.isBlank() }) {
                                Text("Commit all changes")
                            }
                        }
                    }
                    1 -> {
                        items(model.files) { file -> ListItem(headlineContent = { Text(file) },
                            modifier = Modifier.clickable { model.open(file) }) }
                    }
                    3 -> item {
                        Text("Apply a .patch or .diff file. You'll review it first.")
                        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !model.busy) {
                            Text("Choose patch file")
                        }
                        model.notice?.let { Text(it) }
                    }
                    4 -> item {
                        val origin = model.origin
                        if (origin != null) Text(origin)
                        else Field("HTTPS URL of an empty repository", model.url) { model.url = it }
                        Login(model.user, { model.user = it }, model.token, { model.token = it }, model.save, { model.save = it })
                        TextButton(onClick = model::forgetLogin) { Text("Forget saved login") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = model::pull, enabled = !model.busy && origin != null) { Text("Pull") }
                            Button(onClick = model::push, enabled = !model.busy &&
                                (origin != null || model.url.isNotBlank())) { Text("Push") }
                        }
                        model.notice?.let { Text(it) }
                        RemoteSettings(model)
                    }
                    5 -> item { Tags(model) }
                    else -> {
                        item { if (model.history.isEmpty()) Text("No commits yet.") }
                        items(rows) { GraphRow(it) { model.showDiff(commit = it.commit.id) } }
                    }
                }
            }
        }
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) })

/** libgit2 git_status_t bits. */
private fun describe(flags: Int) = when {
    flags and 32768 != 0 -> "Conflicted"
    flags and 128 != 0 -> "Untracked"
    flags and (4 or 512) != 0 -> "Deleted"
    flags and 1 != 0 -> "Added"
    else -> "Modified"
}
