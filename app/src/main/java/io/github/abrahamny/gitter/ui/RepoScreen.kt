package io.github.abrahamny.gitter.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

private enum class Page { MAIN, PATCH, TAGS, REMOTE, STASH, IGNORE, WORKTREES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoScreen(name: String, onClose: () -> Unit, onOpen: (String) -> Unit, model: RepoViewModel = viewModel()) {
    val task by Operations.task.collectAsState()
    LaunchedEffect(name, task?.finished) { model.load(name) }
    val working = task?.let { !it.finished && it.repo == name } == true
    val context = androidx.compose.ui.platform.LocalContext.current
    var deleting by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
        it?.let(model::export)
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableStateOf(Page.MAIN) }
    var folder by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val viewer = model.viewer
    var console by remember { mutableStateOf(false) }
    var about by rememberSaveable { mutableStateOf(false) }
    var ignoreFile by rememberSaveable { mutableStateOf(".gitignore") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(model::loadPatch)
    }
    val back = {
        when {
            model.diff != null -> model.diff = null
            model.plan != null -> model.plan = null
            viewer != null -> model.viewer = null
            model.patch != null -> model.patch = null
            model.conflict != null -> model.conflict = null
            page != Page.MAIN -> page = Page.MAIN
            folder.isNotEmpty() -> folder = folder.substringBeforeLast('/', "")
            else -> onClose()
        }
    }
    BackHandler(onBack = back)
    if (deleting) Confirm("Delete ${name.substringAfterLast('/')}?",
        "The folder, its files and all local history are removed. Anything not pushed is lost.", { deleting = false }) {
        model.delete(onClose)
    }
    if (console) Console { console = false }
    model.hostPrompt?.let { (host, hex) -> HostPrompt(host, hex) { model.hostPrompt = null } }
    if (about) AboutRepository(model, name) { about = false }
    val main = !working && model.plan == null && page == Page.MAIN && viewer == null && model.diff == null && model.patch == null
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(name.substringAfterLast('/'), maxLines = 1) },
                navigationIcon = { TextButton(onClick = back) { Text("Back") } },
                actions = {
                    TerminalButton { console = true }
                    BranchMenu(model, main && !model.merging)
                    Box {
                        TextButton(onClick = { menu = true }, enabled = main && !model.busy && !model.merging) { Text("⋮") }
                        DropdownMenu(menu, { menu = false }) {
                            fun close(action: () -> Unit) = { menu = false; action() }
                            DropdownMenuItem({ Text("Pull") }, close { model.pull() })
                            DropdownMenuItem({ Text("Push") }, close { model.push() })
                            DropdownMenuItem({ Text("Apply patch") }, close { page = Page.PATCH })
                            DropdownMenuItem({ Text(if (".gitignore" in model.files) "Edit .gitignore" else "Add .gitignore") },
                                close { ignoreFile = ".gitignore"; page = Page.IGNORE })
                            DropdownMenuItem({ Text("Export as ZIP") }, close { exporter.launch(name.substringAfterLast('/') + ".zip") })
                            DropdownMenuItem({ Text("Delete repository") }, close { deleting = true })
                            DropdownMenuItem({ Text("About repository") }, close { about = true })
                            if (".gitmodules" in model.files)
                                DropdownMenuItem({ Text("Update submodules") }, close { model.updateSubmodules() })
                            DropdownMenuItem({ Text("Worktrees") }, close { page = Page.WORKTREES })
                            DropdownMenuItem({ Text("Stash") }, close { page = Page.STASH })
                            DropdownMenuItem({ Text("Tags") }, close { page = Page.TAGS })
                            DropdownMenuItem({ Text("Remotes and login") }, close { page = Page.REMOTE })
                        }
                    }
                })
        },
        bottomBar = { if (main && !model.merging) CommitBar(model, name) },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().padding(horizontal = 16.dp).fillMaxSize()) {
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            model.notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            OperationBar()
            val diff = model.diff
            val patch = model.patch
            when {
                working -> Text("You can leave this screen or the app. The operation keeps running.")
                model.plan != null -> RebasePlan(model, model.plan.orEmpty())
                diff != null -> {
                    if (".." in model.selected) Text("Changes from current to " + model.selected.substringAfter(".."))
                    else if (model.selected.isNotEmpty()) CommitActions(model)
                    DiffView(diff)
                }
                model.merging -> MergeScreen(model)
                viewer != null -> FileDetail(model, viewer)
                patch != null -> PatchReview(model, patch)
                page == Page.PATCH -> {
                    Text("Apply a .patch or .diff file. You'll review it first.")
                    Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !model.busy) { Text("Choose patch file") }
                    var pasted by rememberSaveable { mutableStateOf("") }
                    OutlinedTextField(pasted, { pasted = it }, Modifier.fillMaxWidth(),
                        label = { Text("Or paste a patch") }, maxLines = 8)
                    TextButton(onClick = { model.pastePatch(pasted) }, enabled = !model.busy && pasted.isNotBlank()) {
                        Text("Review pasted patch")
                    }
                }
                page == Page.IGNORE -> IgnoreEditor(model, ignoreFile)
                page == Page.WORKTREES -> Column(Modifier.verticalScroll(rememberScrollState())) { Worktrees(model, onOpen) }
                page == Page.STASH -> Column(Modifier.verticalScroll(rememberScrollState())) { Stashes(model) }
                page == Page.TAGS -> Column(Modifier.verticalScroll(rememberScrollState())) { Tags(model) }
                page == Page.REMOTE -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    model.origin?.let { if (it.startsWith("https://")) AccountPicker(it, name) }
                    RemoteSettings(model)
                }
                else -> {
                    TabRow(tab) {
                        listOf("Files", "History").forEachIndexed { i, label ->
                            Tab(tab == i, { tab = i }, text = { Text(label) })
                        }
                    }
                    if (tab == 0) RepoFiles(model, folder, { ignoreFile = it; page = Page.IGNORE }) { folder = it }
                    else {
                        Field("Search message, author, ID, branch or tag", search) { search = it }
                        val rows = remember(model.history) { layout(model.history) }
                        val query = search.trim()
                        LazyColumn {
                            if (query.isEmpty()) items(rows) { GraphRow(it) { model.showDiff(commit = it.commit.id) } }
                            else items(model.history.filter { c ->
                                listOf(c.summary, c.author, c.refs).any { it.contains(query, true) } || c.id.startsWith(query, true)
                            }) { c ->
                                ListItem(modifier = Modifier.clickable { model.showDiff(commit = c.id) },
                                    headlineContent = { Text(c.summary) },
                                    supportingContent = { Text("${c.id.take(7)} by ${c.author}, ${formatTime(c.time)}") })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommitBar(model: RepoViewModel, repo: String) {
    var open by remember { mutableStateOf(false) }
    var push by remember { mutableStateOf<Boolean?>(null) }
    val count = model.status?.changes.orEmpty().count { it.path !in model.excluded }
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)) {
        Button(onClick = { open = true }, enabled = count > 0 && !model.busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (count > 0) "Commit $count ▴" else "Nothing to commit")
        }
        DropdownMenu(open, { open = false }) {
            fun choose(thenPush: Boolean, amend: Boolean) = { open = false; model.amend = amend; push = thenPush }
            DropdownMenuItem({ Text("Commit and push") }, choose(true, false))
            DropdownMenuItem({ Text("Commit only") }, choose(false, false))
            DropdownMenuItem({ Text("Amend last commit") }, choose(false, true), enabled = model.history.isNotEmpty())
        }
    }
    push?.let { thenPush ->
        val needsAuthor = remember { model.author.isBlank() || model.email.isBlank() }
        AlertDialog(
            onDismissRequest = { push = null },
            title = { Text(if (model.amend) "Amend last commit" else "Commit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (model.amend) Text("This rewrites history. An already pushed commit will be rejected on push.")
                    Field("Commit message", model.message) { model.message = it }
                    if (thenPush) model.origin?.let { if (it.startsWith("https://")) AccountPicker(it, repo) }
                    if (needsAuthor) {
                        Field("Author name", model.author) { model.author = it }
                        Field("Author email", model.email) { model.email = it }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = listOf(model.message, model.author, model.email).none { it.isBlank() },
                    onClick = { push = null; if (thenPush) model.commitAndPush() else model.commit() }) { Text("Commit") }
            },
            dismissButton = { TextButton(onClick = { push = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) })
