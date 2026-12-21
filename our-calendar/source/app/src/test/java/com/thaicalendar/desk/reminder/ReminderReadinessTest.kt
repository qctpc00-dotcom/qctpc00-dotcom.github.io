package com.thaicalendar.desk.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 14-UNIT-002: ความพร้อมของเครื่อง (ฟังก์ชันล้วน) — ทุกแถว I/O Matrix ที่เกี่ยวกับความพร้อม + คำแนะนำต่อยี่ห้อ */
class ReminderReadinessTest {

    private val ready = ReadinessInput(
        sdkInt = 34,
        canScheduleExactAlarms = true,
        notificationsEnabled = true,
        canUseFullScreenIntent = true,
        alarmVolume = 5,
        dndMode = DndMode.OFF,
        dndPolicyAllowsAlarms = true,
        soundFailed = false,
        deviceSecure = false,
    )

    @Test
    fun allGood_ready_noIssues() {
        val r = ReminderReadinessEvaluator.evaluate(ready)
        assertTrue(r.isReady)
        assertTrue(r.blocking.isEmpty())
        assertTrue(r.advisory.isEmpty())
        assertNull(r.firstBlocking)
    }

    @Test
    fun exactAlarmDenied_api31_blocks() {
        val r = ReminderReadinessEvaluator.evaluate(ready.copy(sdkInt = 31, canScheduleExactAlarms = false))
        assertEquals(listOf(ReadinessIssue.EXACT_ALARM_DENIED), r.blocking)
        assertFalse(r.isReady)
    }

    @Test
    fun notificationsDenied_blocksOnEveryApi() {
        assertEquals(
            listOf(ReadinessIssue.NOTIFICATIONS_DENIED),
            ReminderReadinessEvaluator.evaluate(ready.copy(sdkInt = 33, notificationsEnabled = false)).blocking,
        )
        for (sdk in listOf(28, 32)) {
            assertEquals(
                listOf(ReadinessIssue.NOTIFICATIONS_DENIED),
                ReminderReadinessEvaluator.evaluate(ready.copy(sdkInt = sdk, notificationsEnabled = false)).blocking,
            )
        }
    }

    @Test
    fun fullScreenDenied_api34_blocks_butIgnoredBelow34() {
        assertEquals(
            listOf(ReadinessIssue.FULL_SCREEN_DENIED),
            ReminderReadinessEvaluator.evaluate(ready.copy(sdkInt = 34, canUseFullScreenIntent = false)).blocking,
        )
        assertTrue(ReminderReadinessEvaluator.evaluate(ready.copy(sdkInt = 33, canUseFullScreenIntent = false)).isReady)
    }

    @Test
    fun alarmVolumeZero_blocks() {
        val r = ReminderReadinessEvaluator.evaluate(ready.copy(alarmVolume = 0))
        assertEquals(listOf(ReadinessIssue.ALARM_VOLUME_ZERO), r.blocking)
    }

    @Test
    fun dndTotalSilence_blocks() {
        val r = ReminderReadinessEvaluator.evaluate(ready.copy(dndMode = DndMode.TOTAL_SILENCE))
        assertEquals(listOf(ReadinessIssue.DND_BLOCKS_ALARMS), r.blocking)
    }

    @Test
    fun dndPriority_withoutAlarms_blocks_withAlarms_ok() {
        assertEquals(
            listOf(ReadinessIssue.DND_BLOCKS_ALARMS),
            ReminderReadinessEvaluator.evaluate(ready.copy(dndMode = DndMode.PRIORITY, dndPolicyAllowsAlarms = false)).blocking,
        )
        assertTrue(ReminderReadinessEvaluator.evaluate(ready.copy(dndMode = DndMode.PRIORITY, dndPolicyAllowsAlarms = true)).isReady)
    }

    @Test
    fun dndAlarmsOnly_ok() {
        assertTrue(ReminderReadinessEvaluator.evaluate(ready.copy(dndMode = DndMode.ALARMS_ONLY, dndPolicyAllowsAlarms = false)).isReady)
    }

    @Test
    fun soundFailed_blocks() {
        assertEquals(
            listOf(ReadinessIssue.SOUND_FAILED),
            ReminderReadinessEvaluator.evaluate(ready.copy(soundFailed = true)).blocking,
        )
    }

    @Test
    fun deviceSecure_isAdvisoryOnly_stillReady() {
        val r = ReminderReadinessEvaluator.evaluate(ready.copy(deviceSecure = true))
        assertTrue(r.isReady)
        assertEquals(listOf(ReadinessIssue.DEVICE_LOCK_SECURE), r.advisory)
    }

    @Test
    fun multipleIssues_orderedBySeverity_firstIsExactAlarm() {
        val r = ReminderReadinessEvaluator.evaluate(
            ready.copy(
                sdkInt = 34,
                canScheduleExactAlarms = false,
                notificationsEnabled = false,
                canUseFullScreenIntent = false,
                alarmVolume = 0,
                dndMode = DndMode.TOTAL_SILENCE,
                soundFailed = true,
                deviceSecure = true,
            ),
        )
        assertEquals(
            listOf(
                ReadinessIssue.EXACT_ALARM_DENIED,
                ReadinessIssue.NOTIFICATIONS_DENIED,
                ReadinessIssue.FULL_SCREEN_DENIED,
                ReadinessIssue.ALARM_VOLUME_ZERO,
                ReadinessIssue.DND_BLOCKS_ALARMS,
                ReadinessIssue.SOUND_FAILED,
            ),
            r.blocking,
        )
        assertEquals(ReadinessIssue.EXACT_ALARM_DENIED, r.firstBlocking)
        assertEquals(listOf(ReadinessIssue.DEVICE_LOCK_SECURE), r.advisory)
    }

    @Test
    fun everyIssue_hasThaiCauseText_andBlockingFlagMatches() {
        ReadinessIssue.entries.forEach { issue ->
            assertTrue(issue.name, issue.causeThai.isNotBlank())
            assertTrue(issue.name, issue.howToFixThai.isNotBlank())
            assertTrue(issue.name, issue.okThai.isNotBlank())
        }
        assertFalse(ReadinessIssue.DEVICE_LOCK_SECURE.isBlocking)
        assertTrue(ReadinessIssue.EXACT_ALARM_DENIED.isBlocking)
        assertEquals("เครื่องไม่อนุญาตให้ตั้งเวลาเตือน", ReadinessIssue.EXACT_ALARM_DENIED.causeThai)
        assertEquals("ห้ามรบกวนเปิดอยู่", ReadinessIssue.DND_BLOCKS_ALARMS.causeThai)
    }

    @Test
    fun applicableChecks_followApiLevelAndLock() {
        val api28 = ReminderReadinessEvaluator.applicableChecks(ready.copy(sdkInt = 28))
        assertTrue(ReadinessIssue.NOTIFICATIONS_DENIED in api28)
        assertFalse(ReadinessIssue.FULL_SCREEN_DENIED in api28)
        assertFalse(ReadinessIssue.DEVICE_LOCK_SECURE in api28)
        val api33 = ReminderReadinessEvaluator.applicableChecks(ready.copy(sdkInt = 33, deviceSecure = true))
        assertTrue(ReadinessIssue.NOTIFICATIONS_DENIED in api33)
        assertFalse(ReadinessIssue.FULL_SCREEN_DENIED in api33)
        assertTrue(ReadinessIssue.DEVICE_LOCK_SECURE in api33)
        assertTrue(ReadinessIssue.FULL_SCREEN_DENIED in ReminderReadinessEvaluator.applicableChecks(ready))
    }

    @Test
    fun brandFromManufacturer() {
        assertEquals(DeviceBrand.HUAWEI, DeviceBrand.fromManufacturer("HUAWEI"))
        assertEquals(DeviceBrand.HUAWEI, DeviceBrand.fromManufacturer("Honor"))
        assertEquals(DeviceBrand.AMAZON, DeviceBrand.fromManufacturer("Amazon"))
        assertEquals(DeviceBrand.OTHER, DeviceBrand.fromManufacturer("samsung"))
        assertEquals(DeviceBrand.OTHER, DeviceBrand.fromManufacturer(null))
    }

    @Test
    fun adviceFor_huawei_mentionsAppLaunchManualAndAlarmVolumeAndDnd() {
        val text = ReminderReadinessEvaluator.adviceFor("HUAWEI").joinToString("\n")
        assertTrue(text.contains("การจัดการแอปเปิดใช้งาน"))
        assertTrue(text.contains("จัดการด้วยตนเอง"))
        assertTrue(text.contains("เสียงนาฬิกาปลุก"))
        assertTrue(text.contains("ห้ามรบกวน"))
    }

    @Test
    fun adviceFor_amazon_mentionsAlarmVolumeNotSideButton() {
        val text = ReminderReadinessEvaluator.adviceFor("Amazon").joinToString("\n")
        assertTrue(text.contains("เสียงนาฬิกาปลุก"))
        assertTrue(text.contains("ปุ่มข้างเครื่อง"))
    }

    @Test
    fun adviceFor_other_generic_nonEmpty_andNoBrandSpecificText() {
        val text = ReminderReadinessEvaluator.adviceFor("Google").joinToString("\n")
        assertTrue(text.isNotBlank())
        assertFalse(text.contains("การจัดการแอปเปิดใช้งาน"))
    }

    @Test
    fun notificationsUsable_appOrReminderChannelOff_isFalse_missingChannelCountsAsOn() {
        assertTrue(ReminderReadinessEvaluator.notificationsUsable(appEnabled = true, reminderChannelImportance = null))
        assertTrue(ReminderReadinessEvaluator.notificationsUsable(appEnabled = true, reminderChannelImportance = 4))
        assertFalse(ReminderReadinessEvaluator.notificationsUsable(appEnabled = true, reminderChannelImportance = 0))
        assertFalse(ReminderReadinessEvaluator.notificationsUsable(appEnabled = false, reminderChannelImportance = null))
        assertFalse(ReminderReadinessEvaluator.notificationsUsable(appEnabled = false, reminderChannelImportance = 4))
    }
}
