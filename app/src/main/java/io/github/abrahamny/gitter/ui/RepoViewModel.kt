package io.github.abrahamny.gitter.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abrahamny.gitter.core.git.*
import java.io.File
import kotlinx.coroutines.launch

data class Viewer(val file: String, val text: String)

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
    var user by mutableStateOf("")
    var token by mutableStateOf("")
    var notice by mutableStateOf<String?>(null); private set
    var branches by mutableStateOf(emptyList<Branch>()); private set
    var diff by mutableStateOf<String?>(null)
    var viewer by mutableStateOf<Viewer?>(null)
    var patch by mutableStateOf<Patch?>(null)
    var patchAuthor by mutableStateOf("")
    var patchEmail by mutableStateOf("")
    var patchMessage by mutableStateOf("")
    var message by mutableStateOf("")
    var author by mutableStateOf(prefs.getString("name", "") ?: "")
    var email by mutableStateOf(prefs.getString("email", "") ?: "")

    fun load(name: String) {
        if (repo != name) { repo = name; status = null; viewer = null; patch = null; message = ""; origin = null; url = ""; token = ""; notice = null; diff = null; branches = emptyList() }
        run {}
    }

    fun pull() = run {
        git.pull(repo, Credentials(user, token))
        notice = "Pull finished."
    }

    fun push() = run {
        git.push(repo, url, Credentials(user, token))
        notice = "Push finished."
    }

    fun branch(op: BranchOp, target: String, newName: String = "") = run {
        git.branch(repo, op, target.trim(), newName, author, email)
    }

    fun showDiff(commit: String = "", file: String = "") = run { diff = git.diff(repo, commit, file) }

    fun open(file: String) = run { viewer = Viewer(file, git.read(repo, file)) }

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
        val loaded = Patch(bytes)
        git.checkPatch(repo, loaded)
        patch = loaded
        patchAuthor = loaded.author.ifEmpty { author }
        patchEmail = loaded.email.ifEmpty { email }
        patchMessage = loaded.message
    }

    fun applyPatch(commit: Boolean) = run {
        git.applyPatch(repo, patch ?: return@run, commit, patchAuthor, patchEmail, patchMessage)
        patch = null
        notice = if (commit) "Patch committed." else "Patch applied to files."
    }

    fun commit() = run {
        prefs.edit().putString("name", author).putString("email", email).apply()
        git.commit(repo, message, author, email)
        message = ""
    }

    /** Runs one operation at a time, then reloads what's on disk. */
    private fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            error = null
            notice = null
            try { action() } catch (e: Throwable) { error = e.message }
            try {
                status = git.status(repo)
                files = git.files(repo)
                history = git.log(repo)
                branches = git.branches(repo)
                origin = git.origin(repo)
            } catch (e: Throwable) { error = error ?: e.message }
            busy = false
        }
    }
}
