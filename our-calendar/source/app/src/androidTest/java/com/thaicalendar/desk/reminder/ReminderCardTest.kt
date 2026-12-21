package com.thaicalendar.desk.reminder

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.app.AppRoot
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.month.MonthTags
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.settings.PinGate
import com.thaicalendar.desk.settings.PinHasher
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

/**
 * 13-INT-002: reminder-card ทับหน้าเดือน/day-sheet/การ์ดวิธีใช้ · แตะการ์ดไม่เกิดหมึกและการ์ดหาย · Back ปิด ·
 * หน้าการตั้งค่าไม่แสดงการ์ด · มีเส้นกำลังเขียน = การ์ดยังไม่ขึ้นจนยกปากกา · notice-bar เมื่อเตือนไม่ได้ · ปิดเองหลังเสียงจบ
 */
@RunWith(AndroidJUnit4::class)
class ReminderCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 3)
    private val targetDate = LocalDate.of(2026, 12, 16)
    private val reminder = ActiveReminder(
        key = ReminderSlotKey(targetDate, ReminderTiming.EVE),
        message = "พรุ่งนี้วันพระ",
        targetDate = targetDate,
        isWanPhra = true,
    )

    private class TestAppClock(
        private var epochMs: Long = LocalDate.of(2026, 12, 3).atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        private var elapsedMs: Long = 10_000L,
    ) : AppClock {
        override fun today(): LocalDate = LocalDate.of(2026, 12, 3)
        override fun epochMillis(): Long = epochMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun millisUntilNextMidnight(): Long = 12 * 3_600_000L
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

    /** นับการเขียนเส้น เพื่อยืนยันว่าแตะการ์ดไม่เกิดหมึก */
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

    private lateinit var clock: TestAppClock
    private lateinit var ink: CountingInkRepository
    private lateinit var vm: MonthViewModel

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
        ReminderScheduler.resetForTest()
        if (::vm.isInitialized) vm.close()
    }

    private fun launchApp(onReschedule: (String) -> Unit = {}) {
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        val gate = PinGate(store, clock, fastHasher)
        vm = MonthViewModel(
            calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
            holidayProvider = StubHolidayProvider(),
            clock = clock,
            inkRepository = ink,
            initialDisplayedMonth = YearMonth.of(2026, 12),
        )
        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = FakeKioskController(defaultLauncher = true),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                inkRepository = ink,
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
                onRequestReminderReschedule = onReschedule,
            )
        }
        rule.waitForIdle()
    }

    private fun showReminder() {
        rule.runOnUiThread { ReminderBus.show(reminder) }
        rule.waitForIdle()
    }

    private fun waitForCard(visible: Boolean, timeoutMs: Long = 5_000L) {
        rule.waitUntil(timeoutMillis = timeoutMs) {
            val count = rule.onAllNodesWithTagCount(ReminderTags.REMINDER_CARD)
            if (visible) count > 0 else count == 0
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTagCount(tag: String): Int =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    @Test
    fun cardOverMonth_showsMessageDateLotusFooter_tapOnDayCellIsEaten_noInk() {
        launchApp()
        showReminder()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertIsDisplayed()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_MESSAGE, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("วันพุธที่ ๑๖ ธันวาคม", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText(REMINDER_CARD_FOOTER, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_LOTUS, useUnmergedTree = true).assertExists()

        // ลากบนตำแหน่งช่องวันที่ (ใต้การ์ด) → การ์ดหาย ไม่เกิดหมึก ไม่เปิด day-sheet
        val cell = rule.onNodeWithTag(MonthTags.dayCell(LocalDate.of(2026, 12, 10))).fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_OVERLAY).performTouchInput {
            down(cell.center)
            moveTo(cell.center + Offset(40f, 20f))
            moveTo(cell.center + Offset(80f, 40f))
            up()
        }
        waitForCard(visible = false)
        rule.waitForIdle()
        assertEquals(0, ink.writes.get())
        assertEquals(0, vm.uiState.value.strokes.size)
        assertEquals(null, vm.uiState.value.openedDayDate)
        assertEquals(null, ReminderBus.active.value)
    }

    @Test
    fun cardOverDaySheet_backClosesCard_daySheetStaysOpen() {
        launchApp()
        rule.runOnUiThread { vm.openDaySheet(LocalDate.of(2026, 12, 10)) }
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertExists()
        showReminder()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertIsDisplayed()

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForCard(visible = false)
        // Back ถูกการ์ดใช้ ไม่ได้ย่อ day-sheet
        assertNotNull(vm.uiState.value.openedDayDate)
        rule.onNodeWithTag(MonthTags.DAY_SHEET_ROOT).assertExists()
    }

    @Test
    fun cardOverHelpCard_tapClosesOnlyReminderCard() {
        launchApp()
        rule.onNodeWithTag(MonthTags.HELP_BUTTON).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()
        showReminder()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertIsDisplayed()

        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_OVERLAY).performClick()
        waitForCard(visible = false)
        // แตะถูกกินโดยการ์ดเตือน การ์ดวิธีใช้ข้างใต้ยังอยู่
        rule.onNodeWithTag(MonthTags.HELP_CARD).assertIsDisplayed()
        assertEquals(0, ink.writes.get())
    }

    private fun openSettings() {
        // แตะค้างชื่อเดือน 3 วิ → PIN → การตั้งค่า
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput { down(center) }
        clock.advanceMs(3_100L)
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTagCount(SettingsTags.PIN_PAD_ROOT) > 0
        }
        rule.onRoot().performTouchInput { up() }
        "1234".forEach { ch -> rule.onNodeWithTag(SettingsTags.pinDigit(ch - '0')).performClick() }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTagCount(SettingsTags.SETTINGS_ROOT) > 0
        }
    }

    @Test
    fun settingsRoute_doesNotShowCard() {
        launchApp()
        openSettings()

        showReminder()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROOT).assertIsDisplayed()
    }

    @Test
    fun leavingSettings_requestsReschedule_onlyThen() {
        val reasons = mutableListOf<String>()
        launchApp(onReschedule = { reasons += it })
        assertEquals(emptyList<String>(), reasons)
        openSettings()
        assertEquals(emptyList<String>(), reasons)

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithTagCount(SettingsTags.SETTINGS_ROOT) == 0
        }
        rule.waitForIdle()
        assertEquals(listOf("settings-exit"), reasons)
    }

    @Test
    fun drawingInProgress_cardWaitsForPenUp_thenShows() {
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = fastHasher)
        ReminderScheduler.storeFactory = { store }
        ReminderScheduler.gatewayFactory = {
            object : AlarmGateway {
                override fun canScheduleExactAlarms() = true
                override fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean) = Unit
                override fun cancel() = Unit
            }
        }
        launchApp()
        rule.runOnUiThread { vm.setDrawingInProgress(true) }
        rule.waitForIdle()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val slot = ReminderSlot(System.currentTimeMillis(), targetDate, ReminderTiming.EVE, "พรุ่งนี้วันพระ", isWanPhra = true)
        val intent = Intent(context, ReminderService::class.java)
        ReminderIntents.putSlot(intent, slot, isDebug = true)
        context.startForegroundService(intent)

        // ระหว่างที่ยังเขียนอยู่ การ์ดยังไม่ขึ้น
        Thread.sleep(1_500L)
        rule.waitForIdle()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertDoesNotExist()

        // ยกปากกา → การ์ดขึ้น
        rule.runOnUiThread { vm.setDrawingInProgress(false) }
        waitForCard(visible = true, timeoutMs = 10_000L)
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertIsDisplayed()

        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_OVERLAY).performClick()
        waitForCard(visible = false)
    }

    @Test
    fun reminderUnavailable_showsNoticeBar_andClearsWhenReady() {
        launchApp()
        rule.onNodeWithText(MonthPresenter.NOTICE_REMINDER_UNAVAILABLE).assertDoesNotExist()
        rule.runOnUiThread { ReminderBus.setReminderUnavailable(true) }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodes(androidx.compose.ui.test.hasText(MonthPresenter.NOTICE_REMINDER_UNAVAILABLE))
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag(MonthTags.NOTICE_BAR).assertIsDisplayed()
        rule.runOnUiThread { ReminderBus.setReminderUnavailable(false) }
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodes(androidx.compose.ui.test.hasText(MonthPresenter.NOTICE_REMINDER_UNAVAILABLE))
                .fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun cardClosesItself_afterSoundFinished() {
        ReminderBus.autoCloseAfterSoundMs = 500L
        launchApp()
        showReminder()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD).assertIsDisplayed()
        rule.runOnUiThread { ReminderBus.markSoundFinished() }
        waitForCard(visible = false, timeoutMs = 5_000L)
    }

    @Test
    fun stickerOnlyMultiple_showsStickerIconAndChips_withoutLotus() {
        launchApp()
        rule.runOnUiThread {
            ReminderBus.show(
                ActiveReminder(
                    key = ReminderSlotKey(targetDate, ReminderTiming.EVE),
                    message = "พรุ่งนี้มีนัด หาหมอ และกินยา",
                    targetDate = targetDate,
                    isWanPhra = false,
                    stickerBanner = null,
                    stickerItems = listOf(
                        ReminderStickerItem("doctor", "หาหมอ"),
                        ReminderStickerItem("medicine", "กินยา"),
                    ),
                ),
            )
        }
        waitForCard(visible = true)
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_LOTUS, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_STICKER_ICON, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_STICKER_CHIPS, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_STICKER_BANNER, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithText("พรุ่งนี้มีนัด หาหมอ และกินยา").assertIsDisplayed()
        rule.onNodeWithText("หาหมอ").assertIsDisplayed()
        rule.onNodeWithText("กินยา").assertIsDisplayed()
    }

    @Test
    fun wanPhraWithSticker_showsLotusAndBanner_withoutStickerChips() {
        launchApp()
        rule.runOnUiThread {
            ReminderBus.show(
                ActiveReminder(
                    key = ReminderSlotKey(targetDate, ReminderTiming.EVE),
                    message = "พรุ่งนี้วันพระ",
                    targetDate = targetDate,
                    isWanPhra = true,
                    stickerBanner = "มีนัด: ใส่บาตร",
                    stickerItems = listOf(ReminderStickerItem("alms", "ใส่บาตร")),
                ),
            )
        }
        waitForCard(visible = true)
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_LOTUS, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_STICKER_ICON, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(ReminderTags.REMINDER_CARD_STICKER_BANNER, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("มีนัด: ใส่บาตร").assertIsDisplayed()
    }
}
