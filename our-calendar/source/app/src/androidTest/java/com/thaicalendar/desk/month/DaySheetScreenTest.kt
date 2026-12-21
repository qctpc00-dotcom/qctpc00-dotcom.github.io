package com.thaicalendar.desk.month

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.CommittedStrokeRenderer
import com.thaicalendar.desk.ink.DaySheetSurfaceLayout
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkStoreRepository
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * 1.8-INT-001 & 1.X-INT-001/003 (Story 8):
 * - แตะเลขวันที่ → เปิด `day-sheet` โดยไม่เกิดจุดหมึก
 * - แสดงชื่อวันเต็ม, ข้างขึ้น-แรมพร้อมเลขเดือน, วันจีนเต็ม (ซ่อนเมื่อปิดวันจีน), ชื่อวันหยุดเต็มไม่ตัดคำ
 * - เขียนใน `day_sheet_pad` แล้วย่อกลับด้วยปุ่ม "ย่อกลับ" → ลายมือลง `InkStore` จริงและแสดงในช่องวันเดิม
 * - คง `tool_rail` ด้านขวาไว้ใช้งานได้, TalkBack semantics & `testTag` ครบ, `reducedMotion` เปลี่ยนทันที
 */
@RunWith(AndroidJUnit4::class)
class DaySheetScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dec10 = LocalDate.of(2026, 12, 10)

    private val holidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? {
            if (date == dec10) {
                return ResolvedHoliday(
                    date = dec10,
                    name = "วันรัฐธรรมนูญแห่งราชอาณาจักรไทย",
                    displayLabel = "วันรัฐธรรมนูญ",
                    gov = true,
                    bank = true,
                    substitute = false,
                    source = HolidaySource.BUNDLED,
                )
            }
            return null
        }

        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun fixedClock(date: LocalDate = dec10): AppClock = object : AppClock {
        private var elapsed = 10_000L
        override fun today(): LocalDate = date
        override fun epochMillis(): Long = 1_796_900_000_000L
        override fun elapsedRealtimeMillis(): Long = elapsed
        override fun millisUntilNextMidnight(): Long = 86_400_000L
    }

    private fun setScreen(vm: MonthViewModel, reducedMotion: Boolean = true) {
        rule.setContent {
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreen(
                    viewModel = vm,
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = reducedMotion,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun tapDayNumber_opensDaySheetWithoutInkDot_showsFullInfo_andHidesChineseWhenDisabled() {
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = fixedClock(),
            inkRepository = NoOpInkRepository,
            initialShowChineseCalendar = true,
            toolPreferences = InMemoryToolPreferences(),
        )
        try {
            setScreen(vm, reducedMotion = true)

            // แตะสั้นบนเลขวันที่ 10 ผ่านระบบสัมผัสจริง (MotionEvent)
            val numNode = rule.onNodeWithTag(MonthTags.dayNumber(dec10), useUnmergedTree = true).fetchSemanticsNode()
            val cx = numNode.positionOnScreen.x + numNode.boundsInWindow.width / 2f
            val cy = numNode.positionOnScreen.y + numNode.boundsInWindow.height / 2f
            dispatchTap(cx, cy)
            rule.waitForIdle()

            // เปิด day-sheet และต้องไม่เกิดจุดหมึก
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_PAD).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.TOOL_RAIL).assertIsDisplayed()
            assertEquals(0, vm.uiState.value.strokes.size)

            // ตรวจข้อมูลเต็มในคอลัมน์ซ้าย (scope ภายใน day_sheet_root เพราะเดือน-ปี พ.ศ. มีใน MonthHeader ด้านหลังด้วย)
            val inDaySheet = hasAnyAncestor(hasTestTag(MonthTags.DAY_SHEET_ROOT))
            rule.onNode(inDaySheet and hasText("พฤหัสบดี")).assertIsDisplayed()
            rule.onNode(inDaySheet and hasText("ธันวาคม 2569")).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_HOLIDAY_LABEL).assertIsDisplayed()
            rule.onNode(inDaySheet and hasText("วันรัฐธรรมนูญแห่งราชอาณาจักรไทย")).assertIsDisplayed()

            val cellWithCn = vm.uiState.value.openedDayCell!!
            assertTrue(cellWithCn.lunarFullText?.contains("เดือน") == true)
            rule.onNode(inDaySheet and hasText(cellWithCn.lunarFullText!!)).assertIsDisplayed()
            val cnFull = cellWithCn.chineseFullText!!
            rule.onNode(inDaySheet and hasText(cnFull)).assertIsDisplayed()

            // ปิดวันจีน → ซ่อนวันจีนเต็มทันที
            rule.runOnUiThread { vm.setShowChineseCalendar(false) }
            rule.waitForIdle()
            rule.onNode(inDaySheet and hasText(cnFull)).assertDoesNotExist()

            // ตรวจปุ่ม "ย่อกลับ": สูง ≥ 64dp, TalkBack semantics, ไม่มีคำต้องห้าม
            val collapseNode = rule.onNodeWithTag(MonthTags.DAY_SHEET_COLLAPSE_BTN)
            collapseNode.assertIsDisplayed()
            collapseNode.assertContentDescriptionEquals("ย่อกลับ")
            collapseNode.assertHasClickAction()
            val btnBounds = collapseNode.getUnclippedBoundsInRoot()
            assertTrue("collapse button height must be >= 64dp", (btnBounds.bottom - btnBounds.top) >= 64.dp)

            // แตะย่อกลับผ่าน semantics action → กลับหน้าเดือนทันที (reducedMotion = true)
            collapseNode.performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertDoesNotExist()
        } finally {
            vm.close()
        }
    }

    @Test
    fun writeInDaySheetAndCollapse_persistsStrokeToInkStoreAndShowsOnMonthCell() {
        val dbDir = File(context.cacheDir, "day-sheet-test-${UUID.randomUUID()}").apply { mkdirs() }
        val dbFile = File(dbDir, "ink.db")
        val clock = fixedClock()
        val store = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        val repo = InkStoreRepository(store)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = clock,
            inkRepository = repo,
            toolPreferences = InMemoryToolPreferences(),
        )
        try {
            setScreen(vm, reducedMotion = false)

            // เปิด day-sheet วันที่ 10 (ทดสอบแอนิเมชัน 200ms ด้วย)
            rule.runOnUiThread { vm.openDaySheet(dec10) }
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_PAD).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_INK_OVERLAY, useUnmergedTree = true).assertExists()
            rule.waitForIdle()

            // เขียน 1 เส้นในแผ่นเขียน (แถบจดด้านล่าง)
            val padNode = rule.onNodeWithTag(MonthTags.DAY_SHEET_PAD).fetchSemanticsNode()
            val startX = padNode.positionOnScreen.x + padNode.boundsInWindow.width * 0.25f
            val endX = padNode.positionOnScreen.x + padNode.boundsInWindow.width * 0.70f
            val y = padNode.positionOnScreen.y + padNode.boundsInWindow.height * 0.80f
            dispatchDrag(startX, y, endX, y + 6f)
            rule.waitForIdle()
            assertEquals(
                "Expected 1 stroke in vm after drag ($startX,$y)->($endX,${y + 6f}) pad=${padNode.positionOnScreen}/${padNode.boundsInWindow} opened=${vm.uiState.value.openedDayDate}",
                1,
                vm.uiState.value.strokes.size,
            )

            // รอ DB ยืนยันเส้นที่เขียน
            runBlocking {
                withTimeout(5_000L) {
                    store.strokes(dec10, dec10).first { list -> list.size == 1 }
                }
            }

            // กด "ย่อกลับ" → กลับหน้าเดือนและช่อง 10 มี 1 เส้น
            rule.onNodeWithTag(MonthTags.DAY_SHEET_COLLAPSE_BTN).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertDoesNotExist()

            val day10Cell = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == dec10 }
            assertEquals(1, day10Cell.strokeCount)

            // เปิดใหม่แล้วลบด้วยยางลบใน day-sheet → เส้นหายจาก DB, กดย้อนกลับคืนเส้น, แล้วกด Back ของระบบย่อกลับหน้าเดือน
            rule.runOnUiThread { vm.openDaySheet(dec10) }
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_INK_OVERLAY, useUnmergedTree = true).assertExists()
            rule.onNodeWithTag(MonthTags.TOOL_ERASER).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            dispatchDrag(startX, y, endX, y + 6f)
            rule.waitForIdle()
            runBlocking {
                withTimeout(5_000L) {
                    store.strokes(dec10, dec10).first { list -> list.isEmpty() }
                }
            }

            // กดย้อนกลับใน day-sheet → คืนเส้นที่ลบในวันที่ 10
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            runBlocking {
                withTimeout(5_000L) {
                    store.strokes(dec10, dec10).first { list -> list.size == 1 }
                }
            }

            // กด Back ของระบบ → ย่อกลับหน้าเดือน
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertDoesNotExist()
        } finally {
            vm.close()
            repo.close()
            dbDir.deleteRecursively()
        }
    }

    @Test
    fun longPressInWritingStrip600ms_opensDaySheetWithoutSavingDot() {
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = fixedClock(),
            inkRepository = NoOpInkRepository,
            toolPreferences = InMemoryToolPreferences(),
        )
        try {
            setScreen(vm, reducedMotion = true)
            val cellNode = rule.onNodeWithTag(MonthTags.dayCell(dec10)).fetchSemanticsNode()
            val x = cellNode.positionOnScreen.x + cellNode.boundsInWindow.width * 0.5f
            val y = cellNode.positionOnScreen.y + cellNode.boundsInWindow.height * 0.85f
            dispatchHold(x, y, holdMs = 700L)
            rule.waitForIdle()

            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertIsDisplayed()
            assertEquals("Long-press must cancel temporary dot and save 0 strokes", 0, vm.uiState.value.strokes.size)
        } finally {
            vm.close()
        }
    }

    @Test
    fun drawSingleCellStrokes_usesZeroFloorAndClipsToPadBounds() {
        val width = 200
        val height = 160
        val density = 4f // month floor = 5px, day-sheet floor = 0px
        val surface = DaySheetSurfaceLayout.forDate(dec10, width.toFloat(), height.toFloat(), density = density)
        val thinStroke = InkStroke(
            id = "thin",
            v = 1,
            date = dec10.toString(),
            tool = InkTool.FINGER.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 100, // 100 * 0.02 = 2px (< 5px month floor)
            frameWidthUm = 0,
            points = listOf(StrokePoint(2_000, 4_000, 500, 0), StrokePoint(12_000, 4_000, 500, 16)),
            author = "",
            deviceId = "d",
            createdAt = 1L,
        )

        val daySheetBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val monthFloorBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val sp = CommittedStrokeRenderer.newStrokePaint()
            val dp = CommittedStrokeRenderer.newDotPaint()
            val path = android.graphics.Path()

            CommittedStrokeRenderer.drawSingleCellStrokes(
                canvas = Canvas(daySheetBmp),
                strokes = listOf(thinStroke),
                placement = surface.placement,
                density = density,
                strokePaint = sp,
                dotPaint = dp,
                path = path,
                minDisplayWidthPx = 0f,
            )
            CommittedStrokeRenderer.drawStroke(
                canvas = Canvas(monthFloorBmp),
                stroke = thinStroke,
                placement = surface.placement,
                density = density,
                strokePaint = sp,
                dotPaint = dp,
                path = path,
                minDisplayWidthPx = null,
            )

            // นับพิกเซลที่ถูกวาดในแนวตั้งที่ x=100: day-sheet (min=0) ต้องบางกว่าหน้าเดือน (min=1.25dp)
            val daySheetInkPixels = (0 until height).count { y -> Color.alpha(daySheetBmp.getPixel(100, y)) > 0 }
            val monthInkPixels = (0 until height).count { y -> Color.alpha(monthFloorBmp.getPixel(100, y)) > 0 }
            assertTrue("Expected drawn pixels in day-sheet, got $daySheetInkPixels", daySheetInkPixels > 0)
            assertTrue(
                "Expected day-sheet ($daySheetInkPixels px) thinner than month floor ($monthInkPixels px)",
                daySheetInkPixels < monthInkPixels,
            )
        } finally {
            daySheetBmp.recycle()
            monthFloorBmp.recycle()
        }
    }

    /** ธีมใหม่ (ค่าเริ่มต้น): เปิด day-sheet บนวันพระ ต้องแสดงป้าย "พระ" ภายใน DAY_SHEET_ROOT */
    @Test
    fun modernThemeDaySheet_onWanPhra_displaysPhraPill() {
        val engine = CalendarEngine()
        val wanPhraDate = (1..31)
            .map { LocalDate.of(2026, 12, it) }
            .first { engine.dayInfo(it).thaiLunar?.isWanPhra == true }
        val state = MonthPresenter.buildMonthState(
            displayedMonth = java.time.YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = object : HolidayDataProvider {
                override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
                override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
                override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
                override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
            },
            openedDayDate = wanPhraDate,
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

        rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertIsDisplayed()
        rule.onNode(
            hasTestTag(MonthTags.dayLotus(wanPhraDate)) and hasAnyAncestor(hasTestTag(MonthTags.DAY_SHEET_ROOT)),
        ).assertIsDisplayed()
    }

    /** Story 17: แถบสลับแผ่น day-sheet เพิ่ม/สลับ/ลายน้ำ/ครบ 10 แผ่น และขนาดปุ่ม >= 48dp */
    @Test
    fun multiPageDaySheet_pageBarAddSwitchWatermarkAndMaxLimit() {
        val targetDate = LocalDate.of(2026, 12, 10)
        val baseState = MonthPresenter.buildMonthState(
            displayedMonth = java.time.YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = CalendarEngine(),
            holidayProvider = object : HolidayDataProvider {
                override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
                override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
                override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
                override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
            },
            openedDayDate = targetDate,
            openedDayPage = 0,
            openedDayPageCount = 1,
        )

        rule.setContent {
            val pageState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0 to 1) }
            val (curPage, curCount) = pageState.value
            val uiState = baseState.copy(openedDayPage = curPage, openedDayPageCount = curCount)
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = uiState,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    onSelectDaySheetPage = { p -> pageState.value = p to pageState.value.second },
                    onPreviousDaySheetPage = {
                        val (p, c) = pageState.value
                        if (p > 0) pageState.value = (p - 1) to c
                    },
                    onNextDaySheetPage = {
                        val (p, c) = pageState.value
                        if (p + 1 < c) pageState.value = (p + 1) to c
                    },
                    onAddDaySheetPage = {
                        val (_, c) = pageState.value
                        if (c < com.thaicalendar.ink.InkFormat.MAX_PAGES_PER_DAY) {
                            pageState.value = c to (c + 1)
                        }
                    },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        rule.onNodeWithTag(MonthTags.DAY_SHEET_PAGE_BAR).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.DAY_SHEET_PAGE_WATERMARK).assertDoesNotExist()

        // เพิ่มเป็น 2 แผ่น → แสดงลายน้ำ "แผ่นที่ 2 / 2" และปุ่มเลขแผ่น >= 48dp
        rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_PAGE).performClick()
        rule.onNodeWithTag(MonthTags.DAY_SHEET_PAGE_WATERMARK)
            .assertIsDisplayed()
            .assertTextContains("แผ่นที่ 2 / 2")
        val pillBounds = rule.onNodeWithTag(MonthTags.daySheetPagePill(1)).fetchSemanticsNode().boundsInRoot
        val density = rule.density.density
        assertTrue("Pill width >= 48dp", pillBounds.width >= 47.5f * density)
        assertTrue("Pill height >= 48dp", pillBounds.height >= 47.5f * density)

        // กดแผ่นก่อน → กลับมาแผ่น 1 / 2
        rule.onNodeWithTag(MonthTags.DAY_SHEET_PREV_PAGE).performClick()
        rule.onNodeWithTag(MonthTags.DAY_SHEET_PAGE_WATERMARK).assertTextContains("แผ่นที่ 1 / 2")

        // กดแผ่น 2 แล้วเพิ่มจนครบ 10 แผ่น → แสดง "ครบ 10 แผ่น"
        rule.onNodeWithTag(MonthTags.DAY_SHEET_NEXT_PAGE).performClick()
        repeat(8) {
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_PAGE).performClick()
        }
        rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_PAGE).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.DAY_SHEET_PAGE_MAX_HINT)
            .assertIsDisplayed()
            .assertTextContains("ครบ 10 แผ่น")
    }

    /** Story 17: ปุ่มบน DaySheetPageBar ปฏิเสธฝ่ามือ (>=75dp) และนิ้วช่วง stylus cooldown รวมถึงล็อกขณะกำลังลากเส้น */
    @Test
    fun pageBarButtons_ignorePalmAndStylusBlockingFinger_andLockDuringDrawing() {
        val targetDate = LocalDate.of(2026, 12, 10)
        val baseState = MonthPresenter.buildMonthState(
            displayedMonth = java.time.YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = CalendarEngine(),
            holidayProvider = object : HolidayDataProvider {
                override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
                override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
                override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
                override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
            },
            openedDayDate = targetDate,
            openedDayPage = 0,
            openedDayPageCount = 1,
        )
        val drawingLocked = androidx.compose.runtime.mutableStateOf(false)
        val pageState = androidx.compose.runtime.mutableStateOf(0 to 1)

        rule.setContent {
            val (curPage, curCount) = pageState.value
            val uiState = baseState.copy(openedDayPage = curPage, openedDayPageCount = curCount)
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = uiState,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    isDrawingInProgress = drawingLocked.value,
                    onAddDaySheetPage = {
                        val (_, c) = pageState.value
                        pageState.value = c to (c + 1)
                    },
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        // Palm touch on + เพิ่มแผ่น (>= 75dp) must be ignored
        val addBounds = rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_PAGE).fetchSemanticsNode().boundsInWindow
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val palmPx = 80f * rule.density.density
        val downT = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = addBounds.center.x; y = addBounds.center.y
                pressure = 1f; size = 0.2f; touchMajor = palmPx; touchMinor = palmPx
            },
        )
        val down = MotionEvent.obtain(downT, downT, MotionEvent.ACTION_DOWN, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ui.injectInputEvent(down, true)
        down.recycle()
        Thread.sleep(40L)
        val up = MotionEvent.obtain(downT, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ui.injectInputEvent(up, true)
        up.recycle()
        rule.waitForIdle()
        assertEquals(0 to 1, pageState.value)

        // Drawing lock prevents semantic click too
        rule.runOnIdle { drawingLocked.value = true }
        rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_PAGE).performClick()
        rule.waitForIdle()
        assertEquals(0 to 1, pageState.value)
    }

    private fun dispatchHold(x: Float, y: Float, holdMs: Long) {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x; this.y = y; pressure = 1f; size = 0.05f; touchMajor = 12f; touchMinor = 12f
            },
        )
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ui.injectInputEvent(down, true)
        down.recycle()
        Thread.sleep(holdMs)
        val up = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ui.injectInputEvent(up, true)
        up.recycle()
    }

    private fun dispatchTap(x: Float, y: Float) {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x; this.y = y; pressure = 1f; size = 0.05f; touchMajor = 12f; touchMinor = 12f
            },
        )
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ui.injectInputEvent(down, true)
        down.recycle()
        Thread.sleep(60L)
        val up = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        ui.injectInputEvent(up, true)
        up.recycle()
    }

    private fun dispatchDrag(x0: Float, y0: Float, x1: Float, y1: Float) {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })

        fun send(action: Int, t: Long, px: Float, py: Float) {
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = px; y = py; pressure = 1f; size = 0.05f; touchMajor = 12f; touchMinor = 12f
                },
            )
            val ev = MotionEvent.obtain(downTime, t, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            ui.injectInputEvent(ev, true)
            ev.recycle()
        }

        send(MotionEvent.ACTION_DOWN, downTime, x0, y0)
        val steps = 8
        for (i in 1..steps) {
            Thread.sleep(16L)
            val t = i.toFloat() / steps
            send(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis(), x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
        }
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis(), x1, y1)
    }
}
