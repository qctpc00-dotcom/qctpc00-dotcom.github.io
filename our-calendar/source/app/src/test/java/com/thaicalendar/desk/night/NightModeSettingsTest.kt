package com.thaicalendar.desk.night

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class NightModeSettingsTest {

    @Test
    fun defaults_areEnabledFrom2200To0600() {
        val s = NightModeSettings.DEFAULT
        assertTrue(s.enabled)
        assertEquals(22 * 60, s.startMinuteOfDay)
        assertEquals(6 * 60, s.endMinuteOfDay)
        assertEquals("22:00 – 06:00", s.mainRowSummary())
    }

    @Test
    fun overnightWindow_matchesFromStartAcrossMidnightUntilEndExclusive() {
        val s = NightModeSettings(enabled = true, startMinuteOfDay = 22 * 60, endMinuteOfDay = 6 * 60)
        assertFalse(s.isInNightWindow(21 * 60 + 59))
        assertTrue(s.isInNightWindow(22 * 60))
        assertTrue(s.isInNightWindow(23 * 60 + 59))
        assertTrue(s.isInNightWindow(0))
        assertTrue(s.isInNightWindow(5 * 60 + 59))
        assertFalse(s.isInNightWindow(6 * 60))
        assertFalse(s.isInNightWindow(14 * 60))
    }

    @Test
    fun sameDayWindow_matchesBetweenStartAndEndExclusive() {
        val s = NightModeSettings(enabled = true, startMinuteOfDay = 30, endMinuteOfDay = 5 * 60 + 30)
        assertFalse(s.isInNightWindow(29))
        assertTrue(s.isInNightWindow(30))
        assertTrue(s.isInNightWindow(3 * 60))
        assertTrue(s.isInNightWindow(5 * 60 + 29))
        assertFalse(s.isInNightWindow(5 * 60 + 30))
        assertFalse(s.isInNightWindow(23 * 60))
    }

    @Test
    fun disabledOrEqualTimes_neverEntersNightWindow() {
        val disabled = NightModeSettings(enabled = false, startMinuteOfDay = 22 * 60, endMinuteOfDay = 6 * 60)
        assertFalse(disabled.isInNightWindow(23 * 60))
        assertEquals("ปิดอยู่", disabled.mainRowSummary())

        val same = NightModeSettings(enabled = true, startMinuteOfDay = 22 * 60, endMinuteOfDay = 22 * 60)
        assertTrue(same.hasEmptyWindow)
        assertFalse(same.isInNightWindow(22 * 60))
        assertFalse(same.isInNightWindow(2 * 60))
        assertEquals("เวลาเริ่มและสิ้นสุดตรงกัน", same.mainRowSummary())
    }

    @Test
    fun sanitized_clampsAndRoundsDownTo15Minutes() {
        val dirty = NightModeSettings(enabled = true, startMinuteOfDay = 22 * 60 + 14, endMinuteOfDay = 9_999).sanitized()
        assertEquals(22 * 60, dirty.startMinuteOfDay)
        assertEquals(23 * 60 + 45, dirty.endMinuteOfDay)

        val negative = NightModeSettings(enabled = true, startMinuteOfDay = -50, endMinuteOfDay = 6 * 60 + 29).sanitized()
        assertEquals(0, negative.startMinuteOfDay)
        assertEquals(6 * 60 + 15, negative.endMinuteOfDay)
    }

    @Test
    fun formatting_usesArabicNumeralsAndBuddhistYear() {
        val zdt = ZonedDateTime.of(2026, 12, 14, 22, 5, 0, 0, ZoneId.of("Asia/Bangkok"))
        assertEquals("22:05", NightModeSettings.formatNightClock(zdt))
        assertEquals("วันจันทร์ที่ 14 ธันวาคม 2569", NightModeSettings.formatNightDateThai(LocalDate.of(2026, 12, 14)))
    }

    @Test
    fun burnInOffsetDp_staysWithinBoundsAndMovesOverTime() {
        val seen = mutableSetOf<Pair<Int, Int>>()
        for (m in 0 until NightModeSettings.MINUTES_PER_DAY) {
            val (dx, dy) = NightModeSettings.burnInOffsetDp(m)
            assertTrue("dx=$dx out of range", dx in -NightModeSettings.MAX_BURN_IN_SHIFT_X_DP..NightModeSettings.MAX_BURN_IN_SHIFT_X_DP)
            assertTrue("dy=$dy out of range", dy in -NightModeSettings.MAX_BURN_IN_SHIFT_Y_DP..NightModeSettings.MAX_BURN_IN_SHIFT_Y_DP)
            seen += (dx to dy)
        }
        assertTrue("offset should vary across minutes, got ${seen.size}", seen.size > 10)
    }

    @Test
    fun evaluator_requiresMonthRoute_noDrawing_noReminder_inWindow_and5MinIdle() {
        val s = NightModeSettings.DEFAULT
        val t0 = 10_000L
        val fiveMin = NightModeSettings.IDLE_REENTER_MS

        assertTrue(
            NightModeEvaluator.shouldShowNightScreen(
                settings = s,
                isOnMonthRoute = true,
                isDrawingInProgress = false,
                hasActiveReminder = false,
                currentMinuteOfDay = 22 * 60,
                nowElapsedMs = t0 + fiveMin,
                lastActivityElapsedMs = t0,
            ),
        )
        // ยังไม่ครบ 5 นาที
        assertFalse(
            NightModeEvaluator.shouldShowNightScreen(
                settings = s,
                isOnMonthRoute = true,
                isDrawingInProgress = false,
                hasActiveReminder = false,
                currentMinuteOfDay = 22 * 60,
                nowElapsedMs = t0 + fiveMin - 1L,
                lastActivityElapsedMs = t0,
            ),
        )
        // ไม่ได้อยู่หน้าเดือน (เช่น อยู่หน้าการตั้งค่า)
        assertFalse(
            NightModeEvaluator.shouldShowNightScreen(
                settings = s,
                isOnMonthRoute = false,
                isDrawingInProgress = false,
                hasActiveReminder = false,
                currentMinuteOfDay = 23 * 60,
                nowElapsedMs = t0 + fiveMin,
                lastActivityElapsedMs = t0,
            ),
        )
        // กำลังเขียนค้างอยู่
        assertFalse(
            NightModeEvaluator.shouldShowNightScreen(
                settings = s,
                isOnMonthRoute = true,
                isDrawingInProgress = true,
                hasActiveReminder = false,
                currentMinuteOfDay = 23 * 60,
                nowElapsedMs = t0 + fiveMin,
                lastActivityElapsedMs = t0,
            ),
        )
        // มีการ์ดเตือนแสดงอยู่ → ต้องหลีกทางให้ reminder-card
        assertFalse(
            NightModeEvaluator.shouldShowNightScreen(
                settings = s,
                isOnMonthRoute = true,
                isDrawingInProgress = false,
                hasActiveReminder = true,
                currentMinuteOfDay = 5 * 60 + 30,
                nowElapsedMs = t0 + fiveMin,
                lastActivityElapsedMs = t0,
            ),
        )
        // ถึงเวลาสิ้นสุด 06:00
        assertFalse(
            NightModeEvaluator.shouldShowNightScreen(
                settings = s,
                isOnMonthRoute = true,
                isDrawingInProgress = false,
                hasActiveReminder = false,
                currentMinuteOfDay = 6 * 60,
                nowElapsedMs = t0 + fiveMin,
                lastActivityElapsedMs = t0,
            ),
        )
    }
}
