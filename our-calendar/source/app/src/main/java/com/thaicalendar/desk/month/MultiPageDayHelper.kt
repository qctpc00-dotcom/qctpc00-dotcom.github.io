package com.thaicalendar.desk.month

import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke

/** รอบเวลาการวนสลับลายมือหลายแผ่นบนหน้าเดือน (มิลลิวินาที) */
const val MULTI_PAGE_CYCLE_INTERVAL_MS: Long = 3_500L

/**
 * ผลลัพธ์การแยกเส้นหมึกสำหรับหน้าเดือนเพื่อไม่ให้การวนสลับลายมือหลายแผ่นต้องอบ bitmap ทั้งเดือนซ้ำ (zero-rebake):
 * - [staticStrokes] เส้นของวันที่มี ≤ 1 แผ่นที่มีเส้น → อบลง `CommittedStrokeBitmapCache`
 * - [multiPageStrokesByDatePage] เส้นของวันที่มี ≥ 2 แผ่นที่มีเส้น แยกตาม `(dateIso, page)` → วาดทับบน `Canvas` เฉพาะแผ่นที่กำลังแสดง
 */
data class PartitionedMonthStrokes(
    val staticStrokes: List<InkStroke>,
    val multiPageStrokesByDatePage: Map<Pair<String, Int>, List<InkStroke>>,
)

/**
 * คำนวณแผนที่ `dateIso -> รายการ index ของแผ่นที่มีเส้น (เรียงน้อยไปมาก ไม่ซ้ำ)`
 */
fun nonEmptyPagesByDate(strokes: List<InkStroke>): Map<String, List<Int>> {
    if (strokes.isEmpty()) return emptyMap()
    val byDate = LinkedHashMap<String, MutableSet<Int>>()
    for (stroke in strokes) {
        byDate.getOrPut(stroke.date) { HashSet() }.add(stroke.page)
    }
    val result = LinkedHashMap<String, List<Int>>(byDate.size)
    for ((dateIso, pages) in byDate) {
        result[dateIso] = pages.sorted()
    }
    return result
}

/**
 * คืน index ของแผ่นที่กำลังแสดงอยู่สำหรับวัน [dateIso] บนหน้าเดือน
 * - วันที่มี 0 แผ่น → `0`
 * - วันที่มี 1 แผ่น หรือโหมดลดแอนิเมชัน ([reducedMotion]) → แผ่นแรกที่มีเส้น
 * - วันที่มี ≥ 2 แผ่น → วนตาม [cycleTick]
 */
fun displayedPageFor(
    dateIso: String,
    nonEmptyPagesByDate: Map<String, List<Int>>,
    cycleTick: Int,
    reducedMotion: Boolean,
): Int {
    val pages = nonEmptyPagesByDate[dateIso]
    if (pages.isNullOrEmpty()) return 0
    if (pages.size == 1 || reducedMotion) return pages[0]
    val idx = Math.floorMod(cycleTick, pages.size)
    return pages[idx]
}

/**
 * ข้อความป้ายมุมซ้ายบนของช่องวันที่มี ≥ 2 แผ่นที่มีเส้น หรือ `null` เมื่อมี ≤ 1 แผ่น
 * - ปกติ: `"1/N"` .. `"N/N"`
 * - โหมดลดแอนิเมชัน: `"N แผ่น"`
 */
fun badgeTextFor(
    dateIso: String,
    nonEmptyPagesByDate: Map<String, List<Int>>,
    cycleTick: Int,
    reducedMotion: Boolean,
): String? {
    val pages = nonEmptyPagesByDate[dateIso]
    if (pages == null || pages.size < 2) return null
    if (reducedMotion) return "${pages.size} แผ่น"
    val position = Math.floorMod(cycleTick, pages.size) + 1
    return "$position/${pages.size}"
}

/**
 * แยกเส้นของวันที่มี ≤ 1 แผ่นออกจากการวาดวันที่มี ≥ 2 แผ่น
 */
fun partitionMonthStrokes(
    strokes: List<InkStroke>,
    nonEmptyPagesByDate: Map<String, List<Int>>,
): PartitionedMonthStrokes {
    if (strokes.isEmpty()) {
        return PartitionedMonthStrokes(emptyList(), emptyMap())
    }
    val staticOut = ArrayList<InkStroke>(strokes.size)
    val multiOut = LinkedHashMap<Pair<String, Int>, MutableList<InkStroke>>()
    for (stroke in strokes) {
        val pages = nonEmptyPagesByDate[stroke.date]
        if (pages != null && pages.size >= 2) {
            multiOut.getOrPut(stroke.date to stroke.page) { ArrayList() }.add(stroke)
        } else {
            staticOut.add(stroke)
        }
    }
    return PartitionedMonthStrokes(
        staticStrokes = staticOut,
        multiPageStrokesByDatePage = multiOut,
    )
}

/**
 * กรองเส้นที่กำลังแสดงบนหน้าเดือน ณ [cycleTick] ปัจจุบัน (ใช้กับยางลบบนหน้าเดือนให้ลบเฉพาะแผ่นที่เห็นอยู่)
 */
fun visibleMonthStrokes(
    strokes: List<InkStroke>,
    nonEmptyPagesByDate: Map<String, List<Int>>,
    cycleTick: Int,
    reducedMotion: Boolean,
): List<InkStroke> {
    if (strokes.isEmpty()) return emptyList()
    return strokes.filter { stroke ->
        val pages = nonEmptyPagesByDate[stroke.date]
        if (pages == null || pages.size <= 1) {
            true
        } else {
            stroke.page == displayedPageFor(stroke.date, nonEmptyPagesByDate, cycleTick, reducedMotion)
        }
    }
}

/**
 * คำนวณจำนวนแผ่นเริ่มต้นเมื่อเปิด `day-sheet` ให้ครอบคลุมทั้ง [initialPage] และแผ่นสุดท้ายที่มีเส้น
 */
fun initialDaySheetPageCount(
    nonEmptyPages: List<Int>,
    initialPage: Int,
): Int {
    val maxNonEmpty = nonEmptyPages.maxOrNull() ?: 0
    return maxOf(initialPage + 1, maxNonEmpty + 1, 1).coerceAtMost(InkFormat.MAX_PAGES_PER_DAY)
}
