package io.github.abrahamny.gitter.core.git

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Change(val path: String, val flags: Int)
data class RepoStatus(val name: String, val branch: String, val changes: List<Change>)
data class Commit(val id: String, val author: String, val summary: String)
class GitException(message: String) : Exception(message)

/** The only entry point to Git for the app. */
class GitService(private val root: File) {
    suspend fun create(name: String) = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty() || clean.startsWith(".") || '/' in clean || '\u0000' in clean) {
            throw GitException("Use a name without slashes or a leading dot.")
        }
        val dir = File(root, clean)
        if (dir.exists()) throw GitException("A workspace named $clean already exists.")
        decode(NativeGit.nativeInit(dir.absolutePath.toByteArray()))
        Unit
    }

    suspend fun list(): List<Result<RepoStatus>> = withContext(Dispatchers.IO) {
        root.listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }.map { dir ->
            runCatching {
                val fields = decode(NativeGit.nativeStatus(dir.absolutePath.toByteArray()))
                val changes = fields.drop(1).chunked(2) { Change(it[1], it[0].toInt()) }
                RepoStatus(dir.name, fields[0], changes)
            }.recoverCatching { throw GitException("${dir.name}: ${it.message}") }
        }
    }

    suspend fun status(name: String) = withContext(Dispatchers.IO) {
        val f = decode(NativeGit.nativeStatus(path(name)))
        RepoStatus(name, f[0], f.drop(1).chunked(2) { Change(it[1], it[0].toInt()) })
    }

    suspend fun commit(name: String, message: String, author: String, email: String) =
        withContext(Dispatchers.IO) {
            decode(NativeGit.nativeCommit(path(name), message.toByteArray(),
                author.toByteArray(), email.toByteArray()))
            Unit
        }

    suspend fun log(name: String) = withContext(Dispatchers.IO) {
        decode(NativeGit.nativeLog(path(name))).chunked(3) { Commit(it[0], it[1], it[2]) }
    }

    suspend fun files(name: String) = withContext(Dispatchers.IO) {
        val dir = File(root, name)
        dir.walkTopDown().onEnter { it.name != ".git" }.filter { it.isFile }
            .map { it.relativeTo(dir).path }.sorted().toList()
    }

    /** Text files only, so that saving can never corrupt binary content. */
    suspend fun read(name: String, file: String) = withContext(Dispatchers.IO) {
        val target = resolve(name, file)
        if (target.length() > 256 * 1024) throw GitException("This file is too large to edit here.")
        val bytes = target.readBytes()
        val text = bytes.toString(Charsets.UTF_8)
        if ('\u0000' in text || !text.toByteArray().contentEquals(bytes)) {
            throw GitException("This isn't a UTF-8 text file.")
        }
        text
    }

    suspend fun write(name: String, file: String, text: String, isNew: Boolean) =
        withContext(Dispatchers.IO) {
            val target = resolve(name, file)
            if (isNew && target.exists()) throw GitException("$file already exists.")
            target.parentFile?.mkdirs()
            target.writeText(text)
        }

    private fun path(name: String) = File(root, name).absolutePath.toByteArray()

    private fun resolve(name: String, file: String): File {
        val dir = File(root, name).canonicalFile
        val target = File(dir, file).canonicalFile
        val inside = target.path.startsWith(dir.path + File.separator)
        if (!inside || target.relativeTo(dir).invariantSeparatorsPath.split('/').any { it.equals(".git", true) }) {
            throw GitException("Choose a path inside the repository.")
        }
        return target
    }

    private fun decode(reply: ByteArray?): List<String> {
        val fields = reply?.toString(Charsets.UTF_8)?.split('\u0000')?.dropLast(1)
            ?: throw GitException("Out of memory.")
        if (fields.first() != "ok") throw GitException(fields[1])
        return fields.drop(1)
    }
}
