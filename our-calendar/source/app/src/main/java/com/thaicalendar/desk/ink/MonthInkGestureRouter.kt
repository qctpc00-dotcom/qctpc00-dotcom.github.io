package com.thaicalendar.desk.ink

import com.thaicalendar.desk.month.CellRect
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.dayNumberHitRect
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokeRecorder
import com.thaicalendar.inkstore.StrokeDraft
import java.time.LocalDate
import java.util.UUID

/** ค่าความหนาปากกา/นิ้ว และความหนาขั้นต่ำ (หน้าเดือน: 2.2/3.2/1.25dp; day-sheet: 6.0/8.0/0dp) */
data class StrokeWidthConfig(
    val fingerWidthDp: Float,
    val penMaxWidthDp: Float,
    val minDisplayWidthDp: Float,
)

/** ค่ามาตรฐานของหมึกบนหน้าเดือน (Story 6–8) */
object MonthInkDefaults {
    const val PEN_BLUE_ARGB: Int = 0xFF1546B0.toInt()

    /** รัศมียางลบเริ่มต้น (มติผู้ใช้ 2026-12-05: 12dp ปรับจากผลเครื่องจริงได้) */
    const val ERASER_RADIUS_DP: Float = 12f

    /** สีขอบวงกลมตัวชี้ยางลบระหว่างลาก (มติผู้ใช้ 2026-12-05) */
    const val ERASER_RING_ARGB: Int = 0xFFF0A19C.toInt()

    /** ความหนาขอบวงกลมตัวชี้ยางลบ */
    const val ERASER_RING_WIDTH_DP: Float = 2f

    /** พรีวิวเส้นที่ยางลบโดน: วาดทับด้วยสีกระดาษ alpha 70% กว้างกว่าเดิม 1px */
    const val ERASE_FADE_ALPHA: Float = 0.70f
    const val ERASE_FADE_EXTRA_WIDTH_PX: Float = 1f
    const val MONTH_FINGER_WIDTH_DP: Float = 2.2f
    const val MONTH_PEN_MAX_WIDTH_DP: Float = 3.2f

    /** ความหนาหัวปากกาใน `day-sheet` (มติผู้ใช้ 2026-12-05: นิ้ว 6dp / ปากกาสูงสุด 8dp, ไม่มีขั้นต่ำ 1.25dp) */
    const val DAY_SHEET_FINGER_WIDTH_DP: Float = 6.0f
    const val DAY_SHEET_PEN_MAX_WIDTH_DP: Float = 8.0f

    val MONTH_WIDTH_CONFIG = StrokeWidthConfig(
        fingerWidthDp = MONTH_FINGER_WIDTH_DP,
        penMaxWidthDp = MONTH_PEN_MAX_WIDTH_DP,
        minDisplayWidthDp = CellFrame.MONTH_VIEW_MIN_STROKE_WIDTH_DP.toFloat(),
    )

    val DAY_SHEET_WIDTH_CONFIG = StrokeWidthConfig(
        fingerWidthDp = DAY_SHEET_FINGER_WIDTH_DP,
        penMaxWidthDp = DAY_SHEET_PEN_MAX_WIDTH_DP,
        minDisplayWidthDp = 0f,
    )

    /** MotionEvent.FLAG_CANCELED (API 33+) */
    const val FLAG_CANCELED: Int = 0x20

    /** placeholder deviceId สำหรับ optimistic preview stroke ก่อน Room ส่งแถวที่บันทึกจริงกลับมา */
    const val PREVIEW_DEVICE_ID: String = "local-pending"

    /** ความหนาต่อจุดของปากกาที่แปรตามแรงกด โดยคงขั้นต่ำที่กำหนด และให้ใกล้เคียง StockBrushes.pressurePen V1 */
    fun stylusPointWidthPx(
        baseWidthPx: Float,
        pressure01: Float,
        minDisplayWidthPx: Float,
    ): Float {
        val p = if (pressure01.isFinite()) pressure01.coerceIn(0f, 1f) else 0f
        return maxOf(minDisplayWidthPx, baseWidthPx * (0.35f + 0.65f * p))
    }

    /** ความหนาตอนวาดสดบนทาง Canvas */
    fun liveStrokeWidthPx(
        tool: InputTool,
        pressure01: Float,
        density: Float,
        widthConfig: StrokeWidthConfig = MONTH_WIDTH_CONFIG,
        widthMultiplier: Float = 1f,
    ): Float {
        val minPx = widthConfig.minDisplayWidthDp * density
        val scale = if (widthMultiplier.isFinite() && widthMultiplier > 0f) widthMultiplier else 1f
        return if (tool.isPen) {
            stylusPointWidthPx(widthConfig.penMaxWidthDp * scale * density, pressure01, minPx)
        } else {
            maxOf(minPx, widthConfig.fingerWidthDp * scale * density)
        }
    }

    /** ความหนาฐานตอนบันทึกเป็น widthU */
    fun strokeWidthDp(
        tool: InputTool,
        widthConfig: StrokeWidthConfig = MONTH_WIDTH_CONFIG,
        widthMultiplier: Float = 1f,
    ): Float {
        val scale = if (widthMultiplier.isFinite() && widthMultiplier > 0f) widthMultiplier else 1f
        return (if (tool.isPen) widthConfig.penMaxWidthDp else widthConfig.fingerWidthDp) * scale
    }
}

/** พิกัดช่องวันในตารางเดือน (หน่วย px เทียบมุมซ้ายบนของ MonthGrid) */
data class DayCellPlacement(
    val date: LocalDate,
    val row: Int,
    val col: Int,
    val leftPx: Float,
    val topPx: Float,
    val cellFrame: CellFrame,
    val frameWidthUm: Int,
) {
    val dateIso: String = date.toString()
}

/** เรขาคณิตแผ่นเขียนช่องเดียวใน `day-sheet` (พิกัด px เทียบมุมซ้ายบนของ `pad`) */
data class DaySheetSurfaceLayout(
    val placement: DayCellPlacement,
    val widthPx: Float,
    val heightPx: Float,
    val density: Float,
) {
    val isValid: Boolean
        get() = widthPx > 0f && widthPx.isFinite() &&
            heightPx > 0f && heightPx.isFinite() &&
            density > 0f && density.isFinite()

    fun contains(x: Float, y: Float): Boolean =
        isValid && x.isFinite() && y.isFinite() && x >= 0f && x < widthPx && y >= 0f && y < heightPx

    companion object {
        fun forDate(
            date: LocalDate,
            widthPx: Float,
            heightPx: Float,
            density: Float,
            xdpi: Float = 0f,
        ): DaySheetSurfaceLayout {
            val frame = CellFrame.forDate(date, widthPx.toDouble(), heightPx.toDouble())
            val frameWidthUm = CellFrame.frameWidthUm(frame.fittedFrameWidth, xdpi.toDouble())
            val placement = DayCellPlacement(
                date = date,
                row = 0,
                col = 0,
                leftPx = 0f,
                topPx = 0f,
                cellFrame = frame,
                frameWidthUm = frameWidthUm,
            )
            return DaySheetSurfaceLayout(
                placement = placement,
                widthPx = widthPx,
                heightPx = heightPx,
                density = density,
            )
        }
    }
}

/**
 * เรขาคณิตของตารางเดือน (7 คอลัมน์ × 4..6 แถวสูงเท่ากันเต็มพื้นที่)
 * ใช้ร่วมกันระหว่าง [MonthInkGestureRouter] (ผูกจุดแรกกับช่องวัน) และตัววาดเส้นที่เก็บแล้ว
 */
data class MonthGridLayout(
    val widthPx: Float,
    val heightPx: Float,
    val rowCount: Int,
    val cells: List<MonthCellUiModel>,
    val density: Float,
    val xdpi: Float = 0f,
    val metrics: CalendarMetrics = CalendarMetrics.Compact,
    val cellGapPx: Float = 0f,
) {
    private val effectiveGapPx: Float
        get() = if (cellGapPx.isFinite()) cellGapPx.coerceAtLeast(0f) else 0f

    val isValid: Boolean
        get() = widthPx > 0f && widthPx.isFinite() &&
            heightPx > 0f && heightPx.isFinite() &&
            rowCount in 4..6 &&
            density > 0f && density.isFinite() &&
            cells.size == rowCount * COLUMNS &&
            cellWidthPx > 0f && cellHeightPx > 0f

    val cellWidthPx: Float
        get() = if (widthPx > 0f) ((widthPx - effectiveGapPx * (COLUMNS - 1)) / COLUMNS).coerceAtLeast(0f) else 0f

    val cellHeightPx: Float
        get() = if (heightPx > 0f && rowCount > 0) {
            ((heightPx - effectiveGapPx * (rowCount - 1)) / rowCount).coerceAtLeast(0f)
        } else {
            0f
        }

    /** คืนช่องวัน (`MonthCellUiModel.Day`) ที่จุด `(xPx, yPx)` ตกอยู่ หรือ `null` ถ้าเป็นช่องว่าง/นอกตาราง */
    fun hitTestDayCell(xPx: Float, yPx: Float): DayCellPlacement? {
        if (!isValid) return null
        if (!xPx.isFinite() || !yPx.isFinite()) return null
        if (xPx < 0f || xPx >= widthPx || yPx < 0f || yPx >= heightPx) return null

        val cw = cellWidthPx
        val ch = cellHeightPx
        val gap = effectiveGapPx
        val col = (xPx / (cw + gap)).toInt().coerceIn(0, COLUMNS - 1)
        val row = (yPx / (ch + gap)).toInt().coerceIn(0, rowCount - 1)
        val cell = cells.getOrNull(row * COLUMNS + col) as? MonthCellUiModel.Day ?: return null
        return buildPlacement(cell.date, row, col, cw, ch)
    }

    /** แผนที่ `YYYY-MM-DD -> DayCellPlacement` สำหรับวาดเส้นที่เก็บแล้วทุกช่องในเดือนนี้ */
    fun placementsByDateIso(): Map<String, DayCellPlacement> {
        if (!isValid) return emptyMap()
        val cw = cellWidthPx
        val ch = cellHeightPx
        val map = HashMap<String, DayCellPlacement>(cells.size)
        for (index in cells.indices) {
            val cell = cells[index] as? MonthCellUiModel.Day ?: continue
            val row = index / COLUMNS
            val col = index % COLUMNS
            val placement = buildPlacement(cell.date, row, col, cw, ch)
            map[placement.dateIso] = placement
        }
        return map
    }

    /** กรอบแตะเลขวันที่ (`≥ 72×48dp` กึ่งกลางที่ตัวเลข จำกัดในกรอบช่อง) ใช้แหล่งความจริงเดียวกับ `DayCell` */
    fun dayNumberRectFor(placement: DayCellPlacement): CellRect = dayNumberHitRect(
        cellLeftPx = placement.leftPx,
        cellTopPx = placement.topPx,
        cellWidthPx = cellWidthPx,
        cellHeightPx = cellHeightPx,
        metrics = metrics,
        rowCount = rowCount,
        density = density,
    )

    private fun buildPlacement(
        date: LocalDate,
        row: Int,
        col: Int,
        cw: Float,
        ch: Float,
    ): DayCellPlacement {
        val gap = effectiveGapPx
        val frame = CellFrame(rows = rowCount, cellWidth = cw.toDouble(), cellHeight = ch.toDouble())
        val frameWidthUm = CellFrame.frameWidthUm(frame.fittedFrameWidth, xdpi.toDouble())
        return DayCellPlacement(
            date = date,
            row = row,
            col = col,
            leftPx = col * (cw + gap),
            topPx = row * (ch + gap),
            cellFrame = frame,
            frameWidthUm = frameWidthUm,
        )
    }

    companion object {
        const val COLUMNS: Int = 7
    }
}

/** จุดสัมผัส 1 ตัวอย่าง (พิกัด px เทียบมุมซ้ายบนของ MonthGrid) */
data class TouchSample(
    val x: Float,
    val y: Float,
    val pressure: Float,
    val eventTimeMs: Long,
)

/**
 * Pure-Kotlin gesture router สำหรับการเขียนลายมือลงหน้าเดือนโดยตรง (R-002, R-007):
 * - ผูกเส้นกับวันที่ของช่องที่จุดแรกอยู่เสมอ แม้ลากเลยไปช่องอื่นหรือเลยขอบตาราง
 * - ปฏิเสธช่องว่าง (`empty-cell`) และพื้นที่นอกตารางตั้งแต่ `ACTION_DOWN`
 * - กันฝ่ามือด้วย [PalmRejectionFilter] (`75dp`, ปากกาชนะนิ้ว + cooldown `500ms`, ขยายเป็นฝ่ามือกลางเส้น, API 33+ `FLAG_CANCELED`)
 * - เขียนทีละ 1 จุดสัมผัส (จุดที่สองไม่มีผล ยกเว้นปากกาที่ยกเลิกเส้นนิ้ว)
 * - เก็บจุดผ่าน [StrokeRecorder] แล้วคืน [StrokeDraft] + optimistic [InkStroke] ทันทีเมื่อยกนิ้ว/ปากกา (`ACTION_UP`)
 * - แจ้งสถานะ `isDrawingInProgress` เพื่อล็อก `tool-rail` และชะลอคืนเดือน 2 นาที / เที่ยงคืน
 * - Story 7: อ่านสีปากกาตอน `ACTION_DOWN` ([colorArgbProvider]); โหมดยางลบ ([toolModeProvider] = ERASER หรือปลายยางลบของ
 *   ปากกา active `TOOL_TYPE_ERASER`) เริ่มได้ทุกจุดในตาราง (รวมช่องว่าง) ไม่สร้างหมึก สะสม id ของเส้นที่ลากผ่าน
 *   ([EraserHitTester]) แล้วคืน [UpOutcome.EraseFinished] เมื่อยกนิ้ว; ยกเลิก/สันมือ/พลิกเดือน = ไม่ลบอะไร
 *   ใช้กติกา palm / ทีละจุดสัมผัส / ปากกาชนะนิ้ว / `isDrawingInProgress` เหมือนการเขียน
 */
class MonthInkGestureRouter(
    private val palmFilter: PalmRejectionFilter,
    private val colorArgbProvider: () -> Int = { MonthInkDefaults.PEN_BLUE_ARGB },
    private val toolModeProvider: () -> ToolMode = { ToolMode.PEN },
    private val strokesProvider: () -> List<InkStroke> = { emptyList() },
    private val eraserRadiusDp: Float = MonthInkDefaults.ERASER_RADIUS_DP,
    private val fingerCooldownMs: Long = PalmRejectionFilter.DEFAULT_FINGER_COOLDOWN_MS,
    private val epochMillisProvider: () -> Long = System::currentTimeMillis,
    private val elapsedRealtimeMsProvider: () -> Long = { System.nanoTime() / 1_000_000L },
    private val idGenerator: () -> String = { UUID.randomUUID().toString().lowercase() },
    private val onDrawingInProgressChanged: (Boolean) -> Unit = {},
    private val widthConfig: StrokeWidthConfig = MonthInkDefaults.MONTH_WIDTH_CONFIG,
    private val widthMultiplierProvider: () -> Float = { 1f },
    private val disambiguator: CellGestureDisambiguator? = null,
    private val pageProvider: (LocalDate) -> Int = { 0 },
) {
    sealed interface DownOutcome {
        data object Ignored : DownOutcome
        data class CanceledOnly(
            val canceledPointerId: Int,
            val canceledWasErase: Boolean = false,
            val canceledWasDeferred: Boolean = false,
        ) : DownOutcome

        data class Started(
            val pointerId: Int,
            val tool: InputTool,
            val date: LocalDate,
            val canceledPointerId: Int? = null,
            val canceledWasErase: Boolean = false,
            val canceledWasDeferred: Boolean = false,
            /** true เมื่อต้องตั้ง timer 600ms สำหรับแตะค้างเปิด `day-sheet` */
            val armLongPress: Boolean = false,
        ) : DownOutcome

        /** แตะลงบนเลขวันที่: หน่วงการเริ่มเส้น/ยางลบไว้เพื่อรอแยกระหว่างแตะเปิด `day-sheet` กับลาก > 8dp */
        data class PendingDayNumber(
            val pointerId: Int,
            val tool: InputTool,
            val date: LocalDate,
            val armLongPress: Boolean,
            val isEraser: Boolean,
            val canceledPointerId: Int? = null,
            val canceledWasErase: Boolean = false,
            val canceledWasDeferred: Boolean = false,
        ) : DownOutcome

        /** เริ่มลากยางลบ (ไม่สร้างหมึก) [newHits] = เส้นที่โดนตั้งแต่จุดแรก */
        data class EraseStarted(
            val pointerId: Int,
            val tool: InputTool,
            val x: Float,
            val y: Float,
            val newHits: List<String>,
            val canceledPointerId: Int? = null,
            val canceledWasErase: Boolean = false,
            val canceledWasDeferred: Boolean = false,
        ) : DownOutcome
    }

    sealed interface MoveOutcome {
        data object Ignored : MoveOutcome
        data class Appended(val pointerId: Int, val tool: InputTool) : MoveOutcome
        data class CancelLongPressAndAppended(val pointerId: Int, val tool: InputTool) : MoveOutcome
        data class StillPendingDeferred(val pointerId: Int) : MoveOutcome
        data class DeferredStrokeStarted(
            val pointerId: Int,
            val tool: InputTool,
            val date: LocalDate,
            val colorArgb: Int,
            val bufferedSamples: List<TouchSample>,
        ) : MoveOutcome

        data class DeferredEraseStarted(
            val pointerId: Int,
            val tool: InputTool,
            val x: Float,
            val y: Float,
            val newHits: List<String>,
        ) : MoveOutcome

        data class CanceledByPalm(val pointerId: Int, val wasErase: Boolean = false, val wasDeferred: Boolean = false) : MoveOutcome

        /** ยางลบเลื่อน: ตำแหน่งล่าสุด + เส้นที่โดนเพิ่ม */
        data class EraseMoved(val pointerId: Int, val x: Float, val y: Float, val newHits: List<String>) : MoveOutcome
    }

    sealed interface UpOutcome {
        data object Ignored : UpOutcome
        data class Canceled(val pointerId: Int, val wasErase: Boolean = false, val wasDeferred: Boolean = false) : UpOutcome
        data class Finished(
            val pointerId: Int,
            val draft: StrokeDraft,
            val previewStroke: InkStroke,
        ) : UpOutcome

        /** ยกยางลบ: [strokeIds] = ทุกเส้นที่ลากผ่าน (ว่างได้ → ไม่ต้องลบอะไร) */
        data class EraseFinished(val pointerId: Int, val strokeIds: List<String>) : UpOutcome

        /** แตะสั้นบนเลขวันที่ (≤ 8dp, < 600ms) → เปิด `day-sheet` โดยไม่เกิดจุดหมึก/ไม่ลบเส้น */
        data class OpenDaySheet(val pointerId: Int, val date: LocalDate) : UpOutcome
    }

    sealed interface LongPressOutcome {
        data object Ignored : LongPressOutcome
        data class OpenDaySheet(
            val pointerId: Int,
            val date: LocalDate,
            val cancelLiveStroke: Boolean,
        ) : LongPressOutcome
    }

    private class ActiveStroke(
        val pointerId: Int,
        val inputTool: InputTool,
        val inkTool: InkTool,
        val placement: DayCellPlacement,
        val recorder: StrokeRecorder,
        var lastNonZeroPressure: Float,
    )

    private class ActiveErase(
        val pointerId: Int,
        val inputTool: InputTool,
        val tester: EraserHitTester,
        val radiusPx: Float,
        var lastX: Float,
        var lastY: Float,
        val hits: LinkedHashSet<String>,
    )

    private var active: ActiveStroke? = null
    private var activeErase: ActiveErase? = null
    private val penPointers = HashSet<Int>()
    private var lastStylusUpMs: Long? = null

    private var lastMonthLayout: MonthGridLayout? = null
    private var lastDensity: Float = 1f

    private var cachedTester: EraserHitTester? = null
    private var cachedTesterStrokes: List<InkStroke>? = null
    private var cachedTesterLayout: MonthGridLayout? = null

    private var cachedSingleTester: EraserHitTester? = null
    private var cachedSingleStrokes: List<InkStroke>? = null
    private var cachedSingleSurface: DaySheetSurfaceLayout? = null

    val isDrawingInProgress: Boolean
        get() = active != null || activeErase != null

    val isErasing: Boolean
        get() = activeErase != null

    val activePointerId: Int?
        get() = active?.pointerId ?: activeErase?.pointerId ?: disambiguator?.pendingPointerId

    /** id ของเส้นที่ยางลบที่กำลังลากโดนแล้ว (เรียงตามลำดับที่โดน) */
    val activeEraseHits: List<String>
        get() = activeErase?.hits?.toList() ?: emptyList()

    /** true เมื่อมีเส้นค้างอยู่หรือมีสถานะปากกาค้างอยู่ (ใช้ล้างสถานะค้างเมื่อได้ ACTION_DOWN ใหม่หลัง event หล่น) */
    val hasPendingPointers: Boolean
        get() = active != null || activeErase != null || disambiguator?.pendingPointerId != null ||
            penPointers.isNotEmpty() || palmFilter.isStylusActive

    /** ตรวจว่าปากกากำลังแตะอยู่หรือยังอยู่ในช่วง cooldown 500ms หลังยกปากกา (ใช้ร่วมกับ tool-rail) */
    fun isStylusBlockingFinger(timeMs: Long): Boolean {
        if (palmFilter.isStylusActive || penPointers.isNotEmpty()) return true
        val lastUp = lastStylusUpMs ?: return false
        return timeMs - lastUp < fingerCooldownMs
    }

    fun onPointerDown(
        layout: MonthGridLayout,
        pointerId: Int,
        tool: InputTool,
        x: Float,
        y: Float,
        pressure: Float,
        touchMajorPx: Float,
        eventTimeMs: Long,
    ): DownOutcome {
        if (tool.isPen && !penPointers.add(pointerId)) {
            return DownOutcome.Ignored
        }
        if (!palmFilter.acceptDown(tool, touchMajorPx, eventTimeMs)) {
            return DownOutcome.Ignored
        }
        lastMonthLayout = layout
        lastDensity = layout.density
        // ปลายยางลบของปากกา = ยางลบชั่วคราวเสมอ; นิ้ว/ปากกาลบเมื่อปุ่มที่เลือกเป็นยางลบ (อ่านตอน DOWN)
        val erasing = tool == InputTool.ERASER || toolModeProvider() == ToolMode.ERASER

        val currentTool = active?.inputTool ?: activeErase?.inputTool ?: disambiguator?.pendingTool
        if (currentTool != null) {
            if (tool.isPen && !currentTool.isPen) {
                // ปากกาชนะนิ้ว: ถ้าจุดใหม่เริ่มได้ ให้สลับ active ตรงๆ โดยไม่ส่ง drawingInProgress=false คั่นกลาง
                val wasDrawing = isDrawingInProgress
                val canceledWasErase = activeErase != null || disambiguator?.isPendingDeferredEraser == true
                val canceledWasDeferred = disambiguator?.isDeferredPending == true
                val canceledId = activePointerId ?: pointerId
                if (erasing) {
                    if (!isInsideGrid(layout, x, y)) {
                        cancelActiveInternal()
                        return DownOutcome.CanceledOnly(canceledId, canceledWasErase, canceledWasDeferred)
                    }
                    dropActiveSilently()
                    val hit = layout.hitTestDayCell(x, y)
                    if (disambiguator != null && hit != null) {
                        val decision = disambiguator.onPointerDown(
                            pointerId = pointerId,
                            tool = tool,
                            erasing = true,
                            placement = hit,
                            x = x,
                            y = y,
                            pressure = pressure,
                            eventTimeMs = eventTimeMs,
                            nowElapsedMs = elapsedRealtimeMsProvider(),
                            isInsideDayNumber = layout.dayNumberRectFor(hit).contains(x, y),
                        )
                        if (decision is CellGestureDisambiguator.DownDecision.DeferEraserOnDayNumber) {
                            if (wasDrawing) onDrawingInProgressChanged(false)
                            return DownOutcome.PendingDayNumber(
                                pointerId = pointerId,
                                tool = tool,
                                date = hit.date,
                                armLongPress = false,
                                isEraser = true,
                                canceledPointerId = canceledId,
                                canceledWasErase = canceledWasErase,
                                canceledWasDeferred = canceledWasDeferred,
                            )
                        }
                    }
                    val started = startErase(layout, pointerId, tool, x, y)
                    if (!wasDrawing) onDrawingInProgressChanged(true)
                    return started.copy(
                        canceledPointerId = canceledId,
                        canceledWasErase = canceledWasErase,
                        canceledWasDeferred = canceledWasDeferred,
                    )
                }
                val hit = layout.hitTestDayCell(x, y)
                if (hit == null) {
                    cancelActiveInternal()
                    return DownOutcome.CanceledOnly(canceledId, canceledWasErase, canceledWasDeferred)
                }
                dropActiveSilently()
                val outcome = beginPenDownOnMonth(
                    layout = layout,
                    hit = hit,
                    pointerId = pointerId,
                    tool = tool,
                    x = x,
                    y = y,
                    pressure = pressure,
                    eventTimeMs = eventTimeMs,
                    canceledPointerId = canceledId,
                    canceledWasErase = canceledWasErase,
                    canceledWasDeferred = canceledWasDeferred,
                    notifyDrawingStarted = !wasDrawing,
                    notifyDrawingStoppedIfDeferred = wasDrawing,
                )
                return outcome
            } else {
                // เขียน/ลบทีละ 1 จุดสัมผัส: จุดที่สองไม่มีผลต่อสิ่งที่กำลังลาก
                return DownOutcome.Ignored
            }
        }

        if (erasing) {
            // ยางลบเริ่มได้ทุกจุดในตาราง (รวมช่องว่าง เพราะไม่สร้างหมึก)
            if (!isInsideGrid(layout, x, y)) return DownOutcome.Ignored
            val hit = layout.hitTestDayCell(x, y)
            if (disambiguator != null && hit != null) {
                val insideNumber = layout.dayNumberRectFor(hit).contains(x, y)
                val decision = disambiguator.onPointerDown(
                    pointerId = pointerId,
                    tool = tool,
                    erasing = true,
                    placement = hit,
                    x = x,
                    y = y,
                    pressure = pressure,
                    eventTimeMs = eventTimeMs,
                    nowElapsedMs = elapsedRealtimeMsProvider(),
                    isInsideDayNumber = insideNumber,
                )
                if (decision is CellGestureDisambiguator.DownDecision.DeferEraserOnDayNumber) {
                    return DownOutcome.PendingDayNumber(
                        pointerId = pointerId,
                        tool = tool,
                        date = hit.date,
                        armLongPress = false,
                        isEraser = true,
                    )
                }
            }
            val started = startErase(layout, pointerId, tool, x, y)
            onDrawingInProgressChanged(true)
            return started
        }

        // โหมดปลดการเลือกเครื่องมือ (ToolMode.NONE): ไม่สร้างหมึกและไม่ลบ แต่ยังแตะเลขวันที่เพื่อเปิด day-sheet ได้
        if (toolModeProvider() == ToolMode.NONE) {
            val hit = layout.hitTestDayCell(x, y) ?: return DownOutcome.Ignored
            if (disambiguator != null && layout.dayNumberRectFor(hit).contains(x, y)) {
                val decision = disambiguator.onPointerDown(
                    pointerId = pointerId,
                    tool = tool,
                    erasing = true,
                    placement = hit,
                    x = x,
                    y = y,
                    pressure = pressure,
                    eventTimeMs = eventTimeMs,
                    nowElapsedMs = elapsedRealtimeMsProvider(),
                    isInsideDayNumber = true,
                )
                if (decision is CellGestureDisambiguator.DownDecision.DeferEraserOnDayNumber) {
                    return DownOutcome.PendingDayNumber(
                        pointerId = pointerId,
                        tool = tool,
                        date = hit.date,
                        armLongPress = false,
                        isEraser = true,
                    )
                }
            }
            return DownOutcome.Ignored
        }

        val hit = layout.hitTestDayCell(x, y) ?: return DownOutcome.Ignored
        return beginPenDownOnMonth(
            layout = layout,
            hit = hit,
            pointerId = pointerId,
            tool = tool,
            x = x,
            y = y,
            pressure = pressure,
            eventTimeMs = eventTimeMs,
            canceledPointerId = null,
            canceledWasErase = false,
            canceledWasDeferred = false,
            notifyDrawingStarted = true,
            notifyDrawingStoppedIfDeferred = false,
        )
    }

    /** โหมดช่องเดียวสำหรับ `day-sheet` (ไม่มีการแยกท่าทางขยายซ้อน; เขียน/ลบทันทีในกรอบแผ่น) */
    fun onPointerDownSingleCell(
        surface: DaySheetSurfaceLayout,
        pointerId: Int,
        tool: InputTool,
        x: Float,
        y: Float,
        pressure: Float,
        touchMajorPx: Float,
        eventTimeMs: Long,
    ): DownOutcome {
        if (tool.isPen && !penPointers.add(pointerId)) {
            return DownOutcome.Ignored
        }
        if (!palmFilter.acceptDown(tool, touchMajorPx, eventTimeMs)) {
            return DownOutcome.Ignored
        }
        lastDensity = surface.density
        val erasing = tool == InputTool.ERASER || toolModeProvider() == ToolMode.ERASER

        val currentTool = active?.inputTool ?: activeErase?.inputTool
        if (currentTool != null) {
            if (tool.isPen && !currentTool.isPen) {
                val canceledWasErase = activeErase != null
                val canceledId = activePointerId ?: pointerId
                if (!surface.contains(x, y)) {
                    cancelActiveInternal()
                    return DownOutcome.CanceledOnly(canceledId, canceledWasErase)
                }
                dropActiveSilently()
                if (erasing) {
                    val started = startEraseSingleCell(surface, pointerId, tool, x, y)
                    return started.copy(canceledPointerId = canceledId, canceledWasErase = canceledWasErase)
                }
                active = createActiveStroke(
                    pointerId = pointerId,
                    tool = tool,
                    hit = surface.placement,
                    density = surface.density,
                    x = x,
                    y = y,
                    pressure = pressure,
                    eventTimeMs = eventTimeMs,
                )
                return DownOutcome.Started(
                    pointerId = pointerId,
                    tool = tool,
                    date = surface.placement.date,
                    canceledPointerId = canceledId,
                    canceledWasErase = canceledWasErase,
                )
            } else {
                return DownOutcome.Ignored
            }
        }

        if (!surface.contains(x, y)) return DownOutcome.Ignored
        if (erasing) {
            val started = startEraseSingleCell(surface, pointerId, tool, x, y)
            onDrawingInProgressChanged(true)
            return started
        }
        if (toolModeProvider() == ToolMode.NONE) return DownOutcome.Ignored
        active = createActiveStroke(
            pointerId = pointerId,
            tool = tool,
            hit = surface.placement,
            density = surface.density,
            x = x,
            y = y,
            pressure = pressure,
            eventTimeMs = eventTimeMs,
        )
        onDrawingInProgressChanged(true)
        return DownOutcome.Started(
            pointerId = pointerId,
            tool = tool,
            date = surface.placement.date,
            canceledPointerId = null,
        )
    }

    private fun beginPenDownOnMonth(
        layout: MonthGridLayout,
        hit: DayCellPlacement,
        pointerId: Int,
        tool: InputTool,
        x: Float,
        y: Float,
        pressure: Float,
        eventTimeMs: Long,
        canceledPointerId: Int?,
        canceledWasErase: Boolean,
        canceledWasDeferred: Boolean,
        notifyDrawingStarted: Boolean,
        notifyDrawingStoppedIfDeferred: Boolean,
    ): DownOutcome {
        val decision = disambiguator?.onPointerDown(
            pointerId = pointerId,
            tool = tool,
            erasing = false,
            placement = hit,
            x = x,
            y = y,
            pressure = pressure,
            eventTimeMs = eventTimeMs,
            nowElapsedMs = elapsedRealtimeMsProvider(),
            isInsideDayNumber = layout.dayNumberRectFor(hit).contains(x, y),
        )
        if (decision is CellGestureDisambiguator.DownDecision.DeferPenOnDayNumber) {
            if (notifyDrawingStoppedIfDeferred) onDrawingInProgressChanged(false)
            return DownOutcome.PendingDayNumber(
                pointerId = pointerId,
                tool = tool,
                date = hit.date,
                armLongPress = decision.armLongPress,
                isEraser = false,
                canceledPointerId = canceledPointerId,
                canceledWasErase = canceledWasErase,
                canceledWasDeferred = canceledWasDeferred,
            )
        }
        val armLongPress = (decision as? CellGestureDisambiguator.DownDecision.ImmediateWrite)?.armLongPress == true
        active = createActiveStroke(
            pointerId = pointerId,
            tool = tool,
            hit = hit,
            density = layout.density,
            x = x,
            y = y,
            pressure = pressure,
            eventTimeMs = eventTimeMs,
        )
        if (notifyDrawingStarted) onDrawingInProgressChanged(true)
        return DownOutcome.Started(
            pointerId = pointerId,
            tool = tool,
            date = hit.date,
            canceledPointerId = canceledPointerId,
            canceledWasErase = canceledWasErase,
            canceledWasDeferred = canceledWasDeferred,
            armLongPress = armLongPress,
        )
    }

    private fun isInsideGrid(layout: MonthGridLayout, x: Float, y: Float): Boolean =
        layout.isValid && x.isFinite() && y.isFinite() &&
            x >= 0f && x < layout.widthPx && y >= 0f && y < layout.heightPx

    /** ทิ้งสิ่งที่กำลังลาก (เส้น/ยางลบ) โดยไม่แจ้ง drawingInProgress=false — ใช้ตอนปากกาชนะนิ้วแล้วเริ่มสิ่งใหม่ทันที */
    private fun dropActiveSilently() {
        active?.recorder?.cancel()
        active = null
        activeErase = null
        disambiguator?.cancel()
    }

    private fun testerFor(layout: MonthGridLayout): EraserHitTester {
        val strokes = strokesProvider()
        val cached = cachedTester
        if (cached != null && cachedTesterStrokes === strokes && cachedTesterLayout == layout) return cached
        val built = EraserHitTester.build(layout, strokes)
        cachedTester = built
        cachedTesterStrokes = strokes
        cachedTesterLayout = layout
        return built
    }

    private fun testerForSingleCell(surface: DaySheetSurfaceLayout): EraserHitTester {
        val strokes = strokesProvider()
        val cached = cachedSingleTester
        if (cached != null && cachedSingleStrokes === strokes && cachedSingleSurface == surface) return cached
        val built = EraserHitTester.buildForSingleCell(
            placement = surface.placement,
            strokes = strokes,
            minDisplayWidthPx = widthConfig.minDisplayWidthDp * surface.density,
        )
        cachedSingleTester = built
        cachedSingleStrokes = strokes
        cachedSingleSurface = surface
        return built
    }

    private fun startErase(
        layout: MonthGridLayout,
        pointerId: Int,
        tool: InputTool,
        x: Float,
        y: Float,
    ): DownOutcome.EraseStarted {
        val erase = ActiveErase(
            pointerId = pointerId,
            inputTool = tool,
            tester = testerFor(layout),
            radiusPx = eraserRadiusDp * layout.density,
            lastX = x,
            lastY = y,
            hits = LinkedHashSet(),
        )
        val newHits = ArrayList<String>()
        erase.tester.collectHits(x, y, x, y, erase.radiusPx, erase.hits, newHits)
        erase.hits.addAll(newHits)
        activeErase = erase
        return DownOutcome.EraseStarted(pointerId = pointerId, tool = tool, x = x, y = y, newHits = newHits)
    }

    private fun startEraseSingleCell(
        surface: DaySheetSurfaceLayout,
        pointerId: Int,
        tool: InputTool,
        x: Float,
        y: Float,
    ): DownOutcome.EraseStarted {
        val erase = ActiveErase(
            pointerId = pointerId,
            inputTool = tool,
            tester = testerForSingleCell(surface),
            radiusPx = eraserRadiusDp * surface.density,
            lastX = x,
            lastY = y,
            hits = LinkedHashSet(),
        )
        val newHits = ArrayList<String>()
        erase.tester.collectHits(x, y, x, y, erase.radiusPx, erase.hits, newHits)
        erase.hits.addAll(newHits)
        activeErase = erase
        return DownOutcome.EraseStarted(pointerId = pointerId, tool = tool, x = x, y = y, newHits = newHits)
    }

    private fun createActiveStroke(
        pointerId: Int,
        tool: InputTool,
        hit: DayCellPlacement,
        density: Float,
        x: Float,
        y: Float,
        pressure: Float,
        eventTimeMs: Long,
        colorArgb: Int = colorArgbProvider(),
    ): ActiveStroke {
        val inkTool = if (tool.isPen) InkTool.STYLUS else InkTool.FINGER
        val widthPx = (MonthInkDefaults.strokeWidthDp(tool, widthConfig, widthMultiplierProvider()) * density).toDouble()
        val activePage = pageProvider(hit.date)
        val recorder = StrokeRecorder(
            date = hit.dateIso,
            cellFrame = hit.cellFrame,
            tool = inkTool,
            color = colorArgb,
            widthInCellUnits = widthPx,
            frameWidthUm = hit.frameWidthUm,
            deviceId = MonthInkDefaults.PREVIEW_DEVICE_ID,
            page = activePage,
        )
        val initialPressure = sanitizePressure(pressure)
        recorder.addPoint(
            x = (x - hit.leftPx).toDouble(),
            y = (y - hit.topPx).toDouble(),
            pressure = initialPressure,
            eventTimeMs = eventTimeMs,
        )
        return ActiveStroke(
            pointerId = pointerId,
            inputTool = tool,
            inkTool = inkTool,
            placement = hit,
            recorder = recorder,
            lastNonZeroPressure = initialPressure,
        )
    }

    fun onPointerMove(
        pointerId: Int,
        samples: List<TouchSample>,
        currentTouchMajorPx: Float,
    ): MoveOutcome {
        // กรณีหน่วงอยู่บนเลขวันที่ (ยังไม่ได้สร้าง ActiveStroke/ActiveErase)
        if (disambiguator != null && disambiguator.isDeferredPending && disambiguator.pendingPointerId == pointerId) {
            val pendingTool = disambiguator.pendingTool ?: InputTool.FINGER
            if (palmFilter.isPalm(pendingTool, currentTouchMajorPx)) {
                val wasErase = disambiguator.isPendingDeferredEraser
                disambiguator.cancel()
                return MoveOutcome.CanceledByPalm(pointerId, wasErase = wasErase, wasDeferred = true)
            }
            return when (val decision = disambiguator.onPointerMove(pointerId, samples, lastDensity)) {
                CellGestureDisambiguator.MoveDecision.StillPendingDeferred ->
                    MoveOutcome.StillPendingDeferred(pointerId)
                is CellGestureDisambiguator.MoveDecision.CommitDeferredPen -> {
                    val first = decision.bufferedSamples.firstOrNull() ?: return MoveOutcome.Ignored
                    val colorArgb = colorArgbProvider()
                    val stroke = createActiveStroke(
                        pointerId = pointerId,
                        tool = decision.tool,
                        hit = decision.placement,
                        density = lastDensity,
                        x = first.x,
                        y = first.y,
                        pressure = first.pressure,
                        eventTimeMs = first.eventTimeMs,
                        colorArgb = colorArgb,
                    )
                    for (i in 1 until decision.bufferedSamples.size) {
                        val s = decision.bufferedSamples[i]
                        val p = sanitizePressure(s.pressure)
                        if (p > 0f) stroke.lastNonZeroPressure = p
                        stroke.recorder.addPoint(
                            x = (s.x - stroke.placement.leftPx).toDouble(),
                            y = (s.y - stroke.placement.topPx).toDouble(),
                            pressure = p,
                            eventTimeMs = s.eventTimeMs,
                        )
                    }
                    active = stroke
                    onDrawingInProgressChanged(true)
                    MoveOutcome.DeferredStrokeStarted(
                        pointerId = pointerId,
                        tool = decision.tool,
                        date = decision.placement.date,
                        colorArgb = colorArgb,
                        bufferedSamples = decision.bufferedSamples,
                    )
                }
                is CellGestureDisambiguator.MoveDecision.CommitDeferredEraser -> {
                    if (toolModeProvider() == ToolMode.NONE && decision.tool != InputTool.ERASER) {
                        return MoveOutcome.Ignored
                    }
                    val layout = lastMonthLayout ?: return MoveOutcome.Ignored
                    val started = startErase(layout, pointerId, decision.tool, decision.downX, decision.downY)
                    val erase = activeErase ?: return MoveOutcome.Ignored
                    val allHits = ArrayList<String>(started.newHits)
                    for (sample in decision.samples) {
                        if (!sample.x.isFinite() || !sample.y.isFinite()) continue
                        eraseTo(erase, sample.x, sample.y, allHits)
                    }
                    onDrawingInProgressChanged(true)
                    MoveOutcome.DeferredEraseStarted(
                        pointerId = pointerId,
                        tool = decision.tool,
                        x = erase.lastX,
                        y = erase.lastY,
                        newHits = allHits,
                    )
                }
                else -> MoveOutcome.Ignored
            }
        }

        val erase = activeErase
        if (erase != null) {
            if (erase.pointerId != pointerId) return MoveOutcome.Ignored
            if (palmFilter.isPalm(erase.inputTool, currentTouchMajorPx)) {
                val canceledId = cancelActiveInternal() ?: pointerId
                return MoveOutcome.CanceledByPalm(canceledId, wasErase = true)
            }
            val newHits = ArrayList<String>()
            for (sample in samples) {
                if (!sample.x.isFinite() || !sample.y.isFinite()) continue
                eraseTo(erase, sample.x, sample.y, newHits)
            }
            return MoveOutcome.EraseMoved(pointerId, erase.lastX, erase.lastY, newHits)
        }
        val current = active ?: return MoveOutcome.Ignored
        if (current.pointerId != pointerId) return MoveOutcome.Ignored

        if (palmFilter.isPalm(current.inputTool, currentTouchMajorPx)) {
            val canceledId = cancelActiveInternal() ?: pointerId
            return MoveOutcome.CanceledByPalm(canceledId)
        }

        val moveDecision = disambiguator?.onPointerMove(pointerId, samples, lastDensity)

        for (sample in samples) {
            if (!sample.x.isFinite() || !sample.y.isFinite()) continue
            val p = sanitizePressure(sample.pressure)
            if (p > 0f) current.lastNonZeroPressure = p
            current.recorder.addPoint(
                x = (sample.x - current.placement.leftPx).toDouble(),
                y = (sample.y - current.placement.topPx).toDouble(),
                pressure = p,
                eventTimeMs = sample.eventTimeMs,
            )
        }
        return if (moveDecision is CellGestureDisambiguator.MoveDecision.CancelLongPressAndContinueDraw) {
            MoveOutcome.CancelLongPressAndAppended(pointerId = pointerId, tool = current.inputTool)
        } else {
            MoveOutcome.Appended(pointerId = pointerId, tool = current.inputTool)
        }
    }

    fun onPointerUp(
        pointerId: Int,
        x: Float,
        y: Float,
        pressure: Float,
        eventTimeMs: Long,
        isCanceledFlag: Boolean = false,
    ): UpOutcome {
        if (penPointers.remove(pointerId)) {
            palmFilter.stylusUp(eventTimeMs)
            lastStylusUpMs = eventTimeMs
        }

        // กรณีหน่วงอยู่บนเลขวันที่แล้ว pointer ยกขึ้น
        if (disambiguator != null && disambiguator.isDeferredPending && disambiguator.pendingPointerId == pointerId) {
            val wasEraser = disambiguator.isPendingDeferredEraser
            return when (val decision = disambiguator.onPointerUp(pointerId, x, y, pressure, eventTimeMs, isCanceledFlag, lastDensity)) {
                is CellGestureDisambiguator.UpDecision.OpenDaySheet ->
                    UpOutcome.OpenDaySheet(pointerId = pointerId, date = decision.date)
                is CellGestureDisambiguator.UpDecision.Canceled ->
                    UpOutcome.Canceled(pointerId = pointerId, wasErase = wasEraser, wasDeferred = true)
                is CellGestureDisambiguator.UpDecision.CommitDeferredPenAndFinish -> {
                    val first = decision.bufferedSamples.firstOrNull()
                        ?: return UpOutcome.Canceled(pointerId, wasDeferred = true)
                    val stroke = createActiveStroke(
                        pointerId = pointerId,
                        tool = decision.tool,
                        hit = decision.placement,
                        density = lastDensity,
                        x = first.x,
                        y = first.y,
                        pressure = first.pressure,
                        eventTimeMs = first.eventTimeMs,
                    )
                    for (i in 1 until decision.bufferedSamples.size) {
                        val s = decision.bufferedSamples[i]
                        val p = sanitizePressure(s.pressure)
                        if (p > 0f) stroke.lastNonZeroPressure = p
                        stroke.recorder.addPoint(
                            x = (s.x - stroke.placement.leftPx).toDouble(),
                            y = (s.y - stroke.placement.topPx).toDouble(),
                            pressure = p,
                            eventTimeMs = s.eventTimeMs,
                        )
                    }
                    finishActiveStroke(stroke, pointerId, wasDeferred = true)
                }
                is CellGestureDisambiguator.UpDecision.CommitDeferredEraserAndFinish -> {
                    val layout = lastMonthLayout ?: return UpOutcome.Canceled(pointerId, wasErase = true, wasDeferred = true)
                    val started = startErase(layout, pointerId, decision.tool, decision.downX, decision.downY)
                    val erase = activeErase ?: return UpOutcome.Canceled(pointerId, wasErase = true, wasDeferred = true)
                    if (decision.upX.isFinite() && decision.upY.isFinite()) {
                        eraseTo(erase, decision.upX, decision.upY, ArrayList())
                    }
                    activeErase = null
                    UpOutcome.EraseFinished(pointerId, erase.hits.toList())
                }
                else -> UpOutcome.Ignored
            }
        }

        val erase = activeErase
        if (erase != null && erase.pointerId == pointerId) {
            if (isCanceledFlag) {
                cancelActiveInternal()
                return UpOutcome.Canceled(pointerId, wasErase = true)
            }
            if (x.isFinite() && y.isFinite()) {
                eraseTo(erase, x, y, ArrayList())
            }
            activeErase = null
            onDrawingInProgressChanged(false)
            return UpOutcome.EraseFinished(pointerId, erase.hits.toList())
        }

        val current = active
        if (current == null || current.pointerId != pointerId) {
            return UpOutcome.Ignored
        }

        // ล้างสถานะ long-press ของช่องปกติ (ถ้ายังไม่หมด 600ms → จบเป็นจุดหมึกตามปกติ)
        disambiguator?.onPointerUp(pointerId, x, y, pressure, eventTimeMs, isCanceledFlag, lastDensity)

        if (isCanceledFlag) {
            cancelActiveInternal()
            return UpOutcome.Canceled(pointerId)
        }

        active = null
        if (x.isFinite() && y.isFinite()) {
            val sanitized = sanitizePressure(pressure)
            val effectivePressure = if (sanitized > 0f) sanitized else current.lastNonZeroPressure
            current.recorder.addPoint(
                x = (x - current.placement.leftPx).toDouble(),
                y = (y - current.placement.topPx).toDouble(),
                pressure = effectivePressure,
                eventTimeMs = eventTimeMs,
            )
        }
        onDrawingInProgressChanged(false)
        return finishActiveStroke(current, pointerId)
    }

    private fun finishActiveStroke(
        current: ActiveStroke,
        pointerId: Int,
        wasDeferred: Boolean = false,
    ): UpOutcome {
        val strokeId = idGenerator().lowercase()
        val createdAt = epochMillisProvider()
        val previewStroke = current.recorder.finish(createdAt = createdAt, id = strokeId)

        if (previewStroke == null || previewStroke.points.isEmpty()) {
            return UpOutcome.Canceled(pointerId, wasDeferred = wasDeferred)
        }

        disambiguator?.recordStrokeFinished(previewStroke.date, elapsedRealtimeMsProvider())

        val draft = StrokeDraft(
            date = previewStroke.date,
            tool = current.inkTool,
            color = previewStroke.color,
            widthU = previewStroke.widthU,
            frameWidthUm = previewStroke.frameWidthUm,
            points = previewStroke.points,
            author = previewStroke.author,
            id = previewStroke.id,
            page = previewStroke.page,
        )
        return UpOutcome.Finished(
            pointerId = pointerId,
            draft = draft,
            previewStroke = previewStroke,
        )
    }

    /** เรียกเมื่อ timer แตะค้าง `600ms` ครบกำหนด: ยกเลิกจุดหมึกชั่วคราว (ไม่บันทึก) แล้วคืน [LongPressOutcome.OpenDaySheet] */
    fun onLongPressTimeout(pointerId: Int): LongPressOutcome {
        val d = disambiguator ?: return LongPressOutcome.Ignored
        return when (val decision = d.onLongPressTimeout(pointerId)) {
            CellGestureDisambiguator.TimeoutDecision.Ignored -> LongPressOutcome.Ignored
            is CellGestureDisambiguator.TimeoutDecision.OpenDaySheet -> {
                if (decision.cancelLiveStroke) {
                    cancelActiveInternal()
                }
                LongPressOutcome.OpenDaySheet(
                    pointerId = pointerId,
                    date = decision.date,
                    cancelLiveStroke = decision.cancelLiveStroke,
                )
            }
        }
    }

    /** เรียกเมื่อระบบส่ง `ACTION_CANCEL` — ยกเลิกเส้นที่กำลังลากและรีเซ็ตสถานะปากกาที่ค้างอยู่ */
    fun onCancelAll(eventTimeMs: Long): Int? = cancelActiveStroke(eventTimeMs)

    /** เรียกเมื่อพลิกเดือนหรือ Activity `onPause`/detach ระหว่างลาก — ทิ้งเส้น/การลากยางลบที่ยังไม่จบ (ไม่ลบอะไร) และล้างสถานะปากกาที่ค้างอยู่ */
    fun cancelActiveStroke(eventTimeMs: Long? = null): Int? {
        val canceledId = cancelActiveInternal()
        if (eventTimeMs != null) {
            if (penPointers.isNotEmpty()) {
                repeat(penPointers.size) { palmFilter.stylusUp(eventTimeMs) }
                lastStylusUpMs = eventTimeMs
                penPointers.clear()
            } else if (palmFilter.isStylusActive) {
                palmFilter.reset()
            }
        } else {
            penPointers.clear()
            lastStylusUpMs = null
            palmFilter.reset()
        }
        return canceledId
    }

    private fun cancelActiveInternal(): Int? {
        val pendingId = disambiguator?.pendingPointerId
        disambiguator?.cancel()
        val erase = activeErase
        if (erase != null) {
            activeErase = null
            onDrawingInProgressChanged(false)
            return erase.pointerId
        }
        val current = active
        if (current != null) {
            active = null
            current.recorder.cancel()
            onDrawingInProgressChanged(false)
            return current.pointerId
        }
        return pendingId
    }

    private fun eraseTo(erase: ActiveErase, x: Float, y: Float, newHits: MutableList<String>) {
        val before = newHits.size
        erase.tester.collectHits(erase.lastX, erase.lastY, x, y, erase.radiusPx, erase.hits, newHits)
        for (i in before until newHits.size) erase.hits.add(newHits[i])
        erase.lastX = x
        erase.lastY = y
    }

    private fun sanitizePressure(raw: Float): Float =
        if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f
}

/**
 * ตัวกรองการแตะบน `tool-rail` (pure Kotlin, R-002):
 * ล็อกแถบเครื่องมือระหว่างที่มีเส้นกำลังลากอยู่ และปฏิเสธสันมือ (`> 75dp`) รวมถึงนิ้วช่วง cooldown หลังปากกา
 */
class ToolRailTouchGuard(
    private val palmThresholdPx: Float,
    private val isDrawingInProgress: () -> Boolean,
    private val isStylusBlockingFinger: (timeMs: Long) -> Boolean = { false },
) {
    fun shouldAcceptTouch(
        tool: InputTool,
        touchMajorPx: Float,
        timeMs: Long,
    ): Boolean {
        if (isDrawingInProgress()) return false
        if (!tool.isPen && touchMajorPx > palmThresholdPx) return false
        if (!tool.isPen && isStylusBlockingFinger(timeMs)) return false
        return true
    }
}
