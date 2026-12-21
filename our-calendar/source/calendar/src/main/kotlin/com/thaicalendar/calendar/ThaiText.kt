package com.thaicalendar.calendar

import java.time.DayOfWeek
import java.time.Month

/**
 * ปีนักษัตรทั้ง 12 (เปลี่ยนวันที่ 1 มกราคม ตามปฏิทินตั้งโต๊ะทั่วไปและ DESIGN.md)
 */
enum class ZodiacAnimal(
    val thaiName: String,
    val chineseChar: String,
) {
    RAT("ชวด", "鼠"),
    OX("ฉลู", "牛"),
    TIGER("ขาล", "虎"),
    RABBIT("เถาะ", "兔"),
    DRAGON("มะโรง", "龍"),
    SNAKE("มะเส็ง", "蛇"),
    HORSE("มะเมีย", "馬"),
    GOAT("มะแม", "羊"),
    MONKEY("วอก", "猴"),
    ROOSTER("ระกา", "雞"),
    DOG("จอ", "狗"),
    PIG("กุน", "豬");

    companion object {
        fun forGregorianYear(gregorianYear: Int): ZodiacAnimal {
            val index = Math.floorMod(gregorianYear.toLong() - 4L, 12L).toInt()
            return entries[index]
        }
    }
}

/**
 * ตัวจัดรูปแบบข้อความไทยและจีนตาม DESIGN.md
 * - เลขวันที่และปีสากล/พ.ศ. ใช้เลขอารบิก
 * - ข้างขึ้น-แรมและเลขเดือนจันทรคติไทยใช้เลขไทย
 */
object ThaiText {
    private const val THAI_DIGITS = "๐๑๒๓๔๕๖๗๘๙"
    private const val CHINESE_DIGITS = "一二三四五六七八九十"

    private val THAI_MONTH_FULL = arrayOf(
        "มกราคม",
        "กุมภาพันธ์",
        "มีนาคม",
        "เมษายน",
        "พฤษภาคม",
        "มิถุนายน",
        "กรกฎาคม",
        "สิงหาคม",
        "กันยายน",
        "ตุลาคม",
        "พฤศจิกายน",
        "ธันวาคม",
    )

    private val THAI_MONTH_SHORT = arrayOf(
        "ม.ค.",
        "ก.พ.",
        "มี.ค.",
        "เม.ย.",
        "พ.ค.",
        "มิ.ย.",
        "ก.ค.",
        "ส.ค.",
        "ก.ย.",
        "ต.ค.",
        "พ.ย.",
        "ธ.ค.",
    )

    fun toThaiDigits(number: Int): String = buildString {
        for (ch in number.toString()) {
            if (ch in '0'..'9') {
                append(THAI_DIGITS[ch - '0'])
            } else {
                append(ch)
            }
        }
    }

    /** ข้อความข้างขึ้น-แรมแบบสั้นสำหรับช่องวันหน้าเดือน เช่น "แรม ๘ ค่ำ" */
    fun thaiLunarShort(lunar: ThaiLunarDate): String {
        val phaseText = when (lunar.phase) {
            LunarPhase.WAXING -> "ขึ้น"
            LunarPhase.WANING -> "แรม"
        }
        return "$phaseText ${toThaiDigits(lunar.day)} ค่ำ"
    }

    /** ข้อความข้างขึ้น-แรมแบบเต็มสำหรับ day-sheet เช่น "ขึ้น ๑๕ ค่ำ เดือน ๘ หลัง" */
    fun thaiLunarFull(lunar: ThaiLunarDate): String {
        val base = "${thaiLunarShort(lunar)} เดือน ${toThaiDigits(lunar.month)}"
        return when {
            lunar.isSecondMonth8 -> "$base หลัง"
            lunar.isFirstMonth8OfAthikamat -> "$base แรก"
            else -> base
        }
    }

    /** ชื่อเดือนจันทรคติจีน เช่น "正月", "十一月", "閏六月" */
    fun chineseMonth(lunar: ChineseLunarDate): String {
        require(lunar.month in 1..12) { "Invalid Chinese lunar month: ${lunar.month}" }
        val prefix = if (lunar.isLeapMonth) "閏" else ""
        val name = when (lunar.month) {
            1 -> "正月"
            in 2..10 -> "${CHINESE_DIGITS[lunar.month - 1]}月"
            11 -> "十一月"
            12 -> "十二月"
            else -> unreachable()
        }
        return "$prefix$name"
    }

    private fun unreachable(): Nothing = error("Unreachable")

    /** วันจันทรคติจีน เช่น "初一", "十五", "二十", "廿四", "三十" */
    fun chineseDay(day: Int): String {
        require(day in 1..30) { "Invalid Chinese lunar day: $day" }
        return when {
            day <= 10 -> "初${CHINESE_DIGITS[day - 1]}"
            day < 20 -> "十${CHINESE_DIGITS[day - 11]}"
            day == 20 -> "二十"
            day < 30 -> "廿${CHINESE_DIGITS[day - 21]}"
            else -> "三十"
        }
    }

    /** วันจันทรคติจีนแบบเต็มสำหรับ day-sheet เช่น "十一月初二", "閏六月初一" */
    fun chineseFull(lunar: ChineseLunarDate): String = "${chineseMonth(lunar)}${chineseDay(lunar.day)}"

    /** เดือนสุริยคติแบบอักษรจีนในแถบหัวเดือน เช่น "一月" .. "十二月" */
    fun chineseSolarMonth(month: Month): String {
        val m = month.value
        val num = if (m <= 10) "${CHINESE_DIGITS[m - 1]}" else "十${CHINESE_DIGITS[m - 11]}"
        return "${num}月"
    }

    fun thaiMonthFull(month: Month): String = THAI_MONTH_FULL[month.value - 1]

    fun thaiMonthShort(month: Month): String = THAI_MONTH_SHORT[month.value - 1]

    fun thaiZodiacYear(zodiac: ZodiacAnimal): String = "ปี${zodiac.thaiName}"

    fun chineseZodiacYear(zodiac: ZodiacAnimal): String = "${zodiac.chineseChar}年"

    fun thaiWeekdayFull(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.SUNDAY -> "อาทิตย์"
        DayOfWeek.MONDAY -> "จันทร์"
        DayOfWeek.TUESDAY -> "อังคาร"
        DayOfWeek.WEDNESDAY -> "พุธ"
        DayOfWeek.THURSDAY -> "พฤหัสบดี"
        DayOfWeek.FRIDAY -> "ศุกร์"
        DayOfWeek.SATURDAY -> "เสาร์"
    }

    fun thaiWeekdayHeader(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.THURSDAY -> "พฤหัส"
        else -> thaiWeekdayFull(dayOfWeek)
    }

    fun chineseWeekday(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.SUNDAY -> "日"
        DayOfWeek.MONDAY -> "一"
        DayOfWeek.TUESDAY -> "二"
        DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"
        DayOfWeek.FRIDAY -> "五"
        DayOfWeek.SATURDAY -> "六"
    }

    fun buddhistObservanceName(observance: BuddhistObservance): String = when (observance) {
        BuddhistObservance.MAKHA_BUCHA -> "วันมาฆบูชา"
        BuddhistObservance.VISAKHA_BUCHA -> "วันวิสาขบูชา"
        BuddhistObservance.ASALHA_BUCHA -> "วันอาสาฬหบูชา"
        BuddhistObservance.KHAO_PHANSA -> "วันเข้าพรรษา"
        BuddhistObservance.OK_PHANSA -> "วันออกพรรษา"
    }

    fun thaiFestivalName(festival: ThaiFestival): String = when (festival) {
        ThaiFestival.LOY_KRATHONG -> "ลอยกระทง"
    }

    fun chineseFestivalName(festival: ChineseFestival): String = when (festival) {
        ChineseFestival.CHINESE_NEW_YEAR_EVE -> "ไหว้ตรุษจีน"
        ChineseFestival.CHINESE_NEW_YEAR -> "ตรุษจีน"
        ChineseFestival.QINGMING -> "เช็งเม้ง"
        ChineseFestival.DRAGON_BOAT -> "ไหว้บ๊ะจ่าง"
        ChineseFestival.GHOST_FESTIVAL -> "สารทจีน"
        ChineseFestival.MID_AUTUMN -> "ไหว้พระจันทร์"
        ChineseFestival.VEGETARIAN_START -> "เริ่มกินเจ"
        ChineseFestival.VEGETARIAN_END -> "วันสุดท้ายกินเจ"
        ChineseFestival.DONGZHI -> "ตังโจ่ย"
    }
}
