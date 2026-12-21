package com.thaicalendar.desk.spike

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeWidthTest {
    private val density = 2f

    @Test
    fun `finger width is constant regardless of pressure`() {
        val a = strokeWidthPx(InputTool.FINGER, 0.1f, density)
        val b = strokeWidthPx(InputTool.FINGER, 0.9f, density)
        assertEquals(a, b, 0f)
        assertEquals(FINGER_WIDTH_DP * density, a, 0.001f)
    }

    @Test
    fun `pen width grows with pressure`() {
        val light = strokeWidthPx(InputTool.STYLUS, 0.1f, density)
        val hard = strokeWidthPx(InputTool.STYLUS, 1.0f, density)
        assertTrue(hard > light)
        assertEquals(PEN_MAX_WIDTH_DP * density, hard, 0.001f)
    }

    @Test
    fun `pen pressure is clamped`() {
        assertEquals(
            strokeWidthPx(InputTool.STYLUS, 1f, density),
            strokeWidthPx(InputTool.STYLUS, 3f, density),
            0f,
        )
        assertTrue(strokeWidthPx(InputTool.STYLUS, 0f, density) > 0f)
    }
}
