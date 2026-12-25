package io.github.abrahamny.gitter.core.git

import org.junit.Assert.assertEquals
import org.junit.Test

class HeadRefTest {
    @Test fun branch() = assertEquals("On branch feature/x", HeadRef.describe("ref: refs/heads/feature/x\n"))
    @Test fun detached() = assertEquals("Detached at aaaaaaa", HeadRef.describe("a".repeat(40)))
    @Test fun invalid() = assertEquals("Unrecognized HEAD", HeadRef.describe("junk"))
}
