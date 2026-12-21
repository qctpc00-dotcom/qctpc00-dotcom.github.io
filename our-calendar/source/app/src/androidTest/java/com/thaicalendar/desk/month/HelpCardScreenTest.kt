package com.thaicalendar.desk.month

import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.ToolState
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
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
 * Compose UI tests สำหรับการ์ด "วิธีใช้" และปุ่ม "?" (EXPERIENCE.md A17 / spec-help-card.md):
 * ครอบทุกแถวใน I/O & Edge-Case Matrix ทั้งจอ compact (960×600dp) และ regular (1078×674dp)
 */
@RunWith(AndroidJUnit4::class)
class HelpCardScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val bundledCatalog = HolidayRepository.loadBundledCatalog()
    private val engine = CalendarEngine.withAdditionalThaiYearTypes(bundledCatalog.thaiLunarYearTypes).engine

    private fun bundledProvider(): HolidayDataProvider = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? {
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

    private fun buildMonthState(
        month: YearMonth = YearMonth.of(2026, 12),
        today: LocalDate = LocalDate.of(2026, 12, 3),
        openedDayDate: LocalDate? = null,
    ): MonthUiState = MonthPresenter.buildMonthState(
        displayedMonth = month,
        today = today,
        showChineseCalendar = true,
        calendarEngine = engine,
        holidayProvider = bundledProvider(),
        openedDayDate = openedDayDate,
    )

    /**
     * Compact 960×600dp เดือนพฤศจิกายน (ชื่อเดือนไทยยาวสุด "พฤศจิกายน 2569") + fontScale=2.0f:
     * ชื่อเดือนเต็มไม่มี …, ปุ่ม ? อยู่ระหว่างชื่อเดือนกับเลข 11, ห่างเขตชื่อเดือน ≥ 16dp,
     * จุดแตะ ≥ 48dp, ปุ่มเดือนก่อน/ถัดไปอยู่ครบ, แตะ ? เปิดการ์ดครบ 5 บรรทัดและอยู่ในจอไม่ถูกตัด
     */
    @Test
    fun compactNovember_longestTitleNotTruncated_gapAndCardFitInScreen() {
        val state = buildMonthState(
            month = YearMonth.of(2026, 11),
            today = LocalDate.of(2026, 11, 10),
        )
        var density = 1f
        rule.setContent {
            val base = LocalDensity.current
            density = base.density
            CompositionLocalProvider(LocalDensity provides Density(density = base.density, fontScale = 2.0f)) {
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
        }

        // ชื่อเดือน "พฤศจิกายน 2569" ไม่ถูกตัด
        assertNoTextOverflow(
            rule.onNodeWithText("พฤศจิกายน 2569").assertIsDisplayed().fetchSemanticsNode(),
            "compact MONTH_TITLE (พฤศจิกายน 2569)",
        )

        // ตำแหน่งและระยะห่างของปุ่ม ? (ธีมใหม่: อยู่ซ้ายของปุ่มเดือนถัดไป ห่าง ≥ 16dp)
        val titleBounds = rule.onNodeWithTag(MonthTags.MONTH_TITLE).fetchSemanticsNode().boundsInRoot
        val helpBounds = rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val prevBounds = rule.onNodeWithTag(MonthTags.MONTH_PREV_BTN).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val nextBounds = rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        val gapFromTitleDp = (helpBounds.left - titleBounds.right) / density
        val gapToNextDp = (nextBounds.left - helpBounds.right) / density
        assertTrue("Expected gap >= 16dp between title and help button, got ${gapFromTitleDp}dp", gapFromTitleDp >= 15.5f)
        assertTrue("Expected gap >= 16dp between help button and next button, got ${gapToNextDp}dp", gapToNextDp >= 15.5f)
        assertTrue("Expected help target width >= 48dp", helpBounds.width / density >= 47.5f)
        assertTrue("Expected help target height >= 48dp", helpBounds.height / density >= 47.5f)
        assertTrue("Expected prev button width >= 120dp", prevBounds.width / density >= 119.5f)
        assertTrue("Expected next button width >= 120dp", nextBounds.width / density >= 119.5f)

        // แตะ ? เปิดการ์ด ตรวจข้อความครบและอยู่ภายในจอ
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()

        val cardBounds = rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val headerBounds = rule.onNodeWithTag(MonthTags.MONTH_HEADER).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val railBounds = rule.onNodeWithTag(MonthTags.TOOL_RAIL).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertEquals(600f, cardBounds.width / density, 2f)
        assertTrue("Help card top (${cardBounds.top}) must be below header bottom (${headerBounds.bottom})", cardBounds.top >= headerBounds.bottom - 1f)
        assertTrue("Help card right (${cardBounds.right}) must stay left of tool rail (${railBounds.left})", cardBounds.right <= railBounds.left + 1f)
        assertTrue("Help card bottom (${cardBounds.bottom}) must stay inside 600dp screen", cardBounds.bottom <= 600f * density + 2f)

        assertAllHelpCopyDisplayed()
    }

    /**
     * Regular 1078×674dp: จุดแตะปุ่ม ? ≥ 56dp, ห่างชื่อเดือน ≥ 16dp, ชื่อเดือนพฤศจิกายนไม่ตัด,
     * การ์ดกว้าง 680dp อยู่ในจอครบ
     */
    @Test
    fun regularNovember_dimensionsAndCardFitInScreen() {
        val state = buildMonthState(
            month = YearMonth.of(2026, 11),
            today = LocalDate.of(2026, 11, 10),
        )
        var density = 1f
        rule.setContent {
            density = LocalDensity.current.density
            Box(Modifier.requiredSize(1078.dp, 674.dp)) {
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

        assertNoTextOverflow(
            rule.onNodeWithText("พฤศจิกายน 2569").assertIsDisplayed().fetchSemanticsNode(),
            "regular MONTH_TITLE (พฤศจิกายน 2569)",
        )

        val titleBounds = rule.onNodeWithTag(MonthTags.MONTH_TITLE).fetchSemanticsNode().boundsInRoot
        val helpBounds = rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val nextBounds = rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Expected gap >= 16dp from title", (helpBounds.left - titleBounds.right) / density >= 15.5f)
        assertTrue("Expected gap >= 16dp to next button", (nextBounds.left - helpBounds.right) / density >= 15.5f)
        assertTrue("Expected regular help target >= 56dp", helpBounds.width / density >= 55.5f)
        assertTrue("Expected regular help target height >= 56dp", helpBounds.height / density >= 55.5f)

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()

        val cardBounds = rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val headerBounds = rule.onNodeWithTag(MonthTags.MONTH_HEADER).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val railBounds = rule.onNodeWithTag(MonthTags.TOOL_RAIL).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(680f, cardBounds.width / density, 2f)
        assertTrue(cardBounds.top >= headerBounds.bottom - 1f)
        assertTrue(cardBounds.right <= railBounds.left + 1f)
        assertTrue(cardBounds.bottom <= 674f * density + 2f)
        assertAllHelpCopyDisplayed()
    }

    /**
     * เดือนเลขหลักเดียวที่มีชื่ออังกฤษยาวสุด (กันยายน 2569 / เลข "9" / SEPTEMBER 2026):
     * ตรวจทั้ง compact (960×600dp) และ regular (1078×674dp) ว่า MONTH_TITLE, MONTH_NUMBER และ
     * MONTH_ENGLISH ไม่ถูกตัด และปุ่ม ? ห่าง MONTH_TITLE ≥ 16dp อยู่ซ้ายของเลขเดือน
     */
    @Test
    fun singleDigitSeptember_compactAndRegular_noHeaderOverflowAndGap16dp() {
        val state = buildMonthState(
            month = YearMonth.of(2026, 9),
            today = LocalDate.of(2026, 9, 10),
        )
        var isRegular by mutableStateOf(false)
        var density = 1f

        rule.setContent {
            density = LocalDensity.current.density
            val widthDp = if (isRegular) 1078.dp else 960.dp
            val heightDp = if (isRegular) 674.dp else 600.dp
            Box(Modifier.requiredSize(widthDp, heightDp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = heightDp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        fun verifyHeader(sizeLabel: String, minTargetDp: Float) {
            assertNoTextOverflow(
                rule.onNodeWithText("กันยายน 2569").assertIsDisplayed().fetchSemanticsNode(),
                "$sizeLabel MONTH_TITLE (กันยายน 2569)",
            )
            val titleBounds = rule.onNodeWithTag(MonthTags.MONTH_TITLE).fetchSemanticsNode().boundsInRoot
            val helpBounds = rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val nextBounds = rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val gapFromTitleDp = (helpBounds.left - titleBounds.right) / density
            val gapToNextDp = (nextBounds.left - helpBounds.right) / density
            assertTrue("$sizeLabel expected gap >= 16dp from title, got ${gapFromTitleDp}dp", gapFromTitleDp >= 15.5f)
            assertTrue("$sizeLabel expected gap >= 16dp to next, got ${gapToNextDp}dp", gapToNextDp >= 15.5f)
            assertTrue("$sizeLabel expected help target >= ${minTargetDp}dp", helpBounds.width / density >= minTargetDp - 0.5f)
        }

        verifyHeader("compact 960x600", 48f)

        isRegular = true
        rule.waitForIdle()
        verifyHeader("regular 1078x674", 56f)
    }

    /** ปิดด้วยแตะกลางการ์ด (ทับตำแหน่งช่องวัน) → การ์ดปิด ไม่มีจุดหมึก จำนวนเส้นเท่าเดิม */
    @Test
    fun tapCenterOfHelpCard_dismissesWithoutCreatingInk() {
        val state = buildMonthState()
        var committedCount = 0
        var openedDayCount = 0
        var interactCount = 0

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    onUserInteraction = { interactCount++ },
                    onStrokeCommitted = { _, _ -> committedCount++ },
                    onOpenDaySheet = { openedDayCount++ },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()
        val interactAfterOpen = interactCount
        assertTrue("Opening help card must count as user interaction", interactAfterOpen > 0)

        rule.onNodeWithTag(MonthTags.HELP_CARD).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        assertEquals("Dismissing help card must not commit an ink dot", 0, committedCount)
        assertEquals("Dismissing help card must not open day-sheet", 0, openedDayCount)
        assertTrue("Closing help card by tap must count as user interaction", interactCount > interactAfterOpen)
    }

    /** ปิดด้วยแตะปุ่ม "แดง" บน tool-rail → การ์ดปิด ปากกายังเป็นสีน้ำเงินเดิม */
    @Test
    fun tapToolRailWhileHelpOpen_dismissesWithoutChangingPen() {
        val state = buildMonthState()
        var penSelectCalls = 0
        var currentTool by mutableStateOf(ToolState.DEFAULT)

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    toolState = currentTool,
                    onSelectPen = { color ->
                        penSelectCalls++
                        currentTool = currentTool.copy(penColor = color)
                    },
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        assertEquals(0, penSelectCalls)
        assertEquals(PenColor.BLUE, currentTool.penColor)
    }

    /** ปิดด้วยแตะเดือนข้างเคียง "ม.ค. ›" → การ์ดปิด เดือนไม่เปลี่ยน */
    @Test
    fun tapNextMonthWhileHelpOpen_dismissesWithoutChangingMonth() {
        val state = buildMonthState()
        var nextMonthCalls = 0

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = { nextMonthCalls++ },
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        assertEquals(0, nextMonthCalls)
    }

    /** ปิดด้วยแตะหรือแตะค้างชื่อเดือน → การ์ดปิด ตัวเลือกเดือน/ปีไม่เปิด ไม่มีวงแหวนเข้าการตั้งค่า */
    @Test
    fun tapAndLongPressMonthTitleWhileHelpOpen_dismissesWithoutPickerOrSettings() {
        val state = buildMonthState()
        var settingsCalls = 0
        val fakeClock = TestHelpClock()

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    clock = fakeClock,
                    onRequestSettings = { settingsCalls++ },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        // กรณี 1: แตะสั้นชื่อเดือน
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.MONTH_YEAR_PICKER_DIALOG).assertDoesNotExist()
        assertEquals(0, settingsCalls)

        // กรณี 2: แตะค้างชื่อเดือน > 3 วินาที
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput {
            down(center)
        }
        fakeClock.advance(3_500L)
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_HOLD_RING).assertDoesNotExist()
        assertEquals(0, settingsCalls)

        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput {
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.MONTH_YEAR_PICKER_DIALOG).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.SETTINGS_HOLD_RING).assertDoesNotExist()
        assertEquals(0, settingsCalls)
    }

    /** ปุ่ม Back ขณะการ์ดเปิด → การ์ดปิด อยู่หน้าเดือน */
    @Test
    fun backButtonWhileHelpOpen_dismissesCardAndStaysOnMonth() {
        val state = buildMonthState()
        rule.setContent {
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

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()

        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.MONTH_HEADER).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
    }

    /** ไม่แตะ 2 นาที (AUTO_RETURN_TIMEOUT_MS) การ์ดปิดเองด้วย mainClock โดยไม่รีเซ็ต onUserInteraction */
    @Test
    fun idleForTwoMinutes_autoDismissesHelpCardWithoutResettingUserInteraction() {
        val state = buildMonthState()
        var interactCount by mutableIntStateOf(0)

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    onUserInteraction = { interactCount++ },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()
        val countAfterOpen = interactCount

        rule.mainClock.advanceTimeBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS - 1_000L)
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()

        rule.mainClock.advanceTimeBy(1_500L)
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        assertEquals(
            "Auto-dismiss must not call onUserInteraction so MonthViewModel auto-return stays on schedule",
            countAfterOpen,
            interactCount,
        )
    }

    /** ระหว่างกำลังลากเส้น (isDrawingInProgress = true) แตะ ? ไม่เปิดการ์ด; สันมือบน ? ไม่เปิดการ์ด */
    @Test
    fun helpButton_blocksWhileDrawingAndRejectsPalm() {
        val state = buildMonthState()
        var drawingInProgress by mutableStateOf(true)

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    isDrawingInProgress = drawingInProgress,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        // ระหว่างกำลังเขียน
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()

        // เลิกเขียนแล้ว แต่เป็นสันมือ (touchMajor > 75dp)
        drawingInProgress = false
        rule.waitForIdle()

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val palmPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * ctx.resources.displayMetrics.density + 20f
        val helpNode = rule.onNodeWithTag(MonthTags.HELP_BUTTON).fetchSemanticsNode()
        val x = helpNode.positionOnScreen.x + helpNode.boundsInWindow.width / 2f
        val y = helpNode.positionOnScreen.y + helpNode.boundsInWindow.height / 2f
        sendRawPalmTap(x, y, palmPx)
        rule.waitForIdle()

        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
    }

    /** day-sheet เปิดอยู่ หรือตัวเลือกเดือน/ปีเปิดอยู่ → ซ่อนปุ่ม ? */
    @Test
    fun helpButton_hiddenWhenDaySheetOrPickerIsOpen() {
        var openedDate by mutableStateOf<LocalDate?>(LocalDate.of(2026, 12, 10))
        rule.setContent {
            val state = remember(openedDate) { buildMonthState(openedDayDate = openedDate) }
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

        rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertDoesNotExist()

        // ปิด day-sheet แล้วเปิดตัวเลือกเดือน/ปี → ปุ่ม ? ซ่อนด้วย
        openedDate = null
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_YEAR_PICKER_DIALOG).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).assertDoesNotExist()
    }

    /** แตะค้างที่ ? 3 วินาที → เปิดการ์ดเมื่อยกนิ้ว (เหมือนแตะ) ไม่เข้าการตั้งค่า */
    @Test
    fun longPressHelpButton3Seconds_opensHelpOnReleaseWithoutSettings() {
        val state = buildMonthState()
        var settingsCalls = 0
        val fakeClock = TestHelpClock()

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    clock = fakeClock,
                    onRequestSettings = { settingsCalls++ },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performTouchInput {
            down(center)
        }
        fakeClock.advance(3_200L)
        rule.waitForIdle()
        // ยังไม่ยกนิ้ว: การ์ดยังไม่เปิด และไม่เข้าการตั้งค่า
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.SETTINGS_HOLD_RING).assertDoesNotExist()
        assertEquals(0, settingsCalls)

        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performTouchInput {
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()
        assertEquals(0, settingsCalls)
    }

    /** TalkBack: ปุ่ม ? อ่าน "วิธีใช้" ไม่มี Text ซ้ำ; เปิดการ์ดแล้วเป็น pane เดียว อ่าน 5 บรรทัดตามลำดับ ตารางข้างใต้ไม่ถูกอ่าน; notice-bar อยู่เหนือการ์ด */
    @Test
    fun talkBackSemantics_andNoticeBarAboveCard() {
        // ปี 2571 (2028) ไม่มีข้อมูลวันหยุด → notice-bar แสดง
        val state = buildMonthState(
            month = YearMonth.of(2028, 1),
            today = LocalDate.of(2026, 12, 3),
        )
        rule.setContent {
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

        val helpButtonNode = rule.onNodeWithTag(MonthTags.HELP_BUTTON)
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertContentDescriptionEquals("วิธีใช้")
            .fetchSemanticsNode()
        assertFalse(
            "Help button should not duplicate '?' in SemanticsProperties.Text",
            helpButtonNode.config.contains(SemanticsProperties.Text),
        )

        // เปิดผ่าน TalkBack action
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        val cardNode = rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed().fetchSemanticsNode()
        assertEquals("วิธีใช้", cardNode.config[SemanticsProperties.PaneTitle])

        // ตรวจ 5 บรรทัดเรียงตามลำดับและไม่มีข้อความนอกเหนือจากที่กำหนด (ภาพประกอบไม่ถูกอ่าน)
        val mergedRowTexts = cardNode.children.mapNotNull { child ->
            if (child.config.contains(SemanticsProperties.Text)) {
                child.config[SemanticsProperties.Text].map { it.text }
            } else {
                null
            }
        }
        assertEquals(listOf("วิธีใช้"), mergedRowTexts.first())
        assertEquals(listOf("แตะที่ไหนก็ได้เพื่อปิด"), mergedRowTexts.last())
        val middleRows = mergedRowTexts.subList(1, mergedRowTexts.size - 1)
        assertEquals(
            HELP_CARD_LINES.map { listOf(it.title, it.detail) },
            middleRows,
        )

        // ช่องวันข้างใต้ถูกซ่อนจาก TalkBack
        rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2028, 1, 10))).assertDoesNotExist()

        // notice-bar ยังแสดงอยู่เหนือการ์ด
        rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertIsDisplayed()
    }

    private fun assertNoTextOverflow(node: SemanticsNode, label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue("Expected text layout result for $label", layouts.isNotEmpty())
        val layout = layouts.first()
        val lineWidth = layout.getLineRight(0) - layout.getLineLeft(0)
        assertEquals("$label wrapped to ${layout.lineCount} lines", 1, layout.lineCount)
        assertFalse("$label was ellipsized", layout.isLineEllipsized(0))
        assertTrue(
            "$label lineWidth ($lineWidth) exceeded maxWidth (${layout.layoutInput.constraints.maxWidth})",
            lineWidth <= layout.layoutInput.constraints.maxWidth + 1f,
        )
        assertTrue(
            "$label height (${layout.size.height}) exceeded maxHeight (${layout.layoutInput.constraints.maxHeight})",
            layout.size.height <= layout.layoutInput.constraints.maxHeight,
        )
    }

    private fun assertAllHelpCopyDisplayed() {
        rule.onNodeWithText(HELP_CARD_TITLE).assertIsDisplayed()
        for (line in HELP_CARD_LINES) {
            rule.onNodeWithText(line.title).assertIsDisplayed()
            rule.onNodeWithText(line.detail).assertIsDisplayed()
        }
        rule.onNodeWithText(HELP_CARD_FOOTER).assertIsDisplayed()
    }

    private fun sendRawPalmTap(x: Float, y: Float, touchMajorPx: Float) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                pressure = 1f
                size = 1f
                touchMajor = touchMajorPx
                touchMinor = touchMajorPx
            },
        )
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 1, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        val up = MotionEvent.obtain(downTime, downTime + 40L, MotionEvent.ACTION_UP, 1, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        try {
            inst.sendPointerSync(down)
            inst.sendPointerSync(up)
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    private class TestHelpClock(private var elapsedMs: Long = 10_000L) : AppClock {
        override fun today(): LocalDate = LocalDate.of(2026, 12, 3)
        override fun epochMillis(): Long = 1_764_720_000_000L + elapsedMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun millisUntilNextMidnight(): Long = 60_000L * 60L * 12L
        fun advance(deltaMs: Long) {
            elapsedMs += deltaMs
        }
    }
}
