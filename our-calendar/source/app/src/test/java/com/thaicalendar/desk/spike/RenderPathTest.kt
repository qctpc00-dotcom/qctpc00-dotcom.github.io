package com.thaicalendar.desk.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class RenderPathTest {

    @Test
    fun `API 28 defaults to Canvas`() {
        assertEquals(RenderPath.CANVAS, RenderPath.defaultFor(28))
    }

    @Test
    fun `API 29 and above default to Ink`() {
        assertEquals(RenderPath.INK, RenderPath.defaultFor(29))
        assertEquals(RenderPath.INK, RenderPath.defaultFor(35))
        assertEquals(RenderPath.INK, RenderPath.defaultFor(37))
    }

    @Test
    fun `Canvas label`() {
        assertEquals("Canvas + prediction", RenderPath.CANVAS.label(28))
        assertEquals("Canvas + prediction", RenderPath.CANVAS.label(35))
    }

    @Test
    fun `Ink label on API 29+ says front-buffer`() {
        assertEquals("Ink · front-buffer", RenderPath.INK.label(29))
        assertEquals("Ink · front-buffer", RenderPath.INK.label(35))
    }

    @Test
    fun `Ink label on API 28 says no front-buffer`() {
        assertEquals("Ink · ไม่มี front-buffer", RenderPath.INK.label(28))
    }

    @Test
    fun `toggle switches between the two paths`() {
        assertEquals(RenderPath.CANVAS, RenderPath.INK.toggled())
        assertEquals(RenderPath.INK, RenderPath.CANVAS.toggled())
    }
}
