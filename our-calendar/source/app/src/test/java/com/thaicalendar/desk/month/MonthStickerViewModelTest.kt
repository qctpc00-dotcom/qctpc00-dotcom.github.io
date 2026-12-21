package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerEvent
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StickerVisibility
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.StickerDraft
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class MonthStickerViewModelTest {

    private val emptyHolidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun fixedClock(today: LocalDate = LocalDate.of(2026, 12, 5)): AppClock = object : AppClock {
        override fun today(): LocalDate = today
        override fun epochMillis(): Long = 1_796_460_000_000L
        override fun elapsedRealtimeMillis(): Long = 50_000L
        override fun millisUntilNextMidnight(): Long = 86_400_000L
    }

    private class FakeStickerInkRepository : InkRepository {
        private val _health = MutableStateFlow<StoreHealth>(StoreHealth.Healthy)
        override val health: StateFlow<StoreHealth> = _health.asStateFlow()

        private val rules = ArrayList<StickerRule>()
        private val events = ArrayList<StickerEvent>()
        private val version = MutableStateFlow(0)
        var nextFailure: WriteResult<Nothing>? = null

        override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> =
            MutableStateFlow(emptyList())

        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> =
            WriteResult.Success(InkAction.Write(strokeId = UUID.randomUUID().toString()))

        override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
            WriteResult.Success(InkAction.Erase(actionId = actionId, erasedStrokeIds = strokeIds))

        override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Success(0)

        override suspend fun lastLocalWrite(): Long? = null

        override fun stickers(
            startDate: LocalDate,
            endDate: LocalDate,
        ): Flow<Map<LocalDate, List<ResolvedSticker>>> =
            version.map { StickerVisibility.resolveForDateRange(rules, events, startDate, endDate) }

        override suspend fun getStickers(
            startDate: LocalDate,
            endDate: LocalDate,
        ): Map<LocalDate, List<ResolvedSticker>> =
            StickerVisibility.resolveForDateRange(rules, events, startDate, endDate)

        override suspend fun addSticker(draft: StickerDraft): WriteResult<StickerRule> {
            nextFailure?.let { return it }
            val rule = StickerRule(
                id = (draft.id ?: UUID.randomUUID().toString()).lowercase(),
                type = draft.type,
                anchorDate = draft.anchorDate,
                recurrence = draft.recurrence,
                remind = draft.remind,
                deviceId = "dev-test",
                createdAt = 1_000L + rules.size,
            )
            rules.add(rule)
            version.value++
            return WriteResult.Success(rule)
        }

        override suspend fun skipStickerDate(
            ruleIds: List<String>,
            dateIso: String,
            actionId: String,
            author: String?,
        ): WriteResult<Int> {
            nextFailure?.let { return it }
            for (ruleId in ruleIds.distinct()) {
                events.add(
                    StickerEvent(
                        id = UUID.randomUUID().toString().lowercase(),
                        ruleId = ruleId,
                        kind = StickerEvent.KIND_SKIP_DATE,
                        targetId = ruleId,
                        effectiveDate = dateIso,
                        actionId = actionId,
                        deviceId = "dev-test",
                        createdAt = 2_000L + events.size,
                    ),
                )
            }
            version.value++
            return WriteResult.Success(ruleIds.size)
        }

        override suspend fun stopStickerFromDate(
            ruleIds: List<String>,
            fromDateIso: String,
            actionId: String,
            author: String?,
        ): WriteResult<Int> {
            nextFailure?.let { return it }
            for (ruleId in ruleIds.distinct()) {
                events.add(
                    StickerEvent(
                        id = UUID.randomUUID().toString().lowercase(),
                        ruleId = ruleId,
                        kind = StickerEvent.KIND_STOP_FROM,
                        targetId = ruleId,
                        effectiveDate = fromDateIso,
                        actionId = actionId,
                        deviceId = "dev-test",
                        createdAt = 3_000L + events.size,
                    ),
                )
            }
            version.value++
            return WriteResult.Success(ruleIds.size)
        }

        override suspend fun setStickerRemind(
            ruleIds: List<String>,
            enabled: Boolean,
            actionId: String,
            author: String?,
        ): WriteResult<Int> {
            nextFailure?.let { return it }
            for (ruleId in ruleIds.distinct()) {
                val rule = rules.firstOrNull { it.id == ruleId } ?: continue
                if (rule.defaultRemindEnabled) {
                    if (!enabled) {
                        events.add(
                            StickerEvent(
                                id = UUID.randomUUID().toString().lowercase(),
                                ruleId = ruleId,
                                kind = StickerEvent.KIND_REMIND_OFF,
                                targetId = ruleId,
                                actionId = actionId,
                                deviceId = "dev-test",
                                createdAt = 4_000L + events.size,
                            ),
                        )
                    } else {
                        val activeOffs = events.filter {
                            it.ruleId == ruleId && it.kind == StickerEvent.KIND_REMIND_OFF &&
                                events.none { r -> r.kind == StickerEvent.KIND_RESTORE && r.targetId == it.id }
                        }
                        for (off in activeOffs) {
                            events.add(
                                StickerEvent(
                                    id = UUID.randomUUID().toString().lowercase(),
                                    ruleId = ruleId,
                                    kind = StickerEvent.KIND_RESTORE,
                                    targetId = off.id,
                                    actionId = actionId,
                                    deviceId = "dev-test",
                                    createdAt = 4_500L + events.size,
                                ),
                            )
                        }
                    }
                } else {
                    if (enabled) {
                        events.add(
                            StickerEvent(
                                id = UUID.randomUUID().toString().lowercase(),
                                ruleId = ruleId,
                                kind = StickerEvent.KIND_REMIND_ON,
                                targetId = ruleId,
                                actionId = actionId,
                                deviceId = "dev-test",
                                createdAt = 5_000L + events.size,
                            ),
                        )
                    }
                }
            }
            version.value++
            return WriteResult.Success(ruleIds.size)
        }

        override suspend fun clearAll(): WriteResult<Unit> {
            rules.clear()
            events.clear()
            version.value++
            return WriteResult.Success(Unit)
        }
    }

    @Test
    fun resolveDayStickerDisplay_handlesSingle_forcedIconOnly_multi_andOverflow() {
        val anchor = LocalDate.of(2026, 12, 5)
        fun resolved(type: StickerType) = ResolvedSticker(
            type = type,
            recurrence = StickerRecurrence.NONE,
            isRemindEnabled = true,
            anchorDate = anchor,
            backingRuleIds = listOf("r-${type.id}"),
        )

        assertEquals(DayStickerDisplayModel.Hidden, resolveDayStickerDisplay(emptyList()))

        val single = resolveDayStickerDisplay(listOf(resolved(StickerType.ELECTRIC_BILL)), forceIconOnly = false)
        assertTrue(single is DayStickerDisplayModel.SingleWithLabel)
        assertEquals("ค่าไฟ", (single as DayStickerDisplayModel.SingleWithLabel).shortLabel)

        val forced = resolveDayStickerDisplay(listOf(resolved(StickerType.ELECTRIC_BILL)), forceIconOnly = true)
        assertTrue(forced is DayStickerDisplayModel.IconStrip)
        assertEquals(1, (forced as DayStickerDisplayModel.IconStrip).visible.size)
        assertEquals(0, forced.overflowCount)

        val five = resolveDayStickerDisplay(
            listOf(
                resolved(StickerType.WATER_BILL),
                resolved(StickerType.DOCTOR),
                resolved(StickerType.GENERAL_BILL),
                resolved(StickerType.ALMS),
                resolved(StickerType.MEDICINE),
            ),
        )
        assertTrue(five is DayStickerDisplayModel.IconStrip)
        five as DayStickerDisplayModel.IconStrip
        assertEquals(
            listOf(StickerType.DOCTOR, StickerType.MEDICINE, StickerType.ALMS),
            five.visible.map { it.type },
        )
        assertEquals(2, five.overflowCount)
        assertEquals("+2", five.overflowLabel)
    }

    @Test
    fun monthlyOnDay5_appearsAcross12SubsequentMonths_andStopFromPreservesPriorMonths() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = FakeStickerInkRepository()
        var changeCallbackCount = 0
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = emptyHolidays,
            clock = fixedClock(LocalDate.of(2026, 12, 5)),
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            toolPreferences = InMemoryToolPreferences(),
        )
        vm.onStickerDataChanged = { changeCallbackCount++ }

        try {
            runCurrent()
            vm.addSticker(
                date = LocalDate.of(2026, 12, 5),
                type = StickerType.ELECTRIC_BILL,
                recurrence = StickerRecurrence.MONTHLY,
                remind = true,
            )
            runCurrent()
            assertEquals(1, changeCallbackCount)

            // ตรวจตั้งแต่ ธ.ค. 2026 ถึง ธ.ค. 2027 (12 เดือนถัดไปครบทุกเดือน)
            for (offset in 0..12) {
                val expectedDate = YearMonth.of(2026, 12).plusMonths(offset.toLong()).atDay(5)
                val dayCell = vm.uiState.value.cells
                    .filterIsInstance<MonthCellUiModel.Day>()
                    .first { it.date == expectedDate }
                assertEquals("Month offset $offset should show ELECTRIC_BILL", 1, dayCell.stickers.size)
                assertEquals(StickerType.ELECTRIC_BILL, dayCell.stickers.first().type)
                assertTrue(dayCell.talkBackDescription.contains("สติ๊กเกอร์ จ่ายค่าไฟ"))
                if (offset < 12) {
                    vm.goToNextMonth()
                    runCurrent()
                }
            }

            // ไปที่ เม.ย. 2027 แล้วกดหยุดวนซ้ำตั้งแต่วันนี้ไป -> เม.ย. หาย แต่ มี.ค. ยังอยู่
            vm.goToMonth(YearMonth.of(2027, 4))
            runCurrent()
            val apr5 = LocalDate.of(2027, 4, 5)
            val aprIds = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == apr5 }
                .stickers.first().backingRuleIds
            vm.stopStickerFromDate(aprIds, apr5)
            runCurrent()

            val aprCellAfter = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == apr5 }
            assertTrue(aprCellAfter.stickers.isEmpty())

            vm.goToPreviousMonth() // มี.ค. 2027
            runCurrent()
            val marCell = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == LocalDate.of(2027, 3, 5) }
            assertEquals(1, marCell.stickers.size)
        } finally {
            vm.close()
        }
    }

    @Test
    fun monthlyOnDay31_clampsToMonthEnd_skipSingleMonth_toggleRemind_andSurfaceWriteError() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = FakeStickerInkRepository()
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = emptyHolidays,
            clock = fixedClock(LocalDate.of(2027, 1, 31)),
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            initialDisplayedMonth = YearMonth.of(2027, 1),
            toolPreferences = InMemoryToolPreferences(),
        )

        try {
            runCurrent()
            val jan31 = LocalDate.of(2027, 1, 31)
            vm.addSticker(
                date = jan31,
                type = StickerType.GENERAL_BILL,
                recurrence = StickerRecurrence.MONTHLY,
                remind = true,
            )
            runCurrent()

            // ก.พ. 2027 มี 28 วัน -> แสดงในวันที่ 28 ก.พ.
            vm.goToNextMonth()
            runCurrent()
            val feb28 = LocalDate.of(2027, 2, 28)
            val febCell = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == feb28 }
            assertEquals(1, febCell.stickers.size)
            val ruleIds = febCell.stickers.first().backingRuleIds

            // ลบเฉพาะ ก.พ. -> ก.พ. ว่าง แต่ ม.ค. และ มี.ค. ยังอยู่ครบ
            vm.skipStickerDate(ruleIds, feb28)
            runCurrent()
            assertTrue(
                vm.uiState.value.cells
                    .filterIsInstance<MonthCellUiModel.Day>()
                    .first { it.date == feb28 }
                    .stickers.isEmpty(),
            )

            vm.goToNextMonth() // มี.ค. 2027
            runCurrent()
            val mar31 = LocalDate.of(2027, 3, 31)
            val marSticker = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == mar31 }
                .stickers.single()
            assertTrue(marSticker.isRemindEnabled)

            // สลับปิดเตือนรายดวง
            vm.setStickerRemind(marSticker.backingRuleIds, enabled = false)
            runCurrent()
            val marStickerAfterOff = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == mar31 }
                .stickers.single()
            assertFalse(marStickerAfterOff.isRemindEnabled)

            // จำลองพื้นที่เต็ม -> แสดง notice-bar
            repo.nextFailure = WriteResult.StorageFull
            vm.addSticker(mar31, StickerType.DOCTOR, StickerRecurrence.NONE, remind = true)
            runCurrent()
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, vm.uiState.value.noticeBarText)

            // ล้างข้อมูลทั้งหมด -> สติ๊กเกอร์หายจากหน้าเดือนทันที
            repo.nextFailure = null
            repo.clearAll()
            vm.onAllInkCleared()
            runCurrent()
            assertTrue(
                vm.uiState.value.cells
                    .filterIsInstance<MonthCellUiModel.Day>()
                    .all { it.stickers.isEmpty() },
            )
        } finally {
            vm.close()
        }
    }
}
