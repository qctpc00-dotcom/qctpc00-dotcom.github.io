package com.thaicalendar.desk.month

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.InkStoreRepository
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayLabelFormatter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.InkStore
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Compose UI / Integration tests สำหรับ Story 6 บน `tc-api28` และ `tc-api35` (ใช้ `RenderPath.CANVAS` override ตาม B-02):
 * - 1.6-INT-001: เขียนลง `day_cell` จริงผ่าน `InkStore` (บันทึกทันทีที่ `ACTION_UP`), ลากข้ามช่องผูกวันเริ่มต้น,
 *   `empty_cell` ไม่บันทึก, ข้ามการสร้าง `MonthViewModel` ใหม่บน DB เดิม, และ async load หน่วง 500ms ไม่บล็อกการเขียน
 * - 1.6-INT-002: Fault injection `DiskFull`, `Corrupted`, `RecoveredFromCorruption` (ลบเส้นชั่วคราวทันที + notice-bar A15 ไม่ถูกตัดและไม่บังตาราง)
 * - 1.6-INT-003: นาฬิกาเครื่องย้อนหลัง > 1 วัน (A7) แสดง notice-bar และยังเขียนต่อได้ หายเมื่อตั้งนาฬิกากลับปกติ
 * - 1.X-INT-001: TalkBack `"มีลายมือ N เส้น"` + ปุ่มน้ำเงินเลือกอยู่ (Story 7: ปุ่มอื่นใช้งานได้ ย้อนกลับจางเมื่อว่าง)
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class MonthInkScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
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

    private class MutableTestClock(
        initialDateTime: LocalDateTime,
        private val zone: ZoneId = ZoneId.of("Asia/Bangkok"),
    ) : AppClock {
        private val currentMs = AtomicLong(ZonedDateTime.of(initialDateTime, zone).toInstant().toEpochMilli())

        fun setDateTime(dt: LocalDateTime) {
            currentMs.set(ZonedDateTime.of(dt, zone).toInstant().toEpochMilli())
        }

        override fun today(): LocalDate = Instant.ofEpochMilli(currentMs.get()).atZone(zone).toLocalDate()
        override fun epochMillis(): Long = currentMs.get()
        override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
        override fun millisUntilNextMidnight(): Long {
            val now = Instant.ofEpochMilli(currentMs.get()).atZone(zone)
            val next = now.toLocalDate().plusDays(1).atStartOfDay(zone)
            return (next.toInstant().toEpochMilli() - now.toInstant().toEpochMilli()).coerceAtLeast(1L)
        }
    }

    private class ControllableInkRepository(
        initialStrokes: List<InkStroke> = emptyList(),
        initialHealth: StoreHealth = StoreHealth.Healthy,
        var storedLastLocalWrite: Long? = null,
        var loadDelayMs: Long = 0L,
        var writeBehavior: (StrokeDraft) -> WriteResult<InkAction.Write>? = { null },
    ) : InkRepository {
        val strokesFlow = MutableStateFlow(initialStrokes)
        val healthFlow = MutableStateFlow(initialHealth)
        override val health: StateFlow<StoreHealth> = healthFlow.asStateFlow()

        override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> {
            val startIso = startDate.toString()
            val endIso = endDate.toString()
            return flow {
                if (loadDelayMs > 0L) delay(loadDelayMs)
                emit(Unit)
            }.flatMapLatest {
                strokesFlow.map { list -> list.filter { it.date in startIso..endIso } }
            }
        }

        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> {
            val custom = writeBehavior(draft)
            if (custom != null) return custom
            val id = (draft.id ?: UUID.randomUUID().toString()).lowercase()
            val stroke = InkStroke(
                id = id,
                v = InkFormat.CURRENT_VERSION,
                date = draft.date,
                tool = draft.tool.code,
                color = draft.color,
                widthU = draft.widthU,
                frameWidthUm = draft.frameWidthUm,
                points = draft.points,
                author = draft.author,
                deviceId = "test-device",
                createdAt = System.currentTimeMillis(),
            )
            strokesFlow.value = strokesFlow.value + stroke
            return WriteResult.Success(InkAction.Write(strokeId = id))
        }

        override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
            WriteResult.Success(InkAction.Erase(actionId, strokeIds))

        override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Success(0)

        override suspend fun lastLocalWrite(): Long? = storedLastLocalWrite
    }

    /** 1.6-INT-001 + 1.X-INT-001: เขียนจริงลง InkStore ทันทีที่ ACTION_UP, ลากข้ามช่องผูกวันเริ่มต้น, empty-cell ไม่บันทึก, คงอยู่หลังเปิด DB ใหม่ */
    @Test
    fun realInkStore_drawsOnDayCell_ignoresEmptyCell_bindsCrossCellToStartDate_andPersists() {
        val dbDir = File(context.cacheDir, "month-ink-test-${UUID.randomUUID()}")
        dbDir.mkdirs()
        val dbFile = File(dbDir, "ink-test.db")
        val clock = MutableTestClock(LocalDateTime.of(2026, 12, 10, 10, 0))
        val store1 = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        val repo1 = InkStoreRepository(store1)
        val vm1 = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = clock,
            inkRepository = repo1,
        )

        val day10 = LocalDate.of(2026, 12, 10)
        val day12 = LocalDate.of(2026, 12, 12)
        try {
            rule.setContent {
                Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm1,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()

            // Story 7: ปุ่มน้ำเงินเลือกอยู่ ปากกาอื่น/ยางลบใช้งานได้ ย้อนกลับจางเพราะยังไม่มีอะไรให้ย้อน
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE)
                .assertIsDisplayed()
                .assertIsEnabled()
                .assertIsSelected()
                .assertContentDescriptionContains("ปากกาน้ำเงิน เลือกอยู่", substring = true)
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsEnabled()
            rule.onNodeWithTag(MonthTags.TOOL_ERASER).assertIsEnabled()
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).assertIsNotEnabled()

            // 1. ลากบนช่องว่าง (empty_cell_0) → ไม่สร้างเส้น
            dragBetweenNodes(MonthTags.emptyCell(0), MonthTags.emptyCell(0), startFracX = 0.3f, endFracX = 0.7f)
            rule.waitForIdle()
            assertEquals(0, vm1.uiState.value.strokes.size)

            // 2. ลากจากวันที่ 10 ธ.ค. ข้ามไปวันที่ 12 ธ.ค. → บันทึก 1 เส้นผูกกับวันที่ 10 (ไม่ใช่วันที่ 12)
            dragBetweenNodes(MonthTags.dayCell(day10), MonthTags.dayCell(day12))
            rule.waitUntil(timeoutMillis = 5_000) {
                strokeCountOf(day10) == 1
            }
            assertEquals(0, strokeCountOf(day12))
            rule.onNodeWithTag(MonthTags.dayCell(day10))
                .assertContentDescriptionContains("มีลายมือ 1 เส้น", substring = true)

            // ปิด vm1 + store1 แล้วเปิด store2 จากไฟล์ DB เดิมเพื่อตรวจความคงทนบนดิสก์
        } finally {
            vm1.close()
            repo1.close()
        }

        val store2 = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        val repo2 = InkStoreRepository(store2)
        val vm2 = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = clock,
            inkRepository = repo2,
        )
        try {
            val deadline = SystemClock.uptimeMillis() + 5_000L
            while (vm2.uiState.value.strokes.isEmpty() && SystemClock.uptimeMillis() < deadline) {
                Thread.sleep(25)
            }
            assertEquals(1, vm2.uiState.value.strokes.size)
            assertEquals("2026-12-10", vm2.uiState.value.strokes.single().date)
            assertEquals(MonthInkDefaults.PEN_BLUE_ARGB, vm2.uiState.value.strokes.single().color)
        } finally {
            vm2.close()
            repo2.close()
            dbDir.deleteRecursively()
        }
    }

    /** 1.6-INT-001 (async load): โหลดลายมือหน่วง 500ms ไม่บล็อกการเขียน และ merge เส้นเก่า+ใหม่โดยไม่ซ้ำ */
    @Test
    fun asyncDelayedLoad_doesNotBlockWriting_andMergesOldAndNewStrokes() {
        val day10 = LocalDate.of(2026, 12, 10)
        val oldStroke = InkStroke(
            id = "existing-stroke-async",
            date = day10.toString(),
            tool = InkTool.FINGER.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 180,
            points = listOf(StrokePoint(1000, 3000, 1000, 0), StrokePoint(4000, 3200, 1000, 16)),
            deviceId = "old-dev",
            createdAt = 1_700_000_000_000L,
        )
        val repo = ControllableInkRepository(
            initialStrokes = listOf(oldStroke),
            loadDelayMs = 500L,
        )
        val clock = MutableTestClock(LocalDateTime.of(2026, 12, 10, 10, 0))
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = clock,
            inkRepository = repo,
        )
        try {
            rule.setContent {
                Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            // ตารางแสดงทันทีและเขียนได้ทันทีก่อน DB หน่วง 500ms จะโหลดเสร็จ
            rule.onNodeWithTag(MonthTags.dayCell(day10)).assertIsDisplayed()
            dragBetweenNodes(MonthTags.dayCell(day10), MonthTags.dayCell(day10), startFracX = 0.25f, endFracX = 0.75f)

            // เมื่อ DB โหลดเสร็จ ต้องเห็นครบ 2 เส้น (เก่า + ใหม่) ไม่ซ้ำ
            rule.waitUntil(timeoutMillis = 5_000) { strokeCountOf(day10) == 2 }
            assertEquals(2, vm.uiState.value.strokes.map { it.id }.distinct().size)
            rule.onNodeWithTag(MonthTags.dayCell(day10))
                .assertContentDescriptionContains("มีลายมือ 2 เส้น", substring = true)
        } finally {
            vm.close()
        }
    }

    /** 1.6-INT-002: Fault injection DiskFull / Corrupted / RecoveredFromCorruption + A15 notice-bar ไม่ถูกตัดและไม่บังตาราง */
    @Test
    fun faultInjection_diskFullCorruptedAndRecovered_handlesRollbackAndNoticeLayout() {
        val day10 = LocalDate.of(2026, 12, 10)
        val repo = ControllableInkRepository()
        val clock = MutableTestClock(LocalDateTime.of(2026, 12, 10, 10, 0))
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = clock,
            inkRepository = repo,
        )
        try {
            rule.setContent {
                Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()
            val gridTopBeforeNotice = rule.onNodeWithTag(MonthTags.MONTH_GRID).fetchSemanticsNode().boundsInRoot.top

            // 1. DiskFull → ลบเส้นชั่วคราวทันทีและแสดงข้อความพื้นที่เต็ม
            repo.writeBehavior = {
                repo.healthFlow.value = StoreHealth.StorageFull
                WriteResult.StorageFull
            }
            dragBetweenNodes(MonthTags.dayCell(day10), MonthTags.dayCell(day10), startFracX = 0.25f, endFracX = 0.75f)
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.noticeBarText == MonthPresenter.NOTICE_STORAGE_FULL
            }
            rule.onNodeWithTag(MonthTags.NOTICE_BAR)
                .assertIsDisplayed()
                .assertTextContains(MonthPresenter.NOTICE_STORAGE_FULL, substring = false)
            assertEquals("DiskFull stroke must not stay on screen", 0, strokeCountOf(day10))

            // กลับเป็น Healthy → notice หายเอง
            rule.runOnIdle { repo.healthFlow.value = StoreHealth.Healthy }
            rule.waitUntil(timeoutMillis = 5_000) { vm.uiState.value.noticeBarText == null }
            rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertDoesNotExist()

            // 2. Corrupted → ลบเส้นทันทีและแสดงข้อความเก็บลายมือไม่ได้
            repo.writeBehavior = {
                repo.healthFlow.value = StoreHealth.Corrupted("io")
                WriteResult.Failure(11, "corrupt")
            }
            dragBetweenNodes(MonthTags.dayCell(day10), MonthTags.dayCell(day10), startFracX = 0.25f, endFracX = 0.75f)
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.noticeBarText == MonthPresenter.NOTICE_CORRUPTED
            }
            rule.onNodeWithTag(MonthTags.NOTICE_BAR)
                .assertIsDisplayed()
                .assertTextContains(MonthPresenter.NOTICE_CORRUPTED, substring = false)
            assertEquals(0, strokeCountOf(day10))

            // 3. RecoveredFromCorruption (ข้อความยาวที่สุด A15) → อ่านครบไม่ถูกตัด ไม่ดันและไม่บังตาราง + เขียนต่อได้
            repo.writeBehavior = { null }
            rule.runOnIdle {
                repo.healthFlow.value = StoreHealth.RecoveredFromCorruption("ink.db.corrupt-1")
            }
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.noticeBarText == MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION
            }
            val noticeNode = rule.onNodeWithTag(MonthTags.NOTICE_BAR)
                .assertIsDisplayed()
                .assertTextContains(MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION, substring = false)
                .fetchSemanticsNode()

            // ตรวจว่าข้อความ A15 ไม่ถูกตัดคำ (no visual overflow)
            val layouts = mutableListOf<TextLayoutResult>()
            noticeNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            assertTrue("Expected text layout result on notice_bar", layouts.isNotEmpty())
            val layout = layouts.first()
            assertFalse(
                "A15 notice-bar text must fit on 1 line without truncation: " +
                    "didOverflowW=${layout.didOverflowWidth}, didOverflowH=${layout.didOverflowHeight}, " +
                    "size=${layout.size}, multiW=${layout.multiParagraph.width}, multiH=${layout.multiParagraph.height}, " +
                    "lineRight=${layout.getLineRight(0)}, ellipsis=${layout.isLineEllipsized(0)}, " +
                    "noticeBounds=${noticeNode.boundsInRoot}",
                layout.hasVisualOverflow,
            )

            // ไม่ดันตารางและไม่บังแถวแรกของตาราง
            val gridBounds = rule.onNodeWithTag(MonthTags.MONTH_GRID).fetchSemanticsNode().boundsInRoot
            assertEquals(gridTopBeforeNotice, gridBounds.top, 1.5f)
            assertTrue(
                "notice-bar bottom (${noticeNode.boundsInRoot.bottom}) must not obscure grid top (${gridBounds.top})",
                noticeNode.boundsInRoot.bottom <= gridBounds.top + 1f,
            )

            // แตะ notice-bar ต้องปิดไม่ได้ และยังเขียนเส้นใหม่ลงช่องวันได้ทันที
            rule.onNodeWithTag(MonthTags.NOTICE_BAR).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertIsDisplayed()

            dragBetweenNodes(MonthTags.dayCell(day10), MonthTags.dayCell(day10), startFracX = 0.25f, endFracX = 0.75f)
            rule.waitUntil(timeoutMillis = 5_000) { strokeCountOf(day10) == 1 }
            rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertIsDisplayed()
        } finally {
            vm.close()
        }
    }

    /** 1.6-INT-003: นาฬิกาเครื่องย้อนหลัง > 1 วัน (A7) แสดง notice-bar แต่ยังเขียนได้ หายเมื่อตั้งนาฬิกากลับปกติ */
    @Test
    fun clockRollbackA7_showsNotice_allowsWriting_andDisappearsWhenClockRestored() {
        val dec10 = LocalDateTime.of(2026, 12, 10, 12, 0)
        val clock = MutableTestClock(dec10)
        val lastWriteMs = clock.epochMillis()
        // ย้อนนาฬิกาไป 3 วัน
        clock.setDateTime(dec10.minusDays(3))

        val repo = ControllableInkRepository(storedLastLocalWrite = lastWriteMs)
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = clock,
            inkRepository = repo,
        )
        val day7 = LocalDate.of(2026, 12, 7)
        try {
            rule.setContent {
                Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.noticeBarText == MonthPresenter.NOTICE_CLOCK_ROLLED_BACK
            }
            rule.onNodeWithTag(MonthTags.NOTICE_BAR)
                .assertIsDisplayed()
                .assertTextContains(MonthPresenter.NOTICE_CLOCK_ROLLED_BACK, substring = false)

            // ยังเขียนต่อได้แม้มีคำเตือนนาฬิกา
            dragBetweenNodes(MonthTags.dayCell(day7), MonthTags.dayCell(day7), startFracX = 0.25f, endFracX = 0.75f)
            rule.waitUntil(timeoutMillis = 5_000) { strokeCountOf(day7) == 1 }

            // ตั้งนาฬิกากลับปกติ → syncWithClock → คำเตือนหายเอง
            rule.runOnIdle {
                clock.setDateTime(dec10)
                vm.syncWithClock()
            }
            rule.waitUntil(timeoutMillis = 5_000) { vm.uiState.value.noticeBarText == null }
            rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertDoesNotExist()
        } finally {
            vm.close()
        }
    }

    /** ตรวจการส่งต่อ `isDrawingInProgress` และการยกเลิกกลางเส้นอย่างปลอดภัยเมื่อเปลี่ยนเดือนระหว่างลาก */
    @Test
    fun midStrokeMonthChange_propagatesDrawingInProgressAndCancelsWithoutPersisting() {
        val day10 = LocalDate.of(2026, 12, 10)
        val repo = ControllableInkRepository()
        val clock = MutableTestClock(LocalDateTime.of(2026, 12, 10, 10, 0))
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = clock,
            inkRepository = repo,
        )
        try {
            rule.setContent {
                Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()
            assertFalse(vm.isDrawingInProgress.value)

            val node = rule.onNodeWithTag(MonthTags.dayCell(day10)).fetchSemanticsNode()
            val pos = node.positionOnScreen
            val bounds = node.boundsInWindow
            val x0 = pos.x + bounds.width * 0.25f
            val y0 = pos.y + bounds.height * 0.75f
            val x1 = pos.x + bounds.width * 0.75f
            val y1 = y0

            val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
            val downTime = SystemClock.uptimeMillis()
            val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
            fun send(action: Int, px: Float, py: Float) {
                val coords = arrayOf(
                    MotionEvent.PointerCoords().apply {
                        x = px; y = py; pressure = 1f; size = 0.05f; touchMajor = 12f; touchMinor = 12f
                    },
                )
                val ev = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
                ui.injectInputEvent(ev, true)
                ev.recycle()
            }

            // 1. กดลงและลากโดยยังไม่ยกนิ้ว → isDrawingInProgress ต้องเป็น true
            send(MotionEvent.ACTION_DOWN, x0, y0)
            Thread.sleep(20L)
            send(MotionEvent.ACTION_MOVE, (x0 + x1) * 0.5f, y0)
            rule.waitUntil(timeoutMillis = 3_000) { vm.isDrawingInProgress.value }

            // 2. เปลี่ยนเดือนกลางเส้น → overlay ต้องยกเลิกเส้นและรีเซ็ต isDrawingInProgress เป็น false
            rule.runOnIdle { vm.goToNextMonth() }
            rule.waitUntil(timeoutMillis = 3_000) { !vm.isDrawingInProgress.value }

            // 3. ยกนิ้วตามมา → ต้องไม่บันทึกเส้นใดลง repository
            send(MotionEvent.ACTION_UP, x1, y1)
            rule.waitForIdle()
            assertFalse(vm.isDrawingInProgress.value)
            assertTrue("Mid-stroke month change must not persist any stroke", repo.strokesFlow.value.isEmpty())
        } finally {
            vm.close()
        }
    }

    /** เดือนที่มีเส้นเกิน `DIRECT_DRAW_LIMIT` (100 เส้น > 64): ลายมือต้องโผล่หลังงานวาด bitmap พื้นหลังเสร็จ (onSizeChanged → prepare → bakeGeneration → redraw) */
    @Test
    fun committedInk_over16Strokes_appearsAfterBackgroundBake() {
        val day10 = LocalDate.of(2026, 12, 10)
        val seeded = (0 until 100).map { i ->
            InkStroke(
                id = "bake-$i",
                v = InkFormat.CURRENT_VERSION,
                date = day10.toString(),
                tool = InkTool.FINGER.code,
                color = MonthInkDefaults.PEN_BLUE_ARGB,
                widthU = 600,
                frameWidthUm = 0,
                points = listOf(StrokePoint(2000, 2000 + i * 60, 1000, 0), StrokePoint(8000, 2000 + i * 60, 1000, 20)),
                deviceId = "test-device",
                createdAt = 1_700_000_000_000L,
            )
        }
        val repo = ControllableInkRepository(initialStrokes = seeded)
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            clock = MutableTestClock(LocalDateTime.of(2026, 12, 10, 10, 0)),
            inkRepository = repo,
        )
        try {
            rule.setContent {
                Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitUntil(timeoutMillis = 5_000) { strokeCountOf(day10) == 100 }

            fun inkPixelsInDay10(): Int {
                val inkNode = rule.onNodeWithTag(MonthTags.MONTH_COMMITTED_INK)
                val inkBounds = inkNode.fetchSemanticsNode().boundsInRoot
                val cellBounds = rule.onNodeWithTag(MonthTags.dayCell(day10)).fetchSemanticsNode().boundsInRoot
                val bmp = inkNode.captureToImage().asAndroidBitmap()
                val x0 = (cellBounds.left - inkBounds.left).toInt().coerceIn(0, bmp.width - 1)
                val x1 = (cellBounds.right - inkBounds.left).toInt().coerceIn(0, bmp.width - 1)
                val y0 = (cellBounds.top - inkBounds.top).toInt().coerceIn(0, bmp.height - 1)
                val y1 = (cellBounds.bottom - inkBounds.top).toInt().coerceIn(0, bmp.height - 1)
                // captureToImage จับภาพทั้งหน้าต่างในกรอบนี้ (รวมตัวพิมพ์ใต้ชั้นลายมือ) จึงนับเฉพาะพิกเซลสีหมึกน้ำเงิน
                val ink = MonthInkDefaults.PEN_BLUE_ARGB
                var count = 0
                for (y in y0..y1) for (x in x0..x1) {
                    val c = bmp.getPixel(x, y)
                    if (kotlin.math.abs(android.graphics.Color.red(c) - android.graphics.Color.red(ink)) <= 8 &&
                        kotlin.math.abs(android.graphics.Color.green(c) - android.graphics.Color.green(ink)) <= 8 &&
                        kotlin.math.abs(android.graphics.Color.blue(c) - android.graphics.Color.blue(ink)) <= 8
                    ) count++
                }
                return count
            }

            rule.waitUntil(timeoutMillis = 10_000) {
                runCatching { inkPixelsInDay10() > MIN_INK_PIXELS }.getOrDefault(false)
            }
            assertTrue("Committed ink for >64 strokes must appear after background bake", inkPixelsInDay10() > MIN_INK_PIXELS)
        } finally {
            vm.close()
        }
    }

    private fun strokeCountOf(date: LocalDate): Int =
        rule.onNodeWithTag(MonthTags.dayCell(date))
            .fetchSemanticsNode()
            .config[DayCellStrokeCountKey]

    /**
     * ส่ง MotionEvent จริงผ่าน UiAutomation จากจุดใน [startTag] ไป [endTag]
     * (ผ่าน Android input pipeline จริงของระบบไปยัง MonthInkOverlay AndroidView)
     */
    private fun dragBetweenNodes(
        startTag: String,
        endTag: String,
        startFracX: Float = 0.5f,
        startFracY: Float = 0.75f,
        endFracX: Float = 0.5f,
        endFracY: Float = 0.75f,
        durationMs: Long = 160L,
        toolType: Int = MotionEvent.TOOL_TYPE_FINGER,
        touchMajorPx: Float = 12f,
    ) {
        rule.waitForIdle()
        val startNode = rule.onNodeWithTag(startTag).fetchSemanticsNode()
        val endNode = rule.onNodeWithTag(endTag).fetchSemanticsNode()
        val startBounds = startNode.boundsInWindow
        val endBounds = endNode.boundsInWindow

        val startOffset = startNode.positionOnScreen
        val endOffset = endNode.positionOnScreen
        val x0 = startOffset.x + startBounds.width * startFracX
        val y0 = startOffset.y + startBounds.height * startFracY
        val x1 = endOffset.x + endBounds.width * endFracX
        val y1 = endOffset.y + endBounds.height * endFracY
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType })
        val source = if (toolType == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN

        fun send(action: Int, eventTime: Long, px: Float, py: Float) {
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = px
                    y = py
                    pressure = 1f
                    size = 0.05f
                    touchMajor = touchMajorPx
                    touchMinor = touchMajorPx
                },
            )
            val ev = MotionEvent.obtain(downTime, eventTime, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0)
            ui.injectInputEvent(ev, true)
            ev.recycle()
        }

        send(MotionEvent.ACTION_DOWN, downTime, x0, y0)
        val steps = (durationMs / 16L).toInt().coerceAtLeast(3)
        for (i in 1..steps) {
            Thread.sleep(16L)
            val f = i.toFloat() / steps
            send(
                MotionEvent.ACTION_MOVE,
                SystemClock.uptimeMillis(),
                x0 + (x1 - x0) * f,
                y0 + (y1 - y0) * f,
            )
        }
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis(), x1, y1)
    }

    /** Story 17: ช่องวันหลายแผ่นแสดงป้าย 1/2 -> 2/2 วนตามเวลา และค้าง "2 แผ่น" เมื่อ reducedMotion = true */
    @Test
    fun multiPageMonthCell_showsBadgeCyclesAndRespectsReducedMotion() {
        val day10 = LocalDate.of(2026, 12, 10)
        val day11 = LocalDate.of(2026, 12, 11)
        val strokeP0 = com.thaicalendar.ink.InkStroke(
            id = "mp-0",
            date = day10.toString(),
            page = 0,
            tool = com.thaicalendar.ink.InkTool.STYLUS.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 180,
            points = listOf(com.thaicalendar.ink.StrokePoint(1000, 5000, 500, 0)),
            deviceId = "dev-test",
            createdAt = 1000L,
        )
        val strokeP2 = strokeP0.copy(id = "mp-2", page = 2)
        val strokeSingle = strokeP0.copy(id = "single-11", date = day11.toString(), page = 0)

        val state = MonthPresenter.buildMonthState(
            displayedMonth = java.time.YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            strokes = listOf(strokeP0, strokeP2, strokeSingle),
        )
        val reducedState = androidx.compose.runtime.mutableStateOf(false)

        rule.setContent {
            Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = reducedState.value,
                    renderPathOverride = RenderPath.CANVAS,
                    multiPageCycleIntervalMs = 250L,
                )
            }
        }

        // วันที่มีแผ่นเดียวไม่มีป้าย
        rule.onNodeWithTag(MonthTags.dayPageBadge(day11), useUnmergedTree = true).assertDoesNotExist()
        // วันที่มี 2 แผ่นแสดง 1/2 แล้ววนเป็น 2/2
        rule.onNodeWithTag(MonthTags.dayPageBadge(day10), useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("1/2")
        rule.waitUntil(timeoutMillis = 3_000) {
            runCatching {
                rule.onNodeWithTag(MonthTags.dayPageBadge(day10), useUnmergedTree = true)
                    .assertTextContains("2/2")
                true
            }.getOrDefault(false)
        }

        // reducedMotion = true -> ค้างป้าย "2 แผ่น"
        rule.runOnIdle { reducedState.value = true }
        rule.onNodeWithTag(MonthTags.dayPageBadge(day10), useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("2 แผ่น")
    }

    /** Story 17: ธีมใหม่ วันนี้ + 2 แผ่น ป้าย 2 แผ่น / 1/2 วางใต้ป้าย "วันนี้" โดยไม่ทับกัน */
    @Test
    fun modernTodayWithMultiPage_placesPageBadgeBelowTodayBadgeWithoutOverlap() {
        val today = LocalDate.of(2026, 12, 14)
        val p0 = com.thaicalendar.ink.InkStroke(
            id = "mod-p0",
            date = today.toString(),
            page = 0,
            tool = com.thaicalendar.ink.InkTool.STYLUS.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 180,
            points = listOf(com.thaicalendar.ink.StrokePoint(1000, 5000, 500, 0)),
            deviceId = "dev-test",
            createdAt = 1000L,
        )
        val p1 = p0.copy(id = "mod-p1", page = 1)
        val state = MonthPresenter.buildMonthState(
            displayedMonth = java.time.YearMonth.of(2026, 12),
            today = today,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            strokes = listOf(p0, p1),
        )

        rule.setContent {
            Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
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

        val todayBounds = rule.onNodeWithTag(MonthTags.dayTodayBadge(today), useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val pageBadgeBounds = rule.onNodeWithTag(MonthTags.dayPageBadge(today), useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("2 แผ่น")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Today badge bottom (${todayBounds.bottom}) must stay above page badge top (${pageBadgeBounds.top})",
            todayBounds.bottom <= pageBadgeBounds.top + 1f,
        )
    }

    /** Story 17: การ์ดวิธีใช้ (Help) หยุดการวนสลับแผ่นชั่วคราว และกลับมาวนต่อหลังปิด */
    @Test
    fun multiPageMonthCell_pausesCycleWhenHelpIsOpen() {
        val day10 = LocalDate.of(2026, 12, 10)
        val p0 = com.thaicalendar.ink.InkStroke(
            id = "pause-p0",
            date = day10.toString(),
            page = 0,
            tool = com.thaicalendar.ink.InkTool.STYLUS.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 180,
            points = listOf(com.thaicalendar.ink.StrokePoint(1000, 5000, 500, 0)),
            deviceId = "dev-test",
            createdAt = 1000L,
        )
        val p1 = p0.copy(id = "pause-p1", page = 1)
        val state = MonthPresenter.buildMonthState(
            displayedMonth = java.time.YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 7),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = bundledProvider(),
            strokes = listOf(p0, p1),
        )
        val pausedState = androidx.compose.runtime.mutableStateOf(true)

        rule.setContent {
            Box(androidx.compose.ui.Modifier.size(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = false,
                    renderPathOverride = RenderPath.CANVAS,
                    isMultiPageCyclePaused = pausedState.value,
                    multiPageCycleIntervalMs = 200L,
                )
            }
        }

        Thread.sleep(450L)
        rule.onNodeWithTag(MonthTags.dayPageBadge(day10), useUnmergedTree = true)
            .assertTextContains("1/2")

        rule.runOnIdle { pausedState.value = false }
        rule.waitUntil(timeoutMillis = 3_000) {
            runCatching {
                rule.onNodeWithTag(MonthTags.dayPageBadge(day10), useUnmergedTree = true)
                    .assertTextContains("2/2")
                true
            }.getOrDefault(false)
        }
    }

    private companion object {
        const val MIN_INK_PIXELS = 200
    }
}
