package io.github.abrahamny.gitter.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abrahamny.gitter.core.git.*
import java.io.File
import kotlinx.coroutines.launch

data class Step(val commit: Commit, val action: String = "Pick")

data class Viewer(val file: String, val info: String, val diff: String, val text: String?, val blame: String? = null)

class RepoViewModel(app: Application) : AndroidViewModel(app) {
    private val git = GitService(File(app.filesDir, "workspaces"))
    private val prefs = app.getSharedPreferences("author", Context.MODE_PRIVATE)
    private var repo = ""
    var status by mutableStateOf<RepoStatus?>(null); private set
    var files by mutableStateOf(emptyList<String>()); private set
    var history by mutableStateOf(emptyList<Commit>()); private set
    var error by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var origin by mutableStateOf<String?>(null); private set
    var url by mutableStateOf("")
    var notice by mutableStateOf<String?>(null); private set
    var branches by mutableStateOf(emptyList<Branch>()); private set
    var diff by mutableStateOf<String?>(null)
    private val accounts = AccountStore(app)
    private val ssh = SshStore(app)
    var hostPrompt by mutableStateOf<Pair<String, String>?>(null)
    var tags by mutableStateOf(emptyList<String>()); private set
    var remotes by mutableStateOf(emptyList<Remote>()); private set
    var excluded by mutableStateOf(emptySet<String>())
    var amend by mutableStateOf(false)
    var applied by mutableStateOf<String?>(null); private set
    var merging by mutableStateOf(false); private set
    var conflict by mutableStateOf<Pair<String, List<Part>?>?>(null)
    var partial by mutableStateOf(emptyMap<String, Pair<String, Set<Int>>>())
    var selected by mutableStateOf("")
    var stashes by mutableStateOf(emptyList<String>()); private set
    var series by mutableStateOf(emptyList<Patch>()); private set
    private var patchUri: Uri? = null
    var worktrees by mutableStateOf(emptyList<Worktree>()); private set
    var plan by mutableStateOf<List<Step>?>(null)
    var viewer by mutableStateOf<Viewer?>(null)
    var patch by mutableStateOf<Patch?>(null)
    var patchAuthor by mutableStateOf("")
    var patchEmail by mutableStateOf("")
    var patchMessage by mutableStateOf("")
    var message by mutableStateOf("")
    var author by mutableStateOf(prefs.getString("name", "") ?: "")
    var email by mutableStateOf(prefs.getString("email", "") ?: "")

    fun load(name: String) {
        // Settings may have changed since this screen was last open.
        author = prefs.getString("name", "") ?: ""
        email = prefs.getString("email", "") ?: ""
        if (repo != name) { repo = name; status = null; viewer = null; plan = null; partial = emptyMap(); conflict = null; merging = false; patch = null; excluded = emptySet(); amend = false; message = ""; origin = null; url = ""; notice = null; diff = null; branches = emptyList() }
        run {}
    }

    fun pull() = network("Pull") { signedIn { git.pull(repo, it) } }

    fun push() = network("Push") { signedIn { git.push(repo, url, it) } }

    fun pushTag(tag: String) = network("Push tag $tag") { signedIn { git.pushTag(repo, tag, it) } }

    private fun network(title: String, block: suspend () -> Unit) {
        error = null
        notice = null
        if (!Operations.start(getApplication(), title, repo, block)) error = "Another operation is still running."
    }

    fun manage(op: ManageOp, name: String, value: String = "") = run { git.manage(repo, op, name, value) }

    private suspend fun signedIn(action: suspend (Credentials) -> Unit) {
        val target = origin ?: url
        if (!Ssh.isSsh(target)) {
            action(accounts.pick(target, repo)?.let(accounts::credentials) ?: Credentials())
            return
        }
        try {
            ssh.use(target, action)
        } catch (e: HostKeyException) {
            hostPrompt = Ssh.host(target) to e.hex
            throw e
        }
    }

    fun saveIgnore(file: String, text: String) = run { git.writeIgnore(repo, file, text) }

    suspend fun readIgnore(file: String): String =
        if (file in files) git.read(repo, file) else ""

    fun branch(op: BranchOp, target: String, newName: String = "") = run {
        git.branch(repo, op, target.trim(), newName, author, email)
    }

    fun showDiff(commit: String = "", file: String = "") = run {
        selected = commit
        diff = git.diff(repo, commit, file) }

    fun openConflict(file: String) = run {
        val parts = try { Conflicts.parse(git.read(repo, file)) } catch (e: GitException) { null }
        conflict = file to parts
    }

    fun keep(file: String, op: ResolveOp) = run { git.resolve(repo, op, file); conflict = null }

    fun saveResolution(file: String, parts: List<Part>, choices: List<Side>) = run {
        git.resolveText(repo, file, Conflicts.join(parts, choices))
        conflict = null
    }

    fun abortMerge() = run { git.resolve(repo, ResolveOp.ABORT); conflict = null }

    fun finishMerge(text: String) = run {
        git.resolve(repo, ResolveOp.FINISH, message = text, author = author, email = email)
        sign()
        notice = "Merge committed."
    }

    fun history(op: HistoryOp, arg: String = "") = run {
        git.history(repo, op, arg, author, email)
        if (op == HistoryOp.REVERT || op == HistoryOp.CHERRY_PICK) sign()
        diff = null
        notice = "Done."
    }

    fun blame(file: String) = run {
        val lines = git.read(repo, file).lines()
        val text = git.manage(repo, ManageOp.BLAME, file).chunked(4).joinToString("\n") { (id, who, start, count) ->
            val from = start.toInt() - 1
            "── $id $who\n" + lines.drop(from).take(count.toInt()).joinToString("\n")
        }
        viewer = viewer?.copy(blame = text)
    }

    fun export(uri: Uri) = run {
        val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
            ?: throw GitException("Couldn't open that file.")
        stream.use { git.export(repo, it) }
        notice = "Exported."
    }

    fun delete(onDone: () -> Unit) = run {
        git.delete(repo)
        repo = ""
        onDone()
    }

    private suspend fun sign() {
        if (!Prefs.signCommits) return
        try { git.signHead(repo, ssh::sign) }
        catch (e: GitException) { throw GitException("Committed, but not signed. ${e.message}") }
    }

    fun addWorktree(branch: String) = run { git.addWorktree(repo, branch) }

    fun removeWorktree(name: String) = run { git.removeWorktree(repo, name) }

    fun reversePatch() = run {
        val original = patch ?: return@run
        val backwards = original.reversed()
        applied = git.checkPatch(repo, backwards)
        patch = backwards
        patchUri = null
        patchAuthor = author
        patchEmail = email
        patchMessage = "Revert \"${original.message.lineSequence().first().ifEmpty { "patch" }}\""
    }

    fun pastePatch(text: String) = run {
        val body = text.replace("\r\n", "\n").trimEnd('\n') + "\n"
        val loaded = Patch(body.toByteArray())
        series = emptyList()
        patchUri = null
        applied = git.checkPatch(repo, loaded)
        patch = loaded
        patchAuthor = loaded.author.ifEmpty { author }
        patchEmail = loaded.email.ifEmpty { email }
        patchMessage = loaded.message
    }

    fun updateSubmodules() = network("Update submodules") { signedIn { git.updateSubmodules(repo, it) } }

    /** Plans a rewrite of everything from [id] up to HEAD, oldest first. */
    fun planRebase(id: String) = run {
        val known = history.associateBy { it.id }
        plan = git.history(repo, HistoryOp.CHAIN, id).reversed().map {
            Step(known[it] ?: throw GitException("That commit is too old to edit here."))
        }
        diff = null
    }

    fun applyPlan() = run {
        val steps = plan ?: return@run
        if (status?.changes.orEmpty().isNotEmpty()) throw GitException("Commit or stash your changes first.")
        val kept = steps.filter { it.action != "Drop" }
        if (kept.firstOrNull()?.action == "Squash") throw GitException("The first kept commit can't be squashed.")
        val original = steps.size
        val start = steps.first().commit.parents.first()
        // The newest commit of the old chain, to return to if anything fails.
        val tip = git.history(repo, HistoryOp.CHAIN, steps.first().commit.id).first()
        try {
            git.history(repo, HistoryOp.RESET_HARD, start)
            for (step in kept) {
                git.history(repo, HistoryOp.CHERRY_PICK, step.commit.id, author, email)
                if (step.action == "Squash") git.history(repo, HistoryOp.SQUASH, author = author, email = email)
                sign()
            }
        } catch (e: GitException) {
            git.history(repo, HistoryOp.RESET_HARD, tip)
            throw GitException("Rewrite failed and was undone. ${e.message}")
        }
        plan = null
        notice = "Rewrote $original commits."
    }

    fun openFile(file: String) = run {
        val changed = status?.changes.orEmpty().any { it.path == file }
        val last = git.manage(repo, ManageOp.LAST_CHANGE, file)
        val diff = if (changed) git.diff(repo, file = file)
            else if (last.isNotEmpty()) git.diff(repo, last[0], file) else ""
        val info = if (last.isEmpty()) "Never committed" else "Last commit ${last[0]} by ${last[1]}: ${last[2]}"
        val text = try { git.read(repo, file) } catch (e: Exception) { null }
        viewer = Viewer(file, info, diff, text)
    }

    fun commitAndPush() = run {
        commitSelected()
        push()
    }

    fun loadPatch(uri: Uri) = run {
        val bytes = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)!!.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    out.write(chunk, 0, n)
                    if (out.size() > 1024 * 1024) throw GitException("Patches over 1 MB aren't supported.")
                }
                out.toByteArray()
            }
        }
        val content = if (PatchZip.isZip(bytes)) PatchZip.read(bytes) else bytes
        val commits = Patch.split(content)
        series = if (commits.size > 1) commits else emptyList()
        val loaded = if (commits.size > 1) commits.first() else Patch(content)
        patchUri = uri
        applied = git.checkPatch(repo, loaded)
        patch = loaded
        patchAuthor = loaded.author.ifEmpty { author }
        patchEmail = loaded.email.ifEmpty { email }
        patchMessage = loaded.message
    }

    fun applyPatch(commit: Boolean) = run {
        git.applyPatch(repo, patch ?: return@run, commit, patchAuthor, patchEmail, patchMessage)
        if (commit) sign()
        finishPatch(if (commit) "Patch committed." else "Patch applied to files.")
    }

    /** All commits or none: a failure part-way rewinds the ones already made. */
    fun applySeries() = run {
        var applied = 0
        try {
            for (item in series) {
                git.applyPatch(repo, item, true, item.author.ifEmpty { author }, item.email.ifEmpty { email }, item.message)
                applied++
                sign()
            }
        } catch (e: GitException) {
            if (applied > 0) git.history(repo, HistoryOp.RESET_HARD, "HEAD~$applied")
            throw GitException("Commit ${applied + 1} of ${series.size} didn't apply, so nothing was changed. ${e.message}")
        }
        finishPatch("$applied commits applied.")
    }

    private suspend fun finishPatch(done: String) {
        patch = null
        series = emptyList()
        notice = done
        val uri = patchUri ?: return
        patchUri = null
        if (!Prefs.deletePatches) return
        val deleted = withContext(Dispatchers.IO) {
            runCatching { DocumentsContract.deleteDocument(getApplication<Application>().contentResolver, uri) }
                .getOrDefault(false)
        }
        notice = done + if (deleted) " Patch file deleted." else " The patch file couldn't be deleted."
    }

    fun annotate(name: String, message: String) =
        manage(ManageOp.ANNOTATE, name, "$author\n$email\n$message")

    fun commit() = run { commitSelected(); notice = "Committed." }

    private suspend fun commitSelected() {
        prefs.edit().putString("name", author).putString("email", email).apply()
        val files = status?.changes.orEmpty().map { it.path }.filter { it !in excluded }
        val staged = files.map { path ->
            val (seen, off) = partial[path] ?: return@map path
            if (off.isEmpty()) return@map path
            if (git.diff(repo, file = path) != seen) {
                partial = partial - path
                throw GitException("$path changed since you picked its hunks. Review them again.")
            }
            val count = seen.lines().count { it.startsWith("@@") }
            path + "\u0001" + (0 until count).joinToString("") { if (it in off) "0" else "1" }
        }
        git.commit(repo, message, author, email, staged, amend)
        sign()
        partial = emptyMap()
        message = ""
        excluded = emptySet()
        amend = false
    }

    fun discard(file: String) = run { git.discard(repo, file) }

    /** Runs one operation at a time, then reloads what's on disk. */
    private fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            error = null
            notice = null
            try { action() } catch (e: Throwable) { error = e.message }
            if (repo.isNotEmpty()) try {
                merging = git.resolve(repo, ResolveOp.STATE).isNotEmpty()
                stashes = git.history(repo, HistoryOp.STASHES)
                status = git.status(repo)
                files = git.files(repo)
                history = git.log(repo)
                branches = git.branches(repo)
                tags = git.manage(repo, ManageOp.TAGS)
                worktrees = git.worktrees(repo)
                remotes = git.manage(repo, ManageOp.REMOTES).chunked(2) { Remote(it[0], it[1]) }
                origin = git.origin(repo)
            } catch (e: Throwable) { error = error ?: e.message }
            busy = false
        }
    }
}
