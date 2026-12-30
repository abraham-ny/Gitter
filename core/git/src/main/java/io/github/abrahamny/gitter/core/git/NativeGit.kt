package io.github.abrahamny.gitter.core.git

internal object NativeGit {
    init { System.loadLibrary("gitter_native") }
    external fun nativeInit(path: ByteArray): ByteArray?
    external fun nativeStatus(path: ByteArray): ByteArray?
    external fun nativeCommit(path: ByteArray, message: ByteArray, name: ByteArray, email: ByteArray, files: ByteArray, amend: Boolean): ByteArray?
    external fun nativeDiscard(path: ByteArray, file: ByteArray): ByteArray?
    external fun nativeSync(op: Int, path: ByteArray, url: ByteArray, user: ByteArray, token: ByteArray): ByteArray?
    external fun nativeBranch(op: Int, path: ByteArray, name: ByteArray, newName: ByteArray, author: ByteArray, email: ByteArray): ByteArray?
    external fun nativeDiff(path: ByteArray, commit: ByteArray, file: ByteArray): ByteArray?
    external fun nativePatch(op: Int, path: ByteArray, patch: ByteArray, name: ByteArray, email: ByteArray, message: ByteArray, time: Long, offset: Int): ByteArray?
    external fun nativeManage(op: Int, path: ByteArray, name: ByteArray, value: ByteArray): ByteArray?
    external fun nativeResolve(op: Int, path: ByteArray, file: ByteArray, message: ByteArray, name: ByteArray, email: ByteArray): ByteArray?
    external fun nativeHistory(op: Int, path: ByteArray, arg: ByteArray, name: ByteArray, email: ByteArray): ByteArray?
    external fun nativeTask(op: Int): ByteArray?
    external fun nativeSignable(path: ByteArray): ByteArray?
    external fun nativeSign(path: ByteArray, content: ByteArray, signature: ByteArray): ByteArray?
    external fun nativeWorktree(op: Int, path: ByteArray, name: ByteArray, value: ByteArray): ByteArray?
    external fun nativeLog(path: ByteArray): ByteArray?
}
