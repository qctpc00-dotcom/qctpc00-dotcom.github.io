package com.thaicalendar.desk.ink

import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkStroke

/**
 * Hit-test ของยางลบบนหน้าเดือน (Story 7) — pure Kotlin:
 * - [build] แปลงจุดของทุกเส้นในเดือนเป็น polyline px เทียบมุมซ้ายบนของ `MonthGrid` (สูตรเดียวกับ [CellFrame.fromU])
 *   พร้อม bbox ครั้งเดียวต่อรายการเส้น (ผู้เรียก cache ตาม identity ของรายการ)
 * - [collectHits] ทดสอบช่วงที่ยางลบลากผ่าน (segment จากจุดก่อนหน้าถึงจุดปัจจุบัน; จุดเดียว = วงกลม) กับทุกเส้น:
 *   โดนเมื่อระยะ ≤ รัศมียางลบ + ครึ่งความหนาที่แสดง (รวมขั้นต่ำ 1.25dp) — คัด bbox ก่อนจึงเร็วพอสำหรับ 3,000 เส้นบน main
 */
class EraserHitTester private constructor(
    private val items: Array<Item>,
) {
    private class Item(
        val id: String,
        /** x0, y0, x1, y1, ... px */
        val coords: FloatArray,
        val halfWidthPx: Float,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
    )

    val strokeCount: Int
        get() = items.size

    /**
     * เพิ่ม id ของเส้นที่ช่วง `(x0,y0)-(x1,y1)` โดน ลงใน [out] (ข้ามเส้นที่อยู่ใน [alreadyHit])
     * @return จำนวนเส้นที่เพิ่มใหม่
     */
    fun collectHits(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        radiusPx: Float,
        alreadyHit: Set<String>,
        out: MutableCollection<String>,
    ): Int {
        if (!x0.isFinite() || !y0.isFinite() || !x1.isFinite() || !y1.isFinite()) return 0
        val segMinX = minOf(x0, x1)
        val segMaxX = maxOf(x0, x1)
        val segMinY = minOf(y0, y1)
        val segMaxY = maxOf(y0, y1)
        var added = 0
        for (item in items) {
            if (item.id in alreadyHit) continue
            val reach = radiusPx + item.halfWidthPx
            if (segMaxX < item.minX - reach || segMinX > item.maxX + reach ||
                segMaxY < item.minY - reach || segMinY > item.maxY + reach
            ) {
                continue
            }
            if (hits(item, x0, y0, x1, y1, reach)) {
                out.add(item.id)
                added++
            }
        }
        return added
    }

    private fun hits(item: Item, x0: Float, y0: Float, x1: Float, y1: Float, reach: Float): Boolean {
        val c = item.coords
        val reach2 = reach * reach
        val n = c.size / 2
        if (n == 1) {
            return pointSegmentDist2(c[0], c[1], x0, y0, x1, y1) <= reach2
        }
        for (i in 0 until n - 1) {
            val ax = c[2 * i]
            val ay = c[2 * i + 1]
            val bx = c[2 * i + 2]
            val by = c[2 * i + 3]
            if (segmentSegmentDist2(ax, ay, bx, by, x0, y0, x1, y1) <= reach2) return true
        }
        return false
    }

    companion object {
        val EMPTY = EraserHitTester(emptyArray())

        fun build(layout: MonthGridLayout, strokes: List<InkStroke>): EraserHitTester {
            if (!layout.isValid || strokes.isEmpty()) return EMPTY
            val placements = layout.placementsByDateIso()
            val minDisplayPx = (CellFrame.MONTH_VIEW_MIN_STROKE_WIDTH_DP * layout.density).toFloat()
            val out = ArrayList<Item>(strokes.size)
            for (stroke in strokes) {
                val placement = placements[stroke.date] ?: continue
                buildItem(stroke, placement, minDisplayPx)?.let { out.add(it) }
            }
            return EraserHitTester(out.toTypedArray())
        }

        /**
         * สร้าง hit-tester สำหรับช่องเดียวใน `day-sheet` (ไม่บังคับขั้นต่ำ `1.25dp` โดยใช้ `minDisplayWidthPx = 0f`)
         */
        fun buildForSingleCell(
            placement: DayCellPlacement,
            strokes: List<InkStroke>,
            minDisplayWidthPx: Float = 0f,
        ): EraserHitTester {
            if (strokes.isEmpty()) return EMPTY
            val dateIso = placement.dateIso
            val out = ArrayList<Item>(strokes.size)
            for (stroke in strokes) {
                if (stroke.date != dateIso) continue
                buildItem(stroke, placement, minDisplayWidthPx)?.let { out.add(it) }
            }
            return EraserHitTester(out.toTypedArray())
        }

        private fun buildItem(
            stroke: InkStroke,
            placement: DayCellPlacement,
            minDisplayWidthPx: Float,
        ): Item? {
            val points = stroke.points
            if (points.isEmpty()) return null
            val frame = placement.cellFrame
            val scale = frame.scale
            val ox = placement.leftPx + frame.originX
            val oy = placement.topPx + frame.originY
            val coords = FloatArray(points.size * 2)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (i in points.indices) {
                val p = points[i]
                val x = (ox + p.x * scale).toFloat()
                val y = (oy + p.y * scale).toFloat()
                coords[2 * i] = x
                coords[2 * i + 1] = y
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
            val widthPx = maxOf(
                minDisplayWidthPx,
                (stroke.widthU * scale).toFloat(),
            )
            return Item(stroke.id, coords, widthPx / 2f, minX, minY, maxX, maxY)
        }

        internal fun pointSegmentDist2(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            var t = if (len2 > 0f) ((px - ax) * dx + (py - ay) * dy) / len2 else 0f
            t = t.coerceIn(0f, 1f)
            val cx = ax + t * dx - px
            val cy = ay + t * dy - py
            return cx * cx + cy * cy
        }

        internal fun segmentSegmentDist2(
            ax: Float, ay: Float, bx: Float, by: Float,
            cx: Float, cy: Float, dx: Float, dy: Float,
        ): Float {
            if (segmentsIntersect(ax, ay, bx, by, cx, cy, dx, dy)) return 0f
            return minOf(
                minOf(pointSegmentDist2(ax, ay, cx, cy, dx, dy), pointSegmentDist2(bx, by, cx, cy, dx, dy)),
                minOf(pointSegmentDist2(cx, cy, ax, ay, bx, by), pointSegmentDist2(dx, dy, ax, ay, bx, by)),
            )
        }

        private fun cross(ox: Float, oy: Float, ax: Float, ay: Float, bx: Float, by: Float): Float =
            (ax - ox) * (by - oy) - (ay - oy) * (bx - ox)

        private fun segmentsIntersect(
            ax: Float, ay: Float, bx: Float, by: Float,
            cx: Float, cy: Float, dx: Float, dy: Float,
        ): Boolean {
            val d1 = cross(cx, cy, dx, dy, ax, ay)
            val d2 = cross(cx, cy, dx, dy, bx, by)
            val d3 = cross(ax, ay, bx, by, cx, cy)
            val d4 = cross(ax, ay, bx, by, dx, dy)
            return ((d1 > 0f && d2 < 0f) || (d1 < 0f && d2 > 0f)) &&
                ((d3 > 0f && d4 < 0f) || (d3 < 0f && d4 > 0f))
        }
    }
}
