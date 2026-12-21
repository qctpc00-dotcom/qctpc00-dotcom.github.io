package com.thaicalendar.desk.month

import com.thaicalendar.calendar.BuddhistObservance
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ChineseFestival
import com.thaicalendar.calendar.ThaiFestival
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.holidays.HolidayCatalog
import com.thaicalendar.holidays.HolidayEntry
import com.thaicalendar.holidays.HolidayLabelFormatter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearCoverage
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.RemoteFetchResponse
import com.thaicalendar.holidays.ResolvedHoliday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * 1.4-UNIT-001: ทดสอบการแมปข้อมูลหน้าเดือน 4/5/6 แถว, วันหยุดฝ่ายเดียว จ.–ศ. vs ส.–อา.,
 * วันพระทับฤดูลักษณ์, ชิวอิด/จับโหงว, ปิดวันจีนแต่คงลอยกระทง, notice-bar เฉพาะปี MISSING, และ TalkBack
 */
class MonthPresenterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun bundledProvider(): HolidayDataProvider {
        val repo = HolidayRepository(
            storageDir = tempFolder.newFolder("holidays-${System.nanoTime()}").toPath(),
            fetcher = { _, _ -> RemoteFetchResponse.Offline("test offline") },
        )
        return HolidayRepositoryDataProvider(repo)
    }

    private fun engineWithBundled(): CalendarEngine {
        val bundled = HolidayRepository.loadBundledCatalog()
        return CalendarEngine.withAdditionalThaiYearTypes(bundled.thaiLunarYearTypes).engine
    }

    @Test
    fun december2026_fiveRowCurrentMonth_matchesSpecAndDesign() {
        val provider = bundledProvider()
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engineWithBundled(),
            holidayProvider = provider,
        )

        assertTrue(state.isCurrentMonth)
        assertEquals("ธันวาคม 2569", state.thaiMonthYearTitle)
        assertEquals("ปีมะเมีย", state.thaiZodiac)
        assertEquals("馬年", state.chineseZodiac)
        assertEquals("十二月", state.chineseSolarMonth)
        assertEquals("12", state.monthNumberText)
        assertEquals("DECEMBER 2026", state.englishMonthYear)
        assertEquals("พ.ย.", state.prevMonthShort)
        assertEquals("ม.ค.", state.nextMonthShort)
        assertEquals(5, state.rowCount)
        assertEquals(35, state.cells.size)
        assertNull("ปี 2569 เป็น COMPLETE ต้องไม่มี notice-bar", state.noticeBarText)

        // แถวหัววันเริ่มวันอาทิตย์
        assertEquals(7, state.weekdays.size)
        assertTrue(state.weekdays[0].isSunday)
        assertEquals("SUN", state.weekdays[0].englishShort)
        assertEquals("อาทิตย์", state.weekdays[0].thaiShort)
        assertEquals("日", state.weekdays[0].chineseChar)

        val day3 = state.dayCell(LocalDate.of(2026, 12, 3))
        assertTrue(day3.isToday)
        assertEquals(DayNumberTone.WEEKDAY_NAVY, day3.numberTone)
        assertTrue(day3.talkBackDescription.contains("วันนี้"))

        val day10 = state.dayCell(LocalDate.of(2026, 12, 10))
        assertFalse(day10.isToday)
        assertEquals("วันรัฐธรรมนูญ", day10.bottomLabelText)
        assertTrue(day10.bottomLabelIsHoliday)
        assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, day10.numberTone)
        assertTrue(day10.lunarIsRed)
        assertTrue(day10.talkBackDescription.contains("วันพฤหัสบดีที่ 10 ธันวาคม"))
        assertTrue(day10.talkBackDescription.contains("วันหยุด วันรัฐธรรมนูญ"))

        // วันเสาร์ที่ไม่ใช่วันหยุด (12 ธ.ค. 2569) = สีฟ้า
        val day12 = state.dayCell(LocalDate.of(2026, 12, 12))
        assertEquals(DayNumberTone.SATURDAY_BLUE, day12.numberTone)

        // วันอาทิตย์ (6 ธ.ค. 2569) = สีแดง
        val day6 = state.dayCell(LocalDate.of(2026, 12, 6))
        assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, day6.numberTone)
        assertTrue(day6.lunarIsRed)
    }

    @Test
    fun january2027_sixRowNonCurrentMonth_partialYearHasNoNoticeBar() {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2027, 1),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engineWithBundled(),
            holidayProvider = bundledProvider(),
        )

        assertFalse(state.isCurrentMonth)
        assertEquals(6, state.rowCount)
        assertEquals(42, state.cells.size)
        assertEquals("มกราคม 2570", state.thaiMonthYearTitle)
        assertEquals("ปีมะแม", state.thaiZodiac)
        assertEquals("羊年", state.chineseZodiac)
        assertEquals("1", state.monthNumberText)
        assertEquals("JANUARY 2027", state.englishMonthYear)
        // มติผู้ใช้ 2026-12-04: ปี PARTIAL (2570) ไม่แสดง notice-bar บนหน้าเดือน
        assertNull(state.noticeBarText)
    }

    @Test
    fun february2026_fourRowMonth_hasNoEmptyCells() {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 2),
            today = LocalDate.of(2026, 2, 14),
            showChineseCalendar = true,
            calendarEngine = engineWithBundled(),
            holidayProvider = bundledProvider(),
        )

        assertEquals(4, state.rowCount)
        assertEquals(28, state.cells.size)
        assertTrue(state.cells.all { it is MonthCellUiModel.Day })
        assertEquals(LocalDate.of(2026, 2, 1), (state.cells.first() as MonthCellUiModel.Day).date)
        assertEquals(LocalDate.of(2026, 2, 28), (state.cells.last() as MonthCellUiModel.Day).date)
    }

    @Test
    fun oneSidedHolidays_weekdayShowsScopeParenthetical_weekendDoesNot() {
        val provider = bundledProvider()
        val engine = engineWithBundled()

        val mayState = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 5),
            today = LocalDate.of(2026, 5, 1),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        // 2026-05-01 ศุกร์ หยุดธนาคารอย่างเดียว
        val laborDay = mayState.dayCell(LocalDate.of(2026, 5, 1))
        assertEquals("วันแรงงานแห่งชาติ", laborDay.bottomLabelText)
        assertTrue(laborDay.bottomLabelIsHoliday)
        assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, laborDay.numberTone)

        // 2026-05-13 พุธ หยุดราชการอย่างเดียว
        val ploughingDay = mayState.dayCell(LocalDate.of(2026, 5, 13))
        assertEquals("วันพืชมงคล", ploughingDay.bottomLabelText)
        assertTrue(ploughingDay.bottomLabelIsHoliday)
        assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, ploughingDay.numberTone)

        val decState = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        // 2026-12-05 เสาร์ หยุดราชการอย่างเดียว แต่เป็น ส.–อา. → ไม่มีวงเล็บ
        val fathersDay = decState.dayCell(LocalDate.of(2026, 12, 5))
        assertEquals("วันพ่อแห่งชาติ", fathersDay.bottomLabelText)
        assertFalse(fathersDay.bottomLabelText!!.contains("("))
        assertTrue(fathersDay.bottomLabelIsHoliday)
        assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, fathersDay.numberTone)
    }

    @Test
    fun wanPhraOverridesSolarTerm_whileNonWanPhraShowsSolarTerm() {
        val engine = engineWithBundled()
        val provider = bundledProvider()

        // หาวันที่เป็นทั้งวันพระและมีฤดูลักษณ์จีนจริงในช่วง 2024–2030
        var collidingDate: LocalDate? = null
        var nonWanPhraSolarTermDate: LocalDate? = null
        var cursor = LocalDate.of(2024, 1, 1)
        val end = LocalDate.of(2030, 12, 31)
        while (!cursor.isAfter(end) && (collidingDate == null || nonWanPhraSolarTermDate == null)) {
            val info = engine.dayInfo(cursor)
            val wp = info.thaiLunar?.isWanPhra == true
            val term = info.chineseLunar?.solarTerm
            if (wp && term != null && collidingDate == null) collidingDate = cursor
            if (!wp && term != null && nonWanPhraSolarTermDate == null) nonWanPhraSolarTermDate = cursor
            cursor = cursor.plusDays(1)
        }
        assertNotNull("Expected a Wan Phra + solar term collision in 2024..2030", collidingDate)
        assertNotNull("Expected a non-Wan-Phra solar term date", nonWanPhraSolarTermDate)

        val collisionState = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(collidingDate!!),
            today = collidingDate,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        val collisionCell = collisionState.dayCell(collidingDate)
        assertTrue(collisionCell.isWanPhra)
        assertNull("วันพระต้องแสดงดอกบัวอย่างเดียว ซ่อนฤดูลักษณ์", collisionCell.solarTermChinese)
        assertTrue(collisionCell.lunarIsBold)

        val termState = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(nonWanPhraSolarTermDate!!),
            today = nonWanPhraSolarTermDate,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        val termCell = termState.dayCell(nonWanPhraSolarTermDate)
        assertFalse(termCell.isWanPhra)
        assertEquals(engine.dayInfo(nonWanPhraSolarTermDate).chineseLunar?.solarTerm?.chineseName, termCell.solarTermChinese)
    }

    @Test
    fun chiewItCapGo_andHideChineseCalendar_keepsLoyKrathongAndHidesChinese() {
        val engine = engineWithBundled()
        val provider = bundledProvider()

        // หาวันลอยกระทงใน พ.ศ. 2569 (2026)
        val loyKrathongDate = (1..365)
            .map { LocalDate.ofYearDay(2026, it) }
            .first { ThaiFestival.LOY_KRATHONG in engine.dayInfo(it).thaiFestivals }

        // หาวันตรุษจีนใน พ.ศ. 2570 (2027) ที่ไม่ใช่วันหยุดราชการ
        val cnyDate = (1..365)
            .map { LocalDate.ofYearDay(2027, it) }
            .first { ChineseFestival.CHINESE_NEW_YEAR in engine.dayInfo(it).chineseFestivals }

        // เปิดวันจีน: ชิวอิด/จับโหงวอยู่ในกรอบแดง, ตรุษจีนแสดงสีดำ
        val cnyShown = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(cnyDate),
            today = cnyDate,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        val cnyCellShown = cnyShown.dayCell(cnyDate)
        assertEquals("初一", cnyCellShown.chineseDayText)
        assertTrue(cnyCellShown.isChineseDayBoxed)
        assertEquals("ตรุษจีน", cnyCellShown.bottomLabelText)
        assertFalse(cnyCellShown.bottomLabelIsHoliday)

        // ปิดวันจีน: ซ่อนอักษรจีนทุกจุดและซ่อนตรุษจีน
        val cnyHidden = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(cnyDate),
            today = cnyDate,
            showChineseCalendar = false,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        assertNull(cnyHidden.chineseSolarMonth)
        assertNull(cnyHidden.chineseZodiac)
        assertTrue(cnyHidden.weekdays.all { it.chineseChar == null })
        val cnyCellHidden = cnyHidden.dayCell(cnyDate)
        assertNull(cnyCellHidden.chineseDayText)
        assertFalse(cnyCellHidden.isChineseDayBoxed)
        assertNull(cnyCellHidden.solarTermChinese)
        assertNull(cnyCellHidden.bottomLabelText)

        // ปิดวันจีน: ลอยกระทงยังต้องแสดงสีดำ (bottomLabelIsHoliday = false)
        val loyHidden = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(loyKrathongDate),
            today = loyKrathongDate,
            showChineseCalendar = false,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        val loyCell = loyHidden.dayCell(loyKrathongDate)
        assertEquals("ลอยกระทง", loyCell.bottomLabelText)
        assertFalse(loyCell.bottomLabelIsHoliday)
        assertNull(loyCell.chineseDayText)
    }

    @Test
    fun publicHolidayOverridesChineseFestivalOnSameDay() {
        val engine = engineWithBundled()
        val cnyDate = (1..365)
            .map { LocalDate.ofYearDay(2027, it) }
            .first { ChineseFestival.CHINESE_NEW_YEAR in engine.dayInfo(it).chineseFestivals }

        val customHoliday = ResolvedHoliday(
            date = cnyDate,
            name = "วันหยุดพิเศษตรุษจีน",
            displayLabel = HolidayLabelFormatter.format(cnyDate, "วันหยุดพิเศษตรุษจีน", gov = true, bank = true),
            gov = true,
            bank = true,
            substitute = false,
            source = HolidaySource.USER_CUSTOM,
        )
        val fakeProvider = object : HolidayDataProvider {
            override fun holidayOn(date: LocalDate): ResolvedHoliday? = if (date == cnyDate) customHoliday else null
            override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
            override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
            override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
        }

        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(cnyDate),
            today = cnyDate,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = fakeProvider,
        )
        val cell = state.dayCell(cnyDate)
        assertEquals("วันหยุดพิเศษตรุษจีน", cell.bottomLabelText)
        assertTrue(cell.bottomLabelIsHoliday)
        assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, cell.numberTone)
    }

    @Test
    fun missingHolidayYear2571_showsThaiDigitNoticeBarAndKeepsLunarData() {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2028, 1),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engineWithBundled(),
            holidayProvider = bundledProvider(),
        )

        assertEquals("ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑", state.noticeBarText)
        val dayCells = state.cells.filterIsInstance<MonthCellUiModel.Day>()
        assertEquals(31, dayCells.size)
        assertTrue("ข้างขึ้น-แรมต้องยังแสดงครบแม้ไม่มีข้อมูลวันหยุด", dayCells.all { it.lunarText != null })
        assertTrue("วันพระต้องยังคำนวณได้ปกติ", dayCells.any { it.isWanPhra })
    }

    @Test
    fun buddhistObservances_renderOkPhansaAndMissingYearObservancesEvenWhenChineseHidden() {
        val engine = engineWithBundled()
        val provider = bundledProvider()

        // 1. วันออกพรรษา พ.ศ. 2569 (ไม่ใช่วันหยุดราชการใน bundled JSON) → ต้องแสดง "วันออกพรรษา" สีดำ
        val okPhansa2569 = (1..365)
            .map { LocalDate.ofYearDay(2026, it) }
            .first { BuddhistObservance.OK_PHANSA in engine.dayInfo(it).buddhistObservances }
        val okState = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(okPhansa2569),
            today = okPhansa2569,
            showChineseCalendar = false,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        val okCell = okState.dayCell(okPhansa2569)
        assertEquals("วันออกพรรษา", okCell.bottomLabelText)
        assertFalse("วันออกพรรษาที่ไม่ใช่วันหยุดต้องแสดงสีดำ", okCell.bottomLabelIsHoliday)
        assertTrue(okCell.talkBackDescription.contains("วันออกพรรษา"))

        // 2. ปีที่ไม่มีข้อมูลวันหยุด (พ.ศ. 2571 / 2028) → วันสำคัญทางพุทธ (เช่น วันมาฆบูชา) ยังต้องแสดงจาก :calendar
        val makha2571 = (1..366)
            .map { LocalDate.ofYearDay(2028, it) }
            .first { BuddhistObservance.MAKHA_BUCHA in engine.dayInfo(it).buddhistObservances }
        val missingYearState = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.from(makha2571),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        assertEquals("ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑", missingYearState.noticeBarText)
        val makhaCell = missingYearState.dayCell(makha2571)
        assertEquals("วันมาฆบูชา", makhaCell.bottomLabelText)
        assertFalse(makhaCell.bottomLabelIsHoliday)
    }

    @Test
    fun capGoFifteenth_isBoxedWhenChineseShown_andHiddenWhenChineseOff() {
        val engine = engineWithBundled()
        val provider = bundledProvider()

        val capGoDate = (1..31)
            .map { LocalDate.of(2026, 12, it) }
            .first { engine.dayInfo(it).chineseLunar?.day == 15 }

        val shown = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        val capGoCell = shown.dayCell(capGoDate)
        assertEquals("十五", capGoCell.chineseDayText)
        assertTrue("วันจับโหงว (十五) ต้องอยู่ในกรอบแดง", capGoCell.isChineseDayBoxed)

        val hidden = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = false,
            calendarEngine = engine,
            holidayProvider = provider,
        )
        assertNull(hidden.dayCell(capGoDate).chineseDayText)
        assertFalse(hidden.dayCell(capGoDate).isChineseDayBoxed)
    }

    @Test
    fun reducedMotionScaleHelper_detectsZeroScaleOnly() {
        assertTrue(isReducedMotionScale(0f))
        assertFalse(isReducedMotionScale(1f))
        assertFalse(isReducedMotionScale(0.5f))
    }

    @Test
    fun multiPageDayCell_appendsPageCountToTalkBackOnlyWhenTwoOrMoreNonEmptyPages() {
        val engine = engineWithBundled()
        val provider = bundledProvider()
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val p0 = com.thaicalendar.ink.InkStroke(
            id = "s-p0",
            date = d10.toString(),
            page = 0,
            tool = com.thaicalendar.ink.InkTool.STYLUS.code,
            color = 0xFF000000.toInt(),
            widthU = 120,
            points = listOf(com.thaicalendar.ink.StrokePoint(100, 100, 500, 0)),
            deviceId = "dev-1",
            createdAt = 1000L,
        )
        val p2 = p0.copy(id = "s-p2", page = 2)
        val single = p0.copy(id = "s-d11", date = d11.toString(), page = 0)

        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = d10,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
            strokes = listOf(p0, p2, single),
        )
        val cell10 = state.dayCell(d10)
        val cell11 = state.dayCell(d11)
        assertEquals(2, cell10.pageCount)
        assertTrue(cell10.talkBackDescription.contains("2 แผ่น"))
        assertEquals(1, cell11.pageCount)
        assertFalse(cell11.talkBackDescription.contains("แผ่น"))
    }

    private fun MonthUiState.dayCell(date: LocalDate): MonthCellUiModel.Day =
        cells.filterIsInstance<MonthCellUiModel.Day>().first { it.date == date }
}
