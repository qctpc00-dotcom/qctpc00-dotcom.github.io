package com.thaicalendar.desk.ink

import com.thaicalendar.inkstore.InkAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * 1.7-UNIT-002: กติกาย้อนกลับ A10 (pure Kotlin + เวลาปลอม)
 * - ย้อนทีละขั้นจากล่าสุด เฉพาะเดือนที่เห็น ไม่ล้างเมื่อพลิกเดือน
 * - เก็บได้อย่างน้อย 50 ขั้น เพดาน 100
 * - ไม่มีการเขียน/ลบ/ย้อน 10 นาที → หมดอายุทั้งหมด (การแตะย้อนกลับต่ออายุ)
 * - ย้อนล้มเหลวคืนขั้นกลับที่เดิม
 */
class UndoHistoryTest {

    private val dec = YearMonth.of(2026, 12)
    private val jan = YearMonth.of(2027, 1)

    private fun write(id: String, month: YearMonth = dec) =
        UndoHistory.Entry(InkAction.Write(strokeId = id), month, emptyList())

    private fun erase(actionId: String, vararg ids: String, month: YearMonth = dec) =
        UndoHistory.Entry(InkAction.Erase(actionId, ids.toList()), month, emptyList())

    @Test
    fun write10_popsInReverseOrder_thenNothingLeft() {
        val h = UndoHistory()
        var t = 0L
        repeat(10) { h.push(write("s$it"), t); t += 1_000 }
        for (i in 9 downTo 0) {
            assertTrue(h.hasUndoable(dec, t))
            val e = h.popLatestFor(dec, t)!!
            assertEquals("s$i", (e.action as InkAction.Write).strokeId)
            t += 500
        }
        assertFalse(h.hasUndoable(dec, t))
        assertNull(h.popLatestFor(dec, t))
    }

    @Test
    fun filtersByDisplayedMonth_andKeepsOtherMonthEntries() {
        val h = UndoHistory()
        h.push(write("d1"), 0)
        h.push(write("j1", jan), 1)
        h.push(write("d2"), 2)
        assertTrue(h.hasUndoable(jan, 3))
        assertEquals("j1", (h.popLatestFor(jan, 3)!!.action as InkAction.Write).strokeId)
        assertFalse(h.hasUndoable(jan, 4))
        // ธ.ค. ยังอยู่ครบ
        assertEquals("d2", (h.popLatestFor(dec, 5)!!.action as InkAction.Write).strokeId)
        assertEquals("d1", (h.popLatestFor(dec, 6)!!.action as InkAction.Write).strokeId)
    }

    @Test
    fun capacityKeepsAtLeast50AndCapsAt100() {
        val h = UndoHistory()
        assertTrue(h.capacity in 50..100)
        repeat(130) { h.push(write("s$it"), it.toLong()) }
        assertEquals(100, h.size)
        var count = 0
        while (h.popLatestFor(dec, 200) != null) count++
        assertEquals(100, count)
    }

    @Test
    fun expiresAfter10MinutesWithoutActivity_monotonic() {
        val h = UndoHistory()
        h.push(write("a"), 1_000)
        assertTrue(h.hasUndoable(dec, 1_000 + 9 * 60_000))
        assertEquals(60_000L, h.millisUntilExpiry(1_000 + 9 * 60_000))
        assertFalse(h.hasUndoable(dec, 1_000 + 10 * 60_000))
        assertNull(h.popLatestFor(dec, 1_000 + 10 * 60_000))
        assertEquals(0, h.size)
    }

    @Test
    fun undoTapRenewsExpiry_andPushAfterExpiryStartsFresh() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(write("b"), 0)
        h.popLatestFor(dec, 9 * 60_000L) // ย้อน b ที่ 9 นาที → ต่ออายุ
        assertTrue(h.hasUndoable(dec, 18 * 60_000L))
        assertFalse(h.hasUndoable(dec, 19 * 60_000L))
        h.push(write("c"), 30 * 60_000L)
        assertEquals(1, h.size)
    }

    @Test
    fun reinsertRestoresOriginalPosition_evenAfterNewerPush() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(erase("e1", "x", "y"), 1)
        val popped = h.popLatestFor(dec, 2)!!
        h.push(write("b"), 3)
        h.reinsert(popped, 4)
        assertEquals("b", (h.popLatestFor(dec, 5)!!.action as InkAction.Write).strokeId)
        assertEquals("e1", h.popLatestFor(dec, 6)!!.action.actionId)
        assertEquals("a", (h.popLatestFor(dec, 7)!!.action as InkAction.Write).strokeId)
    }

    @Test
    fun removeWriteAndErase_dropMatchingEntries() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(erase("e1", "x"), 1)
        h.push(write("b"), 2)
        assertTrue(h.removeWrite("a"))
        assertTrue(h.removeErase("e1"))
        assertFalse(h.removeWrite("zzz"))
        assertEquals(1, h.size)
        assertEquals("b", (h.popLatestFor(dec, 3)!!.action as InkAction.Write).strokeId)
    }

    @Test
    fun daySheetScopedUndo_popsOnlySingleDateEntries_skipsMultiDayErase() {
        val h = UndoHistory()
        // ลบข้ามวัน (10 + 11) จากหน้าเดือน
        h.push(UndoHistory.Entry(InkAction.Erase("e-multi", listOf("s10", "s11")), dec, emptyList(), setOf("2026-12-10", "2026-12-11")), 0)
        // เขียน 1 เส้นในวันที่ 10
        h.push(UndoHistory.Entry(InkAction.Write("w10"), dec, emptyList(), setOf("2026-12-10")), 10)
        // เขียน 1 เส้นในวันที่ 11
        h.push(UndoHistory.Entry(InkAction.Write("w11"), dec, emptyList(), setOf("2026-12-11")), 20)

        // ใน day-sheet วันที่ 10: ย้อนครั้งแรกได้ w10, ครั้งที่สองไม่มี (ไม่ย้อน e-multi)
        assertTrue(h.hasUndoableForDate("2026-12-10", 30))
        val first = h.popLatestForDate("2026-12-10", 30)!!
        assertEquals("w10", (first.action as InkAction.Write).strokeId)
        assertFalse(h.hasUndoableForDate("2026-12-10", 40))
        assertNull(h.popLatestForDate("2026-12-10", 40))

        // กลับหน้าเดือน: e-multi และ w11 ยังย้อนได้ครบ
        assertEquals("w11", (h.popLatestFor(dec, 50)!!.action as InkAction.Write).strokeId)
        assertEquals("e-multi", h.popLatestFor(dec, 60)!!.action.actionId)
    }
    // ---- Story 7 improve: กองทำซ้ำ (redo) ----

    @Test
    fun redo_afterTwoUndos_returnsStepsInReverseOrder_andRedoneStepIsUndoableAgain() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(write("b"), 1)
        h.pushRedo(h.popLatestFor(dec, 2)!!, 2) // ย้อน b
        h.pushRedo(h.popLatestFor(dec, 3)!!, 3) // ย้อน a
        assertFalse(h.hasUndoable(dec, 4))
        assertTrue(h.hasRedoable(dec, 4))
        assertEquals(2, h.redoSize)

        val r1 = h.popRedoFor(dec, 5)!!
        assertEquals("a", (r1.action as InkAction.Write).strokeId)
        h.pushFromRedo(r1, 5)
        // ทำซ้ำแล้วกองทำซ้ำไม่ถูกล้าง
        assertTrue(h.hasRedoable(dec, 6))
        val r2 = h.popRedoFor(dec, 6)!!
        assertEquals("b", (r2.action as InkAction.Write).strokeId)
        h.pushFromRedo(r2, 6)
        assertFalse(h.hasRedoable(dec, 7))
        assertNull(h.popRedoFor(dec, 7))
        // ย้อนได้อีกตามลำดับ b, a
        assertEquals("b", (h.popLatestFor(dec, 8)!!.action as InkAction.Write).strokeId)
        assertEquals("a", (h.popLatestFor(dec, 9)!!.action as InkAction.Write).strokeId)
    }

    @Test
    fun userPush_clearsRedoStack_butPushFromRedoDoesNot() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(write("b"), 1)
        h.pushRedo(h.popLatestFor(dec, 2)!!, 2)
        h.pushRedo(h.popLatestFor(dec, 3)!!, 3)
        h.pushFromRedo(h.popRedoFor(dec, 4)!!, 4)
        assertEquals(1, h.redoSize)
        h.push(write("c"), 5)
        assertEquals(0, h.redoSize)
        assertFalse(h.hasRedoable(dec, 6))
        // แม้เขียนในเดือนอื่น กองทำซ้ำก็ถูกล้างทั้งหมด
        h.pushRedo(h.popLatestFor(dec, 7)!!, 7)
        h.push(write("j", jan), 8)
        assertFalse(h.hasRedoable(dec, 9))
    }

    @Test
    fun redo_isFilteredByMonth_andByDateInDaySheet_notClearedByScopeChange() {
        val h = UndoHistory()
        h.push(UndoHistory.Entry(InkAction.Write("w10"), dec, emptyList(), setOf("2026-12-10")), 0)
        h.push(UndoHistory.Entry(InkAction.Erase("e-multi", listOf("x", "y")), dec, emptyList(), setOf("2026-12-10", "2026-12-11")), 1)
        h.pushRedo(h.popLatestFor(dec, 2)!!, 2) // e-multi
        h.pushRedo(h.popLatestFor(dec, 3)!!, 3) // w10
        assertFalse(h.hasRedoable(jan, 4))
        assertNull(h.popRedoFor(jan, 4))
        assertFalse(h.hasRedoableForDate("2026-12-11", 4))
        assertTrue(h.hasRedoableForDate("2026-12-10", 4))
        assertEquals("w10", (h.popRedoForDate("2026-12-10", 5)!!.action as InkAction.Write).strokeId)
        // การลบข้ามวันไม่ทำซ้ำใน day-sheet แต่ยังอยู่สำหรับหน้าเดือน
        assertFalse(h.hasRedoableForDate("2026-12-10", 6))
        assertTrue(h.hasRedoable(dec, 6))
        assertEquals("e-multi", h.popRedoFor(dec, 7)!!.action.actionId)
    }

    @Test
    fun redoExpiresWithUndoHistory_after10Minutes_andRedoTapRenews() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(write("b"), 0)
        h.pushRedo(h.popLatestFor(dec, 0)!!, 0)
        h.pushRedo(h.popLatestFor(dec, 0)!!, 0)
        assertEquals(60_000L, h.millisUntilExpiry(9 * 60_000L))
        h.pushFromRedo(h.popRedoFor(dec, 9 * 60_000L)!!, 9 * 60_000L) // ทำซ้ำที่ 9 นาที → ต่ออายุ
        assertTrue(h.hasRedoable(dec, 18 * 60_000L))
        assertFalse(h.hasRedoable(dec, 19 * 60_000L))
        assertFalse(h.hasUndoable(dec, 19 * 60_000L))
        assertNull(h.popRedoFor(dec, 19 * 60_000L))
        assertEquals(0, h.redoSize)
        assertEquals(0, h.size)
    }

    @Test
    fun millisUntilExpiry_countsRedoOnlyHistory_andClearEmptiesBoth() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.pushRedo(h.popLatestFor(dec, 0)!!, 0)
        assertEquals(0, h.size)
        assertEquals(UndoHistory.DEFAULT_EXPIRY_MS, h.millisUntilExpiry(0))
        h.clear()
        assertEquals(0, h.redoSize)
        assertNull(h.millisUntilExpiry(0))
    }

    @Test
    fun redoFailure_reinsertRedoRestoresOrder_andRemoveUndoEntryDropsOptimisticStep() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(write("b"), 1)
        h.pushRedo(h.popLatestFor(dec, 2)!!, 2) // b
        h.pushRedo(h.popLatestFor(dec, 3)!!, 3) // a (บนสุด)
        val top = h.popRedoFor(dec, 4)!!
        h.pushFromRedo(top, 4)
        // ล้มเหลว: ถอนขั้น optimistic ออกจากกองย้อนกลับ แล้วคืนเข้ากองทำซ้ำที่เดิม
        assertTrue(h.removeUndoEntry(top))
        assertFalse(h.hasUndoable(dec, 5))
        h.reinsertRedo(top, 5)
        assertEquals("a", (h.popRedoFor(dec, 6)!!.action as InkAction.Write).strokeId)
        assertEquals("b", (h.popRedoFor(dec, 7)!!.action as InkAction.Write).strokeId)
    }

    @Test
    fun undoFailure_removeRedoEntryDropsOptimisticRedoStep_andRemoveWriteCoversRedoStack() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(erase("e1", "x"), 1)
        val popped = h.popLatestFor(dec, 2)!!
        h.pushRedo(popped, 2)
        assertTrue(h.removeRedoEntry(popped))
        h.reinsert(popped, 3)
        assertFalse(h.hasRedoable(dec, 4))
        assertEquals("e1", h.popLatestFor(dec, 4)!!.action.actionId)

        h.pushRedo(h.popLatestFor(dec, 5)!!, 5) // a เข้ากองทำซ้ำ
        assertTrue(h.removeWrite("a"))
        assertEquals(0, h.redoSize)
    }

    @Test
    fun removeErase_dropsMatchingEntryFromRedoStack() {
        val h = UndoHistory()
        h.push(erase("e1", "x"), 0)
        h.pushRedo(h.popLatestFor(dec, 1)!!, 1)
        assertEquals(1, h.redoSize)
        assertTrue(h.removeErase("e1"))
        assertEquals(0, h.redoSize)
        assertFalse(h.hasRedoable(dec, 2))
    }

    @Test
    fun reinsertAndReinsertRedo_skipSameEntryAlreadyPresent() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        val e = h.popLatestFor(dec, 1)!!
        h.pushRedo(e, 1)
        // ทำซ้ำระหว่างที่ย้อนยังไม่กลับ → e กลับเข้ากองย้อนกลับแล้ว; ย้อนล้มเหลวต้องไม่ใส่ซ้ำ
        h.pushFromRedo(h.popRedoFor(dec, 2)!!, 2)
        h.reinsert(e, 3)
        assertEquals(1, h.size)
        // ย้อนระหว่างที่ทำซ้ำยังไม่กลับ → e อยู่ในกองทำซ้ำแล้ว; ทำซ้ำล้มเหลวต้องไม่ใส่ซ้ำ
        h.pushRedo(h.popLatestFor(dec, 4)!!, 4)
        h.reinsertRedo(e, 5)
        assertEquals(1, h.redoSize)
    }

    @Test
    fun reinsertRedo_afterUserPush_isDropped() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.pushRedo(h.popLatestFor(dec, 1)!!, 1)
        val e = h.popRedoFor(dec, 2)!!
        h.pushFromRedo(e, 2)
        h.push(write("b"), 3) // ผู้ใช้เขียนใหม่ระหว่างที่ทำซ้ำยังไม่กลับ
        h.removeUndoEntry(e)
        h.reinsertRedo(e, 4) // ทำซ้ำล้มเหลว
        assertEquals(0, h.redoSize)
        assertFalse(h.hasRedoable(dec, 5))
    }

    @Test
    fun clear_dropsUndoAndRedoAndBlocksStaleReinsert() {
        val h = UndoHistory()
        h.push(write("a"), 0)
        h.push(write("b"), 1)
        val inFlightUndo = h.popLatestFor(dec, 2)!!
        h.pushRedo(inFlightUndo, 2)
        val inFlightRedo = h.popRedoFor(dec, 3)!!

        h.clear()
        assertEquals(0, h.size)
        assertEquals(0, h.redoSize)

        // ขั้นที่กำลัง in-flight ก่อนล้าง ต้องไม่กลับเข้ากองหลัง clear()
        h.reinsert(inFlightUndo, 4)
        h.reinsertRedo(inFlightRedo, 4)
        assertEquals(0, h.size)
        assertEquals(0, h.redoSize)
        assertFalse(h.hasUndoable(dec, 5))
        assertFalse(h.hasRedoable(dec, 5))
    }

    @Test
    fun datePageScope_filtersUndoAndRedoByPageWithinSameDay() {
        val h = UndoHistory()
        val entry0 = UndoHistory.Entry(
            action = InkAction.Write("s0"),
            month = dec,
            strokes = emptyList(),
            dates = setOf("2026-12-10"),
            datePages = setOf(UndoHistory.DatePage("2026-12-10", 0)),
        )
        val entry1 = UndoHistory.Entry(
            action = InkAction.Write("s1"),
            month = dec,
            strokes = emptyList(),
            dates = setOf("2026-12-10"),
            datePages = setOf(UndoHistory.DatePage("2026-12-10", 1)),
        )
        h.push(entry0, 0)
        h.push(entry1, 1)

        assertTrue(h.hasUndoableForDatePage("2026-12-10", 0, 2))
        assertTrue(h.hasUndoableForDatePage("2026-12-10", 1, 2))
        assertFalse(h.hasUndoableForDatePage("2026-12-10", 2, 2))

        // Undo only page 1 -> page 0 remains in undo stack
        val popped1 = h.popLatestForDatePage("2026-12-10", 1, 3)!!
        assertEquals("s1", popped1.action.actionId)
        h.pushRedo(popped1, 3)
        assertFalse(h.hasUndoableForDatePage("2026-12-10", 1, 4))
        assertTrue(h.hasUndoableForDatePage("2026-12-10", 0, 4))
        assertTrue(h.hasRedoableForDatePage("2026-12-10", 1, 4))
        assertFalse(h.hasRedoableForDatePage("2026-12-10", 0, 4))

        val redone1 = h.popRedoForDatePage("2026-12-10", 1, 5)!!
        assertEquals("s1", redone1.action.actionId)
    }
}
