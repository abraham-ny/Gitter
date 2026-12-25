package io.github.abrahamny.gitter.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.abrahamny.gitter.core.git.HeadRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface FolderState {
    data object None : FolderState
    data object Loading : FolderState
    data class Repository(val name: String, val head: String) : FolderState
    data class Plain(val name: String) : FolderState
    data class Failed(val message: String) : FolderState
}

class WorkspaceViewModel(app: Application) : AndroidViewModel(app) {
    private val mutable = MutableStateFlow<FolderState>(FolderState.None)
    val state = mutable.asStateFlow()
    private var job: Job? = null

    init {
        app.contentResolver.persistedUriPermissions.maxByOrNull { it.persistedTime }?.let { inspect(it.uri) }
    }

    fun open(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { getApplication<Application>().contentResolver.takePersistableUriPermission(uri, flags) }
        inspect(uri)
    }

    private fun inspect(uri: Uri) {
        job?.cancel()
        mutable.value = FolderState.Loading
        job = viewModelScope.launch {
            mutable.value = withContext(Dispatchers.IO) {
                runCatching { read(uri) }.getOrElse {
                    FolderState.Failed("This folder couldn't be read. Choose it again to renew access.")
                }
            }
        }
    }

    private fun read(uri: Uri): FolderState {
        val context = getApplication<Application>()
        val root = requireNotNull(DocumentFile.fromTreeUri(context, uri))
        check(root.canRead())
        val name = root.name ?: "Folder"
        val dotGit = root.findFile(".git") ?: return FolderState.Plain(name)
        if (dotGit.isFile) return FolderState.Repository(name, "Linked worktree or submodule")
        val head = dotGit.findFile("HEAD") ?: return FolderState.Plain(name)
        val text = context.contentResolver.openInputStream(head.uri)!!.bufferedReader().use { it.readText() }
        return FolderState.Repository(name, HeadRef.describe(text))
    }
}
