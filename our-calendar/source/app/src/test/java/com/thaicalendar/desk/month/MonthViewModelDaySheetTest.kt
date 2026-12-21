package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * ทดสอบ logic ของ `day-sheet` ใน [MonthViewModel] และ [MonthPresenter] (Story 8, A9, A10):
 * - ข้อมูลวันเต็ม: ชื่อวันเต็ม, ข้างขึ้น-แรมพร้อมเลขเดือน, วันจีนเต็ม (ซ่อนเมื่อปิดวันจีน), ชื่อวันหยุดเต็ม
 * - ย้อนกลับเฉพาะวันใน `day-sheet` (ไม่ย้อนการลบข้ามหลายวันจากหน้าเดือน)
 * - ย่อกลับอัตโนมัติเมื่อไม่แตะ 2 นาที (รอยกนิ้วก่อนถ้ากำลังเขียนอยู่) และต่อเวลา 2 นาทีกลับเดือนปัจจุบันเมื่อดูเดือนอื่น
 * - ตรวจข้อความภาษาไทยไม่มีคำต้องห้าม ("ปิด", "บันทึก", "เซฟ", "เสร็จสิ้น", "Undo")
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModelDaySheetTest {

    private class FakeDaySheetRepo : InkRepository {
        private val all = ArrayList<InkStroke>()
        private val activeErases = HashMap<String, MutableSet<String>>()
        private val visibleFlow = MutableStateFlow<List<InkStroke>>(emptyList())
        override val health: StateFlow<StoreHealth> = MutableStateFlow<StoreHealth>(StoreHealth.Healthy).asStateFlow()

        fun seed(vararg strokes: InkStroke) {
            all.addAll(strokes)
            publish()
        }

        private fun publish() {
            visibleFlow.value = all.filter { activeErases[it.id].isNullOrEmpty() }
        }

        override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> {
            val s = startDate.toString()
            val e = endDate.toString()
            return visibleFlow.map { list -> list.filter { it.date in s..e } }
        }

        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> {
            val id = draft.id!!
            all += InkStroke(
                id = id,
                date = draft.date,
                tool = draft.tool.code,
                color = draft.color,
                widthU = draft.widthU,
                points = draft.points,
                deviceId = "dev",
                createdAt = 1L,
            )
            publish()
            return WriteResult.Success(InkAction.Write(strokeId = id))
        }

        override suspend fun erase(
            strokeIds: List<String>,
            actionId: String,
        ): WriteResult<InkAction.Erase> {
            for (id in strokeIds) {
                activeErases.getOrPut(id) { HashSet() }.add(actionId)
            }
            publish()
            return WriteResult.Success(InkAction.Erase(actionId = actionId, erasedStrokeIds = strokeIds))
        }

        override suspend fun undo(action: InkAction): WriteResult<Int> {
            when (action) {
                is InkAction.Write -> activeErases.getOrPut(action.strokeId) { HashSet() }.add("undo-${action.strokeId}")
                is InkAction.Erase -> {
                    for (id in action.erasedStrokeIds) activeErases[id]?.remove(action.actionId)
                }
            }
            publish()
            return WriteResult.Success(1)
        }

        override suspend fun lastLocalWrite(): Long? = null
    }

    private val dec10 = LocalDate.of(2026, 12, 10)
    private val dec11 = LocalDate.of(2026, 12, 11)

    private val holidayProvider = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? {
            if (date == dec10) {
                return ResolvedHoliday(
                    date = dec10,
                    name = "วันรัฐธรรมนูญแห่งราชอาณาจักรไทย",
                    displayLabel = "วันรัฐธรรมนูญ",
                    gov = true,
                    bank = true,
                    substitute = false,
                    source = HolidaySource.BUNDLED,
                )
            }
            return null
        }

        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun stroke(id: String, date: LocalDate): Pair<StrokeDraft, InkStroke> {
        val pts = listOf(StrokePoint(1000, 5000, 500, 0), StrokePoint(2000, 5000, 500, 16))
        val draft = StrokeDraft(
            date = date.toString(),
            tool = InkTool.FINGER,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 200,
            frameWidthUm = 0,
            points = pts,
            author = "",
            id = id,
        )
        val preview = InkStroke(
            id = id,
            date = date.toString(),
            tool = InkTool.FINGER.code,
            color = MonthInkDefaults.PEN_BLUE_ARGB,
            widthU = 200,
            points = pts,
            deviceId = "local",
            createdAt = 1L,
        )
        return draft to preview
    }

    private fun TestScope.newVm(
        repo: FakeDaySheetRepo = FakeDaySheetRepo(),
        today: LocalDate = dec10,
        initialMonth: YearMonth = YearMonth.from(today),
        showChinese: Boolean = true,
    ): Pair<MonthViewModel, FakeAppClock> {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = FakeAppClock(initialDate = today)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidayProvider,
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            initialShowChineseCalendar = showChinese,
            initialDisplayedMonth = initialMonth,
        )
        runCurrent()
        return vm to clock
    }

    @Test
    fun openDaySheet_exposesFullDayMetadata_andHidesChineseWhenDisabled() = runTest {
        val (vm, _) = newVm(showChinese = true)
        try {
            vm.openDaySheet(dec10)
            val cell = vm.uiState.value.openedDayCell
            assertNotNull(cell)
            assertEquals("พฤหัสบดี", cell!!.weekdayFullText)
            assertEquals("ธันวาคม 2569", cell.monthYearText)
            assertTrue("lunarFullText should contain เดือน", cell.lunarFullText?.contains("เดือน") == true)
            assertNotNull(cell.chineseFullText)
            assertEquals("วันรัฐธรรมนูญแห่งราชอาณาจักรไทย", cell.fullHolidayName)
            assertTrue(cell.isFullHolidayRed)

            // ปิดวันจีน → chineseFullText เป็น null
            vm.setShowChineseCalendar(false)
            assertNull(vm.uiState.value.openedDayCell!!.chineseFullText)

            vm.closeDaySheet()
            assertNull(vm.uiState.value.openedDayDate)
        } finally {
            vm.close()
        }
    }

    @Test
    fun daySheetUndo_onlyUndoesSingleDayEntries_neverCrossDayMonthErase() = runTest {
        val repo = FakeDaySheetRepo()
        val (_, s10Old) = stroke("s10-old", dec10)
        val (_, s11Old) = stroke("s11-old", dec11)
        repo.seed(s10Old, s11Old)
        val (vm, _) = newVm(repo = repo)
        try {
            // หน้าเดือนลบข้ามวัน (10 + 11)
            vm.eraseStrokes(listOf("s10-old", "s11-old"))
            runCurrent()
            assertEquals(0, vm.uiState.value.strokes.size)
            assertTrue(vm.toolState.value.canUndo)

            // เปิด day-sheet วันที่ 10 → ปุ่มย้อนกลับต้องจาง (การลบข้ามวันห้ามย้อนใน day-sheet)
            vm.openDaySheet(dec10)
            assertFalse(vm.toolState.value.canUndo)

            // เขียน 1 เส้นใน day-sheet วันที่ 10
            val (dNew, sNew) = stroke("s10-new", dec10)
            vm.commitStroke(dNew, sNew)
            runCurrent()
            assertTrue(vm.toolState.value.canUndo)
            assertEquals(listOf("s10-new"), vm.uiState.value.strokes.map { it.id })

            // แตะย้อนกลับครั้งที่ 1 → ย้อนเส้นที่เขียนในวันที่ 10
            vm.undo()
            runCurrent()
            assertTrue(vm.uiState.value.strokes.isEmpty())
            // ครั้งที่ 2 → ปุ่มย้อนกลับจาง ไม่ย้อนการลบข้ามวัน (10+11)
            assertFalse(vm.toolState.value.canUndo)
            vm.undo()
            runCurrent()
            assertTrue(vm.uiState.value.strokes.isEmpty())

            // ย่อกลับหน้าเดือน → การลบข้ามวันยังย้อนได้ตามปกติ
            vm.closeDaySheet()
            assertTrue(vm.toolState.value.canUndo)
            vm.undo()
            runCurrent()
            assertEquals(setOf("s10-old", "s11-old"), vm.uiState.value.strokes.map { it.id }.toSet())
        } finally {
            vm.close()
        }
    }

    @Test
    fun daySheetAutoCollapsesAfter2Minutes_waitsForPenUp_thenStartsMonthAutoReturn() = runTest {
        val jan2027 = YearMonth.of(2027, 1)
        val jan15 = LocalDate.of(2027, 1, 15)
        val (vm, clock) = newVm(today = dec10, initialMonth = jan2027)
        try {
            vm.openDaySheet(jan15)
            assertEquals(jan15, vm.uiState.value.openedDayDate)

            // กำลังเขียนตอนครบ 2 นาที → รอจนยกนิ้วก่อน
            vm.setDrawingInProgress(true)
            advanceTimeBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            clock.advanceBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            runCurrent()
            assertEquals(jan15, vm.uiState.value.openedDayDate)

            // ยกนิ้ว → ย่อกลับหน้าเดือนทันที แต่ยังอยู่ ม.ค. 2027
            vm.setDrawingInProgress(false)
            runCurrent()
            assertNull(vm.uiState.value.openedDayDate)
            assertEquals(jan2027, vm.uiState.value.displayedMonth)

            // กลับหน้าเดือนแล้วอยู่เดือนอื่น → นับ 2 นาทีกลับเดือนปัจจุบันต่อ (A9)
            advanceTimeBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS - 1_000L)
            runCurrent()
            assertEquals(jan2027, vm.uiState.value.displayedMonth)

            advanceTimeBy(1_000L)
            runCurrent()
            assertEquals(YearMonth.from(dec10), vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun syncWithClock_closesDaySheetAfter2Minutes_andReschedulesRemainingDurationOnEarlyWake() = runTest {
        val (vm, clock) = newVm(today = dec10)
        try {
            vm.openDaySheet(dec10)
            assertEquals(dec10, vm.uiState.value.openedDayDate)

            // เครื่องหลับไป 90 วินาทีแล้วตื่นก่อนครบ 2 นาที → syncWithClock ตั้งเวลาที่เหลืออีก 30 วินาที
            clock.advanceBy(90_000L)
            vm.syncWithClock()
            runCurrent()
            assertEquals(dec10, vm.uiState.value.openedDayDate)

            advanceTimeBy(29_000L)
            clock.advanceBy(29_000L)
            runCurrent()
            assertEquals(dec10, vm.uiState.value.openedDayDate)

            advanceTimeBy(1_000L)
            clock.advanceBy(1_000L)
            runCurrent()
            assertNull(vm.uiState.value.openedDayDate)

            // เปิดใหม่แล้วเครื่องหลับข้าม 2 นาที → syncWithClock ย่อกลับทันที
            vm.openDaySheet(dec10)
            clock.advanceBy(MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
            vm.syncWithClock()
            runCurrent()
            assertNull(vm.uiState.value.openedDayDate)
        } finally {
            vm.close()
        }
    }

    @Test
    fun midnightRolloverOnNonCurrentMonth_doesNotStartMonthAutoReturnWhileDaySheetOpen() = runTest {
        val jan2027 = YearMonth.of(2027, 1)
        val jan15 = LocalDate.of(2027, 1, 15)
        val (vm, clock) = newVm(today = dec10, initialMonth = jan2027)
        try {
            vm.openDaySheet(jan15)
            assertEquals(jan15, vm.uiState.value.openedDayDate)

            // ข้ามเที่ยงคืนไปวันที่ 11 ธ.ค. ขณะเปิด day-sheet อยู่เดือน ม.ค. 2027
            clock.setWallDateTime(dec11.atTime(0, 1))
            vm.syncWithClock()
            runCurrent()
            assertEquals(jan15, vm.uiState.value.openedDayDate)
            assertEquals(jan2027, vm.uiState.value.displayedMonth)

            // แตะหน้าจอทุก 1 นาทีใน day-sheet (เกิน 2 นาทีจากเที่ยงคืน) → ต้องไม่ถูก month auto-return ปิดหนี
            repeat(3) {
                advanceTimeBy(60_000L)
                clock.advanceBy(60_000L)
                vm.onUserInteraction()
                runCurrent()
            }
            assertEquals(jan15, vm.uiState.value.openedDayDate)
            assertEquals(jan2027, vm.uiState.value.displayedMonth)
        } finally {
            vm.close()
        }
    }

    @Test
    fun daySheetVocabulary_forbidsBannedWords() {
        val banned = listOf("ปิด", "บันทึก", "เซฟ", "เสร็จสิ้น", "Undo")
        for (word in banned) {
            assertFalse("Label must not contain '$word'", DAY_SHEET_COLLAPSE_LABEL.contains(word, ignoreCase = true))
        }
    }

    @Test
    fun multiPageDaySheet_addSelectCollapseTrailingEmptyAndPageScopedUndoRedo() = runTest {
        val repo = FakeDaySheetRepo()
        val (vm, _) = newVm(repo = repo)
        try {
            vm.openDaySheet(dec10)
            assertEquals(0, vm.uiState.value.openedDayPage)
            assertEquals(1, vm.uiState.value.openedDayPageCount)

            // เขียนบนแผ่น 1 (index 0)
            val (d0, p0) = stroke("s-p0", dec10)
            vm.commitStroke(d0, p0)
            runCurrent()

            // กดเพิ่มแผ่น → ไปแผ่น 2 (index 1), pageCount = 2
            vm.addDaySheetPage()
            assertEquals(1, vm.uiState.value.openedDayPage)
            assertEquals(2, vm.uiState.value.openedDayPageCount)
            // ยังไม่เขียนบนแผ่น 2 → ปุ่มย้อนกลับต้องปิด (เพราะแผ่น 1 อยู่คนละแผ่น)
            assertFalse(vm.toolState.value.canUndo)

            // เขียนบนแผ่น 2 (index 1)
            val (d1, p1) = stroke("s-p1", dec10)
            vm.commitStroke(d1.copy(page = 1), p1.copy(page = 1))
            runCurrent()
            assertTrue(vm.toolState.value.canUndo)

            // ย้อนกลับบนแผ่น 2 → ลบเฉพาะ s-p1, แผ่น 1 (s-p0) ยังอยู่ครบ
            vm.undo()
            runCurrent()
            assertEquals(listOf("s-p0"), vm.uiState.value.strokes.map { it.id })
            assertTrue(vm.toolState.value.canRedo)

            // ทำซ้ำบนแผ่น 2 → s-p1 กลับมา
            vm.redo()
            runCurrent()
            assertEquals(setOf("s-p0", "s-p1"), vm.uiState.value.strokes.map { it.id }.toSet())

            // เพิ่มแผ่นที่ 3 (index 2) แต่ไม่เขียน + ล็อกขณะกำลังลากเส้นห้ามสลับแผ่น
            vm.addDaySheetPage()
            assertEquals(2, vm.uiState.value.openedDayPage)
            assertEquals(3, vm.uiState.value.openedDayPageCount)
            vm.setDrawingInProgress(true)
            vm.goToPreviousDaySheetPage()
            assertEquals(2, vm.uiState.value.openedDayPage)
            vm.setDrawingInProgress(false)
            vm.goToPreviousDaySheetPage()
            assertEquals(1, vm.uiState.value.openedDayPage)
            vm.goToNextDaySheetPage()
            assertEquals(2, vm.uiState.value.openedDayPage)

            // ปิด day-sheet → แผ่น 3 ที่ว่างท้ายสุดยุบหาย, เปิดใหม่เหลือ 2 แผ่น
            vm.closeDaySheet()
            assertEquals(0, vm.uiState.value.openedDayPage)
            assertEquals(1, vm.uiState.value.openedDayPageCount)
            vm.openDaySheet(dec10, initialPage = 1)
            assertEquals(1, vm.uiState.value.openedDayPage)
            assertEquals(2, vm.uiState.value.openedDayPageCount)
        } finally {
            vm.close()
        }
    }
}
