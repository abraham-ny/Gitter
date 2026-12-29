package io.github.abrahamny.gitter.core.git

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

data class SshKeyPair(val privatePem: String, val publicLine: String)

/** The server presented a host key that hasn't been trusted. [hex] is its SHA-256. */
class HostKeyException(val hex: String) : Exception("Confirm the server's fingerprint, then try again.")

object Ssh {
    private val scp = Regex("^[A-Za-z0-9._-]+@([A-Za-z0-9._-]+):(?!//).+")

    fun isSsh(url: String) = url.trim().let { it.startsWith("ssh://") || scp.matches(it) }

    fun host(url: String): String = url.trim().let {
        if (it.startsWith("ssh://")) it.removePrefix("ssh://").substringBefore('/').substringAfterLast('@')
        else scp.find(it)?.groupValues?.get(1).orEmpty()
    }.lowercase()

    /** The same form ssh-keygen and hosting sites show. */
    fun fingerprint(hex: String): String {
        val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(bytes)
    }

    /** ECDSA P-256: libssh2 with mbedTLS has no Ed25519. */
    fun generate(): SshKeyPair {
        val pair = KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val pem = "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(pair.private.encoded) +
            "\n-----END PRIVATE KEY-----\n"
        val point = (pair.public as ECPublicKey).w
        fun fixed(n: BigInteger) = n.toByteArray().let { raw -> ByteArray(32 - minOf(32, raw.size)) + raw.takeLast(32) }
        val blob = ByteArrayOutputStream()
        val out = DataOutputStream(blob)
        listOf("ecdsa-sha2-nistp256".toByteArray(), "nistp256".toByteArray(),
            byteArrayOf(4) + fixed(point.affineX) + fixed(point.affineY)).forEach {
            out.writeInt(it.size)
            out.write(it)
        }
        return SshKeyPair(pem, "ecdsa-sha2-nistp256 " + Base64.getEncoder().encodeToString(blob.toByteArray()) + " gitter")
    }
}
