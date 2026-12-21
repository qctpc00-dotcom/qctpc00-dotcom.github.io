package com.thaicalendar.desk.month

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkStoreRepository
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.inkstore.InkStore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/**
 * Story 20 (CAP-12): ตรวจการแปะ ตั้งวนซ้ำ สลับเตือน และลบสติ๊กเกอร์ใน `day-sheet` เชื่อม `InkStore` จริง (Room v3)
 * - แปะ "จ่ายค่าไฟ" รายเดือนวันที่ 5 -> แสดงในคอลัมน์ซ้ายและบนหน้าเดือนของเดือนถัดไป
 * - แปะวันที่ 31 รายเดือน -> แสดงในวันสิ้นเดือน (28 ก.พ.) และกด "ลบเฉพาะวันนี้" ซ่อนเฉพาะเดือนเดียวโดยเดือนอื่นยังอยู่ครบ
 *   และกด "หยุดวนซ้ำตั้งแต่วันนี้ไป" หยุดอนาคตโดยคงประวัติเดือนก่อนหน้าไว้
 * - ดวง "เฉพาะวันนี้": แปะซ้ำเปิดหน้าจัดการแทน, สลับสวิตช์ "เตือนนัดนี้" (ไอคอนกระดิ่งเปลี่ยนทันที), และลบด้วยปุ่ม "ลบสติ๊กเกอร์นี้"
 */
@RunWith(AndroidJUnit4::class)
class DaySheetStickerScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val engine = CalendarEngine()
    private val emptyHolidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun fixedClock(today: LocalDate): AppClock = object : AppClock {
        override fun today(): LocalDate = today
        override fun epochMillis(): Long = 1_796_500_000_000L
        override fun elapsedRealtimeMillis(): Long = 30_000L
        override fun millisUntilNextMidnight(): Long = 86_400_000L
    }

    private fun newTempStore(): Pair<InkStore, File> {
        val dir = File(context.cacheDir, "sticker-ui-test-${UUID.randomUUID()}").apply { mkdirs() }
        val store = InkStore(context = context, dbFile = File(dir, "ink.db"))
        return store to dir
    }

    @Test
    fun placeMonthlyElectricBillOnDay5_showsInDaySheetAndSubsequentMonths() {
        val (store, dir) = newTempStore()
        val dec5 = LocalDate.of(2026, 12, 5)
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
            clock = fixedClock(dec5),
            inkRepository = InkStoreRepository(store),
            initialDisplayedMonth = YearMonth.of(2026, 12),
            toolPreferences = InMemoryToolPreferences(),
        )

        try {
            rule.setContent {
                Box(Modifier.requiredSize(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()

            rule.runOnIdle { vm.openDaySheet(dec5) }
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertIsDisplayed()

            // กด "+ แปะสติ๊กเกอร์" -> เลือก "ทุกเดือน" -> แตะ "จ่ายค่าไฟ"
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).assertIsDisplayed().performClick()
            rule.onNodeWithTag(MonthTags.STICKER_PICKER_PANEL).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.stickerRecurrenceOption(StickerRecurrence.NONE)).assertIsSelected()
            rule.onNodeWithTag(MonthTags.STICKER_PICKER_REMIND_TOGGLE).assertIsOn()

            rule.onNodeWithTag(MonthTags.stickerRecurrenceOption(StickerRecurrence.MONTHLY)).performClick()
            rule.onNodeWithTag(MonthTags.stickerRecurrenceOption(StickerRecurrence.MONTHLY)).assertIsSelected()
            rule.onNodeWithTag(MonthTags.stickerTypeButton(StickerType.ELECTRIC_BILL)).performClick()

            // ปิดแผงกลับสู่แผ่นเขียนทันที และคอลัมน์ซ้ายแสดงชิป "จ่ายค่าไฟ · ทุกเดือน" พร้อมไอคอนกระดิ่ง
            rule.onNodeWithTag(MonthTags.STICKER_PICKER_PANEL).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_PAD).assertIsDisplayed()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.any { it.type == StickerType.ELECTRIC_BILL } == true
            }
            rule.onNodeWithTag(MonthTags.daySheetStickerChip(StickerType.ELECTRIC_BILL))
                .assertIsDisplayed()
                .assertTextContains("จ่ายค่าไฟ · ทุกเดือน", substring = true)
            rule.onNodeWithTag(MonthTags.daySheetStickerBell(StickerType.ELECTRIC_BILL), useUnmergedTree = true)
                .assertIsDisplayed()

            // ย่อกลับหน้าเดือน -> ช่องวันที่ 5 แสดงชิป "ค่าไฟ" และพลิกไปเดือนถัดไปก็มีชิปวันที่ 5
            rule.onNodeWithTag(MonthTags.DAY_SHEET_COLLAPSE_BTN).performClick()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertDoesNotExist()

            val decChip = rule.onNodeWithTag(
                MonthTags.dayStickerChip(dec5, StickerType.ELECTRIC_BILL),
                useUnmergedTree = true,
            ).assertIsDisplayed().fetchSemanticsNode()
            assertEquals("ค่าไฟ", decChip.config[StickerChipLabelKey])

            rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
            val jan5 = LocalDate.of(2027, 1, 5)
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.displayedMonth == YearMonth.of(2027, 1) &&
                    vm.uiState.value.cells.any {
                        it is MonthCellUiModel.Day && it.date == jan5 && it.stickers.isNotEmpty()
                    }
            }
            rule.onNodeWithTag(
                MonthTags.dayStickerChip(jan5, StickerType.ELECTRIC_BILL),
                useUnmergedTree = true,
            ).assertIsDisplayed()
        } finally {
            vm.close()
            store.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun monthlyOnJan31_clampsToFeb28_skipTodayKeepsOtherMonths_andStopSeriesPreservesHistory() {
        val (store, dir) = newTempStore()
        val jan31 = LocalDate.of(2027, 1, 31)
        val feb28 = LocalDate.of(2027, 2, 28)
        val mar31 = LocalDate.of(2027, 3, 31)
        val apr30 = LocalDate.of(2027, 4, 30)

        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
            clock = fixedClock(jan31),
            inkRepository = InkStoreRepository(store),
            initialDisplayedMonth = YearMonth.of(2027, 1),
            toolPreferences = InMemoryToolPreferences(),
        )

        try {
            rule.setContent {
                Box(Modifier.requiredSize(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()

            // แปะ "จ่ายบิล" วันที่ 31 ม.ค. 2027 แบบทุกเดือน
            rule.runOnIdle { vm.openDaySheet(jan31) }
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).performClick()
            rule.onNodeWithTag(MonthTags.stickerRecurrenceOption(StickerRecurrence.MONTHLY)).performClick()
            rule.onNodeWithTag(MonthTags.stickerTypeButton(StickerType.GENERAL_BILL)).performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.isNotEmpty() == true
            }
            rule.onNodeWithTag(MonthTags.DAY_SHEET_COLLAPSE_BTN).performClick()

            // พลิกไป ก.พ. 2027 -> แสดงในวันสิ้นเดือน 28 ก.พ.
            rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.displayedMonth == YearMonth.of(2027, 2) &&
                    vm.uiState.value.cells.any {
                        it is MonthCellUiModel.Day && it.date == feb28 && it.stickers.isNotEmpty()
                    }
            }
            rule.onNodeWithTag(MonthTags.dayStickerChip(feb28, StickerType.GENERAL_BILL), useUnmergedTree = true)
                .assertIsDisplayed()

            // เปิด 28 ก.พ. -> แตะชิป -> กด "ลบเฉพาะวันนี้"
            rule.runOnIdle { vm.openDaySheet(feb28) }
            rule.onNodeWithTag(MonthTags.daySheetStickerChip(StickerType.GENERAL_BILL)).performClick()
            rule.onNodeWithTag(MonthTags.STICKER_MANAGE_PANEL).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.STICKER_DELETE_SINGLE_BTN).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.STICKER_STOP_SERIES_BTN).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.STICKER_SKIP_TODAY_BTN).assertIsDisplayed().performClick()

            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.isEmpty() == true
            }
            rule.onNodeWithTag(MonthTags.DAY_SHEET_COLLAPSE_BTN).performClick()
            rule.onNodeWithTag(MonthTags.dayStickerChip(feb28, StickerType.GENERAL_BILL), useUnmergedTree = true)
                .assertDoesNotExist()

            // พลิกไป มี.ค. 2027 -> 31 มี.ค. ยังอยู่ครบ แล้วกด "หยุดวนซ้ำตั้งแต่วันนี้ไป"
            rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.displayedMonth == YearMonth.of(2027, 3) &&
                    vm.uiState.value.cells.any {
                        it is MonthCellUiModel.Day && it.date == mar31 && it.stickers.isNotEmpty()
                    }
            }
            rule.runOnIdle { vm.openDaySheet(mar31) }
            rule.onNodeWithTag(MonthTags.daySheetStickerChip(StickerType.GENERAL_BILL)).performClick()
            rule.onNodeWithTag(MonthTags.STICKER_STOP_SERIES_BTN).performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.isEmpty() == true
            }
            rule.onNodeWithTag(MonthTags.DAY_SHEET_COLLAPSE_BTN).performClick()
            rule.onNodeWithTag(MonthTags.dayStickerChip(mar31, StickerType.GENERAL_BILL), useUnmergedTree = true)
                .assertDoesNotExist()

            // เม.ย. 2027 (อนาคต) ไม่มีสติ๊กเกอร์แล้ว แต่ ม.ค. 2027 (ประวัติเดิม) ยังอยู่ครบ
            rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.displayedMonth == YearMonth.of(2027, 4)
            }
            rule.onNodeWithTag(MonthTags.dayStickerChip(apr30, StickerType.GENERAL_BILL), useUnmergedTree = true)
                .assertDoesNotExist()

            rule.runOnIdle { vm.goToMonth(YearMonth.of(2027, 1)) }
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.displayedMonth == YearMonth.of(2027, 1) &&
                    vm.uiState.value.cells.any {
                        it is MonthCellUiModel.Day && it.date == jan31 && it.stickers.isNotEmpty()
                    }
            }
            rule.onNodeWithTag(MonthTags.dayStickerChip(jan31, StickerType.GENERAL_BILL), useUnmergedTree = true)
                .assertIsDisplayed()
        } finally {
            vm.close()
            store.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun singleDaySticker_alreadyPlacedRedirectsToManage_togglesRemind_andDeletesSingle() {
        val (store, dir) = newTempStore()
        val dec18 = LocalDate.of(2026, 12, 18)
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
            clock = fixedClock(dec18),
            inkRepository = InkStoreRepository(store),
            initialDisplayedMonth = YearMonth.of(2026, 12),
            toolPreferences = InMemoryToolPreferences(),
        )

        try {
            rule.setContent {
                Box(Modifier.requiredSize(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()

            rule.runOnIdle { vm.openDaySheet(dec18) }
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).performClick()
            // กด "กลับแผ่นเขียน" ต้องปิดเฉพาะแผงแปะสติ๊กเกอร์ โดยยังอยู่ใน day-sheet
            rule.onNodeWithTag(MonthTags.STICKER_PANEL_BACK_BTN).assertIsDisplayed().performClick()
            rule.onNodeWithTag(MonthTags.STICKER_PICKER_PANEL).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_PAD).assertIsDisplayed()

            // เปิดแผงใหม่ แปะ "ใส่บาตร" แบบ "ทุกปี" และแปะ "หาหมอ" แบบ "เฉพาะวันนี้"
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).performClick()
            rule.onNodeWithTag(MonthTags.stickerRecurrenceOption(StickerRecurrence.YEARLY)).performClick()
            rule.onNodeWithTag(MonthTags.stickerTypeButton(StickerType.ALMS)).performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.any { it.type == StickerType.ALMS } == true
            }
            rule.onNodeWithTag(MonthTags.daySheetStickerChip(StickerType.ALMS))
                .assertIsDisplayed()
                .assertTextContains("ใส่บาตร · ทุกปี", substring = true)

            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).performClick()
            rule.onNodeWithTag(MonthTags.stickerTypeButton(StickerType.DOCTOR)).performClick()

            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.any { it.type == StickerType.DOCTOR } == true
            }
            rule.onNodeWithTag(MonthTags.daySheetStickerBell(StickerType.DOCTOR), useUnmergedTree = true)
                .assertIsDisplayed()

            // เปิดแผงแปะอีกครั้ง -> ปุ่ม "หาหมอ" แสดง "แปะแล้ว" และแตะแล้วพาไปหน้าจัดการแทนการแปะซ้ำ
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).performClick()
            rule.onNodeWithTag(MonthTags.stickerTypeButton(StickerType.DOCTOR))
                .assertIsDisplayed()
                .assertTextContains("แปะแล้ว", substring = true)
                .performClick()

            rule.onNodeWithTag(MonthTags.STICKER_MANAGE_PANEL).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.STICKER_MANAGE_REMIND_TOGGLE).assertIsOn().performClick()
            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers
                    ?.firstOrNull { it.type == StickerType.DOCTOR }?.isRemindEnabled == false
            }
            rule.onNodeWithTag(MonthTags.STICKER_MANAGE_REMIND_TOGGLE).assertIsOff()
            rule.onNodeWithTag(MonthTags.daySheetStickerBell(StickerType.DOCTOR), useUnmergedTree = true)
                .assertDoesNotExist()

            // ดวง "เฉพาะวันนี้" มีเฉพาะปุ่ม "ลบสติ๊กเกอร์นี้" ปุ่มเดียว
            rule.onNodeWithTag(MonthTags.STICKER_SKIP_TODAY_BTN).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.STICKER_STOP_SERIES_BTN).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.STICKER_DELETE_SINGLE_BTN).assertIsDisplayed().performClick()

            rule.waitUntil(timeoutMillis = 5_000) {
                vm.uiState.value.openedDayCell?.stickers?.none { it.type == StickerType.DOCTOR } == true
            }
            rule.onNodeWithTag(MonthTags.STICKER_MANAGE_PANEL).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.DAY_SHEET_PAD).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.daySheetStickerChip(StickerType.DOCTOR)).assertDoesNotExist()
            rule.onNodeWithTag(MonthTags.daySheetStickerChip(StickerType.ALMS)).assertIsDisplayed()
        } finally {
            vm.close()
            store.close()
            dir.deleteRecursively()
        }
    }
}
