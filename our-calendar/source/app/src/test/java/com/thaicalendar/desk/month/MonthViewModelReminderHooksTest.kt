package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** 13-UNIT-003: [MonthViewModel.onHolidayDataChanged] (ตั้งเวลาเตือนใหม่) หลังแก้วันหยุดสำเร็จและหลังดึงวันหยุดแบบเงียบสำเร็จ */
class MonthViewModelReminderHooksTest {

    private open class StubProvider : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
        override fun upsertHolidayOverride(date: LocalDate, name: String, gov: Boolean, bank: Boolean) = Unit
    }

    @Test
    fun successfulHolidayEdit_firesHook() = runBlocking {
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = StubProvider(),
            clock = FakeAppClock(LocalDate.of(2026, 12, 6)),
            inkRepository = NoOpInkRepository,
            mainDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            initialDisplayedMonth = YearMonth.of(2026, 12),
        )
        val calls = AtomicInteger(0)
        vm.onHolidayDataChanged = { calls.incrementAndGet() }
        try {
            assertEquals(HolidayEditResult.Success, vm.upsertHoliday(LocalDate.of(2026, 12, 18), "หยุดพิเศษ", gov = true, bank = true))
            assertEquals(1, calls.get())
        } finally {
            vm.close()
        }
    }

    @Test
    fun successfulSilentRefresh_firesHook() {
        val release = CountDownLatch(1)
        val fired = CountDownLatch(1)
        val provider = object : StubProvider() {
            override fun refreshIfStale(now: Instant): HolidayRefreshResult {
                // รอให้เทสต์ตั้ง callback ก่อน (ดึงเงียบเริ่มตั้งแต่ init)
                release.await(5, TimeUnit.SECONDS)
                return HolidayRefreshResult.Updated(dataVersion = 99, appliedAsActive = true)
            }
        }
        val io = Executors.newSingleThreadExecutor()
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = provider,
            clock = FakeAppClock(LocalDate.of(2026, 12, 6)),
            inkRepository = NoOpInkRepository,
            mainDispatcher = Dispatchers.Unconfined,
            ioDispatcher = io.asCoroutineDispatcher(),
            initialDisplayedMonth = YearMonth.of(2026, 12),
        )
        vm.onHolidayDataChanged = { fired.countDown() }
        try {
            release.countDown()
            assertTrue("hook ต้องถูกเรียกหลังดึงเงียบสำเร็จ", fired.await(5, TimeUnit.SECONDS))
        } finally {
            vm.close()
            io.shutdownNow()
        }
    }
}
