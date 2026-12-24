package com.thaicalendar.desk.month

import java.time.LocalDate

/**
 * วันออกสลากกินแบ่งรัฐบาล — ปกติวันที่ 1 และ 16 ของเดือน เว้นงวดที่สำนักงานสลากฯ ประกาศเลื่อน
 *
 * งวดที่เลื่อน (จากข่าวประกาศสำนักงานสลากกินแบ่งรัฐบาล ค้นเมื่อ 24 ธ.ค. 2569):
 * - งวด 16 ธ.ค. 2569 → 17 ธ.ค. 2569 (พระราชพิธี)
 * - งวด 1 ม.ค. 2570 → 2 ม.ค. 2570 (วันขึ้นปีใหม่)
 * - งวด 16 ม.ค. 2570 → 17 ม.ค. 2570
 * งวดอื่นยังเป็นวันปกติ (อาจเลื่อนตามประกาศภายหลัง) — เพิ่มรายการใหม่ใน [MOVED] เมื่อมีประกาศ
 */
object LotteryDates {
    /** วันปกติ → วันออกจริง */
    private val MOVED: Map<LocalDate, LocalDate> = mapOf(
        LocalDate.of(2026, 12, 16) to LocalDate.of(2026, 12, 17),
        LocalDate.of(2027, 1, 1) to LocalDate.of(2027, 1, 2),
        LocalDate.of(2027, 1, 16) to LocalDate.of(2027, 1, 17),
    )
    private val ACTUAL_FROM_MOVED: Map<LocalDate, LocalDate> = MOVED.entries.associate { (k, v) -> v to k }

    /** ข้อความงวดสลากของวันนี้ หรือ null ถ้าไม่ใช่วันออก */
    fun labelFor(date: LocalDate): String? {
        ACTUAL_FROM_MOVED[date]?.let { normal ->
            return "หวยออกวันนี้ (เลื่อนจากงวด ${normal.dayOfMonth} ${thaiMonthShort(normal)})"
        }
        val isNormalDay = date.dayOfMonth == 1 || date.dayOfMonth == 16
        if (isNormalDay) {
            MOVED[date]?.let { actual -> return "งวดนี้เลื่อนไปออกวันที่ ${actual.dayOfMonth} ${thaiMonthShort(actual)}" }
            return "หวยออก (งวดปกติ อาจเลื่อนตามประกาศ)"
        }
        return null
    }

    /** วันนี้เป็นวันที่สลากออกจริง (ตามวันปกติหรือวันที่เลื่อนมา) */
    fun isDrawDay(date: LocalDate): Boolean =
        ACTUAL_FROM_MOVED.containsKey(date) || ((date.dayOfMonth == 1 || date.dayOfMonth == 16) && !MOVED.containsKey(date))

    private fun thaiMonthShort(d: LocalDate): String = listOf(
        "ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.",
    )[d.monthValue - 1]
}
