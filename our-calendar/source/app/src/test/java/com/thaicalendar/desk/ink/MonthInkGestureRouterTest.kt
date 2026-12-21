package com.thaicalendar.desk.ink

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * 1.6-UNIT-001: ทดสอบ pure-Kotlin gesture router ของหน้าเดือน (R-002, R-007):
 * - ผูกจุดแรกกับช่องวัน + ลากข้ามช่องเก็บพิกัดนอกกรอบตามจริง (4/5/6 แถว)
 * - ปฏิเสธช่องว่าง (`empty-cell`) และพื้นที่นอกตาราง
 * - กันฝ่ามือ 75dp, ขยายเป็นฝ่ามือกลางเส้น, ปากกาชนะนิ้ว + cooldown 500ms, `FLAG_CANCELED`
 * - เขียนทีละ 1 จุดสัมผัส (นิ้วที่สองไม่มีผล)
 * - แตะ 1 จุดได้เส้น 1 จุด vs `ACTION_CANCEL` / พลิกเดือนไม่บันทึก
 * - `ToolRailTouchGuard` ล็อกแถบเครื่องมือขณะลากเส้นและกันสันมือ
 */
class MonthInkGestureRouterTest {

    private val engine = CalendarEngine()
    private val emptyHolidayProvider = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun layoutFor(
        month: YearMonth,
        widthPx: Float = 1400f,
        heightPx: Float = 1000f,
        density: Float = 2f,
        xdpi: Float = 320f,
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
            xdpi = xdpi,
        )
    }

    private fun centerOfDate(layout: MonthGridLayout, date: LocalDate): Pair<Float, Float> {
        val placement = layout.placementsByDateIso().getValue(date.toString())
        return (placement.leftPx + layout.cellWidthPx * 0.5f) to (placement.topPx + layout.cellHeightPx * 0.5f)
    }

    private fun centerOfEmptyCell(layout: MonthGridLayout, emptyIndex: Int): Pair<Float, Float> {
        val flatIdx = layout.cells.indexOfFirst { it is MonthCellUiModel.Empty && it.index == emptyIndex }
        assertTrue("Expected empty cell index $emptyIndex", flatIdx >= 0)
        val row = flatIdx / 7
        val col = flatIdx % 7
        return ((col + 0.5f) * layout.cellWidthPx) to ((row + 0.5f) * layout.cellHeightPx)
    }

    private fun newRouter(
        density: Float = 2f,
        clockMs: () -> Long = { 1_700_000_000_000L },
        onDrawingChanged: (Boolean) -> Unit = {},
    ): MonthInkGestureRouter = MonthInkGestureRouter(
        palmFilter = PalmRejectionFilter(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
        ),
        epochMillisProvider = clockMs,
        onDrawingInProgressChanged = onDrawingChanged,
    )

    @Test
    fun dragFromDay10AcrossToDay12_bindsToDay10AndPreservesOutOfBoundsUCoordinates() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val drawingEvents = mutableListOf<Boolean>()
        val router = newRouter(onDrawingChanged = { drawingEvents += it })

        val (x10, y10) = centerOfDate(layout, LocalDate.of(2026, 12, 10))
        val (x12, y12) = centerOfDate(layout, LocalDate.of(2026, 12, 12))

        val down = router.onPointerDown(
            layout = layout,
            pointerId = 0,
            tool = InputTool.FINGER,
            x = x10,
            y = y10,
            pressure = 1f,
            touchMajorPx = 20f,
            eventTimeMs = 100L,
        )
        assertTrue(down is MonthInkGestureRouter.DownOutcome.Started)
        assertEquals(LocalDate.of(2026, 12, 10), (down as MonthInkGestureRouter.DownOutcome.Started).date)
        assertTrue(router.isDrawingInProgress)

        val move = router.onPointerMove(
            pointerId = 0,
            samples = listOf(
                TouchSample((x10 + x12) / 2f, y10, 1f, 116L),
                TouchSample(x12, y12, 1f, 132L),
            ),
            currentTouchMajorPx = 20f,
        )
        assertTrue(move is MonthInkGestureRouter.MoveOutcome.Appended)

        val up = router.onPointerUp(
            pointerId = 0,
            x = x12 + 40f,
            y = y12,
            pressure = 1f,
            eventTimeMs = 150L,
        )
        assertTrue(up is MonthInkGestureRouter.UpOutcome.Finished)
        val finished = up as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals("2026-12-10", finished.draft.date)
        assertEquals(InkTool.FINGER, finished.draft.tool)
        assertEquals(MonthInkDefaults.PEN_BLUE_ARGB, finished.draft.color)
        assertTrue("Expected out-of-bounds x > 10000u when dragged 2 cells right", finished.draft.points.last().x > CellFrame.FRAME_WIDTH_U)
        assertTrue("Expected positive frameWidthUm when xdpi is known", finished.draft.frameWidthUm > 0)
        assertFalse(router.isDrawingInProgress)
        assertEquals(listOf(true, false), drawingEvents)
    }

    @Test
    fun cellBinding_worksAcross4RowFeb2026And6RowJan2027Months() {
        // ก.พ. 2026 = 4 แถว (28 วันไม่มีช่องว่าง)
        val febLayout = layoutFor(YearMonth.of(2026, 2))
        assertEquals(4, febLayout.rowCount)
        val (febX, febY) = centerOfDate(febLayout, LocalDate.of(2026, 2, 28))
        val febHit = febLayout.hitTestDayCell(febX, febY)
        assertNotNull(febHit)
        assertEquals(LocalDate.of(2026, 2, 28), febHit!!.date)
        assertEquals(4, febHit.cellFrame.rows)

        // ม.ค. 2027 = 6 แถว (1 ม.ค. อยู่ศุกร์, 31 ม.ค. อยู่แถวที่ 6)
        val janLayout = layoutFor(YearMonth.of(2027, 1))
        assertEquals(6, janLayout.rowCount)
        val (janX, janY) = centerOfDate(janLayout, LocalDate.of(2027, 1, 31))
        val janHit = janLayout.hitTestDayCell(janX, janY)
        assertNotNull(janHit)
        assertEquals(LocalDate.of(2027, 1, 31), janHit!!.date)
        assertEquals(6, janHit.cellFrame.rows)
    }

    @Test
    fun emptyCells_leadingAndTrailing_andOutOfGrid_areRejectedOnDown() {
        val layout = layoutFor(YearMonth.of(2026, 12)) // มีช่องว่างทั้งหัวและท้ายเดือน
        val router = newRouter()

        val (leadX, leadY) = centerOfEmptyCell(layout, 0)
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 0, InputTool.FINGER, leadX, leadY, 1f, 20f, 100L),
        )
        assertFalse(router.isDrawingInProgress)

        val lastEmptyIdx = layout.cells.filterIsInstance<MonthCellUiModel.Empty>().last().index
        val (trailX, trailY) = centerOfEmptyCell(layout, lastEmptyIdx)
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 1, InputTool.STYLUS, trailX, trailY, 0.8f, 5f, 200L),
        )
        assertFalse(router.isDrawingInProgress)
        // ยกปากกาออกให้ balance
        router.onPointerUp(1, trailX, trailY, 0f, 210L)

        // นอกกรอบตาราง
        assertNull(layout.hitTestDayCell(-1f, 50f))
        assertNull(layout.hitTestDayCell(layout.widthPx + 1f, 50f))
        assertNull(layout.hitTestDayCell(50f, -1f))
        assertNull(layout.hitTestDayCell(50f, layout.heightPx + 1f))
    }

    @Test
    fun palmOnDown_above75dp_andMidStrokeExpansion_areRejectedWithoutWriting() {
        val density = 2f
        val palmPx = (PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP + 5f) * density // 160px > 150px
        val layout = layoutFor(YearMonth.of(2026, 12), density = density)
        val router = newRouter(density = density)
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))

        // 1. ฝ่ามือตั้งแต่ตอนลง
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, palmPx, 100L),
        )
        assertFalse(router.isDrawingInProgress)

        // 2. นิ้วปกติลงก่อน แล้วขยายเป็นฝ่ามือกลางเส้น → ยกเลิกกลางเส้น ไม่เขียนลง DB
        val down = router.onPointerDown(layout, 1, InputTool.FINGER, x, y, 1f, 30f, 200L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.Started)
        assertTrue(router.isDrawingInProgress)

        val move = router.onPointerMove(
            pointerId = 1,
            samples = listOf(TouchSample(x + 20f, y + 5f, 1f, 220L)),
            currentTouchMajorPx = palmPx,
        )
        assertEquals(MonthInkGestureRouter.MoveOutcome.CanceledByPalm(1), move)
        assertFalse(router.isDrawingInProgress)

        // ยกนิ้วตามมาต้องไม่มีผล (ไม่สร้าง draft)
        assertEquals(
            MonthInkGestureRouter.UpOutcome.Ignored,
            router.onPointerUp(1, x + 20f, y + 5f, 0f, 240L),
        )
    }

    @Test
    fun stylusOverridesActiveFinger_andBlocksFingerFor500msCooldown() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x10, y10) = centerOfDate(layout, LocalDate.of(2026, 12, 10))
        val (x11, y11) = centerOfDate(layout, LocalDate.of(2026, 12, 11))

        // นิ้วเริ่มลากก่อน
        assertTrue(
            router.onPointerDown(layout, 0, InputTool.FINGER, x10, y10, 1f, 20f, 100L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        // ปากกาลงทับ → ยกเลิกเส้นนิ้ว (pointerId=0) แล้วเริ่มเส้นปากกา (pointerId=1)
        val penDown = router.onPointerDown(layout, 1, InputTool.STYLUS, x11, y11, 0.7f, 4f, 150L)
        assertTrue(penDown is MonthInkGestureRouter.DownOutcome.Started)
        val started = penDown as MonthInkGestureRouter.DownOutcome.Started
        assertEquals(1, started.pointerId)
        assertEquals(0, started.canceledPointerId)
        assertEquals(LocalDate.of(2026, 12, 11), started.date)
        assertTrue(router.isStylusBlockingFinger(150L))

        // ยกปากกาที่ t=200ms → เส้นปากกาบันทึกสำเร็จ
        val penUp = router.onPointerUp(1, x11 + 10f, y11, 0f, 200L)
        assertTrue(penUp is MonthInkGestureRouter.UpOutcome.Finished)
        val finished = penUp as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(InkTool.STYLUS, finished.draft.tool)
        // แรงกดตอนยกที่เป็น 0f ต้องตกกลับไปใช้ค่าแรงกดล่าสุด 0.7f (~700)
        assertEquals(700, finished.draft.points.last().p)

        // นิ้วลงภายใน cooldown 500ms (t=650ms, ห่าง 450ms) → ถูกปฏิเสธ
        assertTrue(router.isStylusBlockingFinger(650L))
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 2, InputTool.FINGER, x10, y10, 1f, 20f, 650L),
        )

        // นิ้วลงหลังพ้น cooldown 500ms (t=700ms) → ยอมรับปกติ
        assertFalse(router.isStylusBlockingFinger(700L))
        assertTrue(
            router.onPointerDown(layout, 3, InputTool.FINGER, x10, y10, 1f, 20f, 700L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
    }

    @Test
    fun stylusLandingOnEmptyCell_cancelsActiveFingerWithoutStartingNewStroke() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x10, y10) = centerOfDate(layout, LocalDate.of(2026, 12, 10))
        val (emptyX, emptyY) = centerOfEmptyCell(layout, 0)

        assertTrue(
            router.onPointerDown(layout, 0, InputTool.FINGER, x10, y10, 1f, 20f, 100L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        val outcome = router.onPointerDown(layout, 1, InputTool.STYLUS, emptyX, emptyY, 0.5f, 4f, 120L)
        assertEquals(MonthInkGestureRouter.DownOutcome.CanceledOnly(0), outcome)
        assertFalse(router.isDrawingInProgress)
    }

    @Test
    fun secondFingerDuringActiveStroke_isIgnoredAndDoesNotInterruptFirstStroke() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x10, y10) = centerOfDate(layout, LocalDate.of(2026, 12, 10))
        val (x15, y15) = centerOfDate(layout, LocalDate.of(2026, 12, 15))

        assertTrue(
            router.onPointerDown(layout, 0, InputTool.FINGER, x10, y10, 1f, 20f, 100L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        // นิ้วที่ 2 ลง → ไม่มีผล
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 1, InputTool.FINGER, x15, y15, 1f, 20f, 120L),
        )
        // นิ้วที่ 2 ขยับและยก → ไม่มีผลต่อเส้นแรก
        assertEquals(
            MonthInkGestureRouter.MoveOutcome.Ignored,
            router.onPointerMove(1, listOf(TouchSample(x15 + 10f, y15, 1f, 130L)), 20f),
        )
        assertEquals(
            MonthInkGestureRouter.UpOutcome.Ignored,
            router.onPointerUp(1, x15 + 10f, y15, 1f, 140L),
        )
        assertTrue(router.isDrawingInProgress)

        // ยกนิ้วแรก → เส้นแรกจบสมบูรณ์ที่วันที่ 10
        val up = router.onPointerUp(0, x10 + 15f, y10 + 5f, 1f, 160L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.Finished)
        assertEquals("2026-12-10", (up as MonthInkGestureRouter.UpOutcome.Finished).draft.date)
        assertFalse(router.isDrawingInProgress)
    }

    @Test
    fun flagCanceled_actionCancel_andExternalCancel_discardWithoutDraft() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))

        // 1. API 33+ FLAG_CANCELED บน ACTION_UP
        router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, 20f, 100L)
        val upCanceled = router.onPointerUp(0, x + 10f, y, 1f, 120L, isCanceledFlag = true)
        assertEquals(MonthInkGestureRouter.UpOutcome.Canceled(0), upCanceled)
        assertFalse(router.isDrawingInProgress)

        // 2. ACTION_CANCEL
        router.onPointerDown(layout, 1, InputTool.FINGER, x, y, 1f, 20f, 200L)
        assertEquals(1, router.onCancelAll(220L))
        assertFalse(router.isDrawingInProgress)

        // 3. พลิกเดือน / onPause ระหว่างลาก
        router.onPointerDown(layout, 2, InputTool.FINGER, x, y, 1f, 20f, 300L)
        assertEquals(2, router.cancelActiveStroke())
        assertFalse(router.isDrawingInProgress)
        assertEquals(MonthInkGestureRouter.UpOutcome.Ignored, router.onPointerUp(2, x, y, 1f, 320L))
    }

    @Test
    fun singlePointTap_recordsValidOnePointStroke() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))

        router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, 20f, 100L)
        // ปล่อยที่พิกัดและเวลาเดิม → StrokeRecorder ตัดจุดซ้ำ เหลือ 1 จุดพอดี
        val up = router.onPointerUp(0, x, y, 1f, 100L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.Finished)
        val finished = up as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(1, finished.draft.points.size)
        assertEquals("2026-12-10", finished.draft.date)
    }

    @Test
    fun toolRailTouchGuard_blocksWhenDrawing_rejectsPalmAndStylusCooldown() {
        val density = 2f
        val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density
        var drawing = false
        var stylusBlocking = false
        val guard = ToolRailTouchGuard(
            palmThresholdPx = palmThresholdPx,
            isDrawingInProgress = { drawing },
            isStylusBlockingFinger = { stylusBlocking },
        )

        // ปกติ: นิ้วเล็กและปากการับได้
        assertTrue(guard.shouldAcceptTouch(InputTool.FINGER, 30f, 100L))
        assertTrue(guard.shouldAcceptTouch(InputTool.STYLUS, 5f, 100L))

        // สันมือ (> 75dp) → ปฏิเสธแม้ไม่ได้ลากเส้น
        assertFalse(guard.shouldAcceptTouch(InputTool.FINGER, palmThresholdPx + 1f, 100L))

        // ระหว่างลากเส้น → ปฏิเสธทุกอย่างรวมถึงปากกา
        drawing = true
        assertFalse(guard.shouldAcceptTouch(InputTool.FINGER, 20f, 100L))
        assertFalse(guard.shouldAcceptTouch(InputTool.STYLUS, 5f, 100L))
        drawing = false

        // ช่วงปากกาแตะ/cooldown 500ms → ปฏิเสธนิ้ว แต่ยังรับปากกา
        stylusBlocking = true
        assertFalse(guard.shouldAcceptTouch(InputTool.FINGER, 20f, 200L))
        assertTrue(guard.shouldAcceptTouch(InputTool.STYLUS, 5f, 200L))
    }

    @Test
    fun widthCalculations_enforceMonthView125dpFloor() {
        val density = 2f
        val minPx = (CellFrame.MONTH_VIEW_MIN_STROKE_WIDTH_DP * density).toFloat()
        // แรงกด 0 ของปากกายังต้องไม่บางกว่าขั้นต่ำ 1.25dp
        val lightPenPx = MonthInkDefaults.liveStrokeWidthPx(InputTool.STYLUS, 0f, density)
        val heavyPenPx = MonthInkDefaults.liveStrokeWidthPx(InputTool.STYLUS, 1f, density)
        val fingerPx = MonthInkDefaults.liveStrokeWidthPx(InputTool.FINGER, 0.5f, density)

        assertTrue("Light stylus width ($lightPenPx) must be >= 1.25dp ($minPx)", lightPenPx >= minPx - 0.001f)
        assertTrue("Heavy stylus ($heavyPenPx) must be > light stylus ($lightPenPx)", heavyPenPx > lightPenPx)
        assertEquals(MonthInkDefaults.MONTH_FINGER_WIDTH_DP * density, fingerPx, 0.001f)
    }

    @Test
    fun cancelActiveStroke_clearsStylusStateSoFingerRecoversAfterCooldownOrReset() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))

        // ปากกาเริ่มวาด แล้วถูกยกเลิกตอน onPause ที่ t=1000ms → ต้องล้าง activeStylusCount
        assertTrue(
            router.onPointerDown(layout, 5, InputTool.STYLUS, x, y, 0.8f, 4f, 900L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        assertEquals(5, router.cancelActiveStroke(eventTimeMs = 1000L))
        assertFalse(router.isDrawingInProgress)
        // ภายใน cooldown 500ms ยังกันนิ้วอยู่
        assertTrue(router.isStylusBlockingFinger(1200L))
        // พ้น cooldown 500ms นิ้วต้องเขียนต่อได้ (ไม่ค้าง activeStylusCount > 0)
        assertFalse(router.isStylusBlockingFinger(1600L))
        assertTrue(
            router.onPointerDown(layout, 6, InputTool.FINGER, x, y, 1f, 20f, 1600L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        router.cancelActiveStroke()

        // cancelActiveStroke(null) รีเซ็ตทั้ง penPointers และ palmFilter ทันที
        assertTrue(
            router.onPointerDown(layout, 7, InputTool.STYLUS, x, y, 0.8f, 4f, 2000L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        router.cancelActiveStroke(eventTimeMs = null)
        assertFalse(router.isStylusBlockingFinger(2010L))
        assertFalse(router.hasPendingPointers)
    }

    @Test
    fun duplicateStylusDownWithSamePointerId_doesNotDoubleIncrementActiveStylusCount() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = newRouter()
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))

        assertTrue(
            router.onPointerDown(layout, 1, InputTool.STYLUS, x, y, 0.6f, 4f, 100L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        // duplicate down ด้วย pointerId เดิม → ปฏิเสธโดยไม่บวก activeStylusCount ซ้ำ
        assertEquals(
            MonthInkGestureRouter.DownOutcome.Ignored,
            router.onPointerDown(layout, 1, InputTool.STYLUS, x + 5f, y, 0.6f, 4f, 110L),
        )
        // ยกครั้งเดียวต้องปล่อยสถานะปากกาหมด (หลัง cooldown 500ms นิ้วต้องกลับมาเขียนได้)
        assertTrue(router.onPointerUp(1, x + 10f, y, 0.6f, 200L) is MonthInkGestureRouter.UpOutcome.Finished)
        assertFalse(router.isStylusBlockingFinger(750L))
        assertTrue(
            router.onPointerDown(layout, 2, InputTool.FINGER, x, y, 1f, 20f, 750L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
    }

    // ---------------- Story 7: สีปากกาและยางลบ (1.7-UNIT-003) ----------------

    private fun eraserRouter(
        strokes: () -> List<InkStroke>,
        mode: () -> ToolMode = { ToolMode.ERASER },
        color: () -> Int = { PenColor.BLUE.argb },
        onDrawingChanged: (Boolean) -> Unit = {},
    ) = MonthInkGestureRouter(
        palmFilter = PalmRejectionFilter(palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * 2f),
        colorArgbProvider = color,
        toolModeProvider = mode,
        strokesProvider = strokes,
        epochMillisProvider = { 1_700_000_000_000L },
        onDrawingInProgressChanged = onDrawingChanged,
    )

    /** เส้นแนวนอนกลางช่อง (u) ของ [date] ใน [layout] */
    private fun strokeIn(layout: MonthGridLayout, id: String, date: LocalDate): InkStroke {
        val p = layout.placementsByDateIso().getValue(date.toString())
        val pts = (0..4).map { i ->
            val u = p.cellFrame.toU(layout.cellWidthPx * (0.3f + 0.1f * i), layout.cellHeightPx * 0.5f)
            StrokePoint(u.x, u.y, 500, i * 10)
        }
        return InkStroke(
            id = id, date = date.toString(), tool = InkTool.FINGER.code, color = PenColor.BLUE.argb,
            widthU = 120, points = pts, deviceId = "d", createdAt = 0L,
        )
    }

    @Test
    fun penColor_isReadAtActionDown_andStoredOnStroke() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        var color = PenColor.RED.argb
        val router = eraserRouter(strokes = { emptyList() }, mode = { ToolMode.PEN }, color = { color })
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))
        assertTrue(router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, 20f, 100L) is MonthInkGestureRouter.DownOutcome.Started)
        color = PenColor.BLACK.argb // เปลี่ยนกลางเส้นไม่มีผลกับเส้นนี้
        val up = router.onPointerUp(0, x + 20f, y, 1f, 150L) as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(0xFFC81E28.toInt(), up.draft.color)
        assertEquals(0xFFC81E28.toInt(), up.previewStroke.color)
        assertTrue(router.onPointerDown(layout, 1, InputTool.FINGER, x, y, 1f, 20f, 300L) is MonthInkGestureRouter.DownOutcome.Started)
        val up2 = router.onPointerUp(1, x + 20f, y, 1f, 350L) as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(PenColor.BLACK.argb, up2.draft.color)
    }

    @Test
    fun eraserMode_dragAcrossTwoDays_collectsBothIdsOnce_noInk_andDrawingFlagToggles() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)
        val strokes = listOf(strokeIn(layout, "a", d10), strokeIn(layout, "b", d11), strokeIn(layout, "c", d12))
        val events = mutableListOf<Boolean>()
        val router = eraserRouter(strokes = { strokes }, onDrawingChanged = { events += it })
        val (x10, y10) = centerOfDate(layout, d10)
        val (x11, _) = centerOfDate(layout, d11)

        val down = router.onPointerDown(layout, 0, InputTool.FINGER, x10, y10, 1f, 20f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.EraseStarted)
        assertEquals(listOf("a"), (down as MonthInkGestureRouter.DownOutcome.EraseStarted).newHits)
        assertTrue(router.isDrawingInProgress)
        assertTrue(router.isErasing)

        val move = router.onPointerMove(
            0,
            listOf(TouchSample(x10 + 30f, y10, 1f, 110L), TouchSample(x11, y10, 1f, 120L), TouchSample(x11 + 5f, y10, 1f, 125L)),
            20f,
        )
        assertTrue(move is MonthInkGestureRouter.MoveOutcome.EraseMoved)
        assertEquals(listOf("b"), (move as MonthInkGestureRouter.MoveOutcome.EraseMoved).newHits)

        val up = router.onPointerUp(0, x11 + 5f, y10, 1f, 130L)
        assertTrue(up is MonthInkGestureRouter.UpOutcome.EraseFinished)
        assertEquals(listOf("a", "b"), (up as MonthInkGestureRouter.UpOutcome.EraseFinished).strokeIds)
        assertFalse(router.isDrawingInProgress)
        assertEquals(listOf(true, false), events)
    }

    @Test
    fun eraserMode_canStartOnEmptyCell_andMissingEverythingFinishesEmpty() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val router = eraserRouter(strokes = { listOf(strokeIn(layout, "a", LocalDate.of(2026, 12, 20))) })
        val (ex, ey) = centerOfEmptyCell(layout, 0)
        val down = router.onPointerDown(layout, 0, InputTool.FINGER, ex, ey, 1f, 20f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.EraseStarted)
        val up = router.onPointerUp(0, ex + 5f, ey, 1f, 130L) as MonthInkGestureRouter.UpOutcome.EraseFinished
        assertTrue(up.strokeIds.isEmpty())
        // นอกตารางยังปฏิเสธ
        assertEquals(MonthInkGestureRouter.DownOutcome.Ignored, router.onPointerDown(layout, 1, InputTool.FINGER, -5f, 10f, 1f, 20f, 300L))
    }

    @Test
    fun eraserCancel_palm_flagCanceled_andExternalCancel_eraseNothing() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val d10 = LocalDate.of(2026, 12, 10)
        val strokes = listOf(strokeIn(layout, "a", d10))
        val router = eraserRouter(strokes = { strokes })
        val (x, y) = centerOfDate(layout, d10)

        // ACTION_CANCEL
        router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, 20f, 100L)
        router.onCancelAll(110L)
        assertFalse(router.isDrawingInProgress)
        assertEquals(MonthInkGestureRouter.UpOutcome.Ignored, router.onPointerUp(0, x, y, 1f, 120L))

        // พลิกเดือน/ON_PAUSE
        router.onPointerDown(layout, 1, InputTool.FINGER, x, y, 1f, 20f, 200L)
        assertEquals(1, router.cancelActiveStroke(210L))
        assertFalse(router.isDrawingInProgress)

        // ขยายเป็นสันมือกลางทาง
        router.onPointerDown(layout, 2, InputTool.FINGER, x, y, 1f, 20f, 300L)
        val palm = router.onPointerMove(2, listOf(TouchSample(x + 5f, y, 1f, 310L)), 400f)
        assertTrue(palm is MonthInkGestureRouter.MoveOutcome.CanceledByPalm)
        assertTrue((palm as MonthInkGestureRouter.MoveOutcome.CanceledByPalm).wasErase)
        assertEquals(MonthInkGestureRouter.UpOutcome.Ignored, router.onPointerUp(2, x, y, 1f, 320L))

        // FLAG_CANCELED
        router.onPointerDown(layout, 3, InputTool.FINGER, x, y, 1f, 20f, 400L)
        val up = router.onPointerUp(3, x, y, 1f, 410L, isCanceledFlag = true)
        assertEquals(MonthInkGestureRouter.UpOutcome.Canceled(3, wasErase = true), up)

        // palm ตั้งแต่ DOWN
        assertEquals(MonthInkGestureRouter.DownOutcome.Ignored, router.onPointerDown(layout, 4, InputTool.FINGER, x, y, 1f, 400f, 500L))
    }

    @Test
    fun stylusEraserTip_erasesWhilePenModeSelected_andStillCountsAsStylusForPalm() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val d10 = LocalDate.of(2026, 12, 10)
        val strokes = listOf(strokeIn(layout, "a", d10))
        val router = eraserRouter(strokes = { strokes }, mode = { ToolMode.PEN })
        val (x, y) = centerOfDate(layout, d10)

        val down = router.onPointerDown(layout, 0, InputTool.ERASER, x, y, 0.8f, 4f, 100L)
        assertTrue(down is MonthInkGestureRouter.DownOutcome.EraseStarted)
        assertTrue(router.isStylusBlockingFinger(110L))
        val up = router.onPointerUp(0, x, y, 0.8f, 150L) as MonthInkGestureRouter.UpOutcome.EraseFinished
        assertEquals(listOf("a"), up.strokeIds)
        // cooldown นิ้วหลังปลายยางลบเหมือนปากกา
        assertTrue(router.isStylusBlockingFinger(300L))
        // ปากกาปกติในโหมด PEN ยังเขียนหมึก
        assertTrue(router.onPointerDown(layout, 1, InputTool.STYLUS, x, y, 0.8f, 4f, 1_000L) is MonthInkGestureRouter.DownOutcome.Started)
    }

    @Test
    fun eraser_singlePointer_secondFingerIgnored_andStylusOverridesFingerEraseWithoutFalseBlip() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val d10 = LocalDate.of(2026, 12, 10)
        val strokes = listOf(strokeIn(layout, "a", d10))
        val events = mutableListOf<Boolean>()
        val router = eraserRouter(strokes = { strokes }, onDrawingChanged = { events += it })
        val (x, y) = centerOfDate(layout, d10)

        router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, 20f, 100L)
        assertEquals(MonthInkGestureRouter.DownOutcome.Ignored, router.onPointerDown(layout, 1, InputTool.FINGER, x, y, 1f, 20f, 110L))
        val stylus = router.onPointerDown(layout, 2, InputTool.STYLUS, x, y, 0.5f, 4f, 120L)
        assertTrue(stylus is MonthInkGestureRouter.DownOutcome.EraseStarted)
        stylus as MonthInkGestureRouter.DownOutcome.EraseStarted
        assertEquals(0, stylus.canceledPointerId)
        assertTrue(stylus.canceledWasErase)
        assertEquals(listOf(true), events)
        assertEquals(MonthInkGestureRouter.UpOutcome.Ignored, router.onPointerUp(0, x, y, 1f, 130L))
        assertTrue(router.onPointerUp(2, x, y, 0.5f, 140L) is MonthInkGestureRouter.UpOutcome.EraseFinished)
        assertEquals(listOf(true, false), events)
    }

    @Test
    fun stylusOverridingActiveFinger_keepsDrawingInProgressTrueContinuouslyWithoutEmittingFalse() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val drawingEvents = mutableListOf<Boolean>()
        val router = newRouter(onDrawingChanged = { drawingEvents += it })
        val (x10, y10) = centerOfDate(layout, LocalDate.of(2026, 12, 10))
        val (x11, y11) = centerOfDate(layout, LocalDate.of(2026, 12, 11))

        assertTrue(
            router.onPointerDown(layout, 0, InputTool.FINGER, x10, y10, 1f, 20f, 100L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        val override = router.onPointerDown(layout, 1, InputTool.STYLUS, x11, y11, 0.7f, 4f, 150L)
        assertTrue(override is MonthInkGestureRouter.DownOutcome.Started)
        assertEquals(0, (override as MonthInkGestureRouter.DownOutcome.Started).canceledPointerId)
        assertTrue(router.isDrawingInProgress)
        // ห้ามส่ง false คั่นกลางตอนสลับจากนิ้วเป็นปากกา
        assertEquals(listOf(true), drawingEvents)

        assertTrue(router.onPointerUp(1, x11 + 10f, y11, 0.7f, 200L) is MonthInkGestureRouter.UpOutcome.Finished)
        assertEquals(listOf(true, false), drawingEvents)
    }

    @Test
    fun nonFiniteCoordinatesInMoveAndUp_doNotThrowAndAlwaysResetDrawingInProgress() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val drawingEvents = mutableListOf<Boolean>()
        val router = newRouter(onDrawingChanged = { drawingEvents += it })
        val (x, y) = centerOfDate(layout, LocalDate.of(2026, 12, 10))

        assertTrue(
            router.onPointerDown(layout, 0, InputTool.FINGER, x, y, 1f, 20f, 100L)
                is MonthInkGestureRouter.DownOutcome.Started,
        )
        val moveOutcome = router.onPointerMove(
            pointerId = 0,
            samples = listOf(
                TouchSample(Float.NaN, y, 1f, 110L),
                TouchSample(x + 10f, Float.POSITIVE_INFINITY, 1f, 120L),
                TouchSample(x + 20f, y + 5f, 1f, 130L),
            ),
            currentTouchMajorPx = 20f,
        )
        assertTrue(moveOutcome is MonthInkGestureRouter.MoveOutcome.Appended)

        // NaN บน ACTION_UP ต้องไม่ throw, จบเส้นจากจุดที่เก็บไว้ได้ และต้องส่ง drawingInProgress=false เสมอ
        val upOutcome = router.onPointerUp(0, Float.NaN, Float.NEGATIVE_INFINITY, 1f, 140L)
        assertTrue(upOutcome is MonthInkGestureRouter.UpOutcome.Finished)
        assertEquals(2, (upOutcome as MonthInkGestureRouter.UpOutcome.Finished).draft.points.size)
        assertFalse(router.isDrawingInProgress)
        assertEquals(listOf(true, false), drawingEvents)
    }

    @Test
    fun writeOnMultiPageCell_usesPageProviderForDraftAndPreviewStroke() {
        val layout = layoutFor(YearMonth.of(2026, 12))
        val d10 = LocalDate.of(2026, 12, 10)
        val router = MonthInkGestureRouter(
            palmFilter = PalmRejectionFilter(palmThresholdPx = 75f),
            pageProvider = { date -> if (date == d10) 2 else 0 },
        )
        val (x, y) = centerOfDate(layout, d10)
        assertTrue(router.onPointerDown(layout, 0, InputTool.STYLUS, x, y, 0.7f, 4f, 100L) is MonthInkGestureRouter.DownOutcome.Started)
        val up = router.onPointerUp(0, x + 15f, y, 0.7f, 140L) as MonthInkGestureRouter.UpOutcome.Finished
        assertEquals(2, up.draft.page)
        assertEquals(2, up.previewStroke.page)
    }
}
