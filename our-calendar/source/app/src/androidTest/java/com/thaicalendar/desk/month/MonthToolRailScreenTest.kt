package com.thaicalendar.desk.month

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkStoreRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.ToolMode
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.inkstore.InkStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

/**
 * 1.7-INT-001 (Story 7) บน `tc-api28` / `tc-api35` (ทาง `CANVAS`):
 * - ปุ่ม 5 ปุ่ม ≥ 72dp, semantics เลือกอยู่/ปิดใช้งาน และข้อความ TalkBack ตามสเปก
 * - จำสีข้าม recreate ด้วย `SharedPreferences` จริงผ่าน `MainActivity` → [MonthToolPrefsRecreateTest]
 * - เขียน 3 วัน → ยางลบลากข้ามช่อง 10–11 ลบ 2 เส้นด้วย `InkStore` จริง → ย้อนกลับครั้งเดียวคืนทั้งสอง → คงอยู่ใน DB
 * - Story 7 improve: ปุ่ม "ทำซ้ำ" ซ่อน/แสดงตาม `canRedo` แถบไม่ขยับ ทำซ้ำคืนเส้นด้วย `InkStore` จริงและคงอยู่ใน DB
 */
@RunWith(AndroidJUnit4::class)
class MonthToolRailScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val holidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes() = emptyList<com.thaicalendar.calendar.ThaiYearTypeEntry>()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun setScreen(vm: MonthViewModel) {
        rule.setContent {
            Box(Modifier.size(960.dp, 600.dp)) {
                MonthScreen(
                    viewModel = vm,
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun toolRail_fiveButtons_sizeLabelsAndSelectionSemantics() {
        val prefs = InMemoryToolPreferences()
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = UiTestClock(LocalDateTime.of(2026, 12, 10, 10, 0)),
            inkRepository = NoOpInkRepository,
            toolPreferences = prefs,
        )
        try {
            setScreen(vm)
            val density = context.resources.displayMetrics.density
            val tags = listOf(MonthTags.TOOL_PEN_BLUE, MonthTags.TOOL_PEN_RED, MonthTags.TOOL_PEN_BLACK, MonthTags.TOOL_ERASER, MonthTags.TOOL_UNDO)
            for (tag in tags) {
                val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue("$tag width ≥ 72dp", node.boundsInRoot.width / density >= 71.5f)
                assertTrue("$tag height ≥ 72dp", node.boundsInRoot.height / density >= 71.5f)
                assertFalse("$tag must not duplicate its label as Text", node.config.contains(SemanticsProperties.Text))
            }
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsSelected().assertContentDescriptionEquals("ปากกาน้ำเงิน เลือกอยู่")
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsNotSelected().assertIsEnabled().assertContentDescriptionEquals("ปากกาแดง")
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLACK).assertIsNotSelected().assertContentDescriptionEquals("ปากกาดำ")
            rule.onNodeWithTag(MonthTags.TOOL_ERASER).assertIsNotSelected().assertContentDescriptionEquals("ยางลบ")
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).assertIsNotEnabled().assertContentDescriptionEquals("ย้อนกลับ")

            // แตะย้อนกลับตอนว่าง: ไม่เกิดอะไร
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performClick()
            rule.waitForIdle()

            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsSelected().assertContentDescriptionEquals("ปากกาแดง เลือกอยู่")
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsNotSelected().assertContentDescriptionEquals("ปากกาน้ำเงิน")
            assertEquals(PenColor.RED, prefs.loadPenColor())

            rule.onNodeWithTag(MonthTags.TOOL_ERASER).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_ERASER).assertIsSelected().assertContentDescriptionEquals("ยางลบ เลือกอยู่")
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsNotSelected()

            // เขียน 1 เส้น (ในโหมดปากกา) → ย้อนกลับใช้งานได้
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLACK).performClick()
            rule.waitForIdle()
            drag(MonthTags.dayCell(LocalDate.of(2026, 12, 10)), 0.3f, 0.7f, MonthTags.dayCell(LocalDate.of(2026, 12, 10)), 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }
            assertEquals(PenColor.BLACK.argb, vm.uiState.value.strokes.single().color)
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).assertIsEnabled()
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.isEmpty() }
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).assertIsNotEnabled()
        } finally {
            vm.close()
        }
    }

    @Test
    fun realInkStore_eraseAcrossCellsThenSingleUndoRestoresBoth_andPersists() {
        val dbDir = File(context.cacheDir, "tools-test-${UUID.randomUUID()}").apply { mkdirs() }
        val dbFile = File(dbDir, "ink.db")
        val clock = UiTestClock(LocalDateTime.of(2026, 12, 10, 10, 0))
        val store = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        val repo = InkStoreRepository(store)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = clock,
            inkRepository = repo,
            toolPreferences = InMemoryToolPreferences(),
        )
        val d10 = LocalDate.of(2026, 12, 10)
        val d11 = LocalDate.of(2026, 12, 11)
        val d12 = LocalDate.of(2026, 12, 12)
        try {
            setScreen(vm)
            // เส้นแนวตั้งกลางช่อง 10, 11, 12 ธ.ค.
            for (d in listOf(d10, d11, d12)) {
                drag(MonthTags.dayCell(d), 0.5f, 0.55f, MonthTags.dayCell(d), 0.5f, 0.9f)
            }
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 3 && vm.uiState.value.strokes.none { it.deviceId == "local-pending" } }
            val byDate = vm.uiState.value.strokes.associateBy { it.date }

            // ยางลบ: ลากแนวนอนจากกลางช่อง 10 ถึงกลางช่อง 11 (ไม่ถึง 12)
            rule.onNodeWithTag(MonthTags.TOOL_ERASER).performClick()
            rule.waitForIdle()
            drag(MonthTags.dayCell(d10), 0.3f, 0.72f, MonthTags.dayCell(d11), 0.6f, 0.72f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }
            assertEquals(byDate.getValue(d12.toString()).id, vm.uiState.value.strokes.single().id)
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).assertIsEnabled()

            // ย้อนกลับครั้งเดียวคืนทั้งสองเส้น
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 3 }
            assertEquals(byDate.values.map { it.id }.toSet(), vm.uiState.value.strokes.map { it.id }.toSet())
        } finally {
            vm.close()
            repo.close()
        }

        // เปิด DB ใหม่: ผลลัพธ์อยู่ถาวร (3 เส้นมองเห็น)
        val store2 = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        try {
            val visible = runBlocking {
                withTimeout(5_000) {
                    store2.strokes(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).first()
                }
            }
            assertEquals(3, visible.size)
        } finally {
            store2.close()
            dbDir.deleteRecursively()
        }
    }

    /**
     * Story 7 improve (redo): ปุ่ม "ทำซ้ำ" ซ่อน (ไม่มี node ให้แตะ/TalkBack) จนกว่าจะย้อนกลับ, แถบไม่ขยับเมื่อปุ่มโผล่,
     * ปุ่มทั้ง 6 อยู่ในจอสูง 600dp, ทำซ้ำ 2 ครั้งคืนเส้นครบแล้วปุ่มหาย และผลคงอยู่ใน DB จริง (เปิดใหม่ไม่มีปุ่มทำซ้ำ)
     */
    @Test
    fun redoButton_hiddenUntilUndo_railDoesNotShift_redoRestoresStrokes_andPersists() {
        val dbDir = File(context.cacheDir, "redo-test-${UUID.randomUUID()}").apply { mkdirs() }
        val dbFile = File(dbDir, "ink.db")
        val clock = UiTestClock(LocalDateTime.of(2026, 12, 10, 10, 0))
        val store = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        val repo = InkStoreRepository(store)
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = clock,
            inkRepository = repo,
            toolPreferences = InMemoryToolPreferences(),
        )
        val d10 = LocalDate.of(2026, 12, 10)
        val railTags = listOf(MonthTags.TOOL_PEN_BLUE, MonthTags.TOOL_PEN_RED, MonthTags.TOOL_PEN_BLACK, MonthTags.TOOL_ERASER, MonthTags.TOOL_UNDO)
        try {
            setScreen(vm)
            rule.onNodeWithTag(MonthTags.TOOL_REDO).assertDoesNotExist()
            val boundsBefore = railTags.associateWith { rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }

            drag(MonthTags.dayCell(d10), 0.3f, 0.6f, MonthTags.dayCell(d10), 0.7f, 0.6f)
            drag(MonthTags.dayCell(d10), 0.3f, 0.85f, MonthTags.dayCell(d10), 0.7f, 0.85f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 2 && vm.uiState.value.strokes.none { it.deviceId == "local-pending" } }
            val written = vm.uiState.value.strokes.map { it.id }
            rule.onNodeWithTag(MonthTags.TOOL_REDO).assertDoesNotExist()

            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.isEmpty() }
            rule.waitForIdle()

            val redo = rule.onNodeWithTag(MonthTags.TOOL_REDO)
            redo.assertIsEnabled().assertHasClickAction().assertContentDescriptionEquals("ทำซ้ำ")
            val density = context.resources.displayMetrics.density
            val redoNode = redo.fetchSemanticsNode()
            assertTrue("redo width ≥ 72dp", redoNode.boundsInRoot.width / density >= 71.5f)
            assertTrue("redo height ≥ 72dp", redoNode.boundsInRoot.height / density >= 71.5f)
            assertFalse("redo must not duplicate its label as Text", redoNode.config.contains(SemanticsProperties.Text))
            val undoBounds = rule.onNodeWithTag(MonthTags.TOOL_UNDO).fetchSemanticsNode().boundsInRoot
            assertTrue("redo sits below undo", redoNode.boundsInRoot.top >= undoBounds.bottom)
            assertTrue("all 6 buttons fit in a 600dp-tall screen", redoNode.boundsInRoot.bottom / density <= 600.5f)
            for (tag in railTags) {
                assertEquals("$tag must not move when redo appears", boundsBefore.getValue(tag), rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot)
            }

            redo.performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }
            assertEquals(written.first(), vm.uiState.value.strokes.single().id)
            rule.onNodeWithTag(MonthTags.TOOL_REDO).performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 2 }
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_REDO).assertDoesNotExist()
            assertEquals(written.toSet(), vm.uiState.value.strokes.map { it.id }.toSet())

            // ย้อน → เขียนใหม่ → ปุ่มทำซ้ำหาย
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).performClick()
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_REDO).assertExists()
            drag(MonthTags.dayCell(d10), 0.3f, 0.7f, MonthTags.dayCell(d10), 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 2 }
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_REDO).assertDoesNotExist()
        } finally {
            vm.close()
            repo.close()
        }

        // เปิด DB ใหม่ (= เปิดแอปใหม่): เส้นที่ทำซ้ำยังอยู่ และ ViewModel ใหม่ไม่มีปุ่มทำซ้ำ
        val store2 = InkStore(context = context, dbFile = dbFile, clock = clock::epochMillis)
        val repo2 = InkStoreRepository(store2)
        val vm2 = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = clock,
            inkRepository = repo2,
            toolPreferences = InMemoryToolPreferences(),
        )
        try {
            val visible = runBlocking {
                withTimeout(5_000) {
                    store2.strokes(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).first()
                }
            }
            assertEquals(2, visible.size)
            assertFalse(vm2.toolState.value.canRedo)
            assertFalse(vm2.toolState.value.canUndo)
        } finally {
            vm2.close()
            repo2.close()
            dbDir.deleteRecursively()
        }
    }

    private fun newNoOpVm(prefs: InMemoryToolPreferences) = MonthViewModel(
        calendarEngine = CalendarEngine(),
        holidayProvider = holidays,
        clock = UiTestClock(LocalDateTime.of(2026, 12, 10, 10, 0)),
        inkRepository = NoOpInkRepository,
        toolPreferences = prefs,
    )

    /** TalkBack (semantics OnClick) เปลี่ยนเครื่องมือได้ และปุ่มที่ใช้งานได้มี click action */
    @Test
    fun talkBackClickAction_selectsRedAndEraser() {
        val prefs = InMemoryToolPreferences()
        val vm = newNoOpVm(prefs)
        try {
            setScreen(vm)
            for (tag in listOf(MonthTags.TOOL_PEN_BLUE, MonthTags.TOOL_PEN_RED, MonthTags.TOOL_PEN_BLACK, MonthTags.TOOL_ERASER)) {
                rule.onNodeWithTag(tag).assertHasClickAction()
            }
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsSelected().assertContentDescriptionEquals("ปากกาแดง เลือกอยู่")
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsNotSelected().assertContentDescriptionEquals("ปากกาน้ำเงิน")
            assertEquals(PenColor.RED, prefs.loadPenColor())

            rule.onNodeWithTag(MonthTags.TOOL_ERASER).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_ERASER).assertIsSelected().assertContentDescriptionEquals("ยางลบ เลือกอยู่")
            assertEquals(ToolMode.ERASER, vm.toolState.value.mode)
        } finally {
            vm.close()
        }
    }

    /** สันมือบนปุ่ม (touchMajor เกินเกณฑ์) ไม่เปลี่ยนเครื่องมือ */
    @Test
    fun palmOnPenRed_doesNotChangeSelection() {
        val prefs = InMemoryToolPreferences()
        val vm = newNoOpVm(prefs)
        try {
            setScreen(vm)
            val palmPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * context.resources.displayMetrics.density + 20f
            val node = rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).fetchSemanticsNode()
            val x = node.positionOnScreen.x + node.boundsInWindow.width / 2f
            val y = node.positionOnScreen.y + node.boundsInWindow.height / 2f
            val gesture = RawGesture()
            gesture.send(MotionEvent.ACTION_DOWN, listOf(x to y), touchMajor = palmPx)
            Thread.sleep(50)
            gesture.send(MotionEvent.ACTION_UP, listOf(x to y), touchMajor = palmPx)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsSelected()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsNotSelected()
            assertEquals(PenColor.BLUE, vm.toolState.value.penColor)
            assertEquals(0, prefs.saveCount)
        } finally {
            vm.close()
        }
    }

    /** ระหว่างลากบนช่องวันค้างไว้ (ยังไม่ยก) แตะย้อนกลับ/ยางลบด้วยนิ้วที่สองหรือ TalkBack ไม่มีผล */
    @Test
    fun toolTapsWhileDragHeldOpen_doNothing() {
        val prefs = InMemoryToolPreferences()
        val vm = newNoOpVm(prefs)
        val day10 = MonthTags.dayCell(LocalDate.of(2026, 12, 10))
        try {
            setScreen(vm)
            // มีอะไรให้ย้อน 1 ขั้น
            drag(day10, 0.3f, 0.7f, day10, 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }
            rule.onNodeWithTag(MonthTags.TOOL_UNDO).assertIsEnabled()
            val toolBefore = vm.toolState.value
            val strokesBefore = vm.uiState.value.strokes.map { it.id }

            val cell = rule.onNodeWithTag(day10).fetchSemanticsNode()
            val cx = cell.positionOnScreen.x + cell.boundsInWindow.width * 0.3f
            val cy = cell.positionOnScreen.y + cell.boundsInWindow.height * 0.5f
            val gesture = RawGesture()
            gesture.send(MotionEvent.ACTION_DOWN, listOf(cx to cy))
            for (i in 1..4) {
                Thread.sleep(16)
                gesture.send(MotionEvent.ACTION_MOVE, listOf((cx + i * 6f) to cy))
            }
            val heldX = cx + 24f
            rule.waitUntil(3_000) { vm.isDrawingInProgress.value }

            for (tag in listOf(MonthTags.TOOL_UNDO, MonthTags.TOOL_ERASER)) {
                val b = rule.onNodeWithTag(tag).fetchSemanticsNode()
                val bx = b.positionOnScreen.x + b.boundsInWindow.width / 2f
                val by = b.positionOnScreen.y + b.boundsInWindow.height / 2f
                // นิ้วที่สองแตะปุ่ม (POINTER_DOWN/UP ใน gesture เดียวกัน)
                gesture.send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(heldX to cy, bx to by))
                Thread.sleep(50)
                gesture.send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(heldX to cy, bx to by))
                rule.waitForIdle()
                // TalkBack ระหว่างล็อกก็ไม่มีผล
                rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
                rule.waitForIdle()
                assertTrue("drag must still be open", vm.isDrawingInProgress.value)
                assertEquals(toolBefore, vm.toolState.value)
                assertEquals(strokesBefore, vm.uiState.value.strokes.map { it.id })
            }

            gesture.send(MotionEvent.ACTION_UP, listOf(heldX to cy))
            rule.waitUntil(5_000) { !vm.isDrawingInProgress.value && vm.uiState.value.strokes.size == 2 }
            assertEquals(ToolMode.PEN, vm.toolState.value.mode)
        } finally {
            vm.close()
        }
    }

    /** ส่ง MotionEvent หลายนิ้วผ่าน UiAutomation ใน gesture เดียว (pointer id = ลำดับใน list) */
    private class RawGesture {
        private val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        private val downTime = SystemClock.uptimeMillis()

        fun send(action: Int, points: List<Pair<Float, Float>>, touchMajor: Float = 12f) {
            val props = Array(points.size) { i ->
                MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER }
            }
            val coords = Array(points.size) { i ->
                MotionEvent.PointerCoords().apply {
                    x = points[i].first; y = points[i].second; pressure = 1f; size = 0.05f
                    this.touchMajor = touchMajor; touchMinor = touchMajor
                }
            }
            val ev = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action, points.size, props, coords,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            ui.injectInputEvent(ev, true)
            ev.recycle()
        }
    }

    private class UiTestClock(start: LocalDateTime, private val zone: ZoneId = ZoneId.of("Asia/Bangkok")) : AppClock {
        private val epoch = start.atZone(zone).toInstant().toEpochMilli()
        override fun today(): LocalDate = Instant.ofEpochMilli(epochMillis()).atZone(zone).toLocalDate()
        override fun epochMillis(): Long = epoch
        override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()
        override fun millisUntilNextMidnight(): Long = 3_600_000L
    }

    @Test
    fun brushSizePopover_fiveCircleButtons_talkBack_perColorWidthAndAutoDismiss() {
        val prefs = InMemoryToolPreferences()
        val vm = MonthViewModel(
            calendarEngine = CalendarEngine(),
            holidayProvider = holidays,
            clock = UiTestClock(LocalDateTime.of(2026, 12, 10, 10, 0)),
            inkRepository = NoOpInkRepository,
            toolPreferences = prefs,
        )
        try {
            setScreen(vm)
            val density = context.resources.displayMetrics.density

            // จุดบอกขนาดมุมขวาบนของปุ่มปากกาทั้ง 3 สีต้องแสดงอยู่
            for (c in PenColor.entries) {
                rule.onNodeWithTag(MonthTags.penSizeBadge(c), useUnmergedTree = true).assertExists()
            }
            // แผงยังไม่เปิดในตอนเริ่ม
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertDoesNotExist()

            // แตะสีแดง (คนละสีกับสีน้ำเงินที่เลือกอยู่): สลับเป็นสีแดงทันทีโดยไม่เปิดแผง
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsSelected()
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertDoesNotExist()

            // กดค้างสีแดง: เปิดแผง 5 ปุ่มจุดกลมล้วน (ไม่มี Text บนปุ่ม) พร้อม TalkBack ครบ 5 ขนาด
            rule.onNodeWithTag(MonthTags.TOOL_PEN_RED).performSemanticsAction(SemanticsActions.OnLongClick)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertExists()
            for (size in PenBrushSize.entries) {
                val tag = MonthTags.brushSizeOption(size)
                val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue("$tag width >= 56dp", node.boundsInRoot.width / density >= 55.5f)
                assertTrue("$tag height >= 56dp", node.boundsInRoot.height / density >= 55.5f)
                assertFalse("$tag must have no text", node.config.contains(SemanticsProperties.Text))
                rule.onNodeWithTag(tag).assertContentDescriptionEquals(size.talkBackName)
            }
            rule.onNodeWithTag(MonthTags.brushSizeOption(PenBrushSize.NORMAL)).assertIsSelected()

            // เลือกขนาดใหญ่มาก (2.4x) ให้สีแดง -> แผงหุบทันที
            rule.onNodeWithTag(MonthTags.brushSizeOption(PenBrushSize.EXTRA_LARGE)).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertDoesNotExist()
            assertEquals(PenBrushSize.EXTRA_LARGE, prefs.loadPenBrushSize(PenColor.RED))

            // วาดเส้นสีแดง (2.4x) และสลับไปสีน้ำเงิน (ยังคง 1.0x) แล้ววาดอีกเส้น -> widthU ต่างกัน
            val d10 = LocalDate.of(2026, 12, 10)
            val d11 = LocalDate.of(2026, 12, 11)
            drag(MonthTags.dayCell(d10), 0.3f, 0.7f, MonthTags.dayCell(d10), 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 1 }

            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).performClick()
            rule.waitForIdle()
            drag(MonthTags.dayCell(d11), 0.3f, 0.7f, MonthTags.dayCell(d11), 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 2 }

            val redStroke = vm.uiState.value.strokes.first { it.color == PenColor.RED.argb }
            val blueStroke = vm.uiState.value.strokes.first { it.color == PenColor.BLUE.argb }
            assertTrue("RED (2.4x) widthU (${redStroke.widthU}) > BLUE (1.0x) widthU (${blueStroke.widthU})", redStroke.widthU > blueStroke.widthU * 2)

            // กดค้างที่ปุ่มน้ำเงินแล้วลากนิ้วไปปล่อยบนขนาดเล็กมาก (0.55x) -> เลือกทันทีและหุบแผง
            longPressAndDragTo(MonthTags.TOOL_PEN_BLUE, MonthTags.brushSizeOption(PenBrushSize.EXTRA_SMALL))
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertDoesNotExist()
            assertEquals(PenBrushSize.EXTRA_SMALL, prefs.loadPenBrushSize(PenColor.BLUE))

            // เปิดแผงของสีน้ำเงินแล้วเริ่มลากเขียนทันที: แผงต้องหุบเองและเส้นต้องถูกบันทึก (ไม่กินจุดแรก)
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).performSemanticsAction(SemanticsActions.OnLongClick)
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertExists()
            drag(MonthTags.dayCell(LocalDate.of(2026, 12, 12)), 0.3f, 0.7f, MonthTags.dayCell(LocalDate.of(2026, 12, 12)), 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 3 }
            rule.onNodeWithTag(MonthTags.BRUSH_SIZE_POPOVER).assertDoesNotExist()

            // แตะปุ่มสีน้ำเงินซ้ำ (กำลังเลือกอยู่): กรอบแดงหาย (ToolMode.NONE) และลากบนช่องวันไม่เกิดเส้น
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsNotSelected()
            assertEquals(ToolMode.NONE, vm.toolState.value.mode)
            drag(MonthTags.dayCell(LocalDate.of(2026, 12, 13)), 0.3f, 0.7f, MonthTags.dayCell(LocalDate.of(2026, 12, 13)), 0.7f, 0.7f)
            rule.waitForIdle()
            assertEquals(3, vm.uiState.value.strokes.size)

            // แตะปุ่มสีน้ำเงินอีกครั้ง: กรอบแดงกลับมาและเขียนได้ตามปกติ
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).performClick()
            rule.waitForIdle()
            rule.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsSelected()
            drag(MonthTags.dayCell(LocalDate.of(2026, 12, 13)), 0.3f, 0.7f, MonthTags.dayCell(LocalDate.of(2026, 12, 13)), 0.7f, 0.7f)
            rule.waitUntil(5_000) { vm.uiState.value.strokes.size == 4 }
        } finally {
            vm.close()
        }
    }

    private fun longPressAndDragTo(penTag: String, targetTag: String) {
        rule.waitForIdle()
        val startNode = rule.onNodeWithTag(penTag).fetchSemanticsNode()
        val x0 = startNode.positionOnScreen.x + startNode.boundsInWindow.width * 0.5f
        val y0 = startNode.positionOnScreen.y + startNode.boundsInWindow.height * 0.5f
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        fun send(action: Int, t: Long, px: Float, py: Float) {
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = px; y = py; pressure = 1f; size = 0.05f; touchMajor = 12f; touchMinor = 12f
                },
            )
            val ev = MotionEvent.obtain(downTime, t, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            ui.injectInputEvent(ev, true)
            ev.recycle()
        }
        send(MotionEvent.ACTION_DOWN, downTime, x0, y0)
        // ค้างให้เกิน PEN_LONG_PRESS_TIMEOUT_MS (380ms) จนแผงโผล่
        rule.waitUntil(2_000) {
            runCatching { rule.onNodeWithTag(targetTag).fetchSemanticsNode() }.isSuccess
        }
        val targetNode = rule.onNodeWithTag(targetTag).fetchSemanticsNode()
        val x1 = targetNode.positionOnScreen.x + targetNode.boundsInWindow.width * 0.5f
        val y1 = targetNode.positionOnScreen.y + targetNode.boundsInWindow.height * 0.5f
        for (i in 1..6) {
            Thread.sleep(16L)
            val f = i / 6f
            send(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis(), x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)
        }
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis(), x1, y1)
        rule.waitForIdle()
    }

    private fun drag(
        startTag: String,
        startFracX: Float,
        startFracY: Float,
        endTag: String,
        endFracX: Float,
        endFracY: Float,
        durationMs: Long = 200L,
    ) {
        rule.waitForIdle()
        val startNode = rule.onNodeWithTag(startTag).fetchSemanticsNode()
        val endNode = rule.onNodeWithTag(endTag).fetchSemanticsNode()
        val x0 = startNode.positionOnScreen.x + startNode.boundsInWindow.width * startFracX
        val y0 = startNode.positionOnScreen.y + startNode.boundsInWindow.height * startFracY
        val x1 = endNode.positionOnScreen.x + endNode.boundsInWindow.width * endFracX
        val y1 = endNode.positionOnScreen.y + endNode.boundsInWindow.height * endFracY
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })

        fun send(action: Int, t: Long, px: Float, py: Float) {
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    x = px; y = py; pressure = 1f; size = 0.05f; touchMajor = 12f; touchMinor = 12f
                },
            )
            val ev = MotionEvent.obtain(downTime, t, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            ui.injectInputEvent(ev, true)
            ev.recycle()
        }

        send(MotionEvent.ACTION_DOWN, downTime, x0, y0)
        val steps = (durationMs / 16L).toInt().coerceAtLeast(4)
        for (i in 1..steps) {
            Thread.sleep(16L)
            val f = i.toFloat() / steps
            send(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis(), x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)
        }
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis(), x1, y1)
        rule.waitForIdle()
    }
}
