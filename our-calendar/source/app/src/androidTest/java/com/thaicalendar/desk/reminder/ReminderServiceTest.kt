package com.thaicalendar.desk.reminder

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.desk.R
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * 13-INT-003: [ReminderService] ตัดสินซ้ำ/เลยเวลาและบันทึก lastHandledSlot ทันทีใน onStartCommand
 * (ก่อน full-screen intent ทำให้ MainActivity reschedule) — ครั้งปกติแสดงการ์ด, ครั้งที่ handled แล้ว/เลยเวลาไม่แสดง
 */
@RunWith(AndroidJUnit4::class)
class ReminderServiceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private lateinit var store: InMemoryAppSettingsStore

    @Before
    fun setUp() {
        ReminderBus.resetForTest()
        ReminderService.soundPlanObserver = null
        store = InMemoryAppSettingsStore.completedWithPin()
        ReminderScheduler.storeFactory = { store }
        ReminderScheduler.gatewayFactory = {
            object : AlarmGateway {
                override fun canScheduleExactAlarms() = true
                override fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean) = Unit
                override fun cancel() = Unit
            }
        }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { ReminderBus.dismiss() }
        ReminderService.soundPlanObserver = null
        context.stopService(Intent(context, ReminderService::class.java))
        ReminderBus.resetForTest()
        ReminderScheduler.resetForTest()
    }

    private fun slot(fireAt: Long) = ReminderSlot(
        fireAtEpochMs = fireAt,
        targetDate = LocalDate.now().plusDays(1),
        timing = ReminderTiming.EVE,
        message = "พรุ่งนี้วันพระ",
        isWanPhra = true,
    )

    private fun fire(slot: ReminderSlot) {
        val intent = Intent(context, ReminderService::class.java)
        ReminderIntents.putSlot(intent, slot, isDebug = false)
        context.startForegroundService(intent)
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(50)
        }
        return condition()
    }

    @Test
    fun currentSlot_savesHandled_andShowsCard() {
        val s = slot(System.currentTimeMillis())
        fire(s)
        assertTrue("การ์ดต้องขึ้น", waitFor(10_000L) { ReminderBus.active.value?.key == s.key })
        assertEquals(s.key, store.loadLastHandledSlot())
    }

    @Test
    fun alreadyHandled_neverShowsCard() {
        val s = slot(System.currentTimeMillis())
        store.saveLastHandledSlot(s.key)
        fire(s)
        assertTrue("ต้องไม่ขึ้นการ์ด", !waitFor(3_000L) { ReminderBus.active.value != null })
        assertNull(ReminderBus.active.value)
        assertEquals(s.key, store.loadLastHandledSlot())
    }

    @Test
    fun lateOver15Minutes_noCard_butKeySaved() {
        val s = slot(System.currentTimeMillis() - 20 * 60_000L)
        fire(s)
        assertTrue("ต้องไม่ขึ้นการ์ด", !waitFor(3_000L) { ReminderBus.active.value != null })
        assertEquals(s.key, store.loadLastHandledSlot())
    }

    // ---- Story 15b: เล่นตามโหมดเสียงที่เลือกตอนยิง (ไม่ใช่ตอนตั้ง alarm) ----

    @Test
    fun voiceMode_withClipKeys_playsAndDismissStopsCleanly() {
        store.saveReminderSettings(ReminderSettings(soundMode = ReminderSoundMode.VOICE))
        val s = slot(System.currentTimeMillis())
            .copy(voiceClips = listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA))
        fire(s)
        assertTrue("การ์ดต้องขึ้น", waitFor(10_000L) { ReminderBus.active.value?.key == s.key })
        // แตะการ์ดระหว่างพูด = หยุดทันที ถือว่าเล่นได้ (ไม่ทำให้ความพร้อมพัง)
        instrumentation.runOnMainSync { ReminderBus.dismiss() }
        assertTrue("การ์ดต้องปิด", waitFor(10_000L) { ReminderBus.active.value == null })
        assertFalse("เสียงต้องไม่ถูกบันทึกว่าล้มเหลว", store.loadReminderHealth().soundFailed)
    }

    @Test
    fun chimeMode_stillPlaysAndShowsCard() {
        store.saveReminderSettings(ReminderSettings(soundMode = ReminderSoundMode.CHIME))
        val s = slot(System.currentTimeMillis())
        fire(s)
        assertTrue("การ์ดต้องขึ้น", waitFor(10_000L) { ReminderBus.active.value?.key == s.key })
        instrumentation.runOnMainSync { ReminderBus.dismiss() }
        assertTrue("การ์ดต้องปิด", waitFor(10_000L) { ReminderBus.active.value == null })
        assertFalse(store.loadReminderHealth().soundFailed)
    }

    /**
     * AC4: service อ่านโหมดเสียงจาก store ตอนยิง → เปลี่ยนโหมดแล้วมีผลครั้งถัดไปทันทีโดยไม่ต้องตั้ง alarm ใหม่
     * (ไม่ได้แตะ slot/ไม่บูต ไม่มี reschedule คั่น)
     */
    @Test
    fun soundMode_isReadAtFireTime_notAtScheduleTime() {
        val plans = mutableListOf<SoundPlan>()
        ReminderService.soundPlanObserver = { plans += it }

        store.saveReminderSettings(ReminderSettings(soundMode = ReminderSoundMode.VOICE))
        val voiceSlot = slot(System.currentTimeMillis())
            .copy(targetDate = LocalDate.now(), voiceClips = listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA))
        fire(voiceSlot)
        assertTrue("ต้องคำนวณแผนเสียง (เสียงพูด)", waitFor(10_000L) { plans.isNotEmpty() })
        assertEquals(
            VoiceClipCatalog.resIds(listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA)),
            plans.last().clips,
        )
        assertEquals(2, plans.last().rounds)
        instrumentation.runOnMainSync { ReminderBus.dismiss() }
        assertTrue(waitFor(10_000L) { ReminderBus.active.value == null })

        // เปลี่ยนโหมดเฉพาะใน store — ไม่ reschedule / ไม่แก้ slot เดิม
        store.saveReminderSettings(ReminderSettings(soundMode = ReminderSoundMode.CHIME))
        val nextSlot = slot(System.currentTimeMillis())
            .copy(targetDate = LocalDate.now().plusDays(2), voiceClips = listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA))
        fire(nextSlot)
        assertTrue("ต้องคำนวณแผนเสียงครั้งที่สอง", waitFor(10_000L) { plans.size >= 2 })
        assertEquals(listOf(R.raw.reminder_chime), plans.last().clips)
        assertEquals(2, plans.last().rounds)
    }

    /** AC3 + I/O matrix: ชื่อวันหยุดที่ไม่มีคลิป (slot ไม่มีคีย์) → เล่นเสียงสัญญาณทั้งการเตือน การ์ดยังขึ้น */
    @Test
    fun voiceMode_withoutClips_fallsBackToChime_butCardStillShows() {
        val plans = mutableListOf<SoundPlan>()
        ReminderService.soundPlanObserver = { plans += it }
        store.saveReminderSettings(ReminderSettings(soundMode = ReminderSoundMode.VOICE))
        val s = slot(System.currentTimeMillis()).copy(
            message = "พรุ่งนี้วันหยุด วันครบรอบแต่งงานคุณยาย",
            voiceClips = emptyList(),
        )
        fire(s)
        assertTrue("การ์ดต้องขึ้น", waitFor(10_000L) { ReminderBus.active.value?.message == s.message })
        assertTrue(waitFor(10_000L) { plans.isNotEmpty() })
        assertEquals(listOf(R.raw.reminder_chime), plans.last().clips)
        instrumentation.runOnMainSync { ReminderBus.dismiss() }
    }
}
