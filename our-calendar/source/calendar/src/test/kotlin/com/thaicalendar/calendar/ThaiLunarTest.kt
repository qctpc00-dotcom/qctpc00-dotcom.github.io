package com.thaicalendar.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ThaiLunarTest {

    private val engine = CalendarEngine()

    @Test
    fun officialBuddhistDaysGoldenMatchAllRows() {
        val rows = readCsvResource("/golden/official-buddhist-days.csv")
        assertTrue("Expected golden rows", rows.size >= 12)

        for (row in rows) {
            val date = LocalDate.parse(row.getValue("date"))
            val expectedBe = row.getValue("be_year").toInt()
            val expectedType = ThaiLunarYearType.valueOf(row.getValue("year_type"))
            val expectedObservance = BuddhistObservance.valueOf(row.getValue("observance"))
            val expectedMonth = row.getValue("lunar_month").toInt()
            val expectedSecond8 = row.getValue("is_second_month_8").toBooleanStrict()
            val expectedPhase = LunarPhase.valueOf(row.getValue("phase"))
            val expectedDay = row.getValue("lunar_day").toInt()

            val info = engine.dayInfo(date)
            assertEquals("BE year for $date", expectedBe, info.buddhistEraYear)
            val thai = requireNotNull(info.thaiLunar) { "Missing Thai lunar for $date" }
            assertEquals("Year type for $date", expectedType, thai.yearType)
            assertEquals("Lunar month for $date", expectedMonth, thai.month)
            assertEquals("Second month 8 for $date", expectedSecond8, thai.isSecondMonth8)
            assertEquals("Phase for $date", expectedPhase, thai.phase)
            assertEquals("Lunar day for $date", expectedDay, thai.day)
            assertTrue("Wan Phra for $date", thai.isWanPhra)
            assertEquals("Status for $date", ThaiLunarDataStatus.ANNOUNCED, thai.status)
            assertTrue(
                "Expected $expectedObservance on $date, got ${info.buddhistObservances}",
                expectedObservance in info.buddhistObservances,
            )
        }
    }

    @Test
    fun lannaCmu2568And2569NewMoonsMatchAll24Occurrences() {
        val rows = readCsvResource("/golden/lanna-cmu-new-moons-2568-2569.csv")
        assertEquals(24, rows.size)

        for (row in rows) {
            val date = LocalDate.parse(row.getValue("date"))
            val expectedCentralMonth = row.getValue("central_month").toInt()
            val expectedSecond8 = row.getValue("is_second_month_8").toBooleanStrict()

            val thai = requireNotNull(engine.dayInfo(date).thaiLunar) { "Missing Thai lunar for $date" }
            assertEquals("Month on $date", expectedCentralMonth, thai.month)
            assertEquals("Second month 8 on $date", expectedSecond8, thai.isSecondMonth8)
            assertEquals("Phase on $date", LunarPhase.WAXING, thai.phase)
            assertEquals("Day on $date", 1, thai.day)
            assertFalse("New moon (ขึ้น 1 ค่ำ) is not Wan Phra on $date", thai.isWanPhra)

            // Day before every ขึ้น 1 ค่ำ must be the last waning day (แรม 14 or 15) and Wan Phra.
            val prev = requireNotNull(engine.dayInfo(date.minusDays(1)).thaiLunar)
            assertEquals("Previous day phase before $date", LunarPhase.WANING, prev.phase)
            assertEquals("Previous day is last day of month before $date", prev.monthLength - 15, prev.day)
            assertTrue("Previous day is Wan Phra before $date", prev.isWanPhra)
        }
    }

    @Test
    fun announcedYears2535To2570AreContiguousWithExactLengthsAndWanPhra() {
        val table = ThaiYearTypeTable.default()
        val announcedEntries = table.entries.filter { it.status == ThaiLunarDataStatus.ANNOUNCED }
        assertEquals(36, announcedEntries.size)
        assertEquals(2535, announcedEntries.first().beYear)
        assertEquals(2570, announcedEntries.last().beYear)

        var cursor = ThaiYearTypeTable.EPOCH_START_DATE
        val seenDates = mutableSetOf<LocalDate>()

        for (entry in announcedEntries) {
            var daysInYear = 0
            var wanPhraInYear = 0
            val expectedMonths = if (entry.type == ThaiLunarYearType.ATHIKAMAT) 13 else 12
            val seenMonths = mutableListOf<Pair<Int, Boolean>>()

            for (offset in 0 until entry.type.totalDays) {
                val date = cursor.plusDays(offset.toLong())
                assertTrue("Duplicate date $date", seenDates.add(date))
                val thai = requireNotNull(engine.dayInfo(date).thaiLunar) { "Missing Thai lunar at $date" }
                assertEquals("Lunar year BE at $date", entry.beYear, thai.lunarYearBe)
                assertEquals("Year type at $date", entry.type, thai.yearType)
                assertEquals("Status at $date", ThaiLunarDataStatus.ANNOUNCED, thai.status)
                if (thai.phase == LunarPhase.WAXING && thai.day == 1) {
                    seenMonths.add(thai.month to thai.isSecondMonth8)
                }
                if (thai.isWanPhra) {
                    wanPhraInYear++
                }
                daysInYear++
            }

            assertEquals("Day count for BE ${entry.beYear}", entry.type.totalDays, daysInYear)
            assertEquals("Month count for BE ${entry.beYear}", expectedMonths, seenMonths.size)
            assertEquals("Wan Phra count (4 per month) for BE ${entry.beYear}", expectedMonths * 4, wanPhraInYear)
            cursor = cursor.plusDays(entry.type.totalDays.toLong())
        }

        // End of lunar year 2570 is 28 Nov 2570 (2027-11-28), so cursor is 2027-11-29.
        assertEquals(LocalDate.of(2027, 11, 29), cursor)
    }

    @Test
    fun supportedRangeAndStatusTransitionsMatchSpec() {
        // Before range: 6 Dec 2534 (1991-12-06)
        assertNull(engine.dayInfo(LocalDate.of(1991, 12, 6)).thaiLunar)

        // First supported day: 7 Dec 2534 (1991-12-07) = ขึ้น 1 ค่ำ เดือน 1 ปี 2535
        val first = requireNotNull(engine.dayInfo(LocalDate.of(1991, 12, 7)).thaiLunar)
        assertEquals(2535, first.lunarYearBe)
        assertEquals(1, first.month)
        assertEquals(LunarPhase.WAXING, first.phase)
        assertEquals(1, first.day)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, first.status)

        // First 6 months of 2571 (2027-11-29..2028-05-23) do not depend on 2571's year type ->
        // lunar date status = ANNOUNCED, while yearTypeStatus = PROJECTED (2571 year type is projected)
        val jan1_2571 = requireNotNull(engine.dayInfo(LocalDate.of(2028, 1, 1)).thaiLunar)
        assertEquals(2571, jan1_2571.lunarYearBe)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, jan1_2571.status)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jan1_2571.yearTypeStatus)

        val endM6_2571 = requireNotNull(engine.dayInfo(LocalDate.of(2028, 5, 23)).thaiLunar)
        assertEquals(6, endM6_2571.month)
        assertEquals(LunarPhase.WANING, endM6_2571.phase)
        assertEquals(15, endM6_2571.day)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, endM6_2571.status)
        assertEquals(ThaiLunarDataStatus.PROJECTED, endM6_2571.yearTypeStatus)

        // Month 7 of 2571 starts 2028-05-24 -> PROJECTED
        val startM7_2571 = requireNotNull(engine.dayInfo(LocalDate.of(2028, 5, 24)).thaiLunar)
        assertEquals(7, startM7_2571.month)
        assertEquals(ThaiLunarDataStatus.PROJECTED, startM7_2571.status)
        assertEquals(ThaiLunarDataStatus.PROJECTED, startM7_2571.yearTypeStatus)

        val jul1_2571 = requireNotNull(engine.dayInfo(LocalDate.of(2028, 7, 1)).thaiLunar)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jul1_2571.status)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jul1_2571.yearTypeStatus)

        // Last supported day: 31 May 2573 (2030-05-31) = end of month 6 of 2573 (unknown year type)
        val last = requireNotNull(engine.dayInfo(LocalDate.of(2030, 5, 31)).thaiLunar)
        assertEquals(2573, last.lunarYearBe)
        assertEquals(6, last.month)
        assertEquals(LunarPhase.WANING, last.phase)
        assertEquals(15, last.day)
        assertTrue(last.isWanPhra)
        assertEquals(ThaiLunarDataStatus.PROJECTED, last.status)
        assertNull(last.yearType)
        assertNull(last.yearTypeStatus)

        // First unsupported day after range: 1 Jun 2573 (2030-06-01)
        assertNull(engine.dayInfo(LocalDate.of(2030, 6, 1)).thaiLunar)
    }

    @Test
    fun mergingNonContiguousYearTypesRejectsGapAndKeepsExistingData() {
        val result = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(ThaiYearTypeEntry(2574, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED)),
        )
        assertFalse(result.mergeResult.isFullyAccepted)
        assertTrue(result.mergeResult.acceptedYears.isEmpty())
        assertEquals(listOf(2574), result.mergeResult.rejectedYears)
        // Existing behavior preserved
        assertNotNull(result.engine.dayInfo(LocalDate.of(2030, 5, 31)).thaiLunar)
        assertNull(result.engine.dayInfo(LocalDate.of(2030, 6, 1)).thaiLunar)
    }

    @Test
    fun mergingContiguousYearTypesExtendsRangeAndUpgradesProjectedStatus() {
        val result = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(
                ThaiYearTypeEntry(2571, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED),
                ThaiYearTypeEntry(2572, ThaiLunarYearType.ATHIKAMAT, ThaiLunarDataStatus.ANNOUNCED),
                ThaiYearTypeEntry(2573, ThaiLunarYearType.ATHIKAWAN, ThaiLunarDataStatus.ANNOUNCED),
            ),
        )
        assertTrue(result.mergeResult.isFullyAccepted)
        assertEquals(listOf(2571, 2572, 2573), result.mergeResult.acceptedYears)
        assertTrue(result.mergeResult.rejectedYears.isEmpty())

        // 2571 Jul 1 is now ANNOUNCED
        val jul1_2571 = requireNotNull(result.engine.dayInfo(LocalDate.of(2028, 7, 1)).thaiLunar)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, jul1_2571.status)

        // 2030-06-01 (month 7 of 2573) is now available and ANNOUNCED
        val jun1_2573 = requireNotNull(result.engine.dayInfo(LocalDate.of(2030, 6, 1)).thaiLunar)
        assertEquals(2573, jun1_2573.lunarYearBe)
        assertEquals(7, jun1_2573.month)
        assertEquals(LunarPhase.WAXING, jun1_2573.phase)
        assertEquals(1, jun1_2573.day)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, jun1_2573.status)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, jun1_2573.yearTypeStatus)

        // 2574 6-month tail after all-ANNOUNCED 2535..2573 is ANNOUNCED with null yearType
        val tail2574 = requireNotNull(result.engine.dayInfo(LocalDate.of(2031, 1, 1)).thaiLunar)
        assertEquals(2574, tail2574.lunarYearBe)
        assertEquals(ThaiLunarDataStatus.ANNOUNCED, tail2574.status)
        assertNull(tail2574.yearType)
        assertNull(tail2574.yearTypeStatus)
    }

    @Test
    fun projectedYearTaintsSubsequentAnnouncedYearStatus() {
        val result = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(ThaiYearTypeEntry(2572, ThaiLunarYearType.ATHIKAMAT, ThaiLunarDataStatus.ANNOUNCED)),
        )
        assertTrue(result.mergeResult.isFullyAccepted)

        // Because 2571 is still PROJECTED, 2572's start date is projected -> both halves remain PROJECTED
        val jan1_2572 = requireNotNull(result.engine.dayInfo(LocalDate.of(2029, 1, 1)).thaiLunar)
        assertEquals(2572, jan1_2572.lunarYearBe)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jan1_2572.status)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jan1_2572.yearTypeStatus)

        val jul1_2572 = requireNotNull(result.engine.dayInfo(LocalDate.of(2029, 7, 1)).thaiLunar)
        assertEquals(2572, jul1_2572.lunarYearBe)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jul1_2572.status)
        assertEquals(ThaiLunarDataStatus.PROJECTED, jul1_2572.yearTypeStatus)
    }

    @Test
    fun mergingEdgeCasesEnforceContiguityUniquenessAndAnnouncedImmutability() {
        // Empty merge is a no-op with equal table
        val empty = ThaiYearTypeTable.default().merge(emptyList())
        assertTrue(empty.isFullyAccepted)
        assertTrue(empty.acceptedYears.isEmpty())
        assertEquals(ThaiYearTypeTable.default(), empty.table)

        // Pre-epoch year (< 2535) is rejected
        val preEpoch = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(ThaiYearTypeEntry(2534, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED)),
        )
        assertFalse(preEpoch.mergeResult.isFullyAccepted)
        assertEquals(listOf(2534), preEpoch.mergeResult.rejectedYears)
        assertTrue(preEpoch.mergeResult.acceptedYears.isEmpty())

        // Duplicate beYear in a single batch is rejected completely (not in acceptedYears)
        val duplicate = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(
                ThaiYearTypeEntry(2573, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED),
                ThaiYearTypeEntry(2573, ThaiLunarYearType.ATHIKAWAN, ThaiLunarDataStatus.ANNOUNCED),
            ),
        )
        assertFalse(duplicate.mergeResult.isFullyAccepted)
        assertTrue(duplicate.mergeResult.acceptedYears.isEmpty())
        assertEquals(listOf(2573), duplicate.mergeResult.rejectedYears)
        assertNull(duplicate.engine.dayInfo(LocalDate.of(2030, 6, 1)).thaiLunar)

        // Unsorted contiguous batch [2574, 2573] is sorted and fully accepted
        val unsorted = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(
                ThaiYearTypeEntry(2574, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
                ThaiYearTypeEntry(2573, ThaiLunarYearType.ATHIKAWAN, ThaiLunarDataStatus.PROJECTED),
            ),
        )
        assertTrue(unsorted.mergeResult.isFullyAccepted)
        assertEquals(listOf(2573, 2574), unsorted.mergeResult.acceptedYears)
        assertNotNull(unsorted.engine.dayInfo(LocalDate.of(2031, 7, 1)).thaiLunar)

        // Downgrading or mutating an already ANNOUNCED year is rejected
        val downgrade = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(
                ThaiYearTypeEntry(2570, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
                ThaiYearTypeEntry(2569, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED),
            ),
        )
        assertFalse(downgrade.mergeResult.isFullyAccepted)
        assertTrue(downgrade.mergeResult.acceptedYears.isEmpty())
        assertEquals(listOf(2569, 2570), downgrade.mergeResult.rejectedYears)
        assertEquals(ThaiYearTypeTable.default(), downgrade.mergeResult.table)
    }

    @Test
    fun athikawanYear2568Has30DayMonth7AndExpectedBuddhistObservances() {
        val month7End = requireNotNull(engine.dayInfo(LocalDate.of(2025, 6, 25)).thaiLunar)
        assertEquals(7, month7End.month)
        assertEquals(30, month7End.monthLength)
        assertEquals(LunarPhase.WANING, month7End.phase)
        assertEquals(15, month7End.day)
        assertTrue(month7End.isWanPhra)

        assertEquals(listOf(BuddhistObservance.MAKHA_BUCHA), engine.dayInfo(LocalDate.of(2025, 2, 12)).buddhistObservances)
        assertEquals(listOf(BuddhistObservance.VISAKHA_BUCHA), engine.dayInfo(LocalDate.of(2025, 5, 11)).buddhistObservances)
        assertEquals(listOf(BuddhistObservance.ASALHA_BUCHA), engine.dayInfo(LocalDate.of(2025, 7, 10)).buddhistObservances)
        assertEquals(listOf(BuddhistObservance.KHAO_PHANSA), engine.dayInfo(LocalDate.of(2025, 7, 11)).buddhistObservances)
        assertEquals(listOf(BuddhistObservance.OK_PHANSA), engine.dayInfo(LocalDate.of(2025, 10, 7)).buddhistObservances)
    }

    @Test
    fun mergingPartiallyContiguousYearTypesAcceptsContiguousAndRejectsGap() {
        val result = CalendarEngine.withAdditionalThaiYearTypes(
            listOf(
                ThaiYearTypeEntry(2573, ThaiLunarYearType.ATHIKAWAN, ThaiLunarDataStatus.PROJECTED),
                ThaiYearTypeEntry(2575, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
            ),
        )
        assertFalse(result.mergeResult.isFullyAccepted)
        assertEquals(listOf(2573), result.mergeResult.acceptedYears)
        assertEquals(listOf(2575), result.mergeResult.rejectedYears)
        assertNotNull(result.engine.dayInfo(LocalDate.of(2030, 6, 1)).thaiLunar)
    }
}
