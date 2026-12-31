package com.bydmate.app.ui.trips

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class NiceStepTest {
    @Test
    fun `steps are round numbers that leave little empty space above the bars`() {
        assertEquals(5.0, niceStep(19.8), 1e-9)
        assertEquals(10.0, niceStep(36.0), 1e-9)
        assertEquals(0.5, niceStep(1.7), 1e-9)
        assertEquals(1.0, niceStep(0.0), 1e-9)
        for (max in listOf(0.3, 1.0, 7.0, 21.4, 63.0, 155.0, 940.0)) {
            val step = niceStep(max)
            val lines = ceil(max / step).toInt()
            assertTrue("$max gives $lines lines", lines in 2..4)
        }
    }
}
