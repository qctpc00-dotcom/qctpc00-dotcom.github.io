package com.thaicalendar.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

class ObservancesAndTextTest {

    private val engine = CalendarEngine()

    @Test
    fun buddhistObservancesHandleNormalAndAthikamatYears() {
        // 2569 (2026) is Athikamat: month 3 & month 6 full moons are NOT Makha/Visakha,
        // and first month 8 WAXING 15 & WANING 1 are NOT Asalha/Khao Phansa
        assertTrue(engine.dayInfo(LocalDate.of(2026, 2, 2)).buddhistObservances.isEmpty())
        assertTrue(engine.dayInfo(LocalDate.of(2026, 5, 1)).buddhistObservances.isEmpty())
        assertEquals(
            listOf(BuddhistObservance.MAKHA_BUCHA),
            engine.dayInfo(LocalDate.of(2026, 3, 3)).buddhistObservances,
        )
        assertEquals(
            listOf(BuddhistObservance.VISAKHA_BUCHA),
            engine.dayInfo(LocalDate.of(2026, 5, 31)).buddhistObservances,
        )
        // First month 8 full moon (2026-06-29) and waning 1 (2026-06-30) are NOT Asalha / Khao Phansa
        assertTrue(engine.dayInfo(LocalDate.of(2026, 6, 29)).buddhistObservances.isEmpty())
        assertTrue(engine.dayInfo(LocalDate.of(2026, 6, 30)).buddhistObservances.isEmpty())
        // Second month 8 full moon (2026-07-29) IS Asalha Bucha
        assertEquals(
            listOf(BuddhistObservance.ASALHA_BUCHA),
            engine.dayInfo(LocalDate.of(2026, 7, 29)).buddhistObservances,
        )
        // Khao Phansa = day after Asalha Bucha (แรม 1 ค่ำ เดือน 8 หลัง)
        assertEquals(
            listOf(BuddhistObservance.KHAO_PHANSA),
            engine.dayInfo(LocalDate.of(2026, 7, 30)).buddhistObservances,
        )
        // Ok Phansa = ขึ้น 15 ค่ำ เดือน 11 (2026-10-26)
        assertEquals(
            listOf(BuddhistObservance.OK_PHANSA),
            engine.dayInfo(LocalDate.of(2026, 10, 26)).buddhistObservances,
        )

        // 2570 (2027) is Normal
        assertEquals(
            listOf(BuddhistObservance.MAKHA_BUCHA),
            engine.dayInfo(LocalDate.of(2027, 2, 21)).buddhistObservances,
        )
        assertEquals(
            listOf(BuddhistObservance.VISAKHA_BUCHA),
            engine.dayInfo(LocalDate.of(2027, 5, 20)).buddhistObservances,
        )
        assertEquals(
            listOf(BuddhistObservance.ASALHA_BUCHA),
            engine.dayInfo(LocalDate.of(2027, 7, 18)).buddhistObservances,
        )
        assertEquals(
            listOf(BuddhistObservance.KHAO_PHANSA),
            engine.dayInfo(LocalDate.of(2027, 7, 19)).buddhistObservances,
        )
        assertEquals(
            listOf(BuddhistObservance.OK_PHANSA),
            engine.dayInfo(LocalDate.of(2027, 10, 15)).buddhistObservances,
        )
    }

    @Test
    fun unknownYearTypeTail2573DoesNotGuessMakhaOrVisakha() {
        var d = LocalDate.of(2029, 12, 6)
        val end = LocalDate.of(2030, 5, 31)
        while (!d.isAfter(end)) {
            val info = engine.dayInfo(d)
            assertTrue(
                "Should not emit Buddhist observance on $d when 2573 year type is unknown",
                info.buddhistObservances.isEmpty(),
            )
            d = d.plusDays(1)
        }
    }

    @Test
    fun loyKrathongIsSeparateFromChineseFestivals() {
        val info = engine.dayInfo(LocalDate.of(2026, 11, 24))
        val thai = requireNotNull(info.thaiLunar)
        assertEquals(12, thai.month)
        assertEquals(LunarPhase.WAXING, thai.phase)
        assertEquals(15, thai.day)
        assertTrue(thai.isWanPhra)
        assertEquals(listOf(ThaiFestival.LOY_KRATHONG), info.thaiFestivals)
        assertTrue(info.chineseFestivals.isEmpty())
        assertEquals("ลอยกระทง", ThaiText.thaiFestivalName(ThaiFestival.LOY_KRATHONG))

        // Negative checks: day before (ขึ้น 14 เดือน 12), แรม 15 เดือน 12, and ขึ้น 15 เดือน 11
        assertTrue(engine.dayInfo(LocalDate.of(2026, 11, 23)).thaiFestivals.isEmpty())
        assertTrue(engine.dayInfo(LocalDate.of(2026, 12, 9)).thaiFestivals.isEmpty())
        assertTrue(engine.dayInfo(LocalDate.of(2026, 10, 26)).thaiFestivals.isEmpty())
    }

    @Test
    fun allNineChineseFestivalsFireCorrectly() {
        // 2025 (year with 29-day 12th month before CNY on 2025-01-29: eve is 2025-01-28, day 29)
        assertEquals(
            listOf(ChineseFestival.CHINESE_NEW_YEAR_EVE),
            engine.dayInfo(LocalDate.of(2025, 1, 28)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.CHINESE_NEW_YEAR),
            engine.dayInfo(LocalDate.of(2025, 1, 29)).chineseFestivals,
        )
        // 2023 (year with 30-day 12th month before CNY on 2023-01-22: eve is 2023-01-21, day 30)
        assertEquals(
            listOf(ChineseFestival.CHINESE_NEW_YEAR_EVE),
            engine.dayInfo(LocalDate.of(2023, 1, 21)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.CHINESE_NEW_YEAR),
            engine.dayInfo(LocalDate.of(2023, 1, 22)).chineseFestivals,
        )

        // 2025 remaining festivals
        assertEquals(
            listOf(ChineseFestival.QINGMING),
            engine.dayInfo(LocalDate.of(2025, 4, 4)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.DRAGON_BOAT),
            engine.dayInfo(LocalDate.of(2025, 5, 31)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.GHOST_FESTIVAL),
            engine.dayInfo(LocalDate.of(2025, 9, 6)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.MID_AUTUMN),
            engine.dayInfo(LocalDate.of(2025, 10, 6)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.VEGETARIAN_START),
            engine.dayInfo(LocalDate.of(2025, 10, 21)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.VEGETARIAN_END),
            engine.dayInfo(LocalDate.of(2025, 10, 29)).chineseFestivals,
        )
        assertEquals(
            listOf(ChineseFestival.DONGZHI),
            engine.dayInfo(LocalDate.of(2025, 12, 21)).chineseFestivals,
        )
    }

    @Test
    fun leapMonthsNeverEmitMonthNumberBasedChineseFestivalsAcross1992To2100() {
        val monthBasedFestivals = setOf(
            ChineseFestival.CHINESE_NEW_YEAR_EVE,
            ChineseFestival.CHINESE_NEW_YEAR,
            ChineseFestival.DRAGON_BOAT,
            ChineseFestival.GHOST_FESTIVAL,
            ChineseFestival.MID_AUTUMN,
            ChineseFestival.VEGETARIAN_START,
            ChineseFestival.VEGETARIAN_END,
        )

        var leapDays = 0
        var d = LocalDate.of(1992, 1, 1)
        val end = LocalDate.of(2100, 12, 31)
        while (!d.isAfter(end)) {
            val info = engine.dayInfo(d)
            val chinese = requireNotNull(info.chineseLunar)
            if (chinese.isLeapMonth) {
                leapDays++
                val bad = info.chineseFestivals.filter { it in monthBasedFestivals }
                assertTrue("Leap month date $d unexpectedly emitted $bad", bad.isEmpty())
            }
            d = d.plusDays(1)
        }
        assertTrue("Expected >1000 leap days across 1992-2100, got $leapDays", leapDays > 1000)

        // Solar-term festival (Qingming) MUST still fire when it falls inside a leap month (2023-04-05 is 閏二月)
        val leapQingming = engine.dayInfo(LocalDate.of(2023, 4, 5))
        val cnLeapQm = requireNotNull(leapQingming.chineseLunar)
        assertTrue(cnLeapQm.isLeapMonth)
        assertEquals(SolarTerm.QINGMING, cnLeapQm.solarTerm)
        assertEquals(listOf(ChineseFestival.QINGMING), leapQingming.chineseFestivals)
    }

    @Test
    fun thaiAndChineseTextFormattingMatchesDesignSpec() {
        assertEquals("๒๕๖๙", ThaiText.toThaiDigits(2569))

        // WAXING: 2026-12-10: ขึ้น ๑ ค่ำ เดือน ๑ (from DESIGN.md / build-mockups.py)
        val dec10 = requireNotNull(engine.dayInfo(LocalDate.of(2026, 12, 10)).thaiLunar)
        assertEquals("ขึ้น ๑ ค่ำ", ThaiText.thaiLunarShort(dec10))
        assertEquals("ขึ้น ๑ ค่ำ เดือน ๑", ThaiText.thaiLunarFull(dec10))

        // WANING: 2027-01-01: แรม ๘ ค่ำ เดือน ๑
        val jan1 = requireNotNull(engine.dayInfo(LocalDate.of(2027, 1, 1)).thaiLunar)
        assertEquals("แรม ๘ ค่ำ", ThaiText.thaiLunarShort(jan1))
        assertEquals("แรม ๘ ค่ำ เดือน ๑", ThaiText.thaiLunarFull(jan1))

        // Athikamat month 8 first & second vs Normal year month 8
        val first8 = requireNotNull(engine.dayInfo(LocalDate.of(2026, 6, 29)).thaiLunar)
        assertTrue(first8.isFirstMonth8OfAthikamat)
        assertEquals("ขึ้น ๑๕ ค่ำ เดือน ๘ แรก", ThaiText.thaiLunarFull(first8))

        val second8 = requireNotNull(engine.dayInfo(LocalDate.of(2026, 7, 29)).thaiLunar)
        assertFalse(second8.isFirstMonth8OfAthikamat)
        assertEquals("ขึ้น ๑๕ ค่ำ", ThaiText.thaiLunarShort(second8))
        assertEquals("ขึ้น ๑๕ ค่ำ เดือน ๘ หลัง", ThaiText.thaiLunarFull(second8))

        val normalMonth8 = requireNotNull(engine.dayInfo(LocalDate.of(2027, 7, 18)).thaiLunar)
        assertFalse(normalMonth8.isFirstMonth8OfAthikamat)
        assertFalse(normalMonth8.isSecondMonth8)
        assertEquals("ขึ้น ๑๕ ค่ำ เดือน ๘", ThaiText.thaiLunarFull(normalMonth8))

        // Year zodiac changes on Jan 1 (all 12 animals verified, plus Int.MIN_VALUE safe modulo)
        val dec31_2569 = engine.dayInfo(LocalDate.of(2026, 12, 31))
        assertEquals(ZodiacAnimal.HORSE, dec31_2569.yearZodiac)
        assertEquals("ปีมะเมีย", ThaiText.thaiZodiacYear(dec31_2569.yearZodiac))
        assertEquals("馬年", ThaiText.chineseZodiacYear(dec31_2569.yearZodiac))

        val jan1_2570 = engine.dayInfo(LocalDate.of(2027, 1, 1))
        assertEquals(ZodiacAnimal.GOAT, jan1_2570.yearZodiac)
        assertEquals("ปีมะแม", ThaiText.thaiZodiacYear(jan1_2570.yearZodiac))
        assertEquals("羊年", ThaiText.chineseZodiacYear(jan1_2570.yearZodiac))

        val expectedZodiacs = listOf(
            2020 to ZodiacAnimal.RAT,
            2021 to ZodiacAnimal.OX,
            2022 to ZodiacAnimal.TIGER,
            2023 to ZodiacAnimal.RABBIT,
            2024 to ZodiacAnimal.DRAGON,
            2025 to ZodiacAnimal.SNAKE,
            2026 to ZodiacAnimal.HORSE,
            2027 to ZodiacAnimal.GOAT,
            2028 to ZodiacAnimal.MONKEY,
            2029 to ZodiacAnimal.ROOSTER,
            2030 to ZodiacAnimal.DOG,
            2031 to ZodiacAnimal.PIG,
        )
        for ((year, animal) in expectedZodiacs) {
            assertEquals("Zodiac for $year", animal, ZodiacAnimal.forGregorianYear(year))
        }
        // Int.MIN_VALUE (-2147483648): (-2147483648 - 4) mod 12 = 0 -> RAT
        assertEquals(ZodiacAnimal.RAT, ZodiacAnimal.forGregorianYear(Int.MIN_VALUE))

        // Chinese solar month labels (1..12) and Thai full/short months
        assertEquals(
            listOf("一月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "十一月", "十二月"),
            Month.entries.map { ThaiText.chineseSolarMonth(it) },
        )
        assertEquals("มกราคม", ThaiText.thaiMonthFull(Month.JANUARY))
        assertEquals("ธันวาคม", ThaiText.thaiMonthFull(Month.DECEMBER))
        assertEquals("ม.ค.", ThaiText.thaiMonthShort(Month.JANUARY))
        assertEquals("ธ.ค.", ThaiText.thaiMonthShort(Month.DECEMBER))

        // Weekday formatters (including Thursday header abbreviation)
        assertEquals("พฤหัสบดี", ThaiText.thaiWeekdayFull(DayOfWeek.THURSDAY))
        assertEquals("พฤหัส", ThaiText.thaiWeekdayHeader(DayOfWeek.THURSDAY))
        assertEquals("อาทิตย์", ThaiText.thaiWeekdayHeader(DayOfWeek.SUNDAY))
        assertEquals(
            listOf("一", "二", "三", "四", "五", "六", "日"),
            DayOfWeek.entries.map { ThaiText.chineseWeekday(it) },
        )

        // All Buddhist observance & Chinese festival names
        assertEquals("วันมาฆบูชา", ThaiText.buddhistObservanceName(BuddhistObservance.MAKHA_BUCHA))
        assertEquals("วันวิสาขบูชา", ThaiText.buddhistObservanceName(BuddhistObservance.VISAKHA_BUCHA))
        assertEquals("วันอาสาฬหบูชา", ThaiText.buddhistObservanceName(BuddhistObservance.ASALHA_BUCHA))
        assertEquals("วันเข้าพรรษา", ThaiText.buddhistObservanceName(BuddhistObservance.KHAO_PHANSA))
        assertEquals("วันออกพรรษา", ThaiText.buddhistObservanceName(BuddhistObservance.OK_PHANSA))

        assertEquals("ไหว้ตรุษจีน", ThaiText.chineseFestivalName(ChineseFestival.CHINESE_NEW_YEAR_EVE))
        assertEquals("ตรุษจีน", ThaiText.chineseFestivalName(ChineseFestival.CHINESE_NEW_YEAR))
        assertEquals("เช็งเม้ง", ThaiText.chineseFestivalName(ChineseFestival.QINGMING))
        assertEquals("ไหว้บ๊ะจ่าง", ThaiText.chineseFestivalName(ChineseFestival.DRAGON_BOAT))
        assertEquals("สารทจีน", ThaiText.chineseFestivalName(ChineseFestival.GHOST_FESTIVAL))
        assertEquals("ไหว้พระจันทร์", ThaiText.chineseFestivalName(ChineseFestival.MID_AUTUMN))
        assertEquals("เริ่มกินเจ", ThaiText.chineseFestivalName(ChineseFestival.VEGETARIAN_START))
        assertEquals("วันสุดท้ายกินเจ", ThaiText.chineseFestivalName(ChineseFestival.VEGETARIAN_END))
        assertEquals("ตังโจ่ย", ThaiText.chineseFestivalName(ChineseFestival.DONGZHI))

        // Out-of-range dates have empty observance/festival lists
        val outBefore = engine.dayInfo(LocalDate.of(1991, 12, 6))
        assertTrue(outBefore.buddhistObservances.isEmpty())
        assertTrue(outBefore.thaiFestivals.isEmpty())
        assertTrue(outBefore.chineseFestivals.isEmpty())

        val outAfter = engine.dayInfo(LocalDate.of(2101, 1, 1))
        assertTrue(outAfter.buddhistObservances.isEmpty())
        assertTrue(outAfter.thaiFestivals.isEmpty())
        assertTrue(outAfter.chineseFestivals.isEmpty())

        // Chinese full day label from DESIGN.md day-sheet example: 2026-12-10 = 十一月初二
        val cnDec10 = requireNotNull(engine.dayInfo(LocalDate.of(2026, 12, 10)).chineseLunar)
        assertEquals("十一月初二", ThaiText.chineseFull(cnDec10))
        assertFalse(cnDec10.isChiewItOrCapGo)
    }
}
