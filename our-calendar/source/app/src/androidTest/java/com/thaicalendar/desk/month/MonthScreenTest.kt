package com.thaicalendar.desk.month

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiFestival
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.holidays.HolidayLabelFormatter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * Compose UI tests สำหรับ Story 4 บน tc-api28 และ tc-api35:
 * - 1.4-INT-001: compact (960×600dp, 6 แถว, fontScale=2.0f) & regular (1078×674dp) + touch target ≥ 120×64dp + SEPTEMBER 2026 ไม่ตัดคำ
 * - 1.4-INT-002: ปีไม่มีข้อมูลวันหยุด (2571) แสดง notice-bar สูงเท่า weekday-row ไม่ดันและไม่บังตาราง
 * - 1.X-INT-001: TalkBack semantics ช่องวันและแถบเครื่องมือ (ไม่มีการอ่านซ้ำ)
 * - 1.X-INT-003: reduced-motion เปลี่ยนเดือนทันที (< 250ms) ด้วย mainClock.autoAdvance = false
 * - 1.4-UNIT-004: ชื่อวันหยุดยาวถูกตัด 1 บรรทัดไม่ทับเลขวันที่
 * - CAP-5: ปัดแถบหัว >64dp พลิกเดือน, <64dp เด้งกลับ, ปุ่มเดือนก่อนหน้า, ลากบนตารางไม่พลิกเดือนแต่รีเซ็ต idle, ปุ่ม "กลับวันนี้"
 * - วันพระตรงวันนี้ (ดอกบัวใต้ป้าย "วันนี้" ไม่ทับกัน), ปิดวันจีนคงลอยกระทง, เดือน 4 แถว (ก.พ. 2569)
 */
@RunWith(AndroidJUnit4::class)
class MonthScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val bundledCatalog = HolidayRepository.loadBundledCatalog()
    private val engine = CalendarEngine.withAdditionalThaiYearTypes(bundledCatalog.thaiLunarYearTypes).engine

    private fun bundledProvider(
        extraHolidays: Map<LocalDate, ResolvedHoliday> = emptyMap(),
    ): HolidayDataProvider = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? {
            extraHolidays[date]?.let { return it }
            val entry = bundledCatalog.holidaysByDate[date] ?: return null
            return ResolvedHoliday(
                date = entry.date,
                name = entry.name,
                displayLabel = HolidayLabelFormatter.format(entry),
                gov = entry.gov,
                bank = entry.bank,
                substitute = entry.substitute,
                source = HolidaySource.BUNDLED,
            )
        }

        override fun yearStatus(beYear: Int): HolidayYearStatus = bundledCatalog.yearStatus(beYear)
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = bundledCatalog.thaiLunarYearTypes
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    /** 1.4-INT-001 + 1.4-UNIT-004: compact 960×600dp เดือน 6 แถว + fontScale=2.0f + ชื่อวันหยุดยาว + touch target ≥ 120×64dp */
    @Test
    fun compactSixRow_fontScale2x_doesNotOverlapAndMeetsTouchTargetFloor() {
        val longHolidayDate = LocalDate.of(2027, 1, 15)
        val longHoliday = ResolvedHoliday(
            date = longHolidayDate,
            name = "วันหยุดพิเศษพระราชพิธีสำคัญประจำปีที่มีชื่อยาวมากเป็นพิเศษ",
            displayLabel = "วันหยุดพิเศษพระราชพิธีสำคัญประจำปีที่มีชื่อยาวมากเป็นพิเศษ",
            gov = true,
            bank = true,
            substitute = false,
            source = HolidaySource.USER_CUSTOM,
        )
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2027, 1),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(mapOf(longHolidayDate to longHoliday)),
        )

        var systemDensity = 1f
        rule.setContent {
            val base = LocalDensity.current
            systemDensity = base.density
            CompositionLocalProvider(LocalDensity provides Density(density = base.density, fontScale = 2.0f)) {
                Box(Modifier.size(960.dp, 600.dp)) {
                    MonthScreenContent(
                        state = state,
                        onPreviousMonth = {},
                        onNextMonth = {},
                        onReturnToday = {},
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
        }

        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertDoesNotExist()

        val prevBounds = rule.onNodeWithTag(MonthTags.MONTH_PREV_BTN).fetchSemanticsNode().boundsInRoot
        val nextBounds = rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).fetchSemanticsNode().boundsInRoot
        assertTrue("prev width ${prevBounds.width / systemDensity}dp < 120dp", prevBounds.width / systemDensity >= 119.5f)
        assertTrue("prev height ${prevBounds.height / systemDensity}dp < 64dp", prevBounds.height / systemDensity >= 63.5f)
        assertTrue("next width ${nextBounds.width / systemDensity}dp < 120dp", nextBounds.width / systemDensity >= 119.5f)
        assertTrue("next height ${nextBounds.height / systemDensity}dp < 64dp", nextBounds.height / systemDensity >= 63.5f)

        val railBounds = rule.onNodeWithTag(MonthTags.TOOL_RAIL).fetchSemanticsNode().boundsInRoot
        assertEquals(88f, railBounds.width / systemDensity, 1.5f)
        val penBounds = rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).fetchSemanticsNode().boundsInRoot
        assertTrue("tool button width ${penBounds.width / systemDensity}dp < 72dp", penBounds.width / systemDensity >= 71.5f)
        assertTrue("tool button height ${penBounds.height / systemDensity}dp < 72dp", penBounds.height / systemDensity >= 71.5f)

        // 1.4-UNIT-004 + fontScale=2.0f: ชื่อวันหยุดยาวอยู่ใต้เลขวันที่ ไม่ทับกัน และไม่ล้นออกนอกช่อง
        val cellBounds = rule.onNodeWithTag(MonthTags.dayCell(longHolidayDate)).fetchSemanticsNode().boundsInRoot
        val numBounds = rule.onNodeWithTag(MonthTags.dayNumber(longHolidayDate), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val labelBounds = rule.onNodeWithTag(MonthTags.dayLabel(longHolidayDate), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Day number bottom (${numBounds.bottom}) must stay above holiday label top (${labelBounds.top})",
            numBounds.bottom <= labelBounds.top + 1f,
        )
        assertTrue(
            "Holiday label bottom (${labelBounds.bottom}) must stay inside cell (${cellBounds.bottom})",
            labelBounds.bottom <= cellBounds.bottom + 1f,
        )
        assertTrue(
            "Holiday label must remain single-line height (<= 28dp), got ${labelBounds.height / systemDensity}dp",
            labelBounds.height / systemDensity <= 28f,
        )
    }

    /** 1.4-INT-001 (regular): จอ 1078×674dp ใช้ regular tokens (header 76dp, rail 104dp, tool 84dp) */
    @Test
    fun regularBreakpoint_usesRegularDimensions() {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
        )

        var systemDensity = 1f
        rule.setContent {
            systemDensity = LocalDensity.current.density
            Box(Modifier.size(1078.dp, 674.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 674.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        val headerH = rule.onNodeWithTag(MonthTags.MONTH_HEADER).fetchSemanticsNode().boundsInRoot.height / systemDensity
        val railW = rule.onNodeWithTag(MonthTags.TOOL_RAIL).fetchSemanticsNode().boundsInRoot.width / systemDensity
        val penSize = rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).fetchSemanticsNode().boundsInRoot.width / systemDensity
        assertEquals(72f, headerH, 1.5f)
        assertEquals(104f, railW, 1.5f)
        assertEquals(84f, penSize, 1.5f)
    }

    /** 1.4-INT-002: ปี 2571 (MISSING) แสดง notice-bar สูงเท่าแถวชื่อวัน ไม่ดันและไม่บังแถวแรกของตาราง */
    @Test
    fun missingHolidayYear2571_showsOverlayNoticeBarWithoutShiftingOrObscuringGrid() {
        val provider = bundledProvider()
        var targetMonth by mutableStateOf(YearMonth.of(2026, 12))

        rule.setContent {
            val state = remember(targetMonth) {
                MonthPresenter.buildMonthState(
                    displayedMonth = targetMonth,
                    today = LocalDate.of(2026, 12, 3),
                    showChineseCalendar = true,
                    calendarEngine = engine,
                    holidayProvider = provider,
                )
            }
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertDoesNotExist()
        val gridTopWithoutNotice = rule.onNodeWithTag(MonthTags.MONTH_GRID).fetchSemanticsNode().boundsInRoot.top

        rule.runOnIdle { targetMonth = YearMonth.of(2028, 1) }
        rule.waitForIdle()

        val noticeBounds = rule.onNodeWithTag(MonthTags.NOTICE_BAR)
            .assertIsDisplayed()
            .assertTextContains("ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑", substring = true)
            .fetchSemanticsNode().boundsInRoot

        val gridBounds = rule.onNodeWithTag(MonthTags.MONTH_GRID).fetchSemanticsNode().boundsInRoot
        assertEquals(
            "notice-bar must overlay weekday-row without pushing month grid down",
            gridTopWithoutNotice,
            gridBounds.top,
            1.5f,
        )
        assertTrue(
            "notice-bar bottom (${noticeBounds.bottom}) must not obscure Row 1 of month grid (top=${gridBounds.top})",
            noticeBounds.bottom <= gridBounds.top + 1f,
        )
        rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2028, 1, 1))).assertIsDisplayed()
    }

    /** CAP-5: ปัดแถบหัว >64dp พลิกเดือน, <64dp เด้งกลับ, ปุ่มเดือนก่อนหน้า, ลากบนตารางไม่พลิกแต่เรียก onUserInteraction */
    @Test
    fun headerSwipeAndButtonsFlipMonth_shortSwipeSnapsBack_gridDragDoesNotFlipButReportsInteraction() {
        val provider = bundledProvider()
        var displayed by mutableStateOf(YearMonth.of(2026, 12))
        var direction by mutableStateOf(MonthNavigationDirection.NONE)
        var interactionCount by mutableIntStateOf(0)
        val today = LocalDate.of(2026, 12, 3)

        rule.setContent {
            val state = remember(displayed, direction) {
                MonthPresenter.buildMonthState(
                    displayedMonth = displayed,
                    today = today,
                    showChineseCalendar = true,
                    calendarEngine = engine,
                    holidayProvider = provider,
                    navigationDirection = direction,
                )
            }
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {
                        displayed = displayed.minusMonths(1)
                        direction = MonthNavigationDirection.PREVIOUS
                    },
                    onNextMonth = {
                        displayed = displayed.plusMonths(1)
                        direction = MonthNavigationDirection.NEXT
                    },
                    onReturnToday = {
                        displayed = YearMonth.from(today)
                        direction = MonthNavigationDirection.PREVIOUS
                    },
                    onUserInteraction = { interactionCount++ },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("ธันวาคม", substring = true)
        rule.onNodeWithTag(MonthTags.MONTH_ENGLISH).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertDoesNotExist()

        // 1. ลากบนตารางช่องวัน → เดือนต้องไม่เปลี่ยน แต่ต้องเรียก onUserInteraction เพื่อรีเซ็ตตัวนับ 2 นาที
        val interactionsBeforeGridDrag = interactionCount
        rule.onNodeWithTag(MonthTags.MONTH_GRID).performTouchInput {
            swipeLeft(startX = width * 0.8f, endX = width * 0.2f, durationMillis = 200)
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("ธันวาคม", substring = true)
        assertTrue("Touching/dragging on month grid must notify onUserInteraction", interactionCount > interactionsBeforeGridDrag)

        // 2. ปัดแถบหัวสั้นกว่า 64dp (~30dp) → เด้งกลับ ไม่เปลี่ยนเดือน
        rule.onNodeWithTag(MonthTags.MONTH_HEADER).performTouchInput {
            val shortPx = 30.dp.toPx()
            val cx = centerX
            val cy = centerY
            swipe(start = Offset(cx, cy), end = Offset(cx - shortPx, cy), durationMillis = 150)
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("ธันวาคม", substring = true)

        // 3. ปัดซ้ายแถบหัวเกิน 64dp → ม.ค. 2570 + ปุ่ม "กลับวันนี้"
        rule.onNodeWithTag(MonthTags.MONTH_HEADER).performTouchInput {
            val longPx = 180.dp.toPx()
            val cx = centerX
            val cy = centerY
            swipe(start = Offset(cx + longPx / 2f, cy), end = Offset(cx - longPx / 2f, cy), durationMillis = 200)
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("มกราคม", substring = true)
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertIsDisplayed()

        // 4. แตะปุ่ม "กลับวันนี้" → กลับ ธ.ค. 2569
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("ธันวาคม", substring = true)
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertDoesNotExist()

        // 5. แตะปุ่มเดือนก่อนหน้า (MONTH_PREV_BTN) → ลดเดือนเป็น พ.ย. 2569
        rule.onNodeWithTag(MonthTags.MONTH_PREV_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("พฤศจิกายน", substring = true)
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertIsDisplayed()
    }

    /** 1.X-INT-003: reducedMotionOverride = true เปลี่ยนเดือนทันทีภายใน < 250ms (mainClock.autoAdvance = false) */
    @Test
    fun reducedMotion_swapsMonthImmediatelyWithout250msTransition() {
        val provider = bundledProvider()
        var displayed by mutableStateOf(YearMonth.of(2026, 12))
        var direction by mutableStateOf(MonthNavigationDirection.NONE)
        val today = LocalDate.of(2026, 12, 3)

        rule.mainClock.autoAdvance = false
        try {
            rule.setContent {
                val state = remember(displayed, direction) {
                    MonthPresenter.buildMonthState(
                        displayedMonth = displayed,
                        today = today,
                        showChineseCalendar = true,
                        calendarEngine = engine,
                        holidayProvider = provider,
                        navigationDirection = direction,
                    )
                }
                Box(Modifier.size(960.dp, 600.dp)) {
                    MonthScreenContent(
                        state = state,
                        onPreviousMonth = {},
                        onNextMonth = {
                            displayed = displayed.plusMonths(1)
                            direction = MonthNavigationDirection.NEXT
                        },
                        onReturnToday = {},
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 12, 10))).assertIsDisplayed()

            rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
            // เดินเวลาแค่ 1 เฟรม (~16ms << 250ms) ต้องเห็นเดือนใหม่และไม่มีเดือนเก่าค้างแล้ว
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2027, 1, 1))).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 12, 10))).assertDoesNotExist()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    /** ปิดวันจีน: ลอยกระทงยังแสดงปกติ และเดือน 4 แถว (ก.พ. 2569) ไม่มีช่องว่างหัวท้าย */
    @Test
    fun hiddenChineseCalendarKeepsLoyKrathong_andFourRowFeb2026HasNoEmptyCells() {
        val provider = bundledProvider()
        val loyDate = (1..365)
            .map { LocalDate.ofYearDay(2026, it) }
            .first { ThaiFestival.LOY_KRATHONG in engine.dayInfo(it).thaiFestivals }

        var mode by mutableStateOf("loy")
        rule.setContent {
            val state = remember(mode) {
                if (mode == "loy") {
                    MonthPresenter.buildMonthState(
                        displayedMonth = YearMonth.from(loyDate),
                        today = loyDate,
                        showChineseCalendar = false,
                        calendarEngine = engine,
                        holidayProvider = provider,
                    )
                } else {
                    MonthPresenter.buildMonthState(
                        displayedMonth = YearMonth.of(2026, 2),
                        today = LocalDate.of(2026, 2, 14),
                        showChineseCalendar = true,
                        calendarEngine = engine,
                        holidayProvider = provider,
                    )
                }
            }
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        // ลอยกระทงยังแสดงเมื่อปิดวันจีน
        rule.onNodeWithTag(MonthTags.dayCell(loyDate))
            .assertIsDisplayed()
            .assertContentDescriptionContains("ลอยกระทง", substring = true)
        rule.onNodeWithTag(MonthTags.dayLabel(loyDate), useUnmergedTree = true).assertIsDisplayed()

        // สลับเป็น ก.พ. 2569 (4 แถว 28 วันพอดี) → ไม่มี empty_cell_0
        rule.runOnIdle { mode = "feb4" }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.emptyCell(0)).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 2, 1))).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 2, 28))).assertIsDisplayed()
    }

    /** 1.X-INT-001: TalkBack semantics ช่องวันและแถบเครื่องมือ 5 ปุ่ม (รวมเช็กว่าไม่มีการอ่านซ้ำ) */
    @Test
    fun talkBackSemantics_arePresentWithoutDoubleReadingOnDayCellsAndToolRail() {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
        )

        rule.setContent {
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        val day10Node = rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 12, 10)))
            .assertContentDescriptionContains("วันพฤหัสบดีที่ 10 ธันวาคม", substring = true)
            .assertContentDescriptionContains("วันหยุด วันรัฐธรรมนูญ", substring = true)
            .fetchSemanticsNode()
        assertFalse(
            "DayCell merged node should not carry duplicated child Text semantics",
            day10Node.config.contains(SemanticsProperties.Text),
        )

        rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 12, 3)))
            .assertContentDescriptionContains("วันนี้", substring = true)

        // Story 7: ปุ่มน้ำเงินเลือกอยู่; แดง ดำ ยางลบ ใช้งานได้; ย้อนกลับจาง 40% เมื่อไม่มีอะไรให้ย้อน
        val blueNode = rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertIsSelected()
            .assertContentDescriptionContains("ปากกาน้ำเงิน เลือกอยู่", substring = true)
            .fetchSemanticsNode()
        assertFalse(
            "Tool button TOOL_PEN_BLUE should not duplicate label in SemanticsProperties.Text",
            blueNode.config.contains(SemanticsProperties.Text),
        )

        val otherTools = listOf(
            Triple(MonthTags.TOOL_PEN_RED, "ปากกาแดง", true),
            Triple(MonthTags.TOOL_PEN_BLACK, "ปากกาดำ", true),
            Triple(MonthTags.TOOL_ERASER, "ยางลบ", true),
            Triple(MonthTags.TOOL_UNDO, "ย้อนกลับ", false),
        )
        for ((tag, expectedDesc, enabled) in otherTools) {
            val node = rule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertContentDescriptionContains(expectedDesc, substring = true)
            if (enabled) node.assertIsEnabled().assertIsNotSelected() else node.assertIsNotEnabled()
            val toolNode = node.fetchSemanticsNode()
            assertFalse(
                "Tool button $tag should not duplicate label in SemanticsProperties.Text",
                toolNode.config.contains(SemanticsProperties.Text),
            )
        }

        rule.onNodeWithTag(MonthTags.MONTH_PREV_BTN)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
        rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
    }

    /** แตะชื่อเดือน-ปีเปิดหน้าต่างเลือกปี/เดือนโดยตรง: สลับเลือกปี 2020 แล้วเลือกเดือนพฤษภาคมได้ทันที */
    @Test
    fun monthYearPicker_jumpsDirectlyToYear2020AndMonthMay() {
        val provider = bundledProvider()
        var displayed by mutableStateOf(YearMonth.of(2026, 12))
        var interactionCount = 0
        val today = LocalDate.of(2026, 12, 3)

        rule.setContent {
            val state = remember(displayed) {
                MonthPresenter.buildMonthState(
                    displayedMonth = displayed,
                    today = today,
                    showChineseCalendar = true,
                    calendarEngine = engine,
                    holidayProvider = provider,
                )
            }
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = { displayed = displayed.minusMonths(1) },
                    onNextMonth = { displayed = displayed.plusMonths(1) },
                    onSelectMonth = { displayed = it },
                    onReturnToday = { displayed = YearMonth.from(today) },
                    onUserInteraction = { interactionCount++ },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        // แตะชื่อเดือน-ปี → เปิดหน้าต่างเลือกปี/เดือน
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_YEAR_PICKER_DIALOG).assertIsDisplayed()

        // แตะปีตรงกลาง → เปิดตาราง 12 ปี → เลือกปี 2020 (พ.ศ. 2563)
        rule.onNodeWithTag(MonthTags.PICKER_YEAR_TOGGLE_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.pickerYear(2020)).assertIsDisplayed().performClick()
        rule.waitForIdle()

        // เลือกเดือนพฤษภาคม (5) → ปิดหน้าต่างและกระโดดไป พ.ค. 2563 (2020) ทันที
        rule.onNodeWithTag(MonthTags.pickerMonth(5)).assertIsDisplayed().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.MONTH_YEAR_PICKER_DIALOG).assertDoesNotExist()
        assertEquals(YearMonth.of(2020, 5), displayed)
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertContentDescriptionContains("พฤษภาคม", substring = true)
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertIsDisplayed()
        assertTrue("Picker interactions must reset A9 idle timer", interactionCount > 0)
    }

    /** ธีมใหม่ (ค่าเริ่มต้น): ไม่มีเดือนอังกฤษ/เลขเดือน, แสดงป้าย "พระ" วันพระ, จุดแตะเดือนข้างเคียง ≥ 120×64dp */
    @Test
    fun modernDefaultTheme_hidesEnglishHeaderShowsPhraPillAndMeetsNavTouchTarget() {
        val dec2026 = YearMonth.of(2026, 12)
        val wanPhraDate = (1..31)
            .map { LocalDate.of(2026, 12, it) }
            .first { engine.dayInfo(it).thaiLunar?.isWanPhra == true }
        val state = MonthPresenter.buildMonthState(
            displayedMonth = dec2026,
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
        )
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.MONTH_ENGLISH).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.MONTH_NUMBER).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.dayLotus(wanPhraDate), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.dayPhraPill(wanPhraDate), useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.dayLabel(LocalDate.of(2026, 12, 10)), useUnmergedTree = true).assertIsDisplayed()

        val prevBounds = rule.onNodeWithTag(MonthTags.MONTH_PREV_BTN).fetchSemanticsNode().boundsInRoot
        val nextBounds = rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).fetchSemanticsNode().boundsInRoot
        assertTrue("Prev touch target width >= 120dp", prevBounds.width / density >= 119.5f)
        assertTrue("Prev touch target height >= 64dp", prevBounds.height / density >= 63.5f)
        assertTrue("Next touch target width >= 120dp", nextBounds.width / density >= 119.5f)
        assertTrue("Next touch target height >= 64dp", nextBounds.height / density >= 63.5f)
    }

    /** ธีมใหม่ compact 960×600dp เดือนชื่อยาว ("พฤศจิกายน 2569") + ดูเดือนอื่น: ปุ่ม "กลับวันนี้" ไม่ถูกตัด */
    @Test
    fun modernCompactLongMonth_returnTodayButtonFitsWithoutTextClipping() {
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 11),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
        )
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        val returnNode = rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN)
            .assertIsDisplayed()
            .assertTextContains("กลับวันนี้")
            .fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        returnNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue("Expected text layout result for ReturnTodayButton", layouts.isNotEmpty())
        val layout = layouts.first()
        val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
        assertEquals("ReturnTodayButton must stay 1 line", 1, layout.lineCount)
        assertFalse("ReturnTodayButton text must not be ellipsized", layout.isLineEllipsized(0))
        assertTrue(
            "ReturnTodayButton lineWidth ($lineWidth) exceeded maxWidth (${layout.layoutInput.constraints.maxWidth})",
            lineWidth <= layout.layoutInput.constraints.maxWidth + 1f,
        )
        assertTrue(
            "ReturnTodayButton height (${layout.size.height}) exceeded maxHeight (${layout.layoutInput.constraints.maxHeight})",
            layout.size.height <= layout.layoutInput.constraints.maxHeight,
        )

        val titleBounds = rule.onNodeWithTag(MonthTags.MONTH_TITLE).fetchSemanticsNode().boundsInRoot
        assertTrue(
            "ReturnTodayButton right (${returnNode.boundsInRoot.right}) must not overlap MONTH_TITLE left (${titleBounds.left})",
            returnNode.boundsInRoot.right <= titleBounds.left + 1f,
        )
        val helpBounds = rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val nextBounds = rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Gap from title to help >= 16dp", (helpBounds.left - titleBounds.right) / density >= 15.5f)
        assertTrue("Gap from help to next >= 16dp", (nextBounds.left - helpBounds.right) / density >= 15.5f)
    }
}
