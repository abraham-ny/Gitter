package io.github.abrahamny.gitter.core.git

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionsTest {
    @Test fun comparesNumbersNotText() {
        assertTrue(Versions.isNewer("v0.10.0", "0.9.0"))
        assertFalse(Versions.isNewer("v0.1.0", "0.1.0"))
        assertFalse(Versions.isNewer("build-23", "0.1.0"))
    }
}
