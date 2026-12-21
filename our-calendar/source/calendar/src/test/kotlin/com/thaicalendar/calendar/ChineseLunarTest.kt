package com.thaicalendar.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class ChineseLunarTest {

    private val engine = CalendarEngine()
    private val hkoDateFormat = DateTimeFormatter.ofPattern("d-MMM-yy", Locale.ENGLISH)

    @Test
    fun hkoCsv2023To2028MatchAll2192DaysExactly() {
        var totalChecked = 0
        var leapDaysChecked = 0
        val seenLeapMonths = mutableSetOf<Pair<Int, Int>>()

        for (year in 2023..2028) {
            val rows = readCsvResource("/golden/hko-csv/nongli_calendar_$year.csv")
            for (row in rows) {
                val date = LocalDate.parse(row.getValue("Gregorian Date").trim(), hkoDateFormat)
                val expectedMonthText = row.getValue("Lunar month").trim()
                val expectedDayText = row.getValue("Lunar Date").trim()

                val chinese = requireNotNull(engine.dayInfo(date).chineseLunar) {
                    "Missing Chinese lunar for $date"
                }
                assertEquals("Chinese month text for $date", expectedMonthText, ThaiText.chineseMonth(chinese))
                assertEquals("Chinese day text for $date", expectedDayText, ThaiText.chineseDay(chinese.day))

                val expectedLeap = expectedMonthText.startsWith("閏")
                assertEquals("Leap flag for $date", expectedLeap, chinese.isLeapMonth)
                if (expectedLeap) {
                    leapDaysChecked++
                    seenLeapMonths.add(date.year to chinese.month)
                }
                totalChecked++
            }
        }

        assertEquals(2192, totalChecked)
        assertTrue("Expected leap days across 2023-2028", leapDaysChecked > 80)
        assertEquals(setOf(2023 to 2, 2025 to 6, 2028 to 5), seenLeapMonths)
    }

    @Test
    fun chineseLeapMonth25Jul2568IsRunLiuYueChuYi() {
        val chinese = requireNotNull(engine.dayInfo(LocalDate.of(2025, 7, 25)).chineseLunar)
        assertEquals(6, chinese.month)
        assertTrue(chinese.isLeapMonth)
        assertEquals(1, chinese.day)
        assertEquals("閏六月", ThaiText.chineseMonth(chinese))
        assertEquals("初一", ThaiText.chineseDay(chinese.day))
        assertEquals("閏六月初一", ThaiText.chineseFull(chinese))
        assertTrue(chinese.isChiewItOrCapGo)
    }

    @Test
    fun nearBeijingMidnight8Nov2561IsTenthMonthChuYi() {
        val chinese = requireNotNull(engine.dayInfo(LocalDate.of(2018, 11, 8)).chineseLunar)
        assertEquals(10, chinese.month)
        assertFalse(chinese.isLeapMonth)
        assertEquals(1, chinese.day)
        assertEquals("十月", ThaiText.chineseMonth(chinese))
        assertEquals("初一", ThaiText.chineseDay(chinese.day))
    }

    @Test
    fun chineseNewYearEveAndDay2570AreConsecutiveAndExact() {
        val eveInfo = engine.dayInfo(LocalDate.of(2027, 2, 5))
        val eve = requireNotNull(eveInfo.chineseLunar)
        assertEquals(12, eve.month)
        assertFalse(eve.isLeapMonth)
        assertEquals(eve.monthLength, eve.day)
        assertTrue(ChineseFestival.CHINESE_NEW_YEAR_EVE in eveInfo.chineseFestivals)

        val newYearInfo = engine.dayInfo(LocalDate.of(2027, 2, 6))
        val newYear = requireNotNull(newYearInfo.chineseLunar)
        assertEquals(1, newYear.month)
        assertFalse(newYear.isLeapMonth)
        assertEquals(1, newYear.day)
        assertEquals("正月", ThaiText.chineseMonth(newYear))
        assertEquals("初一", ThaiText.chineseDay(newYear.day))
        assertTrue(ChineseFestival.CHINESE_NEW_YEAR in newYearInfo.chineseFestivals)
    }

    @Test
    fun all24SolarTermsAppearOncePerYearFrom1992To2100() {
        var totalTerms = 0
        for (year in 1992..2100) {
            val found = mutableListOf<SolarTerm>()
            var d = LocalDate.of(year, 1, 1)
            val end = LocalDate.of(year, 12, 31)
            while (!d.isAfter(end)) {
                val chinese = requireNotNull(engine.dayInfo(d).chineseLunar)
                chinese.solarTerm?.let { found.add(it) }
                d = d.plusDays(1)
            }
            assertEquals("Expected all 24 solar terms in $year", SolarTerm.entries, found)
            totalTerms += found.size
        }
        assertEquals(109 * 24, totalTerms)
    }

    @Test
    fun supportedRangeBoundariesNeverThrow() {
        assertNull(engine.dayInfo(LocalDate.of(1991, 12, 31)).chineseLunar)
        assertNotNull(engine.dayInfo(LocalDate.of(1992, 1, 1)).chineseLunar)
        assertNotNull(engine.dayInfo(LocalDate.of(2100, 12, 31)).chineseLunar)
        assertNull(engine.dayInfo(LocalDate.of(2101, 1, 1)).chineseLunar)
    }

    @Test
    fun monthSequenceLeapSignInvariantHoldsAcrossAll1350Months() {
        val starts = ChineseCalendarData.MONTH_START_EPOCH_DAYS
        val signed = ChineseCalendarData.MONTH_SIGNED_NUMBERS
        assertEquals(starts.size - 1, signed.size)

        var prevMonth: Int? = null
        var prevWasLeap = false
        var leapMonthCount = 0

        for (i in signed.indices) {
            val length = starts[i + 1] - starts[i]
            assertTrue("Month $i length $length must be 29 or 30", length == 29 || length == 30)

            val raw = signed[i]
            val month = kotlin.math.abs(raw)
            val isLeap = raw < 0
            assertTrue("Month number out of range at $i: $month", month in 1..12)

            if (prevMonth != null) {
                val repeatsPrev = month == prevMonth
                assertEquals("Leap sign mismatch at month index $i ($prevMonth -> $raw)", repeatsPrev, isLeap)
                if (isLeap) {
                    assertFalse("Two consecutive leap months at index $i", prevWasLeap)
                    leapMonthCount++
                } else {
                    val expectedNext = (prevMonth % 12) + 1
                    assertEquals("Non-consecutive month at index $i", expectedNext, month)
                }
            }
            prevMonth = month
            prevWasLeap = isLeap
        }
        assertTrue("Expected ~40 leap months in 1992-2100, got $leapMonthCount", leapMonthCount in 38..42)
    }

    @Test
    fun all24SolarTermDatesIn2026MatchHkoReference() {
        // Source: Hong Kong Observatory T2026e.txt (UTC+8)
        val expected2026 = listOf(
            LocalDate.of(2026, 1, 5) to SolarTerm.XIAOHAN,
            LocalDate.of(2026, 1, 20) to SolarTerm.DAHAN,
            LocalDate.of(2026, 2, 4) to SolarTerm.LICHUN,
            LocalDate.of(2026, 2, 18) to SolarTerm.YUSHUI,
            LocalDate.of(2026, 3, 5) to SolarTerm.JINGZHE,
            LocalDate.of(2026, 3, 20) to SolarTerm.CHUNFEN,
            LocalDate.of(2026, 4, 5) to SolarTerm.QINGMING,
            LocalDate.of(2026, 4, 20) to SolarTerm.GUYU,
            LocalDate.of(2026, 5, 5) to SolarTerm.LIXIA,
            LocalDate.of(2026, 5, 21) to SolarTerm.XIAOMAN,
            LocalDate.of(2026, 6, 5) to SolarTerm.MANGZHONG,
            LocalDate.of(2026, 6, 21) to SolarTerm.XIAZHI,
            LocalDate.of(2026, 7, 7) to SolarTerm.XIAOSHU,
            LocalDate.of(2026, 7, 23) to SolarTerm.DASHU,
            LocalDate.of(2026, 8, 7) to SolarTerm.LIQIU,
            LocalDate.of(2026, 8, 23) to SolarTerm.CHUSHU,
            LocalDate.of(2026, 9, 7) to SolarTerm.BAILU,
            LocalDate.of(2026, 9, 23) to SolarTerm.QIUFEN,
            LocalDate.of(2026, 10, 8) to SolarTerm.HANLU,
            LocalDate.of(2026, 10, 23) to SolarTerm.SHUANGJIANG,
            LocalDate.of(2026, 11, 7) to SolarTerm.LIDONG,
            LocalDate.of(2026, 11, 22) to SolarTerm.XIAOXUE,
            LocalDate.of(2026, 12, 7) to SolarTerm.DAXUE,
            LocalDate.of(2026, 12, 22) to SolarTerm.DONGZHI,
        )
        assertEquals(24, expected2026.size)
        for ((date, expectedTerm) in expected2026) {
            val cn = requireNotNull(engine.dayInfo(date).chineseLunar)
            assertEquals("Solar term on $date", expectedTerm, cn.solarTerm)
        }
    }

    @Test
    fun closestNearMidnightEvent2057Sep28MatchesHkoAndChiewItCapGoIncludesDay15() {
        // Source: HKO T2057e.txt — new moon ~10s before midnight Beijing time -> 2057-09-28 is 9th Lunar Month day 1
        val cn2057 = requireNotNull(engine.dayInfo(LocalDate.of(2057, 9, 28)).chineseLunar)
        assertEquals(9, cn2057.month)
        assertFalse(cn2057.isLeapMonth)
        assertEquals(1, cn2057.day)
        assertTrue(cn2057.isChiewItOrCapGo)

        // Day 15 (十五) on 2027-01-22 must also set isChiewItOrCapGo = true, neighbors false
        assertFalse(requireNotNull(engine.dayInfo(LocalDate.of(2027, 1, 21)).chineseLunar).isChiewItOrCapGo)
        val day15 = requireNotNull(engine.dayInfo(LocalDate.of(2027, 1, 22)).chineseLunar)
        assertEquals(15, day15.day)
        assertTrue(day15.isChiewItOrCapGo)
        assertFalse(requireNotNull(engine.dayInfo(LocalDate.of(2027, 1, 23)).chineseLunar).isChiewItOrCapGo)
    }
}
