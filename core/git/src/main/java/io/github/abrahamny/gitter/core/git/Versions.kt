package io.github.abrahamny.gitter.core.git

object Versions {
    private val tag = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)")

    private fun parts(version: String) = tag.find(version)?.groupValues?.drop(1)?.map { it.toLong() }

    /** True when [candidate] is a higher x.y.z than [installed]. Other tag names never count. */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = parts(candidate) ?: return false
        val b = parts(installed) ?: return false
        return (0..2).firstOrNull { a[it] != b[it] }?.let { a[it] > b[it] } ?: false
    }
}
