package io.github.abrahamny.gitter.core.git

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Reads the patches in a ZIP, in name order. Nothing is extracted to disk. */
object PatchZip {
    private const val LIMIT = 1024 * 1024

    fun isZip(bytes: ByteArray) = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    fun read(bytes: ByteArray): ByteArray {
        val found = sortedMapOf<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val chunk = ByteArray(8192)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !(entry.name.endsWith(".patch") || entry.name.endsWith(".diff"))) continue
                val out = ByteArrayOutputStream()
                while (true) {
                    val n = zip.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > LIMIT) throw GitException("The patches unpack to more than 1 MB.")
                    out.write(chunk, 0, n)
                }
                found[entry.name] = out.toByteArray()
            }
        }
        if (found.isEmpty()) throw GitException("No .patch or .diff files in this ZIP.")
        val joined = ByteArrayOutputStream()
        found.values.forEach { joined.write(it); if (it.lastOrNull() != '\n'.code.toByte()) joined.write('\n'.code) }
        return joined.toByteArray()
    }
}
