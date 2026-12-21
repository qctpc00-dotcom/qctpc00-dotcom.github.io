package com.thaicalendar.desk.spike

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/**
 * ทาง Canvas: วาดเอง ใช้ historical points ทุกจุด + เส้นคาดเดา (MotionEventPredictor) ต่อท้าย
 * เส้นที่จบแล้วถูกวาดลง bitmap ครั้งเดียว เส้นที่กำลังวาดวาดใหม่ทุกเฟรม (ยกเลิกได้ถ้าเป็นฝ่ามือ)
 */
@SuppressLint("ViewConstructor")
class CanvasSurface(context: Context, private val stats: SpikeStats) : View(context) {

    private class LiveStroke(val tool: InputTool) {
        val xs = FloatArrayList()
        val ys = FloatArrayList()
        val widths = FloatArrayList()
        val predicted = FloatArrayList() // x,y สลับกัน
    }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val segmentPath = Path()
    private val live = LinkedHashMap<Int, LiveStroke>()
    private var committed: Bitmap? = null
    private var committedCanvas: Canvas? = null

    private val router = StrokeTouchRouter(this, stats, object : StrokeTouchRouter.Callbacks {
        override fun start(event: MotionEvent, pointerIndex: Int, pointerId: Int, tool: InputTool) {
            val s = LiveStroke(tool)
            live[pointerId] = s
            s.add(event.getX(pointerIndex), event.getY(pointerIndex), event.getPressure(pointerIndex))
            invalidate()
        }

        override fun move(event: MotionEvent, predicted: MotionEvent?, activePointerIds: Set<Int>) {
            for (id in activePointerIds) {
                val s = live[id] ?: continue
                val i = event.findPointerIndex(id)
                if (i < 0) continue
                for (h in 0 until event.historySize) {
                    s.add(event.getHistoricalX(i, h), event.getHistoricalY(i, h), event.getHistoricalPressure(i, h))
                }
                s.add(event.getX(i), event.getY(i), event.getPressure(i))
                s.predicted.clear()
                val pi = predicted?.findPointerIndex(id) ?: -1
                if (predicted != null && pi >= 0) {
                    for (h in 0 until predicted.historySize) {
                        s.predicted.add(predicted.getHistoricalX(pi, h))
                        s.predicted.add(predicted.getHistoricalY(pi, h))
                    }
                    s.predicted.add(predicted.getX(pi))
                    s.predicted.add(predicted.getY(pi))
                }
            }
            invalidate()
        }

        override fun finish(event: MotionEvent, pointerId: Int) {
            val s = live.remove(pointerId) ?: return
            val i = event.findPointerIndex(pointerId)
            if (i >= 0) s.add(event.getX(i), event.getY(i), event.getPressure(i))
            s.predicted.clear()
            committedCanvas?.let { drawStroke(it, s) }
            stats.strokeCount++
            invalidate()
        }

        override fun cancel(event: MotionEvent, pointerId: Int) {
            live.remove(pointerId)
            invalidate()
        }
    })

    private fun LiveStroke.add(x: Float, y: Float, pressure: Float) {
        // ข้ามจุดซ้ำ (บางเครื่องส่งจุดเดิมซ้ำ)
        val n = xs.size
        if (n > 0 && xs[n - 1] == x && ys[n - 1] == y) return
        xs.add(x)
        ys.add(y)
        widths.add(strokeWidthPx(tool, pressure, density))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = router.onTouch(this, event)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val old = committed
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // ห้าม recycle() bitmap เก่าเอง: RenderThread อาจยังอ้างถึงอยู่ → SIGSEGV ปล่อยให้ GC เก็บ
        old?.let { c.drawBitmap(it, 0f, 0f, null) }
        committed = bmp
        committedCanvas = c
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.WHITE)
        committed?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        for (s in live.values) {
            drawStroke(canvas, s)
            drawPrediction(canvas, s)
        }
    }

    /** ต่อจุดด้วยเส้นโค้ง quad ผ่านจุดกึ่งกลาง ความหนาต่อช่วงตามแรงกด */
    private fun drawStroke(canvas: Canvas, s: LiveStroke) {
        val n = s.xs.size
        if (n == 0) return
        if (n == 1) {
            canvas.drawCircle(s.xs[0], s.ys[0], s.widths[0] / 2f, dotPaint)
            return
        }
        var startX = s.xs[0]
        var startY = s.ys[0]
        for (i in 1 until n) {
            val cx = s.xs[i - 1]
            val cy = s.ys[i - 1]
            val last = i == n - 1
            val endX = if (last) s.xs[i] else (cx + s.xs[i]) / 2f
            val endY = if (last) s.ys[i] else (cy + s.ys[i]) / 2f
            segmentPath.rewind()
            segmentPath.moveTo(startX, startY)
            if (i == 1) segmentPath.lineTo(endX, endY) else segmentPath.quadTo(cx, cy, endX, endY)
            paint.strokeWidth = (s.widths[i - 1] + s.widths[i]) / 2f
            canvas.drawPath(segmentPath, paint)
            startX = endX
            startY = endY
        }
    }

    private fun drawPrediction(canvas: Canvas, s: LiveStroke) {
        val n = s.xs.size
        if (n == 0 || s.predicted.size < 2) return
        segmentPath.rewind()
        segmentPath.moveTo(s.xs[n - 1], s.ys[n - 1])
        var k = 0
        while (k + 1 < s.predicted.size) {
            segmentPath.lineTo(s.predicted[k], s.predicted[k + 1])
            k += 2
        }
        paint.strokeWidth = s.widths[n - 1]
        canvas.drawPath(segmentPath, paint)
    }

    fun clear() {
        live.clear()
        committed?.eraseColor(Color.TRANSPARENT)
        stats.strokeCount = 0
        invalidate()
    }
}

/** list ของ float แบบไม่ box — ลด GC ระหว่างวาด */
internal class FloatArrayList(initialCapacity: Int = 256) {
    private var data = FloatArray(initialCapacity)
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    operator fun get(i: Int): Float = data[i]

    fun clear() {
        size = 0
    }
}
