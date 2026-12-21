package com.thaicalendar.ink

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CellFrameTest {

    @Test
    fun goldenCoordinateAndWidthVectorsMatchExactly() {
        val text = requireNotNull(
            javaClass.getResourceAsStream("/golden/cell-frame-golden.json")
        ) { "Missing golden/cell-frame-golden.json" }.bufferedReader().use { it.readText() }
        val root = Json.parseToJsonElement(text).jsonObject

        for (caseEl in root["coordinateCases"]!!.jsonArray) {
            val c = caseEl.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val date = c["date"]!!.jsonPrimitive.content
            val expectedRows = c["expectedRows"]!!.jsonPrimitive.int
            assertEquals("$name: rows", expectedRows, CellFrame.rowsInMonth(date))

            val srcCell = c["sourceCell"]!!.jsonObject
            val srcFrame = CellFrame.forDate(
                dateIso = date,
                cellWidth = srcCell["widthDp"]!!.jsonPrimitive.double,
                cellHeight = srcCell["heightDp"]!!.jsonPrimitive.double,
            )
            val srcPt = c["sourcePointDp"]!!.jsonObject
            val u = srcFrame.toU(
                srcPt["x"]!!.jsonPrimitive.double,
                srcPt["y"]!!.jsonPrimitive.double,
            )
            val expU = c["expectedU"]!!.jsonObject
            assertEquals("$name: u.x", expU["x"]!!.jsonPrimitive.int, u.x)
            assertEquals("$name: u.y", expU["y"]!!.jsonPrimitive.int, u.y)

            val dstCell = c["targetCell"]!!.jsonObject
            val dstFrame = CellFrame.forDate(
                dateIso = date,
                cellWidth = dstCell["widthDp"]!!.jsonPrimitive.double,
                cellHeight = dstCell["heightDp"]!!.jsonPrimitive.double,
            )
            val mapped = dstFrame.fromU(u)
            val expDst = c["expectedTargetDp"]!!.jsonObject
            val tol = c["targetToleranceDp"]!!.jsonPrimitive.double
            assertEquals("$name: target.x", expDst["x"]!!.jsonPrimitive.double, mapped.x, tol)
            assertEquals("$name: target.y", expDst["y"]!!.jsonPrimitive.double, mapped.y, tol)
        }

        for (caseEl in root["widthCases"]!!.jsonArray) {
            val c = caseEl.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val date = c["date"]!!.jsonPrimitive.content
            val writeCell = c["writeCell"]!!.jsonObject
            val writeFrame = CellFrame.forDate(
                dateIso = date,
                cellWidth = writeCell["widthDp"]!!.jsonPrimitive.double,
                cellHeight = writeCell["heightDp"]!!.jsonPrimitive.double,
            )
            val widthU = writeFrame.widthToU(c["writeWidthDp"]!!.jsonPrimitive.double)
            assertEquals("$name: widthU", c["expectedWidthU"]!!.jsonPrimitive.int, widthU)

            val monthCell = c["monthCell"]!!.jsonObject
            val monthFrame = CellFrame.forDate(
                dateIso = date,
                cellWidth = monthCell["widthDp"]!!.jsonPrimitive.double,
                cellHeight = monthCell["heightDp"]!!.jsonPrimitive.double,
            )
            val tol = c["toleranceDp"]!!.jsonPrimitive.double
            assertEquals(
                "$name: monthDisplayDp",
                c["expectedMonthDisplayDp"]!!.jsonPrimitive.double,
                monthFrame.monthViewDisplayWidthDp(widthU),
                tol,
            )
            assertEquals(
                "$name: daySheetDisplayDp",
                c["expectedDaySheetDisplayDp"]!!.jsonPrimitive.double,
                writeFrame.daySheetDisplayWidth(widthU),
                tol,
            )
        }
    }

    @Test
    fun rowsInMonthHandles4_5_6RowsAndLeapYear() {
        // Feb 2026: Sun Feb 1, 28 days -> 4 rows
        assertEquals(4, CellFrame.rowsInMonth(2026, 2))
        // Feb 2024 (leap): Thu Feb 1, 29 days -> 4 + 29 = 33 cells -> 5 rows
        assertEquals(5, CellFrame.rowsInMonth(2024, 2))
        // Dec 2026: Tue Dec 1, 31 days -> 2 + 31 = 33 cells -> 5 rows
        assertEquals(5, CellFrame.rowsInMonth(LocalDate.of(2026, 12, 10)))
        // Jan 2027: Fri Jan 1, 31 days -> 5 + 31 = 36 cells -> 6 rows
        assertEquals(6, CellFrame.rowsInMonth(2027, 1))
        // Aug 2026: Sat Aug 1, 31 days -> 6 + 31 = 37 cells -> 6 rows
        assertEquals(6, CellFrame.rowsInMonth(2026, 8))
    }

    @Test
    fun anchorsBottomCenterWithoutDistortionOnWideAndTallCells() {
        // 5-row frame is 10000 x 8000 (aspect 1.25).
        // Wide cell: 200 x 80 -> limited by height (scale = 0.01), frame is 100 x 80, centered X (ox=50), bottom Y (oy=0)
        val wide = CellFrame(rows = 5, cellWidth = 200.0, cellHeight = 80.0)
        assertEquals(0.01, wide.scale, 1e-9)
        assertEquals(50.0, wide.originX, 1e-9)
        assertEquals(0.0, wide.originY, 1e-9)

        // Tall cell (like 4:3): 100 x 120 -> limited by width (scale = 0.01), frame is 100 x 80, ox=0, bottom-aligned oy=40
        val tall = CellFrame(rows = 5, cellWidth = 100.0, cellHeight = 120.0)
        assertEquals(0.01, tall.scale, 1e-9)
        assertEquals(0.0, tall.originX, 1e-9)
        assertEquals(40.0, tall.originY, 1e-9)
        assertEquals(CellPoint(0.0, 120.0), tall.fromU(0, 8000))
    }

    @Test
    fun preservesNegativeAndOvershootCoordinatesRoundTrip() {
        val frame = CellFrame(rows = 5, cellWidth = 122.57, cellHeight = 98.0)
        val outside = UPoint(-2500, -1200)
        val cellPt = frame.fromU(outside)
        assertEquals(outside, frame.toU(cellPt.x, cellPt.y))
    }

    @Test
    fun monthViewWidthPxApplies1_25DpFloorAtGivenDensity() {
        val framePx = CellFrame(rows = 5, cellWidth = 245.14, cellHeight = 196.0) // density 2.0 Kindle
        // 46u at scale=0.0245 -> 1.127px < 1.25*2 = 2.5px -> clamped to 2.5px
        assertEquals(2.5, framePx.monthViewDisplayWidthPx(46, density = 2.0), 1e-6)
        // 245u at scale=0.0245 -> 6.0025px > 2.5px -> kept
        assertEquals(245 * framePx.scale, framePx.monthViewDisplayWidthPx(245, density = 2.0), 1e-6)
    }

    @Test
    fun frameWidthUmCalculatesMicronsOrZeroWhenUnknown() {
        // 1 inch at 160 xdpi = 25,400 um
        assertEquals(25_400, CellFrame.frameWidthUm(frameWidthPx = 160.0, xdpi = 160.0))
        assertEquals(0, CellFrame.frameWidthUm(frameWidthPx = 160.0, xdpi = 0.0))
        assertEquals(0, CellFrame.frameWidthUm(frameWidthPx = 0.0, xdpi = 160.0))
    }

    @Test
    fun equalsHashCodeToStringAndRejectsSubnormalScaleUnderflow() {
        val a = CellFrame(rows = 5, cellWidth = 122.57, cellHeight = 98.0)
        val b = CellFrame(rows = 5, cellWidth = 122.57, cellHeight = 98.0)
        val c = CellFrame(rows = 6, cellWidth = 122.57, cellHeight = 98.0)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals("CellFrame(rows=5, cellWidth=122.57, cellHeight=98.0)", a.toString())
        org.junit.Assert.assertNotEquals(a, c)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            CellFrame(rows = 5, cellWidth = Double.MIN_VALUE, cellHeight = 98.0)
        }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            CellFrame(rows = 5, cellWidth = 122.57, cellHeight = Double.MIN_VALUE)
        }
    }
}
