package com.thaicalendar.desk.settings

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.desk.reminder.ReminderHealth
import com.thaicalendar.desk.reminder.ReminderSettings
import com.thaicalendar.desk.reminder.ReminderSlotKey
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.reminder.ReminderTiming
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** 13-INT-004: ค่าการเตือน / lastHandledSlot / ความพร้อม ผ่าน [SharedPreferencesAppSettingsStore] รอดการสร้าง instance ใหม่ */
@RunWith(AndroidJUnit4::class)
class ReminderSettingsStoreTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @After
    fun tearDown() {
        SharedPreferencesAppSettingsStore(context).apply {
            saveReminderSettings(ReminderSettings.DEFAULT)
            saveLastHandledSlot(null)
            saveReminderHealth(ReminderHealth.OK)
        }
    }

    @Test
    fun reminderValues_roundTripThroughNewInstance() {
        val settings = ReminderSettings(
            wanPhraOn = false,
            holidayOn = true,
            eveOn = false,
            eveMinuteOfDay = 17 * 60 + 15,
            morningOn = true,
            morningMinuteOfDay = 5 * 60 + 45,
            soundMode = ReminderSoundMode.CHIME,
        )
        val key = ReminderSlotKey(LocalDate.of(2026, 12, 17), ReminderTiming.MORNING)
        SharedPreferencesAppSettingsStore(context).apply {
            saveReminderSettings(settings)
            saveLastHandledSlot(key)
            saveReminderHealth(ReminderHealth(soundFailed = true))
        }

        val reopened = SharedPreferencesAppSettingsStore(context)
        assertEquals(settings, reopened.loadReminderSettings())
        assertEquals(key, reopened.loadLastHandledSlot())
        assertEquals(ReminderHealth(cannotSchedule = false, soundFailed = true), reopened.loadReminderHealth())

        reopened.saveLastHandledSlot(null)
        assertNull(SharedPreferencesAppSettingsStore(context).loadLastHandledSlot())
    }

    /** 14-INT-002: ค่าเก่า/เสียนอกช่วงใน prefs → โหลดแล้วปรับเข้าช่วง (scheduler อ่านผ่าน store นี้) */
    @Test
    fun outOfRangeRawPrefs_loadedSanitized() {
        context.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt("reminder_morning_minute", 13 * 60)
            .putInt("reminder_eve_minute", 23 * 60 + 59)
            .putString("reminder_sound_mode", "speech")
            .commit()

        val loaded = SharedPreferencesAppSettingsStore(context).loadReminderSettings()
        assertEquals(11 * 60 + 45, loaded.morningMinuteOfDay)
        assertEquals(22 * 60, loaded.eveMinuteOfDay)
        // 15b: ค่าเสียงเตือนที่ไม่รู้จัก (ค่าเก่า/พิมพ์ผิด) → ค่าเริ่มต้นเสียงพูด
        assertEquals(ReminderSoundMode.VOICE, loaded.soundMode)
    }

    /** 15b-INT-005: คีย์ `reminder_sound_mode` ใน prefs จริง (ไม่ใช่ InMemory) — เก็บ/อ่านตรงกัน */
    @Test
    fun soundMode_rawPrefsKeyRoundTrip() {
        val prefs = context.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("reminder_sound_mode", "chime").commit()
        assertEquals(ReminderSoundMode.CHIME, SharedPreferencesAppSettingsStore(context).loadReminderSettings().soundMode)

        // ยังไม่มีคีย์ (เครื่องที่ติดตั้งก่อน story 15b) → เสียงพูด
        prefs.edit().remove("reminder_sound_mode").commit()
        assertEquals(ReminderSoundMode.VOICE, SharedPreferencesAppSettingsStore(context).loadReminderSettings().soundMode)

        // save เขียนคีย์นี้จริง
        SharedPreferencesAppSettingsStore(context).saveReminderSettings(
            ReminderSettings(soundMode = ReminderSoundMode.CHIME),
        )
        assertEquals("chime", prefs.getString("reminder_sound_mode", null))
    }
}
