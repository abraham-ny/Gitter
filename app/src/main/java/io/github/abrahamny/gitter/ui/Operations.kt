package io.github.abrahamny.gitter.ui

import android.content.Context
import android.content.Intent
import io.github.abrahamny.gitter.core.git.GitService
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class Task(val title: String, val repo: String, val detail: String = "Connecting…",
    val fraction: Float? = null, val finished: Boolean = false, val error: String? = null)

/** Network work lives here, outside any screen, so leaving the app doesn't abandon it. */
object Operations {
    val task = MutableStateFlow<Task?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var git: GitService? = null

    val running get() = task.value?.finished == false

    fun start(context: Context, title: String, repo: String, block: suspend () -> Unit): Boolean {
        if (running) return false
        val app = context.applicationContext
        val service = GitService(File(app.filesDir, "workspaces")).also { git = it }
        task.value = Task(title, repo)
        app.startForegroundService(Intent(app, OperationService::class.java))
        scope.launch {
            val poll = launch {
                while (true) {
                    delay(400)
                    val (phase, done, total) = service.progress()
                    val label = listOf("Connecting", "Receiving", "Resolving", "Packing", "Sending", "Checking out")[phase]
                    task.update { it?.copy(detail = if (total > 0) "$label $done of $total" else "$label…",
                        fraction = if (total > 0) done.toFloat() / total else null) }
                }
            }
            val error = try { block(); null } catch (e: Throwable) { e.message ?: "Failed." }
            poll.cancel()
            task.update { it?.copy(finished = true, error = error) }
        }
        return true
    }

    fun cancel() {
        git?.cancel()
    }

    fun dismiss() { if (!running) task.value = null }
}
