package com.thaicalendar.desk.settings

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.app.AppRoot
import com.thaicalendar.desk.app.PIN_PAD_IDLE_TIMEOUT_MS
import com.thaicalendar.desk.app.SETTINGS_IDLE_TIMEOUT_MS
import com.thaicalendar.desk.backup.BackupDocumentStorage
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.HolidayEditorRows
import com.thaicalendar.desk.month.HolidayRepositoryDataProvider
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthTags
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.reminder.FakeReminderDeviceControls
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.RemoteFetchResponse
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StickerType
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.InkBatch
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class SettingsFlowScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private class TestAppClock(
        private var currentDate: LocalDate = LocalDate.of(2026, 11, 15),
        private var epochMs: Long = LocalDate.of(2026, 11, 15)
            .atTime(9, 0)
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli(),
        private var elapsedMs: Long = 10_000L,
    ) : AppClock {
        override fun today(): LocalDate = currentDate
        override fun epochMillis(): Long = epochMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun millisUntilNextMidnight(): Long = 12 * 3_600_000L

        fun advanceMs(deltaMs: Long) {
            epochMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private class StubHolidayProvider(
        private val refreshResult: HolidayRefreshResult = HolidayRefreshResult.Offline("offline"),
    ) : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.NotModified
        override fun refreshNow(now: Instant): HolidayRefreshResult = refreshResult
    }

    private val fastHasher = object : PinHasher {
        override fun hash(secret: String): String = "test:$secret"
        override fun verify(secret: String, encodedHash: String): Boolean = encodedHash == "test:$secret"
        private var seq = 0
        override fun generateRecoveryCode(): String {
            seq++
            return (12345670 + seq).toString()
        }
    }

    private fun enterDigits(digits: String) {
        digits.forEach { ch ->
            rule.onNodeWithTag(SettingsTags.pinDigit(ch - '0')).performClick()
        }
        rule.waitForIdle()
    }

    private fun openPinPadByHoldingMonthTitle(clock: TestAppClock) {
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput { down(center) }
        clock.advanceMs(3_100L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.PIN_PAD_ROOT).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onRoot().performTouchInput { up() }
        rule.waitForIdle()
    }

    private fun createViewModel(
        clock: AppClock,
        store: AppSettingsStore,
        refreshResult: HolidayRefreshResult = HolidayRefreshResult.Offline("offline"),
    ): MonthViewModel = MonthViewModel(
        calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
        holidayProvider = StubHolidayProvider(refreshResult),
        clock = clock,
        inkRepository = NoOpInkRepository,
        initialShowChineseCalendar = store.loadShowChineseCalendar(),
        initialDisplayedMonth = YearMonth.of(2026, 11),
    )

    @Test
    fun firstRunFlow_mismatchPin_fallbackNotice_andOneTimeHint() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore()
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = false)
        val vm = createViewModel(clock, store)
        val device = FakeReminderDeviceControls(volume = 0)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
                reminderDevice = device,
            )
        }

        // 1. ตรวจวันที่ → ถูกแล้ว
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_DATE_OK_BTN).performClick()
        rule.waitForIdle()

        // 2. ตั้ง PIN สองรอบไม่ตรง → แจ้งเตือนแล้วกลับรอบ 1
        enterDigits("1234")
        enterDigits("5678")
        rule.onNodeWithText("PIN สองครั้งไม่ตรงกัน ตั้งใหม่").assertIsDisplayed()

        // 3. ตั้ง PIN สองรอบตรง → แสดงรหัสกู้ 8 หลัก
        enterDigits("2569")
        enterDigits("2569")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.FIRST_RUN_RECOVERY_CODE).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_RECOVERY_DONE_BTN).performClick()
        rule.waitForIdle()

        // 4. ตั้งหน้าจอหลักไม่ได้ → แจ้งสั้นๆ และให้ข้ามไปหน้าเดือนได้โดยไม่บังคับตรึงหน้าจอ
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_SET_HOME_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_FALLBACK_NOTICE).assertIsDisplayed()
        rule.onNodeWithText("เครื่องนี้ตั้งเป็นหน้าจอหลักไม่ได้").assertIsDisplayed()

        rule.onNodeWithTag(SettingsTags.FIRST_RUN_FINISH_BTN).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_NEXT_BTN).performScrollTo().performClick()
        rule.waitForIdle()

        // 5. (Story 14) ลองฟังเสียงเตือน: แถบความดัง (0 → แดง) + ลองฟัง + บอกที่ปรับภายหลัง
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_TRY_CHIME_ROOT).assertIsDisplayed()
        rule.onNodeWithText("ปรับได้ภายหลังที่ การตั้งค่า → การเตือน").assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_SLIDER)
            .performSemanticsAction(SemanticsActions.SetProgress) { it(5f) }
        rule.waitForIdle()
        assertEquals(5, device.volume)
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.REMINDER_TRY_CHIME_BTN).performClick()
        rule.waitForIdle()
        assertEquals(1, device.playCount)
        // Story 15b (AC5): ค่าเริ่มต้น = เสียงพูด (AI) → ปุ่มลองฟังเล่นเสียงพูด และข้อความบอกว่าพูด
        assertEquals(listOf(ReminderSoundMode.VOICE), device.playedModes)
        rule.onNodeWithText("ปฏิทินจะพูดเตือนวันพระและวันหยุดเป็นภาษาไทย", substring = true).assertIsDisplayed()
        assertFalse(store.isFirstRunCompleted())

        // 6. จบตั้งครั้งแรก → เข้าหน้าเดือนพร้อมคำแนะนำครั้งเดียว หายเมื่อแตะจอครั้งถัดไป
        rule.onNodeWithTag(SettingsTags.FIRST_RUN_FINISH_BTN).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ONCE_HINT).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.MONTH_GRID).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ONCE_HINT).assertDoesNotExist()
        assertTrue(store.isFirstRunCompleted())
        assertTrue(store.isSettingsHintShown())
        assertTrue(device.stopCount >= 1)
        vm.close()
    }

    @Test
    fun holdMonthTitle_showsRingAt1s_cancelsAt2_5s_opensPinAt3s_andShortTapOpensPicker() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)
        val vm = createViewModel(clock, store)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // แตะสั้นชื่อเดือน → ยังเปิดหน้าต่างเลือกปี/เดือนเหมือนเดิม
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_YEAR_PICKER_DIALOG).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.PICKER_CLOSE_BTN).performClick()
        rule.waitForIdle()

        // แตะค้าง 1.5 วิ → ขึ้นวงแหวน + ข้อความ, ปล่อยที่ 2.5 วิ → ยกเลิกไม่เปิด pin-pad
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput {
            down(center)
        }
        clock.advanceMs(1_500L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_HOLD_RING).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_HOLD_HINT).assertIsDisplayed()

        clock.advanceMs(1_000L) // รวม 2.5 วิ
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput {
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_HOLD_RING).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.PIN_PAD_ROOT).assertDoesNotExist()

        // แตะค้างครบ 3 วิ → เปิด pin-pad
        openPinPadByHoldingMonthTitle(clock)
        rule.onNodeWithTag(SettingsTags.PIN_PAD_ROOT).assertIsDisplayed()
        vm.close()
    }

    @Test
    fun pinPad_backNeverBypasses_lockoutWorks_and30sIdleReturnsToMonth() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)
        val vm = createViewModel(clock, store)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // Back บนหน้าเดือน (ไม่มี day-sheet) ไม่ทำอะไร ยังอยู่หน้าเดือน
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()

        // เปิด pin-pad
        openPinPadByHoldingMonthTitle(clock)

        // Back ใน pin-pad กลับหน้าเดือน ไม่ผ่าน PIN
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROOT).assertDoesNotExist()

        // เปิด pin-pad อีกครั้ง → ผิด 1 ครั้งเห็นข้อความ → ผิดครบ 5 ครั้งพัก 60 วินาที
        openPinPadByHoldingMonthTitle(clock)

        enterDigits("9999")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithText("PIN ไม่ถูก ลองอีกครั้ง").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        repeat(4) {
            enterDigits("9999")
            rule.waitForIdle()
        }
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.PIN_PAD_LOCKOUT_TEXT).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // ไม่แตะ 30 วินาที → กลับหน้าเดือนเอง
        clock.advanceMs(PIN_PAD_IDLE_TIMEOUT_MS + 1_000L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.PIN_PAD_ROOT).assertDoesNotExist()
        vm.close()
    }

    @Test
    fun settings_chineseSwitchPersists_holidaysOfflineMessage_and2MinIdleReturnsToMonth() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(
            pin = "1234",
            showChineseCalendar = true,
            hasher = fastHasher,
        )
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = false)
        val vm = createViewModel(clock, store, HolidayRefreshResult.Offline("offline"))

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // เปิด pin-pad แล้วใส่ PIN ถูก
        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_ROOT).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // สวิตช์วันจีนเปิดเป็นค่าเริ่มต้น → ปิดแล้วเก็บถาวรและมีผลทันทีกับ MonthViewModel
        rule.onNodeWithTag(SettingsTags.SETTINGS_SWITCH_CHINESE).assertIsOn()
        rule.onNodeWithTag(SettingsTags.SETTINGS_SWITCH_CHINESE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_SWITCH_CHINESE).assertIsOff()
        assertFalse(store.loadShowChineseCalendar())
        assertFalse(vm.uiState.value.showChineseCalendar)

        // หน้าย่อยวันหยุด → ออฟไลน์แสดงข้อความตามสเปก
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_HOLIDAYS).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_REFRESH_BTN).performScrollTo().performClick()
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithText("ยังดึงข้อมูลไม่ได้ ลองใหม่เมื่อต่ออินเทอร์เน็ต").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // ไม่แตะ 2 นาทีในการตั้งค่า → กลับหน้าเดือนเอง
        clock.advanceMs(SETTINGS_IDLE_TIMEOUT_MS + 1_000L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROOT).assertDoesNotExist()
        vm.close()
    }

    /** 14-INT-004: AppRoot ต่อหน้าการเตือน — แก้ค่าแล้วตั้งเวลาใหม่ทันที, Back จากหน้าความพร้อมกลับหน้าการเตือน แล้วหน้าหลัก */
    @Test
    fun reminders_toggleReschedulesImmediately_andSystemBackFromReadinessGoesUpOneLevel() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val vm = createViewModel(clock, store)
        val reasons = mutableListOf<String>()

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = FakeKioskController(defaultLauncher = false),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
                onRequestReminderReschedule = { reasons += it },
                reminderDevice = FakeReminderDeviceControls(),
            )
        }

        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDERS_ROOT).assertIsDisplayed()

        // แก้ค่า → ตั้งเวลาใหม่ทันที (ยังไม่ออกจากการตั้งค่า)
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_WAN_PHRA).performClick()
        rule.waitForIdle()
        assertTrue(reasons.toString(), "reminder-settings" in reasons)
        assertFalse("settings-exit" in reasons)
        assertFalse(store.loadReminderSettings().wanPhraOn)

        // ความพร้อม → Back ระบบ → หน้าการเตือน → Back → หน้าหลักการตั้งค่า
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_ROW).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.READINESS_ROOT).assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDERS_ROOT).assertIsDisplayed()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).assertIsDisplayed()
        vm.close()
    }

    @Test
    fun forgotPin_validRecoveryResetsPinAndUnlocksSettings() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(
            pin = "1234",
            recoveryCode = "87654321",
            hasher = fastHasher,
        )
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)
        val vm = createViewModel(clock, store)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // เปิด pin-pad → แตะ "ลืม PIN" → ใส่รหัสกู้ 8 หลัก → ตั้ง PIN ใหม่สองรอบ → แสดงรหัสกู้ใหม่ → เข้าการตั้งค่า
        openPinPadByHoldingMonthTitle(clock)
        rule.onNodeWithTag(SettingsTags.PIN_PAD_FORGOT_BTN).performClick()
        rule.waitForIdle()
        enterDigits("87654321")
        enterDigits("4321")
        enterDigits("4321")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.CHANGE_PIN_RECOVERY_CODE).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        // ยืนยันว่า idle 30 วินาทีไม่ปิดหน้ารหัสกู้ที่แสดงครั้งเดียว (BH-2/EC-1)
        clock.advanceMs(PIN_PAD_IDLE_TIMEOUT_MS + 5_000L)
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.CHANGE_PIN_RECOVERY_CODE).assertIsDisplayed()

        rule.onNodeWithTag(SettingsTags.CHANGE_PIN_DONE_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROOT).assertIsDisplayed()

        assertEquals(PinVerifyResult.Success, gate.verifyPin("4321"))
        vm.close()
    }

    @Test
    fun changePinSubScreen_mismatchThenSuccess_rotatesPinAndRecoveryCode() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)
        val vm = createViewModel(clock, store)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // เปิดการตั้งค่า → เปลี่ยน PIN
        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_CHANGE_PIN).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_CHANGE_PIN).performClick()
        rule.waitForIdle()

        // สองรอบไม่ตรง → แจ้งเตือน
        enterDigits("5555")
        enterDigits("6666")
        rule.onNodeWithText("PIN สองครั้งไม่ตรงกัน ตั้งใหม่").assertIsDisplayed()

        // สองรอบตรง → แสดงรหัสกู้ใหม่ → กลับหน้าการตั้งค่า → PIN ใหม่ใช้ได้ PIN เก่าไม่ผ่าน
        enterDigits("7890")
        enterDigits("7890")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.CHANGE_PIN_RECOVERY_CODE).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.CHANGE_PIN_DONE_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_CHANGE_PIN).assertIsDisplayed()

        assertEquals(PinVerifyResult.Success, gate.verifyPin("7890"))
        assertTrue(gate.verifyPin("1234") is PinVerifyResult.WrongCode)
        vm.close()
    }

    @Test
    fun kioskSettingsSubScreen_fallbackNoticeAndExitCalendarMode() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = false, requestHomeLaunchResult = false)
        val vm = createViewModel(clock, store)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // เปิดการตั้งค่า → หน้าจอหลักของเครื่อง
        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_KIOSK).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_KIOSK).performClick()
        rule.waitForIdle()

        // กด "ตั้งเป็นหน้าจอหลัก" ไม่สำเร็จ → แสดง fallback notice
        rule.onNodeWithTag(SettingsTags.KIOSK_SET_HOME_BTN).performClick()
        rule.waitForIdle()
        assertEquals(1, kiosk.requestHomeLauncherCount)
        rule.onNodeWithTag(SettingsTags.KIOSK_FALLBACK_NOTICE).assertIsDisplayed()
        rule.onNodeWithText("เครื่องนี้ตั้งเป็นหน้าจอหลักไม่ได้").assertIsDisplayed()

        // กด "ออกจากโหมดปฏิทิน" → exitCalendarMode
        rule.onNodeWithTag(SettingsTags.KIOSK_EXIT_MODE_BTN).performClick()
        rule.waitForIdle()
        assertEquals(1, kiosk.exitCalendarModeCount)
        vm.close()
    }

    @Test
    fun licensesSubScreen_showsOflTextAndBackReturnsToMain() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val vm = createViewModel(clock, store)

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = FakeKioskController(defaultLauncher = false),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(SettingsTags.SETTINGS_ROW_LICENSES).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_LICENSES).performScrollTo().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(SettingsTags.LICENSES_ROOT).assertExists()
        rule.onNodeWithText("ใบอนุญาตโอเพนซอร์ส").assertIsDisplayed()
        // อ่าน asset นอก main thread → รอจนข้อความ OFL ปรากฏ แล้วเลื่อนไปถึง
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("SIL OPEN FONT LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("SIL OPEN FONT LICENSE", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("MIT License", substring = true).performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithTag(SettingsTags.LICENSES_ERROR).assertCountEquals(0)

        // ปุ่มกลับ → หน้าการตั้งค่าหลัก
        rule.onNodeWithTag(SettingsTags.SETTINGS_BACK_BTN).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(SettingsTags.LICENSES_ROOT).assertCountEquals(0)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_LICENSES).assertExists()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_CHINESE).assertIsDisplayed()
        vm.close()
    }

    @Test
    fun licensesSubScreen_missingAsset_showsErrorWithoutCrash() {
        rule.setContent { LicensesSubScreen(assetName = "missing-notices.md") }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(SettingsTags.LICENSES_ERROR).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("เปิดรายละเอียดใบอนุญาตไม่ได้").assertIsDisplayed()
    }

    @Test
    fun mainActivity_persistsChineseOffAndLaunchesMonth() {
        val fakeKiosk = FakeKioskController(defaultLauncher = false)
        MainActivity.renderPathOverrideForTest = RenderPath.CANVAS
        MainActivity.inkRepositoryFactoryForTest = { _, _ -> NoOpInkRepository }
        MainActivity.settingsStoreFactoryForTest = {
            InMemoryAppSettingsStore.completedWithPin(
                showChineseCalendar = false,
                hasher = fastHasher,
            )
        }
        MainActivity.kioskControllerFactoryForTest = { fakeKiosk }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                rule.waitForIdle()
                rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
            }
        } finally {
            MainActivity.resetTestOverrides()
        }
    }

    @Test
    fun sharedPreferencesAppSettingsStore_roundTripPersistence() {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        try {
            val store = SharedPreferencesAppSettingsStore(context)
            assertTrue(store.needsFirstRun())
            assertTrue(store.loadShowChineseCalendar())
            assertEquals(CalendarThemeStyle.MODERN, store.loadThemeStyle())

            store.savePinHash("pbkdf2_sha256:10000:AA==:BB==")
            store.saveRecoveryHash("pbkdf2_sha256:10000:CC==:DD==")
            store.saveLockoutState(PinLockoutState(failedAttempts = 5, lockoutStartEpochMs = 1000L, lockoutUntilEpochMs = 61000L))
            store.saveShowChineseCalendar(false)
            // ธีมสุดท้ายของรุ่น (รุ่นที่มีธีมเดียว = แบบใหม่)
            val lastTheme = CalendarThemeStyle.entries.last()
            store.saveThemeStyle(lastTheme)
            // ค่าดิบต้องถูกเขียนจริง (รุ่น public: lastTheme == ค่าเริ่มต้น จึงตรวจแค่ load ไม่พอ)
            assertEquals(
                lastTheme.storageKey,
                context.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("theme_style", null),
            )
            store.setFirstRunCompleted(true)
            store.setSettingsHintShown(true)

            val reloaded = SharedPreferencesAppSettingsStore(context)
            assertFalse(reloaded.needsFirstRun())
            assertEquals("pbkdf2_sha256:10000:AA==:BB==", reloaded.loadPinHash())
            assertEquals("pbkdf2_sha256:10000:CC==:DD==", reloaded.loadRecoveryHash())
            assertEquals(PinLockoutState(5, 1000L, 61000L), reloaded.loadLockoutState())
            assertFalse(reloaded.loadShowChineseCalendar())
            assertEquals(lastTheme, reloaded.loadThemeStyle())
            assertTrue(reloaded.isSettingsHintShown())
        } finally {
            context.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
    }

    @Test
    fun settingsMainList_backupRowSubtitleReflectsStoreHealth() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)
        val vm = createViewModel(clock, store)
        val healthFlow = MutableStateFlow<StoreHealth>(StoreHealth.RecoveredFromCorruption("corrupt.db"))
        val fakeRepo = object : InkRepository {
            override val health: StateFlow<StoreHealth> = healthFlow.asStateFlow()
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flowOf(emptyList())
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
            override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
            override suspend fun lastLocalWrite(): Long? = null
        }

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                inkRepository = fakeRepo,
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_BACKUP).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithText("มีข้อความเตือนไฟล์เดิม").assertIsDisplayed()

        healthFlow.value = StoreHealth.Healthy
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithText("ส่งออกและนำเข้าไฟล์ลายมือ").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        vm.close()
    }

    @Test
    fun appRoot_backupBusy_suppressesIdleTimeoutAndBackNavigation() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)
        val vm = createViewModel(clock, store)
        val snapshotGate = CompletableDeferred<InkBatch>()
        val fakeRepo = object : InkRepository {
            override val health: StateFlow<StoreHealth> = MutableStateFlow(StoreHealth.Healthy)
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flowOf(emptyList())
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
            override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
            override suspend fun lastLocalWrite(): Long? = null
            override suspend fun snapshot(): InkBatch = snapshotGate.await()
        }
        val storage = object : BackupDocumentStorage {
            override val cacheDir: File = context.cacheDir
            override fun openOutputStream(uri: Uri): OutputStream = ByteArrayOutputStream()
            override fun openInputStream(uri: Uri): InputStream? = null
            override fun deleteDocument(uri: Uri): Boolean = true
            override fun queryDisplayName(uri: Uri): String = "test-backup.json"
        }
        val backupService = BackupService(fakeRepo, storage, clock)
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    @Suppress("UNCHECKED_CAST")
                    dispatchResult(requestCode, Uri.parse("file:///tmp/test-backup.json") as O)
                }
            }
        }

        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                AppRoot(
                    monthViewModel = vm,
                    settingsStore = store,
                    pinGate = gate,
                    kioskController = kiosk,
                    clock = clock,
                    resumeGeneration = 0,
                    onRefreshHolidays = { vm.refreshHolidaysNow() },
                    inkRepository = fakeRepo,
                    backupService = backupService,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_BACKUP).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_BACKUP).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(SettingsTags.BACKUP_EXPORT_BTN).performClick()
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.BACKUP_PROGRESS).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Idle timeout (> 2 min) and Back must NOT exit BackupSubScreen while busy
        clock.advanceMs(SETTINGS_IDLE_TIMEOUT_MS + 5_000L)
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.BACKUP_ROOT).assertIsDisplayed()

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.BACKUP_ROOT).assertIsDisplayed()

        // Complete export -> idle timeout now returns to Month
        snapshotGate.complete(InkBatch(emptyList(), emptyList()))
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(SettingsTags.BACKUP_STATUS_TEXT).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        clock.advanceMs(SETTINGS_IDLE_TIMEOUT_MS + 5_000L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        vm.close()
    }

    // ---- Story 9 improve: หน้าย่อย "วันหยุด" ดู เพิ่ม แก้ ปิด ----

    private fun createRepoViewModel(clock: AppClock, failWrites: Boolean = false): MonthViewModel {
        val context: Context = ApplicationProvider.getApplicationContext()
        val dir = File(context.cacheDir, "holiday-editor-test-${System.nanoTime()}").apply { mkdirs() }
        val repo = HolidayRepository(
            storageDir = dir.toPath(),
            fetcher = { _, _ -> RemoteFetchResponse.Offline("test offline") },
        )
        return MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = if (failWrites) FailingWritesProvider(HolidayRepositoryDataProvider(repo)) else HolidayRepositoryDataProvider(repo),
            clock = clock,
            inkRepository = NoOpInkRepository,
            initialDisplayedMonth = YearMonth.of(2026, 11),
        )
    }

    /** จำลองเขียนไฟล์ override ไม่สำเร็จ */
    private class FailingWritesProvider(real: HolidayDataProvider) : HolidayDataProvider by real {
        override fun upsertHolidayOverride(date: LocalDate, name: String, gov: Boolean, bank: Boolean) {
            throw java.io.IOException("disk full")
        }
    }

    private fun openHolidayEditor(vm: MonthViewModel, clock: TestAppClock) {
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = FakeKioskController(defaultLauncher = true),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }
        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        waitForTag(SettingsTags.SETTINGS_ROW_HOLIDAYS)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_HOLIDAYS).performClick()
        waitForTag(SettingsTags.HOLIDAYS_ADD_BTN)
    }

    private fun waitForTag(tag: String) {
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun MonthViewModel.cellLabel(date: LocalDate): String? =
        uiState.value.cells.filterIsInstance<MonthCellUiModel.Day>().first { it.date == date }.bottomLabelText

    @Test
    fun holidayEditor_addHoliday_okDisabledUntilValid_rowAppears_monthUpdates() {
        val clock = TestAppClock()
        val vm = createRepoViewModel(clock)
        val target = LocalDate.of(2026, 11, 18)
        openHolidayEditor(vm, clock)

        rule.onNodeWithTag(SettingsTags.HOLIDAYS_YEAR_TITLE).assertTextEquals("ปี ๒๕๖๙")
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_ADD_BTN).performClick()
        waitForTag(SettingsTags.DATE_PICKER)
        rule.onNodeWithTag(SettingsTags.datePickerDay(target)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM)

        // ชื่อว่าง → ปุ่มตกลงจาง + คำบอก
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_OK).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_HINT).assertTextEquals(HolidayEditorRows.ERROR_NAME_BLANK)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_NAME).performTextInput("หยุดทดสอบ")
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_OK).assertIsEnabled()

        // ฟอร์มไม่มีติ๊กประเภทวันหยุด
        rule.onAllNodesWithText("หยุดราชการ").assertCountEquals(0)
        rule.onAllNodesWithText("หยุดธนาคาร").assertCountEquals(0)

        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_OK).performScrollTo().performClick()
        waitForTag(SettingsTags.holidayRow(target))
        rule.onNodeWithTag(SettingsTags.holidayRow(target)).performScrollTo()
        rule.onNodeWithTag(SettingsTags.holidayRowBadge(target), useUnmergedTree = true).assertTextEquals("แก้เอง")
        assertEquals("หยุดทดสอบ", vm.cellLabel(target))
        vm.close()
    }

    @Test
    fun holidayEditor_disableThenReset_baseHoliday() {
        val clock = TestAppClock()
        val vm = createRepoViewModel(clock)
        val dec10 = LocalDate.of(2026, 12, 10)
        openHolidayEditor(vm, clock)
        waitForTag(SettingsTags.holidayRow(dec10))
        rule.onAllNodesWithTag(SettingsTags.holidayRowBadge(dec10), useUnmergedTree = true).assertCountEquals(0)

        // ปิด → ยืนยัน → แถวขึ้น "ปิดอยู่"
        rule.onNodeWithTag(SettingsTags.holidayRow(dec10)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM_DISABLE)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_DISABLE).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_CONFIRM_OK)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_CONFIRM_OK).performClick()
        waitForTag(SettingsTags.holidayRowBadge(dec10))
        rule.onNodeWithTag(SettingsTags.holidayRowBadge(dec10), useUnmergedTree = true).assertTextEquals("ปิดอยู่")
        rule.runOnIdle { vm.goToNextMonth() }
        rule.waitForIdle()
        assertEquals(null, vm.cellLabel(dec10))

        // ใช้ค่าเดิม → ป้ายหาย
        rule.onNodeWithTag(SettingsTags.holidayRow(dec10)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM_RESET)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_RESET).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAYS_ADD_BTN)
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithTag(SettingsTags.holidayRowBadge(dec10), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        assertTrue(vm.cellLabel(dec10) != null)
        vm.close()
    }

    @Test
    fun holidayEditor_yearNavigation_showsMissingYearText() {
        val clock = TestAppClock()
        val vm = createRepoViewModel(clock)
        openHolidayEditor(vm, clock)
        waitForTag(SettingsTags.holidayRow(LocalDate.of(2026, 12, 10)))
        rule.onAllNodesWithTag(SettingsTags.HOLIDAYS_EMPTY_TEXT).assertCountEquals(0)

        repeat(2) {
            rule.onNodeWithTag(SettingsTags.HOLIDAYS_NEXT_YEAR).performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_YEAR_TITLE).assertTextEquals("ปี ๒๕๗๑")
        waitForTag(SettingsTags.HOLIDAYS_EMPTY_TEXT)
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_EMPTY_TEXT).assertTextEquals("ยังไม่มีข้อมูลวันหยุดของปี ๒๕๗๑")
        rule.onAllNodesWithTag(SettingsTags.holidayRow(LocalDate.of(2026, 12, 10))).assertCountEquals(0)
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_ADD_BTN).assertIsDisplayed()

        rule.onNodeWithTag(SettingsTags.HOLIDAYS_PREV_YEAR).performClick()
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_PREV_YEAR).performClick()
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_YEAR_TITLE).assertTextEquals("ปี ๒๕๖๙")
        waitForTag(SettingsTags.holidayRow(LocalDate.of(2026, 12, 10)))
        vm.close()
    }

    @Test
    fun holidayEditor_pickExistingBaseDate_opensEditForm_andAddedRowCanBeDeleted() {
        val clock = TestAppClock()
        val vm = createRepoViewModel(clock)
        val dec10 = LocalDate.of(2026, 12, 10)
        val nov20 = LocalDate.of(2026, 11, 20)
        openHolidayEditor(vm, clock)

        // เลือกวันที่มีวันหยุดกลางอยู่แล้ว → เปิดฟอร์มแก้ (มีปุ่มปิด) แทนฟอร์มเพิ่ม
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_ADD_BTN).performClick()
        waitForTag(SettingsTags.DATE_PICKER)
        rule.onNodeWithTag(SettingsTags.DATE_PICKER_NEXT).performClick()
        rule.onNodeWithTag(SettingsTags.datePickerDay(dec10)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM_DISABLE)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_CANCEL).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAYS_ADD_BTN)

        // เพิ่มเอง → แตะแถว → "ลบวันหยุดนี้" + ยืนยัน → แถวหาย หน้าเดือนไม่มีชื่อ
        rule.onNodeWithTag(SettingsTags.HOLIDAYS_ADD_BTN).performClick()
        waitForTag(SettingsTags.DATE_PICKER)
        rule.onNodeWithTag(SettingsTags.datePickerDay(nov20)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM_NAME)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_NAME).performTextInput("หยุดบ้าน")
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_OK).performScrollTo().performClick()
        waitForTag(SettingsTags.holidayRow(nov20))
        assertEquals("หยุดบ้าน", vm.cellLabel(nov20))

        rule.onNodeWithTag(SettingsTags.holidayRow(nov20)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM_DELETE)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_DELETE).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_CONFIRM_OK)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_CONFIRM_OK).performClick()
        waitForTag(SettingsTags.HOLIDAYS_ADD_BTN)
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithTag(SettingsTags.holidayRow(nov20)).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(null, vm.cellLabel(nov20))
        vm.close()
    }

    @Test
    fun holidayEditor_writeFailure_showsErrorAndKeepsForm() {
        val clock = TestAppClock()
        val vm = createRepoViewModel(clock, failWrites = true)
        val nov20 = LocalDate.of(2026, 11, 20)
        openHolidayEditor(vm, clock)

        rule.onNodeWithTag(SettingsTags.HOLIDAYS_ADD_BTN).performClick()
        waitForTag(SettingsTags.DATE_PICKER)
        rule.onNodeWithTag(SettingsTags.datePickerDay(nov20)).performScrollTo().performClick()
        waitForTag(SettingsTags.HOLIDAY_FORM_NAME)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_NAME).performTextInput("หยุดบ้าน")
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_OK).performScrollTo().performClick()

        waitForTag(SettingsTags.HOLIDAY_FORM_ERROR)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM_ERROR).assertTextEquals(HolidayEditorRows.ERROR_WRITE_FAILED)
        rule.onNodeWithTag(SettingsTags.HOLIDAY_FORM).assertExists()
        assertEquals(null, vm.cellLabel(nov20))
        vm.close()
    }

    @Test
    fun backupResetAllInk_empty_cancel_wrongPin_andConfirmClearsMonthAndUndo() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)

        val currentStrokes = MutableStateFlow<List<InkStroke>>(emptyList())
        var clearCalls = 0
        val resetRepo = object : InkRepository {
            private val _health = MutableStateFlow<StoreHealth>(StoreHealth.Healthy)
            override val health: StateFlow<StoreHealth> = _health.asStateFlow()
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = currentStrokes
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> {
                val id = draft.id ?: "generated-1"
                val added = InkStroke(
                    id = id,
                    v = 1,
                    date = draft.date,
                    tool = draft.tool.code,
                    color = draft.color,
                    widthU = draft.widthU,
                    frameWidthUm = draft.frameWidthUm,
                    points = draft.points,
                    deviceId = "11111111-1111-4111-8111-111111111111",
                    createdAt = clock.epochMillis(),
                )
                currentStrokes.value = currentStrokes.value + added
                return WriteResult.Success(InkAction.Write(strokeId = id))
            }
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
                WriteResult.Success(InkAction.Erase(actionId = actionId, erasedStrokeIds = strokeIds))
            override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Success(0)
            override suspend fun lastLocalWrite(): Long? = null
            override suspend fun snapshot(): InkBatch = InkBatch(strokes = currentStrokes.value, events = emptyList())
            override suspend fun clearAll(): WriteResult<Unit> {
                clearCalls++
                currentStrokes.value = emptyList()
                return WriteResult.Success(Unit)
            }
        }

        val vm = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            inkRepository = resetRepo,
            initialShowChineseCalendar = true,
            initialDisplayedMonth = YearMonth.of(2026, 11),
        )
        val backupSvc = BackupService(
            inkRepository = resetRepo,
            storage = object : BackupDocumentStorage {
                override val cacheDir: File = ApplicationProvider.getApplicationContext<Context>().cacheDir
                override fun openOutputStream(uri: Uri): OutputStream? = null
                override fun openInputStream(uri: Uri): InputStream? = null
                override fun deleteDocument(uri: Uri): Boolean = false
                override fun queryDisplayName(uri: Uri): String? = null
            },
            clock = clock,
        )

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                inkRepository = resetRepo,
                backupService = backupSvc,
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        // 1. เครื่องว่างสนิท -> แสดง "ไม่มีลายมือในเครื่อง" ไม่เปิดกล่องยืนยัน
        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        waitForTag(SettingsTags.SETTINGS_ROW_BACKUP)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_BACKUP).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_BTN)
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_BTN).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_STATUS_TEXT)
        rule.onNodeWithTag(SettingsTags.BACKUP_STATUS_TEXT).assertTextEquals("ไม่มีลายมือในเครื่อง")
        rule.onAllNodesWithTag(SettingsTags.BACKUP_RESET_DIALOG).assertCountEquals(0)

        // 2. เพิ่มลายมือ 1 เส้นผ่าน ViewModel เพื่อให้มีทั้งเส้นและประวัติย้อนกลับ
        val samplePt = com.thaicalendar.ink.StrokePoint(100, 100, 500, 0)
        val strokeId = "22222222-2222-4222-8222-222222222222"
        val previewStroke = InkStroke(
            id = strokeId,
            v = 1,
            date = "2026-11-15",
            tool = com.thaicalendar.ink.InkTool.FINGER.code,
            color = 0xFF0D2B52.toInt(),
            widthU = 150,
            points = listOf(samplePt),
            deviceId = "11111111-1111-4111-8111-111111111111",
            createdAt = clock.epochMillis(),
        )
        rule.runOnIdle {
            vm.commitStroke(
                StrokeDraft(
                    id = strokeId,
                    date = "2026-11-15",
                    tool = com.thaicalendar.ink.InkTool.FINGER,
                    color = 0xFF0D2B52.toInt(),
                    widthU = 150,
                    points = listOf(samplePt),
                ),
                previewStroke,
            )
        }
        rule.waitUntil(timeoutMillis = 3_000L) { currentStrokes.value.size == 1 && vm.toolState.value.canUndo }

        // 3. เปิดกล่องยืนยัน -> กดยกเลิกในกล่อง -> ไม่ลบ
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_BTN).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_DIALOG)
        rule.onNodeWithText("จะล้างลายมือทั้งหมด 1 เส้น", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_CANCEL_BTN).performClick()
        rule.waitForIdle()
        assertEquals(0, clearCalls)

        // 4. เปิดกล่องยืนยัน -> กดไปใส่ PIN -> ยกเลิกที่หน้า PIN -> ไม่ลบ
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_BTN).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_PROCEED_PIN_BTN)
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_PROCEED_PIN_BTN).performClick()
        waitForTag(SettingsTags.PIN_PAD_ROOT)
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_PIN_CANCEL_BTN).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_BTN)
        assertEquals(0, clearCalls)

        // 5. ไปใส่ PIN -> ใส่ผิดขึ้นเตือน -> ใส่ถูก -> ล้างสำเร็จ + ประวัติย้อนกลับถูกล้าง
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_BTN).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_PROCEED_PIN_BTN)
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_PROCEED_PIN_BTN).performClick()
        waitForTag(SettingsTags.PIN_PAD_ROOT)
        enterDigits("9999")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithText("PIN ไม่ถูก ลองอีกครั้ง").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        assertEquals(0, clearCalls)

        enterDigits("1234")
        waitForTag(SettingsTags.BACKUP_STATUS_TEXT)
        rule.onNodeWithTag(SettingsTags.BACKUP_STATUS_TEXT).assertTextEquals("ล้างลายมือทั้งหมดแล้ว")
        assertEquals(1, clearCalls)
        assertTrue(currentStrokes.value.isEmpty())
        assertFalse(vm.toolState.value.canUndo)
        assertTrue(vm.uiState.value.strokes.isEmpty())
        vm.close()
    }

    @Test
    fun backupResetAllInk_stickerOnlyDeviceShowsStickerCountRejectsWrongPinAndClearsAll() {
        val clock = TestAppClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        val kiosk = FakeKioskController(defaultLauncher = true)

        var stickerRules = listOf(
            StickerRule(
                id = "11111111-1111-4111-8111-111111111111",
                type = StickerType.ELECTRIC_BILL,
                anchorDate = "2026-11-05",
                recurrence = StickerRecurrence.MONTHLY,
                remind = true,
                deviceId = "22222222-2222-4222-8222-222222222222",
                createdAt = clock.epochMillis(),
            ),
            StickerRule(
                id = "33333333-3333-4333-8333-333333333333",
                type = StickerType.DOCTOR,
                anchorDate = "2026-11-20",
                recurrence = StickerRecurrence.NONE,
                remind = true,
                deviceId = "22222222-2222-4222-8222-222222222222",
                createdAt = clock.epochMillis(),
            ),
        )
        var clearCalls = 0
        val resetRepo = object : InkRepository {
            private val _health = MutableStateFlow<StoreHealth>(StoreHealth.Healthy)
            override val health: StateFlow<StoreHealth> = _health.asStateFlow()
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flowOf(emptyList())
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
            override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
            override suspend fun lastLocalWrite(): Long? = null
            override suspend fun snapshot(): InkBatch = InkBatch(
                strokes = emptyList(),
                events = emptyList(),
                stickerRules = stickerRules,
            )
            override suspend fun clearAll(): WriteResult<Unit> {
                clearCalls++
                stickerRules = emptyList()
                return WriteResult.Success(Unit)
            }
        }

        val vm = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            inkRepository = resetRepo,
            initialShowChineseCalendar = true,
            initialDisplayedMonth = YearMonth.of(2026, 11),
        )
        val backupSvc = BackupService(
            inkRepository = resetRepo,
            storage = object : BackupDocumentStorage {
                override val cacheDir: File = ApplicationProvider.getApplicationContext<Context>().cacheDir
                override fun openOutputStream(uri: Uri): OutputStream? = null
                override fun openInputStream(uri: Uri): InputStream? = null
                override fun deleteDocument(uri: Uri): Boolean = false
                override fun queryDisplayName(uri: Uri): String? = null
            },
            clock = clock,
        )

        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = kiosk,
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                inkRepository = resetRepo,
                backupService = backupSvc,
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }

        openPinPadByHoldingMonthTitle(clock)
        enterDigits("1234")
        waitForTag(SettingsTags.SETTINGS_ROW_BACKUP)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_BACKUP).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_BTN)

        // มีเฉพาะสติ๊กเกอร์ 2 รายการ (0 เส้น) -> เปิดกล่องยืนยันพร้อมข้อความต่อท้ายสติ๊กเกอร์
        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_BTN).performScrollTo().performClick()
        waitForTag(SettingsTags.BACKUP_RESET_DIALOG)
        rule.onNodeWithText("จะล้างลายมือทั้งหมด 0 เส้น · สติ๊กเกอร์ 2 รายการ", substring = true).assertIsDisplayed()

        rule.onNodeWithTag(SettingsTags.BACKUP_RESET_PROCEED_PIN_BTN).performClick()
        waitForTag(SettingsTags.PIN_PAD_ROOT)
        rule.onNodeWithText("จะล้างลายมือทั้งหมด 0 เส้น · สติ๊กเกอร์ 2 รายการ", substring = true).assertIsDisplayed()

        // ใส่ PIN ผิด -> ไม่ลบสติ๊กเกอร์
        enterDigits("9999")
        rule.waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                rule.onNodeWithText("PIN ไม่ถูก ลองอีกครั้ง").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        assertEquals(0, clearCalls)
        assertEquals(2, stickerRules.size)

        // ใส่ PIN ถูก -> ล้างสำเร็จ
        enterDigits("1234")
        waitForTag(SettingsTags.BACKUP_STATUS_TEXT)
        rule.onNodeWithTag(SettingsTags.BACKUP_STATUS_TEXT).assertTextEquals("ล้างลายมือทั้งหมดแล้ว")
        assertEquals(1, clearCalls)
        assertTrue(stickerRules.isEmpty())
        vm.close()
    }
}
