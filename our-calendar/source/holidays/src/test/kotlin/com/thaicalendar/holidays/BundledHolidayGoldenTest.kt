package com.thaicalendar.holidays

import com.thaicalendar.calendar.BuddhistObservance
import com.thaicalendar.calendar.CalendarEngine
import java.nio.file.Files
import java.nio.file.Paths
import java.time.LocalDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledHolidayGoldenTest {

    private val catalog = HolidayRepository.loadBundledCatalog()

    @Test
    fun bundledCatalogSchemaAndYearStatusesMatchSpec() {
        assertEquals(1, catalog.schemaVersion)
        assertTrue(catalog.dataVersion > 0L)
        assertEquals(HolidayYearStatus.COMPLETE, catalog.yearStatus(2569))
        assertEquals(HolidayYearStatus.PARTIAL, catalog.yearStatus(2570))
        assertEquals(HolidayYearStatus.MISSING, catalog.yearStatus(2571))
        assertNotNull(catalog.yearCoverage(2570).note)
    }

    @Test
    fun year2569ContainsAll24GovAndBankHolidaysIncludingDec16() {
        val holidays2026 = catalog.holidays.filter { it.date.year == 2026 }
        assertEquals(24, holidays2026.size)

        // Expected (date, gov, bank, substitute) for all 24 nationwide holidays of BE 2569 (2026)
        val expected = listOf(
            Quad(LocalDate.of(2026, 1, 1), true, true, false),
            Quad(LocalDate.of(2026, 1, 2), true, true, false),
            Quad(LocalDate.of(2026, 3, 3), true, true, false),
            Quad(LocalDate.of(2026, 4, 6), true, true, false),
            Quad(LocalDate.of(2026, 4, 13), true, true, false),
            Quad(LocalDate.of(2026, 4, 14), true, true, false),
            Quad(LocalDate.of(2026, 4, 15), true, true, false),
            Quad(LocalDate.of(2026, 5, 1), false, true, false),
            Quad(LocalDate.of(2026, 5, 4), true, true, false),
            Quad(LocalDate.of(2026, 5, 13), true, false, false),
            Quad(LocalDate.of(2026, 5, 31), true, false, false),
            Quad(LocalDate.of(2026, 6, 1), true, true, true),
            Quad(LocalDate.of(2026, 6, 3), true, true, false),
            Quad(LocalDate.of(2026, 7, 28), true, true, false),
            Quad(LocalDate.of(2026, 7, 29), true, true, false),
            Quad(LocalDate.of(2026, 7, 30), true, false, false),
            Quad(LocalDate.of(2026, 8, 12), true, true, false),
            Quad(LocalDate.of(2026, 10, 13), true, true, false),
            Quad(LocalDate.of(2026, 10, 23), true, true, false),
            Quad(LocalDate.of(2026, 12, 5), true, false, false),
            Quad(LocalDate.of(2026, 12, 7), true, true, true),
            Quad(LocalDate.of(2026, 12, 10), true, true, false),
            Quad(LocalDate.of(2026, 12, 16), true, true, false),
            Quad(LocalDate.of(2026, 12, 31), true, true, false),
        )

        assertEquals(expected.map { it.date }, holidays2026.map { it.date })
        for (item in expected) {
            val actual = catalog.holidaysByDate[item.date]
            assertNotNull("Missing 2026 holiday ${item.date}", actual)
            assertEquals("gov mismatch on ${item.date}", item.gov, actual!!.gov)
            assertEquals("bank mismatch on ${item.date}", item.bank, actual.bank)
            assertEquals("substitute mismatch on ${item.date}", item.substitute, actual.substitute)
        }

        // Children's Day (2026-01-10) is NOT a government or bank holiday
        assertNull(catalog.holidaysByDate[LocalDate.of(2026, 1, 10)])

        // Key labels from I/O Matrix
        assertEquals("วันขึ้นปีใหม่", HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2026, 1, 1))))
        assertEquals("วันแรงงานแห่งชาติ (ธนาคาร)", HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2026, 5, 1))))
        assertEquals("วันพืชมงคล (ราชการ)", HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2026, 5, 13))))
        assertEquals("วันพ่อแห่งชาติ", HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2026, 12, 5))))
        assertTrue(catalog.holidaysByDate.getValue(LocalDate.of(2026, 12, 16)).name.contains("พระราชพิธี"))
    }

    @Test
    fun year2570MatchesBotAnnouncement37Of2569Exactly18Days() {
        val holidays2027 = catalog.holidays.filter { it.date.year == 2027 }
        assertEquals(18, holidays2027.size)

        val expected = listOf(
            Quad(LocalDate.of(2027, 1, 1), true, true, false),
            Quad(LocalDate.of(2027, 2, 22), true, true, true),
            Quad(LocalDate.of(2027, 4, 6), true, true, false),
            Quad(LocalDate.of(2027, 4, 13), true, true, false),
            Quad(LocalDate.of(2027, 4, 14), true, true, false),
            Quad(LocalDate.of(2027, 4, 15), true, true, false),
            Quad(LocalDate.of(2027, 5, 3), false, true, true),
            Quad(LocalDate.of(2027, 5, 4), true, true, false),
            Quad(LocalDate.of(2027, 5, 20), true, true, false),
            Quad(LocalDate.of(2027, 6, 3), true, true, false),
            Quad(LocalDate.of(2027, 7, 19), false, true, true),
            Quad(LocalDate.of(2027, 7, 28), true, true, false),
            Quad(LocalDate.of(2027, 8, 12), true, true, false),
            Quad(LocalDate.of(2027, 10, 13), true, true, false),
            Quad(LocalDate.of(2027, 10, 25), true, true, true),
            Quad(LocalDate.of(2027, 12, 6), true, true, true),
            Quad(LocalDate.of(2027, 12, 10), true, true, false),
            Quad(LocalDate.of(2027, 12, 31), true, true, false),
        )

        assertEquals(expected.map { it.date }, holidays2027.map { it.date })
        for (item in expected) {
            val actual = catalog.holidaysByDate[item.date]
            assertNotNull("Missing 2027 BOT holiday ${item.date}", actual)
            assertEquals("gov mismatch on ${item.date}", item.gov, actual!!.gov)
            assertEquals("bank mismatch on ${item.date}", item.bank, actual.bank)
            assertEquals("substitute mismatch on ${item.date}", item.substitute, actual.substitute)
        }

        // Key labels for 2570 from I/O Matrix
        val jan1Label = HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2027, 1, 1)))
        val may3Label = HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2027, 5, 3)))
        val jul19Label = HolidayLabelFormatter.format(catalog.holidaysByDate.getValue(LocalDate.of(2027, 7, 19)))
        assertFalse(jan1Label.contains("("))
        assertTrue(may3Label.endsWith("(ธนาคาร)"))
        assertTrue(jul19Label.endsWith("(ธนาคาร)"))
    }

    @Test
    fun buddhistHolidaysAndThaiLunarYearTypesAlignWithCalendarEngine() {
        val loadResult = CalendarEngine.withAdditionalThaiYearTypes(catalog.thaiLunarYearTypes)
        assertTrue(loadResult.mergeResult.isFullyAccepted)

        val engine = loadResult.engine
        assertTrue(BuddhistObservance.MAKHA_BUCHA in engine.dayInfo(LocalDate.of(2026, 3, 3)).buddhistObservances)
        assertTrue(BuddhistObservance.VISAKHA_BUCHA in engine.dayInfo(LocalDate.of(2026, 5, 31)).buddhistObservances)
        assertTrue(BuddhistObservance.ASALHA_BUCHA in engine.dayInfo(LocalDate.of(2026, 7, 29)).buddhistObservances)
        assertTrue(BuddhistObservance.KHAO_PHANSA in engine.dayInfo(LocalDate.of(2026, 7, 30)).buddhistObservances)
        assertTrue(BuddhistObservance.VISAKHA_BUCHA in engine.dayInfo(LocalDate.of(2027, 5, 20)).buddhistObservances)
    }

    @Test
    fun bundledJsonMatchesPublicDataRepoStagingFileByteForByte() {
        val stagedPath = Paths.get("..", "tools", "holidays", "public-data-repo", "v1", "calendar-data.json")
        if (Files.exists(stagedPath)) {
            val bundledBytes = HolidayRepository::class.java
                .getResourceAsStream(HolidayRepository.BUNDLED_RESOURCE_PATH)!!
                .use { it.readBytes() }
            val stagedBytes = Files.readAllBytes(stagedPath)
            assertArrayEquals(
                "calendar-data-bundled.json must match tools/holidays/public-data-repo/v1/calendar-data.json",
                bundledBytes,
                stagedBytes,
            )
        }
    }

    private data class Quad(
        val date: LocalDate,
        val gov: Boolean,
        val bank: Boolean,
        val substitute: Boolean,
    )
}
