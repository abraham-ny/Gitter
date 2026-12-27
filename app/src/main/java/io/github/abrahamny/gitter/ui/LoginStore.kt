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

/** Logins per HTTPS host, encrypted with a key that never leaves the Android Keystore. */
class LoginStore(context: Context) {
    private val prefs = context.getSharedPreferences("logins", Context.MODE_PRIVATE)

    private fun host(url: String) = android.net.Uri.parse(url.trim()).authority.orEmpty().lowercase()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("gitter-login", null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder("gitter-login",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    fun save(url: String, login: Credentials) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val data = cipher.doFinal((login.user + "\u0000" + login.token).toByteArray())
        prefs.edit().putString(host(url), encode(cipher.iv) + ":" + encode(data)).apply()
    }

    fun load(url: String): Credentials? = runCatching {
        val (iv, data) = prefs.getString(host(url), null)!!.split(':').map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val (user, token) = String(cipher.doFinal(data)).split('\u0000')
        Credentials(user, token)
    }.getOrNull()

    fun hosts(): List<String> = prefs.all.keys.sorted()

    fun forget(url: String) = prefs.edit().remove(host(url)).apply()

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
