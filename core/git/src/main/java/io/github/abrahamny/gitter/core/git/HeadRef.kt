package io.github.abrahamny.gitter.core.git

object HeadRef {
    fun describe(head: String): String {
        val value = head.trim()
        return when {
            value.startsWith("ref: refs/heads/") -> "On branch ${value.removePrefix("ref: refs/heads/")}"
            value.matches(Regex("[0-9a-f]{40}|[0-9a-f]{64}")) -> "Detached at ${value.take(7)}"
            else -> "Unrecognized HEAD"
        }
    }
}
