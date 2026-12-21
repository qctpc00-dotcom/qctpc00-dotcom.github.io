package com.thaicalendar.holidays

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * จัดรูปป้ายชื่อวันหยุดตามกติกาปฏิทินไทย:
 * - วันหยุดทั้งราชการและธนาคารแสดงเป็นเลขแดงทั้งหมด
 * - เติม `(ราชการ)` หรือ `(ธนาคาร)` ท้ายชื่อเฉพาะวันที่หยุดฝ่ายเดียวในวันจันทร์–ศุกร์
 * - วันเสาร์–อาทิตย์ไม่เติมวงเล็บ
 * - ไม่เติมซ้ำถ้าชื่อลงท้ายด้วยวงเล็บนั้นอยู่แล้ว
 */
object HolidayLabelFormatter {
    const val GOV_SUFFIX: String = "(ราชการ)"
    const val BANK_SUFFIX: String = "(ธนาคาร)"

    fun format(
        date: LocalDate,
        name: String,
        gov: Boolean,
        bank: Boolean,
    ): String {
        val trimmed = name.trim()
        val isWeekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        if (trimmed.isEmpty() || isWeekend || (gov && bank) || (!gov && !bank)) {
            return trimmed
        }
        val suffix = if (gov) GOV_SUFFIX else BANK_SUFFIX
        return if (trimmed.endsWith(suffix)) {
            trimmed
        } else {
            "$trimmed $suffix"
        }
    }

    fun format(entry: HolidayEntry): String =
        format(date = entry.date, name = entry.name, gov = entry.gov, bank = entry.bank)
}
