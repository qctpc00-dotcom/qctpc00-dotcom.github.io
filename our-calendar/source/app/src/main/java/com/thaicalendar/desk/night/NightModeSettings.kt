package com.thaicalendar.desk.night

import com.thaicalendar.calendar.ThaiText
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale

/**
 * ค่าการตั้งค่าโหมดกลางคืน CAP-8 (EXPERIENCE/DESIGN settings-row โหมดกลางคืน + A23)
 * เวลาเก็บเป็นนาทีนับจากเที่ยงคืน (0..1439) ทีละ 15 นาที
 */
data class NightModeSettings(
    val enabled: Boolean = true,
    val startMinuteOfDay: Int = DEFAULT_START_MINUTE,
    val endMinuteOfDay: Int = DEFAULT_END_MINUTE,
) {
    /** ตั้งเวลาเริ่มและเวลาสิ้นสุดตรงกัน = ช่วงว่าง โหมดกลางคืนจะไม่ทำงาน */
    val hasEmptyWindow: Boolean
        get() = startMinuteOfDay == endMinuteOfDay

    /** ปัดเวลาลงเข้าจังหวะ 15 นาที และจำกัดอยู่ใน 00:00..23:45 กันค่าเสียใน prefs */
    fun sanitized(): NightModeSettings = copy(
        startMinuteOfDay = sanitizeMinute(startMinuteOfDay),
        endMinuteOfDay = sanitizeMinute(endMinuteOfDay),
    )

    /**
     * ตรวจว่าเวลา [minuteOfDay] (0..1439) อยู่ในช่วงกลางคืนหรือไม่:
     * - ปิดสวิตช์ หรือ `start == end` → `false`
     * - ช่วงวันเดียวกัน (`start < end` เช่น 00:30–05:30) → `minute in start until end`
     * - ช่วงข้ามเที่ยงคืน (`start > end` เช่น 22:00–06:00) → `minute >= start || minute < end`
     */
    fun isInNightWindow(minuteOfDay: Int): Boolean {
        if (!enabled) return false
        val clean = sanitized()
        if (clean.startMinuteOfDay == clean.endMinuteOfDay) return false
        val m = minuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)
        return if (clean.startMinuteOfDay < clean.endMinuteOfDay) {
            m in clean.startMinuteOfDay until clean.endMinuteOfDay
        } else {
            m >= clean.startMinuteOfDay || m < clean.endMinuteOfDay
        }
    }

    /** ข้อความสรุปของแถว "โหมดกลางคืน" ในหน้าการตั้งค่าหลัก */
    fun mainRowSummary(): String {
        val clean = sanitized()
        return when {
            !clean.enabled -> "ปิดอยู่"
            clean.hasEmptyWindow -> "เวลาเริ่มและสิ้นสุดตรงกัน"
            else -> "${formatNightMinuteOfDay(clean.startMinuteOfDay)} – ${formatNightMinuteOfDay(clean.endMinuteOfDay)}"
        }
    }

    companion object {
        const val DEFAULT_START_MINUTE: Int = 22 * 60 // 22:00
        const val DEFAULT_END_MINUTE: Int = 6 * 60 // 06:00
        const val MINUTES_PER_DAY: Int = 24 * 60
        const val STEP_MINUTES: Int = 15
        const val MAX_STEP_MINUTE: Int = MINUTES_PER_DAY - STEP_MINUTES // 23:45 = 1425

        /** เวลาไม่แตะจอก่อนเข้า/กลับเข้าโหมดกลางคืน (5 นาที) */
        const val IDLE_REENTER_MS: Long = 5 * 60 * 1_000L

        /** ความสว่างหน้าต่างแอปขณะแสดง night-screen (~5%) */
        const val DIM_SCREEN_BRIGHTNESS: Float = 0.05f

        /** ระยะขยับสูงสุดกันจอเบิร์นตาม DESIGN.md (±16dp แนวนอน, ±12dp แนวตั้ง) */
        const val MAX_BURN_IN_SHIFT_X_DP: Int = 16
        const val MAX_BURN_IN_SHIFT_Y_DP: Int = 12

        val DEFAULT = NightModeSettings()

        val ALLOWED_MINUTES: List<Int> = (0..MAX_STEP_MINUTE step STEP_MINUTES).toList()

        fun sanitizeMinute(raw: Int): Int {
            val clamped = raw.coerceIn(0, MAX_STEP_MINUTE)
            return (clamped / STEP_MINUTES) * STEP_MINUTES
        }

        /** ฟอร์แมตนาทีของวันเป็นเลขอารบิก 24 ชั่วโมง เช่น `22:00`, `06:00` */
        fun formatNightMinuteOfDay(minuteOfDay: Int): String {
            val m = minuteOfDay.coerceIn(0, MINUTES_PER_DAY - 1)
            return "%02d:%02d".format(Locale.US, m / 60, m % 60)
        }

        /** นาฬิกาบน night-screen เช่น `22:00`, `05:07` */
        fun formatNightClock(dateTime: ZonedDateTime): String =
            "%02d:%02d".format(Locale.US, dateTime.hour, dateTime.minute)

        /** วันที่เต็มบน night-screen เลขอารบิก + พ.ศ. เช่น `วันจันทร์ที่ 14 ธันวาคม 2569` (A3, A23) */
        fun formatNightDateThai(date: LocalDate): String =
            "วัน${ThaiText.thaiWeekdayFull(date.dayOfWeek)}ที่ ${date.dayOfMonth} " +
                "${ThaiText.thaiMonthFull(date.month)} ${date.year + 543}"

        /**
         * คำนวณระยะขยับ (dxDp, dyDp) รายนาทีแบบค่อยเป็นค่อยไปภายในกรอบ ±16dp × ±12dp
         * เพื่อไม่ให้พิกเซลสว่างค้างจุดเดิมตลอดคืน
         */
        fun burnInOffsetDp(minuteOfDay: Int): Pair<Int, Int> {
            val m = minuteOfDay.mod(MINUTES_PER_DAY)
            // คาบแนวนอน 16 นาที (-16..+16 ก้าวละ 4dp), คาบแนวตั้ง 12 นาที (-12..+12 ก้าวละ 4dp) ไม่ซ้ำจุดเดิมง่าย
            val xWave = triangleWave(step = m, halfPeriod = 8) // -8..+8
            val yWave = triangleWave(step = m / 2, halfPeriod = 6) // -6..+6
            val dx = (xWave * 2).coerceIn(-MAX_BURN_IN_SHIFT_X_DP, MAX_BURN_IN_SHIFT_X_DP)
            val dy = (yWave * 2).coerceIn(-MAX_BURN_IN_SHIFT_Y_DP, MAX_BURN_IN_SHIFT_Y_DP)
            return dx to dy
        }

        /** คลื่นสามเหลี่ยมจำนวนเต็มในช่วง `[-halfPeriod, +halfPeriod]` */
        private fun triangleWave(step: Int, halfPeriod: Int): Int {
            val period = halfPeriod * 2
            val pos = step.mod(period * 2)
            return when {
                pos <= period -> pos - halfPeriod
                else -> (period * 2 - pos) - halfPeriod
            }
        }
    }
}

/**
 * ตัวตัดสินว่าควรแสดง `night-screen` ณ ขณะนี้หรือไม่ (บริสุทธิ์ ทดสอบบน JVM ได้ครบทุกเงื่อนไข)
 */
object NightModeEvaluator {
    fun shouldShowNightScreen(
        settings: NightModeSettings,
        isOnMonthRoute: Boolean,
        isDrawingInProgress: Boolean,
        hasActiveReminder: Boolean,
        currentMinuteOfDay: Int,
        nowElapsedMs: Long,
        lastActivityElapsedMs: Long,
        idleTimeoutMs: Long = NightModeSettings.IDLE_REENTER_MS,
    ): Boolean {
        if (!isOnMonthRoute) return false
        if (isDrawingInProgress) return false
        if (hasActiveReminder) return false
        if (!settings.isInNightWindow(currentMinuteOfDay)) return false
        val idleMs = (nowElapsedMs - lastActivityElapsedMs).coerceAtLeast(0L)
        return idleMs >= idleTimeoutMs
    }
}
