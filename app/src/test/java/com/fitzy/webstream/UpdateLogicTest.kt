package com.fitzy.webstream

import com.fitzy.webstream.network.UpdateLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    @Test fun newerPatchMinorMajor() {
        assertTrue(UpdateLogic.isNewer("0.1.0", "v0.1.1"))
        assertTrue(UpdateLogic.isNewer("0.1.9", "0.2.0"))
        assertTrue(UpdateLogic.isNewer("0.9.9", "v1.0"))
    }

    @Test fun sameOrOlderIsNotNewer() {
        assertFalse(UpdateLogic.isNewer("0.1.0", "v0.1.0"))
        assertFalse(UpdateLogic.isNewer("0.1.0", "0.1"))
        assertFalse(UpdateLogic.isNewer("1.2.0", "v1.1.9"))
    }

    @Test fun numericNotLexicographic() { assertTrue(UpdateLogic.isNewer("0.9.0", "0.10.0")) }

    @Test fun suffixesIgnored() { assertEquals(listOf(1, 2, 3), UpdateLogic.parts("v1.2.3-beta+5")) }
}
