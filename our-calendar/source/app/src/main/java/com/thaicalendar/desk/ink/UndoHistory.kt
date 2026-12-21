package com.thaicalendar.desk.ink

import com.thaicalendar.ink.InkStroke
import com.thaicalendar.inkstore.InkAction
import java.time.YearMonth

/**
 * ประวัติย้อนกลับ (A10, Story 7) — pure Kotlin ทดสอบด้วยเวลาปลอมได้:
 * - กองเดียวทั้งแอป กรองด้วยเดือนที่เห็น ([popLatestFor]/[hasUndoable]) ไม่ล้างตอนพลิกเดือน
 * - เก็บได้ถึง [capacity] ขั้น (ขั้นเก่าสุดถูกตัดเมื่อเกิน) — สเปกต้องการอย่างน้อย 50 เพดาน 100
 * - ไม่มีการเขียน ลบ ย้อน หรือทำซ้ำ (= [push]/[popLatestFor]/[popRedoFor]/[touch]) นาน [expiryMs] ประวัติทั้งหมดหมดอายุ
 *   เวลาเป็น monotonic (`elapsedRealtimeMillis`) ไม่ใช้นาฬิกาเครื่อง
 * - อยู่ในหน่วยความจำเท่านั้น (ไม่เก็บลงดิสก์)
 * - กองทำซ้ำ (Story 7 improve, redo): ขั้นที่ย้อนแล้วเก็บผ่าน [pushRedo] กรองเดือน/วันแบบเดียวกับย้อนกลับ
 *   ([hasRedoable]/[hasRedoableForDate]/[popRedoFor]/[popRedoForDate]) ใช้อายุ [expiryMs] ร่วมกัน ([clear] ล้างทั้งสองกอง)
 *   และถูกล้างทั้งหมดเมื่อผู้ใช้เขียน/ลบใหม่ ([push]) แต่ไม่ล้างเมื่อขั้นกลับเข้ากองย้อนกลับจากการทำซ้ำ ([pushFromRedo])
 */
class UndoHistory(
    val capacity: Int = DEFAULT_CAPACITY,
    val expiryMs: Long = DEFAULT_EXPIRY_MS,
) {
    init {
        require(capacity >= 1) { "capacity must be >= 1" }
        require(expiryMs > 0L) { "expiryMs must be > 0" }
    }

    data class DatePage(val date: String, val page: Int)

    /**
     * หนึ่งขั้นย้อนกลับ
     * @param strokes เส้นที่เกี่ยวข้อง (การลบ: เส้นที่ถูกลบทั้งหมด ใช้แสดงคืนแบบ optimistic; การเขียน: เส้นที่เขียน)
     */
    class Entry(
        val action: InkAction,
        val month: YearMonth,
        val strokes: List<InkStroke>,
        /** วันที่ (`YYYY-MM-DD`) ที่รายการนี้กระทบ — ใช้กรองย้อนกลับเฉพาะวันใน `day-sheet` (Story 8) */
        val dates: Set<String> = strokes.mapTo(HashSet(strokes.size.coerceAtLeast(1))) { it.date },
        /** คู่ `(date, page)` ที่รายการนี้กระทบ — ใช้กรองย้อนกลับ/ทำซ้ำเฉพาะแผ่นใน `day-sheet` (Story 17) */
        val datePages: Set<DatePage> = strokes.mapTo(HashSet(strokes.size.coerceAtLeast(1))) { DatePage(it.date, it.page) },
    ) {
        internal var order: Long = -1L
        internal var redoOrder: Long = -1L
    }

    private val entries = ArrayList<Entry>()
    private var nextOrder: Long = 0L
    private val redoEntries = ArrayList<Entry>()
    private var nextRedoOrder: Long = 0L
    /** ขั้นทำซ้ำที่ `redoOrder` ต่ำกว่านี้ถูกล้างไปแล้วด้วย [push] — [reinsertRedo] ต้องไม่คืนกลับมา */
    private var redoFloor: Long = 0L
    private var undoFloor: Long = 0L
    private var lastActivityMs: Long? = null

    val size: Int
        get() = entries.size

    /** จำนวนขั้นในกองทำซ้ำ */
    val redoSize: Int
        get() = redoEntries.size

    fun isExpired(nowMs: Long): Boolean {
        val last = lastActivityMs ?: return false
        return nowMs - last >= expiryMs
    }

    /** มิลลิวินาทีที่เหลือก่อนหมดอายุ หรือ `null` ถ้าไม่มีอะไรให้หมดอายุ */
    fun millisUntilExpiry(nowMs: Long): Long? {
        val last = lastActivityMs ?: return null
        if (entries.isEmpty() && redoEntries.isEmpty()) return null
        return (last + expiryMs - nowMs).coerceAtLeast(0L)
    }

    /** บันทึกขั้นใหม่จากผู้ใช้ (การเขียน/การลบ) ต่ออายุ และล้างกองทำซ้ำทั้งหมด */
    fun push(entry: Entry, nowMs: Long) {
        expireIfNeeded(nowMs)
        redoEntries.clear()
        redoFloor = nextRedoOrder
        addUndo(entry)
        lastActivityMs = nowMs
    }

    /** คืนขั้นที่ทำซ้ำแล้วเข้ากองย้อนกลับ (ย้อนได้อีก) ต่ออายุ แต่ **ไม่** ล้างกองทำซ้ำ */
    fun pushFromRedo(entry: Entry, nowMs: Long) {
        expireIfNeeded(nowMs)
        addUndo(entry)
        lastActivityMs = nowMs
    }

    /** เก็บขั้นที่เพิ่งย้อนลงกองทำซ้ำ (บนสุด) และต่ออายุ */
    fun pushRedo(entry: Entry, nowMs: Long) {
        expireIfNeeded(nowMs)
        entry.redoOrder = nextRedoOrder++
        redoEntries.add(entry)
        while (redoEntries.size > capacity) redoEntries.removeAt(0)
        lastActivityMs = nowMs
    }

    private fun addUndo(entry: Entry) {
        entry.order = nextOrder++
        entries.add(entry)
        while (entries.size > capacity) entries.removeAt(0)
    }

    /** ต่ออายุโดยไม่เพิ่มขั้น (เช่น การลบที่ไม่โดนเส้นไหน — ไม่ใช้ตอนนี้แต่เปิดไว้ให้ ViewModel) */
    fun touch(nowMs: Long) {
        expireIfNeeded(nowMs)
        lastActivityMs = nowMs
    }

    fun hasUndoable(month: YearMonth, nowMs: Long): Boolean {
        if (isExpired(nowMs)) return false
        return entries.any { it.month == month }
    }

    /** Story 8: ใน `day-sheet` ย้อนได้เฉพาะรายการที่เกิดกับ [dateIso] เพียงวันเดียว (ไม่ย้อนการลบข้ามหลายวัน) */
    fun hasUndoableForDate(dateIso: String, nowMs: Long): Boolean {
        if (isExpired(nowMs)) return false
        return entries.any { it.dates.size == 1 && dateIso in it.dates }
    }

    /** Story 17: ใน `day-sheet` ย้อนได้เฉพาะรายการที่เกิดกับ `(dateIso, page)` เพียงแผ่นเดียว */
    fun hasUndoableForDatePage(dateIso: String, page: Int, nowMs: Long): Boolean {
        if (isExpired(nowMs)) return false
        val target = DatePage(dateIso, page)
        return entries.any { it.datePages.size == 1 && target in it.datePages }
    }

    /** เอาขั้นล่าสุดของ [month] ออก (การแตะย้อนกลับนับเป็นกิจกรรมที่ต่ออายุ) หรือ `null` ถ้าไม่มี/หมดอายุ */
    fun popLatestFor(month: YearMonth, nowMs: Long): Entry? {
        expireIfNeeded(nowMs)
        for (i in entries.indices.reversed()) {
            if (entries[i].month == month) {
                val entry = entries.removeAt(i)
                lastActivityMs = nowMs
                return entry
            }
        }
        return null
    }

    /** Story 8: เอาขั้นล่าสุดที่เกิดกับ [dateIso] เพียงวันเดียวออก (นับเป็นกิจกรรมที่ต่ออายุ 10 นาที) */
    fun popLatestForDate(dateIso: String, nowMs: Long): Entry? {
        expireIfNeeded(nowMs)
        for (i in entries.indices.reversed()) {
            val entry = entries[i]
            if (entry.dates.size == 1 && dateIso in entry.dates) {
                entries.removeAt(i)
                lastActivityMs = nowMs
                return entry
            }
        }
        return null
    }

    /** Story 17: เอาขั้นล่าสุดที่เกิดกับ `(dateIso, page)` เพียงแผ่นเดียวออก */
    fun popLatestForDatePage(dateIso: String, page: Int, nowMs: Long): Entry? {
        expireIfNeeded(nowMs)
        val target = DatePage(dateIso, page)
        for (i in entries.indices.reversed()) {
            val entry = entries[i]
            if (entry.datePages.size == 1 && target in entry.datePages) {
                entries.removeAt(i)
                lastActivityMs = nowMs
                return entry
            }
        }
        return null
    }

    fun hasRedoable(month: YearMonth, nowMs: Long): Boolean {
        if (isExpired(nowMs)) return false
        return redoEntries.any { it.month == month }
    }

    /** ใน `day-sheet` ทำซ้ำได้เฉพาะรายการที่เกิดกับ [dateIso] เพียงวันเดียว (เหมือน [hasUndoableForDate]) */
    fun hasRedoableForDate(dateIso: String, nowMs: Long): Boolean {
        if (isExpired(nowMs)) return false
        return redoEntries.any { it.dates.size == 1 && dateIso in it.dates }
    }

    /** Story 17: ใน `day-sheet` ทำซ้ำได้เฉพาะรายการที่เกิดกับ `(dateIso, page)` เพียงแผ่นเดียว */
    fun hasRedoableForDatePage(dateIso: String, page: Int, nowMs: Long): Boolean {
        if (isExpired(nowMs)) return false
        val target = DatePage(dateIso, page)
        return redoEntries.any { it.datePages.size == 1 && target in it.datePages }
    }

    /** เอาขั้นทำซ้ำล่าสุดของ [month] ออก (นับเป็นกิจกรรมที่ต่ออายุ) หรือ `null` ถ้าไม่มี/หมดอายุ */
    fun popRedoFor(month: YearMonth, nowMs: Long): Entry? =
        popRedo(nowMs) { it.month == month }

    /** เอาขั้นทำซ้ำล่าสุดที่เกิดกับ [dateIso] เพียงวันเดียวออก (นับเป็นกิจกรรมที่ต่ออายุ) */
    fun popRedoForDate(dateIso: String, nowMs: Long): Entry? =
        popRedo(nowMs) { it.dates.size == 1 && dateIso in it.dates }

    /** Story 17: เอาขั้นทำซ้ำล่าสุดที่เกิดกับ `(dateIso, page)` เพียงแผ่นเดียวออก */
    fun popRedoForDatePage(dateIso: String, page: Int, nowMs: Long): Entry? {
        val target = DatePage(dateIso, page)
        return popRedo(nowMs) { it.datePages.size == 1 && target in it.datePages }
    }

    private inline fun popRedo(nowMs: Long, predicate: (Entry) -> Boolean): Entry? {
        expireIfNeeded(nowMs)
        for (i in redoEntries.indices.reversed()) {
            if (predicate(redoEntries[i])) {
                val entry = redoEntries.removeAt(i)
                lastActivityMs = nowMs
                return entry
            }
        }
        return null
    }

    /**
     * คืนขั้นที่ [popRedoFor]/[popRedoForDate] เอาออกไปกลับที่เดิมในกองทำซ้ำ (ทำซ้ำล้มเหลว → ไม่เสียขั้น)
     * ไม่ต่ออายุ และทิ้งถ้าประวัติหมดอายุไปแล้ว
     */
    fun reinsertRedo(entry: Entry, nowMs: Long) {
        if (isExpired(nowMs)) {
            clear()
            return
        }
        if (entry.redoOrder < 0L) entry.redoOrder = nextRedoOrder++
        // ผู้ใช้เขียน/ลบใหม่หลังขั้นนี้ออกจากกอง → กองทำซ้ำถูกล้างแล้ว ไม่คืน; มีอยู่แล้ว (ตัวเดียวกัน) → ไม่ซ้ำ
        if (entry.redoOrder < redoFloor) return
        if (redoEntries.any { it === entry }) return
        var index = redoEntries.size
        while (index > 0 && redoEntries[index - 1].redoOrder > entry.redoOrder) index--
        redoEntries.add(index, entry)
        while (redoEntries.size > capacity) redoEntries.removeAt(0)
    }

    /** เอา [entry] (ตัวเดียวกัน) ออกจากกองย้อนกลับ — ใช้ถอนขั้นที่ใส่ไว้แบบ optimistic เมื่อทำซ้ำล้มเหลว */
    fun removeUndoEntry(entry: Entry): Boolean = entries.removeAll { it === entry }

    /** เอา [entry] (ตัวเดียวกัน) ออกจากกองทำซ้ำ — ใช้ถอนขั้นที่ใส่ไว้แบบ optimistic เมื่อย้อนกลับล้มเหลว */
    fun removeRedoEntry(entry: Entry): Boolean = redoEntries.removeAll { it === entry }

    /**
     * คืนขั้นที่ [popLatestFor] เอาออกไปกลับที่เดิม (ย้อนกลับล้มเหลว → ไม่เสียขั้น)
     * ไม่ต่ออายุ และทิ้งถ้าประวัติหมดอายุไปแล้ว
     */
    fun reinsert(entry: Entry, nowMs: Long) {
        if (isExpired(nowMs)) {
            clear()
            return
        }
        if (entry.order < 0L) entry.order = nextOrder++
        if (entry.order < undoFloor) return
        if (entries.any { it === entry }) return
        var index = entries.size
        while (index > 0 && entries[index - 1].order > entry.order) index--
        entries.add(index, entry)
        while (entries.size > capacity) entries.removeAt(0)
    }

    /** ลบขั้นของการเขียนเส้น [strokeId] ออกจากทั้งสองกอง (เขียนลง DB ล้มเหลว) */
    fun removeWrite(strokeId: String): Boolean {
        val match: (Entry) -> Boolean = { val a = it.action; a is InkAction.Write && a.strokeId == strokeId }
        val fromUndo = entries.removeAll(match)
        val fromRedo = redoEntries.removeAll(match)
        return fromUndo || fromRedo
    }

    /** ลบขั้นของการลบที่ใช้ [actionId] ออกจากทั้งสองกอง (บันทึกการลบล้มเหลว) */
    fun removeErase(actionId: String): Boolean {
        val match: (Entry) -> Boolean = { val a = it.action; a is InkAction.Erase && a.actionId == actionId }
        val fromUndo = entries.removeAll(match)
        val fromRedo = redoEntries.removeAll(match)
        return fromUndo || fromRedo
    }

    /** ล้างทั้งกองย้อนกลับและกองทำซ้ำ */
    fun clear() {
        entries.clear()
        redoEntries.clear()
        undoFloor = nextOrder
        redoFloor = nextRedoOrder
        lastActivityMs = null
    }

    private fun expireIfNeeded(nowMs: Long) {
        if (isExpired(nowMs)) clear()
    }

    companion object {
        const val DEFAULT_CAPACITY: Int = 100
        /** 10 นาที (A10) */
        const val DEFAULT_EXPIRY_MS: Long = 10L * 60L * 1000L
    }
}
