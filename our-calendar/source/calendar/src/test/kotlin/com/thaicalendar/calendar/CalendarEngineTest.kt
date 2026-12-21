package com.thaicalendar.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

class CalendarEngineTest {

    private val engine = CalendarEngine()

    @Test
    fun matrixRow01_athikamatAsalhaBucha29Jul2569() {
        val info = engine.dayInfo(LocalDate.of(2026, 7, 29))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(LunarPhase.WAXING, thai.phase)
        assertEquals(15, thai.day)
        assertEquals(8, thai.month)
        assertTrue(thai.isSecondMonth8)
        assertTrue(thai.isWanPhra)
        assertTrue(BuddhistObservance.ASALHA_BUCHA in info.buddhistObservances)
    }

    @Test
    fun matrixRow02_makhaInAthikamatYear3Mar2569() {
        val info = engine.dayInfo(LocalDate.of(2026, 3, 3))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(LunarPhase.WAXING, thai.phase)
        assertEquals(15, thai.day)
        assertEquals(4, thai.month)
        assertFalse(thai.isSecondMonth8)
        assertTrue(BuddhistObservance.MAKHA_BUCHA in info.buddhistObservances)
    }

    @Test
    fun matrixRow03_athikawan25Jun2568() {
        val info = engine.dayInfo(LocalDate.of(2025, 6, 25))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(LunarPhase.WANING, thai.phase)
        assertEquals(15, thai.day)
        assertEquals(7, thai.month)
        assertTrue(thai.isWanPhra)
    }

    @Test
    fun matrixRow04_shortMonth7Jan2570() {
        val info = engine.dayInfo(LocalDate.of(2027, 1, 7))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(LunarPhase.WANING, thai.phase)
        assertEquals(14, thai.day)
        assertEquals(1, thai.month)
        assertTrue(thai.isWanPhra)
    }

    @Test
    fun matrixRow05_chineseLeapMonth25Jul2568() {
        val info = engine.dayInfo(LocalDate.of(2025, 7, 25))
        val cn = requireNotNull(info.chineseLunar)
        assertEquals(6, cn.month)
        assertTrue(cn.isLeapMonth)
        assertEquals(1, cn.day)
        assertEquals("閏六月初一", ThaiText.chineseFull(cn))
    }

    @Test
    fun matrixRow06_leapMonthDoesNotRepeatMonthBasedFestivals() {
        val info = engine.dayInfo(LocalDate.of(2025, 7, 25))
        assertTrue(info.chineseFestivals.isEmpty())
        val leapMid = engine.dayInfo(LocalDate.of(2025, 8, 8)) // 閏六月十五
        assertTrue(leapMid.chineseFestivals.isEmpty())
    }

    @Test
    fun matrixRow07_nearBeijingMidnight8Nov2561AcrossJvmTimeZones() {
        val original = TimeZone.getDefault()
        try {
            for (tzId in listOf("UTC", "Asia/Bangkok", "America/Los_Angeles")) {
                TimeZone.setDefault(TimeZone.getTimeZone(tzId))
                val freshEngine = CalendarEngine()
                val cn = requireNotNull(freshEngine.dayInfo(LocalDate.of(2018, 11, 8)).chineseLunar)
                assertEquals("Month under $tzId", 10, cn.month)
                assertFalse("Leap under $tzId", cn.isLeapMonth)
                assertEquals("Day under $tzId", 1, cn.day)
                assertEquals("十月初一", ThaiText.chineseFull(cn))
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun matrixRow08_chineseNewYearEveAndDay5And6Feb2570() {
        val feb5 = engine.dayInfo(LocalDate.of(2027, 2, 5))
        val cn5 = requireNotNull(feb5.chineseLunar)
        assertEquals(12, cn5.month)
        assertFalse(cn5.isLeapMonth)
        assertEquals(cn5.monthLength, cn5.day)
        assertTrue(ChineseFestival.CHINESE_NEW_YEAR_EVE in feb5.chineseFestivals)

        val feb6 = engine.dayInfo(LocalDate.of(2027, 2, 6))
        val cn6 = requireNotNull(feb6.chineseLunar)
        assertEquals(1, cn6.month)
        assertFalse(cn6.isLeapMonth)
        assertEquals(1, cn6.day)
        assertTrue(ChineseFestival.CHINESE_NEW_YEAR in feb6.chineseFestivals)
    }

    @Test
    fun matrixRow09_firstSixMonthsOfUnannouncedYear1Jan2571IsAnnounced() {
        val info = engine.dayInfo(LocalDate.of(2028, 1, 1))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, thai.status)
    }

    @Test
    fun matrixRow10_unannouncedYearSecondHalf1Jul2571IsProjected() {
        val info = engine.dayInfo(LocalDate.of(2028, 7, 1))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(ThaiLunarDataStatus.PROJECTED, thai.status)
    }

    @Test
    fun matrixRow11_loyKrathong24Nov2569() {
        val info = engine.dayInfo(LocalDate.of(2026, 11, 24))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(LunarPhase.WAXING, thai.phase)
        assertEquals(15, thai.day)
        assertEquals(12, thai.month)
        assertTrue(ThaiFestival.LOY_KRATHONG in info.thaiFestivals)
    }

    @Test
    fun matrixRow12_outsideThaiRangeReturnsNullThaiLunarButKeepsBeZodiacAndChinese() {
        val before = engine.dayInfo(LocalDate.of(1991, 12, 6))
        assertNull(before.thaiLunar)
        assertEquals(2534, before.buddhistEraYear)
        assertEquals(ZodiacAnimal.GOAT, before.yearZodiac)
        assertNull(before.chineseLunar) // 1991-12-06 is also before 1992-01-01

        val after = engine.dayInfo(LocalDate.of(2030, 6, 1))
        assertNull(after.thaiLunar)
        assertEquals(2573, after.buddhistEraYear)
        assertEquals(ZodiacAnimal.DOG, after.yearZodiac)
        assertNotNull(after.chineseLunar)
    }

    @Test
    fun matrixRow13_outsideChineseRange1Jan2644ReturnsNullChineseLunar() {
        val info = engine.dayInfo(LocalDate.of(2101, 1, 1))
        assertNull(info.chineseLunar)
        assertEquals(2644, info.buddhistEraYear)
        assertEquals(ZodiacAnimal.ROOSTER, info.yearZodiac)
    }

    @Test
    fun matrixRow14_nonContiguousYearType2574Without2573IsRejected() {
        val load = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(ThaiYearTypeEntry(2574, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED)),
        )
        assertFalse(load.mergeResult.isFullyAccepted)
        assertEquals(listOf(2574), load.mergeResult.rejectedYears)
        assertTrue(load.mergeResult.acceptedYears.isEmpty())
        assertNull(load.engine.dayInfo(LocalDate.of(2030, 6, 1)).thaiLunar)
    }

    @Test
    fun deskCalendarJan2570MatchesAll31Days() {
        val rows = readCsvResource("/golden/desk-calendar-2570-01.csv")
        assertEquals(31, rows.size)

        for (row in rows) {
            val date = LocalDate.parse(row.getValue("date"))
            val info = engine.dayInfo(date)
            assertEquals("BE year on $date", 2570, info.buddhistEraYear)
            assertEquals("Zodiac on $date", ZodiacAnimal.GOAT, info.yearZodiac)

            val thai = requireNotNull(info.thaiLunar)
            assertEquals("Thai phase on $date", LunarPhase.valueOf(row.getValue("thai_phase")), thai.phase)
            assertEquals("Thai day on $date", row.getValue("thai_day").toInt(), thai.day)
            assertEquals("Thai month on $date", row.getValue("thai_month").toInt(), thai.month)
            assertEquals("Wan Phra on $date", row.getValue("wan_phra").toBooleanStrict(), thai.isWanPhra)

            val cn = requireNotNull(info.chineseLunar)
            assertEquals("Chinese month on $date", row.getValue("chinese_month").toInt(), cn.month)
            assertEquals("Chinese day on $date", row.getValue("chinese_day").toInt(), cn.day)
            assertFalse("No leap month in Jan 2570", cn.isLeapMonth)

            val expectedTerm = row.getValue("solar_term").trim()
            if (expectedTerm.isEmpty()) {
                assertNull("No solar term on $date", cn.solarTerm)
            } else {
                assertEquals("Solar term on $date", expectedTerm, cn.solarTerm?.chineseName)
            }
        }
    }

    @Test
    fun engineOutputIsIdenticalAcrossJvmTimeZones() {
        val sampleDates = listOf(
            LocalDate.of(1991, 12, 7),
            LocalDate.of(2018, 11, 8),
            LocalDate.of(2025, 6, 25),
            LocalDate.of(2025, 7, 25),
            LocalDate.of(2026, 7, 29),
            LocalDate.of(2027, 2, 5),
            LocalDate.of(2027, 2, 6),
            LocalDate.of(2030, 5, 31),
            LocalDate.of(2057, 9, 28), // near-midnight case in 2600 BE
            LocalDate.of(2100, 12, 31),
        )
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val utcResults = CalendarEngine().let { e -> sampleDates.map { e.dayInfo(it) } }

            for (tzId in listOf("Asia/Bangkok", "America/Los_Angeles")) {
                TimeZone.setDefault(TimeZone.getTimeZone(tzId))
                val tzResults = CalendarEngine().let { e -> sampleDates.map { e.dayInfo(it) } }
                assertEquals("Results differed under $tzId", utcResults, tzResults)
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
