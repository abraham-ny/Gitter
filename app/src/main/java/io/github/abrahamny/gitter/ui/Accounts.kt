package io.github.abrahamny.gitter.ui

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import io.github.abrahamny.gitter.core.git.Credentials
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Account(val name: String, val host: String) {
    val provider get() = when (host) { "github.com" -> "github"; "gitlab.com" -> "gitlab"; else -> host }
    val label get() = "$name · $provider"
}

fun hostOf(url: String) = android.net.Uri.parse(url.trim()).authority.orEmpty().lowercase()

/** Named logins, encrypted with an Android Keystore key. A login is only ever sent to its own host. */
class AccountStore(context: Context) {
    private val prefs = context.getSharedPreferences("accounts", Context.MODE_PRIVATE)
    private val choices = context.getSharedPreferences("account-choices", Context.MODE_PRIVATE)

    init {
        // Carry over logins saved per host by earlier versions.
        val old = context.getSharedPreferences("logins", Context.MODE_PRIVATE)
        old.all.forEach { (host, blob) -> prefs.edit().putString(host, "$host\n$blob").apply() }
        old.edit().clear().apply()
    }

    fun all() = prefs.all.map { Account(it.key, (it.value as String).substringBefore('\n')) }.sortedBy { it.name }

    var default: String?
        get() = choices.getString("default", null)
        set(value) = choices.edit().putString("default", value).apply()

    fun choose(repo: String, name: String) = choices.edit().putString("repo:$repo", name).apply()

    /** The project's choice, else the default, else any login for this host. */
    fun pick(url: String, repo: String = ""): Account? {
        val matches = all().filter { it.host == hostOf(url) }
        return listOf(choices.getString("repo:$repo", null), default)
            .firstNotNullOfOrNull { wanted -> matches.firstOrNull { it.name == wanted } } ?: matches.firstOrNull()
    }
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("gitter-login", null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder("gitter-login",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun save(name: String, server: String, login: Credentials) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.doFinal((login.user + "\u0000" + login.token).toByteArray())
        val host = hostOf("https://" + server.trim().removePrefix("https://"))
        prefs.edit().putString(name.trim(), host + "\n" + encode(cipher.iv) + ":" + encode(data)).apply()
    }

    fun credentials(account: Account): Credentials? = runCatching {
        val (iv, data) = prefs.getString(account.name, null)!!.substringAfter('\n').split(':')
            .map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val (user, token) = String(cipher.doFinal(data)).split('\u0000')
        Credentials(user, token)
    }.getOrNull()

    fun seal(data: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return encode(cipher.iv) + ":" + encode(cipher.doFinal(data))
    }

    fun unseal(blob: String): ByteArray {
        val (iv, data) = blob.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(data)
    }

    fun remove(name: String) = prefs.edit().remove(name).apply()

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
