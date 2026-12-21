package com.thaicalendar.desk.settings

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.month.DayNumberTone
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.HolidayEditResult
import com.thaicalendar.desk.month.HolidayEditorRowStatus
import com.thaicalendar.desk.month.HolidayEditorRows
import com.thaicalendar.desk.month.HolidayRepositoryDataProvider
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.RemoteFetchResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.LocalDate
import java.time.YearMonth

/**
 * Story 9 improve: แก้วันหยุดจากหน้าการตั้งค่า → วันหยุด ผ่าน [MonthViewModel] (ครอบ I/O Matrix ของ spec-9-holiday-editor)
 * ใช้ [HolidayRepository] จริงบนโฟลเดอร์ชั่วคราว + ชุดข้อมูลฝังในแอป (ปี 2569 ครบ)
 */
class MonthViewModelHolidayEditTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val oct14 = LocalDate.of(2026, 10, 14) // พุธ ไม่ใช่วันหยุดในข้อมูลกลาง
    private val dec10 = LocalDate.of(2026, 12, 10) // พฤหัส วันรัฐธรรมนูญ (ข้อมูลกลาง)

    private fun newRepo(
        dir: Path,
        fetcher: (String, String?) -> RemoteFetchResponse = { _, _ -> RemoteFetchResponse.Offline("test offline") },
    ) = HolidayRepository(storageDir = dir, fetcher = fetcher)

    private fun newVm(provider: HolidayDataProvider, month: YearMonth) = MonthViewModel(
        calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
        holidayProvider = provider,
        clock = FakeAppClock(LocalDate.of(2026, 12, 6)),
        inkRepository = NoOpInkRepository,
        mainDispatcher = Dispatchers.Unconfined,
        ioDispatcher = Dispatchers.Unconfined,
        initialDisplayedMonth = month,
    )

    private fun MonthViewModel.cell(date: LocalDate): MonthCellUiModel.Day =
        uiState.value.cells.filterIsInstance<MonthCellUiModel.Day>().first { it.date == date }

    @Test
    fun add_userHoliday_showsInListAsUserAdded_andMonthTurnsRed() = runBlocking {
        val dir = tempFolder.newFolder().toPath()
        val vm = newVm(HolidayRepositoryDataProvider(newRepo(dir)), YearMonth.of(2026, 10))
        try {
            assertEquals(DayNumberTone.WEEKDAY_NAVY, vm.cell(oct14).numberTone)

            val result = vm.upsertHoliday(oct14, "  หยุดพิเศษ  ", gov = true, bank = true)
            assertEquals(HolidayEditResult.Success, result)

            val row = vm.holidayEditorYear(2026).rows.single { it.date == oct14 }
            assertEquals("หยุดพิเศษ", row.name)
            assertEquals(HolidayEditorRowStatus.USER_ADDED, row.status)
            assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, vm.cell(oct14).numberTone)
            assertEquals("หยุดพิเศษ", vm.cell(oct14).bottomLabelText)
        } finally {
            vm.close()
        }

        // AC: ปิดแอปแล้วเปิดใหม่ (repository ใหม่บนโฟลเดอร์เดิม) วันหยุดยังอยู่
        val reopened = newVm(HolidayRepositoryDataProvider(newRepo(dir)), YearMonth.of(2026, 10))
        try {
            assertEquals(HolidayEditorRowStatus.USER_ADDED, reopened.holidayEditorYear(2026).rows.single { it.date == oct14 }.status)
            assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, reopened.cell(oct14).numberTone)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun disable_thenReset_baseHoliday() = runBlocking {
        val vm = newVm(HolidayRepositoryDataProvider(newRepo(tempFolder.newFolder().toPath())), YearMonth.of(2026, 12))
        try {
            val baseRow = vm.holidayEditorYear(2026).rows.single { it.date == dec10 }
            assertEquals(HolidayEditorRowStatus.BASE, baseRow.status)
            assertTrue(baseRow.canDisable)
            assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, vm.cell(dec10).numberTone)

            assertEquals(HolidayEditResult.Success, vm.disableHoliday(dec10))
            val disabledRow = vm.holidayEditorYear(2026).rows.single { it.date == dec10 }
            assertEquals(HolidayEditorRowStatus.DISABLED, disabledRow.status)
            assertEquals(baseRow.name, disabledRow.name)
            assertTrue(disabledRow.canResetToBase)
            assertEquals(DayNumberTone.WEEKDAY_NAVY, vm.cell(dec10).numberTone)
            assertNull(vm.cell(dec10).bottomLabelText)

            assertEquals(HolidayEditResult.Success, vm.resetHoliday(dec10))
            assertEquals(baseRow, vm.holidayEditorYear(2026).rows.single { it.date == dec10 })
            assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, vm.cell(dec10).numberTone)
        } finally {
            vm.close()
        }
    }

    @Test
    fun edit_toBankOnly_keepsFlagAndShowsPlainName() = runBlocking {
        val vm = newVm(HolidayRepositoryDataProvider(newRepo(tempFolder.newFolder().toPath())), YearMonth.of(2026, 12))
        try {
            val name = vm.holidayEditorYear(2026).rows.single { it.date == dec10 }.name
            assertEquals(HolidayEditResult.Success, vm.upsertHoliday(dec10, name, gov = false, bank = true))

            val row = vm.holidayEditorYear(2026).rows.single { it.date == dec10 }
            assertEquals(HolidayEditorRowStatus.EDITED, row.status)
            assertTrue(row.canResetToBase)
            assertTrue(!row.gov && row.bank)
            assertEquals(name, vm.cell(dec10).bottomLabelText)
        } finally {
            vm.close()
        }
    }

    @Test
    fun edit_substituteBaseHoliday_keepsSubstituteFlag() = runBlocking {
        val repo = newRepo(tempFolder.newFolder().toPath())
        val vm = newVm(HolidayRepositoryDataProvider(repo), YearMonth.of(2026, 12))
        val dec7 = LocalDate.of(2026, 12, 7)
        try {
            assertTrue(repo.baseHolidayOn(dec7)!!.substitute)
            assertEquals(HolidayEditResult.Success, vm.upsertHoliday(dec7, "ชดเชยวันพ่อ", gov = true, bank = true))
            assertTrue(repo.holidayOn(dec7)!!.substitute)
        } finally {
            vm.close()
        }
    }

    @Test
    fun invalid_blankOrTooLongName_isRejectedWithoutWriting() = runBlocking {
        val vm = newVm(HolidayRepositoryDataProvider(newRepo(tempFolder.newFolder().toPath())), YearMonth.of(2026, 10))
        try {
            assertEquals(HolidayEditResult.Invalid(HolidayEditorRows.ERROR_NAME_BLANK), vm.upsertHoliday(oct14, "   ", true, true))
            assertEquals(
                HolidayEditResult.Invalid(HolidayEditorRows.ERROR_NAME_TOO_LONG),
                vm.upsertHoliday(oct14, "ก".repeat(41), true, true),
            )
            assertTrue(vm.holidayEditorYear(2026).rows.none { it.date == oct14 })
            assertEquals(DayNumberTone.WEEKDAY_NAVY, vm.cell(oct14).numberTone)
        } finally {
            vm.close()
        }
    }

    @Test
    fun validate_rules() {
        assertEquals(HolidayEditorRows.ERROR_NAME_BLANK, HolidayEditorRows.validate("  "))
        assertEquals(HolidayEditorRows.ERROR_NAME_TOO_LONG, HolidayEditorRows.validate("ก".repeat(41)))
        assertNull(HolidayEditorRows.validate("  " + "ก".repeat(40) + "  "))
        assertNull(HolidayEditorRows.validate("หยุด"))
    }

    @Test
    fun refreshAfterDisable_keepsHolidayDisabled() = runBlocking {
        val bundledJson = HolidayRepository::class.java
            .getResourceAsStream(HolidayRepository.BUNDLED_RESOURCE_PATH)!!
            .use { it.readBytes().toString(StandardCharsets.UTF_8) }
        val bundledVersion = HolidayRepository.loadBundledCatalog().dataVersion
        val newerJson = bundledJson.replaceFirst("\"dataVersion\": $bundledVersion", "\"dataVersion\": ${bundledVersion + 1}")
        val repo = newRepo(tempFolder.newFolder().toPath()) { _, _ -> RemoteFetchResponse.Success(newerJson, "etag-1") }
        val vm = newVm(HolidayRepositoryDataProvider(repo), YearMonth.of(2026, 12))
        try {
            assertEquals(HolidayEditResult.Success, vm.disableHoliday(dec10))
            val refresh = vm.refreshHolidaysNow()
            assertTrue(refresh is HolidayRefreshResult.Updated && refresh.appliedAsActive)

            assertEquals(HolidayEditorRowStatus.DISABLED, vm.holidayEditorYear(2026).rows.single { it.date == dec10 }.status)
            assertEquals(DayNumberTone.WEEKDAY_NAVY, vm.cell(dec10).numberTone)
        } finally {
            vm.close()
        }
    }

    @Test
    fun writeFailure_returnsFailure_andLeavesListAndMonthUnchanged() = runBlocking {
        val real = HolidayRepositoryDataProvider(newRepo(tempFolder.newFolder().toPath()))
        val failing = object : HolidayDataProvider by real {
            override fun upsertHolidayOverride(date: LocalDate, name: String, gov: Boolean, bank: Boolean) {
                throw IOException("disk full")
            }

            override fun disableHoliday(date: LocalDate) {
                throw IOException("disk full")
            }
        }
        val vm = newVm(failing, YearMonth.of(2026, 12))
        try {
            val before = vm.holidayEditorYear(2026)
            val stateBefore = vm.uiState.value

            assertTrue(vm.upsertHoliday(LocalDate.of(2026, 12, 14), "หยุดพิเศษ", true, true) is HolidayEditResult.Failure)
            assertTrue(vm.disableHoliday(dec10) is HolidayEditResult.Failure)

            assertEquals(before, vm.holidayEditorYear(2026))
            assertEquals(stateBefore, vm.uiState.value)
            assertEquals(DayNumberTone.HOLIDAY_OR_SUNDAY_RED, vm.cell(dec10).numberTone)
        } finally {
            vm.close()
        }
    }

    @Test
    fun yearWithoutData_hasNoBaseData_butUserCanStillAdd() = runBlocking {
        val vm = newVm(HolidayRepositoryDataProvider(newRepo(tempFolder.newFolder().toPath())), YearMonth.of(2026, 12))
        try {
            val empty = vm.holidayEditorYear(2028)
            assertEquals(false, empty.hasBaseData)
            assertTrue(empty.rows.isEmpty())
            assertEquals("ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑", HolidayEditorRows.missingYearText(2028))

            val date = LocalDate.of(2028, 3, 1)
            assertEquals(HolidayEditResult.Success, vm.upsertHoliday(date, "หยุดบ้าน", true, true))
            assertEquals(HolidayEditorRowStatus.USER_ADDED, vm.holidayEditorYear(2028).rows.single().status)
            assertTrue(vm.holidayEditorYear(2028).rows.single().canDelete)

            assertEquals(HolidayEditResult.Success, vm.resetHoliday(date))
            assertTrue(vm.holidayEditorYear(2028).rows.isEmpty())
        } finally {
            vm.close()
        }
    }

    @Test
    fun formatting_thaiDateAndYear() {
        assertEquals("ศ. ๕ ธ.ค.", HolidayEditorRows.thaiShortDate(LocalDate.of(2025, 12, 5)))
        assertEquals("ปี ๒๕๖๙", HolidayEditorRows.thaiYearTitle(2026))
    }
}
