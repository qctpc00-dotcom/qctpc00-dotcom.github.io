package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarYearType
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * 1.4-UNIT-002: ทดสอบการพลิกเดือน, คืนเดือนปัจจุบันอัตโนมัติหลังไม่แตะ 2 นาที (A9),
 * เที่ยงคืนย้าย today-mark / พลิกเดือน (รวมการรอจนยกปากกาผ่าน isDrawingInProgress),
 * และดึงอัปเดตวันหยุดแบบเงียบโดยไม่แสดงข้อความผิดพลาดเมื่อออฟไลน์
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModelTest {

    private class StubHolidayProvider(
        private val holidays: MutableMap<LocalDate, ResolvedHoliday> = mutableMapOf(),
        private val statuses: MutableMap<Int, HolidayYearStatus> = mutableMapOf(2569 to HolidayYearStatus.COMPLETE, 2570 to HolidayYearStatus.PARTIAL),
        private val extraYearTypes: MutableList<ThaiYearTypeEntry> = mutableListOf(),
        private val onRefresh: (Instant) -> HolidayRefreshResult = { HolidayRefreshResult.Offline("offline") },
    ) : HolidayDataProvider {
        var refreshCallCount: Int = 0
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = holidays[date]
        override fun yearStatus(beYear: Int): HolidayYearStatus = statuses[beYear] ?: HolidayYearStatus.MISSING
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = extraYearTypes.toList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult {
            refreshCallCount++
            return onRefresh(now)
        }
    }

    @Test
    fun navigationAndReturnToToday_updatesDisplayedMonthAndDirection() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 3))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.isCurrentMonth)

            vm.goToNextMonth()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
            assertFalse(vm.uiState.value.isCurrentMonth)
            assertEquals(MonthNavigationDirection.NEXT, vm.uiState.value.navigationDirection)

            vm.goToPreviousMonth()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.isCurrentMonth)
            assertEquals(MonthNavigationDirection.PREVIOUS, vm.uiState.value.navigationDirection)

            vm.goToPreviousMonth()
            assertEquals(YearMonth.of(2026, 11), vm.uiState.value.displayedMonth)
            vm.returnToToday()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertEquals(MonthNavigationDirection.NEXT, vm.uiState.value.navigationDirection)
        } finally {
            vm.close()
        }
    }

    @Test
    fun autoReturnsToCurrentMonthAfterTwoMinutesIdle() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.goToNextMonth()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)

            // ผ่านไป 119 วินาที ยังต้องอยู่เดือนมกราคม
            clock.advanceBy(119_000L)
            advanceTimeBy(119_000L)
            runCurrent()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)

            // ครบ 120 วินาที ต้องกลับเดือนปัจจุบันเอง
            clock.advanceBy(1_000L)
            advanceTimeBy(1_000L)
            runCurrent()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.isCurrentMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun userInteractionResetsTwoMinuteIdleTimer() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.goToNextMonth()

            // ผ่านไป 90 วินาที แล้วมีการแตะ → ต้องนับ 120 วินาทีใหม่
            clock.advanceBy(90_000L)
            advanceTimeBy(90_000L)
            runCurrent()
            vm.onUserInteraction()

            // อีก 60 วินาที (รวม 150 วิจากตอนพลิก แต่แค่ 60 วิจากตอนแตะ) → ยังไม่กลับ
            clock.advanceBy(60_000L)
            advanceTimeBy(60_000L)
            runCurrent()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)

            // อีก 60 วินาที (ครบ 120 วิหลังแตะ) → กลับเดือนปัจจุบัน
            clock.advanceBy(60_000L)
            advanceTimeBy(60_000L)
            runCurrent()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun midnightWithinSameMonth_movesTodayMarkImmediatelyWhenNotDrawing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 3, 23, 59, 0))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(LocalDate.of(2026, 12, 3), vm.uiState.value.today)

            clock.advanceBy(60_000L)
            advanceTimeBy(60_000L)
            runCurrent()

            assertEquals(LocalDate.of(2026, 12, 4), vm.uiState.value.today)
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
            val todayCell = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .single { it.isToday }
            assertEquals(LocalDate.of(2026, 12, 4), todayCell.date)
        } finally {
            vm.close()
        }
    }

    @Test
    fun midnightMonthBoundary_flipsMonthAutomaticallyWhenViewingCurrentMonth() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 31, 23, 59, 0))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)

            clock.advanceBy(60_000L)
            advanceTimeBy(60_000L)
            runCurrent()

            assertEquals(LocalDate.of(2027, 1, 1), vm.uiState.value.today)
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.isCurrentMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun midnightRollover_waitsUntilPenLiftedWhenDrawingInProgress() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 31, 23, 59, 0))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.setDrawingInProgress(true)

            // ข้ามเที่ยงคืนขณะกำลังลากเส้นอยู่ → ห้ามย้าย today-mark หรือพลิกเดือนกลางเส้น
            clock.advanceBy(60_000L)
            advanceTimeBy(60_000L)
            runCurrent()
            assertEquals(LocalDate.of(2026, 12, 31), vm.uiState.value.today)
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)

            // ยกปากกา → ต้องอัปเดต today-mark และพลิกเข้าเดือนใหม่ทันที
            vm.setDrawingInProgress(false)
            assertEquals(LocalDate.of(2027, 1, 1), vm.uiState.value.today)
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun midnightWhileViewingAnotherMonth_updatesTodayWithoutYankingAwayImmediately() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 31, 23, 59, 30))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.goToMonth(YearMonth.of(2026, 10))
            assertEquals(YearMonth.of(2026, 10), vm.uiState.value.displayedMonth)

            // ผ่านไป 30 วิ (ข้ามเที่ยงคืน แต่ยังไม่ครบ 2 นาที) → today เป็น 2027-01-01 แต่ยังอยู่เดือน ต.ค.
            clock.advanceBy(30_000L)
            advanceTimeBy(30_000L)
            runCurrent()
            assertEquals(LocalDate.of(2027, 1, 1), vm.uiState.value.today)
            assertEquals(YearMonth.of(2026, 10), vm.uiState.value.displayedMonth)

            // ผ่านไปอีก 90 วิ (ครบ 2 นาทีจากตอนพลิก) → กลับเข้าเดือนปัจจุบันใหม่ (ม.ค. 2027)
            clock.advanceBy(90_000L)
            advanceTimeBy(90_000L)
            runCurrent()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun silentHolidayRefresh_swallowsOfflineFailureAndAppliesActiveUpdate() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 3))

        // กรณี 1: ออฟไลน์/exception → เงียบสนิท ไม่ crash ไม่มี notice error
        val offlineProvider = StubHolidayProvider(onRefresh = { throw IOException("no network") })
        val offlineVm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = offlineProvider,
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            assertEquals(1, offlineProvider.refreshCallCount)
            assertNull(offlineVm.uiState.value.noticeBarText)
        } finally {
            offlineVm.close()
        }

        // กรณี 2: refresh ได้ข้อมูลใหม่ (appliedAsActive = true) → อัปเดตหน้าจออัตโนมัติ
        val holidays = mutableMapOf<LocalDate, ResolvedHoliday>()
        val specialDate = LocalDate.of(2026, 12, 20)
        val updatingProvider = StubHolidayProvider(
            holidays = holidays,
            onRefresh = {
                holidays[specialDate] = ResolvedHoliday(
                    date = specialDate,
                    name = "วันหยุดประกาศใหม่",
                    displayLabel = "วันหยุดประกาศใหม่",
                    gov = true,
                    bank = true,
                    substitute = false,
                    source = HolidaySource.REMOTE_CACHE,
                )
                HolidayRefreshResult.Updated(dataVersion = 2026120501L, appliedAsActive = true)
            },
        )
        val updatingVm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = updatingProvider,
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            val cell = updatingVm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == specialDate }
            assertEquals("วันหยุดประกาศใหม่", cell.bottomLabelText)
            assertTrue(cell.bottomLabelIsHoliday)
        } finally {
            updatingVm.close()
        }
    }

    @Test
    fun syncWithClock_updatesTodayAndTriggersRefreshWhenIdle_defersWhenDrawing_andRestartsMidnightWatcher() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 3, 9, 0, 0))
        val provider = StubHolidayProvider()
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = provider,
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            val initialRefreshes = provider.refreshCallCount

            // 1. นาฬิกาเครื่องถูกปรับไป 23:59:30 ของวันเดิม → syncWithClock ต้องรีสตาร์ทตัวนับเที่ยงคืนใหม่
            clock.setWallDateTime(LocalDateTime.of(2026, 12, 3, 23, 59, 30))
            vm.syncWithClock()
            runCurrent()
            assertTrue("syncWithClock must re-check refreshIfStale", provider.refreshCallCount > initialRefreshes)
            assertEquals(LocalDate.of(2026, 12, 3), vm.uiState.value.today)

            // ผ่านไปแค่ 30 วิ (จากเดิมที่ต้องรอ 15 ชม.) → เที่ยงคืนทำงานทันทีเพราะ midnightJob ถูกรีสตาร์ทแล้ว
            clock.advanceBy(30_000L)
            advanceTimeBy(30_000L)
            runCurrent()
            assertEquals(LocalDate.of(2026, 12, 4), vm.uiState.value.today)

            // 2. syncWithClock ขณะกำลังวาดอยู่ → ต้องรอจนยกปากกา
            vm.setDrawingInProgress(true)
            clock.setWallDateTime(LocalDateTime.of(2027, 1, 2, 10, 0, 0))
            vm.syncWithClock()
            runCurrent()
            assertEquals(LocalDate.of(2026, 12, 4), vm.uiState.value.today)
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)

            vm.setDrawingInProgress(false)
            runCurrent()
            assertEquals(LocalDate.of(2027, 1, 2), vm.uiState.value.today)
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun autoReturn_waitsUntilPenLiftedWhenDrawingInProgress() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.goToNextMonth()
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)

            vm.setDrawingInProgress(true)
            clock.advanceBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            advanceTimeBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            runCurrent()
            // ยังไม่ดึงกลับขณะกำลังวาดเส้น
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)

            // ยกปากกา → กลับเดือนปัจจุบันทันที
            vm.setDrawingInProgress(false)
            assertEquals(YearMonth.of(2026, 12), vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun combinedMidnightAndAutoReturnWhileDrawing_appliesBothOnPenLift() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 31, 23, 59, 0))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            runCurrent()
            vm.goToMonth(YearMonth.of(2026, 10))
            vm.setDrawingInProgress(true)

            // ผ่านไป 2 นาทีเต็ม (ข้ามเที่ยงคืนสู่ 2027-01-01 และครบ 2 นาที auto-return พร้อมกัน)
            clock.advanceBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            advanceTimeBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            runCurrent()
            assertEquals(LocalDate.of(2026, 12, 31), vm.uiState.value.today)
            assertEquals(YearMonth.of(2026, 10), vm.uiState.value.displayedMonth)

            // ยกปากกา → ต้องอัปเดต today เป็น 2027-01-01 และกลับเข้าเดือนใหม่ (2027-01) ไม่ตกหล่น pendingAutoReturn
            vm.setDrawingInProgress(false)
            assertEquals(LocalDate.of(2027, 1, 1), vm.uiState.value.today)
            assertEquals(YearMonth.of(2027, 1), vm.uiState.value.displayedMonth)
            assertTrue(vm.uiState.value.isCurrentMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun silentHolidayRefresh_rebuildsCalendarEngineWithAdditionalThaiYearTypes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2030, 10, 15))
        val extraYearTypes = mutableListOf<ThaiYearTypeEntry>()
        val provider = StubHolidayProvider(
            extraYearTypes = extraYearTypes,
            onRefresh = {
                extraYearTypes.clear()
                extraYearTypes.addAll(
                    listOf(
                        ThaiYearTypeEntry(2571, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
                        ThaiYearTypeEntry(2572, ThaiLunarYearType.ATHIKAMAT, ThaiLunarDataStatus.PROJECTED),
                        ThaiYearTypeEntry(2573, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
                    ),
                )
                HolidayRefreshResult.Updated(dataVersion = 2030010101L, appliedAsActive = true)
            },
        )
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = provider,
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            // ก่อน refresh: ตารางเริ่มต้นของ CalendarEngine ยังไม่มีปี พ.ศ. 2573 → lunarText เป็น null
            val beforeDay = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == LocalDate.of(2030, 10, 15) }
            assertNull(beforeDay.lunarText)

            // หลัง refresh เสร็จ: CalendarEngine ถูกสร้างใหม่พร้อม additionalThaiYearTypes → lunarText แสดงครบ
            runCurrent()
            val afterDay = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == LocalDate.of(2030, 10, 15) }
            assertTrue("Expected lunarText populated after refresh", afterDay.lunarText != null)
        } finally {
            vm.close()
        }
    }

    @Test
    fun setShowChineseCalendar_togglesChineseVisibilityImmediately() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 3))
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
        )
        try {
            assertTrue(vm.uiState.value.showChineseCalendar)
            assertEquals("十二月", vm.uiState.value.chineseSolarMonth)

            vm.setShowChineseCalendar(false)
            assertFalse(vm.uiState.value.showChineseCalendar)
            assertNull(vm.uiState.value.chineseSolarMonth)
            assertNull(vm.uiState.value.chineseZodiac)

            vm.setShowChineseCalendar(true)
            assertTrue(vm.uiState.value.showChineseCalendar)
            assertEquals("十二月", vm.uiState.value.chineseSolarMonth)
        } finally {
            vm.close()
        }
    }
}
