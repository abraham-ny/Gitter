package io.github.abrahamny.gitter.core.git

import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Change(val path: String, val flags: Int)
data class RepoStatus(val name: String, val branch: String, val changes: List<Change>,
    val ignored: List<String> = emptyList())
data class Commit(val id: String, val parents: List<String>, val author: String, val summary: String, val refs: String,
    val time: Long, val added: Int, val removed: Int)
data class Credentials(val user: String = "", val token: String = "")
data class Branch(val name: String, val current: Boolean, val remote: Boolean)
enum class BranchOp { LIST, CREATE, SWITCH, RENAME, DELETE, MERGE, TRACK, REBASE }
data class Remote(val name: String, val url: String)
enum class ManageOp { TAGS, TAG, DELETE_TAG, REMOTES, ADD_REMOTE, SET_URL, RENAME_REMOTE, REMOVE_REMOTE, LAST_CHANGE, BLAME, ANNOTATE }
enum class ResolveOp { OURS, THEIRS, RESOLVED, ABORT, STATE, FINISH }
enum class HistoryOp { STASH, STASHES, POP, DROP, REVERT, RESET_SOFT, RESET_MIXED, RESET_HARD, CHERRY_PICK, SQUASH, CHAIN }
data class Worktree(val name: String, val path: String)
class GitException(message: String) : Exception(message)

/** The only entry point to Git for the app. */
class GitService(private val root: File) {
    suspend fun create(name: String, parent: File = root) = withContext(Dispatchers.IO) {
        val dir = newWorkspace(name, parent)
        decode("init", NativeGit.nativeInit(dir.absolutePath.toByteArray()))
        Unit
    }

    /** Private workspaces, plus repositories in [shared] (named by their absolute path). */
    suspend fun list(shared: File? = null): List<Result<RepoStatus>> = withContext(Dispatchers.IO) {
        val own = root.listFiles().orEmpty().filter { it.isDirectory }
        val public = shared?.listFiles().orEmpty().filter { File(it, ".git").exists() }
        (own + public).sortedBy { it.name.lowercase() }.map { dir ->
            val id = if (dir.parentFile == root) dir.name else dir.absolutePath
            runCatching {
                val fields = decode(null, NativeGit.nativeStatus(dir.absolutePath.toByteArray()))
                val changes = fields.drop(1).chunked(2) { Change(it[1], it[0].toInt()) }
                parse(id, listOf(fields[0]), changes)
            }.recoverCatching { throw GitException("${dir.name}: ${it.message}") }
        }
    }

    private fun newWorkspace(name: String, parent: File): File {
        val clean = name.trim()
        if (clean.isEmpty() || clean.startsWith(".") || '/' in clean || '\u0000' in clean) {
            throw GitException("Use a name without slashes or a leading dot.")
        }
        val dir = File(parent, clean)
        if (dir.exists()) throw GitException("A workspace named $clean already exists.")
        return dir
    }

    suspend fun clone(url: String, name: String, auth: Credentials, parent: File = root) = withContext(Dispatchers.IO) {
        requireRemote(url.trim(), auth)
        val dir = newWorkspace(name, parent)
        parent.mkdirs()
        sync(0, dir.absolutePath, url.trim(), auth)
        Unit
    }

    suspend fun origin(name: String) = withContext(Dispatchers.IO) { sync(3, name).firstOrNull() }

    suspend fun pull(name: String, auth: Credentials) = withContext(Dispatchers.IO) {
        requireRemote(origin(name) ?: throw GitException("No remote to use. Add one named origin under Remotes and login."), auth)
        sync(1, name, auth = auth)
        Unit
    }

    /** [url] is only used when the repository has no origin yet. Never forces. */
    suspend fun push(name: String, url: String, auth: Credentials) = withContext(Dispatchers.IO) {
        requireRemote(origin(name) ?: url.trim().ifEmpty { throw GitException("No remote to use. Add one named origin under Remotes and login.") }, auth)
        sync(2, name, url.trim(), auth)
        Unit
    }

    private fun sync(op: Int, name: String, url: String = "", auth: Credentials = Credentials()) =
        decode(listOf("clone", "pull", "push", null, "push tag", "submodule update")[op], NativeGit.nativeSync(op, path(name), url.toByteArray(),
            auth.user.trim().toByteArray(), auth.token.trim().toByteArray()))

    private fun requireRemote(url: String, auth: Credentials) {
        if (Ssh.isSsh(url)) {
            if (!auth.user.startsWith("/")) throw GitException("Create an SSH key in Settings first.")
            return
        }
        val ok = url.startsWith("https://") && '@' !in url.removePrefix("https://").substringBefore('/')
        if (!ok) throw GitException("Use an SSH address, or an https:// one without a username or token in it.")
    }

    suspend fun branches(name: String) = withContext(Dispatchers.IO) {
        runBranch(name, BranchOp.LIST).chunked(2) { Branch(it[1], it[0] == "H", it[0] == "R") }
            .sortedWith(compareBy({ it.remote }, { it.name }))
    }

    suspend fun branch(name: String, op: BranchOp, target: String, newName: String = "",
        author: String = "", email: String = "") = withContext(Dispatchers.IO) {
        runBranch(name, op, target, newName, author, email)
        Unit
    }

    private fun runBranch(repo: String, op: BranchOp, target: String = "", newName: String = "",
        author: String = "", email: String = "") = decode(if (op == BranchOp.LIST) null else "branch " + op.name.lowercase(), NativeGit.nativeBranch(op.ordinal, path(repo),
        target.toByteArray(), newName.trim().toByteArray(), author.toByteArray(), email.toByteArray()))

    suspend fun diff(name: String, commit: String = "", file: String = "") = withContext(Dispatchers.IO) {
        decode(null, NativeGit.nativeDiff(path(name), commit.toByteArray(), file.toByteArray())).first()
    }

    suspend fun manage(repo: String, op: ManageOp, name: String = "", value: String = "") =
        withContext(Dispatchers.IO) {
            decode(if (op == ManageOp.TAGS || op == ManageOp.REMOTES || op == ManageOp.LAST_CHANGE || op == ManageOp.BLAME) null else op.name.lowercase(), NativeGit.nativeManage(op.ordinal, path(repo), name.trim().toByteArray(), value.trim().toByteArray()))
        }

    suspend fun pushTag(repo: String, tag: String, auth: Credentials) = withContext(Dispatchers.IO) {
        requireRemote(origin(repo) ?: throw GitException("No remote to use. Add one named origin under Remotes and login."), auth)
        sync(4, repo, tag, auth)
        Unit
    }

    suspend fun resolve(repo: String, op: ResolveOp, file: String = "", message: String = "",
        author: String = "", email: String = "") = withContext(Dispatchers.IO) {
        decode(if (op == ResolveOp.STATE) null else "merge " + op.name.lowercase(), NativeGit.nativeResolve(op.ordinal, path(repo), file.toByteArray(), message.toByteArray(),
            author.toByteArray(), email.toByteArray()))
    }

    /** Saves the chosen text for a conflicted file and stages it. */
    suspend fun resolveText(repo: String, file: String, text: String) = withContext(Dispatchers.IO) {
        resolve(repo, file).writeText(text)
        resolve(repo, ResolveOp.RESOLVED, file)
        Unit
    }

    suspend fun history(repo: String, op: HistoryOp, arg: String = "", author: String = "", email: String = "") =
        withContext(Dispatchers.IO) {
            decode(if (op == HistoryOp.STASHES || op == HistoryOp.CHAIN) null else op.name.lowercase().replace('_', ' '), NativeGit.nativeHistory(op.ordinal, path(repo), arg.toByteArray(),
                author.toByteArray(), email.toByteArray()))
        }

    suspend fun writeIgnore(name: String, file: String, text: String) = withContext(Dispatchers.IO) {
        require(file.substringAfterLast('/') == ".gitignore")
        resolve(name, file).writeText(text)
        GitLog.add("write $file", null)
    }

    /** Phase, items done and total for the running network operation. */
    fun progress(): Triple<Int, Long, Long> = decode(null, NativeGit.nativeTask(0))
        .let { Triple(it[0].toInt(), it[1].toLong(), it[2].toLong()) }

    fun cancel() { decode("cancel", NativeGit.nativeTask(1)) }

    /** Deletes a repository without ever following symbolic links out of it. */
    suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        val target = dir(name)
        if (!File(target, ".git").exists()) throw GitException("This isn't a repository folder.")
        if (!File(target, ".git/worktrees").list().isNullOrEmpty()) {
            throw GitException("Remove its worktrees first.")
        }
        Files.walk(target.toPath()).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) }
        }
        GitLog.add("delete repository", null)
    }

    /** Zips the working tree and history. Symbolic links are left out. */
    suspend fun export(name: String, out: OutputStream) = withContext(Dispatchers.IO) {
        val base = dir(name)
        ZipOutputStream(out).use { zip ->
            Files.walk(base.toPath()).use { paths ->
                paths.filter { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }.forEach {
                    zip.putNextEntry(ZipEntry(base.name + "/" + base.toPath().relativize(it)))
                    Files.copy(it, zip)
                    zip.closeEntry()
                }
            }
        }
        GitLog.add("export repository", null)
    }

    suspend fun signHead(repo: String, sign: (ByteArray) -> String) = withContext(Dispatchers.IO) {
        val content = NativeGit.nativeSignable(path(repo)) ?: throw GitException("Couldn't read the commit.")
        decode("sign commit", NativeGit.nativeSign(path(repo), content, sign(content).toByteArray()))
        Unit
    }

    suspend fun worktrees(repo: String) = withContext(Dispatchers.IO) {
        decode(null, NativeGit.nativeWorktree(0, path(repo), ByteArray(0), ByteArray(0)))
            .chunked(2) { Worktree(it[0], it[1].trimEnd('/')) }
    }

    /** Checks out [branch] (created from HEAD if new) in a folder beside the repository. */
    suspend fun addWorktree(repo: String, branch: String) = withContext(Dispatchers.IO) {
        val clean = branch.trim()
        if (clean.isEmpty() || '/' in clean || clean.startsWith(".")) {
            throw GitException("Use a branch name without slashes or a leading dot.")
        }
        val main = dir(repo)
        val target = File(main.parentFile, main.name + "-" + clean)
        if (target.exists()) throw GitException("${target.name} already exists.")
        decode("worktree add", NativeGit.nativeWorktree(1, path(repo), clean.toByteArray(),
            target.absolutePath.toByteArray()))
        Unit
    }

    suspend fun removeWorktree(repo: String, name: String) = withContext(Dispatchers.IO) {
        decode("worktree remove", NativeGit.nativeWorktree(2, path(repo), name.toByteArray(), ByteArray(0)))
        Unit
    }

    suspend fun updateSubmodules(repo: String, auth: Credentials) = withContext(Dispatchers.IO) {
        requireRemote(origin(repo) ?: throw GitException("No remote to use."), auth)
        sync(5, repo, auth = auth)
        Unit
    }

    suspend fun status(name: String) = withContext(Dispatchers.IO) {
        val f = decode(null, NativeGit.nativeStatus(path(name)))
        parse(name, f, f.drop(1).chunked(2) { Change(it[1], it[0].toInt()) })
    }

    suspend fun commit(name: String, message: String, author: String, email: String,
        files: List<String>, amend: Boolean) = withContext(Dispatchers.IO) {
        decode(if (amend) "commit --amend" else "commit", NativeGit.nativeCommit(path(name), message.toByteArray(), author.toByteArray(),
            email.toByteArray(), files.joinToString("") { it + "\u0000" }.toByteArray(), amend))
        Unit
    }

    suspend fun discard(name: String, file: String) = withContext(Dispatchers.IO) {
        decode("discard $file", NativeGit.nativeDiscard(path(name), file.toByteArray()))
        Unit
    }

    suspend fun log(name: String) = withContext(Dispatchers.IO) {
        decode(null, NativeGit.nativeLog(path(name))).chunked(8) { Commit(it[0], it[1].split(' ').filter(String::isNotEmpty), it[2], it[3], it[4], it[5].toLong(), it[6].toInt(), it[7].toInt()) }
    }

    suspend fun files(name: String) = withContext(Dispatchers.IO) {
        val dir = dir(name)
        dir.walkTopDown().onEnter { it.name != ".git" && !java.nio.file.Files.isSymbolicLink(it.toPath()) }.filter { it.isFile && it.name != ".git" }
            .map { it.relativeTo(dir).path }.sorted().toList()
    }

    /** Read-only view of a text file. */
    suspend fun read(name: String, file: String) = withContext(Dispatchers.IO) {
        val target = resolve(name, file)
        if (target.length() > 256 * 1024) throw GitException("This file is too large to view here.")
        val bytes = target.readBytes()
        val text = bytes.toString(Charsets.UTF_8)
        if ('\u0000' in text || !text.toByteArray().contentEquals(bytes)) {
            throw GitException("This isn't a UTF-8 text file.")
        }
        text
    }

    /** Returns the short ID of a commit that already makes this change, if any. */
    suspend fun checkPatch(name: String, patch: Patch) =
        patchOp(0, name, patch, "", "", "").firstOrNull()?.ifEmpty { null }

    suspend fun applyPatch(name: String, patch: Patch, commit: Boolean, author: String, email: String,
        message: String) = patchOp(if (commit) 2 else 1, name, patch, author, email, message)

    private suspend fun patchOp(op: Int, name: String, patch: Patch, author: String, email: String,
        message: String) = withContext(Dispatchers.IO) {
        if (patch.commitCount > 1) throw GitException("This file holds several commits. Use one patch per commit.")
        decode(if (op == 0) "apply --check" else "apply patch", NativeGit.nativePatch(op, path(name), patch.bytes, author.toByteArray(), email.toByteArray(),
            message.toByteArray(), patch.time?.toEpochSecond() ?: 0L, patch.time?.offset?.totalSeconds?.div(60) ?: 0))
    }

    /** A workspace name, or the absolute path of a repository elsewhere on the device. */
    private fun dir(name: String) = File(name).takeIf { it.isAbsolute } ?: File(root, name)

    private fun path(name: String) = dir(name).absolutePath.toByteArray()

    suspend fun initHere(folder: File) = withContext(Dispatchers.IO) {
        decode("init", NativeGit.nativeInit(folder.absolutePath.toByteArray()))
        Unit
    }

    private fun resolve(name: String, file: String): File {
        val dir = dir(name).canonicalFile
        val target = File(dir, file).canonicalFile
        val inside = target.path.startsWith(dir.path + File.separator)
        if (!inside || target.relativeTo(dir).invariantSeparatorsPath.split('/').any { it.equals(".git", true) }) {
            throw GitException("Choose a path inside the repository.")
        }
        return target
    }

    private fun parse(name: String, head: List<String>, all: List<Change>): RepoStatus {
        val (ignored, changes) = all.partition { it.flags and 16384 != 0 }
        return RepoStatus(name, head[0], changes, ignored.map { it.path })
    }

    private fun decode(command: String?, reply: ByteArray?): List<String> {
        val fields = reply?.toString(Charsets.UTF_8)?.split('\u0000')?.dropLast(1)
            ?: throw GitException("Out of memory.")
        if (fields.first() != "ok") {
            GitLog.add(command ?: "read", fields[1])
            if (fields[1].startsWith("HOSTKEY ")) throw HostKeyException(fields[1].substringAfter(' '))
            throw GitException(fields[1])
        }
        if (command != null) GitLog.add(command, null)
        return fields.drop(1)
    }
}
