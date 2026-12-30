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

    /** The same change backwards, built by swapping the two sides of the diff. */
    fun reversed(): Patch {
        val source = bytes.toString(Charsets.ISO_8859_1)
        if ("\nGIT binary patch" in source || "\nBinary files " in source) {
            throw GitException("Patches with binary files can't be reversed.")
        }
        val lines = source.split("\n")
        val start = lines.indexOfFirst { it.startsWith("diff --git ") || it.startsWith("--- ") }
        if (start < 0) throw GitException("No file changes were found in this patch.")
        val out = StringBuilder()
        fun emit(line: String) { out.append(line).append('\n') }
        fun flip(path: String, from: String, to: String) = if (path.startsWith(from)) to + path.drop(2) else path
        val header = Regex("^@@ -(\\d+)(,(\\d+))? \\+(\\d+)(,(\\d+))? @@(.*)$")
        var old = 0
        var new = 0
        var held = ""
        for (line in lines.drop(start)) {
            if (old > 0 || new > 0 || line.startsWith("\\")) {
                when (line.firstOrNull()) {
                    '+' -> { new--; emit("-" + line.drop(1)) }
                    '-' -> { old--; emit("+" + line.drop(1)) }
                    '\\' -> emit(line)
                    else -> { old--; new--; emit(line) }
                }
                continue
            }
            val hunk = header.find(line)
            when {
                hunk != null -> {
                    val g = hunk.groupValues // 1..3 old start/count, 4..6 new start/count, 7 the rest
                    old = g[3].ifEmpty { "1" }.toInt()
                    new = g[6].ifEmpty { "1" }.toInt()
                    emit("@@ -" + g[4] + g[5] + " +" + g[1] + g[2] + " @@" + g[7])
                }
                line.startsWith("diff --git ") -> {
                    val names = line.removePrefix("diff --git a/")
                    val cut = names.indexOf(" b/")
                    emit("diff --git a/" + names.substring(cut + 3) + " b/" + names.substring(0, cut))
                }
                line.startsWith("--- ") -> held = line.drop(4)
                line.startsWith("+++ ") -> {
                    emit("--- " + flip(line.drop(4), "b/", "a/"))
                    emit("+++ " + flip(held, "a/", "b/"))
                }
                line.startsWith("new file mode") -> emit("deleted" + line.drop(3))
                line.startsWith("deleted file mode") -> emit("new" + line.drop(7))
                line.startsWith("rename from ") -> held = line.drop(12)
                line.startsWith("rename to ") -> { emit("rename from " + line.drop(10)); emit("rename to $held") }
                line.startsWith("old mode ") -> held = line.drop(9)
                line.startsWith("new mode ") -> { emit("old mode " + line.drop(9)); emit("new mode $held") }
                line.startsWith("index ") -> {
                    val parts = line.drop(6).split(' ')
                    val ids = parts[0].split("..")
                    emit("index " + ids.reversed().joinToString("..") + parts.drop(1).joinToString("") { " $it" })
                }
                line == "-- " -> break
                line.isNotEmpty() -> emit(line)
            }
        }
        return Patch(out.toString().toByteArray(Charsets.ISO_8859_1))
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
