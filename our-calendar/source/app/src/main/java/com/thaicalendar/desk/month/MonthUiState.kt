package com.thaicalendar.desk.month

import com.thaicalendar.ink.CustomSticker
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** ทิศทางการเปลี่ยนเดือน สำหรับกำหนดทิศทาง animation ของตาราง */
enum class MonthNavigationDirection {
    NONE,
    PREVIOUS,
    NEXT,
}

/** โทนสีของเลขวันที่ตาม DESIGN.md */
enum class DayNumberTone {
    /** วันจันทร์–ศุกร์ปกติ (#17206B) */
    WEEKDAY_NAVY,

    /** วันเสาร์ปกติ (#3F57B5) */
    SATURDAY_BLUE,

    /** วันอาทิตย์และวันหยุดทุกชนิด (ราชการ/ธนาคาร) (#C4101A) */
    HOLIDAY_OR_SUNDAY_RED,
}

/** ข้อมูลหนึ่งช่องหัววันในแถววันประจำสัปดาห์ (อาทิตย์..เสาร์) */
data class WeekdayHeaderUiModel(
    val dayOfWeek: DayOfWeek,
    val englishShort: String,
    val thaiShort: String,
    val chineseChar: String?,
    val isSunday: Boolean,
)

/** ข้อมูลหนึ่งช่องในตารางเดือน (7 คอลัมน์ × 4..6 แถว) */
sealed interface MonthCellUiModel {
    /** ช่องว่างหัวหรือท้ายเดือน (เขียนไม่ได้ พื้นเทาอ่อน) */
    data class Empty(
        val index: Int,
    ) : MonthCellUiModel

    /** ช่องวันจริงของเดือนที่แสดงอยู่ */
    data class Day(
        val date: LocalDate,
        val dayNumberText: String,
        val numberTone: DayNumberTone,
        val isToday: Boolean,
        val isWanPhra: Boolean,
        /** ชื่อฤดูลักษณ์จีนแนวตั้งสีแดง (ซ่อนถ้าตรงวันพระหรือปิดวันจีน) */
        val solarTermChinese: String?,
        /** ข้างขึ้น-แรมเลขไทย เช่น "แรม ๘ ค่ำ" */
        val lunarText: String?,
        val lunarIsBold: Boolean,
        val lunarIsRed: Boolean,
        /** วันจันทรคติจีนแนวตั้ง เช่น "初一", "十五" (null เมื่อปิดวันจีน) */
        val chineseDayText: String?,
        /** true เมื่อเป็นชิวอิด (初一) หรือจับโหงว (十五) แสดงอักษรขาวในกรอบแดง */
        val isChineseDayBoxed: Boolean,
        val chineseDayIsRed: Boolean,
        /** ชื่อวันหยุด (สีแดง) หรือชื่อเทศกาลไทย/จีน (สีดำ) ชิดขวาล่างแถบจด */
        val bottomLabelText: String?,
        /** true = วันหยุด (สีแดง), false = เทศกาลจีนหรือลอยกระทง (สีดำ) */
        val bottomLabelIsHoliday: Boolean,
        /** ข้อความอ่านออกเสียงสำหรับ TalkBack */
        val talkBackDescription: String,
        /** จำนวนเส้นหมึกในช่องวันนี้ (สำหรับ TalkBack "มีลายมือ N เส้น" และ semantics hook) */
        val strokeCount: Int = 0,
        /** จำนวนแผ่นที่มีลายมือในช่องวันนี้ (Story 17: แสดงป้ายเมื่อ >= 2) */
        val pageCount: Int = 0,
        /** สติ๊กเกอร์ที่มีผลแสดงในช่องวันนี้ เรียงตามลำดับมาตรฐาน 6 ชนิด (Story 20, CAP-12) */
        val stickers: List<ResolvedSticker> = emptyList(),
        // ---- Story 8: ข้อมูลเต็มสำหรับคอลัมน์ซ้ายใน `day-sheet` ----
        /** ชื่อวันเต็ม เช่น "พฤหัสบดี" */
        val weekdayFullText: String = "",
        /** เดือนและปี พ.ศ. เช่น "ธันวาคม 2569" */
        val monthYearText: String = "",
        /** ข้างขึ้น-แรมพร้อมเลขเดือน เช่น "ขึ้น ๑ ค่ำ เดือน ๑" */
        val lunarFullText: String? = null,
        /** วันจันทรคติจีนเต็ม เช่น "十一月初二" (null เมื่อปิดวันจีน) */
        val chineseFullText: String? = null,
        /** ชื่อวันหยุดเต็ม (`ResolvedHoliday.name`) หรือเทศกาล/วันสำคัญเมื่อไม่มีวันหยุดราชการ */
        val fullHolidayName: String? = null,
        /** true = วันหยุดราชการ/ธนาคาร แสดงบนป้ายแดง `#C4101A` */
        val isFullHolidayRed: Boolean = false,
        /** เลขมงคลประจำวัน (โหราศาสตร์ไทย เพื่อความบันเทิง) */
        val luckyNumbers: LuckyNumbers? = null,
    ) : MonthCellUiModel
}

/** สถานะทั้งหมดที่จำเป็นสำหรับการวาดหน้าเดือน (immutable) */
data class MonthUiState(
    val displayedMonth: YearMonth,
    val today: LocalDate,
    val isCurrentMonth: Boolean,
    val showChineseCalendar: Boolean,
    val thaiMonthYearTitle: String,
    val thaiZodiac: String,
    val chineseZodiac: String?,
    val chineseSolarMonth: String?,
    val monthNumberText: String,
    val englishMonthYear: String,
    val prevMonthShort: String,
    val nextMonthShort: String,
    val prevMonthTalkBack: String,
    val nextMonthTalkBack: String,
    val weekdays: List<WeekdayHeaderUiModel>,
    val rowCount: Int,
    val cells: List<MonthCellUiModel>,
    /** ข้อความแถบแจ้งเตือนตามลำดับความสำคัญ 5 ขั้น (A15/A7/ขาดวันหยุด) */
    val noticeBarText: String?,
    val navigationDirection: MonthNavigationDirection = MonthNavigationDirection.NONE,
    /** เส้นหมึกทั้งหมดของเดือนที่แสดงอยู่ (รวมเส้นจาก DB และเส้นที่กำลังรอเขียนลง DB) */
    val strokes: List<InkStroke> = emptyList(),
    /** วันที่ที่กำลังขยายอยู่ใน `day-sheet` หรือ `null` เมื่ออยู่หน้าเดือน */
    val openedDayDate: LocalDate? = null,
    /** แผ่นที่กำลังเปิดใน `day-sheet` (0-based) */
    val openedDayPage: Int = 0,
    /** จำนวนแผ่นทั้งหมดที่เปิดใน `day-sheet` (1..10; แผ่นว่างท้ายสุดยุบเมื่อปิด) */
    val openedDayPageCount: Int = 1,
    /** รายการ Custom Sticker ที่ยังไม่ถูกลบสำหรับแท็บ "สร้างเอง" */
    val customStickers: List<CustomSticker> = emptyList(),
    /** รายการสติ๊กเกอร์มาตรฐานที่ใช้บ่อยสุดสำหรับแท็บ "ใช้บ่อย" */
    val frequentStickerTypes: List<StickerType> = DEFAULT_FREQUENT_STICKER_TYPES,
) {
    /** ช่องวันของ [openedDayDate] ในเดือนนี้ (ถ้าเปิดอยู่) */
    val openedDayCell: MonthCellUiModel.Day?
        get() {
            val target = openedDayDate ?: return null
            return cells.firstOrNull { it is MonthCellUiModel.Day && it.date == target } as? MonthCellUiModel.Day
        }

    companion object {
        val DEFAULT_FREQUENT_STICKER_TYPES: List<StickerType> = StickerType.entries.take(6)
    }
}
