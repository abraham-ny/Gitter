package io.github.abrahamny.gitter.ui

import android.app.Application
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abrahamny.gitter.core.git.Credentials
import io.github.abrahamny.gitter.core.git.HostKeyException
import io.github.abrahamny.gitter.core.git.Ssh
import io.github.abrahamny.gitter.core.git.GitService
import io.github.abrahamny.gitter.core.git.RepoStatus
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RepositoriesState(val repos: List<RepoStatus> = emptyList(), val error: String? = null, val busy: Boolean = false,
    val hostPrompt: Pair<String, String>? = null)

class RepositoriesViewModel(app: Application) : AndroidViewModel(app) {
    private val git = GitService(File(app.filesDir, "workspaces"))
    private val mutable = MutableStateFlow(RepositoriesState())
    val state = mutable.asStateFlow()

    init { viewModelScope.launch { refresh() } }

    fun reload() { viewModelScope.launch { refresh() } }

    private val own = File(app.filesDir, "workspaces")
    private val shared = File(Environment.getExternalStorageDirectory(), "Gitter")

    fun clone(url: String, name: String, account: String?, public: Boolean) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = null)
        viewModelScope.launch {
            var prompt: Pair<String, String>? = null
            val error = try {
                val store = AccountStore(getApplication())
                val chosen = store.all().firstOrNull { it.name == account && it.host == hostOf(url) } ?: store.pick(url)
                val parent = if (public) shared else own
                if (Ssh.isSsh(url)) SshStore(getApplication()).use(url) { git.clone(url, name, it, parent) }
                else git.clone(url, name, chosen?.let(store::credentials) ?: Credentials(), parent)
                null
            }
            catch (e: Throwable) {
                if (e is HostKeyException) prompt = Ssh.host(url) to e.hex
                e.message
            }
            refresh(error)
            mutable.value = mutable.value.copy(hostPrompt = prompt)
        }
    }

    fun dismissPrompt() { mutable.value = mutable.value.copy(hostPrompt = null) }

    fun create(name: String, public: Boolean) {
        viewModelScope.launch {
            // Throwable: a missing native library raises an Error, not an Exception.
            val error = try { git.create(name, if (public) shared.apply { mkdirs() } else own); null } catch (e: Throwable) { e.message }
            refresh(error)
        }
    }

    private suspend fun refresh(error: String? = null) {
        val results = git.list(shared)
        mutable.value = RepositoriesState(
            results.mapNotNull { it.getOrNull() },
            error ?: results.firstNotNullOfOrNull { it.exceptionOrNull()?.message },
        )
    }
}
