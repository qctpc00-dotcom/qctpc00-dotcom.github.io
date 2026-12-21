package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkAction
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
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

/**
 * 1.6-UNIT-001 & 1.X-INT-002:
 * - โหลดลายมือ async ไม่บล็อกการเขียน + merge โดยไม่ซ้ำ
 * - Optimistic rollback ทันทีเมื่อ `write()` คืน `StorageFull`/`Failure`
 * - จัดลำดับ `notice-bar` 5 ขั้น (`StorageFull > Corrupted > RecoveredFromCorruption > ClockRollback A7 > MissingHoliday`)
 * - TalkBack `"มีลายมือ N เส้น"` เฉพาะเมื่อมีเส้น > 0
 * - ตรวจ voice & tone ไม่มีคำว่า "บันทึก"/"เซฟ" หรือข้อความ error ภาษาอังกฤษ
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModelInkTest {

    private class FakeInkRepository(
        initialStrokes: List<InkStroke> = emptyList(),
        initialHealth: StoreHealth = StoreHealth.Healthy,
        var storedLastLocalWrite: Long? = null,
        var loadDelayMs: Long = 0L,
        var writeHandler: suspend (StrokeDraft, MutableStateFlow<List<InkStroke>>, MutableStateFlow<StoreHealth>) -> WriteResult<InkAction.Write> =
            { draft, storeFlow, _ ->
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
                    createdAt = 1_700_000_000_000L,
                )
                storeFlow.value = storeFlow.value + stroke
                WriteResult.Success(InkAction.Write(strokeId = id))
            },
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
                strokesFlow.map { all -> all.filter { it.date in startIso..endIso } }
            }
        }

        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> =
            writeHandler(draft, strokesFlow, healthFlow)

        override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
            WriteResult.Success(InkAction.Erase(actionId, strokeIds))
        override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Success(0)

        override suspend fun lastLocalWrite(): Long? = storedLastLocalWrite
    }

    private fun stubHolidayProvider(
        statusByBeYear: Map<Int, HolidayYearStatus> = mapOf(2569 to HolidayYearStatus.COMPLETE),
    ) = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = statusByBeYear[beYear] ?: HolidayYearStatus.MISSING
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun sampleStroke(
        id: String = UUID.randomUUID().toString().lowercase(),
        date: String = "2026-12-10",
    ): Pair<StrokeDraft, InkStroke> {
        val pts = listOf(StrokePoint(1000, 2000, 1000, 0), StrokePoint(3000, 2200, 1000, 20))
        val draft = StrokeDraft(
            date = date,
            tool = InkTool.FINGER,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 180,
            points = pts,
            id = id,
        )
        val stroke = InkStroke(
            id = id,
            date = date,
            tool = InkTool.FINGER.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 180,
            points = pts,
            deviceId = MonthInkDefaults.PREVIEW_DEVICE_ID,
            createdAt = 1_700_000_000_000L,
        )
        return draft to stroke
    }

    @Test
    fun asyncLoadDelayed500ms_allowsImmediateWritingAndMergesWithoutDuplicates() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val (_, oldStroke) = sampleStroke(id = "old-stroke-1", date = "2026-12-10")
        val repo = FakeInkRepository(
            initialStrokes = listOf(oldStroke),
            loadDelayMs = 500L,
        )
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            // เปิดแอปทันที: ตารางแสดงแล้ว แม้ DB ยังหน่วง 500ms
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.strokes.isEmpty())

            // เขียนเส้นใหม่ทันทีก่อน DB โหลดเสร็จ (t=100ms)
            advanceTimeBy(100L)
            runCurrent()
            val (newDraft, newPreview) = sampleStroke(id = "new-stroke-1", date = "2026-12-10")
            vm.commitStroke(newDraft, newPreview)
            // เห็นเส้นใหม่ทันทีแบบ optimistic
            assertEquals(listOf("new-stroke-1"), vm.uiState.value.strokes.map { it.id })

            // เมื่อ DB โหลดเสร็จที่ 500ms → เห็นทั้งเส้นเก่าและเส้นใหม่ครบโดยไม่ซ้ำ
            advanceTimeBy(450L)
            runCurrent()
            val ids = vm.uiState.value.strokes.map { it.id }
            assertEquals(2, ids.size)
            assertTrue("old-stroke-1" in ids)
            assertTrue("new-stroke-1" in ids)
            assertEquals(2, ids.distinct().size)

            val day10 = vm.uiState.value.cells.filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == LocalDate.of(2026, 12, 10) }
            assertEquals(2, day10.strokeCount)
            assertTrue(day10.talkBackDescription.contains("มีลายมือ 2 เส้น"))
        } finally {
            vm.close()
        }
    }

    @Test
    fun storageFullAndCorrupted_rollBackPendingStrokeImmediatelyAndRecoverWhenHealthy() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val repo = FakeInkRepository(
            writeHandler = { _, _, healthFlow ->
                healthFlow.value = StoreHealth.StorageFull
                WriteResult.StorageFull
            },
        )
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            val (draft1, preview1) = sampleStroke(id = "fail-full-1")
            vm.commitStroke(draft1, preview1)
            // optimistic แสดงก่อน write คืนผล
            assertEquals(1, vm.uiState.value.strokes.size)

            runCurrent()
            // write คืน StorageFull → ลบเส้นชั่วคราวออกจากจอทันที และแสดง notice พื้นที่เต็ม
            assertTrue("Failed stroke must be removed immediately", vm.uiState.value.strokes.isEmpty())
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, vm.uiState.value.noticeBarText)

            // เมื่อ health กลับ Healthy → แถบหายเอง
            repo.healthFlow.value = StoreHealth.Healthy
            runCurrent()
            assertNull(vm.uiState.value.noticeBarText)

            // กรณี Corrupted ระหว่างใช้งาน
            repo.writeHandler = { _, _, healthFlow ->
                healthFlow.value = StoreHealth.Corrupted("io error")
                WriteResult.Failure(11, "corrupt")
            }
            val (draft2, preview2) = sampleStroke(id = "fail-corrupt-1")
            vm.commitStroke(draft2, preview2)
            runCurrent()
            assertTrue(vm.uiState.value.strokes.isEmpty())
            assertEquals(MonthPresenter.NOTICE_CORRUPTED, vm.uiState.value.noticeBarText)

            // เมื่อกลับมาเขียนได้ (health = Healthy) → แถบหายเอง
            repo.healthFlow.value = StoreHealth.Healthy
            runCurrent()
            assertNull(vm.uiState.value.noticeBarText)
        } finally {
            vm.close()
        }
    }

    @Test
    fun recoveredFromCorruption_keepsNoticeVisibleAndStillAllowsWriting() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val repo = FakeInkRepository(
            initialHealth = StoreHealth.RecoveredFromCorruption("ink.db.corrupt-1700000000"),
        )
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION, vm.uiState.value.noticeBarText)

            // ยังเขียนเส้นใหม่ลงไฟล์ใหม่ได้ทันที และข้อความยังคงค้างไว้ (จนคนดูแลปิดใน Story 10)
            val (draft, preview) = sampleStroke(id = "after-recovery-1")
            vm.commitStroke(draft, preview)
            runCurrent()
            assertEquals(listOf("after-recovery-1"), vm.uiState.value.strokes.map { it.id })
            assertEquals(MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION, vm.uiState.value.noticeBarText)
        } finally {
            vm.close()
        }
    }

    @Test
    fun clockRollbackA7_triggersStrictlyBeyondOneDay_allowsWriting_andClearsWhenFixed() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dec10Noon = LocalDateTime.of(2026, 12, 10, 12, 0, 0)
        val clock = FakeAppClock(initialDateTime = dec10Noon)
        val lastWriteMs = clock.epochMillis()

        // ตั้งนาฬิกาถอยหลังพอดี 1 วัน (86,400,000 ms) → ยังไม่เตือน (< ไม่ใช่ <=)
        clock.setWallDateTime(dec10Noon.minusDays(1))
        assertFalse(MonthPresenter.isClockRolledBack(clock.epochMillis(), lastWriteMs))

        // ถอยหลังเกิน 1 วัน (1 วัน + 1 วินาที) → ต้องเตือน A7
        clock.setWallDateTime(dec10Noon.minusDays(1).minusSeconds(1))
        val repo = FakeInkRepository(storedLastLocalWrite = lastWriteMs)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(MonthPresenter.NOTICE_CLOCK_ROLLED_BACK, vm.uiState.value.noticeBarText)

            // ยังเขียนเส้นใหม่ได้ปกติ และ notice ยังค้างอยู่จนกว่านาฬิกาจะถูกตั้งกลับ
            val (draft, preview) = sampleStroke(id = "clock-rollback-stroke", date = "2026-12-09")
            vm.commitStroke(draft, preview)
            runCurrent()
            assertEquals(listOf("clock-rollback-stroke"), vm.uiState.value.strokes.map { it.id })
            assertEquals(MonthPresenter.NOTICE_CLOCK_ROLLED_BACK, vm.uiState.value.noticeBarText)

            // ตั้งนาฬิกากลับเป็นปกติแล้ว syncWithClock → notice หายเอง
            clock.setWallDateTime(dec10Noon)
            vm.syncWithClock()
            runCurrent()
            assertNull(vm.uiState.value.noticeBarText)
        } finally {
            vm.close()
        }
    }

    @Test
    fun noticeBarPriority_strictlyFollowsFiveLevelOrder() {
        // 1. StorageFull ชนะทุกอย่าง
        assertEquals(
            MonthPresenter.NOTICE_STORAGE_FULL,
            MonthPresenter.resolveNoticeBarText(
                storeHealth = StoreHealth.StorageFull,
                isClockRolledBack = true,
                holidayYearStatus = HolidayYearStatus.MISSING,
                beYear = 2571,
            ),
        )
        // 2. Corrupted ชนะ Recovered / ClockRollback / MissingHoliday
        assertEquals(
            MonthPresenter.NOTICE_CORRUPTED,
            MonthPresenter.resolveNoticeBarText(
                storeHealth = StoreHealth.Corrupted("err"),
                isClockRolledBack = true,
                holidayYearStatus = HolidayYearStatus.MISSING,
                beYear = 2571,
            ),
        )
        // 3. RecoveredFromCorruption ชนะ ClockRollback / MissingHoliday
        assertEquals(
            MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION,
            MonthPresenter.resolveNoticeBarText(
                storeHealth = StoreHealth.RecoveredFromCorruption("backup"),
                isClockRolledBack = true,
                holidayYearStatus = HolidayYearStatus.MISSING,
                beYear = 2571,
            ),
        )
        // 4. ClockRollback ชนะ MissingHoliday
        assertEquals(
            MonthPresenter.NOTICE_CLOCK_ROLLED_BACK,
            MonthPresenter.resolveNoticeBarText(
                storeHealth = StoreHealth.Healthy,
                isClockRolledBack = true,
                holidayYearStatus = HolidayYearStatus.MISSING,
                beYear = 2571,
            ),
        )
        // 5. MissingHoliday แสดงเมื่อเรื่องอื่นปกติทั้งหมด
        assertEquals(
            "ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑",
            MonthPresenter.resolveNoticeBarText(
                storeHealth = StoreHealth.Healthy,
                isClockRolledBack = false,
                holidayYearStatus = HolidayYearStatus.MISSING,
                beYear = 2571,
            ),
        )
        // ปกติทั้งหมด → null
        assertNull(
            MonthPresenter.resolveNoticeBarText(
                storeHealth = StoreHealth.Healthy,
                isClockRolledBack = false,
                holidayYearStatus = HolidayYearStatus.COMPLETE,
                beYear = 2569,
            ),
        )
    }

    @Test
    fun talkBackAndVoiceTone_followExperienceSpecAndAvoidForbiddenWords() {
        val (_, stroke) = sampleStroke(id = "tb-1", date = "2026-12-10")
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 3),
            showChineseCalendar = true,
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            strokes = listOf(stroke),
        )
        val day10 = state.cells.filterIsInstance<MonthCellUiModel.Day>().first { it.date == LocalDate.of(2026, 12, 10) }
        val day11 = state.cells.filterIsInstance<MonthCellUiModel.Day>().first { it.date == LocalDate.of(2026, 12, 11) }

        assertTrue(day10.talkBackDescription.contains("มีลายมือ 1 เส้น"))
        assertFalse(day11.talkBackDescription.contains("มีลายมือ"))

        // 1.X-INT-002: ตรวจ voice & tone ทุกข้อความแจ้งเตือน ไม่มีคำว่า "บันทึก"/"เซฟ" หรือศัพท์อังกฤษ
        val allNotices = listOf(
            MonthPresenter.NOTICE_STORAGE_FULL,
            MonthPresenter.NOTICE_CORRUPTED,
            MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION,
            MonthPresenter.NOTICE_CLOCK_ROLLED_BACK,
            MonthPresenter.missingHolidayNotice(2571),
        )
        val forbidden = listOf("บันทึก", "เซฟ", "Error", "error", "SQLite", "failed", "Corrupted", "disk full")
        for (notice in allNotices) {
            for (word in forbidden) {
                assertFalse("Notice '$notice' must not contain '$word'", notice.contains(word))
            }
        }
    }

    @Test
    fun isDrawingInProgressStateFlow_reflectsUpdatesForToolRailLock() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10)),
            inkRepository = FakeInkRepository(),
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            assertFalse(vm.isDrawingInProgress.value)
            vm.setDrawingInProgress(true)
            assertTrue(vm.isDrawingInProgress.value)
            vm.setDrawingInProgress(false)
            assertFalse(vm.isDrawingInProgress.value)
        } finally {
            vm.close()
        }
    }

    @Test
    fun midnightMonthBoundary_includingDeferredDrawing_reloadsNewMonthStrokes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 31, 23, 59, 0))
        val (_, decStroke) = sampleStroke(id = "dec-stroke", date = "2026-12-31")
        val (_, janStroke) = sampleStroke(id = "jan-stroke", date = "2027-01-01")
        val repo = FakeInkRepository(initialStrokes = listOf(decStroke, janStroke))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(mapOf(2569 to HolidayYearStatus.COMPLETE, 2570 to HolidayYearStatus.PARTIAL)),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertEquals(listOf("dec-stroke"), vm.uiState.value.strokes.map { it.id })

            // กำลังลากเส้นข้ามเที่ยงคืนสู่ ม.ค. 2027 → ชะลอไว้ก่อน
            vm.setDrawingInProgress(true)
            clock.advanceBy(60_000L)
            advanceTimeBy(60_000L)
            runCurrent()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertEquals(listOf("dec-stroke"), vm.uiState.value.strokes.map { it.id })

            // ยกปากกา → พลิกเป็น ม.ค. 2027 และโหลดเส้นของ ม.ค. 2027 แทน ธ.ค. 2026
            vm.setDrawingInProgress(false)
            runCurrent()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
            assertEquals(listOf("jan-stroke"), vm.uiState.value.strokes.map { it.id })
        } finally {
            vm.close()
        }
    }

    @Test
    fun strokesFlowException_doesNotCrashAndShowsCorruptedNotice() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val failingRepo = object : InkRepository {
            override val health: StateFlow<StoreHealth> = MutableStateFlow<StoreHealth>(StoreHealth.Healthy).asStateFlow()
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flow {
                throw IllegalStateException("corrupt points blob")
            }
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> =
                WriteResult.Failure(11, "corrupt")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
                WriteResult.Failure(11, "corrupt")
            override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Failure(11, "corrupt")
            override suspend fun lastLocalWrite(): Long? = null
        }
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = clock,
            inkRepository = failingRepo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(MonthPresenter.NOTICE_CORRUPTED, vm.uiState.value.noticeBarText)
        } finally {
            vm.close()
        }
    }

    @Test
    fun healthTransitionStorageFullToCorrupted_clearsTransientStorageFullNotice() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val repo = FakeInkRepository(
            writeHandler = { _, _, healthFlow ->
                healthFlow.value = StoreHealth.StorageFull
                WriteResult.StorageFull
            },
        )
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            val (draft, preview) = sampleStroke(id = "s-full")
            vm.commitStroke(draft, preview)
            runCurrent()
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, vm.uiState.value.noticeBarText)

            // health เปลี่ยนจาก StorageFull → Corrupted: ต้องอัปเดตข้อความเป็น NOTICE_CORRUPTED (ไม่ค้าง transient StorageFull)
            repo.healthFlow.value = StoreHealth.Corrupted("io failure")
            runCurrent()
            assertEquals(MonthPresenter.NOTICE_CORRUPTED, vm.uiState.value.noticeBarText)
        } finally {
            vm.close()
        }
    }

    @Test
    fun navigateTo_preservesNavigationDirectionWhenStrokesEmitSynchronously() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val (_, janStroke) = sampleStroke(id = "jan-sync-1", date = "2027-01-05")
        val repo = FakeInkRepository(initialStrokes = listOf(janStroke), loadDelayMs = 0L)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(mapOf(2569 to HolidayYearStatus.COMPLETE, 2570 to HolidayYearStatus.PARTIAL)),
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.goToNextMonth()
            runCurrent()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
            assertEquals(listOf("jan-sync-1"), vm.uiState.value.strokes.map { it.id })
            assertEquals(
                "Async stroke emission must not clobber NEXT flip animation direction",
                MonthNavigationDirection.NEXT,
                vm.uiState.value.navigationDirection,
            )
        } finally {
            vm.close()
        }
    }

    /** Repository ที่ emit ทุกครั้ง (ไม่ conflate ค่าเท่ากันแบบ StateFlow) เหมือน Room ที่ส่งรายการที่ถอดรหัสใหม่ทุกครั้ง */
    private class EmittingInkRepository : InkRepository {
        val emissions = kotlinx.coroutines.flow.MutableSharedFlow<List<InkStroke>>(replay = 1)
        override val health: StateFlow<StoreHealth> = MutableStateFlow<StoreHealth>(StoreHealth.Healthy).asStateFlow()
        override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = emissions
        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> =
            WriteResult.Success(InkAction.Write(strokeId = draft.id ?: "x"))

        override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
            WriteResult.Success(InkAction.Erase(actionId, strokeIds))
        override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Success(0)
        override suspend fun lastLocalWrite(): Long? = null
    }

    @Test
    fun dbReemitsSameIdSet_doesNotRebuildState_andNewEmissionReusesExistingStrokeInstances() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = EmittingInkRepository()
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = stubHolidayProvider(),
            clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10)),
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            val first = (0 until 50).map { sampleStroke(id = "s-$it").second }
            repo.emissions.emit(first)
            runCurrent()
            val stateAfterFirst = vm.uiState.value
            assertEquals(50, stateAfterFirst.strokes.size)

            // Room ส่งรายการใหม่ (instance ใหม่ทุกเส้น) แต่ชุด id/ลำดับเดิม → ไม่ rebuild ไม่เปลี่ยน instance ของรายการ
            repo.emissions.emit(first.map { it.copy() })
            runCurrent()
            assertTrue(vm.uiState.value === stateAfterFirst)

            // มีเส้นใหม่ 1 เส้น: rebuild และใช้ instance เดิมของ 50 เส้นแรก (การเทียบบน main จบที่ identity)
            val extra = sampleStroke(id = "s-new").second
            repo.emissions.emit(first.map { it.copy() } + extra)
            runCurrent()
            val strokes = vm.uiState.value.strokes
            assertEquals(51, strokes.size)
            for (i in 0 until 50) {
                assertTrue("stroke $i should reuse the previously decoded instance", strokes[i] === stateAfterFirst.strokes[i])
            }
            assertEquals("s-new", strokes[50].id)
        } finally {
            vm.close()
        }
    }

    @Test
    fun hasSameIdSequence_andInternById_comparesIdsOnlyAndReusesInstances() {
        val a = (0 until 3).map { sampleStroke(id = "a-$it").second }
        val copies = a.map { it.copy() }
        assertTrue(MonthViewModel.hasSameIdSequence(a, copies))
        assertFalse(MonthViewModel.hasSameIdSequence(a, copies.reversed()))
        assertFalse(MonthViewModel.hasSameIdSequence(a, copies.dropLast(1)))

        val fresh = sampleStroke(id = "a-new").second
        val interned = MonthViewModel.internById(a, copies + fresh)
        assertEquals(4, interned.size)
        for (i in 0 until 3) assertTrue(interned[i] === a[i])
        assertTrue(interned[3] === fresh)

        val unrelated = listOf(fresh)
        assertTrue(MonthViewModel.internById(a, unrelated) === unrelated)
        assertTrue(MonthViewModel.internById(null, copies) === copies)
    }
}
