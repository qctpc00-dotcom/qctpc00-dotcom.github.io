package com.thaicalendar.desk.settings

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.desk.backup.BackupDocumentStorage
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.kiosk.KioskStatus
import com.thaicalendar.desk.reminder.DndMode
import com.thaicalendar.desk.reminder.FakeReminderDeviceControls
import com.thaicalendar.desk.reminder.ReadinessFix
import com.thaicalendar.desk.reminder.ReadinessIssue
import com.thaicalendar.desk.reminder.ReminderSettings
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate

/** 14-INT-001: หน้าการตั้งค่า → การเตือน และหน้าคำแนะนำความพร้อม (Compose, ตัวปลอมของเครื่อง) */
@RunWith(AndroidJUnit4::class)
class ReminderSettingsScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val clock = object : AppClock {
        override fun today(): LocalDate = LocalDate.of(2026, 12, 10)
        override fun epochMillis(): Long = 1_765_000_000_000L
        override fun elapsedRealtimeMillis(): Long = 10_000L
        override fun millisUntilNextMidnight(): Long = 3_600_000L
    }

    private val storage = object : BackupDocumentStorage {
        override val cacheDir: File = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        override fun openOutputStream(uri: Uri): OutputStream? = null
        override fun openInputStream(uri: Uri): InputStream? = null
        override fun deleteDocument(uri: Uri): Boolean = false
        override fun queryDisplayName(uri: Uri): String? = null
    }

    private val reasons = mutableListOf<String>()
    private var subScreen by mutableStateOf(SettingsSubScreen.REMINDERS)
    private var resumeGeneration by mutableIntStateOf(0)

    private fun show(store: AppSettingsStore, device: FakeReminderDeviceControls, start: SettingsSubScreen = SettingsSubScreen.REMINDERS) {
        subScreen = start
        rule.setContent {
            SettingsFlow(
                subScreen = subScreen,
                showChineseCalendar = true,
                kioskStatus = KioskStatus.NOT_SET,
                isDefaultLauncher = false,
                resumeGeneration = resumeGeneration,
                pinGate = PinGate(store, clock),
                kioskController = FakeKioskController(),
                inkRepository = NoOpInkRepository,
                backupService = BackupService(NoOpInkRepository, storage, clock),
                onNavigateSubScreen = { subScreen = it },
                onExitToMonth = {},
                onToggleShowChineseCalendar = {},
                onRefreshHolidays = { HolidayRefreshResult.NotModified },
                reminderSettingsStore = store,
                reminderDevice = device,
                onRequestReminderReschedule = { reasons += it },
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun defaults_shownCorrectly_andReady() {
        show(InMemoryAppSettingsStore(), FakeReminderDeviceControls())
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_WAN_PHRA).assertIsOn()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_HOLIDAY).assertIsOn()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_EVE).assertIsOn()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_MORNING).assertIsOn()
        rule.onNodeWithText("18:00").assertIsDisplayed()
        rule.onNodeWithText("07:00").assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_TEXT, useUnmergedTree = true).assertTextEquals("✔ พร้อมเตือน")
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertDoesNotExist()
        assertTrue(reasons.isEmpty())
    }

    @Test
    fun toggleSwitch_savesToStore_andRequestsReschedule() {
        val store = InMemoryAppSettingsStore()
        show(store, FakeReminderDeviceControls())
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_WAN_PHRA).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_WAN_PHRA).assertIsOff()
        assertFalse(store.loadReminderSettings().wanPhraOn)
        assertEquals(listOf(REMINDER_SETTINGS_RESCHEDULE_REASON), reasons)

        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_MORNING).performClick()
        rule.waitForIdle()
        assertFalse(store.loadReminderSettings().morningOn)
        assertEquals(2, reasons.size)
    }

    @Test
    fun bothTypesOff_timeRowsDisabled() {
        val store = InMemoryAppSettingsStore()
        show(store, FakeReminderDeviceControls())
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_WAN_PHRA).performClick()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_HOLIDAY).performClick()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_STICKER).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_EVE).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_MORNING).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_EVE).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_MORNING).assertIsNotEnabled()
        assertFalse(store.loadReminderSettings().isAnythingEnabled)

        // แถวหลักในการตั้งค่า "ปิดอยู่"
        subScreen = SettingsSubScreen.MAIN
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).assertTextContains("ปิดอยู่")
    }

    @Test
    fun timePicker_onlyAllowed15MinuteSlots_andSaves1700() {
        val store = InMemoryAppSettingsStore()
        show(store, FakeReminderDeviceControls())
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_EVE).assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_PICKER).assertIsDisplayed()
        // เย็น 12–22 เท่านั้น
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(11)).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(12)).assertExists()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(22)).assertExists()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(23)).assertDoesNotExist()
        listOf(0, 15, 30, 45).forEach { rule.onNodeWithTag(SettingsTags.reminderTimeMinute(it)).assertExists() }
        rule.onNodeWithTag(SettingsTags.reminderTimeMinute(10)).assertDoesNotExist()
        // 22:xx มีแค่ 22:00
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(22)).performClick()
        rule.onNodeWithTag(SettingsTags.reminderTimeMinute(15)).assertIsNotEnabled()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_PICKER_VALUE).assertTextContains("22:00", substring = true)

        rule.onNodeWithTag(SettingsTags.reminderTimeHour(17)).performClick()
        rule.onNodeWithTag(SettingsTags.reminderTimeMinute(0)).performClick()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_PICKER_OK).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("17:00").assertIsDisplayed()
        assertEquals(17 * 60, store.loadReminderSettings().eveMinuteOfDay)
        assertEquals(listOf(REMINDER_SETTINGS_RESCHEDULE_REASON), reasons)

        // เช้า 04–11
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_MORNING).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(3)).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(4)).assertExists()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(11)).assertExists()
        rule.onNodeWithTag(SettingsTags.reminderTimeHour(12)).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_PICKER_CANCEL).performClick()
        rule.waitForIdle()
        assertEquals(1, reasons.size)
    }

    @Test
    fun oldOutOfRangeValue_loadedIntoRange_noCrash() {
        val store = InMemoryAppSettingsStore(reminderSettings = ReminderSettings(morningMinuteOfDay = 13 * 60))
        show(store, FakeReminderDeviceControls())
        rule.onNodeWithText("11:45").assertIsDisplayed()
    }

    @Test
    fun volumeZero_showsRedWarning_andReadinessNotReady() {
        val device = FakeReminderDeviceControls(volume = 0)
        show(InMemoryAppSettingsStore(), device)
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertTextEquals("✘ ปิดเสียงอยู่ จะไม่ได้ยินการเตือน")
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_TEXT, useUnmergedTree = true)
            .assertTextContains("แตะเพื่อดูวิธีแก้", substring = true)

        // เลื่อนแถบขึ้น → หายแดง ความพร้อมกลับ ✔
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_SLIDER).performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
        rule.waitForIdle()
        assertEquals(4, device.volume)
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_TEXT, useUnmergedTree = true).assertTextEquals("✔ พร้อมเตือน")
    }

    @Test
    fun resume_rereadsVolumeAndReadiness() {
        val device = FakeReminderDeviceControls(volume = 5)
        show(InMemoryAppSettingsStore(), device)
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_TEXT, useUnmergedTree = true).assertTextEquals("✔ พร้อมเตือน")

        // กลับมาจากหน้าระบบ: ปิดเสียงปลุก + ห้ามรบกวนเงียบทั้งหมด
        device.volume = 0
        device.input = FakeReminderDeviceControls.READY_INPUT.copy(dndMode = DndMode.TOTAL_SILENCE)
        resumeGeneration++
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDER_VOLUME_WARNING).assertIsDisplayed()
        val text = rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_TEXT, useUnmergedTree = true).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("")
        assertTrue(text, text.startsWith("✘"))
    }

    @Test
    fun tryChime_playsOnce_perTap_andStopsWhenLeaving() {
        val device = FakeReminderDeviceControls()
        show(InMemoryAppSettingsStore(), device)
        rule.onNodeWithTag(SettingsTags.REMINDER_TRY_CHIME_BTN).performClick()
        rule.onNodeWithTag(SettingsTags.REMINDER_TRY_CHIME_BTN).performClick()
        rule.waitForIdle()
        assertEquals(2, device.playCount)
        // ค่าเริ่มต้น = เสียงพูด (AI) (ผู้ใช้ตัดสิน 2026-12-12)
        assertEquals(listOf(ReminderSoundMode.VOICE, ReminderSoundMode.VOICE), device.playedModes)
        val stopsBefore = device.stopCount
        subScreen = SettingsSubScreen.MAIN
        rule.waitForIdle()
        assertTrue(device.stopCount > stopsBefore)
    }

    @Test
    fun soundRow_defaultsToVoice_showsValue_andTryListenUsesIt() {
        val device = FakeReminderDeviceControls()
        show(InMemoryAppSettingsStore(), device)
        rule.onNodeWithTag(SettingsTags.REMINDER_ROW_SOUND).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.REMINDER_SOUND_VALUE, useUnmergedTree = true).assertTextEquals("เสียงพูด (AI)")
        rule.onNodeWithTag(SettingsTags.REMINDER_TRY_CHIME_BTN).performClick()
        rule.waitForIdle()
        assertEquals(listOf(ReminderSoundMode.VOICE), device.playedModes)
    }

    @Test
    fun soundRow_switchToChime_savesAndReschedules_andTryListenFollows() {
        val store = InMemoryAppSettingsStore()
        val device = FakeReminderDeviceControls()
        show(store, device)
        rule.onNodeWithTag(SettingsTags.REMINDER_ROW_SOUND).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.REMINDER_SOUND_DIALOG).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.REMINDER_SOUND_OPTION_CHIME).performClick()
        rule.waitForIdle()
        assertEquals(ReminderSoundMode.CHIME, store.loadReminderSettings().soundMode)
        rule.onNodeWithTag(SettingsTags.REMINDER_SOUND_VALUE, useUnmergedTree = true).assertTextEquals("เสียงสัญญาณ")
        assertEquals(listOf(REMINDER_SETTINGS_RESCHEDULE_REASON), reasons)

        rule.onNodeWithTag(SettingsTags.REMINDER_TRY_CHIME_BTN).performClick()
        rule.waitForIdle()
        assertEquals(listOf(ReminderSoundMode.CHIME), device.playedModes)

        // กลับไปเสียงพูดได้ และค่าคงอยู่หลังเปิดหน้าใหม่ (persist ผ่าน store)
        rule.onNodeWithTag(SettingsTags.REMINDER_ROW_SOUND).performClick()
        rule.onNodeWithTag(SettingsTags.REMINDER_SOUND_OPTION_VOICE).performClick()
        rule.waitForIdle()
        assertEquals(ReminderSoundMode.VOICE, store.loadReminderSettings().soundMode)
        assertEquals(2, reasons.size)
    }

    @Test
    fun soundRow_storedChime_isShownOnOpen() {
        val store = InMemoryAppSettingsStore(reminderSettings = ReminderSettings(soundMode = ReminderSoundMode.CHIME))
        show(store, FakeReminderDeviceControls())
        rule.onNodeWithTag(SettingsTags.REMINDER_SOUND_VALUE, useUnmergedTree = true).assertTextEquals("เสียงสัญญาณ")
    }

    @Test
    fun readinessRow_opensAdvicePage_withChecksBrandAdviceAndFixButtons() {
        val device = FakeReminderDeviceControls(
            input = FakeReminderDeviceControls.READY_INPUT.copy(dndMode = DndMode.TOTAL_SILENCE, deviceSecure = true),
            manufacturer = "HUAWEI",
        )
        show(InMemoryAppSettingsStore(), device)
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_TEXT, useUnmergedTree = true)
            .assertTextEquals("✘ ห้ามรบกวนเปิดอยู่ แตะเพื่อดูวิธีแก้")
        rule.onNodeWithTag(SettingsTags.REMINDER_READINESS_ROW).performClick()
        rule.waitForIdle()
        assertEquals(SettingsSubScreen.REMINDER_READINESS, subScreen)
        rule.onNodeWithTag(SettingsTags.READINESS_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.readinessItem(ReadinessIssue.EXACT_ALARM_DENIED)).assertExists()
        rule.onNodeWithTag(SettingsTags.readinessItem(ReadinessIssue.DEVICE_LOCK_SECURE)).assertExists()
        rule.onNodeWithText("รีบูตแล้วจะไม่เตือนจนกว่าจะปลดล็อก แนะนำไม่ตั้งรหัสล็อกเครื่อง").assertExists()
        rule.onNodeWithTag(SettingsTags.READINESS_ADVICE).performScrollTo()
        rule.onNodeWithText("การจัดการแอปเปิดใช้งาน", substring = true).assertExists()

        rule.onNodeWithTag(SettingsTags.readinessFixButton(ReadinessIssue.DND_BLOCKS_ALARMS)).performScrollTo().performClick()
        assertEquals(listOf(ReadinessFix.SOUND_SETTINGS), device.opened)

        // กลับจากหน้าระบบหลังปิดห้ามรบกวน → ตรวจใหม่เป็น ✔
        device.input = FakeReminderDeviceControls.READY_INPUT
        resumeGeneration++
        rule.waitForIdle()
        rule.onNodeWithTag(SettingsTags.READINESS_SUMMARY).assertTextEquals("✔ พร้อมเตือน")

        // กลับ → หน้าการเตือน (ไม่ใช่หน้าหลัก)
        rule.onNodeWithTag(SettingsTags.SETTINGS_BACK_BTN).performClick()
        rule.waitForIdle()
        assertEquals(SettingsSubScreen.REMINDERS, subScreen)
    }

    @Test
    fun systemPageMissing_noButton_manualHintShown() {
        val device = FakeReminderDeviceControls(
            input = FakeReminderDeviceControls.READY_INPUT.copy(dndMode = DndMode.TOTAL_SILENCE),
            manufacturer = "Amazon",
            openable = emptySet(),
        )
        show(InMemoryAppSettingsStore(), device, start = SettingsSubScreen.REMINDER_READINESS)
        rule.onNodeWithTag(SettingsTags.readinessFixButton(ReadinessIssue.DND_BLOCKS_ALARMS)).assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.readinessManualHint(ReadinessIssue.DND_BLOCKS_ALARMS)).assertExists()
        rule.onNodeWithText("ปุ่มข้างเครื่อง", substring = true).assertExists()
    }

    @Test
    fun mainList_remindersRowAfterHolidays_showsReady() {
        show(InMemoryAppSettingsStore(), FakeReminderDeviceControls(), start = SettingsSubScreen.MAIN)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).assertTextContains("พร้อมเตือน")
        val holidaysTop = rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_HOLIDAYS).fetchSemanticsNode().boundsInRoot.top
        val remindersTop = rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).fetchSemanticsNode().boundsInRoot.top
        assertTrue(remindersTop > holidaysTop)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_REMINDERS).performClick()
        rule.waitForIdle()
        assertEquals(SettingsSubScreen.REMINDERS, subScreen)
    }

    @Test
    fun stickerSwitch_defaultsOn_andAllThreeOffDisablesTimes() {
        val store = InMemoryAppSettingsStore()
        show(store, FakeReminderDeviceControls())

        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_STICKER).assertIsOn()
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_EVE).assertIsEnabled()

        // ปิดวันพระและวันหยุด แต่สติ๊กเกอร์ยังเปิด → แถวเวลายังกดได้
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_WAN_PHRA).performClick()
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_HOLIDAY).performClick()
        rule.waitForIdle()
        assertTrue(store.loadReminderSettings().isAnythingEnabled)
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_EVE).assertIsEnabled()

        // ปิดสติ๊กเกอร์ด้วย → ไม่เตือนเลย → แถวเวลาจางลงและกดไม่ได้
        rule.onNodeWithTag(SettingsTags.REMINDER_SWITCH_STICKER).performClick()
        rule.waitForIdle()
        assertFalse(store.loadReminderSettings().stickerOn)
        assertFalse(store.loadReminderSettings().isAnythingEnabled)
        rule.onNodeWithTag(SettingsTags.REMINDER_TIME_EVE).assertIsNotEnabled()
    }
}
