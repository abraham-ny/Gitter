package io.github.abrahamny.gitter.ui

import android.content.Context
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import io.github.abrahamny.gitter.core.git.Credentials
import io.github.abrahamny.gitter.core.git.GitException
import io.github.abrahamny.gitter.core.git.Ssh
import java.io.File
import java.util.UUID

/** One app-wide SSH key, encrypted at rest, and the server fingerprints the user has trusted. */
class SshStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("ssh", Context.MODE_PRIVATE)
    private val vault = AccountStore(context)

    val publicKey: String? get() = prefs.getString("public", null)

    fun generate() {
        val pair = Ssh.generate()
        prefs.edit().putString("private", vault.seal(pair.privatePem.toByteArray()))
            .putString("public", pair.publicLine).apply()
    }

    fun delete() = prefs.edit().remove("private").remove("public").apply()

    fun trusted(host: String): String? = prefs.getString("host:$host", null)

    fun trust(host: String, hex: String) = prefs.edit().putString("host:$host", hex).apply()

    fun sign(data: ByteArray): String {
        val sealed = prefs.getString("private", null) ?: throw GitException("Create an SSH key in Settings first.")
        return Ssh.sign(vault.unseal(sealed).toString(Charsets.UTF_8), publicKey.orEmpty(), data)
    }

    fun hosts(): List<String> = prefs.all.keys.filter { it.startsWith("host:") }.map { it.removePrefix("host:") }.sorted()

    fun forget(host: String) = prefs.edit().remove("host:$host").apply()

    /** The key is on disk in private, non-backed-up storage only while [block] runs. */
    suspend fun <T> use(url: String, block: suspend (Credentials) -> T): T {
        val sealed = prefs.getString("private", null) ?: throw GitException("Create an SSH key in Settings first.")
        val folder = File(context.noBackupFilesDir, "ssh-" + UUID.randomUUID()).apply { mkdirs() }
        try {
            val key = File(folder, "id")
            key.writeBytes(vault.unseal(sealed))
            File(folder, "id.pub").writeText(publicKey.orEmpty() + "\n")
            return block(Credentials(key.absolutePath, trusted(Ssh.host(url)).orEmpty()))
        } finally {
            folder.deleteRecursively()
        }
    }
}

@Composable
fun HostPrompt(host: String, hex: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SshStore(context) }
    val changed = store.trusted(host) != null
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (changed) "Server key CHANGED" else "Trust this server?") },
        text = {
            Text((if (changed) "This can mean someone is intercepting the connection. Only continue if the server announced a new key.\n\n" else "") +
                "$host\n${Ssh.fingerprint(hex)}\n\nCompare it with the fingerprint the server publishes. After trusting it, run the action again.")
        },
        confirmButton = { TextButton(onClick = { store.trust(host, hex); onClose() }) { Text("Trust") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
fun SshSettings() {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val store = remember { SshStore(context) }
    var key by remember { mutableStateOf(store.publicKey) }
    var deleting by remember { mutableStateOf(false) }
    Text("SSH key", style = MaterialTheme.typography.titleMedium)
    val current = key
    if (current == null) {
        Text("Create a key, then add the public part to your Git server.")
        Button(onClick = { store.generate(); key = store.publicKey }) { Text("Create ECDSA key") }
    } else {
        Text(current, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(current)) }) { Text("Copy public key") }
        TextButton(onClick = { deleting = true }) { Text("Delete key") }
    }
    if (deleting) Confirm("Delete the SSH key?", "Servers using it will stop accepting Gitter.", { deleting = false }) {
        store.delete()
        key = null
    }
}
