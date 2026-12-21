package com.thaicalendar.desk.ink

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * 1.7-UNIT-003 (ส่วน hit-test): ยางลบลบทั้งเส้นที่ลากผ่าน (ระยะ ≤ รัศมี + ครึ่งความหนาที่แสดง) ได้ทุกวันในเดือน
 */
class EraserHitTesterTest {

    private val engine = CalendarEngine()
    private val holidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private val month = YearMonth.of(2026, 12)
    private val density = 2f

    private val layout: MonthGridLayout by lazy {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = month,
            today = month.atDay(1),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = holidays,
        )
        MonthGridLayout(1400f, 1000f, state.rowCount, state.cells, density, 320f)
    }

    /** เส้นแนวนอนกลางช่องของ [date] จาก 25% ถึง 75% ของความกว้างช่อง */
    private fun horizontalStroke(id: String, date: LocalDate, points: Int = 6): InkStroke {
        val p = layout.placementsByDateIso().getValue(date.toString())
        val pts = (0 until points).map { i ->
            val x = layout.cellWidthPx * (0.25f + 0.5f * i / (points - 1))
            val y = layout.cellHeightPx * 0.6f
            val u = p.cellFrame.toU(x, y)
            StrokePoint(u.x, u.y, 500, i * 10)
        }
        return InkStroke(
            id = id, date = date.toString(), tool = InkTool.FINGER.code, color = PenColor.BLUE.argb,
            widthU = 100, points = pts, deviceId = "d", createdAt = 0L,
        )
    }

    private fun dotStroke(id: String, date: LocalDate): InkStroke {
        val p = layout.placementsByDateIso().getValue(date.toString())
        val u = p.cellFrame.toU(layout.cellWidthPx * 0.5f, layout.cellHeightPx * 0.6f)
        return InkStroke(
            id = id, date = date.toString(), tool = InkTool.STYLUS.code, color = PenColor.RED.argb,
            widthU = 100, points = listOf(StrokePoint(u.x, u.y, 1000, 0)), deviceId = "d", createdAt = 0L,
        )
    }

    private fun midY(date: LocalDate): Float =
        layout.placementsByDateIso().getValue(date.toString()).topPx + layout.cellHeightPx * 0.6f

    private fun cellX(date: LocalDate, frac: Float): Float =
        layout.placementsByDateIso().getValue(date.toString()).leftPx + layout.cellWidthPx * frac

    @Test
    fun dragAcrossDay10And11_hitsBothButNotDay12() {
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)
        val strokes = listOf(horizontalStroke("a", d10), horizontalStroke("b", d11), horizontalStroke("c", d12))
        val tester = EraserHitTester.build(layout, strokes)
        assertEquals(3, tester.strokeCount)
        // 10 และ 11 ธ.ค. อยู่แถวเดียวกัน (พฤ./ศ.) ลากแนวตั้งผ่านกลางเส้นของแต่ละช่อง
        val out = LinkedHashSet<String>()
        val r = MonthInkDefaults.ERASER_RADIUS_DP * density
        val y = midY(d10)
        tester.collectHits(cellX(d10, 0.5f), y - 40f, cellX(d10, 0.5f), y + 40f, r, out, out)
        tester.collectHits(cellX(d10, 0.5f), y + 40f, cellX(d11, 0.5f), y + 40f, r, out, out)
        tester.collectHits(cellX(d11, 0.5f), y + 40f, cellX(d11, 0.5f), y - 40f, r, out, out)
        assertEquals(listOf("a", "b"), out.toList())
    }

    @Test
    fun distanceThreshold_isRadiusPlusHalfDisplayedWidth() {
        val d10 = LocalDate.of(2026, 12, 10)
        val stroke = horizontalStroke("a", d10)
        val tester = EraserHitTester.build(layout, listOf(stroke))
        val placement = layout.placementsByDateIso().getValue(d10.toString())
        val half = maxOf(
            (1.25 * density).toFloat(),
            (stroke.widthU * placement.cellFrame.scale).toFloat(),
        ) / 2f
        val r = 10f
        val y = midY(d10)
        val x = cellX(d10, 0.5f)
        val outNear = ArrayList<String>()
        tester.collectHits(x, y + r + half - 0.5f, x, y + r + half - 0.5f, r, emptySet(), outNear)
        assertEquals(listOf("a"), outNear)
        val outFar = ArrayList<String>()
        tester.collectHits(x, y + r + half + 1.5f, x, y + r + half + 1.5f, r, emptySet(), outFar)
        assertTrue(outFar.isEmpty())
    }

    @Test
    fun singlePointStroke_isCircle_andAlreadyHitIsSkipped() {
        val d3 = LocalDate.of(2026, 12, 3)
        val tester = EraserHitTester.build(layout, listOf(dotStroke("dot", d3)))
        val r = MonthInkDefaults.ERASER_RADIUS_DP * density
        val x = cellX(d3, 0.5f)
        val y = midY(d3)
        val out = ArrayList<String>()
        // ลากผ่านใกล้ๆ จุด (segment ตัดผ่าน)
        assertEquals(1, tester.collectHits(x - 50f, y + 5f, x + 50f, y + 5f, r, emptySet(), out))
        assertEquals(0, tester.collectHits(x - 50f, y + 5f, x + 50f, y + 5f, r, setOf("dot"), out))
    }

    @Test
    fun emptyCellAndFarAway_hitNothing_andNonFiniteIgnored() {
        val d10 = LocalDate.of(2026, 12, 10)
        val tester = EraserHitTester.build(layout, listOf(horizontalStroke("a", d10)))
        val out = ArrayList<String>()
        tester.collectHits(5f, 5f, 20f, 20f, 24f, emptySet(), out)
        tester.collectHits(Float.NaN, 0f, 1f, 1f, 24f, emptySet(), out)
        assertTrue(out.isEmpty())
    }

    @Test
    fun threeThousandStrokes_buildAndSweepFastEnough() {
        val days = (1..31).map { LocalDate.of(2026, 12, it) }
        val strokes = (0 until 3_000).map { i -> horizontalStroke("s$i", days[i % days.size], points = 40) }
        val start = System.nanoTime()
        val tester = EraserHitTester.build(layout, strokes)
        val out = LinkedHashSet<String>()
        val r = MonthInkDefaults.ERASER_RADIUS_DP * density
        var x = 0f
        while (x < 1400f) {
            tester.collectHits(x, 500f, x + 10f, 505f, r, out, out)
            x += 10f
        }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        // JVM บน PC: ต้องเร็วกว่ามาก (Kindle ช้ากว่า ~10–20 เท่า) — กันอัลกอริทึม O(n²) หลุดเข้ามา
        assertTrue("build+140 sweeps took ${elapsedMs}ms", elapsedMs < 1_500)
    }
}
