package com.thaicalendar.desk.spike

/** ข้อมูลที่แถบข้อมูลแสดง — เขียนจาก touch handler (main thread) อ่านโดยตัวจับเวลาของหน้าจอ */
class SpikeStats {
    val rateMeter = InputRateMeter()
    var lastTool: InputTool? = null
    var lastPressure: Float = 0f
    var lastTouchMajorDp: Float = 0f
    var strokeCount: Int = 0

    fun reset() {
        rateMeter.reset()
        lastTool = null
        lastPressure = 0f
        lastTouchMajorDp = 0f
        strokeCount = 0
    }
}
