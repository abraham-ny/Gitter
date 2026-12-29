package io.github.abrahamny.gitter.core.git

/** One side of a diff line. [kind] is ' ', '+', '-', '@' or 'h' (file header). */
data class Cell(val text: String, val kind: Char, val changed: IntRange? = null)

/** A split-view row. Unchanged lines have the same cell on both sides. */
data class DiffRow(val left: Cell?, val right: Cell?)

enum class Token { COMMENT, STRING, NUMBER, KEYWORD }

object DiffText {
    fun rows(patch: String): List<DiffRow> {
        val rows = mutableListOf<DiffRow>()
        val removed = mutableListOf<String>()
        val added = mutableListOf<String>()
        var inHunk = false
        fun flush() {
            for (i in 0 until maxOf(removed.size, added.size)) {
                val a = removed.getOrNull(i)
                val b = added.getOrNull(i)
                var start = 0
                var end = 0
                if (a != null && b != null) {
                    while (start < minOf(a.length, b.length) && a[start] == b[start]) start++
                    while (end < minOf(a.length, b.length) - start && a[a.length - 1 - end] == b[b.length - 1 - end]) end++
                }
                // Highlight only when the two lines really share something.
                fun mark(s: String) = if (start + end == 0) null else start until s.length - end
                rows.add(DiffRow(a?.let { Cell(it, '-', mark(it)) }, b?.let { Cell(it, '+', mark(it)) }))
            }
            removed.clear()
            added.clear()
        }
        for (line in patch.removeSuffix("\n").split("\n")) {
            if (line.startsWith("diff --git")) inHunk = false
            when {
                line.startsWith("@@") -> { flush(); inHunk = true; Cell(line, '@').let { rows.add(DiffRow(it, it)) } }
                inHunk && line.startsWith("-") -> removed.add(line.drop(1))
                inHunk && line.startsWith("+") -> added.add(line.drop(1))
                else -> {
                    flush()
                    val cell = if (inHunk) Cell(line.drop(1), ' ') else Cell(line, 'h')
                    rows.add(DiffRow(cell, cell))
                }
            }
        }
        flush()
        return rows
    }

    /** Back to one column: each block of changes lists removals before additions. */
    fun unified(rows: List<DiffRow>): List<Cell> {
        val cells = mutableListOf<Cell>()
        val later = mutableListOf<Cell>()
        for (row in rows) {
            if (row.left != null && row.left === row.right) {
                cells.addAll(later)
                later.clear()
                cells.add(row.left)
            } else {
                row.left?.let { cells.add(it) }
                row.right?.let { later.add(it) }
            }
        }
        return cells + later
    }

    private val syntax = Regex(
        """(//.*|(?<!\S)# .*)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|\b(\d+(?:\.\d+)?)\b|""" +
            """\b(abstract|as|async|await|break|case|catch|class|const|continue|data|def|default|do|else|enum|extends|""" +
            """false|final|finally|for|from|fun|func|function|if|implements|import|in|interface|is|let|new|nil|null|""" +
            """object|override|package|private|protected|public|return|static|struct|super|switch|this|throw|true|""" +
            """try|type|val|var|void|when|while)\b""",
    )

    fun tokens(line: String): List<Pair<IntRange, Token>> =
        if (line.length > 500) emptyList()
        else syntax.findAll(line).map { m ->
            m.range to Token.values()[(1..4).first { m.groups[it] != null } - 1]
        }.toList()
}
