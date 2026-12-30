package io.github.abrahamny.gitter.core.git

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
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

    /** An SSHSIG signature, as `git config gpg.format ssh` produces. */
    fun sign(privatePem: String, publicLine: String, data: ByteArray): String {
        fun pack(vararg parts: ByteArray): ByteArray {
            val bytes = ByteArrayOutputStream()
            val out = DataOutputStream(bytes)
            parts.forEach { out.writeInt(it.size); out.write(it) }
            return bytes.toByteArray()
        }
        val body = privatePem.lines().filterNot { it.startsWith("-----") }.joinToString("")
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)))
        val magic = "SSHSIG".toByteArray()
        val namespace = "git".toByteArray()
        val algorithm = "sha512".toByteArray()
        val signed = magic + pack(namespace, ByteArray(0), algorithm,
            MessageDigest.getInstance("SHA-512").digest(data))
        val der = Signature.getInstance("SHA256withECDSA").run { initSign(key); update(signed); sign() }
        // DER is SEQUENCE { INTEGER r, INTEGER s }; SSH wants the same two integers length-prefixed.
        var at = if (der[1].toInt() and 0x80 != 0) 3 else 2
        fun integer(): ByteArray {
            val size = der[at + 1].toInt()
            return der.copyOfRange(at + 2, at + 2 + size).also { at += 2 + size }
        }
        val signature = pack("ecdsa-sha2-nistp256".toByteArray(), pack(integer(), integer()))
        val publicKey = Base64.getDecoder().decode(publicLine.split(' ')[1])
        val blob = magic + byteArrayOf(0, 0, 0, 1) + pack(publicKey, namespace, ByteArray(0), algorithm, signature)
        return "-----BEGIN SSH SIGNATURE-----\n" +
            Base64.getMimeEncoder(70, "\n".toByteArray()).encodeToString(blob) + "\n-----END SSH SIGNATURE-----"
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
