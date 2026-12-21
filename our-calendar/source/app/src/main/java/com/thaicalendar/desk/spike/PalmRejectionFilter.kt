package com.thaicalendar.desk.spike

/**
 * กันฝ่ามือ (pure Kotlin)
 * - นิ้วที่ touchMajor ใหญ่กว่าเกณฑ์ = ฝ่ามือ → ไม่วาด
 * - ถ้าเห็นปากกาแล้ว: ไม่รับนิ้วขณะปากกาแตะอยู่ และภายใน [fingerCooldownMs] หลังยกปากกา
 * ปากกา/ปลายยางลบรับเสมอ
 */
class PalmRejectionFilter(
    private val palmThresholdPx: Float,
    private val fingerCooldownMs: Long = DEFAULT_FINGER_COOLDOWN_MS,
) {
    private var activeStylusCount = 0
    private var lastStylusUpMs: Long? = null

    val isStylusActive: Boolean get() = activeStylusCount > 0

    /** เรียกตอน pointer ลง คืน true ถ้าให้วาด */
    fun acceptDown(tool: InputTool, touchMajorPx: Float, timeMs: Long): Boolean {
        if (tool.isPen) {
            activeStylusCount++
            return true
        }
        if (isPalm(tool, touchMajorPx)) return false
        if (activeStylusCount > 0) return false
        val lastUp = lastStylusUpMs
        if (lastUp != null && timeMs - lastUp < fingerCooldownMs) return false
        return true
    }

    /** ใช้ระหว่างลาก — นิ้วที่ขยายจนเป็นฝ่ามือให้ยกเลิกเส้น */
    fun isPalm(tool: InputTool, touchMajorPx: Float): Boolean =
        !tool.isPen && touchMajorPx > palmThresholdPx

    /** เรียกเมื่อ pointer ปากกายก/ถูกยกเลิก */
    fun stylusUp(timeMs: Long) {
        if (activeStylusCount > 0) activeStylusCount--
        lastStylusUpMs = timeMs
    }

    fun reset() {
        activeStylusCount = 0
        lastStylusUpMs = null
    }

    companion object {
        /**
         * 75dp: วัดจริงบน Kindle Fire HD 8 — นิ้วผู้ใหญ่ ≤ 87px (≈65dp), ก้อนหลักสันมือ ≥ 123px (≈92dp)
         * ค่าเดิม 40dp ตัดนิ้วใหญ่ทิ้ง (ดู PalmRejectionFilterTest)
         */
        const val DEFAULT_PALM_THRESHOLD_DP = 75f
        const val DEFAULT_FINGER_COOLDOWN_MS = 500L
    }
}
