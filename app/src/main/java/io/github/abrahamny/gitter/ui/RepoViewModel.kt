package io.github.abrahamny.gitter.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abrahamny.gitter.core.git.*
import java.io.File
import kotlinx.coroutines.launch

data class Editor(val file: String, val text: String, val isNew: Boolean, val dirty: Boolean = false)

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
    var editor by mutableStateOf<Editor?>(null)
    var message by mutableStateOf("")
    var author by mutableStateOf(prefs.getString("name", "") ?: "")
    var email by mutableStateOf(prefs.getString("email", "") ?: "")

    fun load(name: String) {
        if (repo != name) { repo = name; status = null; editor = null; message = ""; origin = null; url = ""; token = ""; notice = null; diff = null; branches = emptyList() }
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

    fun open(file: String) = run { editor = Editor(file, git.read(repo, file), false) }

    fun save() = run {
        val e = editor ?: return@run
        git.write(repo, e.file.trim(), e.text, e.isNew)
        editor = null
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
