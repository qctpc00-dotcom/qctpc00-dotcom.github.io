package com.thaicalendar.desk.ink

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * 1.8-UNIT-001: ทดสอบการแยกท่าทางในช่องวัน (R-002, A8, I/O Matrix Story 8):
 * - แตะสั้นบนเลขวันที่ (<600ms, ≤8dp) ในกรอบ ≥72×48dp → เปิด day-sheet ไม่เกิดจุดหมึก
 * - แตะสั้นบนเลขวันที่ขณะเลือกยางลบ → เปิด day-sheet (ไม่ลบเส้น); ลาก >8dp → ลบตามปกติ; แตะค้างกลางช่องไม่เปิดเมื่อเป็นยางลบ
 * - ลากเริ่มบนเลขวันที่ (>8dp) → เกิดเส้นตั้งแต่จุด DOWN แรก ไม่เปิด day-sheet แม้หยุดนิ่งกลางเส้น
 * - แตะสั้นกลางช่อง (นอกกรอบเลข, <600ms, ≤8dp) → บันทึกจุดหมึก 1 จุด ไม่เปิด day-sheet
 * - แตะค้างกลางช่อง (นิ่งใน 8dp ครบ 600ms) → ยกเลิกจุดหมึกชั่วคราว (ไม่บันทึก) เปิด day-sheet
 * - กันขยาย 1 วินาที (A8): ภายใน 1,000ms หลังยกปากกาในช่องเดิม → เขียน (ไม่เปิด day-sheet); ช่องอื่นเปิดได้ปกติ
 * - ช่องว่าง (empty-cell) และสันมือ (>75dp) → ไม่เปิด day-sheet
 */
class CellGestureDisambiguatorTest {

    private val engine = CalendarEngine()
    private val emptyHolidayProvider = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private val dec2026 = YearMonth.of(2026, 12)
    private val day10 = LocalDate.of(2026, 12, 10)
    private val day11 = LocalDate.of(2026, 12, 11)

    private fun layoutFor(
        month: YearMonth = dec2026,
        widthPx: Float = 1744f, // ~872dp @ 2x (Kindle-like compact left pane)
        heightPx: Float = 980f, // 5 rows * 196px (98dp)
        density: Float = 2f,
        metrics: CalendarMetrics = CalendarMetrics.Compact,
    ): MonthGridLayout {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = month,
            today = month.atDay(1),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = emptyHolidayProvider,
        )
        return MonthGridLayout(
            widthPx = widthPx,
            heightPx = heightPx,
            rowCount = state.rowCount,
            cells = state.cells,
            density = density,
            xdpi = 320f,
            metrics = metrics,
        )
    }

    private fun dayNumberCenter(layout: MonthGridLayout, date: LocalDate): Pair<Float, Float> {
        val placement = layout.placementsByDateIso().getValue(date.toString())
        val rect = layout.dayNumberRectFor(placement)
        return ((rect.left + rect.right) / 2f) to ((rect.top + rect.bottom) / 2f)
    }

    private fun writingStripCenter(layout: MonthGridLayout, date: LocalDate): Pair<Float, Float> {
        val placement = layout.placementsByDateIso().getValue(date.toString())
        return (placement.leftPx + layout.cellWidthPx * 0.5f) to (placement.topPx + layout.cellHeightPx * 0.85f)
    }

    private fun newRouter(
        density: Float = 2f,
        toolMode: () -> ToolMode = { ToolMode.PEN },
        strokes: () -> List<InkStroke> = { emptyList() },
        elapsedMs: () -> Long = { 10_000L },
    ): MonthInkGestureRouter = MonthInkGestureRouter(
        palmFilter = PalmRejectionFilter(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
        ),
        toolModeProvider = toolMode,
        strokesProvider = strokes,
        epochMillisProvider = { 1_700_000_000_000L },
        elapsedRealtimeMsProvider = elapsedMs,
        disambiguator = CellGestureDisambiguator(),
    )

    @Test
    fun dayNumberHitRect_meets72x48dpMinimumAndStaysInsideCellBounds() {
        val layout = layoutFor(density = 2f)
        val placement = layout.placementsByDateIso().getValue(day10.toString())
        val rect = layout.dayNumberRectFor(placement)
        assertTrue("width should be >= 72dp (144px), got ${rect.width}", rect.width >= 143.9f)
        assertTrue("height should be >= 48dp (96px), got ${rect.height}", rect.height >= 95.9f)
        assertTrue(rect.left >= placement.leftPx)
        assertTrue(rect.right <= placement.leftPx + layout.cellWidthPx)
        assertTrue(rect.top >= placement.topPx)
        assertTrue(rect.bottom <= placement.topPx + layout.cellHeightPx)
    }

    @Test
    fun shortTapOnDayNumber_opensDaySheetWithoutCreatingInkDot() {
        val layout = layoutFor()
        val router = newRouter()
        val (nx, ny) = dayNumberCenter(layout, day10)

        val down = router.onPointerDown(layout, 0, InputTool.FINGER, nx, ny, 1f, 20f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        assertFalse(router.isDrawingInProgress)

        val up = router.onPointerUp(0, nx + 2f, ny + 2f, 1f, 200L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.OpenDaySheet)
        assertEquals(day10, (up as MonthInkGestureRouter.UpOutcome.OpenDaySheet).date)
        assertFalse(router.isDrawingInProgress)
    }

    @Test
    fun dragStartingOnDayNumber_over8dp_commitsStrokeFromFirstDownAndDoesNotOpenDaySheet() {
        val layout = layoutFor(density = 2f) // slop = 16px
        val router = newRouter(density = 2f)
        val (nx, ny) = dayNumberCenter(layout, day10)

        val down = router.onPointerDown(layout, 0, InputTool.STYLUS, nx, ny, 0.7f, 5f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.PendingDayNumber)

        // ขยับ ≤ 8dp → ยังหน่วงอยู่
        val moveSmall = router.onPointerMove(0, listOf(TouchSample(nx + 10f, ny, 0.7f, 116L)), 5f)
        assertTrue(moveSmall is MonthInkGestureRouter.MoveOutcome.StillPendingDeferred)

        // ขยับ > 8dp (20px) → เริ่มเส้นตั้งแต่จุด DOWN แรก
        val moveBig = router.onPointerMove(0, listOf(TouchSample(nx + 20f, ny, 0.7f, 132L)), 5f)
        assertTrue(moveBig is MonthInkGestureRouter.MoveOutcome.DeferredStrokeStarted)
        val started = moveBig as MonthInkGestureRouter.MoveOutcome.DeferredStrokeStarted
        assertEquals(day10, started.date)
        assertEquals(nx, started.bufferedSamples.first().x, 0.01f)
        assertEquals(ny, started.bufferedSamples.first().y, 0.01f)
        assertTrue(router.isDrawingInProgress)

        // หยุดนิ่งกลางเส้น 600ms → ไม่เปิด day-sheet
        assertEquals(MonthInkGestureRouter.LongPressOutcome.Ignored, router.onLongPressTimeout(0))

        val up = router.onPointerUp(0, nx + 30f, ny, 0.7f, 800L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.Finished)
        assertEquals(day10.toString(), (up as MonthInkGestureRouter.UpOutcome.Finished).draft.date)
    }

    @Test
    fun shortTapInWritingStrip_createsInkDotAndDoesNotOpenDaySheet() {
        val layout = layoutFor()
        val router = newRouter()
        val (sx, sy) = writingStripCenter(layout, day10)

        val down = router.onPointerDown(layout, 0, InputTool.FINGER, sx, sy, 1f, 20f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.Started)
        assertTrue((down as MonthInkGestureRouter.DownOutcome.Started).armLongPress)

        val up = router.onPointerUp(0, sx + 2f, sy + 2f, 1f, 250L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.Finished)
        assertEquals(day10.toString(), (up as MonthInkGestureRouter.UpOutcome.Finished).draft.date)
    }

    @Test
    fun longPressInWritingStrip_600ms_cancelsTemporaryDotAndOpensDaySheet() {
        val layout = layoutFor()
        val router = newRouter()
        val (sx, sy) = writingStripCenter(layout, day10)

        val down = router.onPointerDown(layout, 0, InputTool.FINGER, sx, sy, 1f, 20f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.Started)
        assertTrue(router.isDrawingInProgress)

        // นิ่งใน 8dp ครบ 600ms → ยกเลิกจุดหมึกชั่วคราวแล้วเปิด day-sheet
        val timeout = router.onLongPressTimeout(0)
        assertTrue(timeout is MonthInkGestureRouter.LongPressOutcome.OpenDaySheet)
        val open = timeout as MonthInkGestureRouter.LongPressOutcome.OpenDaySheet
        assertEquals(day10, open.date)
        assertTrue(open.cancelLiveStroke)
        assertFalse(router.isDrawingInProgress)

        // ยกนิ้วตามมาต้องไม่บันทึกเส้น
        assertEquals(MonthInkGestureRouter.UpOutcome.Ignored, router.onPointerUp(0, sx, sy, 1f, 750L))
    }

    @Test
    fun accidentalZoomGuard_1000msInSameCell_treatsDayNumberTapAndLongPressAsWriting() {
        var nowElapsed = 5_000L
        val layout = layoutFor()
        val router = newRouter(elapsedMs = { nowElapsed })
        val (sx, sy) = writingStripCenter(layout, day10)
        val (nx10, ny10) = dayNumberCenter(layout, day10)
        val (nx11, ny11) = dayNumberCenter(layout, day11)

        // เขียน 1 เส้นในช่อง 10 เสร็จที่ t=5000
        router.onPointerDown(layout, 0, InputTool.FINGER, sx, sy, 1f, 20f, 100L)
        router.onPointerMove(0, listOf(TouchSample(sx + 30f, sy, 1f, 120L)), 20f)
        val firstUp = router.onPointerUp(0, sx + 40f, sy, 1f, 150L)
        assertTrue(firstUp is MonthInkGestureRouter.UpOutcome.Finished)

        // ภายใน 1,000ms (t=5500) แตะเลขวันที่ 10 → เขียนทันที (ไม่เปิด day-sheet)
        nowElapsed = 5_500L
        val guardedDown = router.onPointerDown(layout, 1, InputTool.FINGER, nx10, ny10, 1f, 20f, 600L)
        assertTrue(guardedDown is MonthInkGestureRouter.DownOutcome.Started)
        assertFalse((guardedDown as MonthInkGestureRouter.DownOutcome.Started).armLongPress)
        assertEquals(MonthInkGestureRouter.LongPressOutcome.Ignored, router.onLongPressTimeout(1))
        val guardedUp = router.onPointerUp(1, nx10, ny10, 1f, 650L)
        assertTrue(guardedUp is MonthInkGestureRouter.UpOutcome.Finished)

        // ภายใน 1,000ms (t=6000) แต่แตะเลขวันที่ช่องอื่น (11) → เปิด day-sheet ได้ปกติ
        nowElapsed = 6_000L
        val otherCellDown = router.onPointerDown(layout, 2, InputTool.FINGER, nx11, ny11, 1f, 20f, 1100L)
        assertTrue(otherCellDown is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        val otherCellUp = router.onPointerUp(2, nx11, ny11, 1f, 1150L)
        assertEquals(MonthInkGestureRouter.UpOutcome.OpenDaySheet(2, day11), otherCellUp)

        // เกิน 1,000ms หลังยกจากช่อง 10 (t=6600 >= 5500 + 1000) → แตะเลข 10 เปิด day-sheet ได้อีกครั้ง
        nowElapsed = 6_600L
        val afterGuardDown = router.onPointerDown(layout, 3, InputTool.FINGER, nx10, ny10, 1f, 20f, 1700L)
        assertTrue(afterGuardDown is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        val afterGuardUp = router.onPointerUp(3, nx10, ny10, 1f, 1750L)
        assertEquals(MonthInkGestureRouter.UpOutcome.OpenDaySheet(3, day10), afterGuardUp)
    }

    @Test
    fun eraserMode_shortTapOnDayNumberOpensDaySheet_dragErases_longPressInStripDoesNotOpen() {
        val layout = layoutFor(density = 2f)
        val placement = layout.placementsByDateIso().getValue(day10.toString())
        val (nx, ny) = dayNumberCenter(layout, day10)
        val (sx, sy) = writingStripCenter(layout, day10)
        val uPt = placement.cellFrame.toU((nx - placement.leftPx).toDouble(), (ny - placement.topPx).toDouble())
        val strokeUnderNumber = InkStroke(
            id = "s-under-num",
            v = 1,
            date = day10.toString(),
            tool = InkTool.FINGER.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 300,
            frameWidthUm = 0,
            points = listOf(StrokePoint(uPt.x, uPt.y, 500, 0)),
            author = "",
            deviceId = "d",
            createdAt = 1L,
        )
        val router = newRouter(
            density = 2f,
            toolMode = { ToolMode.ERASER },
            strokes = { listOf(strokeUnderNumber) },
        )

        // 1. แตะสั้นบนเลขวันขณะเลือกยางลบ → เปิด day-sheet โดยไม่ลบเส้น
        val down1 = router.onPointerDown(layout, 0, InputTool.FINGER, nx, ny, 1f, 20f, 100L)
        assertTrue(down1 is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        assertTrue((down1 as MonthInkGestureRouter.DownOutcome.PendingDayNumber).isEraser)
        assertFalse(down1.armLongPress)
        val up1 = router.onPointerUp(0, nx + 2f, ny + 2f, 1f, 200L)
        assertEquals(MonthInkGestureRouter.UpOutcome.OpenDaySheet(0, day10), up1)

        // 2. ลาก > 8dp จากเลขวันขณะเลือกยางลบ → ลบตามปกติ
        val down2 = router.onPointerDown(layout, 1, InputTool.FINGER, nx, ny, 1f, 20f, 300L)
        assertTrue(down2 is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        val move2 = router.onPointerMove(1, listOf(TouchSample(nx + 24f, ny, 1f, 320L)), 20f)
        assertTrue(move2 is MonthInkGestureRouter.MoveOutcome.DeferredEraseStarted)
        assertTrue("s-under-num" in (move2 as MonthInkGestureRouter.MoveOutcome.DeferredEraseStarted).newHits)
        val up2 = router.onPointerUp(1, nx + 30f, ny, 1f, 350L)
        assertTrue(up2 is MonthInkGestureRouter.UpOutcome.EraseFinished)
        assertEquals(listOf("s-under-num"), (up2 as MonthInkGestureRouter.UpOutcome.EraseFinished).strokeIds)

        // 3. แตะค้างกลางช่องขณะเลือกยางลบ → ไม่เปิด day-sheet
        val down3 = router.onPointerDown(layout, 2, InputTool.FINGER, sx, sy, 1f, 20f, 500L)
        assertTrue(down3 is MonthInkGestureRouter.DownOutcome.EraseStarted)
        assertEquals(MonthInkGestureRouter.LongPressOutcome.Ignored, router.onLongPressTimeout(2))
        router.onPointerUp(2, sx, sy, 1f, 1200L)
    }

    @Test
    fun emptyCellAndPalmExpansion_neverOpenDaySheet() {
        val layout = layoutFor(density = 2f)
        val router = newRouter(density = 2f)

        // empty cell (index 0 in Dec 2026: Sun Nov 29, Mon Nov 30 → index 0 is empty)
        val emptyIdx = layout.cells.indexOfFirst { it is MonthCellUiModel.Empty }
        assertTrue(emptyIdx >= 0)
        val ex = (emptyIdx % 7 + 0.5f) * layout.cellWidthPx
        val ey = (emptyIdx / 7 + 0.5f) * layout.cellHeightPx
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 0, InputTool.FINGER, ex, ey, 1f, 20f, 100L),
        )

        // palm (> 75dp = 150px) on day number → ignored
        val (nx, ny) = dayNumberCenter(layout, day10)
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 1, InputTool.FINGER, nx, ny, 1f, 180f, 200L),
        )

        // palm expansion before 600ms → canceled, does not open day-sheet
        val (sx, sy) = writingStripCenter(layout, day10)
        router.onPointerDown(layout, 2, InputTool.FINGER, sx, sy, 1f, 20f, 300L)
        val palmMove = router.onPointerMove(2, listOf(TouchSample(sx + 1f, sy, 1f, 500L)), 180f)
        assertTrue(palmMove is MonthInkGestureRouter.MoveOutcome.CanceledByPalm)
        assertEquals(MonthInkGestureRouter.LongPressOutcome.Ignored, router.onLongPressTimeout(2))
    }

    @Test
    fun stylusPreemptsDeferredFinger_setsCanceledWasDeferred_andRoutesEraserThroughDisambiguator() {
        val layout = layoutFor(density = 2f)
        val (nx, ny) = dayNumberCenter(layout, day10)
        val (sx, sy) = writingStripCenter(layout, day10)

        // 1. โหมดปากกา: นิ้วแตะเลขวัน (deferred) → ปากกาแตะแถบจดชนะนิ้ว → canceledWasDeferred = true
        val penRouter = newRouter(density = 2f, toolMode = { ToolMode.PEN })
        val fDown = penRouter.onPointerDown(layout, 0, InputTool.FINGER, nx, ny, 1f, 20f, 100L)
        assertTrue(fDown is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        val sDown = penRouter.onPointerDown(layout, 1, InputTool.STYLUS, sx, sy, 0.7f, 5f, 120L)
        assertTrue(sDown is MonthInkGestureRouter.DownOutcome.Started)
        val started = sDown as MonthInkGestureRouter.DownOutcome.Started
        assertEquals(0, started.canceledPointerId)
        assertTrue(started.canceledWasDeferred)
        assertFalse(started.canceledWasErase)
        penRouter.onPointerUp(1, sx + 20f, sy, 0.7f, 200L)

        // 2. โหมดยางลบ: นิ้วแตะเลขวัน (deferred eraser) → ปากกาแตะเลขวันชนะนิ้ว → เข้า PendingDayNumber(isEraser=true)
        val eraserRouter = newRouter(density = 2f, toolMode = { ToolMode.ERASER })
        val efDown = eraserRouter.onPointerDown(layout, 0, InputTool.FINGER, nx, ny, 1f, 20f, 300L)
        assertTrue(efDown is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        val esDown = eraserRouter.onPointerDown(layout, 1, InputTool.STYLUS, nx + 2f, ny, 0.5f, 5f, 320L)
        assertTrue(esDown is MonthInkGestureRouter.DownOutcome.PendingDayNumber)
        val pendingEraser = esDown as MonthInkGestureRouter.DownOutcome.PendingDayNumber
        assertTrue(pendingEraser.isEraser)
        assertTrue(pendingEraser.canceledWasDeferred)
        assertTrue(pendingEraser.canceledWasErase)
        assertEquals(0, pendingEraser.canceledPointerId)
        val esUp = eraserRouter.onPointerUp(1, nx + 2f, ny, 0.5f, 380L)
        assertEquals(MonthInkGestureRouter.UpOutcome.OpenDaySheet(1, day10), esUp)
    }

    @Test
    fun fastFlickOnActionUpFromDayNumber_commitsStrokeWithoutMove() {
        val layout = layoutFor(density = 2f) // slop = 16px
        val (nx, ny) = dayNumberCenter(layout, day10)
        val router = newRouter(density = 2f)

        val down = router.onPointerDown(layout, 0, InputTool.FINGER, nx, ny, 1f, 20f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.PendingDayNumber)

        // ยกนิ้วห่าง > 8dp (30px) โดยไม่มี ACTION_MOVE คั่น → บันทึกเส้น (ไม่เปิด day-sheet)
        val up = router.onPointerUp(0, nx + 30f, ny, 1f, 130L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.Finished)
        val finished = up as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(day10.toString(), finished.draft.date)
        assertTrue(finished.draft.points.size >= 2)
    }
}
