package io.github.abrahamny.gitter.core.git

import org.junit.Assert.assertEquals
import org.junit.Test

class DiffTextTest {
    private val rows = DiffText.rows("diff --git a/a b/a\n--- a/a\n+++ b/a\n@@ -1,2 +1,2 @@\n-val x = 1\n+val x = 2\n same\n")

    @Test fun pairsChangedLines() {
        assertEquals(8..8, rows[4].left?.changed)
        assertEquals("val x = 2", rows[4].right?.text)
    }

    @Test fun unifiedKeepsOrder() = assertEquals("hhh@-+ ",
        DiffText.unified(rows).joinToString("") { it.kind.toString() })

    @Test fun findsTokens() = assertEquals(listOf(Token.KEYWORD, Token.STRING, Token.COMMENT),
        DiffText.tokens("val a = \"b\" // c").map { it.second })
}
