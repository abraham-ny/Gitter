package io.github.abrahamny.gitter.core.git

import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** A patch file plus whatever mail-style metadata it carries. Plain diffs have none. */
class Patch(val bytes: ByteArray) {
    companion object {
        /** A format-patch file can hold several mails, one per commit. Bytes are kept exactly. */
        fun split(bytes: ByteArray): List<Patch> = bytes.toString(Charsets.ISO_8859_1)
            .split(Regex("(?m)^(?=From [0-9a-f]{40} )")).filter { it.isNotBlank() }
            .map { Patch(it.toByteArray(Charsets.ISO_8859_1)) }
    }

    val text = bytes.toString(Charsets.UTF_8)
    private val header = text.substringBefore("\n\n").replace(Regex("\r?\n[ \t]+"), " ")
    private fun field(name: String) =
        header.lineSequence().firstOrNull { it.startsWith("$name: ") }?.substringAfter(": ")?.trim().orEmpty()

    private val from = decode(field("From"))
    val author = from.substringBefore('<').trim().trim('"')
    val email = from.substringAfter('<', "").substringBefore('>')
    val date = field("Date")
    val message: String = decode(field("Subject")).replace(Regex("^\\[PATCH[^]]*]\\s*"), "").let { subject ->
        if (subject.isEmpty()) "" else {
            // The description ends at the "---" line, which is the first line when there is none.
            val body = text.replace("\r\n", "\n").substringAfter("\n\n", "")
                .split(Regex("(?m)^(---$|diff --git )"), 2).first().trim()
            if (body.isEmpty()) subject else "$subject\n\n$body"
        }
    }
    val commitCount = Regex("(?m)^From [0-9a-f]{40} ").findAll(text).count()
    val time: OffsetDateTime? =
        runCatching { OffsetDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME) }.getOrNull()

    /** RFC 2047 words, as git writes for non-ASCII names and subjects. */
    private fun decode(value: String) = Regex("=\\?(?i:utf-8)\\?[qQ]\\?(.*?)\\?=(\\s+(?==\\?))?").replace(value) {
        val raw = it.groupValues[1].replace('_', ' ')
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < raw.length) {
            val hex = if (raw[i] == '=' && i + 2 < raw.length) raw.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) { out.write(hex); i += 3 } else { out.write(raw[i].code); i++ }
        }
        out.toString("UTF-8")
    }
}
