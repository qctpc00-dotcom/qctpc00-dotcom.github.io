package com.thaicalendar.desk.night

import android.content.Context
import android.net.Uri
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.app.AppRoot
import com.thaicalendar.desk.backup.BackupDocumentStorage
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.kiosk.KioskStatus
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthTags
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.reminder.ActiveReminder
import com.thaicalendar.desk.reminder.FakeReminderDeviceControls
import com.thaicalendar.desk.reminder.ReminderBus
import com.thaicalendar.desk.reminder.ReminderSlotKey
import com.thaicalendar.desk.reminder.ReminderTags
import com.thaicalendar.desk.reminder.ReminderTiming
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.settings.PinGate
import com.thaicalendar.desk.settings.PinHasher
import com.thaicalendar.desk.settings.SettingsFlow
import com.thaicalendar.desk.settings.SettingsSubScreen
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class NightModeScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val bangkokZone: ZoneId = ZoneId.of("Asia/Bangkok")

    private inner class TestAppClock(
        initialZoned: ZonedDateTime = ZonedDateTime.of(2026, 12, 14, 21, 50, 0, 0, bangkokZone),
        private var elapsedMs: Long = 10_000L,
    ) : AppClock {
        @Volatile
        private var epochMs: Long = initialZoned.toInstant().toEpochMilli()

        override fun today(): LocalDate = Instant.ofEpochMilli(epochMs).atZone(bangkokZone).toLocalDate()
        override fun epochMillis(): Long = epochMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun zoneId(): ZoneId = bangkokZone
        override fun millisUntilNextMidnight(): Long = 6 * 3_600_000L

        fun setTimeAndAdvanceElapsed(newZoned: ZonedDateTime, deltaElapsedMs: Long) {
            epochMs = newZoned.toInstant().toEpochMilli()
            elapsedMs += deltaElapsedMs
        }

        fun advanceMs(deltaMs: Long) {
            epochMs += deltaMs
            elapsedMs += deltaMs
        }
    }

    private class StubHolidayProvider : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.NotModified
    }

    private class CountingInkRepository : InkRepository by NoOpInkRepository {
        val writes = AtomicInteger(0)
        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> {
            writes.incrementAndGet()
            return NoOpInkRepository.write(draft)
        }
    }

    private val fastHasher = object : PinHasher {
        override fun hash(secret: String): String = "test:$secret"
        override fun verify(secret: String, encodedHash: String): Boolean = encodedHash == "test:$secret"
        override fun generateRecoveryCode(): String = "12345678"
    }

    private val dummyStorage = object : BackupDocumentStorage {
        override val cacheDir: File = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        override fun openOutputStream(uri: Uri): OutputStream? = null
        override fun openInputStream(uri: Uri): InputStream? = null
        override fun deleteDocument(uri: Uri): Boolean = false
        override fun queryDisplayName(uri: Uri): String? = null
    }

    private lateinit var clock: TestAppClock
    private lateinit var ink: CountingInkRepository
    private var vm: MonthViewModel? = null

    @Before
    fun setUp() {
        ReminderBus.resetForTest()
        clock = TestAppClock()
        ink = CountingInkRepository()
    }

    @After
    fun tearDown() {
        rule.runOnUiThread { ReminderBus.dismiss() }
        ReminderBus.resetForTest()
        vm?.close()
    }

    @Test
    fun enterNightAtStart_tapWakesWithoutInk_reentersAfter5Min_andExitsAtEndTime() {
        val dimHistory = mutableListOf<Boolean>()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val viewModel = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            inkRepository = ink,
            initialDisplayedMonth = YearMonth.of(2026, 12),
        )
        vm = viewModel

        rule.setContent {
            AppRoot(
                monthViewModel = viewModel,
                settingsStore = store,
                pinGate = PinGate(store, clock, fastHasher),
                kioskController = FakeKioskController(),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { HolidayRefreshResult.NotModified },
                inkRepository = ink,
                reminderDevice = FakeReminderDeviceControls(),
                onNightDimChanged = { dimmed ->
                    dimHistory += dimmed
                    applyWindowNightDim(rule.activity.window, dimmed)
                },
            )
        }
        rule.waitForIdle()
        // 21:50 -> หน้าเดือนปกติ ยังไม่หรี่แสง
        rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).assertCountEquals(0)
        assertEquals(listOf(false), dimHistory)
        assertEquals(
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
            rule.activity.window.attributes.screenBrightness,
            0.001f,
        )

        // เดินเวลาไป 22:00 (ผ่านไป 10 นาที ไม่มีใครแตะ >= 5 นาที) -> เข้าโหมดกลางคืนเอง + หรี่แสงหน้าต่างจริง
        clock.setTimeAndAdvanceElapsed(
            ZonedDateTime.of(2026, 12, 14, 22, 0, 0, 0, bangkokZone),
            deltaElapsedMs = 10 * 60_000L,
        )
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(NightModeTags.NIGHT_CLOCK_TEXT, useUnmergedTree = true).assertTextEquals("22:00")
        rule.onNodeWithTag(NightModeTags.NIGHT_DATE_TEXT, useUnmergedTree = true)
            .assertTextEquals("วันจันทร์ที่ 14 ธันวาคม 2569")
        assertTrue(dimHistory.last())
        assertEquals(
            NightModeSettings.DIM_SCREEN_BRIGHTNESS,
            rule.activity.window.attributes.screenBrightness,
            0.001f,
        )

        // ลากนิ้วบนจอ 1 ครั้ง -> ปลุกกลับหน้าเดือนทันที คืนความสว่างปกติ และไม่เกิดเส้นหมึก
        rule.onNodeWithTag(NightModeTags.NIGHT_OVERLAY).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).assertCountEquals(0)
        rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
        assertFalse(dimHistory.last())
        assertEquals(
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
            rule.activity.window.attributes.screenBrightness,
            0.001f,
        )
        assertEquals(0, ink.writes.get())

        // ผ่านไป 4 นาที (ยังไม่ครบ 5 นาที) -> ยังไม่มืดกลับ
        clock.advanceMs(4 * 60_000L)
        Thread.sleep(650L)
        rule.waitForIdle()
        rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).assertCountEquals(0)

        // ครบ 5 นาที (22:05) -> กลับเข้าโหมดกลางคืนเองอัตโนมัติ
        clock.advanceMs(60_000L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(NightModeTags.NIGHT_CLOCK_TEXT, useUnmergedTree = true).assertTextEquals("22:05")
        assertTrue(dimHistory.last())

        // ถึงเวลาสิ้นสุด 06:00 เช้า -> ออกจากโหมดกลางคืนเองและคืนความสว่างปกติ
        clock.setTimeAndAdvanceElapsed(
            ZonedDateTime.of(2026, 12, 15, 6, 0, 0, 0, bangkokZone),
            deltaElapsedMs = 8 * 3_600_000L,
        )
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).fetchSemanticsNodes().isEmpty()
        }
        assertFalse(dimHistory.last())
    }

    @Test
    fun reminderDuringNight_restoresBrightnessAndShowsCard_autoExpireReturnsNight_tapStaysOnMonth() {
        var currentDim = false
        clock = TestAppClock(ZonedDateTime.of(2026, 12, 15, 5, 20, 0, 0, bangkokZone))
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val viewModel = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            inkRepository = ink,
            initialDisplayedMonth = YearMonth.of(2026, 12),
        )
        vm = viewModel

        rule.setContent {
            AppRoot(
                monthViewModel = viewModel,
                settingsStore = store,
                pinGate = PinGate(store, clock, fastHasher),
                kioskController = FakeKioskController(),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { HolidayRefreshResult.NotModified },
                inkRepository = ink,
                reminderDevice = FakeReminderDeviceControls(),
                onNightDimChanged = { currentDim = it },
            )
        }
        // เข้าโหมดกลางคืนตอน 05:25
        clock.advanceMs(5 * 60_000L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(currentDim)

        // เตือนเด้งขึ้นมา -> คืนความสว่างและแสดง reminder-card แทน night-screen
        val sampleReminder = ActiveReminder(
            key = ReminderSlotKey(LocalDate.of(2026, 12, 15), ReminderTiming.MORNING),
            message = "วันนี้วันพระ",
            targetDate = LocalDate.of(2026, 12, 15),
            isWanPhra = true,
        )
        rule.runOnIdle { ReminderBus.show(sampleReminder) }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(ReminderTags.REMINDER_CARD_OVERLAY).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).assertCountEquals(0)
        assertFalse(currentDim)

        // กรณีที่ 1: การ์ดหมดเวลาปิดเองโดยไม่มีคนแตะ -> กลับเข้า night-screen ทันที
        rule.runOnIdle { ReminderBus.dismiss() }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(currentDim)

        // กรณีที่ 2: การ์ดเด้งแล้วผู้ใช้แตะปิดการ์ดเอง -> กลับหน้าเดือนสว่างและเริ่มนับไม่แตะ 5 นาทีใหม่
        rule.runOnIdle { ReminderBus.show(sampleReminder) }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTag(ReminderTags.REMINDER_CARD_OVERLAY).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_OVERLAY).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(ReminderTags.REMINDER_CARD_OVERLAY).assertCountEquals(0)
        rule.onAllNodesWithTag(NightModeTags.NIGHT_OVERLAY).assertCountEquals(0)
        assertFalse(currentDim)
        assertEquals(0, ink.writes.get())
    }

    @Test
    fun settingsScreen_andSharedPreferencesRoundTrip_editsTimesAndToggle() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        val realStore = SharedPreferencesAppSettingsStore(ctx)
        assertEquals(NightModeSettings.DEFAULT, realStore.loadNightModeSettings())

        var sub by mutableStateOf(SettingsSubScreen.MAIN)
        var current by mutableStateOf(realStore.loadNightModeSettings())

        rule.setContent {
            SettingsFlow(
                subScreen = sub,
                showChineseCalendar = true,
                kioskStatus = KioskStatus.NOT_SET,
                isDefaultLauncher = false,
                resumeGeneration = 0,
                pinGate = PinGate(realStore, clock, fastHasher),
                kioskController = FakeKioskController(),
                inkRepository = NoOpInkRepository,
                backupService = BackupService(NoOpInkRepository, dummyStorage, clock),
                onNavigateSubScreen = { sub = it },
                onExitToMonth = {},
                onToggleShowChineseCalendar = {},
                onRefreshHolidays = { HolidayRefreshResult.NotModified },
                reminderSettingsStore = realStore,
                reminderDevice = FakeReminderDeviceControls(),
                nightModeSettings = current,
                onUpdateNightModeSettings = { updated ->
                    current = updated
                    realStore.saveNightModeSettings(updated)
                },
            )
        }
        rule.waitForIdle()

        // แถวในหน้าตั้งค่าหลักแสดงค่าเริ่มต้น 22:00 – 06:00
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_NIGHT_MODE)
            .performScrollTo()
            .assertTextContains("22:00 – 06:00")
            .performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_SWITCH_ENABLED).assertIsOn()
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_TIME_START).assertTextEquals("22:00").performClick()
        rule.waitForIdle()

        // เปลี่ยนเวลาเริ่มเป็น 21:30
        rule.onNodeWithTag(SettingsTags.nightTimeHour(21)).performClick()
        rule.onNodeWithTag(SettingsTags.nightTimeMinute(30)).performClick()
        rule.onNodeWithTag(SettingsTags.NIGHT_TIME_PICKER_OK).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_TIME_START).assertTextEquals("21:30")
        assertEquals(21 * 60 + 30, realStore.loadNightModeSettings().startMinuteOfDay)

        // ตั้งเวลาสิ้นสุดให้ตรงกับเวลาเริ่ม (21:30) -> แสดงคำเตือนช่วงว่าง
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_TIME_END).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.nightTimeHour(21)).performClick()
        rule.onNodeWithTag(SettingsTags.nightTimeMinute(30)).performClick()
        rule.onNodeWithTag(SettingsTags.NIGHT_TIME_PICKER_OK).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_SAME_TIME_HINT).assertIsDisplayed()

        // ปิดสวิตช์ -> ปุ่มเวลา disable และบันทึกค่าลง SharedPreferences จริง
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_SWITCH_ENABLED).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_SWITCH_ENABLED).assertIsOff()
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_TIME_START).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.NIGHT_MODE_TIME_END).assertIsNotEnabled()

        val reloaded = SharedPreferencesAppSettingsStore(ctx).loadNightModeSettings()
        assertFalse(reloaded.enabled)
        assertEquals(21 * 60 + 30, reloaded.startMinuteOfDay)
        assertEquals(21 * 60 + 30, reloaded.endMinuteOfDay)
    }
}
