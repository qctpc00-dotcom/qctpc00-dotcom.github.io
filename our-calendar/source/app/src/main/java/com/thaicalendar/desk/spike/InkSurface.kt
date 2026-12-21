package com.thaicalendar.desk.spike

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke

/**
 * ทาง Ink: InProgressStrokesView วาดเส้นที่กำลังวาด
 * (ไลบรารีเลือก render helper เอง: API 29+ = front-buffer, API 28 = high-latency — ไม่ต้องตั้งค่าเพิ่ม)
 * เส้นที่จบแล้วย้ายมาเก็บใน list แล้ววาดด้วย CanvasStrokeRenderer ใน View ข้างใต้
 */
@SuppressLint("ViewConstructor")
class InkSurface(context: Context, private val stats: SpikeStats) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private val finishedStrokes = ArrayList<Stroke>()

    /** pointer ที่กำลังวาด → id ของเส้น (ใช้ตอนยกเลิก) */
    private val liveIds = HashMap<Int, InProgressStrokeId>()

    /** เส้นที่เริ่มแล้วแต่ยังไม่ถูก handoff มาที่ listener */
    private val pendingIds = HashSet<InProgressStrokeId>()

    /** เส้นที่เริ่มก่อนกดล้าง — ถ้า handoff มาทีหลังให้ทิ้ง ไม่เพิ่มกลับขึ้นจอ */
    private val droppedIds = HashSet<InProgressStrokeId>()
    private val renderer = CanvasStrokeRenderer.create()
    private val identity = Matrix()

    private val penBrush = Brush.createWithColorIntArgb(
        StockBrushes.pressurePen(),
        Color.BLACK,
        PEN_MAX_WIDTH_DP * density,
        0.1f,
    )
    private val fingerBrush = Brush.createWithColorIntArgb(
        StockBrushes.marker(),
        Color.BLACK,
        FINGER_WIDTH_DP * density,
        0.1f,
    )

    private val finishedView = object : View(context) {
        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.WHITE)
            for (s in finishedStrokes) renderer.draw(canvas, s, identity)
        }
    }

    private val inProgressView = InProgressStrokesView(context)

    private val router = StrokeTouchRouter(inProgressView, stats, object : StrokeTouchRouter.Callbacks {
        override fun start(event: MotionEvent, pointerIndex: Int, pointerId: Int, tool: InputTool) {
            val id = inProgressView.startStroke(event, pointerId, if (tool.isPen) penBrush else fingerBrush)
            liveIds[pointerId] = id
            pendingIds += id
        }

        override fun move(event: MotionEvent, predicted: MotionEvent?, activePointerIds: Set<Int>) {
            for (id in activePointerIds) {
                if (event.findPointerIndex(id) < 0) continue
                inProgressView.addToStroke(event, id, predicted?.takeIf { it.findPointerIndex(id) >= 0 })
            }
        }

        override fun finish(event: MotionEvent, pointerId: Int) {
            liveIds.remove(pointerId)
            inProgressView.finishStroke(event, pointerId)
        }

        override fun cancel(event: MotionEvent, pointerId: Int) {
            liveIds.remove(pointerId)?.let { pendingIds -= it; droppedIds -= it }
            inProgressView.cancelStroke(event, pointerId)
        }
    })

    private val finishedListener = object : InProgressStrokesFinishedListener {
        override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
            for ((id, stroke) in strokes) {
                pendingIds -= id
                if (!droppedIds.remove(id)) finishedStrokes += stroke
            }
            stats.strokeCount = finishedStrokes.size
            finishedView.invalidate()
            inProgressView.removeFinishedStrokes(strokes.keys)
        }
    }

    init {
        addView(finishedView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(inProgressView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        inProgressView.setOnTouchListener { v, event -> router.onTouch(v, event) }
        inProgressView.eagerInit()
    }

    fun clear() {
        // เส้นที่จบแล้วแต่ยังไม่ handoff จะมาถึง listener ทีหลัง → ทำเครื่องหมายให้ทิ้ง
        droppedIds += pendingIds
        pendingIds.clear()
        liveIds.clear()
        inProgressView.cancelUnfinishedStrokes()
        finishedStrokes.clear()
        stats.strokeCount = 0
        finishedView.invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        inProgressView.addFinishedStrokesListener(finishedListener)
    }

    override fun onDetachedFromWindow() {
        inProgressView.removeFinishedStrokesListener(finishedListener)
        super.onDetachedFromWindow()
    }
}
