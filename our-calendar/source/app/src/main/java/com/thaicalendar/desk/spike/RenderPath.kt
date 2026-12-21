package com.thaicalendar.desk.spike

/** ทางวาดเส้นของ spike — สลับได้เพื่อเทียบบนเครื่องเดียวกัน */
enum class RenderPath {
    /** androidx.ink — InProgressStrokesView (front-buffer บน API 29+) */
    INK,

    /** custom View + MotionEventPredictor */
    CANVAS;

    fun label(sdkInt: Int): String = when (this) {
        INK -> if (sdkInt >= FRONT_BUFFER_MIN_SDK) "Ink · front-buffer" else "Ink · ไม่มี front-buffer"
        CANVAS -> "Canvas + prediction"
    }

    fun toggled(): RenderPath = if (this == INK) CANVAS else INK

    companion object {
        /** androidx.ink ใช้ CanvasFrontBufferedRenderer ตั้งแต่ API 29 */
        const val FRONT_BUFFER_MIN_SDK = 29

        fun defaultFor(sdkInt: Int): RenderPath =
            if (sdkInt >= FRONT_BUFFER_MIN_SDK) INK else CANVAS
    }
}
