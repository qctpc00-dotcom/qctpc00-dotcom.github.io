package com.thaicalendar.desk.spike

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PalmRejectionFilterTest {

    private val threshold = 100f // px (= 40dp บนจอ 2.5x)
    private val normalFinger = 30f
    private fun filter() = PalmRejectionFilter(palmThresholdPx = threshold)

    @Test
    fun `finger only, never seen stylus, normal size - accepted`() {
        val f = filter()
        assertTrue(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 1_000))
    }

    @Test
    fun `palm larger than threshold - rejected`() {
        val f = filter()
        assertFalse(f.acceptDown(InputTool.FINGER, threshold + 1f, timeMs = 1_000))
    }

    /**
     * ค่าจริงจาก Kindle Fire HD 8 (KFONWI, density 213dpi = 1.33x) วัดด้วย getevent 2026-12-02:
     * นิ้วผู้ใหญ่ สูงสุด 87 px · ก้อนหลักของสันมือ ≥ 123 px
     * เกณฑ์เดิม 40dp (53 px) ตัดนิ้วผู้ใช้ทิ้งทั้งหมด
     */
    @Test
    fun `default threshold on Kindle - large adult finger accepted, palm rejected`() {
        val density = 213f / 160f
        val f = PalmRejectionFilter(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
        )
        assertTrue(f.acceptDown(InputTool.FINGER, 87f, timeMs = 1_000))
        assertFalse(f.isPalm(InputTool.FINGER, 87f))
        assertTrue(f.isPalm(InputTool.FINGER, 123f))
    }

    @Test
    fun `exactly at threshold - accepted`() {
        val f = filter()
        assertTrue(f.acceptDown(InputTool.FINGER, threshold, timeMs = 1_000))
    }

    @Test
    fun `finger growing into palm mid-stroke is detected`() {
        val f = filter()
        assertFalse(f.isPalm(InputTool.FINGER, normalFinger))
        assertTrue(f.isPalm(InputTool.FINGER, threshold + 50f))
    }

    @Test
    fun `stylus is always accepted even with large touchMajor`() {
        val f = filter()
        assertTrue(f.acceptDown(InputTool.STYLUS, threshold * 3, timeMs = 1_000))
        assertFalse(f.isPalm(InputTool.STYLUS, threshold * 3))
    }

    @Test
    fun `finger while stylus is down - rejected`() {
        val f = filter()
        assertTrue(f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_000))
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 1_100))
    }

    @Test
    fun `finger within 500ms after stylus lifted - rejected`() {
        val f = filter()
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_000)
        f.stylusUp(timeMs = 2_000)
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 2_000))
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 2_499))
    }

    @Test
    fun `finger 500ms or more after stylus lifted - accepted`() {
        val f = filter()
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_000)
        f.stylusUp(timeMs = 2_000)
        assertTrue(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 2_500))
        assertTrue(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 9_000))
    }

    @Test
    fun `eraser tip counts as stylus`() {
        val f = filter()
        assertTrue(f.acceptDown(InputTool.ERASER, 0f, timeMs = 1_000))
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 1_100))
        f.stylusUp(timeMs = 1_200)
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 1_300))
        assertTrue(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 1_700))
    }

    @Test
    fun `stylus still down if only one of two stylus pointers lifted`() {
        val f = filter()
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_000)
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_010)
        f.stylusUp(timeMs = 1_100)
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 5_000))
    }

    @Test
    fun `extra stylusUp does not go negative`() {
        val f = filter()
        f.stylusUp(timeMs = 1_000)
        f.stylusUp(timeMs = 1_000)
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 2_000)
        assertFalse(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 9_000))
    }

    @Test
    fun `reset clears stylus state`() {
        val f = filter()
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_000)
        f.reset()
        assertTrue(f.acceptDown(InputTool.FINGER, normalFinger, timeMs = 1_100))
    }

    @Test
    fun `isStylusActive reflects state`() {
        val f = filter()
        assertFalse(f.isStylusActive)
        f.acceptDown(InputTool.STYLUS, 0f, timeMs = 1_000)
        assertTrue(f.isStylusActive)
        f.stylusUp(timeMs = 1_100)
        assertFalse(f.isStylusActive)
    }
}
