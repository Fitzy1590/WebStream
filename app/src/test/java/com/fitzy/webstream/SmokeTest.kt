package com.fitzy.webstream

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun packageName() {
        assertEquals("com.fitzy.webstream", SmokeTest::class.java.`package`?.name)
    }
}
