package com.thaicalendar.desk.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * Instrumented tests บน Android Bitmap/Canvas จริงสำหรับ [CommittedStrokeRenderer] และ [CommittedStrokeBitmapCache]:
 * - พิกเซลของจุดเดียว, เส้นนิ้วความหนาคงที่, เส้นปากกาแรงกด (รวมช่วงขยับช้า <0.5px ต่อช่วง), และเส้นลากข้ามช่อง
 * - Cache แบบ async: resolve บน main ไม่วาดเต็มเดือน, bake พื้นหลังได้พิกเซลเดียวกับ renderer เดิม, tail `< 16`,
 *   flush ที่ `16` (ระหว่างรอยังวาด tail ครบ ไม่หาย/ไม่ซ้อน), ยกเลิกงานแล้วไม่ติดตั้งผล, แยก key ตามเดือน/ขนาด/`density`,
 *   non-prefix invalidation (rollback), `evictMonth` เมื่อว่าง, และ LRU eviction
 * - Story 7: เส้นที่ถูกลบ/ย้อนหายทันที (mask CLEAR บน bitmap เดิม), เส้นที่ถูกคืนวาดทับ, bake ใหม่ได้พิกเซลตรงกับวาดสด,
 *   และเดือน 3,000 เส้นไม่ทำให้ลายมือทั้งเดือนหายระหว่าง bake ใหม่
 */
@RunWith(AndroidJUnit4::class)
class CommittedStrokeRendererTest {

    private val engine = CalendarEngine()
    private val emptyHolidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun layoutFor(
        month: YearMonth = YearMonth.of(2026, 12),
        widthPx: Int = 700,
        heightPx: Int = 500,
        density: Float = 2f,
    ): MonthGridLayout {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = month,
            today = month.atDay(1),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
        )
        return MonthGridLayout(
            widthPx = widthPx.toFloat(),
            heightPx = heightPx.toFloat(),
            rowCount = state.rowCount,
            cells = state.cells,
            density = density,
        )
    }

    private fun makeStroke(
        id: String,
        date: String = "2026-12-10",
        tool: InkTool = InkTool.FINGER,
        points: List<StrokePoint> = listOf(
            StrokePoint(2000, 4000, 1000, 0),
            StrokePoint(8000, 4000, 1000, 20),
        ),
        widthU: Int = 600,
    ): InkStroke = InkStroke(
        id = id,
        v = InkFormat.CURRENT_VERSION,
        date = date,
        tool = tool.code,
        color = MonthInkDefaults.PEN_BLUE_ARGB,
        widthU = widthU,
        frameWidthUm = 0,
        points = points,
        deviceId = "test-dev",
        createdAt = 1_700_000_000_000L,
    )

    private fun countNonTransparentPixels(bmp: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Int {
        var count = 0
        val minX = x0.coerceIn(0, bmp.width - 1)
        val maxX = x1.coerceIn(0, bmp.width - 1)
        val minY = y0.coerceIn(0, bmp.height - 1)
        val maxY = y1.coerceIn(0, bmp.height - 1)
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                if (Color.alpha(bmp.getPixel(x, y)) > 0) count++
            }
        }
        return count
    }

    @Test
    fun drawStroke_rendersSingleDot_fingerLine_slowStylusLine_andCrossCellOverflow() {
        val layout = layoutFor(widthPx = 700, heightPx = 500, density = 2f)
        val placements = layout.placementsByDateIso()
        val p10 = placements.getValue("2026-12-10")
        val p11 = placements.getValue("2026-12-11")
        val strokePaint = CommittedStrokeRenderer.newStrokePaint()
        val dotPaint = CommittedStrokeRenderer.newDotPaint()
        val path = Path()

        // 1. จุดเดียว (single-point dot) วาดลงกึ่งกลางช่อง 10 ธ.ค.
        val dotBmp = Bitmap.createBitmap(700, 500, Bitmap.Config.ARGB_8888)
        val dotStroke = makeStroke("dot-1", points = listOf(StrokePoint(5000, 4000, 1000, 0)))
        CommittedStrokeRenderer.drawStroke(Canvas(dotBmp), dotStroke, p10, 2f, strokePaint, dotPaint, path)
        val dotCenter = p10.cellFrame.fromU(5000, 4000)
        val dotX = (p10.leftPx + dotCenter.x).toInt()
        val dotY = (p10.topPx + dotCenter.y).toInt()
        assertTrue(
            "Single-point tap must draw visible pixels around ($dotX, $dotY)",
            countNonTransparentPixels(dotBmp, dotX - 4, dotY - 4, dotX + 4, dotY + 4) > 0,
        )

        // 2. เส้นนิ้วลากข้ามจากช่อง 10 ไปช่อง 11 (x > 10000u) ต้องมีพิกเซลทั้งในช่อง 10 และช่อง 11
        val crossBmp = Bitmap.createBitmap(700, 500, Bitmap.Config.ARGB_8888)
        val crossStroke = makeStroke(
            "cross-1",
            tool = InkTool.FINGER,
            points = listOf(
                StrokePoint(5000, 4000, 1000, 0),
                StrokePoint(CellFrame.FRAME_WIDTH_U + 5000, 4000, 1000, 30),
            ),
        )
        CommittedStrokeRenderer.drawStroke(Canvas(crossBmp), crossStroke, p10, 2f, strokePaint, dotPaint, path)
        val p10MidX = (p10.leftPx + p10.cellFrame.fromU(5000, 4000).x).toInt()
        val p11MidX = (p11.leftPx + p11.cellFrame.fromU(5000, 4000).x).toInt()
        val rowY = (p10.topPx + p10.cellFrame.fromU(5000, 4000).y).toInt()
        assertTrue(countNonTransparentPixels(crossBmp, p10MidX - 3, rowY - 3, p10MidX + 3, rowY + 3) > 0)
        assertTrue(countNonTransparentPixels(crossBmp, p11MidX - 3, rowY - 3, p11MidX + 3, rowY + 3) > 0)

        // 3. เส้นปากกาแรงกดต่ำที่จุดเริ่มต้นและลากช้าๆ ทีละ <0.5px แต่รวมระยะยาว (20 จุด, รวม > 10px)
        // ต้องวาดเป็นเส้นต่อเนื่องและไม่ถูกมองว่า !hasMovement จนวางจุดหนาที่ปลายเส้นผิดตำแหน่ง
        val slowPts = (0..25).map { step ->
            StrokePoint(x = 2000 + step * 35, y = 4000, p = 200 + step * 30, t = step * 8)
        }
        val slowStylusBmp = Bitmap.createBitmap(700, 500, Bitmap.Config.ARGB_8888)
        val slowStylus = makeStroke("stylus-slow", tool = InkTool.STYLUS, points = slowPts, widthU = 600)
        CommittedStrokeRenderer.drawStroke(Canvas(slowStylusBmp), slowStylus, p10, 2f, strokePaint, dotPaint, path)
        val startPx = p10.cellFrame.fromU(slowPts.first().x, slowPts.first().y)
        val endPx = p10.cellFrame.fromU(slowPts.last().x, slowPts.last().y)
        val sx = (p10.leftPx + startPx.x).toInt()
        val ex = (p10.leftPx + endPx.x).toInt()
        val sy = (p10.topPx + startPx.y).toInt()
        assertTrue(countNonTransparentPixels(slowStylusBmp, sx - 2, sy - 2, sx + 2, sy + 2) > 0)
        assertTrue(countNonTransparentPixels(slowStylusBmp, ex - 2, sy - 2, ex + 2, sy + 2) > 0)
    }

    private fun strokes(prefix: String, count: Int, date: String = "2026-12-10"): List<InkStroke> =
        (0 until count).map { makeStroke("$prefix-$it", date) }

    /** resolve บน main ไม่วาดเต็มเดือนเอง → ต้อง prepare (งานพื้นหลัง) ก่อนจึงมี bitmap */
    private fun CommittedStrokeBitmapCache.prepareBlocking(
        month: YearMonth,
        layout: MonthGridLayout,
        w: Int,
        h: Int,
        list: List<InkStroke>,
    ): Boolean = runBlocking { prepare(month, layout, w, h, list) }

    @Test
    fun bitmapCache_resolveNeverRendersFullMonth_smallListDrawnDirect_largeListWaitsForBackgroundBake() {
        val cache = CommittedStrokeBitmapCache()
        val dec = YearMonth.of(2026, 12)
        val layout = layoutFor(dec)

        // ≤ DIRECT_DRAW_LIMIT เส้นและยังไม่มี bitmap: วาดตรงเป็น tail ทั้งหมด (ไม่มี bitmap) —
        // รวมกรณีเส้นที่ 17 มาถึงก่อน bake แรก (16 เส้น) เสร็จ ลายมือต้องไม่หายวูบ
        val small = strokes("s", CommittedStrokeBitmapCache.DIRECT_DRAW_LIMIT)
        val smallRes = cache.resolve(dec, layout, 700, 500, small)
        assertNull(smallRes.baseBitmap)
        assertEquals(small.map { it.id }, smallRes.tailStrokes.map { it.id })
        assertTrue(smallRes.placements.isNotEmpty())

        // เส้นเยอะ (เช่นเปิดเดือนที่มี 3,000 เส้น) และยังไม่มี bitmap: ไม่วาดลายมือจนกว่างานพื้นหลังเสร็จ
        val big = strokes("b", 200)
        val waiting = cache.resolve(dec, layout, 700, 500, big)
        assertNull(waiting.baseBitmap)
        assertTrue(waiting.tailStrokes.isEmpty())

        // งานพื้นหลังวาดเสร็จ → resolve คืน bitmap ที่พร้อมแล้ว ไม่มี tail และไม่ allocate placements
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, big))
        val ready = cache.resolve(dec, layout, 700, 500, big)
        assertNotNull(ready.baseBitmap)
        assertTrue(ready.tailStrokes.isEmpty())
        assertTrue(ready.placements.isEmpty())
        assertSame(ready.baseBitmap, cache.resolve(dec, layout, 700, 500, big).baseBitmap)

        // ไม่ต้อง bake ซ้ำเมื่อชุดเดิม
        assertFalse(cache.prepareBlocking(dec, layout, 700, 500, big))
    }

    @Test
    fun bitmapCache_bakedBitmapIsPixelIdenticalToSynchronousRenderer() {
        val cache = CommittedStrokeBitmapCache()
        val dec = YearMonth.of(2026, 12)
        val layout = layoutFor(dec)
        val list = (0 until 40).map { i ->
            makeStroke(
                "px-$i",
                date = "2026-12-${(i % 28 + 1).toString().padStart(2, '0')}",
                tool = if (i % 2 == 0) InkTool.FINGER else InkTool.STYLUS,
                points = listOf(
                    StrokePoint(1000 + i * 100, 2000, 300 + i * 10, 0),
                    StrokePoint(6000, 5000 + i * 50, 900, 16),
                    StrokePoint(9000, 3000, 600, 32),
                ),
            )
        }
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, list))
        val baked = cache.resolve(dec, layout, 700, 500, list).baseBitmap!!

        val expected = Bitmap.createBitmap(700, 500, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(expected)
        val placements = layout.placementsByDateIso()
        val sp = CommittedStrokeRenderer.newStrokePaint()
        val dp = CommittedStrokeRenderer.newDotPaint()
        val path = Path()
        for (s in list) CommittedStrokeRenderer.drawStroke(canvas, s, placements.getValue(s.date), 2f, sp, dp, path)
        assertTrue("Background bake must match the synchronous renderer pixel for pixel", expected.sameAs(baked))
    }

    @Test
    fun bitmapCache_tailBelow16_flushAt16_keepsDrawingTailUntilReady_noLostOrDoubledStrokes() {
        val cache = CommittedStrokeBitmapCache()
        val dec = YearMonth.of(2026, 12)
        val layout = layoutFor(dec)
        val base = strokes("base", 100)
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, base))
        val baseBmp = cache.resolve(dec, layout, 700, 500, base).baseBitmap

        // เพิ่ม < 16 เส้น: bitmap เดิม + tail เฉพาะเส้นใหม่ และไม่ต้อง bake
        val plusTwo = base + strokes("t", 2)
        assertFalse(cache.prepareBlocking(dec, layout, 700, 500, plusTwo))
        val tail = cache.resolve(dec, layout, 700, 500, plusTwo)
        assertSame(baseBmp, tail.baseBitmap)
        assertEquals(listOf("t-0", "t-1"), tail.tailStrokes.map { it.id })

        // ครบ 16 เส้นท้ายแต่งาน flush ยังไม่เสร็จ: ยังวาด bitmap เดิม + tail ทั้ง 17 เส้น (ไม่มีเส้นหาย)
        val plus17 = base + strokes("t", CommittedStrokeBitmapCache.FLUSH_THRESHOLD + 1)
        val pending = cache.resolve(dec, layout, 700, 500, plus17)
        assertSame(baseBmp, pending.baseBitmap)
        assertEquals(CommittedStrokeBitmapCache.FLUSH_THRESHOLD + 1, pending.tailStrokes.size)

        // flush เสร็จ: bitmap ใหม่ (ไม่แก้ทับของเดิม) และ tail ว่าง → ไม่วาดซ้อนสองชั้น
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, plus17))
        val flushed = cache.resolve(dec, layout, 700, 500, plus17)
        assertNotNull(flushed.baseBitmap)
        assertNotSame(baseBmp, flushed.baseBitmap)
        assertTrue(flushed.tailStrokes.isEmpty())

        // เส้นที่เพิ่มหลัง flush เสร็จแล้ว: วาดเป็น tail เพียงครั้งเดียวบน bitmap ใหม่ (ไม่หาย ไม่ซ้ำ)
        val plus18 = plus17 + makeStroke("late-1")
        val afterLate = cache.resolve(dec, layout, 700, 500, plus18)
        assertSame(flushed.baseBitmap, afterLate.baseBitmap)
        assertEquals(listOf("late-1"), afterLate.tailStrokes.map { it.id })
    }

    @Test
    fun bitmapCache_cancelledBakeInstallsNothing_andOtherMonthOrSizeNeverReusesBitmap() {
        val gate = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        try {
            val cache = CommittedStrokeBitmapCache(renderDispatcher = dispatcher)
            val dec = YearMonth.of(2026, 12)
            val jan = YearMonth.of(2027, 1)
            val layout = layoutFor(dec)
            val big = strokes("c", 300)

            // บล็อก render thread ไว้ แล้วยกเลิกงาน (เหมือนพลิกเดือน/หมุนจอระหว่างวาด) → ไม่ติดตั้งผลของงานเก่า
            executor.execute { gate.await() }
            runBlocking {
                val job = launch { cache.prepare(dec, layout, 700, 500, big) }
                delay(50)
                job.cancel()
                gate.countDown()
                job.join()
            }
            assertNull(cache.resolve(dec, layout, 700, 500, big).baseBitmap)

            assertTrue(runBlocking { cache.prepare(dec, layout, 700, 500, big) })
            assertNotNull(cache.resolve(dec, layout, 700, 500, big).baseBitmap)

            // เดือนอื่น: ไม่แสดงลายมือของเดือนธันวาคม
            val janLayout = layoutFor(jan)
            val janStrokes = strokes("j", 300, date = "2027-01-10")
            assertNull(cache.resolve(jan, janLayout, 700, 500, janStrokes).baseBitmap)

            // ขนาดตารางใหม่ (หมุนจอ): ไม่ยืด bitmap ขนาดเก่า — รอ bake ใหม่ตามขนาดใหม่
            val rotated = layoutFor(dec, widthPx = 500, heightPx = 700)
            assertNull(cache.resolve(dec, rotated, 500, 700, big).baseBitmap)
            assertTrue(runBlocking { cache.prepare(dec, rotated, 500, 700, big) })
            val rotatedBmp = cache.resolve(dec, rotated, 500, 700, big).baseBitmap!!
            assertEquals(500, rotatedBmp.width)
            assertEquals(700, rotatedBmp.height)

            // density ใหม่: แยก key
            val dense = layoutFor(dec, density = 3f)
            assertNull(cache.resolve(dec, dense, 700, 500, big).baseBitmap)
        } finally {
            gate.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun bitmapCache_rollback_evictMonth_andLru() {
        val cache = CommittedStrokeBitmapCache(maxEntries = 2)
        val dec = YearMonth.of(2026, 12)
        val jan = YearMonth.of(2027, 1)
        val feb = YearMonth.of(2026, 2)
        val layout = layoutFor(dec)
        val list = strokes("r", 40)
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, list))
        val bmp = cache.resolve(dec, layout, 700, 500, list).baseBitmap

        // Non-prefix (เส้นกลางรายการถูกถอน): Story 7 ใช้ bitmap เดิม + mask เส้นที่ถอนออก จนกว่า bake ใหม่เสร็จ
        val rolledBack = list.filterIndexed { i, _ -> i != 5 }
        val masked = cache.resolve(dec, layout, 700, 500, rolledBack)
        assertSame(bmp, masked.baseBitmap)
        assertEquals(listOf("r-5"), masked.maskedStrokes.map { it.id })
        assertTrue(masked.tailStrokes.isEmpty())
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, rolledBack))
        val rebaked = cache.resolve(dec, layout, 700, 500, rolledBack)
        assertNotSame(bmp, rebaked.baseBitmap)
        assertTrue(rebaked.maskedStrokes.isEmpty())

        // evictMonth เมื่อเส้นว่าง
        val emptyRes = cache.resolve(dec, layout, 700, 500, emptyList())
        assertNull(emptyRes.baseBitmap)
        assertNull(cache.resolve(dec, layout, 700, 500, rolledBack).baseBitmap)

        // LRU eviction (maxEntries = 2): dec, jan, feb → dec ถูกลบ
        val decList = strokes("d", 20, "2026-12-10")
        val janList = strokes("j", 20, "2027-01-10")
        val febList = strokes("f", 20, "2026-02-10")
        val janLayout = layoutFor(jan)
        val febLayout = layoutFor(feb)
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, decList))
        assertTrue(cache.prepareBlocking(jan, janLayout, 700, 500, janList))
        assertTrue(cache.prepareBlocking(feb, febLayout, 700, 500, febList))
        assertNull("Oldest LRU entry (dec) should have been evicted", cache.resolve(dec, layout, 700, 500, decList).baseBitmap)
        assertNotNull(cache.resolve(feb, febLayout, 700, 500, febList).baseBitmap)
    }

    // ---------------- Story 7 ----------------

    /** วาดผล resolve ลง bitmap เปล่าเหมือน MonthGrid */
    private fun composite(resolved: ResolvedCommittedInk, w: Int = 700, h: Int = 500): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        CommittedStrokeRenderer.drawResolved(Canvas(out), resolved, w.toFloat(), h.toFloat(), 2f, CommittedStrokeRenderer.ResolvedPaints())
        return out
    }

    private fun renderDirect(list: List<InkStroke>, layout: MonthGridLayout, w: Int = 700, h: Int = 500): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val placements = layout.placementsByDateIso()
        val sp = CommittedStrokeRenderer.newStrokePaint()
        val dp = CommittedStrokeRenderer.newDotPaint()
        val path = Path()
        for (s in list) CommittedStrokeRenderer.drawStroke(canvas, s, placements.getValue(s.date), 2f, sp, dp, path)
        return out
    }

    private fun bboxOf(stroke: InkStroke, layout: MonthGridLayout): IntArray {
        val p = layout.placementsByDateIso().getValue(stroke.date)
        val xs = stroke.points.map { (p.leftPx + p.cellFrame.fromU(it.x, it.y).x).toInt() }
        val ys = stroke.points.map { (p.topPx + p.cellFrame.fromU(it.x, it.y).y).toInt() }
        return intArrayOf(xs.min() - 8, ys.min() - 8, xs.max() + 8, ys.max() + 8)
    }

    @Test
    fun story7_erasedBakedStrokeIsMaskedImmediately_otherInkUntouched_rebakeMatchesDirectRender() {
        val cache = CommittedStrokeBitmapCache()
        val dec = YearMonth.of(2026, 12)
        val layout = layoutFor(dec)
        val a = makeStroke("a", date = "2026-12-10")
        val b = makeStroke("b", date = "2026-12-20", tool = InkTool.STYLUS)
        val filler = strokes("f", 20, date = "2026-12-03")
        val all = listOf(a) + filler + listOf(b)
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, all))
        val before = composite(cache.resolve(dec, layout, 700, 500, all))

        // ลบ a และ b (เส้นที่อยู่ใน bitmap แล้ว)
        val afterErase = filler
        val resolved = cache.resolve(dec, layout, 700, 500, afterErase)
        assertNotNull("handwriting must not vanish while rebaking", resolved.baseBitmap)
        assertEquals(setOf("a", "b"), resolved.maskedStrokes.map { it.id }.toSet())
        val masked = composite(resolved)
        val ra = bboxOf(a, layout)
        val rb = bboxOf(b, layout)
        assertTrue(countNonTransparentPixels(before, ra[0], ra[1], ra[2], ra[3]) > 0)
        assertEquals("erased stroke a must disappear immediately", 0, countNonTransparentPixels(masked, ra[0], ra[1], ra[2], ra[3]))
        assertEquals("erased stroke b must disappear immediately", 0, countNonTransparentPixels(masked, rb[0], rb[1], rb[2], rb[3]))
        // ลายมือที่เหลือ (ช่อง 3 ธ.ค.) ยังเหมือนเดิม
        val rf = bboxOf(filler[0], layout)
        for (y in rf[1].coerceAtLeast(0)..rf[3].coerceAtMost(499)) {
            for (x in rf[0].coerceAtLeast(0)..rf[2].coerceAtMost(699)) {
                assertEquals(before.getPixel(x, y), masked.getPixel(x, y))
            }
        }

        // bake ใหม่เบื้องหลัง → ไม่มี mask และพิกเซลตรงกับวาดสดทุกจุด
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, afterErase))
        val rebaked = cache.resolve(dec, layout, 700, 500, afterErase)
        assertTrue(rebaked.maskedStrokes.isEmpty())
        assertTrue(rebaked.tailStrokes.isEmpty())
        assertTrue(renderDirect(afterErase, layout).sameAs(composite(rebaked)))
    }

    @Test
    fun story7_restoredStrokeDrawnOnTopImmediately_beforeAndAfterRebake() {
        val cache = CommittedStrokeBitmapCache()
        val dec = YearMonth.of(2026, 12)
        val layout = layoutFor(dec)
        val a = makeStroke("a", date = "2026-12-10")
        val filler = strokes("f", 20, date = "2026-12-03")
        val all = listOf(a) + filler
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, all))

        // ย้อนการลบก่อน bake ใหม่: a ยังอยู่ใน bitmap เดิม → ไม่ต้อง mask ไม่ต้องวาดซ้ำ
        val restoredEarly = filler + a
        val early = cache.resolve(dec, layout, 700, 500, restoredEarly)
        assertTrue(early.maskedStrokes.isEmpty())
        assertTrue(early.tailStrokes.isEmpty())
        val ra = bboxOf(a, layout)
        assertTrue(countNonTransparentPixels(composite(early), ra[0], ra[1], ra[2], ra[3]) > 0)

        // ลบ → bake ใหม่ (ไม่มี a) → ย้อน: a กลับมาเป็นเส้นเพิ่มทันที (ลำดับจริงกลับมาเมื่อ bake ใหม่)
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, filler))
        val restoredLate = listOf(a) + filler
        val late = cache.resolve(dec, layout, 700, 500, restoredLate)
        assertNotNull(late.baseBitmap)
        assertEquals(listOf("a"), late.tailStrokes.map { it.id })
        assertTrue(countNonTransparentPixels(composite(late), ra[0], ra[1], ra[2], ra[3]) > 0)
        // memo ตาม identity ของรายการ: เฟรมถัดไปไม่คำนวณใหม่
        assertSame(late, cache.resolve(dec, layout, 700, 500, restoredLate))
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, restoredLate))
        assertTrue(renderDirect(restoredLate, layout).sameAs(composite(cache.resolve(dec, layout, 700, 500, restoredLate))))
    }

    @Test
    fun story7_month3000Strokes_eraseAndUndoOldStroke_keepBitmapVisible_andResolveIsFast() {
        val cache = CommittedStrokeBitmapCache()
        val dec = YearMonth.of(2026, 12)
        val layout = layoutFor(dec)
        val all = (0 until 3_000).map { i ->
            makeStroke("m-$i", date = "2026-12-${(i % 31 + 1).toString().padStart(2, '0')}")
        }
        assertTrue(cache.prepareBlocking(dec, layout, 700, 500, all))
        val baseBmp = cache.resolve(dec, layout, 700, 500, all).baseBitmap
        assertNotNull(baseBmp)

        val erased = all.filterIndexed { i, _ -> i != 7 }
        val t0 = System.nanoTime()
        val res = cache.resolve(dec, layout, 700, 500, erased)
        val diffMs = (System.nanoTime() - t0) / 1_000_000
        assertSame("other handwriting must stay visible while rebaking", baseBmp, res.baseBitmap)
        assertEquals(listOf("m-7"), res.maskedStrokes.map { it.id })
        assertTrue("diff of 3,000 strokes took ${diffMs}ms on main", diffMs < 100)

        // ย้อนการลบ (รายการกลับมาเหมือนเดิม) ก่อน bake ใหม่: prefix ตรง → bitmap เดิม ไม่มี mask
        val undone = ArrayList(all)
        val back = cache.resolve(dec, layout, 700, 500, undone)
        assertSame(baseBmp, back.baseBitmap)
        assertTrue(back.maskedStrokes.isEmpty())
        assertTrue(back.tailStrokes.isEmpty())
    }
}
