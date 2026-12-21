package com.thaicalendar.desk.spike

import org.junit.Assert.assertEquals
import org.junit.Test

class InputRateMeterTest {

    @Test
    fun `no events gives 0 Hz`() {
        assertEquals(0, InputRateMeter().rateHz(nowMs = 5_000))
    }

    @Test
    fun `120 events within one second gives 120 Hz`() {
        val m = InputRateMeter()
        // ทุก ~8.33ms ใน 1 วินาที
        for (i in 0 until 120) m.record(1_000L + i * 1000L / 120)
        assertEquals(120, m.rateHz(nowMs = 1_999))
    }

    @Test
    fun `events older than one second are dropped`() {
        val m = InputRateMeter()
        for (i in 0 until 60) m.record(1_000L + i * 16L)
        // event สุดท้ายที่ 1_944 → ผ่านไปเกิน 1 วินาทีแล้ว
        assertEquals(0, m.rateHz(nowMs = 2_945))
    }

    @Test
    fun `no event for more than one second shows 0`() {
        val m = InputRateMeter()
        m.record(1_000)
        m.record(1_010)
        assertEquals(2, m.rateHz(nowMs = 1_500))
        assertEquals(0, m.rateHz(nowMs = 2_011))
    }

    @Test
    fun `window boundary - event exactly 1000ms old is excluded`() {
        val m = InputRateMeter()
        m.record(1_000)
        m.record(1_500)
        assertEquals(1, m.rateHz(nowMs = 2_000))
    }

    @Test
    fun `reset clears events`() {
        val m = InputRateMeter()
        m.record(1_000)
        m.reset()
        assertEquals(0, m.rateHz(nowMs = 1_001))
    }
}
