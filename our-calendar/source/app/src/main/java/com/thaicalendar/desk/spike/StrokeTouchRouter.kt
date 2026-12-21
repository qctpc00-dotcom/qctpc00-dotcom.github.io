package com.thaicalendar.desk.spike

import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor

/**
 * รับ MotionEvent ของพื้นที่วาด → กันฝ่ามือ → เรียก [Callbacks] ทีละ pointer
 * ใช้ร่วมกันทั้งทาง Ink และทาง Canvas เพื่อให้กันฝ่ามือเหมือนกันทั้งสองทาง
 */
internal class StrokeTouchRouter(
    view: View,
    private val stats: SpikeStats,
    private val callbacks: Callbacks,
) {
    interface Callbacks {
        fun start(event: MotionEvent, pointerIndex: Int, pointerId: Int, tool: InputTool)

        /** [predicted] ใช้ได้เฉพาะระหว่างการเรียกนี้ (ถูก recycle หลังจากนั้น) */
        fun move(event: MotionEvent, predicted: MotionEvent?, activePointerIds: Set<Int>)
        fun finish(event: MotionEvent, pointerId: Int)
        fun cancel(event: MotionEvent, pointerId: Int)
    }

    private val density = view.resources.displayMetrics.density
    private val filter = PalmRejectionFilter(
        palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
    )
    private val predictor = MotionEventPredictor.newInstance(view)

    /** pointer ที่กำลังวาดอยู่ → ชนิด input */
    private val active = LinkedHashMap<Int, InputTool>()

    /** pointer ปากกาที่ลงแล้วยังไม่ยก (นับให้ filter.stylusUp ตรงกับ acceptDown) */
    private val penPointers = HashSet<Int>()

    fun onTouch(view: View, event: MotionEvent): Boolean {
        predictor.record(event)
        recordStats(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // overload MotionEvent มีตั้งแต่ API 21 → ใช้ได้ทุกเครื่อง (รวม Kindle API 28)
                if (event.actionMasked == MotionEvent.ACTION_DOWN) view.requestUnbufferedDispatch(event)
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val tool = InputTool.fromToolType(event.getToolType(index))
                if (tool.isPen) penPointers += id
                if (filter.acceptDown(tool, event.getTouchMajor(index), event.eventTime)) {
                    if (tool.isPen) cancelFingerStrokes(event)
                    active[id] = tool
                    callbacks.start(event, index, id, tool)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                // นิ้วที่ค่อยๆ ขยายจนเป็นฝ่ามือ → ยกเลิกเส้นนั้น
                for ((id, tool) in active.entries.toList()) {
                    val index = event.findPointerIndex(id)
                    if (index >= 0 && filter.isPalm(tool, event.getTouchMajor(index))) {
                        active.remove(id)
                        callbacks.cancel(event, id)
                    }
                }
                if (active.isNotEmpty()) {
                    val predicted = predictor.predict()
                    try {
                        callbacks.move(event, predicted, active.keys)
                    } finally {
                        predicted?.recycle()
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                // API 33+: ระบบบอกว่า pointer นี้เป็น touch โดยไม่ตั้งใจ (เช่น ฝ่ามือ)
                val canceled = (event.flags and FLAG_CANCELED) != 0
                if (active.remove(id) != null) {
                    if (canceled) callbacks.cancel(event, id) else callbacks.finish(event, id)
                }
                if (penPointers.remove(id)) filter.stylusUp(event.eventTime)
            }

            MotionEvent.ACTION_CANCEL -> {
                for (id in active.keys.toList()) callbacks.cancel(event, id)
                active.clear()
                repeat(penPointers.size) { filter.stylusUp(event.eventTime) }
                penPointers.clear()
            }
        }
        return true
    }

    private fun cancelFingerStrokes(event: MotionEvent) {
        for ((id, tool) in active.entries.toList()) {
            if (!tool.isPen) {
                active.remove(id)
                callbacks.cancel(event, id)
            }
        }
    }

    private fun recordStats(event: MotionEvent) {
        for (h in 0 until event.historySize) stats.rateMeter.record(event.getHistoricalEventTime(h))
        stats.rateMeter.record(event.eventTime)
        val index = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> event.actionIndex
            else -> statsPointerIndex(event)
        }
        stats.lastTool = InputTool.fromToolType(event.getToolType(index))
        // ตอนยก หลายเครื่องรายงานแรงกด 0 → เก็บค่าล่าสุดระหว่างวาดไว้แสดง
        val lifting = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_POINTER_UP
        if (!lifting) stats.lastPressure = event.getPressure(index)
        stats.lastTouchMajorDp = event.getTouchMajor(index) / density
    }

    /** ระหว่างลาก: ใช้ pointer ที่กำลังวาดอยู่ (เลือกปากกาก่อน) ไม่ใช่ index 0 ซึ่งอาจเป็นฝ่ามือที่ถูกตัด */
    private fun statsPointerIndex(event: MotionEvent): Int {
        var fallback = -1
        for ((id, tool) in active) {
            val i = event.findPointerIndex(id)
            if (i < 0) continue
            if (tool.isPen) return i
            if (fallback < 0) fallback = i
        }
        return if (fallback >= 0) fallback else 0
    }

    private companion object {
        /** MotionEvent.FLAG_CANCELED (API 33) */
        const val FLAG_CANCELED = 0x20
    }
}

/** ความหนาเส้นทาง Canvas: ปากกาแปรตามแรงกด นิ้วคงที่ */
internal fun strokeWidthPx(tool: InputTool, pressure: Float, density: Float): Float =
    if (tool.isPen) {
        PEN_MAX_WIDTH_DP * density * (0.2f + 0.8f * pressure.coerceIn(0f, 1f))
    } else {
        FINGER_WIDTH_DP * density
    }

internal const val PEN_MAX_WIDTH_DP = 4.5f
internal const val FINGER_WIDTH_DP = 3f
