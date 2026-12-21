package com.thaicalendar.desk.month

import androidx.compose.ui.graphics.Color
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.ui.theme.CalendarColorPalette
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class CalendarThemeRedesignTest {

    @Test
    fun defaultTheme_isModern_andStorageKeyRoundTrips() {
        assertEquals(CalendarThemeStyle.MODERN, CalendarThemeStyle.DEFAULT)
        assertEquals(CalendarThemeStyle.MODERN, CalendarThemeStyle.fromStorageKey(null))
        assertEquals(CalendarThemeStyle.MODERN, CalendarThemeStyle.fromStorageKey(""))
        assertEquals(CalendarThemeStyle.MODERN, CalendarThemeStyle.fromStorageKey("unknown"))
        assertEquals(CalendarThemeStyle.MODERN, CalendarThemeStyle.fromStorageKey("modern"))
        assertEquals(CalendarThemeStyle.MODERN, CalendarThemeStyle.entries.first())
        // ทุกธีมของรุ่นที่ build อยู่อ่านกลับจาก storageKey ได้ตรงตัว
        for (style in CalendarThemeStyle.entries) {
            assertEquals(style, CalendarThemeStyle.fromStorageKey(style.storageKey))
        }

        val store = InMemoryAppSettingsStore()
        assertEquals(CalendarThemeStyle.MODERN, store.loadThemeStyle())
        store.saveThemeStyle(CalendarThemeStyle.MODERN)
        assertEquals(CalendarThemeStyle.MODERN, store.loadThemeStyle())
    }

    @Test
    fun designTokens_matchDesignMdModernColors() {
        assertEquals(Color(0xFF2B53C4), CalendarColorPalette.Modern.saturday)
        assertEquals(Color(0xFF172E7A), CalendarColorPalette.Modern.navy)
        // สีดอกบัวกลางอ่านจากธีมใหม่ (ไม่อ้างธีมของรุ่น)
        assertEquals(CalendarColorPalette.Modern.lotusFill, com.thaicalendar.desk.ui.theme.CalendarColors.LotusFill)

        // ขั้นต่ำตัวหนังสือธีมใหม่ ≥ 14dp ตาม DESIGN.md
        for (sizeClass in CalendarSizeClass.entries) {
            val m = CalendarMetrics.forSizeClass(sizeClass, CalendarThemeStyle.MODERN)
            assertTrue(m.lunarSize.value >= 14f)
            assertTrue(m.chineseDaySize.value >= 14f)
            assertTrue(m.solarTermSize.value >= 14f)
            assertTrue(m.holidayLabelSize.value >= 14f)
            assertTrue(m.phraPillTextSize.value >= 14f)
            assertTrue(m.todayBadgeTextSize.value >= 14f)
            assertTrue(m.weekdayChineseSize.value >= 14f)
        }
    }

    @Test
    fun writingStripTopRatio_positiveWritingSpaceAcrossEditionThemesAnd5To6Rows() {
        val density = 2f
        val cellHeights = mapOf(
            (CalendarSizeClass.COMPACT to 5) to 95f * density,
            (CalendarSizeClass.COMPACT to 6) to 78f * density,
            (CalendarSizeClass.REGULAR to 5) to 108f * density,
            (CalendarSizeClass.REGULAR to 6) to 89f * density,
        )

        for (theme in CalendarThemeStyle.entries) {
            for (sizeClass in CalendarSizeClass.entries) {
                val metrics = CalendarMetrics.forSizeClass(sizeClass, theme)
                for (rows in listOf(5, 6)) {
                    val cellH = cellHeights.getValue(sizeClass to rows)
                    val ratio = writingStripTopRatio(
                        metrics = metrics,
                        rowCount = rows,
                        hasLunar = true,
                        cellHeightPx = cellH,
                        density = density,
                        themeStyle = theme,
                    )
                    assertTrue(
                        "Expected ratio in (0.4, 0.9) for $theme/$sizeClass/$rows rows but got $ratio",
                        ratio in 0.40f..0.90f,
                    )
                    val remainingStripDp = (1f - ratio) * (cellH / density)
                    assertTrue(
                        "Writing strip height must be positive (> 12dp) for $theme/$sizeClass/$rows rows, got $remainingStripDp dp",
                        remainingStripDp > 12f,
                    )
                }
            }
        }
    }

    @Test
    fun modernGeometry_isUnchangedFromBeforeFlavorSplit() {
        // สูตรเดิม: topPad (6 แถว 2dp / อื่น 3dp) + เลข×0.88 + (max(lunar, holiday, phraPill)×1.20 + 2)
        assertEquals(0.88f, MODERN_DAY_NUMBER_LINE_HEIGHT_RATIO)
        assertEquals(1.20f, MODERN_INFO_LINE_HEIGHT_RATIO)
        for (m in listOf(CalendarMetrics.ModernCompact, CalendarMetrics.ModernRegular)) {
            val info = maxOf(m.lunarSize.value, m.holidayLabelSize.value, m.phraPillTextSize.value) * 1.20f + 2f
            val num5 = m.dayNumber4Or5Rows.value * 0.88f
            val num6 = m.dayNumber6Rows.value * 0.88f
            assertEquals(3f + num5 + info, ModernCalendarTheme.writingStripTopDp(m, 5, true), 0.001f)
            assertEquals(3f + num5, ModernCalendarTheme.writingStripTopDp(m, 5, false), 0.001f)
            assertEquals(2f + num6 + info, ModernCalendarTheme.writingStripTopDp(m, 6, true), 0.001f)
            assertEquals(2f + num6, ModernCalendarTheme.writingStripTopDp(m, 6, false), 0.001f)

            val density = 2f
            val ratio = writingStripTopRatio(m, 5, true, 400f, density, CalendarThemeStyle.MODERN)
            assertEquals((3f + num5 + info) * density / 400f, ratio, 0.0001f)
            for ((rows, pad, size) in listOf(Triple(5, 3f, m.dayNumber4Or5Rows.value), Triple(6, 2f, m.dayNumber6Rows.value))) {
                // minHeightDp เล็กเพื่อไม่ให้ถูกบีบติดขอบช่อง
                val rect = dayNumberHitRect(0f, 0f, 240f, 400f, m, rows, density, minHeightDp = 10f, themeStyle = CalendarThemeStyle.MODERN)
                assertEquals((pad + size * 0.88f / 2f) * density, (rect.top + rect.bottom) / 2f, 0.01f)
            }
        }
    }

    @Test
    fun dayNumberHitRect_meetsMinimumAndStaysInsideCellBoundsForEditionThemes() {
        val density = 2f
        val cellW = 119f * density
        val cellHeights = mapOf(5 to 95f * density, 6 to 78f * density)

        for (theme in CalendarThemeStyle.entries) {
            for (sizeClass in CalendarSizeClass.entries) {
                val metrics = CalendarMetrics.forSizeClass(sizeClass, theme)
                for (rows in listOf(5, 6)) {
                    val cellH = cellHeights.getValue(rows)
                    val rect = dayNumberHitRect(
                        cellLeftPx = 100f,
                        cellTopPx = 200f,
                        cellWidthPx = cellW,
                        cellHeightPx = cellH,
                        metrics = metrics,
                        rowCount = rows,
                        density = density,
                        themeStyle = theme,
                    )
                    assertTrue("Hit rect width >= 72dp", rect.width >= 72f * density - 0.5f)
                    assertTrue("Hit rect height >= 48dp", rect.height >= 48f * density - 0.5f)
                    assertTrue("Hit rect stays within cell left", rect.left >= 100f - 0.01f)
                    assertTrue("Hit rect stays within cell right", rect.right <= 100f + cellW + 0.01f)
                    assertTrue("Hit rect stays within cell top", rect.top >= 200f - 0.01f)
                    assertTrue("Hit rect stays within cell bottom", rect.bottom <= 200f + cellH + 0.01f)
                }
            }
        }
    }

    @Test
    fun modernCellInfoLine_replacesLunarWithHolidayAndShowsPhraPillWhenBoth() {
        val holidayOnWanPhra = sampleDayCell(
            date = LocalDate.of(2026, 12, 10),
            isWanPhra = true,
            lunarText = "ขึ้น ๒ ค่ำ",
            bottomLabelText = "วันรัฐธรรมนูญ",
            bottomLabelIsHoliday = true,
        )
        val info = resolveModernCellInfoLine(holidayOnWanPhra)
        assertTrue(info.showPhraPill)
        assertEquals("วันรัฐธรรมนูญ", info.text)
        assertTrue(info.isHolidayLabel)
        assertTrue(info.isRed)
        assertTrue(info.isBold)

        val normalWanPhra = sampleDayCell(
            date = LocalDate.of(2026, 12, 2),
            isWanPhra = true,
            lunarText = "แรม ๘ ค่ำ",
            bottomLabelText = null,
            bottomLabelIsHoliday = false,
        )
        val wanPhraInfo = resolveModernCellInfoLine(normalWanPhra)
        assertTrue(wanPhraInfo.showPhraPill)
        assertEquals("แรม ๘ ค่ำ", wanPhraInfo.text)
        assertFalse(wanPhraInfo.isHolidayLabel)
        assertTrue(wanPhraInfo.isRed)
        assertTrue(wanPhraInfo.isBold)

        val normalDay = sampleDayCell(
            date = LocalDate.of(2026, 12, 3),
            isWanPhra = false,
            lunarText = "แรม ๙ ค่ำ",
            bottomLabelText = null,
            bottomLabelIsHoliday = false,
        )
        val normalInfo = resolveModernCellInfoLine(normalDay)
        assertFalse(normalInfo.showPhraPill)
        assertEquals("แรม ๙ ค่ำ", normalInfo.text)
        assertFalse(normalInfo.isRed)
        assertFalse(normalInfo.isBold)
    }

    @Test
    fun modernCellInfoLine_chineseFestivalRevertsToLunarWhenChineseCalendarDisabled() {
        // ตรุษจีน 2026 = 17 ก.พ. 2026 (เป็นเทศกาลจีน ไม่ใช่วันหยุดราชการไทย)
        val engine = CalendarEngine()
        val emptyHolidays = object : HolidayDataProvider {
            override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
            override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
            override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
            override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
        }
        val feb2026 = YearMonth.of(2026, 2)
        val cnyDate = LocalDate.of(2026, 2, 17)

        val stateChineseOn = MonthPresenter.buildMonthState(
            displayedMonth = feb2026,
            today = cnyDate,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
        )
        val cnyCellOn = stateChineseOn.cells.filterIsInstance<MonthCellUiModel.Day>()
            .first { it.date == cnyDate }
        val infoOn = resolveModernCellInfoLine(cnyCellOn)
        assertNotNull("Expected Chinese festival label when showChineseCalendar=true", cnyCellOn.bottomLabelText)
        assertEquals(cnyCellOn.bottomLabelText, infoOn.text)
        assertFalse("Chinese festival text should be printInk, not red", infoOn.isRed)
        assertTrue(infoOn.isLabelText)

        val stateChineseOff = MonthPresenter.buildMonthState(
            displayedMonth = feb2026,
            today = cnyDate,
            showChineseCalendar = false,
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
        )
        val cnyCellOff = stateChineseOff.cells.filterIsInstance<MonthCellUiModel.Day>()
            .first { it.date == cnyDate }
        val infoOff = resolveModernCellInfoLine(cnyCellOff)
        assertNull(cnyCellOff.bottomLabelText)
        assertEquals(cnyCellOff.lunarText, infoOff.text)
        assertFalse(infoOff.isLabelText)
        // ปีนักษัตรไทยยังอยู่เมื่อปิดวันจีน
        assertTrue(stateChineseOff.thaiZodiac.isNotBlank())
        assertNull(stateChineseOff.chineseZodiac)
        assertNull(stateChineseOff.chineseSolarMonth)
    }

    @Test
    fun holidayCell_talkBackIncludesBothHolidayAndLunar() {
        val engine = CalendarEngine()
        val tempDir = Files.createTempDirectory("holiday-test-")
        try {
            val provider = HolidayRepositoryDataProvider(HolidayRepository(storageDir = tempDir))
            val state = MonthPresenter.buildMonthState(
                displayedMonth = YearMonth.of(2026, 12),
                today = LocalDate.of(2026, 12, 7),
                showChineseCalendar = true,
                calendarEngine = engine,
                holidayProvider = provider,
            )
            val dec10 = state.cells.filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == LocalDate.of(2026, 12, 10) }
            assertNotNull(dec10.lunarText)
            assertNotNull(dec10.bottomLabelText)
            assertTrue(dec10.talkBackDescription.contains(dec10.bottomLabelText!!))
            assertTrue(dec10.talkBackDescription.contains(dec10.lunarText!!))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun monthGridLayout_withCellGap_computesExactCellSizeOffsetsAndHitTest() {
        val engine = CalendarEngine()
        val emptyHolidays = object : HolidayDataProvider {
            override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
            override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
            override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
            override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
        }
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
        )
        val density = 2f
        val gapPx = 4f * density // 8px
        val widthPx = 1400f
        val heightPx = 1000f
        val layout = com.thaicalendar.desk.ink.MonthGridLayout(
            widthPx = widthPx,
            heightPx = heightPx,
            rowCount = state.rowCount,
            cells = state.cells,
            density = density,
            metrics = CalendarMetrics.ModernCompact,
            cellGapPx = gapPx,
        )

        val expectedCw = (widthPx - gapPx * 6f) / 7f
        val expectedCh = (heightPx - gapPx * (state.rowCount - 1)) / state.rowCount
        assertEquals(expectedCw, layout.cellWidthPx, 0.01f)
        assertEquals(expectedCh, layout.cellHeightPx, 0.01f)

        val placements = layout.placementsByDateIso()
        val dec1 = placements.getValue("2026-12-01") // row 0, col 2 (Tuesday)
        assertEquals(2 * (expectedCw + gapPx), dec1.leftPx, 0.01f)
        assertEquals(0f, dec1.topPx, 0.01f)

        val dec10 = placements.getValue("2026-12-10") // row 1, col 4 (Thursday)
        assertEquals(4 * (expectedCw + gapPx), dec10.leftPx, 0.01f)
        assertEquals(1 * (expectedCh + gapPx), dec10.topPx, 0.01f)

        // Hit-testing center of Dec 10 card returns Dec 10
        val hit = layout.hitTestDayCell(dec10.leftPx + expectedCw * 0.5f, dec10.topPx + expectedCh * 0.5f)
        assertEquals(LocalDate.of(2026, 12, 10), hit?.date)
    }

    private fun sampleDayCell(
        date: LocalDate,
        isWanPhra: Boolean,
        lunarText: String?,
        bottomLabelText: String?,
        bottomLabelIsHoliday: Boolean,
    ): MonthCellUiModel.Day = MonthCellUiModel.Day(
        date = date,
        dayNumberText = date.dayOfMonth.toString(),
        numberTone = if (bottomLabelIsHoliday) DayNumberTone.HOLIDAY_OR_SUNDAY_RED else DayNumberTone.WEEKDAY_NAVY,
        isToday = false,
        isWanPhra = isWanPhra,
        solarTermChinese = null,
        lunarText = lunarText,
        lunarIsBold = isWanPhra,
        lunarIsRed = isWanPhra || bottomLabelIsHoliday,
        chineseDayText = "初二",
        isChineseDayBoxed = false,
        chineseDayIsRed = bottomLabelIsHoliday,
        bottomLabelText = bottomLabelText,
        bottomLabelIsHoliday = bottomLabelIsHoliday,
        talkBackDescription = "",
    )
}
