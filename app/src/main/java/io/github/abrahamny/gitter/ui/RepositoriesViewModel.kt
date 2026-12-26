package io.github.abrahamny.gitter.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abrahamny.gitter.core.git.Credentials
import io.github.abrahamny.gitter.core.git.GitService
import io.github.abrahamny.gitter.core.git.RepoStatus
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RepositoriesState(val repos: List<RepoStatus> = emptyList(), val error: String? = null, val busy: Boolean = false)

class RepositoriesViewModel(app: Application) : AndroidViewModel(app) {
    private val git = GitService(File(app.filesDir, "workspaces"))
    private val mutable = MutableStateFlow(RepositoriesState())
    val state = mutable.asStateFlow()

    init { viewModelScope.launch { refresh() } }

    fun reload() { viewModelScope.launch { refresh() } }

    fun clone(url: String, name: String, user: String, token: String, save: Boolean) {
        if (mutable.value.busy) return
        mutable.value = mutable.value.copy(busy = true, error = null)
        viewModelScope.launch {
            val error = try {
                val logins = LoginStore(getApplication())
                val login = if (token.isBlank()) logins.load(url) ?: Credentials() else Credentials(user, token)
                git.clone(url, name, login)
                if (save && token.isNotBlank()) logins.save(url, login)
                null
            }
            catch (e: Throwable) { e.message }
            refresh(error)
        }
    }

    fun create(name: String) {
        viewModelScope.launch {
            // Throwable: a missing native library raises an Error, not an Exception.
            val error = try { git.create(name); null } catch (e: Throwable) { e.message }
            refresh(error)
        }
    }

    private suspend fun refresh(error: String? = null) {
        val results = git.list()
        mutable.value = RepositoriesState(
            results.mapNotNull { it.getOrNull() },
            error ?: results.firstNotNullOfOrNull { it.exceptionOrNull()?.message },
        )
    }
}
