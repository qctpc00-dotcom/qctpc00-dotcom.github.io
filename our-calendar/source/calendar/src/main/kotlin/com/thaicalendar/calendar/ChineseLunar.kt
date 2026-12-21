package com.thaicalendar.calendar

import java.time.LocalDate
import kotlin.math.abs

/**
 * 24 ฤดูลักษณ์ (二十四節氣) เรียงจาก小寒 (285°) ถึง 冬至 (270°)
 * ใช้ตัวอักษรจีนตัวเต็มตาม DESIGN.md (Noto Sans TC) และ HKO
 */
enum class SolarTerm(val chineseName: String) {
    XIAOHAN("小寒"),
    DAHAN("大寒"),
    LICHUN("立春"),
    YUSHUI("雨水"),
    JINGZHE("驚蟄"),
    CHUNFEN("春分"),
    QINGMING("清明"),
    GUYU("穀雨"),
    LIXIA("立夏"),
    XIAOMAN("小滿"),
    MANGZHONG("芒種"),
    XIAZHI("夏至"),
    XIAOSHU("小暑"),
    DASHU("大暑"),
    LIQIU("立秋"),
    CHUSHU("處暑"),
    BAILU("白露"),
    QIUFEN("秋分"),
    HANLU("寒露"),
    SHUANGJIANG("霜降"),
    LIDONG("立冬"),
    XIAOXUE("小雪"),
    DAXUE("大雪"),
    DONGZHI("冬至"),
}

/** ข้อมูลวันจันทรคติจีนและฤดูลักษณ์ (คำนวณตามเวลาปักกิ่ง UTC+8) */
data class ChineseLunarDate(
    val month: Int,
    val isLeapMonth: Boolean,
    val day: Int,
    val monthLength: Int,
    val solarTerm: SolarTerm?,
) {
    /** ชิวอิด (初一) หรือ จับโหงว (十五) — แสดงในกรอบแดงตาม DESIGN.md */
    val isChiewItOrCapGo: Boolean
        get() = day == 1 || day == 15
}

internal object ChineseLunarCalculator {

    fun calculate(date: LocalDate): ChineseLunarDate? = calculateEpochDay(date.toEpochDay())

    internal fun calculateEpochDay(epochDay: Long): ChineseLunarDate? {
        if (epochDay < ChineseCalendarData.FIRST_EPOCH_DAY || epochDay > ChineseCalendarData.LAST_EPOCH_DAY) {
            return null
        }

        val target = epochDay.toInt()
        val starts = ChineseCalendarData.MONTH_START_EPOCH_DAYS
        val monthIdx = upperBound(starts, target) - 1
        require(monthIdx in ChineseCalendarData.MONTH_SIGNED_NUMBERS.indices) {
            "Epoch day $epochDay outside precomputed Chinese month table"
        }

        val signedMonth = ChineseCalendarData.MONTH_SIGNED_NUMBERS[monthIdx]
        val monthLength = starts[monthIdx + 1] - starts[monthIdx]
        val day = (target - starts[monthIdx]) + 1

        val termIdx = ChineseCalendarData.SOLAR_TERM_EPOCH_DAYS.binarySearch(target)
        val solarTerm = if (termIdx >= 0) {
            SolarTerm.entries[ChineseCalendarData.SOLAR_TERM_ORDINALS[termIdx].toInt()]
        } else {
            null
        }

        return ChineseLunarDate(
            month = abs(signedMonth),
            isLeapMonth = signedMonth < 0,
            day = day,
            monthLength = monthLength,
            solarTerm = solarTerm,
        )
    }

    /** First index i where array[i] > value (like C++ upper_bound / Python bisect_right). */
    private fun upperBound(array: IntArray, value: Int): Int {
        var lo = 0
        var hi = array.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (array[mid] <= value) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return lo
    }
}
