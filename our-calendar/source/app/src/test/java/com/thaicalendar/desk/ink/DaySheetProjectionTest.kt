package com.thaicalendar.desk.ink

import com.thaicalendar.desk.month.fitAspectRatio
import com.thaicalendar.desk.month.writingStripTopRatio
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 1.8-UNIT-002: ทดสอบการแปลงพิกัด ความหนา และเส้นเลยช่องระหว่าง `day-sheet` กับหน้าเดือน (`ink-data-format.md`):
 * - เขียนใน `day-sheet` แล้วย่อกลับหน้าเดือน → ตำแหน่งสัมพันธ์กับช่องวันตรงกันทุกแถว (4/5/6)
 * - `daySheetDisplayWidth` ไม่บังคับขั้นต่ำ `1.25dp` ต่างจากหน้าเดือนที่บังคับขั้นต่ำ `1.25dp`
 * - เส้นเลยช่องจากหน้าเดือนยังคงจุดนอกกรอบในข้อมูล (ไม่ตัดทิ้ง)
 * - `fitAspectRatio` คงสัดส่วน `cellWidth / cellHeight` พอดี
 * - `EraserHitTester.buildForSingleCell` โดนเฉพาะเส้นของวันนั้นโดยไม่บังคับขั้นต่ำ 1.25dp
 */
class DaySheetProjectionTest {

    private val dec10 = LocalDate.of(2026, 12, 10) // 5 rows
    private val feb10 = LocalDate.of(2026, 2, 10)  // 4 rows
    private val may10 = LocalDate.of(2026, 5, 10)  // 6 rows

    @Test
    fun strokeWrittenInDaySheet_projectsToExactRelativePositionInMonthCell() {
        val density = 2f
        for (date in listOf(feb10, dec10, may10)) {
            val cellW = 244.0 // 122dp @ 2x
            val cellH = if (CellFrame.rowsInMonth(date) == 6) 164.0 else 196.0
            val aspect = (cellW / cellH).toFloat()
            val (padW, padH) = fitAspectRatio(1300f, 1040f, aspect)

            val padFrame = CellFrame.forDate(date, padW.toDouble(), padH.toDouble())
            val cellFrame = CellFrame.forDate(date, cellW, cellH)

            // เขียนที่ 30% กว้าง, 80% สูง (ในแถบจด) บน day-sheet
            val padX = padW * 0.30
            val padY = padH * 0.80
            val u = padFrame.toU(padX, padY)
            val cellPt = cellFrame.fromU(u)

            assertEquals("X ratio mismatch for $date", 0.30, cellPt.x / cellW, 0.005)
            assertEquals("Y ratio mismatch for $date", 0.80, cellPt.y / cellH, 0.005)
        }
    }

    @Test
    fun daySheetDisplayWidth_hasNo125dpFloor_unlikeMonthView() {
        val density = 2.0
        val cellFrame = CellFrame.forDate(dec10, 244.0, 196.0)
        val padFrame = CellFrame.forDate(dec10, 1220.0, 980.0)

        // เส้นบางมาก (widthU = 10 → 0.244px ในช่องวัน, 1.22px ใน day-sheet)
        val monthWidthPx = cellFrame.monthViewDisplayWidthPx(10, density)
        val daySheetWidthPx = padFrame.daySheetDisplayWidth(10)

        assertEquals(CellFrame.MONTH_VIEW_MIN_STROKE_WIDTH_DP * density, monthWidthPx, 0.001)
        assertEquals(10.0 * padFrame.scale, daySheetWidthPx, 0.001)
        assertTrue(daySheetWidthPx < CellFrame.MONTH_VIEW_MIN_STROKE_WIDTH_DP * density)
    }

    @Test
    fun outOfBoundsPointsFromMonthDrag_arePreservedVerbatimWhenProjectedInDaySheet() {
        val padFrame = CellFrame.forDate(dec10, 1220.0, 980.0)
        val overflowPoint = StrokePoint(x = 14_500, y = 4_000, p = 500, t = 20)
        val projected = padFrame.fromU(overflowPoint.x, overflowPoint.y)

        // พิกัดนอกกรอบอยู่เลยขอบขวาของแผ่น (Canvas clip ตอนวาด ไม่ตัดจุดทิ้งในข้อมูล)
        assertTrue(projected.x > 1220.0)
        assertEquals(14_500, overflowPoint.x)
    }

    @Test
    fun fitAspectRatio_preservesCellAspectRatioWithinBounds() {
        val ratio = 122f / 98f
        val (w, h) = fitAspectRatio(650f, 520f, ratio)
        assertTrue(w <= 650.01f && h <= 520.01f)
        assertEquals(ratio, w / h, 0.001f)
    }

    @Test
    fun writingStripTopRatio_isReasonableAcross4To6Rows() {
        for (rows in 4..6) {
            val rCompact = writingStripTopRatio(CalendarMetrics.Compact, rows, true, if (rows == 6) 164f else 196f, 2f)
            val rRegular = writingStripTopRatio(CalendarMetrics.Regular, rows, true, if (rows == 6) 182f else 218f, 2f)
            assertTrue("compact rows=$rows ratio=$rCompact", rCompact in 0.45f..0.85f)
            assertTrue("regular rows=$rows ratio=$rRegular", rRegular in 0.45f..0.85f)
        }
    }

    @Test
    fun eraserHitTester_buildForSingleCell_hitsOnlyTargetDateAndIgnoresOtherDates() {
        val surface = DaySheetSurfaceLayout.forDate(dec10, 1000f, 800f, density = 2f)
        val uCenter = surface.placement.cellFrame.toU(500.0, 400.0)
        val strokeDay10 = InkStroke(
            id = "s10",
            v = 1,
            date = dec10.toString(),
            tool = InkTool.FINGER.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 100,
            frameWidthUm = 0,
            points = listOf(StrokePoint(uCenter.x, uCenter.y, 500, 0)),
            author = "",
            deviceId = "d",
            createdAt = 1L,
        )
        val strokeDay11 = strokeDay10.copy(id = "s11", date = "2026-12-11")

        val tester = EraserHitTester.buildForSingleCell(surface.placement, listOf(strokeDay10, strokeDay11), minDisplayWidthPx = 0f)
        assertEquals(1, tester.strokeCount)

        val hits = ArrayList<String>()
        tester.collectHits(495f, 400f, 505f, 400f, 24f, emptySet(), hits)
        assertEquals(listOf("s10"), hits)
    }

    @Test
    fun singleCellRouter_recordsDaySheetWidths_erases_preemptsFinger_andRejectsOutOfBounds() {
        val density = 2f
        val surface = DaySheetSurfaceLayout.forDate(dec10, 1000f, 800f, density = density)
        var mode = ToolMode.PEN
        val strokes = mutableListOf<InkStroke>()
        val router = MonthInkGestureRouter(
            palmFilter = PalmRejectionFilter(palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density),
            toolModeProvider = { mode },
            strokesProvider = { strokes.toList() },
            epochMillisProvider = { 1_700_000_000_000L },
            widthConfig = MonthInkDefaults.DAY_SHEET_WIDTH_CONFIG,
            disambiguator = null,
        )

        // 1. Out-of-bounds DOWN → Ignored
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDownSingleCell(surface, 0, InputTool.FINGER, -5f, 100f, 1f, 20f, 10L),
        )
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDownSingleCell(surface, 0, InputTool.FINGER, 1005f, 100f, 1f, 20f, 20L),
        )

        // 2. Finger 6dp widthU
        assertTrue(router.onPointerDownSingleCell(surface, 0, InputTool.FINGER, 200f, 500f, 1f, 20f, 100L) is MonthInkGestureRouter.DownOutcome.Started)
        val fingerUp = router.onPointerUp(0, 300f, 500f, 1f, 150L) as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(surface.placement.cellFrame.widthToU((6.0f * density).toDouble()), fingerUp.draft.widthU)
        strokes.add(fingerUp.previewStroke)

        // 3. Stylus preempts finger → records stylus 8dp widthU
        assertTrue(router.onPointerDownSingleCell(surface, 1, InputTool.FINGER, 400f, 500f, 1f, 20f, 200L) is MonthInkGestureRouter.DownOutcome.Started)
        val preempt = router.onPointerDownSingleCell(surface, 2, InputTool.STYLUS, 450f, 500f, 0.8f, 5f, 220L)
        assertTrue(preempt is MonthInkGestureRouter.DownOutcome.Started)
        assertEquals(1, (preempt as MonthInkGestureRouter.DownOutcome.Started).canceledPointerId)
        val stylusUp = router.onPointerUp(2, 550f, 500f, 0.8f, 260L) as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(surface.placement.cellFrame.widthToU((8.0f * density).toDouble()), stylusUp.draft.widthU)

        // 4. Single-cell erase hits finger stroke
        mode = ToolMode.ERASER
        val eDown = router.onPointerDownSingleCell(surface, 3, InputTool.STYLUS, 250f, 500f, 0.5f, 5f, 400L)
        assertTrue(eDown is MonthInkGestureRouter.DownOutcome.EraseStarted)
        val eUp = router.onPointerUp(3, 260f, 500f, 0.5f, 450L) as MonthInkGestureRouter.UpOutcome.EraseFinished
        assertEquals(listOf(fingerUp.previewStroke.id), eUp.strokeIds)
        assertFalse(router.isDrawingInProgress)
    }
}
