package com.thaicalendar.desk.month

import com.thaicalendar.calendar.BuddhistObservance
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ChineseFestival
import com.thaicalendar.calendar.ChineseLunarDate
import com.thaicalendar.calendar.LunarPhase
import com.thaicalendar.calendar.SolarTerm
import com.thaicalendar.calendar.ThaiFestival
import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarDate
import com.thaicalendar.calendar.ThaiLunarYearType
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.calendar.ZodiacAnimal
import com.thaicalendar.holidays.HolidayLabelFormatter
import com.thaicalendar.holidays.HolidayRepository
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Font
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/**
 * 1.4-UNIT-003: ตรวจสอบว่าอักษรจีนทุกตัวที่ `:calendar` สร้างได้มี glyph ครบ 100%
 * ในฟอนต์ subset ที่ทุกรุ่นใช้ (`noto_sans_tc_*`) พร้อมตรวจทุกข้อความไทยจาก `:calendar`, `:holidays`,
 * และ UI หน้าเดือนกับฟอนต์ Sarabun และ Kanit (ฟอนต์เฉพาะรุ่นตรวจใน `test<รุ่น>` ของรุ่นนั้น)
 */
class FontGlyphCoverageTest {

    @Test
    fun chineseFontSubsets_contain100PercentOfCalendarChineseGlyphs() {
        val chineseFonts = listOf(
            "noto_sans_tc_medium.ttf",
            "noto_sans_tc_bold.ttf",
        )

        val uniqueCodePoints = calendarChineseCodePoints()
        assertTrue("Expected at least 50 unique Chinese characters from :calendar", uniqueCodePoints.size >= 50)

        for (fileName in chineseFonts) {
            val tcFont = Font.createFont(Font.TRUETYPE_FONT, embeddedFontFile(fileName))
            val missing = uniqueCodePoints.filter { cp -> !tcFont.canDisplay(cp) }
            assertTrue(
                "Missing Chinese glyphs in $fileName: ${
                    missing.joinToString("") { String(Character.toChars(it)) }
                }",
                missing.isEmpty(),
            )
        }
    }

    @Test
    fun embeddedSarabunAndKanitFonts_coverAllRequiredCalendarHolidayAndUiCharacters() {
        val allThaiTexts = buildList {
            // ข้อความไทยทั้งหมดจาก ThaiText
            Month.entries.forEach {
                add(ThaiText.thaiMonthFull(it))
                add(ThaiText.thaiMonthShort(it))
            }
            ZodiacAnimal.entries.forEach { add(ThaiText.thaiZodiacYear(it)) }
            DayOfWeek.entries.forEach {
                add(ThaiText.thaiWeekdayFull(it))
                add(ThaiText.thaiWeekdayHeader(it))
            }
            BuddhistObservance.entries.forEach { add(ThaiText.buddhistObservanceName(it)) }
            ThaiFestival.entries.forEach { add(ThaiText.thaiFestivalName(it)) }
            ChineseFestival.entries.forEach { add(ThaiText.chineseFestivalName(it)) }
            add(ThaiText.toThaiDigits(1234567890))
            val sampleLunar = ThaiLunarDate(
                lunarYearBe = 2569,
                month = 8,
                isFirstMonth8OfAthikamat = true,
                isSecondMonth8 = false,
                phase = LunarPhase.WAXING,
                day = 15,
                monthLength = 30,
                isWanPhra = true,
                status = ThaiLunarDataStatus.ANNOUNCED,
                yearType = ThaiLunarYearType.ATHIKAMAT,
                yearTypeStatus = ThaiLunarDataStatus.ANNOUNCED,
            )
            add(ThaiText.thaiLunarFull(sampleLunar))
            add(ThaiText.thaiLunarFull(sampleLunar.copy(isFirstMonth8OfAthikamat = false, isSecondMonth8 = true, phase = LunarPhase.WANING)))

            // ป้ายวันหยุดทุกวันใน bundled catalog (รวมวงเล็บราชการ/ธนาคาร)
            val catalog = HolidayRepository.loadBundledCatalog()
            catalog.holidays.forEach { entry ->
                add(entry.name)
                add(HolidayLabelFormatter.format(entry))
            }

            // ข้อความ UI หน้าเดือนทั้งหมดและอักขระพิเศษที่ใช้จริง
            addAll(
                listOf(
                    "ปฏิทินไทย",
                    "วันนี้",
                    "กลับวันนี้",
                    "ย่อกลับ",
                    "ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑",
                    "น้ำเงิน",
                    "แดง",
                    "ดำ",
                    "ยางลบ",
                    "ย้อนกลับ",
                    // Story 7: ข้อความ TalkBack ของปุ่มเครื่องมือ
                    toolTalkBackLabel("ปากกาน้ำเงิน", selected = true),
                    toolTalkBackLabel("ปากกาแดง", selected = true),
                    toolTalkBackLabel("ปากกาดำ", selected = true),
                    toolTalkBackLabel("ยางลบ", selected = true),
                    "ปากกาน้ำเงิน",
                    "ปากกาแดง",
                    "ปากกาดำ",
                    "เดือนก่อนหน้า",
                    "เดือนถัดไป",
                    "วันพระ",
                    "วันหยุด",
                    "ัำฐณฎฏฑฒฌฤ.()‹›…0123456789",
                ),
            )
        }

        val uniqueThaiCodePoints = allThaiTexts
            .flatMap { text -> text.codePoints().toArray().toList() }
            .filterNot { Character.isWhitespace(it) }
            .toSortedSet()

        val sarabunFiles = listOf(
            "sarabun_regular.ttf",
            "sarabun_medium.ttf",
            "sarabun_semibold.ttf",
            "sarabun_bold.ttf",
            "sarabun_extrabold.ttf",
            "sarabun_extrabold_italic.ttf",
        )
        for (fileName in sarabunFiles) {
            val font = Font.createFont(Font.TRUETYPE_FONT, embeddedFontFile(fileName))
            val missing = uniqueThaiCodePoints.filter { cp -> !font.canDisplay(cp) }
            assertTrue(
                "$fileName missing glyphs: ${missing.joinToString("") { String(Character.toChars(it)) }}",
                missing.isEmpty(),
            )
        }

        // ฟอนต์ Kanit สำหรับธีมใหม่ (ชื่อเดือน ปี พ.ศ. ปุ่มเดือนข้างเคียง ชื่อวัน เลขวันที่ ปุ่ม ?)
        val kanitRequiredTexts = buildList {
            Month.entries.forEach {
                add(ThaiText.thaiMonthFull(it))
                add(ThaiText.thaiMonthShort(it))
            }
            DayOfWeek.entries.forEach { add(ThaiText.thaiWeekdayFull(it)) }
            // ตัวเลข PIN และรหัสกู้คืน (Kanit Bold ทั้ง 2 รุ่น)
            add("0123456789?‹›… ")
        }
        val kanitCodePoints = kanitRequiredTexts
            .flatMap { text -> text.codePoints().toArray().toList() }
            .filterNot { Character.isWhitespace(it) }
            .toSortedSet()
        for (fileName in listOf("kanit_semibold.ttf", "kanit_bold.ttf")) {
            val font = Font.createFont(Font.TRUETYPE_FONT, embeddedFontFile(fileName))
            val missing = kanitCodePoints.filter { cp -> !font.canDisplay(cp) }
            assertTrue(
                "$fileName missing glyphs: ${missing.joinToString("") { String(Character.toChars(it)) }}",
                missing.isEmpty(),
            )
        }
    }
}

/**
 * ไฟล์ฟอนต์ใน `src/main/res/font/` (ทุกรุ่น) หรือ `src/public/res/font/`;
 * เทสต์ของรุ่นอื่นส่ง source set ของรุ่นนั้นเพิ่มใน [extraRoots] (เช่น `"src/<รุ่น>"`)
 */
internal fun embeddedFontFile(name: String, extraRoots: List<String> = emptyList()): File {
    val roots = listOf("src/main", "src/public") + extraRoots
    val candidates = roots.flatMap { root -> listOf(File("$root/res/font/$name"), File("app/$root/res/font/$name")) }
    return candidates.firstOrNull { it.isFile }
        ?: error("Font file not found: $name (cwd=${File(".").absolutePath})")
}

/** อักษรจีนทุกตัว (code point) ที่ `:calendar` สร้างได้ ใช้ตรวจ glyph ของฟอนต์จีนทุกชุด */
internal fun calendarChineseCodePoints(): Set<Int> {
    val allChineseTexts = buildList {
        add(" ·")
        ZodiacAnimal.entries.forEach { add(ThaiText.chineseZodiacYear(it)) }
        SolarTerm.entries.forEach { add(it.chineseName) }
        Month.entries.forEach { add(ThaiText.chineseSolarMonth(it)) }
        DayOfWeek.entries.forEach { add(ThaiText.chineseWeekday(it)) }
        (1..30).forEach { add(ThaiText.chineseDay(it)) }
        for (month in 1..12) {
            for (leap in listOf(false, true)) {
                add(
                    ThaiText.chineseMonth(
                        ChineseLunarDate(
                            month = month,
                            isLeapMonth = leap,
                            day = 1,
                            monthLength = 30,
                            solarTerm = null,
                        ),
                    ),
                )
            }
        }
        val engine = CalendarEngine()
        var date = LocalDate.of(2025, 1, 1)
        val end = LocalDate.of(2030, 12, 31)
        while (!date.isAfter(end)) {
            val info = engine.dayInfo(date)
            add(ThaiText.chineseZodiacYear(info.yearZodiac))
            info.chineseLunar?.let { cn ->
                add(ThaiText.chineseFull(cn))
                cn.solarTerm?.let { add(it.chineseName) }
            }
            date = date.plusDays(1)
        }
    }

    return allChineseTexts
        .flatMap { text -> text.codePoints().toArray().toList() }
        .toSortedSet()
}
