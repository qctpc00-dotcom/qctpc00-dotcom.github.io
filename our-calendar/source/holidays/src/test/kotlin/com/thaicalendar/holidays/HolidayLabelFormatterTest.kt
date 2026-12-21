package com.thaicalendar.holidays

import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarYearType
import com.thaicalendar.calendar.ThaiYearTypeEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HolidayLabelFormatterTest {

    @Test
    fun bothGovAndBankOnWeekdayHasNoSuffix() {
        val label = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 1, 1), // Thursday
            name = "วันขึ้นปีใหม่",
            gov = true,
            bank = true,
        )
        assertEquals("วันขึ้นปีใหม่", label)
    }

    @Test
    fun bankOnlyOnWeekdayAppendsBankSuffix() {
        val label = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 5, 1), // Friday
            name = "วันแรงงานแห่งชาติ",
            gov = false,
            bank = true,
        )
        assertEquals("วันแรงงานแห่งชาติ (ธนาคาร)", label)
    }

    @Test
    fun govOnlyOnWeekdayAppendsGovSuffix() {
        val label = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 5, 13), // Wednesday
            name = "วันพืชมงคล",
            gov = true,
            bank = false,
        )
        assertEquals("วันพืชมงคล (ราชการ)", label)
    }

    @Test
    fun singleSectorOnSaturdayAndSundayHasNoSuffix() {
        val saturdayLabel = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 12, 5), // Saturday
            name = "วันพ่อแห่งชาติ",
            gov = true,
            bank = false,
        )
        val sundayLabel = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 5, 31), // Sunday
            name = "วันวิสาขบูชา",
            gov = true,
            bank = false,
        )
        assertEquals("วันพ่อแห่งชาติ", saturdayLabel)
        assertEquals("วันวิสาขบูชา", sundayLabel)
    }

    @Test
    fun doesNotDuplicateSuffixWhenNameAlreadyEndsWithIt() {
        val bankLabel = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 5, 1),
            name = "  วันแรงงานแห่งชาติ (ธนาคาร)  ",
            gov = false,
            bank = true,
        )
        val govLabel = HolidayLabelFormatter.format(
            date = LocalDate.of(2026, 5, 13),
            name = "วันพืชมงคล (ราชการ)",
            gov = true,
            bank = false,
        )
        assertEquals("วันแรงงานแห่งชาติ (ธนาคาร)", bankLabel)
        assertEquals("วันพืชมงคล (ราชการ)", govLabel)
    }

    @Test
    fun modelRejectsBlankNameOrBothFlagsFalse() {
        assertThrows(IllegalArgumentException::class.java) {
            HolidayEntry(
                date = LocalDate.of(2026, 1, 1),
                name = "   ",
                gov = true,
                bank = true,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HolidayEntry(
                date = LocalDate.of(2026, 1, 1),
                name = "วันขึ้นปีใหม่",
                gov = false,
                bank = false,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserHolidayOverride.Upsert(
                date = LocalDate.of(2026, 6, 15),
                name = "",
                gov = true,
                bank = true,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserHolidayOverride.Upsert(
                date = LocalDate.of(2026, 6, 15),
                name = "วันหยุดครอบครัว",
                gov = false,
                bank = false,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserHolidayOverride.Upsert(
                date = LocalDate.of(10000, 1, 1),
                name = "ปีเกินสี่หลัก",
                gov = true,
                bank = true,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserHolidayOverride.Disable(date = LocalDate.of(-1, 1, 1))
        }
    }

    @Test
    fun blankNameReturnsEmptyStringWithoutSuffix() {
        assertEquals(
            "",
            HolidayLabelFormatter.format(
                date = LocalDate.of(2026, 5, 13),
                name = "   ",
                gov = true,
                bank = false,
            ),
        )
        assertEquals(
            "",
            HolidayLabelFormatter.format(
                date = LocalDate.of(2026, 5, 1),
                name = "",
                gov = false,
                bank = true,
            ),
        )
    }

    @Test
    fun catalogInitValidatesYearKeysUniqueLunarYearsAndDefensiveCopies() {
        val entry = HolidayEntry(LocalDate.of(2026, 1, 1), "วันขึ้นปีใหม่", gov = true, bank = true)
        assertThrows(IllegalArgumentException::class.java) {
            HolidayCatalog(
                schemaVersion = 1,
                dataVersion = 1L,
                updatedAt = LocalDate.of(2026, 12, 4),
                years = mapOf(2569 to HolidayYearCoverage(2570, HolidayYearStatus.COMPLETE)),
                holidays = listOf(entry),
                thaiLunarYearTypes = emptyList(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            HolidayCatalog(
                schemaVersion = 1,
                dataVersion = 1L,
                updatedAt = LocalDate.of(2026, 12, 4),
                years = mapOf(2569 to HolidayYearCoverage(2569, HolidayYearStatus.COMPLETE)),
                holidays = listOf(entry),
                thaiLunarYearTypes = listOf(
                    ThaiYearTypeEntry(2571, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
                    ThaiYearTypeEntry(2571, ThaiLunarYearType.ATHIKAMAT, ThaiLunarDataStatus.PROJECTED),
                ),
            )
        }

        val mutableYears = mutableMapOf(2569 to HolidayYearCoverage(2569, HolidayYearStatus.COMPLETE))
        val mutableHolidays = mutableListOf(entry)
        val mutableLunar = mutableListOf(ThaiYearTypeEntry(2571, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED))
        val catalog = HolidayCatalog(
            schemaVersion = 1,
            dataVersion = 1L,
            updatedAt = LocalDate.of(2026, 12, 4),
            years = mutableYears,
            holidays = mutableHolidays,
            thaiLunarYearTypes = mutableLunar,
        )
        mutableYears.clear()
        mutableHolidays.clear()
        mutableLunar.clear()

        assertEquals(1, catalog.years.size)
        assertEquals(1, catalog.holidays.size)
        assertEquals(1, catalog.thaiLunarYearTypes.size)
    }
}
