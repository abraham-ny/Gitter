package io.github.abrahamny.gitter.core.git

import org.junit.Assert.assertEquals
import org.junit.Test

class PatchTest {
    @Test fun reversingTwiceRestoresTheDiff() {
        val diff = "diff --git a/a b/a\n--- a/a\n+++ b/a\n@@ -1,2 +1,3 @@\n-one\n+uno\n+dos\n two\n"
        val once = Patch(diff.toByteArray()).reversed()
        assertEquals(true, "@@ -1,3 +1,2 @@" in once.text)
        assertEquals(2, once.reversed().text.lines().count { it == "+uno" || it == "+dos" })
    }
}
