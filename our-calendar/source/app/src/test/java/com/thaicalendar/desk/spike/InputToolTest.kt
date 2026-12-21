package com.thaicalendar.desk.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class InputToolTest {
    @Test
    fun `maps MotionEvent tool types`() {
        assertEquals(InputTool.FINGER, InputTool.fromToolType(1)) // TOOL_TYPE_FINGER
        assertEquals(InputTool.STYLUS, InputTool.fromToolType(2)) // TOOL_TYPE_STYLUS
        assertEquals(InputTool.OTHER, InputTool.fromToolType(3)) // TOOL_TYPE_MOUSE
        assertEquals(InputTool.ERASER, InputTool.fromToolType(4)) // TOOL_TYPE_ERASER
        assertEquals(InputTool.OTHER, InputTool.fromToolType(0)) // UNKNOWN
    }
}
