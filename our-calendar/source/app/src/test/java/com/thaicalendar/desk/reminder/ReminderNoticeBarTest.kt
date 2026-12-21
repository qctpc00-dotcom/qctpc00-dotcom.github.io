package com.thaicalendar.desk.reminder

import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.inkstore.StoreHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 13-UNIT-002: notice-bar "ปฏิทินเตือนไม่ได้" อยู่ลำดับท้ายสุด + ความพร้อม/ค่าเริ่มต้นการเตือน */
class ReminderNoticeBarTest {

    private fun notice(
        storeHealth: StoreHealth = StoreHealth.Healthy,
        rolledBack: Boolean = false,
        holidays: HolidayYearStatus = HolidayYearStatus.COMPLETE,
        reminderUnavailable: Boolean,
    ) = MonthPresenter.resolveNoticeBarText(storeHealth, rolledBack, holidays, 2569, reminderUnavailable)

    @Test
    fun reminderUnavailable_showsOnlyWhenNothingElse() {
        assertEquals("ปฏิทินเตือนไม่ได้ เรียกคนดูแลเครื่อง", notice(reminderUnavailable = true))
        assertNull(notice(reminderUnavailable = false))
        assertEquals(MonthPresenter.missingHolidayNotice(2569), notice(holidays = HolidayYearStatus.MISSING, reminderUnavailable = true))
        assertEquals(MonthPresenter.NOTICE_CLOCK_ROLLED_BACK, notice(rolledBack = true, reminderUnavailable = true))
        assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, notice(storeHealth = StoreHealth.StorageFull, reminderUnavailable = true))
    }

    @Test
    fun health_eitherCauseIsUnavailable() {
        assertFalse(ReminderHealth.OK.isUnavailable)
        assertTrue(ReminderHealth(cannotSchedule = true).isUnavailable)
        assertTrue(ReminderHealth(soundFailed = true).isUnavailable)
    }

    @Test
    fun defaults_matchExperience() {
        val d = ReminderSettings.DEFAULT
        assertTrue(d.wanPhraOn && d.holidayOn && d.stickerOn && d.eveOn && d.morningOn)
        assertEquals(18 * 60, d.eveMinuteOfDay)
        assertEquals(7 * 60, d.morningMinuteOfDay)
        assertTrue(d.isAnythingEnabled)
        assertTrue(ReminderSettings(wanPhraOn = false, holidayOn = false, stickerOn = true).isAnythingEnabled)
        assertFalse(ReminderSettings(wanPhraOn = false, holidayOn = false, stickerOn = false).isAnythingEnabled)
        assertFalse(ReminderSettings(eveOn = false, morningOn = false).isAnythingEnabled)
    }
}
