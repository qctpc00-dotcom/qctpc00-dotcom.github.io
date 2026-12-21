package com.thaicalendar.desk.spike

/** ชนิด input — แยกจาก MotionEvent เพื่อให้ logic ทดสอบได้ด้วย JUnit ล้วน */
enum class InputTool(val thaiLabel: String) {
    FINGER("นิ้ว"),
    STYLUS("ปากกา"),
    ERASER("ปลายยางลบ"),
    OTHER("อื่นๆ");

    val isPen: Boolean get() = this == STYLUS || this == ERASER

    companion object {
        // ค่าตรงกับ MotionEvent.TOOL_TYPE_*
        fun fromToolType(toolType: Int): InputTool = when (toolType) {
            1 -> FINGER
            2 -> STYLUS
            4 -> ERASER
            else -> OTHER
        }
    }
}
