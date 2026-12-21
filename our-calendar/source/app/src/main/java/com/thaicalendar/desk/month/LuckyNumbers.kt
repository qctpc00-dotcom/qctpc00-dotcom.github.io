package com.thaicalendar.desk.month

import com.thaicalendar.calendar.LunarPhase
import com.thaicalendar.calendar.ThaiLunarDate
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * เลขมงคลประจำวันตามแนวโหราศาสตร์ไทย (เพื่อความบันเทิงเท่านั้น — ทำนายผลสลากไม่ได้)
 *
 * วิธีคิด (คงที่ วันเดียวกันได้เลขเดิมเสมอ):
 * - หลักแรก = เลขดาวประจำวัน (อาทิตย์ ๑ จันทร์ ๒ อังคาร ๓ พุธ ๔ พฤหัสบดี ๕ ศุกร์ ๖ เสาร์ ๗)
 * - หลักสอง = (ค่ำ + เดือนจันทรคติ + ๕ เมื่อข้างแรม) หลักหน่วย
 * - หลักสาม = ผลรวมเลขวันที่ + เดือน + ปี พ.ศ. ๒ หลักท้าย หลักหน่วย
 */
data class LuckyNumbers(
    val planetName: String,
    val planetNumber: Int,
    val twoDigit: String,
    val threeDigit: String,
    val extras: List<String>,
)

object ThaiLuckyNumbers {
    private val planets = mapOf(
        DayOfWeek.SUNDAY to ("อาทิตย์" to 1),
        DayOfWeek.MONDAY to ("จันทร์" to 2),
        DayOfWeek.TUESDAY to ("อังคาร" to 3),
        DayOfWeek.WEDNESDAY to ("พุธ" to 4),
        DayOfWeek.THURSDAY to ("พฤหัสบดี" to 5),
        DayOfWeek.FRIDAY to ("ศุกร์" to 6),
        DayOfWeek.SATURDAY to ("เสาร์" to 7),
    )

    fun forDate(date: LocalDate, lunar: ThaiLunarDate?): LuckyNumbers {
        val (planetName, planet) = planets.getValue(date.dayOfWeek)
        val d1 = planet % 10
        val d2 = if (lunar != null) {
            (lunar.day + lunar.month + if (lunar.phase == LunarPhase.WANING) 5 else 0) % 10
        } else {
            date.dayOfMonth % 10
        }
        val beYear2 = (date.year + 543) % 100
        val d3 = (digitSum(date.dayOfMonth) + digitSum(date.monthValue) + digitSum(beYear2)) % 10
        val two = "$d1$d2"
        val three = "$d1$d2$d3"
        val extras = linkedSetOf("$d2$d1", "$d2$d3", "${(d1 + d2) % 10}$d3").filter { it != two }
        return LuckyNumbers(planetName, planet, two, three, extras)
    }

    private fun digitSum(n: Int): Int = n.toString().sumOf { it - '0' }
}
