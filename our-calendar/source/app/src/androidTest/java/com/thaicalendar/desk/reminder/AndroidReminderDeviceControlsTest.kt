package com.thaicalendar.desk.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 14-INT-003: ตัวจริง + `<queries>` ใน manifest — หน้าระบบเสียง/แจ้งเตือนของแอปต้อง resolve ได้ (package visibility API 30+)
 * 15b-INT-004: ปุ่ม "ลองฟัง" ของตัวจริงเล่นได้ทั้งสองโหมดและหยุดได้ (ไม่ค้าง)
 */
@RunWith(AndroidJUnit4::class)
class AndroidReminderDeviceControlsTest {

    private val controls = AndroidReminderDeviceControls(InstrumentationRegistry.getInstrumentation().targetContext)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun canOpen_soundSettings() {
        assertTrue(controls.canOpen(ReadinessFix.SOUND_SETTINGS))
    }

    @Test
    fun canOpen_appNotificationSettings() {
        assertTrue(controls.canOpen(ReadinessFix.REQUEST_NOTIFICATIONS))
    }

    @Test
    fun playTestSound_bothModes_startAndStopOnMainThread() {
        instrumentation.runOnMainSync {
            controls.playTestSound(ReminderSoundMode.VOICE)
            controls.stopTestSound()
            controls.playTestSound(ReminderSoundMode.CHIME)
            controls.stopTestSound()
        }
        // ตัวเล่นเดิมต้องเล่นใหม่ได้หลังหยุด (ไม่ค้างสถานะ)
        instrumentation.runOnMainSync {
            controls.playTestSound(ReminderSoundMode.VOICE)
            controls.stopTestSound()
        }
    }
}
