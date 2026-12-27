package io.github.abrahamny.gitter.core.git

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConflictsTest {
    private val text = "a\n<<<<<<< HEAD\nb\n=======\nc\n>>>>>>> x\nd"

    @Test fun choosesEachSide() {
        val parts = Conflicts.parse(text)!!
        assertEquals("a\nb\nd", Conflicts.join(parts, listOf(Side.OURS)))
        assertEquals("a\nc\nd", Conflicts.join(parts, listOf(Side.THEIRS)))
        assertEquals("a\nb\nc\nd", Conflicts.join(parts, listOf(Side.BOTH)))
    }

    @Test fun rejectsUnclosedMarkers() = assertNull(Conflicts.parse("<<<<<<< HEAD\nb\n"))
}
