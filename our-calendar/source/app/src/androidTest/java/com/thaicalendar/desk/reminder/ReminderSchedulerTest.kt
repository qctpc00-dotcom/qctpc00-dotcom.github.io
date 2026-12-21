package com.thaicalendar.desk.reminder

import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.holidays.HolidayRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 13-INT-001: [ReminderScheduler] ตั้ง/ยกเลิก alarm จริงใน `AlarmManager` (ตรวจผ่าน `nextAlarmClock`),
 * ปิดทั้งสองประเภท = ไม่มี alarm, ไม่ยิงซ้ำครั้งที่ handled, ตั้งไม่ได้ = ความพร้อมผิด, receiver ยิงเตือนไม่ export
 */
@RunWith(AndroidJUnit4::class)
class ReminderSchedulerTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val engine = CalendarEngine.withAdditionalThaiYearTypes(
        HolidayRepository.loadBundledCatalog().thaiLunarYearTypes,
    ).engine
    private val lookup: ReminderDayLookup = { date -> engine.dayInfo(date) to null }
    private lateinit var store: InMemoryAppSettingsStore

    /** เวลาเดียวทั้งเทสต์ (ยังเป็นเวลาจริง alarm จึงอยู่ในอนาคต) — ตัวคาดหวังกับ scheduler ไม่อ่านนาฬิกาคนละครั้ง */
    private var fixedNow = 0L

    @Before
    fun setUp() {
        fixedNow = System.currentTimeMillis()
        ReminderScheduler.nowEpochMs = { fixedNow }
        store = InMemoryAppSettingsStore.completedWithPin()
        ReminderScheduler.storeFactory = { store }
        ReminderScheduler.dayLookupFactory = { lookup }
        AndroidAlarmGateway(context).cancel()
        ReminderBus.resetForTest()
    }

    @After
    fun tearDown() {
        AndroidAlarmGateway(context).cancel()
        ReminderScheduler.resetForTest()
        ReminderBus.resetForTest()
    }

    private fun ourNextAlarmClock(): AlarmManager.AlarmClockInfo? =
        alarmManager.nextAlarmClock?.takeIf { it.showIntent?.creatorPackage == context.packageName }

    /** `nextAlarmClock` เป็นของทั้งเครื่อง: ถ้าแอปอื่นมี alarm clock ก่อนของเรา ข้ามเทสต์ (ตรวจไม่ได้) */
    private fun assumeOurAlarmIsNext() {
        val owner = alarmManager.nextAlarmClock?.showIntent?.creatorPackage
        assumeTrue("แอปอื่น ($owner) มี alarm clock ก่อน", owner == null || owner == context.packageName)
    }

    private fun expectedSlot(): ReminderSlot =
        NextReminderCalculator.next(
            nowEpochMs = fixedNow,
            settings = store.loadReminderSettings(),
            dayLookup = lookup,
            lastHandledSlot = store.loadLastHandledSlot(),
        )!!

    @Test
    fun reschedule_setsAlarmClockAtNextSlot() {
        val expected = expectedSlot()
        val scheduled = ReminderScheduler.rescheduleAll(context, "test")
        assertEquals(expected.key, scheduled!!.key)
        assumeOurAlarmIsNext()
        val info = ourNextAlarmClock()
        assertNotNull("ต้องมี alarm clock ของแอป", info)
        if (expected.fireAtEpochMs > fixedNow) {
            assertEquals(expected.fireAtEpochMs, info!!.triggerTime)
        } else {
            // เลยเวลาไม่เกิน 15 นาที → ตั้งให้ยิงทันที
            assertTrue(info!!.triggerTime >= expected.fireAtEpochMs)
        }
        assertFalse(store.loadReminderHealth().cannotSchedule)
    }

    @Test
    fun reschedule_twice_keepsSingleAlarm() {
        ReminderScheduler.rescheduleAll(context, "first")
        assumeOurAlarmIsNext()
        val first = ourNextAlarmClock()!!.triggerTime
        ReminderScheduler.rescheduleAll(context, "second")
        assertEquals(first, ourNextAlarmClock()!!.triggerTime)
    }

    @Test
    fun bothTypesOff_cancelsAlarm() {
        ReminderScheduler.rescheduleAll(context, "on")
        assumeOurAlarmIsNext()
        assertNotNull(ourNextAlarmClock())
        store.saveReminderSettings(ReminderSettings(wanPhraOn = false, holidayOn = false))
        assertNull(ReminderScheduler.rescheduleAll(context, "off"))
        assertNull(ourNextAlarmClock())
    }

    @Test
    fun bothTimingsOff_cancelsAlarm() {
        ReminderScheduler.rescheduleAll(context, "on")
        assumeOurAlarmIsNext()
        store.saveReminderSettings(ReminderSettings(eveOn = false, morningOn = false))
        assertNull(ReminderScheduler.rescheduleAll(context, "off"))
        assertNull(ourNextAlarmClock())
    }

    @Test
    fun handledSlot_notScheduledAgain() {
        val first = ReminderScheduler.rescheduleAll(context, "first")!!
        // จำลองยิงตรงเวลา: บันทึก handled ณ เวลายิงจริง (handled ที่ล้ำวันนี้เกิน 2 วันจะไม่ถูกเชื่อ)
        fixedNow = first.fireAtEpochMs
        store.saveLastHandledSlot(first.key)
        val second = ReminderScheduler.rescheduleAll(context, "after-fire")!!
        assertNotEquals(first.key, second.key)
        assertTrue(second.key > first.key)
        assumeOurAlarmIsNext()
        assertEquals(second.fireAtEpochMs, ourNextAlarmClock()!!.triggerTime)
    }

    @Test
    fun missedOver15Minutes_markedHandled_andNotRescheduledAfterClockMovesBack() {
        val scheduled = mutableListOf<ReminderSlot>()
        ReminderScheduler.gatewayFactory = {
            object : AlarmGateway {
                override fun canScheduleExactAlarms() = true
                override fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean) {
                    scheduled += slot
                }
                override fun cancel() = Unit
            }
        }
        val target = expectedSlot()

        // เครื่องดับจนเลยเวลา 16 นาที → ข้าม บันทึกเป็น handled ตั้งครั้งถัดไป
        fixedNow = target.fireAtEpochMs + 16 * 60_000L
        val next = ReminderScheduler.rescheduleAll(context, "boot-late")!!
        assertEquals(target.key, store.loadLastHandledSlot())
        assertTrue(next.key > target.key)
        assertEquals(next.key, scheduled.last().key)

        // นาฬิกาถอยกลับก่อนครั้งที่ข้าม → ไม่ตั้งครั้งนั้นอีก
        fixedNow = target.fireAtEpochMs - 60 * 60_000L
        val afterBack = ReminderScheduler.rescheduleAll(context, "time-set")!!
        assertNotEquals(target.key, afterBack.key)
        assertTrue(afterBack.key > target.key)
        assertTrue(scheduled.none { it.key == target.key })
    }

    @Test
    fun cannotScheduleExact_setsHealth_andClearsWhenAllowed() {
        var allowed = false
        val real = AndroidAlarmGateway(context)
        ReminderScheduler.gatewayFactory = {
            object : AlarmGateway by real {
                override fun canScheduleExactAlarms(): Boolean = allowed
            }
        }
        assertNull(ReminderScheduler.rescheduleAll(context, "denied"))
        assertTrue(store.loadReminderHealth().cannotSchedule)
        assertTrue(ReminderBus.reminderUnavailable.value)
        assertNull(ourNextAlarmClock())

        allowed = true
        assertNotNull(ReminderScheduler.rescheduleAll(context, "granted"))
        assertFalse(store.loadReminderHealth().cannotSchedule)
        assertFalse(ReminderBus.reminderUnavailable.value)
    }

    @Test
    fun securityException_onSet_setsHealth_noCrash() {
        ReminderScheduler.gatewayFactory = {
            object : AlarmGateway {
                override fun canScheduleExactAlarms(): Boolean = true
                override fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean) {
                    throw SecurityException("denied")
                }
                override fun cancel() = Unit
            }
        }
        assertNull(ReminderScheduler.rescheduleAll(context, "throws"))
        assertTrue(store.loadReminderHealth().cannotSchedule)
    }

    @Test
    fun soundFailedHealth_keptUntilCleared() {
        ReminderScheduler.updateHealth(store) { it.copy(soundFailed = true) }
        ReminderScheduler.rescheduleAll(context, "resume")
        assertTrue(store.loadReminderHealth().soundFailed)
        assertTrue(ReminderBus.reminderUnavailable.value)
        ReminderScheduler.updateHealth(store) { it.copy(soundFailed = false) }
        assertFalse(ReminderBus.reminderUnavailable.value)
    }

    @Test
    fun nothingToRemind_clearsAllHealth() {
        ReminderScheduler.updateHealth(store) { ReminderHealth(cannotSchedule = true, soundFailed = true) }
        store.saveReminderSettings(ReminderSettings(wanPhraOn = false, holidayOn = false))
        assertNull(ReminderScheduler.rescheduleAll(context, "off"))
        assertEquals(ReminderHealth.OK, store.loadReminderHealth())
        assertFalse(ReminderBus.reminderUnavailable.value)
    }

    @Test
    fun fireReceiverAndService_notExported_systemReceiverExported() {
        val pm = context.packageManager
        val fire = pm.getReceiverInfo(ComponentName(context, ReminderFireReceiver::class.java), PackageManager.GET_META_DATA)
        assertFalse("ReminderFireReceiver ต้องไม่ export", fire.exported)
        val service = pm.getServiceInfo(ComponentName(context, ReminderService::class.java), PackageManager.GET_META_DATA)
        assertFalse("ReminderService ต้องไม่ export", service.exported)
        val system = pm.getReceiverInfo(ComponentName(context, ReminderSystemReceiver::class.java), PackageManager.GET_META_DATA)
        assertTrue(system.exported)
    }

    // ---- Story 15b: คีย์คลิปเสียงพูดเดินทางไปกับ alarm ----

    @Test
    fun scheduledSlot_carriesVoiceClipKeys() {
        val scheduled = mutableListOf<ReminderSlot>()
        ReminderScheduler.gatewayFactory = {
            object : AlarmGateway {
                override fun canScheduleExactAlarms() = true
                override fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean) {
                    scheduled += slot
                }
                override fun cancel() = Unit
            }
        }
        val slot = ReminderScheduler.rescheduleAll(context, "test")!!
        val sent = scheduled.single()
        assertEquals(slot, sent)
        // วันพระ/วันหยุดในชุดข้อมูลกลางมีคลิปครบ → ต้องมีคีย์คลิปส่งไปด้วย
        assertTrue("slot ต้องมีคีย์คลิปเสียงพูด", sent.voiceClips.isNotEmpty())
        assertTrue(sent.voiceClips.all { VoiceClipKeys.TEXT_BY_KEY.containsKey(it) })
    }

    @Test
    fun voiceClipKeys_roundTripThroughAlarmIntent() {
        val slot = ReminderSlot(
            fireAtEpochMs = fixedNow + 60_000L,
            targetDate = java.time.LocalDate.now(),
            timing = ReminderTiming.EVE,
            message = "พรุ่งนี้วันหยุด ชดเชยวันพ่อแห่งชาติ",
            isWanPhra = false,
            voiceClips = listOf(
                VoiceClipKeys.LEAD_EVE_HOLIDAY,
                VoiceClipKeys.SUBSTITUTE,
                VoiceClipKeys.HOLIDAY_FATHERS_DAY,
            ),
        )
        val intent = ReminderIntents.fireIntent(context, slot, isDebug = false)
        assertEquals(slot, ReminderIntents.slotFrom(intent))
    }

    @Test
    fun slotWithoutVoiceClipsExtra_decodesToEmptyList() {
        val intent = ReminderIntents.fireIntentBase(context)
            .putExtra(ReminderIntents.EXTRA_TARGET_DATE, "2026-12-16")
            .putExtra(ReminderIntents.EXTRA_TIMING, ReminderTiming.EVE.name)
            .putExtra(ReminderIntents.EXTRA_MESSAGE, "พรุ่งนี้วันพระ")
            .putExtra(ReminderIntents.EXTRA_FIRE_AT, fixedNow)
        val slot = ReminderIntents.slotFrom(intent)!!
        assertTrue("alarm รุ่นเก่าไม่มีคลิป → ต้องว่าง ไม่ใช่ null", slot.voiceClips.isEmpty())
    }
}
