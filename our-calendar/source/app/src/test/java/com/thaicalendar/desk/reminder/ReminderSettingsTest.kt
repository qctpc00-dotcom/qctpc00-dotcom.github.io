package com.thaicalendar.desk.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 14-UNIT-001: ช่วงเวลาที่อนุญาต (เช้า 04:00–11:45 · เย็น 12:00–22:00 ทีละ 15 นาที) + `sanitized()` */
class ReminderSettingsTest {

    @Test
    fun allowedMinutes_morningIs0400To1145_step15() {
        val minutes = ReminderSettings.allowedMinutes(ReminderTiming.MORNING)
        assertEquals(4 * 60, minutes.first())
        assertEquals(11 * 60 + 45, minutes.last())
        assertEquals(32, minutes.size)
        assertTrue(minutes.all { it % 15 == 0 })
    }

    @Test
    fun allowedMinutes_eveIs1200To2200_step15() {
        val minutes = ReminderSettings.allowedMinutes(ReminderTiming.EVE)
        assertEquals(12 * 60, minutes.first())
        assertEquals(22 * 60, minutes.last())
        assertEquals(41, minutes.size)
        assertTrue(minutes.all { it % 15 == 0 })
    }

    @Test
    fun eveAlwaysAfterMorning() {
        val lastMorning = ReminderSettings.allowedMinutes(ReminderTiming.MORNING).last()
        val firstEve = ReminderSettings.allowedMinutes(ReminderTiming.EVE).first()
        assertTrue(firstEve > lastMorning)
    }

    @Test
    fun sanitized_defaultsUnchanged() {
        assertEquals(ReminderSettings.DEFAULT, ReminderSettings.DEFAULT.sanitized())
    }

    @Test
    fun sanitized_inRangeOnGridUnchanged() {
        val s = ReminderSettings(eveMinuteOfDay = 17 * 60 + 15, morningMinuteOfDay = 5 * 60 + 45)
        assertEquals(s, s.sanitized())
    }

    @Test
    fun sanitized_morningAfterRange_coercedToLastMorningSlot() {
        val s = ReminderSettings(morningMinuteOfDay = 13 * 60).sanitized()
        assertEquals(11 * 60 + 45, s.morningMinuteOfDay)
    }

    @Test
    fun sanitized_morningBeforeRange_coercedTo0400() {
        assertEquals(4 * 60, ReminderSettings(morningMinuteOfDay = 60).sanitized().morningMinuteOfDay)
    }

    @Test
    fun sanitized_eveOutOfRange_coercedIntoRange() {
        assertEquals(22 * 60, ReminderSettings(eveMinuteOfDay = 23 * 60 + 59).sanitized().eveMinuteOfDay)
        assertEquals(12 * 60, ReminderSettings(eveMinuteOfDay = 7 * 60).sanitized().eveMinuteOfDay)
    }

    @Test
    fun sanitized_offGrid_roundedDownTo15() {
        val s = ReminderSettings(eveMinuteOfDay = 17 * 60 + 14, morningMinuteOfDay = 7 * 60 + 59).sanitized()
        assertEquals(17 * 60, s.eveMinuteOfDay)
        assertEquals(7 * 60 + 45, s.morningMinuteOfDay)
    }

    @Test
    fun sanitized_garbageValues_noCrash() {
        val s = ReminderSettings(eveMinuteOfDay = Int.MIN_VALUE, morningMinuteOfDay = Int.MAX_VALUE).sanitized()
        assertEquals(12 * 60, s.eveMinuteOfDay)
        assertEquals(11 * 60 + 45, s.morningMinuteOfDay)
    }

    @Test
    fun sanitized_keepsSwitches() {
        val s = ReminderSettings(wanPhraOn = false, holidayOn = false, eveOn = false, morningOn = false, morningMinuteOfDay = 13 * 60)
        val out = s.sanitized()
        assertEquals(false, out.wanPhraOn)
        assertEquals(false, out.holidayOn)
        assertEquals(false, out.eveOn)
        assertEquals(false, out.morningOn)
    }

    @Test
    fun withMinute_setsAndSanitizes() {
        val s = ReminderSettings.DEFAULT.withMinute(ReminderTiming.EVE, 17 * 60)
        assertEquals(17 * 60, s.eveMinuteOfDay)
        assertEquals(ReminderSettings.DEFAULT_MORNING_MINUTE, s.morningMinuteOfDay)
        assertEquals(11 * 60 + 45, ReminderSettings.DEFAULT.withMinute(ReminderTiming.MORNING, 13 * 60).morningMinuteOfDay)
    }

    @Test
    fun formatMinuteOfDay_arabic24h() {
        assertEquals("18:00", formatMinuteOfDay(18 * 60))
        assertEquals("07:00", formatMinuteOfDay(7 * 60))
        assertEquals("04:15", formatMinuteOfDay(4 * 60 + 15))
    }

    // ---- 15b-UNIT-004: โหมดเสียงเตือน ----

    @Test
    fun soundMode_defaultIsVoice() {
        assertEquals(ReminderSoundMode.VOICE, ReminderSettings.DEFAULT.soundMode)
        assertEquals(ReminderSoundMode.VOICE, ReminderSettings().soundMode)
        assertEquals(ReminderSoundMode.VOICE, ReminderSoundMode.DEFAULT)
    }

    @Test
    fun soundMode_fromStorageKey() {
        assertEquals(ReminderSoundMode.VOICE, ReminderSoundMode.fromStorageKey("voice"))
        assertEquals(ReminderSoundMode.CHIME, ReminderSoundMode.fromStorageKey("chime"))
        // ค่าเก่า (ยังไม่มีคีย์) / ค่าเสีย / ตัวพิมพ์ใหญ่ → กลับเป็นค่าเริ่มต้นเสียงพูด
        assertEquals(ReminderSoundMode.VOICE, ReminderSoundMode.fromStorageKey(null))
        assertEquals(ReminderSoundMode.VOICE, ReminderSoundMode.fromStorageKey(""))
        assertEquals(ReminderSoundMode.VOICE, ReminderSoundMode.fromStorageKey("speech"))
        assertEquals(ReminderSoundMode.CHIME, ReminderSoundMode.fromStorageKey("CHIME"))
    }

    @Test
    fun soundMode_storageRoundTripAndDisplay() {
        ReminderSoundMode.entries.forEach { mode ->
            assertEquals(mode, ReminderSoundMode.fromStorageKey(mode.storageKey))
        }
        assertEquals("เสียงพูด (AI)", ReminderSoundMode.VOICE.displayThai)
        assertEquals("เสียงสัญญาณ", ReminderSoundMode.CHIME.displayThai)
    }

    @Test
    fun soundMode_survivesSanitizedAndCopy() {
        val s = ReminderSettings(soundMode = ReminderSoundMode.CHIME, morningMinuteOfDay = 13 * 60)
        assertEquals(ReminderSoundMode.CHIME, s.sanitized().soundMode)
        assertEquals(ReminderSoundMode.CHIME, s.withMinute(ReminderTiming.EVE, 17 * 60).soundMode)
        assertEquals(ReminderSoundMode.CHIME, s.copy(wanPhraOn = false).soundMode)
    }

    /** AC5: ข้อความขั้น "ลองฟังเสียงเตือน" ของการตั้งครั้งแรกเปลี่ยนตามโหมด (ค่าเริ่มต้นเสียงพูด) */
    @Test
    fun firstRunTryChimeDescription_followsMode() {
        val voice = com.thaicalendar.desk.setup.firstRunTryChimeDescription(ReminderSoundMode.VOICE)
        val chime = com.thaicalendar.desk.setup.firstRunTryChimeDescription(ReminderSoundMode.CHIME)
        assertTrue(voice, voice.contains("พูดเตือน"))
        assertTrue(chime, chime.contains("เสียงสัญญาณ"))
        assertTrue(voice != chime)
    }
}
