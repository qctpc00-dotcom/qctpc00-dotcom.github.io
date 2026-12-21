package com.thaicalendar.desk.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.YearMonth

/**
 * ผลลัพธ์จาก [CommittedStrokeBitmapCache]:
 * - [baseBitmap] bitmap ที่วาดค้างไว้
 * - [maskedStrokes] เส้นที่อยู่ใน bitmap แต่ไม่อยู่ในรายการแล้ว (ถูกลบ/ย้อน) → ผู้วาดลบออกด้วย `PorterDuff.Mode.CLEAR`
 * - [tailStrokes] เส้นที่อยู่ในรายการแต่ไม่อยู่ใน bitmap (หางที่เพิ่งเขียน + เส้นที่ถูกคืน) เรียงตามรายการ → วาดทับ
 */
internal data class ResolvedCommittedInk(
    val baseBitmap: Bitmap?,
    val tailStrokes: List<InkStroke>,
    val placements: Map<String, DayCellPlacement>,
    val maskedStrokes: List<InkStroke> = emptyList(),
)

/**
 * ตัววาดเส้นหมึกที่เก็บแล้วลงบน [Canvas] ของ `MonthGrid`:
 * - แปลงพิกัด `u` กลับเป็น px ด้วย [CellFrame.fromU] เทียบมุมซ้ายบนของช่องวันที่เป็นเจ้าของเส้น
 * - บังคับความหนาขั้นต่ำ `1.25dp` ([CellFrame.monthViewDisplayWidthPx]) เฉพาะหน้าเดือน
 * - วาดเส้นที่ลากเลยช่องเต็มเส้น (ตัดที่ขอบ `MonthGrid` โดยขนาด Canvas/clipToBounds)
 * - รองรับจุดเดียว (วาดจุดกลม), นิ้ว (ความหนาคงที่ 1 Path/เส้น เพื่อความเร็วบน Kindle), และปากกา (แรงกดรายช่วง)
 */
internal object CommittedStrokeRenderer {

    fun drawStroke(
        canvas: Canvas,
        stroke: InkStroke,
        placement: DayCellPlacement,
        density: Float,
        strokePaint: Paint,
        dotPaint: Paint,
        path: Path,
        /** สีแทนสีของเส้น (Story 7: เส้นจางของพรีวิวยางลบ) หรือ `null` = สีตอนเขียน */
        colorOverride: Int? = null,
        /** ความหนาที่เพิ่มจากที่แสดงจริง (px) — ใช้กับเส้นจาง/mask กันขอบ anti-alias */
        extraWidthPx: Float = 0f,
        /** ความหนาขั้นต่ำ (px): `null` = ขั้นต่ำหน้าเดือน `1.25dp`, `0f` = โหมด `day-sheet` (`daySheetDisplayWidth`) */
        minDisplayWidthPx: Float? = null,
    ) {
        val points = stroke.points
        if (points.isEmpty()) return

        val frame = placement.cellFrame
        val effectiveMinWidthPx = minDisplayWidthPx ?: (CellFrame.MONTH_VIEW_MIN_STROKE_WIDTH_DP * density).toFloat()
        val baseWidthPx = if (minDisplayWidthPx == null) {
            frame.monthViewDisplayWidthPx(stroke.widthU, density.toDouble()).toFloat()
        } else {
            frame.displayWidth(stroke.widthU, effectiveMinWidthPx.toDouble()).toFloat()
        }
        val isStylus = stroke.tool == InkTool.STYLUS.code

        val color = colorOverride ?: stroke.color
        strokePaint.color = color
        dotPaint.color = color

        val n = points.size
        if (n == 1) {
            val pt = points[0]
            val cp = frame.fromU(pt.x, pt.y)
            val gx = (placement.leftPx + cp.x).toFloat()
            val gy = (placement.topPx + cp.y).toFloat()
            val width = if (isStylus) {
                MonthInkDefaults.stylusPointWidthPx(baseWidthPx, pt.p.toFloat() / InkFormat.MAX_PRESSURE, effectiveMinWidthPx)
            } else {
                baseWidthPx
            }
            canvas.drawCircle(gx, gy, (width + extraWidthPx) / 2f, dotPaint)
            return
        }

        if (!isStylus) {
            drawConstantWidthStroke(canvas, stroke, placement, baseWidthPx + extraWidthPx, strokePaint, dotPaint, path)
        } else {
            drawPressureStroke(canvas, stroke, placement, baseWidthPx, effectiveMinWidthPx, extraWidthPx, strokePaint, dotPaint, path)
        }
    }

    /** วาดเส้นทั้งหมดของวันเดียวลงบน `day-sheet` pad (clip ตามขอบ Canvas, ไม่บังคับขั้นต่ำ `1.25dp`) */
    fun drawSingleCellStrokes(
        canvas: Canvas,
        strokes: List<InkStroke>,
        placement: DayCellPlacement,
        density: Float,
        strokePaint: Paint,
        dotPaint: Paint,
        path: Path,
        minDisplayWidthPx: Float = 0f,
    ) {
        val dateIso = placement.dateIso
        for (stroke in strokes) {
            if (stroke.date != dateIso) continue
            drawStroke(
                canvas = canvas,
                stroke = stroke,
                placement = placement,
                density = density,
                strokePaint = strokePaint,
                dotPaint = dotPaint,
                path = path,
                minDisplayWidthPx = minDisplayWidthPx,
            )
        }
    }

    private fun drawConstantWidthStroke(
        canvas: Canvas,
        stroke: InkStroke,
        placement: DayCellPlacement,
        widthPx: Float,
        strokePaint: Paint,
        dotPaint: Paint,
        path: Path,
    ) {
        val points = stroke.points
        val frame = placement.cellFrame
        val left = placement.leftPx
        val top = placement.topPx

        val p0 = frame.fromU(points[0].x, points[0].y)
        val x0 = (left + p0.x).toFloat()
        val y0 = (top + p0.y).toFloat()

        path.rewind()
        path.moveTo(x0, y0)

        var prevX = x0
        var prevY = y0
        var hasMovement = false
        val lastIdx = points.size - 1
        for (i in 1..lastIdx) {
            val cp = frame.fromU(points[i].x, points[i].y)
            val xi = (left + cp.x).toFloat()
            val yi = (top + cp.y).toFloat()
            if (!hasMovement && (kotlin.math.abs(xi - x0) >= 0.5f || kotlin.math.abs(yi - y0) >= 0.5f)) {
                hasMovement = true
            }
            val endX = if (i == lastIdx) xi else (prevX + xi) * 0.5f
            val endY = if (i == lastIdx) yi else (prevY + yi) * 0.5f
            if (i == 1) {
                path.lineTo(endX, endY)
            } else {
                path.quadTo(prevX, prevY, endX, endY)
            }
            prevX = xi
            prevY = yi
        }

        if (!hasMovement) {
            canvas.drawCircle(x0, y0, widthPx / 2f, dotPaint)
        } else {
            strokePaint.strokeWidth = widthPx
            canvas.drawPath(path, strokePaint)
        }
    }

    private fun drawPressureStroke(
        canvas: Canvas,
        stroke: InkStroke,
        placement: DayCellPlacement,
        baseWidthPx: Float,
        minDisplayWidthPx: Float,
        extraWidthPx: Float,
        strokePaint: Paint,
        dotPaint: Paint,
        path: Path,
    ) {
        val points = stroke.points
        val frame = placement.cellFrame
        val left = placement.leftPx
        val top = placement.topPx

        val p0 = frame.fromU(points[0].x, points[0].y)
        val x0 = (left + p0.x).toFloat()
        val y0 = (top + p0.y).toFloat()
        var startX = x0
        var startY = y0
        var prevX = x0
        var prevY = y0
        val w0 = MonthInkDefaults.stylusPointWidthPx(
            baseWidthPx = baseWidthPx,
            pressure01 = points[0].p.toFloat() / InkFormat.MAX_PRESSURE,
            minDisplayWidthPx = minDisplayWidthPx,
        )
        var prevW = w0

        var hasMovement = false
        val lastIdx = points.size - 1
        for (i in 1..lastIdx) {
            val pt = points[i]
            val cp = frame.fromU(pt.x, pt.y)
            val xi = (left + cp.x).toFloat()
            val yi = (top + cp.y).toFloat()
            val wi = MonthInkDefaults.stylusPointWidthPx(
                baseWidthPx = baseWidthPx,
                pressure01 = pt.p.toFloat() / InkFormat.MAX_PRESSURE,
                minDisplayWidthPx = minDisplayWidthPx,
            )
            if (!hasMovement && (kotlin.math.abs(xi - x0) >= 0.5f || kotlin.math.abs(yi - y0) >= 0.5f)) {
                hasMovement = true
            }
            val endX = if (i == lastIdx) xi else (prevX + xi) * 0.5f
            val endY = if (i == lastIdx) yi else (prevY + yi) * 0.5f
            path.rewind()
            path.moveTo(startX, startY)
            if (i == 1) {
                path.lineTo(endX, endY)
            } else {
                path.quadTo(prevX, prevY, endX, endY)
            }
            strokePaint.strokeWidth = (prevW + wi) * 0.5f + extraWidthPx
            canvas.drawPath(path, strokePaint)
            startX = endX
            startY = endY
            prevX = xi
            prevY = yi
            prevW = wi
        }

        if (!hasMovement) {
            canvas.drawCircle(x0, y0, (w0 + extraWidthPx) / 2f, dotPaint)
        }
    }

    fun newStrokePaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun newDotPaint(): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    /** Paint ที่ลบพิกเซลของเส้นใน layer (Story 7: mask เส้นที่ถูกลบ/ย้อนออกจาก bitmap ระหว่างรอ bake ใหม่) */
    fun newMaskStrokePaint(): Paint = newStrokePaint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    fun newMaskDotPaint(): Paint = newDotPaint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    /** ความหนาที่เพิ่มให้ mask (1px ต่อด้าน) กันขอบ anti-alias ค้าง */
    const val MASK_EXTRA_WIDTH_PX: Float = 2f

    /** ความหนาขอบขาวรอบเส้นหมึก (Story 24: Halo) หน่วย dp */
    const val HALO_EXTRA_WIDTH_DP: Float = 4f

    /** Paint/Path ที่ใช้ซ้ำทุกเฟรมสำหรับ [drawResolved] (สร้างครั้งเดียวต่อ MonthGrid) */
    class ResolvedPaints {
        val strokePaint: Paint = newStrokePaint()
        val dotPaint: Paint = newDotPaint()
        val maskStrokePaint: Paint = newMaskStrokePaint()
        val maskDotPaint: Paint = newMaskDotPaint()
        val path: Path = Path()
    }

    /**
     * วาดผล [CommittedStrokeBitmapCache.resolve] ลง [canvas] ขนาด [widthPx]×[heightPx]:
     * bitmap พื้นฐาน → (ถ้ามีเส้นที่ถูกเอาออก) ลบพิกเซลของเส้นเหล่านั้นด้วย CLEAR ใน layer แยก → วาดเส้นเพิ่ม/หางทับ
     */
    fun drawResolved(
        canvas: Canvas,
        resolved: ResolvedCommittedInk,
        widthPx: Float,
        heightPx: Float,
        density: Float,
        paints: ResolvedPaints,
        haloColorArgb: Int? = null,
    ) {
        val haloExtraPx = if (haloColorArgb != null) HALO_EXTRA_WIDTH_DP * density else 0f
        val bmp = resolved.baseBitmap
        if (bmp != null && resolved.maskedStrokes.isNotEmpty()) {
            val restoreTo = canvas.saveLayer(0f, 0f, widthPx, heightPx, null)
            canvas.drawBitmap(bmp, 0f, 0f, null)
            for (stroke in resolved.maskedStrokes) {
                val placement = resolved.placements[stroke.date] ?: continue
                drawStroke(
                    canvas = canvas,
                    stroke = stroke,
                    placement = placement,
                    density = density,
                    strokePaint = paints.maskStrokePaint,
                    dotPaint = paints.maskDotPaint,
                    path = paints.path,
                    extraWidthPx = MASK_EXTRA_WIDTH_PX + haloExtraPx,
                )
            }
            canvas.restoreToCount(restoreTo)
        } else if (bmp != null) {
            canvas.drawBitmap(bmp, 0f, 0f, null)
        }
        if (haloColorArgb != null && resolved.tailStrokes.isNotEmpty()) {
            for (stroke in resolved.tailStrokes) {
                val placement = resolved.placements[stroke.date] ?: continue
                drawStroke(
                    canvas = canvas,
                    stroke = stroke,
                    placement = placement,
                    density = density,
                    strokePaint = paints.strokePaint,
                    dotPaint = paints.dotPaint,
                    path = paints.path,
                    colorOverride = haloColorArgb,
                    extraWidthPx = haloExtraPx,
                )
            }
        }
        for (stroke in resolved.tailStrokes) {
            val placement = resolved.placements[stroke.date] ?: continue
            drawStroke(canvas, stroke, placement, density, paints.strokePaint, paints.dotPaint, paints.path)
        }
    }
}

/**
 * Cache bitmap ต่อ `(displayedMonth, widthPx, heightPx, density)` สำหรับเส้นที่เก็บแล้ว (R-004) แบบ async:
 * - [resolve] เรียกบน main ทุกเฟรม: ถ้ารายการเป็น prefix ของเส้นที่ bake แล้ว คืน bitmap + เส้นส่วนท้าย
 *   ถ้าไม่ใช่ (Story 7: เส้นถูกลบ/ย้อน/คืน) คืน bitmap + [ResolvedCommittedInk.maskedStrokes] (อยู่ใน bitmap แต่ไม่อยู่ในรายการ)
 *   + [ResolvedCommittedInk.tailStrokes] (อยู่ในรายการแต่ไม่อยู่ใน bitmap) โดย memo ตาม identity ของรายการ
 *   ถ้ายังไม่มี bitmap คืนเส้นให้วาดตรงๆ เฉพาะเมื่อมี ≤ [DIRECT_DRAW_LIMIT] เส้น มิฉะนั้นไม่วาดลายมือจนกว่างานพื้นหลังเสร็จ
 * - [prepare] (suspend, เรียกจาก main) วาด bitmap ใหม่บน [renderDispatcher]: flush เมื่อหางครบ [FLUSH_THRESHOLD]
 *   (blit bitmap เดิม + วาดเฉพาะหาง) หรือ bake ใหม่ทั้งเดือนเมื่อมีเส้นถูกเอาออก/คืน แล้ว `prepareToDraw()` ก่อนส่งกลับ;
 *   ยกเลิกได้ทุกเส้น (coroutine ถูกยกเลิก → ไม่ติดตั้งผล) และ OOM → ไม่ติดตั้ง ไม่ crash (ภาพเดิม + mask ยังถูกต้อง)
 * - Bitmap ที่ติดตั้งแล้วไม่ถูกแก้ทับและไม่เรียก `recycle()` เอง (ปลอดภัยกับ RenderThread); ทุก bake สร้าง bitmap ใหม่
 * - โครงสร้าง `entries` แตะเฉพาะบน main thread; งานพื้นหลังรับสำเนา `List<InkStroke>` + [MonthGridLayout] (immutable)
 *   และใช้ Paint/Path ของตัวเอง จึงไม่แตะ state ของ Compose
 */
internal class CommittedStrokeBitmapCache(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val renderDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private data class CacheKey(
        val month: YearMonth,
        val widthPx: Int,
        val heightPx: Int,
        val densityBits: Int,
        val haloColorArgb: Int?,
    )

    private class CacheEntry(
        val bitmap: Bitmap,
        /** เส้นที่อยู่ใน bitmap เรียงตามลำดับที่วาด (reference ของสำเนาที่ส่งให้งานพื้นหลัง) */
        val bakedStrokes: List<InkStroke>,
    ) {
        val bakedIds: HashSet<String> by lazy(LazyThreadSafetyMode.NONE) {
            bakedStrokes.mapTo(HashSet(bakedStrokes.size * 2)) { it.id }
        }
    }

    private class DiffMemo(
        val entry: CacheEntry,
        val strokes: List<InkStroke>,
        val result: ResolvedCommittedInk,
    )

    private val entries = LinkedHashMap<CacheKey, CacheEntry>(maxEntries + 1, 0.75f, true)
    private var diffMemo: DiffMemo? = null

    fun evictMonth(month: YearMonth) {
        val it = entries.entries.iterator()
        while (it.hasNext()) {
            if (it.next().key.month == month) {
                it.remove()
            }
        }
        dropStaleDiffMemo()
    }

    /** เรียกบน main ทุกเฟรม: ไม่วาด bitmap เต็มเดือน คืนเฉพาะ bitmap ที่พร้อมแล้ว + เส้นที่ต้อง mask/วาดสด */
    fun resolve(
        month: YearMonth,
        layout: MonthGridLayout,
        widthPx: Int,
        heightPx: Int,
        strokes: List<InkStroke>,
        haloColorArgb: Int? = null,
    ): ResolvedCommittedInk {
        if (widthPx <= 0 || heightPx <= 0 || !layout.isValid || strokes.isEmpty()) {
            if (strokes.isEmpty()) evictMonth(month)
            return EMPTY
        }

        val existing = entries[keyOf(month, layout, widthPx, heightPx, haloColorArgb)]
        if (existing != null) {
            if (isPrefixMatch(existing.bakedStrokes, strokes)) {
                val bakedCount = existing.bakedStrokes.size
                if (bakedCount == strokes.size) {
                    return ResolvedCommittedInk(existing.bitmap, emptyList(), emptyMap())
                }
                // เส้นส่วนท้าย (< 16 ปกติ หรือมากกว่านั้นชั่วคราวระหว่าง flush ที่ยังไม่เสร็จ)
                return ResolvedCommittedInk(
                    baseBitmap = existing.bitmap,
                    tailStrokes = strokes.subList(bakedCount, strokes.size),
                    placements = layout.placementsByDateIso(),
                )
            }
            // Story 7: มีเส้นถูกเอาออก/คืน → base + mask + เส้นเพิ่ม จนกว่า bake ใหม่เสร็จ
            val memo = diffMemo
            if (memo != null && memo.entry === existing && memo.strokes === strokes) return memo.result
            val result = diffAgainst(existing, strokes, layout)
            diffMemo = DiffMemo(existing, strokes, result)
            return result
        }

        // ยังไม่มี bitmap (เปิดเดือนครั้งแรก, เปลี่ยนขนาดตาราง) — ไม่ใช้ bitmap เก่าที่ผิด
        if (strokes.size <= DIRECT_DRAW_LIMIT) {
            return ResolvedCommittedInk(null, strokes, layout.placementsByDateIso())
        }
        return EMPTY
    }

    private fun diffAgainst(
        entry: CacheEntry,
        strokes: List<InkStroke>,
        layout: MonthGridLayout,
    ): ResolvedCommittedInk {
        val currentIds = strokes.mapTo(HashSet(strokes.size * 2)) { it.id }
        val masked = ArrayList<InkStroke>()
        for (stroke in entry.bakedStrokes) {
            if (stroke.id !in currentIds) masked.add(stroke)
        }
        val bakedIds = entry.bakedIds
        val extras = ArrayList<InkStroke>()
        for (stroke in strokes) {
            if (stroke.id !in bakedIds) extras.add(stroke)
        }
        return ResolvedCommittedInk(
            baseBitmap = entry.bitmap,
            tailStrokes = extras,
            placements = layout.placementsByDateIso(),
            maskedStrokes = masked,
        )
    }

    /**
     * วาด bitmap ใหม่บน [renderDispatcher] ถ้าจำเป็น: ไม่มี bitmap และมีเส้นมากกว่าที่ [resolve] วาดสดได้, หางครบ
     * [FLUSH_THRESHOLD], หรือมีเส้นถูกเอาออก/คืน (bake ใหม่ทั้งเดือน) ต้องเรียกจาก main; คืน `true` เมื่อติดตั้ง bitmap ใหม่
     */
    suspend fun prepare(
        month: YearMonth,
        layout: MonthGridLayout,
        widthPx: Int,
        heightPx: Int,
        strokes: List<InkStroke>,
        haloColorArgb: Int? = null,
    ): Boolean {
        if (widthPx <= 0 || heightPx <= 0 || !layout.isValid || strokes.isEmpty()) {
            if (strokes.isEmpty()) evictMonth(month)
            return false
        }
        val key = keyOf(month, layout, widthPx, heightPx, haloColorArgb)
        val existing = entries[key]
        val prefixBase: CacheEntry? = existing?.takeIf { isPrefixMatch(it.bakedStrokes, strokes) }
        val needsFullRebake = existing != null && (prefixBase == null || haloColorArgb != null)
        val base = if (needsFullRebake) null else prefixBase
        val bakedCount = base?.bakedStrokes?.size ?: 0
        if (prefixBase != null && strokes.size - prefixBase.bakedStrokes.size < FLUSH_THRESHOLD) return false
        if (prefixBase == null && !needsFullRebake && strokes.size - bakedCount < FLUSH_THRESHOLD) return false

        val snapshot: List<InkStroke> = ArrayList(strokes)
        val baked = withContext(renderDispatcher) {
            bake(base?.bitmap, bakedCount, snapshot, layout, widthPx, heightPx, haloColorArgb)
        } ?: return false

        // กลับมาบน main: ไม่ทับผลที่ติดตั้งระหว่างรอ (เกิดได้เฉพาะสอง grid ใช้ key เดียวกัน)
        val current = entries[key]
        if (current != null && current !== existing) {
            return false
        }
        putEntry(key, baked)
        return true
    }

    private suspend fun bake(
        baseBitmap: Bitmap?,
        fromIndex: Int,
        strokes: List<InkStroke>,
        layout: MonthGridLayout,
        widthPx: Int,
        heightPx: Int,
        haloColorArgb: Int?,
    ): CacheEntry? {
        val ctx = currentCoroutineContext()
        // OOM ที่จุดใดก็ได้ (สร้าง/วาด/prepareToDraw) → ไม่แสดงลายมือใหม่ ไม่ crash; CancellationException ผ่านไปตามปกติ
        return try {
            bakeOrThrow(ctx, baseBitmap, fromIndex, strokes, layout, widthPx, heightPx, haloColorArgb)
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun bakeOrThrow(
        ctx: kotlin.coroutines.CoroutineContext,
        baseBitmap: Bitmap?,
        fromIndex: Int,
        strokes: List<InkStroke>,
        layout: MonthGridLayout,
        widthPx: Int,
        heightPx: Int,
        haloColorArgb: Int?,
    ): CacheEntry {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (baseBitmap != null) {
            canvas.drawBitmap(baseBitmap, 0f, 0f, null)
        }
        val placements = layout.placementsByDateIso()
        val strokePaint = CommittedStrokeRenderer.newStrokePaint()
        val dotPaint = CommittedStrokeRenderer.newDotPaint()
        val path = Path()
        if (haloColorArgb != null) {
            val haloExtraPx = CommittedStrokeRenderer.HALO_EXTRA_WIDTH_DP * layout.density
            for (i in fromIndex until strokes.size) {
                ctx.ensureActive()
                val stroke = strokes[i]
                val placement = placements[stroke.date] ?: continue
                CommittedStrokeRenderer.drawStroke(
                    canvas = canvas,
                    stroke = stroke,
                    placement = placement,
                    density = layout.density,
                    strokePaint = strokePaint,
                    dotPaint = dotPaint,
                    path = path,
                    colorOverride = haloColorArgb,
                    extraWidthPx = haloExtraPx,
                )
            }
        }
        for (i in fromIndex until strokes.size) {
            ctx.ensureActive()
            val stroke = strokes[i]
            val placement = placements[stroke.date] ?: continue
            CommittedStrokeRenderer.drawStroke(canvas, stroke, placement, layout.density, strokePaint, dotPaint, path)
        }
        ctx.ensureActive()
        bitmap.prepareToDraw()
        return CacheEntry(bitmap, strokes)
    }

    private fun keyOf(
        month: YearMonth,
        layout: MonthGridLayout,
        widthPx: Int,
        heightPx: Int,
        haloColorArgb: Int?,
    ) = CacheKey(month, widthPx, heightPx, layout.density.toRawBits(), haloColorArgb)

    private fun isPrefixMatch(baked: List<InkStroke>, strokes: List<InkStroke>): Boolean {
        if (strokes.size < baked.size) return false
        for (i in baked.indices) {
            val a = strokes[i]
            val b = baked[i]
            if (a !== b && a.id != b.id) return false
        }
        return true
    }

    private fun putEntry(key: CacheKey, entry: CacheEntry) {
        entries[key] = entry
        while (entries.size > maxEntries) {
            val eldestKey = entries.entries.firstOrNull()?.key ?: break
            entries.remove(eldestKey)
        }
        dropStaleDiffMemo()
    }

    /** ไม่ถือ bitmap เต็มเดือนของ entry ที่ถูกแทนที่/ไล่ออกแล้วผ่าน memo */
    private fun dropStaleDiffMemo() {
        val memo = diffMemo ?: return
        if (entries.values.none { it === memo.entry }) diffMemo = null
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 3
        const val FLUSH_THRESHOLD: Int = 16
        /** จำนวนเส้นสูงสุดที่ [resolve] วาดสดได้ระหว่างยังไม่มี bitmap */
        const val DIRECT_DRAW_LIMIT: Int = 4 * FLUSH_THRESHOLD
        private val EMPTY = ResolvedCommittedInk(null, emptyList(), emptyMap())
    }
}
