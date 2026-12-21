package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.ToolMode
import com.thaicalendar.desk.ink.ToolPreferences
import com.thaicalendar.desk.ink.UndoHistory
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * 1.7-UNIT-001: กติกาเครื่องมือใน [MonthViewModel] ครอบ I/O Matrix ของ Story 7 ทุกแถวที่เป็น logic
 * (แถวยกเลิกยางลบ/ปลายยางลบระดับ input อยู่ใน `MonthInkGestureRouterTest`, เดือน 3,000 เส้นอยู่ใน `CommittedStrokeRendererTest`)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MonthViewModelToolsTest {

    /** Fake InkStore แบบ append-only: erase/restore เป็นเหตุการณ์ เส้นที่มองเห็น = ไม่มี erase ที่ยังไม่ถูก restore */
    private class ToolsFakeRepository : InkRepository {
        private val all = ArrayList<InkStroke>()
        private val activeErases = HashMap<String, MutableSet<String>>() // strokeId -> actionIds
        val visibleFlow = MutableStateFlow<List<InkStroke>>(emptyList())
        val healthFlow = MutableStateFlow<StoreHealth>(StoreHealth.Healthy)
        override val health: StateFlow<StoreHealth> = healthFlow.asStateFlow()

        val calls = mutableListOf<String>()
        val eraseCalls = mutableListOf<Pair<List<String>, String>>()
        val undoCalls = mutableListOf<InkAction>()
        var writeGate: CompletableDeferred<Unit>? = null
        var writeResult: WriteResult<InkAction.Write>? = null
        var eraseResult: WriteResult<InkAction.Erase>? = null
        var undoResult: WriteResult<Int>? = null
        /** ผลของการเรียก undo ทีละครั้ง (ใช้ก่อน [undoResult]) */
        val undoResultQueue = ArrayDeque<WriteResult<Int>>()
        /** false = ไม่ส่งรายการใหม่ทันที (จำลอง Room ที่ส่งช้า) */
        var autoPublish = true

        fun seed(vararg strokes: InkStroke) {
            all.addAll(strokes)
            publish()
        }

        fun publish() {
            visibleFlow.value = all.filter { activeErases[it.id].isNullOrEmpty() }
        }

        override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> {
            val s = startDate.toString()
            val e = endDate.toString()
            return visibleFlow.map { list -> list.filter { it.date in s..e } }
        }

        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> {
            calls += "write:${draft.id}"
            writeGate?.await()
            writeResult?.let { return it }
            all += InkStroke(
                id = draft.id!!, date = draft.date, tool = draft.tool.code, color = draft.color,
                widthU = draft.widthU, points = draft.points, deviceId = "dev", createdAt = 1L,
            )
            if (autoPublish) publish()
            return WriteResult.Success(InkAction.Write(strokeId = draft.id!!))
        }

        override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> {
            calls += "erase:${strokeIds.joinToString(",")}"
            eraseCalls += strokeIds to actionId
            eraseResult?.let { return it }
            for (id in strokeIds) activeErases.getOrPut(id) { HashSet() }.add(actionId)
            if (autoPublish) publish()
            return WriteResult.Success(InkAction.Erase(actionId, strokeIds))
        }

        override suspend fun undo(action: InkAction): WriteResult<Int> {
            calls += "undo:${action.actionId}"
            undoCalls += action
            undoResultQueue.removeFirstOrNull()?.let { if (it !is WriteResult.Success) return it }
            undoResult?.let { return it }
            var n = 0
            when (action) {
                is InkAction.Write -> {
                    activeErases.getOrPut(action.strokeId) { HashSet() }.add(action.actionId)
                    n = 1
                }
                is InkAction.Erase -> for (set in activeErases.values) if (set.remove(action.actionId)) n++
            }
            if (autoPublish) publish()
            return WriteResult.Success(n)
        }

        override suspend fun lastLocalWrite(): Long? = null
    }

    private val holidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private var idCounter = 0

    private fun stroke(date: String = "2026-12-10", color: Int = PenColor.BLUE.argb, id: String = "s${idCounter++}"): InkStroke =
        InkStroke(
            id = id, date = date, tool = InkTool.FINGER.code, color = color, widthU = 120,
            points = listOf(StrokePoint(1000, 2000, 500, 0), StrokePoint(3000, 2100, 500, 20)),
            deviceId = MonthInkDefaults.PREVIEW_DEVICE_ID, createdAt = 1L,
        )

    private fun draftOf(s: InkStroke) = StrokeDraft(
        date = s.date, tool = InkTool.FINGER, color = s.color, widthU = s.widthU, points = s.points, id = s.id,
    )

    private class Env(val vm: MonthViewModel, val repo: ToolsFakeRepository, val clock: FakeAppClock, val prefs: ToolPreferences)

    private fun TestScope.newEnv(
        repo: ToolsFakeRepository = ToolsFakeRepository(),
        prefs: ToolPreferences = InMemoryToolPreferences(),
        clock: FakeAppClock = FakeAppClock(initialDate = LocalDate.of(2026, 12, 10)),
    ): Env {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = clock,
            inkRepository = repo,
            mainDispatcher = dispatcher,
            ioDispatcher = dispatcher,
            toolPreferences = prefs,
        )
        runCurrent()
        return Env(vm, repo, clock, prefs)
    }

    private fun Env.ids(): List<String> = vm.uiState.value.strokes.map { it.id }

    /** เลื่อนทั้งเวลา coroutine และนาฬิกา monotonic */
    private fun TestScope.advance(env: Env, ms: Long) {
        env.clock.advanceBy(ms)
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun selectRed_writesRedStroke_andColorPersistsAcrossNewViewModel_unreadablePrefsFallBackToBlue() = runTest {
        val prefs = InMemoryToolPreferences()
        val env = newEnv(prefs = prefs)
        try {
            assertEquals(PenColor.BLUE, env.vm.toolState.value.penColor)
            env.vm.selectPen(PenColor.RED)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.RED, env.vm.toolState.value.penColor)
            assertEquals(PenColor.RED, prefs.loadPenColor())
        } finally {
            env.vm.close()
        }
        // "ปิดแอปแล้วเปิดใหม่" = ViewModel ใหม่ที่อ่าน prefs เดิม
        val env2 = newEnv(prefs = prefs)
        try {
            assertEquals(PenColor.RED, env2.vm.toolState.value.penColor)
            assertEquals(ToolMode.PEN, env2.vm.toolState.value.mode)
            assertEquals(0xFFC81E28.toInt(), env2.vm.toolState.value.penColor.argb)
        } finally {
            env2.vm.close()
        }
        val broken = object : ToolPreferences {
            override fun loadPenColor(): PenColor = throw IllegalStateException("prefs unreadable")
            override fun savePenColor(color: PenColor) = throw IllegalStateException("prefs unwritable")
        }
        val env3 = newEnv(prefs = broken)
        try {
            assertEquals(PenColor.BLUE, env3.vm.toolState.value.penColor)
            env3.vm.selectPen(PenColor.BLACK) // เก็บไม่ได้ก็ไม่ crash
            assertEquals(PenColor.BLACK, env3.vm.toolState.value.penColor)
        } finally {
            env3.vm.close()
        }
        // ยางลบไม่ถูกจำ
        prefs.savePenColor(PenColor.BLACK)
        val env4 = newEnv(prefs = prefs)
        try {
            env4.vm.selectEraser()
            assertEquals(ToolMode.ERASER, env4.vm.toolState.value.mode)
        } finally {
            env4.vm.close()
        }
        val env5 = newEnv(prefs = prefs)
        try {
            assertEquals(ToolMode.PEN, env5.vm.toolState.value.mode)
            assertEquals(PenColor.BLACK, env5.vm.toolState.value.penColor)
        } finally {
            env5.vm.close()
        }
    }

    @Test
    fun eraseAcrossTwoDays_oneActionId_hidesImmediately_keepsDay12_andEmptyEraseIsNoOp() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke("2026-12-10")
        val b = stroke("2026-12-11")
        val c = stroke("2026-12-12")
        repo.seed(a, b, c)
        val env = newEnv(repo = repo)
        try {
            assertEquals(listOf(a.id, b.id, c.id), env.ids())
            env.vm.eraseStrokes(emptyList())
            runCurrent()
            assertTrue(repo.eraseCalls.isEmpty())
            assertFalse(env.vm.toolState.value.canUndo)

            env.vm.selectEraser()
            env.vm.eraseStrokes(listOf(a.id, b.id))
            // optimistic: หายทันทีก่อน DB ตอบ
            assertEquals(listOf(c.id), env.ids())
            assertTrue(env.vm.toolState.value.canUndo)
            runCurrent()
            assertEquals(1, repo.eraseCalls.size)
            assertEquals(listOf(a.id, b.id), repo.eraseCalls[0].first)
            assertEquals(listOf(c.id), env.ids())
            // ไม่มีเส้นใหม่ และ 12 ธ.ค. ยังอยู่
            assertEquals(1, env.vm.uiState.value.strokes.size)
            assertTrue(repo.calls.none { it.startsWith("write") })
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun eraserTipWhilePenSelected_erasesWithoutChangingSelectedTool() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke()
        repo.seed(a)
        val env = newEnv(repo = repo)
        try {
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.BLUE, env.vm.toolState.value.penColor)
            env.vm.setDrawingInProgress(true)
            env.vm.setDrawingInProgress(false)
            env.vm.eraseStrokes(listOf(a.id))
            runCurrent()
            assertTrue(env.ids().isEmpty())
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.BLUE, env.vm.toolState.value.penColor)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun write10InThreeColors_undo10_returnsToEmpty_undoFades_andExtraTapsDoNothing() = runTest {
        val env = newEnv()
        try {
            val colors = listOf(PenColor.BLUE, PenColor.RED, PenColor.BLACK)
            val written = (0 until 10).map { i ->
                val color = colors[i % 3]
                env.vm.selectPen(color)
                val s = stroke(color = color.argb)
                env.vm.commitStroke(draftOf(s), s)
                runCurrent()
                s
            }
            assertEquals(written.map { it.id }, env.ids())
            assertEquals(setOf(PenColor.BLUE.argb, PenColor.RED.argb, PenColor.BLACK.argb), env.vm.uiState.value.strokes.map { it.color }.toSet())
            for (i in 9 downTo 0) {
                assertTrue(env.vm.toolState.value.canUndo)
                env.vm.undo()
                // เส้นล่าสุดหายทันที (optimistic)
                assertEquals(written.take(i).map { it.id }, env.ids())
                runCurrent()
                assertEquals(written.take(i).map { it.id }, env.ids())
            }
            assertFalse(env.vm.toolState.value.canUndo)
            env.vm.undo()
            env.vm.undo()
            runCurrent()
            assertEquals(10, env.repo.undoCalls.size)
            assertTrue(env.ids().isEmpty())
            assertTrue(env.repo.undoCalls.all { it is InkAction.Write })
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun undoErase_restoresBothStrokesTogetherInOneTap() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke("2026-12-10")
        val b = stroke("2026-12-11")
        val c = stroke("2026-12-12")
        repo.seed(a, b, c)
        val env = newEnv(repo = repo)
        try {
            env.vm.eraseStrokes(listOf(a.id, b.id))
            runCurrent()
            assertEquals(listOf(c.id), env.ids())
            env.vm.undo()
            // ทั้งสองเส้นกลับมาทันทีในแตะเดียว
            assertEquals(setOf(a.id, b.id, c.id), env.ids().toSet())
            runCurrent()
            assertEquals(listOf(a.id, b.id, c.id), env.ids())
            assertEquals(1, repo.undoCalls.size)
            val action = repo.undoCalls[0] as InkAction.Erase
            assertEquals(repo.eraseCalls[0].second, action.actionId)
            assertFalse(env.vm.toolState.value.canUndo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun undoIsLimitedToDisplayedMonth_andComesBackWhenReturningWithin10Minutes() = runTest {
        val env = newEnv()
        try {
            val s = stroke("2026-12-10")
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            assertTrue(env.vm.toolState.value.canUndo)
            env.vm.goToNextMonth()
            runCurrent()
            assertEquals(YearMonth.of(2027, 1), env.vm.uiState.value.displayedMonth)
            assertFalse(env.vm.toolState.value.canUndo)
            env.vm.undo()
            runCurrent()
            assertTrue(env.repo.undoCalls.isEmpty())
            advance(env, 60_000L)
            env.vm.goToPreviousMonth()
            runCurrent()
            assertTrue(env.vm.toolState.value.canUndo)
            env.vm.undo()
            runCurrent()
            assertTrue(env.ids().isEmpty())
            // การเปลี่ยนเดือนไม่เปลี่ยนเครื่องมือ
            env.vm.selectEraser()
            env.vm.goToNextMonth()
            runCurrent()
            assertEquals(ToolMode.ERASER, env.vm.toolState.value.mode)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun historyExpiresAfter10MinutesWithoutActivity_buttonFadesAndTapDoesNothing() = runTest {
        val env = newEnv()
        try {
            val s = stroke()
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            advance(env, UndoHistory.DEFAULT_EXPIRY_MS - 1_000L)
            assertTrue(env.vm.toolState.value.canUndo)
            advance(env, 1_000L)
            assertFalse(env.vm.toolState.value.canUndo)
            env.vm.undo()
            runCurrent()
            assertTrue(env.repo.undoCalls.isEmpty())
            assertEquals(listOf(s.id), env.ids())
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun expiryUsesMonotonicClock_wallClockChangesDoNotMatter() = runTest {
        val env = newEnv()
        try {
            val s = stroke()
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            // ผู้ใช้ตั้งนาฬิกาเครื่องไปข้างหน้า 1 วัน → ประวัติยังไม่หมดอายุ
            env.clock.setWallDateTime(java.time.LocalDateTime.of(2026, 12, 10, 23, 0))
            env.vm.syncWithClock()
            runCurrent()
            assertTrue(env.vm.toolState.value.canUndo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun eraserRevertsToLastPenColorAfter30sIdle_waitsForLift_andLiftRestartsTimer() = runTest {
        val env = newEnv()
        try {
            env.vm.selectPen(PenColor.RED)
            env.vm.selectEraser()
            advance(env, 29_000L)
            assertEquals(ToolMode.ERASER, env.vm.toolState.value.mode)
            advance(env, 1_000L)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.RED, env.vm.toolState.value.penColor)

            // ครบ 30 วิระหว่างลาก → รอจนยกนิ้ว
            env.vm.selectEraser()
            advance(env, 10_000L)
            env.vm.setDrawingInProgress(true)
            advance(env, 25_000L)
            assertEquals(ToolMode.ERASER, env.vm.toolState.value.mode)
            env.vm.setDrawingInProgress(false)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)

            // ยกยางลบ = เริ่มนับใหม่
            env.vm.selectEraser()
            advance(env, 20_000L)
            env.vm.setDrawingInProgress(true)
            advance(env, 2_000L)
            env.vm.setDrawingInProgress(false) // t=22s
            advance(env, 25_000L) // 47s จากเลือก แต่ 25s จากยก
            assertEquals(ToolMode.ERASER, env.vm.toolState.value.mode)
            advance(env, 5_000L)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.RED, env.vm.toolState.value.penColor)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun eraserRevertAfterDeviceSleep_isCaughtOnResumeByMonotonicClock() = runTest {
        val env = newEnv()
        try {
            env.vm.selectEraser()
            // เครื่องหลับ: นาฬิกา monotonic เดินแต่ delay ของ coroutine ไม่เดิน
            env.clock.advanceBy(31_000L)
            env.vm.syncWithClock()
            runCurrent()
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun undoWhileWriteStillInFlight_hidesImmediately_ordersWriteThenUndo_andStaysHidden() = runTest {
        val repo = ToolsFakeRepository()
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        val env = newEnv(repo = repo)
        try {
            val s = stroke()
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            assertEquals(listOf(s.id), env.ids())
            env.vm.undo()
            assertTrue(env.ids().isEmpty())
            runCurrent()
            assertEquals("write:${s.id}", repo.calls.first())
            gate.complete(Unit)
            runCurrent()
            assertTrue("stroke must stay hidden after write lands", env.ids().isEmpty())
            assertTrue(repo.visibleFlow.value.isEmpty())
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun writeFailure_removesItsUndoStep() = runTest {
        val repo = ToolsFakeRepository()
        repo.writeResult = WriteResult.StorageFull
        val env = newEnv(repo = repo)
        try {
            val s = stroke()
            env.vm.commitStroke(draftOf(s), s)
            assertTrue(env.vm.toolState.value.canUndo)
            runCurrent()
            assertTrue(env.ids().isEmpty())
            assertFalse(env.vm.toolState.value.canUndo)
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, env.vm.uiState.value.noticeBarText)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun eraseFailure_restoresStrokes_showsNotice_andAddsNoUndoStep() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke()
        repo.seed(a)
        repo.eraseResult = WriteResult.StorageFull
        val env = newEnv(repo = repo)
        try {
            env.vm.eraseStrokes(listOf(a.id))
            assertTrue(env.ids().isEmpty())
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, env.vm.uiState.value.noticeBarText)
            assertFalse(env.vm.toolState.value.canUndo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun undoFailure_restoresPicture_showsNotice_andKeepsTheUndoStep() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke("2026-12-10")
        val b = stroke("2026-12-11")
        repo.seed(a, b)
        val env = newEnv(repo = repo)
        try {
            // ย้อนการลบล้มเหลว
            env.vm.eraseStrokes(listOf(a.id, b.id))
            runCurrent()
            repo.undoResult = WriteResult.Failure(11, "disk io")
            env.vm.undo()
            assertEquals(setOf(a.id, b.id), env.ids().toSet())
            runCurrent()
            assertTrue("picture returns to before the tap", env.ids().isEmpty())
            assertEquals(MonthPresenter.NOTICE_CORRUPTED, env.vm.uiState.value.noticeBarText)
            assertTrue(env.vm.toolState.value.canUndo)

            // ย้อนการเขียนล้มเหลว
            val s = stroke()
            repo.undoResult = null
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            repo.undoResult = WriteResult.StorageFull
            env.vm.undo()
            assertTrue(env.ids().isEmpty())
            runCurrent()
            assertEquals(listOf(s.id), env.ids())
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, env.vm.uiState.value.noticeBarText)

            // กลับมาเก็บได้ → ขั้นยังอยู่ครบตามลำดับ
            repo.undoResult = null
            repo.healthFlow.value = StoreHealth.Healthy
            env.vm.undo()
            runCurrent()
            assertTrue(env.ids().isEmpty())
            env.vm.undo()
            runCurrent()
            assertEquals(setOf(a.id, b.id), env.ids().toSet())
            assertNull(env.vm.uiState.value.noticeBarText)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun optimisticHideAndRestore_doNotFlickerWhenDbCatchesUpLate() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke()
        val b = stroke()
        repo.seed(a, b)
        repo.autoPublish = false
        val env = newEnv(repo = repo)
        try {
            env.vm.eraseStrokes(listOf(a.id))
            runCurrent() // erase สำเร็จ แต่ DB ยังส่งรายการเดิม (มี a)
            assertEquals(listOf(b.id), env.ids())
            // ย้อนทันทีก่อน DB ตามทัน
            env.vm.undo()
            runCurrent()
            assertEquals(setOf(a.id, b.id), env.ids().toSet())
            // DB ส่งรายการช้าตามลำดับเหตุการณ์จริง: (1) หลัง erase (ไม่มี a) (2) หลัง restore (มี a)
            repo.visibleFlow.value = listOf(b)
            runCurrent()
            assertEquals("restored stroke must not blink out", setOf(a.id, b.id), env.ids().toSet())
            repo.publish()
            runCurrent()
            assertEquals(setOf(a.id, b.id), env.ids().toSet())

            // ลบอีกครั้งแล้ว DB ส่งรายการเก่า (ยังมี a) ก่อนรายการใหม่ → a ต้องไม่กลับมา
            env.vm.eraseStrokes(listOf(a.id))
            runCurrent()
            repo.visibleFlow.value = listOf(a, b).map { it.copy() }
            runCurrent()
            assertEquals(listOf(b.id), env.ids())
            repo.publish()
            runCurrent()
            assertEquals(listOf(b.id), env.ids())
        } finally {
            env.vm.close()
        }
    }

    // ---- Story 7 improve: ทำซ้ำ (redo) — ครอบทุกแถวใน I/O Matrix ----

    @Test
    fun redo_writeAB_undoTwice_redoTwice_returnsAThenB_andButtonHides() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            val b = stroke()
            env.vm.commitStroke(draftOf(a), a)
            env.vm.commitStroke(draftOf(b), b)
            runCurrent()
            assertFalse(env.vm.toolState.value.canRedo)
            env.vm.undo()
            assertTrue("redo appears right after undo", env.vm.toolState.value.canRedo)
            env.vm.undo()
            runCurrent()
            assertTrue(env.ids().isEmpty())
            assertTrue(env.vm.toolState.value.canRedo)
            assertFalse(env.vm.toolState.value.canUndo)

            env.vm.redo()
            // optimistic: A กลับมาทันที และย้อนได้อีก
            assertEquals(listOf(a.id), env.ids())
            assertTrue(env.vm.toolState.value.canUndo)
            assertTrue(env.vm.toolState.value.canRedo)
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
            val restore = env.repo.undoCalls.last() as InkAction.Erase
            assertEquals(a.id, restore.actionId)
            assertEquals(listOf(a.id), restore.erasedStrokeIds)

            env.vm.redo()
            runCurrent()
            assertEquals(setOf(a.id, b.id), env.ids().toSet())
            assertEquals(setOf(a.id, b.id), env.repo.visibleFlow.value.map { it.id }.toSet())
            assertFalse(env.vm.toolState.value.canRedo)
            // กดเพิ่มไม่เกิดอะไร
            val calls = env.repo.calls.size
            env.vm.redo()
            runCurrent()
            assertEquals(calls, env.repo.calls.size)

            // ขั้นที่ทำซ้ำแล้วย้อนได้อีก (B ก่อน)
            env.vm.undo()
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
            assertTrue(env.vm.toolState.value.canRedo)
            env.vm.redo()
            runCurrent()
            assertEquals(setOf(a.id, b.id), env.ids().toSet())
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redoErase_threeStrokesInOneDrag_disappearTogether_newActionId_andUndoableAgain() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke("2026-12-10")
        val b = stroke("2026-12-11")
        val c = stroke("2026-12-12")
        val d = stroke("2026-12-13")
        repo.seed(a, b, c, d)
        val env = newEnv(repo = repo)
        try {
            env.vm.eraseStrokes(listOf(a.id, b.id, c.id))
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertEquals(listOf(a.id, b.id, c.id, d.id), env.ids())
            assertTrue(env.vm.toolState.value.canRedo)

            env.vm.redo()
            assertEquals("all three vanish at once", listOf(d.id), env.ids())
            runCurrent()
            assertEquals(listOf(d.id), env.ids())
            assertEquals(2, repo.eraseCalls.size)
            assertEquals(listOf(a.id, b.id, c.id), repo.eraseCalls[1].first)
            assertTrue("redo erase uses a fresh actionId", repo.eraseCalls[1].second != repo.eraseCalls[0].second)
            assertFalse(env.vm.toolState.value.canRedo)
            assertTrue(env.vm.toolState.value.canUndo)

            // ย้อนอีกครั้ง → restore ชุดของ actionId ใหม่
            env.vm.undo()
            runCurrent()
            assertEquals(listOf(a.id, b.id, c.id, d.id), env.ids())
            assertEquals(repo.eraseCalls[1].second, (repo.undoCalls.last() as InkAction.Erase).actionId)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun newWriteOrErase_clearsRedoStack() = runTest {
        val repo = ToolsFakeRepository()
        val x = stroke()
        repo.seed(x)
        val env = newEnv(repo = repo)
        try {
            val a = stroke()
            env.vm.commitStroke(draftOf(a), a)
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertTrue(env.vm.toolState.value.canRedo)
            val c = stroke()
            env.vm.commitStroke(draftOf(c), c)
            assertFalse(env.vm.toolState.value.canRedo)
            runCurrent()
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(x.id, c.id), env.ids())

            // ลบด้วยยางลบก็ล้างกองทำซ้ำ
            env.vm.undo()
            runCurrent()
            assertTrue(env.vm.toolState.value.canRedo)
            env.vm.eraseStrokes(listOf(x.id))
            runCurrent()
            assertFalse(env.vm.toolState.value.canRedo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redo_hiddenInOtherMonth_andAvailableAgainWhenReturning() = runTest {
        val env = newEnv()
        try {
            val s = stroke("2026-12-10")
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertTrue(env.vm.toolState.value.canRedo)
            env.vm.goToNextMonth()
            runCurrent()
            assertFalse(env.vm.toolState.value.canRedo)
            env.vm.redo()
            runCurrent()
            assertEquals(1, env.repo.undoCalls.size)
            env.vm.goToPreviousMonth()
            runCurrent()
            assertTrue(env.vm.toolState.value.canRedo)
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(s.id), env.ids())
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redo_inDaySheet_onlyForThatDay() = runTest {
        val env = newEnv()
        try {
            val s = stroke("2026-12-10")
            env.vm.commitStroke(draftOf(s), s)
            runCurrent()
            env.vm.undo()
            runCurrent()
            env.vm.openDaySheet(LocalDate.of(2026, 12, 11))
            runCurrent()
            assertFalse(env.vm.toolState.value.canRedo)
            env.vm.redo()
            runCurrent()
            assertEquals(1, env.repo.undoCalls.size)
            env.vm.closeDaySheet()
            env.vm.openDaySheet(LocalDate.of(2026, 12, 10))
            runCurrent()
            assertTrue(env.vm.toolState.value.canRedo)
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(s.id), env.ids())
            assertFalse(env.vm.toolState.value.canRedo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redo_expiresAfter10MinutesWithUndo() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            val b = stroke()
            env.vm.commitStroke(draftOf(a), a)
            env.vm.commitStroke(draftOf(b), b)
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertTrue(env.vm.toolState.value.canRedo)
            advance(env, UndoHistory.DEFAULT_EXPIRY_MS - 1_000L)
            assertTrue(env.vm.toolState.value.canRedo)
            advance(env, 1_000L)
            assertFalse(env.vm.toolState.value.canRedo)
            assertFalse(env.vm.toolState.value.canUndo)
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redo_expiresEvenWhenOnlyRedoStepsRemain() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            env.vm.commitStroke(draftOf(a), a)
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertFalse(env.vm.toolState.value.canUndo)
            assertTrue(env.vm.toolState.value.canRedo)
            advance(env, UndoHistory.DEFAULT_EXPIRY_MS)
            assertFalse(env.vm.toolState.value.canRedo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redoFailure_restoresPicture_showsNotice_andKeepsTheRedoStep() = runTest {
        val repo = ToolsFakeRepository()
        val a = stroke("2026-12-10")
        val b = stroke("2026-12-11")
        repo.seed(a, b)
        val env = newEnv(repo = repo)
        try {
            // ทำซ้ำการลบล้มเหลว (erase คืน StorageFull)
            env.vm.eraseStrokes(listOf(a.id, b.id))
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertEquals(listOf(a.id, b.id), env.ids())
            repo.eraseResult = WriteResult.StorageFull
            env.vm.redo()
            assertTrue(env.ids().isEmpty())
            runCurrent()
            assertEquals("picture returns to before the tap", listOf(a.id, b.id), env.ids())
            assertEquals(MonthPresenter.NOTICE_STORAGE_FULL, env.vm.uiState.value.noticeBarText)
            assertTrue(env.vm.toolState.value.canRedo)
            assertFalse("optimistic undo step withdrawn", env.vm.toolState.value.canUndo)

            // ทำซ้ำการเขียนล้มเหลว (undo คืน Failure)
            repo.eraseResult = null
            repo.healthFlow.value = StoreHealth.Healthy
            val s = stroke()
            env.vm.commitStroke(draftOf(s), s) // ล้างกองทำซ้ำของการลบ
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertEquals(listOf(a.id, b.id), env.ids())
            repo.undoResult = WriteResult.Failure(11, "disk io")
            env.vm.redo()
            assertEquals(listOf(a.id, b.id, s.id), env.ids())
            runCurrent()
            assertEquals(listOf(a.id, b.id), env.ids())
            assertEquals(MonthPresenter.NOTICE_CORRUPTED, env.vm.uiState.value.noticeBarText)
            assertTrue(env.vm.toolState.value.canRedo)

            // กลับมาเก็บได้ → ทำซ้ำสำเร็จ
            repo.undoResult = null
            repo.healthFlow.value = StoreHealth.Healthy
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(a.id, b.id, s.id), env.ids())
            assertFalse(env.vm.toolState.value.canRedo)
            assertNull(env.vm.uiState.value.noticeBarText)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun undoFailure_doesNotLeaveARedoStep() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            env.vm.commitStroke(draftOf(a), a)
            runCurrent()
            env.repo.undoResult = WriteResult.StorageFull
            env.vm.undo()
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
            assertFalse(env.vm.toolState.value.canRedo)
            assertTrue(env.vm.toolState.value.canUndo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun undoFailsWhileRedoAlreadyTapped_strokeShowsOnce_andOneUndoEmptiesHistory() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            env.vm.commitStroke(draftOf(a), a)
            runCurrent()
            env.repo.undoResultQueue.add(WriteResult.StorageFull) // undo ล้มเหลว, redo สำเร็จ
            env.vm.undo()
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
            assertTrue(env.vm.toolState.value.canUndo)
            env.vm.undo()
            runCurrent()
            assertTrue(env.ids().isEmpty())
            assertFalse("same step must not be on the undo stack twice", env.vm.toolState.value.canUndo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun redoFailsAfterNewWriteWhileInFlight_redoButtonStaysHidden() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            env.vm.commitStroke(draftOf(a), a)
            runCurrent()
            env.vm.undo()
            runCurrent()
            env.repo.undoResult = WriteResult.Failure(11, "disk io")
            env.vm.redo()
            val b = stroke()
            env.vm.commitStroke(draftOf(b), b)
            runCurrent()
            assertFalse(env.vm.toolState.value.canRedo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun writeFailsAfterUndoAndRedoWhileInFlight_leavesNoGhostStroke() = runTest {
        val repo = ToolsFakeRepository()
        val gate = CompletableDeferred<Unit>()
        repo.writeGate = gate
        val env = newEnv(repo = repo)
        try {
            val a = stroke()
            env.vm.commitStroke(draftOf(a), a)
            runCurrent()
            env.vm.undo()
            runCurrent()
            env.vm.redo()
            runCurrent()
            assertEquals(listOf(a.id), env.ids())
            repo.writeResult = WriteResult.StorageFull
            gate.complete(Unit)
            runCurrent()
            assertTrue("no ghost stroke after write fails", env.ids().isEmpty())
            assertFalse(env.vm.toolState.value.canUndo)
            assertFalse(env.vm.toolState.value.canRedo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun onAllInkCleared_clearsDisplayedStrokesUndoRedoAndTransientFailure() = runTest {
        val env = newEnv()
        try {
            val a = stroke()
            val b = stroke()
            env.vm.commitStroke(draftOf(a), a)
            env.vm.commitStroke(draftOf(b), b)
            runCurrent()
            env.vm.undo()
            runCurrent()
            assertTrue(env.vm.toolState.value.canUndo)
            assertTrue(env.vm.toolState.value.canRedo)
            assertEquals(listOf(a.id), env.ids())

            env.vm.onAllInkCleared()
            assertTrue(env.ids().isEmpty())
            assertFalse(env.vm.toolState.value.canUndo)
            assertFalse(env.vm.toolState.value.canRedo)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun voiceAndTone_toolLabelsHaveNoForbiddenWords() {
        val texts = PenColor.entries.flatMap { listOf(it.label, toolTalkBackLabel(it.talkBackName, true)) } +
            PenBrushSize.entries.flatMap { listOf(it.label, it.talkBackName) } +
            listOf("ยางลบ", "ย้อนกลับ", "ทำซ้ำ", toolTalkBackLabel("ยางลบ", true))
        for (t in texts) {
            for (bad in listOf("บันทึก", "เซฟ", "Undo", "undo")) {
                assertFalse("'$t' must not contain '$bad'", t.contains(bad))
            }
        }
    }

    @Test
    fun brushSize_defaultsToNormal_opensOnLongPress_togglesOffOnSameColorTap_andPersistsPerColor() = runTest {
        val prefs = InMemoryToolPreferences()
        val env = newEnv(prefs = prefs)
        try {
            val initial = env.vm.toolState.value
            assertFalse(initial.isBrushSizePopoverOpen)
            assertEquals(ToolMode.PEN, initial.mode)
            assertEquals(PenBrushSize.NORMAL, initial.activePenBrushSize)
            assertEquals(1.0f, initial.activeStrokeWidthMultiplier, 0.001f)

            // แตะสีอื่น (RED): สลับสีทันทีโดยไม่เปิดแผง
            env.vm.selectPen(PenColor.RED)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.RED, env.vm.toolState.value.penColor)
            assertFalse(env.vm.toolState.value.isBrushSizePopoverOpen)
            assertEquals(PenBrushSize.NORMAL, env.vm.toolState.value.activePenBrushSize)

            // แตะสีเดิมซ้ำ (RED): ปลดการเลือก (ToolMode.NONE, กรอบแดงหาย, เขียนไม่ได้)
            env.vm.selectPen(PenColor.RED)
            assertEquals(ToolMode.NONE, env.vm.toolState.value.mode)
            assertFalse(env.vm.toolState.value.isBrushSizePopoverOpen)

            // แตะสี RED อีกครั้ง: กลับมาเลือก RED เพื่อเขียนได้อีก
            env.vm.selectPen(PenColor.RED)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.RED, env.vm.toolState.value.penColor)

            // กดค้างที่ RED -> เปิดแผง -> เลือก EXTRA_LARGE -> ปิดแผงและจำให้ RED
            env.vm.openBrushSizePopover(PenColor.RED)
            assertTrue(env.vm.toolState.value.isBrushSizePopoverOpen)
            env.vm.selectPenBrushSize(PenBrushSize.EXTRA_LARGE)
            assertFalse(env.vm.toolState.value.isBrushSizePopoverOpen)
            assertEquals(PenBrushSize.EXTRA_LARGE, env.vm.toolState.value.brushSizeFor(PenColor.RED))
            assertEquals(2.4f, env.vm.toolState.value.activeStrokeWidthMultiplier, 0.001f)
            assertEquals(PenBrushSize.EXTRA_LARGE, prefs.loadPenBrushSize(PenColor.RED))
            assertEquals(PenBrushSize.NORMAL, prefs.loadPenBrushSize(PenColor.BLUE))

            // กดค้างที่ BLACK -> เปิดแผงและสลับเป็น BLACK -> ตั้งเป็น EXTRA_SMALL (0.55x)
            env.vm.openBrushSizePopover(PenColor.BLACK)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertEquals(PenColor.BLACK, env.vm.toolState.value.penColor)
            assertTrue(env.vm.toolState.value.isBrushSizePopoverOpen)
            env.vm.selectPenBrushSize(PenBrushSize.EXTRA_SMALL)
            assertEquals(0.55f, env.vm.toolState.value.activeStrokeWidthMultiplier, 0.001f)
            assertEquals(PenBrushSize.EXTRA_SMALL, prefs.loadPenBrushSize(PenColor.BLACK))
            assertEquals(PenBrushSize.EXTRA_LARGE, prefs.loadPenBrushSize(PenColor.RED))
            assertEquals(PenBrushSize.NORMAL, prefs.loadPenBrushSize(PenColor.BLUE))

            // เปิดแผงแล้วแตะยางลบ / dismissBrushSizePopover -> หุบแผง
            env.vm.openBrushSizePopover(PenColor.BLACK)
            assertTrue(env.vm.toolState.value.isBrushSizePopoverOpen)
            env.vm.selectEraser()
            assertFalse(env.vm.toolState.value.isBrushSizePopoverOpen)
            assertEquals(ToolMode.ERASER, env.vm.toolState.value.mode)

            // จากยางลบ แตะสี RED -> กลับมาใช้ RED ด้วยขนาด EXTRA_LARGE โดยไม่เปิดแผง
            env.vm.selectPen(PenColor.RED)
            assertEquals(ToolMode.PEN, env.vm.toolState.value.mode)
            assertFalse(env.vm.toolState.value.isBrushSizePopoverOpen)
            assertEquals(PenBrushSize.EXTRA_LARGE, env.vm.toolState.value.activePenBrushSize)

            env.vm.openBrushSizePopover(PenColor.RED)
            assertTrue(env.vm.toolState.value.isBrushSizePopoverOpen)
            env.vm.dismissBrushSizePopover()
            assertFalse(env.vm.toolState.value.isBrushSizePopoverOpen)
        } finally {
            env.vm.close()
        }
    }

    @Test
    fun penBrushSize_fromPrefValue_fallsBackToNormalOnUnknown() {
        assertEquals(PenBrushSize.NORMAL, PenBrushSize.fromPrefValue(null))
        assertEquals(PenBrushSize.NORMAL, PenBrushSize.fromPrefValue("invalid"))
        for (size in PenBrushSize.entries) {
            assertEquals(size, PenBrushSize.fromPrefValue(size.prefValue))
        }
    }
}
