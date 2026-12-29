package io.github.abrahamny.gitter.core.git

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

data class LogLine(val time: Long, val command: String, val error: String?)

/** In-memory record of Git operations. Arguments are never logged, so tokens can't leak into it. */
object GitLog {
    val lines = MutableStateFlow(emptyList<LogLine>())
    fun add(command: String, error: String?) =
        lines.update { (it + LogLine(System.currentTimeMillis(), command, error)).takeLast(300) }
}
