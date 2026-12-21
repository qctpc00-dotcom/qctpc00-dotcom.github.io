package com.thaicalendar.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.format.DateTimeParseException

class StrokeRecorderTest {

    private val kindle5Rows = CellFrame(rows = 5, cellWidth = 858.0 / 7.0, cellHeight = 98.0)

    private fun newRecorder() = StrokeRecorder(
        date = "2026-12-10",
        cellFrame = kindle5Rows,
        tool = InkTool.STYLUS,
        color = 0xFF000000.toInt(),
        widthInCellUnits = 3.0,
        frameWidthUm = 35_000,
        deviceId = "dev-1",
    )

    @Test
    fun zeroPointsReturnsNull() {
        val recorder = newRecorder()
        assertNull(recorder.finish(createdAt = 1_700_000_000_000L))
    }

    @Test
    fun singleTapPointIsKeptAndRoundTripped() {
        val recorder = newRecorder()
        assertTrue(recorder.addPoint(10.0, 90.0, pressure = 0.6f, eventTimeMs = 5_000L))
        val stroke = recorder.finish(createdAt = 1_700_000_000_000L)
        assertNotNull(stroke)
        assertEquals(1, stroke!!.points.size)
        assertEquals(StrokePoint(x = 813, y = 7347, p = 600, t = 0), stroke.points[0])
        assertEquals(245, stroke.widthU)
        assertEquals(InkTool.STYLUS.code, stroke.tool)
    }

    @Test
    fun dropsDuplicateXYTAfterRoundingButKeepsSameXYAtLaterTime() {
        val recorder = newRecorder()
        // First point rounds to (813, 7347), t=0
        assertTrue(recorder.addPoint(10.0, 90.0, pressure = 0.5f, eventTimeMs = 1000L))
        // Tiny sub-unit jitter at the exact same timestamp -> rounds to same (813, 7347) and t=0 -> dropped
        assertFalse(recorder.addPoint(10.001, 90.001, pressure = 0.8f, eventTimeMs = 1000L))
        // Same (x, y) but later timestamp -> (x, y, t) is NOT duplicate -> kept
        assertTrue(recorder.addPoint(10.0, 90.0, pressure = 0.8f, eventTimeMs = 1010L))
        // Backward timestamp at same (x, y) -> clamped to t=10 -> matches prev (x, y, t) -> dropped
        assertFalse(recorder.addPoint(10.0, 90.0, pressure = 0.9f, eventTimeMs = 1005L))
        // Backward timestamp at DIFFERENT (x, y) -> clamped to t=10 -> monotonic t preserved and point kept
        assertTrue(recorder.addPoint(20.0, 90.0, pressure = 0.4f, eventTimeMs = 1005L))

        val stroke = recorder.finish(createdAt = 1_700_000_000_000L)!!
        assertEquals(3, stroke.points.size)
        assertEquals(0, stroke.points[0].t)
        assertEquals(10, stroke.points[1].t)
        assertEquals(10, stroke.points[2].t)
        assertEquals(800, stroke.points[1].p)
    }

    @Test
    fun clampsOutOfRangeAndNonFinitePressure() {
        val recorder = newRecorder()
        recorder.addPoint(10.0, 90.0, pressure = -0.5f, eventTimeMs = 100L)
        recorder.addPoint(20.0, 90.0, pressure = 1.8f, eventTimeMs = 110L)
        recorder.addPoint(30.0, 90.0, pressure = Float.NaN, eventTimeMs = 120L)

        val stroke = recorder.finish(createdAt = 1_700_000_000_000L)!!
        assertEquals(listOf(0, 1000, 0), stroke.points.map { it.p })
    }

    @Test
    fun cancelClearsPointsAndRejectsSubsequentCalls() {
        val recorder = newRecorder()
        recorder.addPoint(10.0, 90.0, pressure = 0.5f, eventTimeMs = 100L)
        assertEquals(1, recorder.pointCount)
        recorder.cancel()
        assertEquals(0, recorder.pointCount)

        assertThrows(IllegalStateException::class.java) {
            recorder.addPoint(20.0, 90.0, pressure = 0.5f, eventTimeMs = 110L)
        }
        assertThrows(IllegalStateException::class.java) {
            recorder.finish(createdAt = 1_700_000_000_000L)
        }
    }

    @Test
    fun doubleFinishAndAddPointAfterFinishThrowIllegalState() {
        val recorder = newRecorder()
        recorder.addPoint(10.0, 90.0, pressure = 0.5f, eventTimeMs = 100L)
        assertNotNull(recorder.finish(createdAt = 1_700_000_000_000L))

        assertThrows(IllegalStateException::class.java) {
            recorder.finish(createdAt = 1_700_000_000_000L)
        }
        assertThrows(IllegalStateException::class.java) {
            recorder.addPoint(20.0, 90.0, pressure = 0.5f, eventTimeMs = 110L)
        }
    }

    @Test
    fun validatesConstructorArgumentsEagerly() {
        assertThrows(IllegalArgumentException::class.java) {
            StrokeRecorder("2026/12/10", kindle5Rows, InkTool.STYLUS, 0, widthU = 100, deviceId = "dev-1")
        }
        assertThrows(DateTimeParseException::class.java) {
            StrokeRecorder("2026-02-30", kindle5Rows, InkTool.STYLUS, 0, widthU = 100, deviceId = "dev-1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StrokeRecorder("2026-12-10", kindle5Rows, InkTool.STYLUS, 0, widthU = 0, deviceId = "dev-1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StrokeRecorder("2026-12-10", kindle5Rows, InkTool.STYLUS, 0, widthU = 100, frameWidthUm = -1, deviceId = "dev-1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StrokeRecorder("2026-12-10", kindle5Rows, InkTool.STYLUS, 0, widthU = 100, deviceId = "   ")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StrokeRecorder("2026-12-10", kindle5Rows, InkTool.STYLUS, 0, widthU = 100, deviceId = "dev-1", page = -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            StrokeRecorder("2026-12-10", kindle5Rows, InkTool.STYLUS, 0, widthU = 100, deviceId = "dev-1", page = InkFormat.MAX_PAGES_PER_DAY)
        }
    }

    @Test
    fun recordsStrokeOnSpecifiedPage() {
        val recorder = StrokeRecorder(
            date = "2026-12-10",
            cellFrame = kindle5Rows,
            tool = InkTool.STYLUS,
            color = 0xFF000000.toInt(),
            widthInCellUnits = 3.0,
            deviceId = "dev-1",
            page = 9,
        )
        recorder.addPoint(10.0, 90.0, pressure = 0.5f, eventTimeMs = 100L)
        val stroke = recorder.finish(createdAt = 1_700_000_000_000L)!!
        assertEquals(9, stroke.page)
    }
}
