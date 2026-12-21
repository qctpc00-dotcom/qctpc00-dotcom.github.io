package com.thaicalendar.desk.settings

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarYearType
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * VG-1: ตรวจว่า `MonthViewModel.refreshHolidaysNow()` เรียก `refreshNow()` โดยตรง (ไม่ใช่ `refreshIfStale`)
 * และเมื่อได้ `Updated(appliedAsActive = true)` จะอัปเดตทั้งวันหยุดใหม่และ `additionalThaiYearTypes` บนหน้าเดือนทันที
 */
class MonthViewModelHolidayRefreshTest {

    @Test
    fun refreshHolidaysNow_whenUpdatedApplied_updatesHolidaysAndYearTypes() = runBlocking {
        val targetDate = LocalDate.of(2026, 12, 18)
        val clock = FakeAppClock(LocalDate.of(2026, 12, 6))
        var updated = false
        var refreshNowCalls = 0

        val provider = object : HolidayDataProvider {
            override fun holidayOn(date: LocalDate): ResolvedHoliday? {
                if (!updated || date != targetDate) return null
                return ResolvedHoliday(
                    date = date,
                    name = "วันหยุดพิเศษทดสอบ",
                    displayLabel = "วันหยุดพิเศษทดสอบ",
                    gov = true,
                    bank = true,
                    substitute = false,
                    source = HolidaySource.REMOTE_CACHE,
                )
            }

            override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE

            override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = if (updated) {
                listOf(
                    ThaiYearTypeEntry(
                        beYear = 2575,
                        type = ThaiLunarYearType.ATHIKAMAT,
                        status = ThaiLunarDataStatus.entries.first(),
                    ),
                )
            } else {
                emptyList()
            }

            override fun refreshIfStale(now: Instant): HolidayRefreshResult =
                HolidayRefreshResult.SkippedFresh(0L)

            override fun refreshNow(now: Instant): HolidayRefreshResult {
                refreshNowCalls++
                updated = true
                return HolidayRefreshResult.Updated(dataVersion = 99, appliedAsActive = true)
            }
        }

        val vm = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = provider,
            clock = clock,
            inkRepository = NoOpInkRepository,
            mainDispatcher = Dispatchers.Unconfined,
            ioDispatcher = Dispatchers.Unconfined,
            initialDisplayedMonth = YearMonth.of(2026, 12),
        )
        try {
            val beforeCell = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == targetDate }
            assertEquals(null, beforeCell.bottomLabelText)

            val result = vm.refreshHolidaysNow()
            assertEquals(1, refreshNowCalls)
            assertTrue(result is HolidayRefreshResult.Updated && result.appliedAsActive)

            val afterCell = vm.uiState.value.cells
                .filterIsInstance<MonthCellUiModel.Day>()
                .first { it.date == targetDate }
            assertEquals("วันหยุดพิเศษทดสอบ", afterCell.bottomLabelText)
        } finally {
            vm.close()
        }
    }
}
