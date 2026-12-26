package io.github.abrahamny.gitter.core.git

internal object NativeGit {
    init { System.loadLibrary("gitter_native") }
    external fun nativeInit(path: ByteArray): ByteArray?
    external fun nativeStatus(path: ByteArray): ByteArray?
    external fun nativeCommit(path: ByteArray, message: ByteArray, name: ByteArray, email: ByteArray): ByteArray?
    external fun nativeSync(op: Int, path: ByteArray, url: ByteArray, user: ByteArray, token: ByteArray): ByteArray?
    external fun nativeLog(path: ByteArray): ByteArray?
}
