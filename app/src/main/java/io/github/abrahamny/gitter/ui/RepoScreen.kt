package io.github.abrahamny.gitter.ui

import androidx.activity.compose.BackHandler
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
    var discard by rememberSaveable { mutableStateOf(false) }
    val editor = model.editor
    val back = {
        when {
            model.diff != null -> model.diff = null
            editor == null -> onClose()
            editor.dirty -> discard = true
            else -> model.editor = null
        }
    }
    BackHandler(onBack = back)
    Scaffold(topBar = {
        TopAppBar(title = { Text(name) },
            actions = { BranchMenu(model, editor == null) },
            navigationIcon = { TextButton(onClick = back) { Text("Back") } })
    }) { padding ->
        Column(Modifier.padding(padding).imePadding().padding(horizontal = 16.dp).fillMaxSize()) {
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            model.diff?.let { DiffView(it); return@Column }
            if (editor != null) {
                if (editor.isNew) OutlinedTextField(editor.file,
                    { model.editor = editor.copy(file = it, dirty = true) }, Modifier.fillMaxWidth(),
                    label = { Text("File path") }, singleLine = true)
                else Text(editor.file)
                OutlinedTextField(editor.text, { model.editor = editor.copy(text = it, dirty = true) },
                    Modifier.fillMaxWidth().weight(1f))
                Button(onClick = model::save, enabled = !model.busy && editor.file.isNotBlank()) {
                    Text("Save file")
                }
                return@Column
            }
            TabRow(tab) {
                listOf("Changes", "Files", "History", "Remote").forEachIndexed { i, label ->
                    Tab(tab == i, { tab = i }, text = { Text(label) })
                }
            }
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
                        item { Button(onClick = { model.editor = Editor("", "", true) }) { Text("New file") } }
                        items(model.files) { file -> ListItem(headlineContent = { Text(file) },
                            modifier = Modifier.clickable { model.open(file) }) }
                    }
                    3 -> item {
                        val origin = model.origin
                        if (origin != null) Text(origin)
                        else Field("HTTPS URL of an empty repository", model.url) { model.url = it }
                        Login(model.user, { model.user = it }, model.token, { model.token = it })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = model::pull, enabled = !model.busy && origin != null) { Text("Pull") }
                            Button(onClick = model::push, enabled = !model.busy &&
                                (origin != null || model.url.isNotBlank())) { Text("Push") }
                        }
                        model.notice?.let { Text(it) }
                    }
                    else -> {
                        item { if (model.history.isEmpty()) Text("No commits yet.") }
                        items(model.history) { ListItem(modifier = Modifier.clickable { model.showDiff(commit = it.id) },
                            headlineContent = { Text(it.summary) },
                            supportingContent = { Text("${it.id} by ${it.author}") }) }
                    }
                }
            }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("Discard unsaved edits?") },
        text = { Text("Your changes to this file will be lost.") },
        confirmButton = { TextButton(onClick = { discard = false; model.editor = null }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
    )
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) })

/** libgit2 git_status_t bits. */
private fun describe(flags: Int) = when {
    flags and 32768 != 0 -> "Conflicted"
    flags and 128 != 0 -> "Untracked"
    flags and (4 or 512) != 0 -> "Deleted"
    flags and 1 != 0 -> "Added"
    else -> "Modified"
}
