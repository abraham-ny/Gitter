package io.github.abrahamny.gitter.core.git

enum class Side { OURS, THEIRS, BOTH }

/** Plain text has [theirs] == null; a conflict holds both versions. */
data class Part(val ours: String, val theirs: String? = null)

object Conflicts {
    /** Splits a file with conflict markers, keeping every line ending. Null if the markers are unbalanced. */
    fun parse(text: String): List<Part>? {
        val parts = mutableListOf<Part>()
        val first = StringBuilder()
        val second = StringBuilder()
        var state = 0
        for (line in text.split(Regex("(?<=\n)"))) {
            val bare = line.trimEnd('\r', '\n')
            when {
                state == 0 && bare.startsWith("<<<<<<< ") -> {
                    if (first.isNotEmpty()) parts.add(Part(first.toString()))
                    first.clear()
                    state = 1
                }
                state == 1 && bare == "=======" -> state = 2
                state == 2 && bare.startsWith(">>>>>>> ") -> {
                    parts.add(Part(first.toString(), second.toString()))
                    first.clear()
                    second.clear()
                    state = 0
                }
                state == 2 -> second.append(line)
                else -> first.append(line)
            }
        }
        if (state != 0) return null
        if (first.isNotEmpty()) parts.add(Part(first.toString()))
        return parts
    }

    /** [choices] has one entry per conflict, in order. */
    fun join(parts: List<Part>, choices: List<Side>): String {
        var next = 0
        return parts.joinToString("") { part ->
            if (part.theirs == null) part.ours else when (choices[next++]) {
                Side.OURS -> part.ours
                Side.THEIRS -> part.theirs
                Side.BOTH -> part.ours + part.theirs
            }
        }
    }
}
