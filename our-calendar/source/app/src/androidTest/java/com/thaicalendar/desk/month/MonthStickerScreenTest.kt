package com.thaicalendar.desk.month

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * Story 20 (CAP-12): ตรวจการแสดง `sticker-chip` บนช่องวันหน้าเดือน
 * - 1 ดวง: แสดงไอคอน + คำสั้น ชิดมุมซ้ายล่าง ไม่สร้าง `SemanticsProperties.Text` ซ้ำบน `DayCell`
 * - >= 2 ดวง: ย่อเป็นชิปไอคอนคู่สีเรียงแนวนอนสูงสุด 3 ดวง และเกิน 3 แสดงป้าย `+N` ไม่ชนป้าย "วันนี้" หรือ "2 แผ่น"
 * - ลายมือวาดทับชั้นบนสุด และการลากผ่านบริเวณชิปบนหน้าเดือนเขียนเส้นหมึกได้ตามปกติ (ไม่เพิ่มปุ่มบน `tool_rail`)
 */
@RunWith(AndroidJUnit4::class)
class MonthStickerScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val engine = CalendarEngine()
    private val emptyHolidays = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun resolved(type: StickerType, date: LocalDate) = ResolvedSticker(
        type = type,
        recurrence = StickerRecurrence.NONE,
        isRemindEnabled = true,
        anchorDate = date,
        backingRuleIds = listOf("rule-${type.id}"),
    )

    @Test
    fun single_multi_andOverflowStickers_renderAtBottomStart_withoutCollidingWithBadges_orLeakingTextSemantics() {
        val dec5 = LocalDate.of(2026, 12, 5)
        val dec15Today = LocalDate.of(2026, 12, 15)
        val dec20Overflow = LocalDate.of(2026, 12, 20)

        val multiPageStrokes = listOf(
            InkStroke(
                id = "s-p0",
                date = dec15Today.toString(),
                page = 0,
                tool = InkTool.STYLUS.code,
                color = 0xFF1546B0.toInt(),
                widthU = 160,
                points = listOf(StrokePoint(2000, 5000, 500, 0), StrokePoint(4000, 5200, 500, 16)),
                deviceId = "dev-1",
                createdAt = 1_000L,
            ),
            InkStroke(
                id = "s-p1",
                date = dec15Today.toString(),
                page = 1,
                tool = InkTool.STYLUS.code,
                color = 0xFFC81E28.toInt(),
                widthU = 160,
                points = listOf(StrokePoint(2500, 5500, 500, 0), StrokePoint(4500, 5600, 500, 16)),
                deviceId = "dev-1",
                createdAt = 2_000L,
            ),
        )

        val stickersByDate = mapOf(
            dec5 to listOf(resolved(StickerType.ELECTRIC_BILL, dec5)),
            dec15Today to listOf(
                resolved(StickerType.DOCTOR, dec15Today),
                resolved(StickerType.MEDICINE, dec15Today),
                resolved(StickerType.ALMS, dec15Today),
            ),
            dec20Overflow to listOf(
                resolved(StickerType.DOCTOR, dec20Overflow),
                resolved(StickerType.MEDICINE, dec20Overflow),
                resolved(StickerType.ALMS, dec20Overflow),
                resolved(StickerType.ELECTRIC_BILL, dec20Overflow),
                resolved(StickerType.WATER_BILL, dec20Overflow),
            ),
        )

        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = dec15Today,
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
            strokes = multiPageStrokes,
            stickersByDate = stickersByDate,
        )

        rule.setContent {
            Box(Modifier.requiredSize(960.dp, 600.dp)) {
                MonthScreenContent(
                    state = state,
                    onPreviousMonth = {},
                    onNextMonth = {},
                    onReturnToday = {},
                    fullScreenHeightDp = 600.dp,
                    reducedMotionOverride = true,
                    renderPathOverride = RenderPath.CANVAS,
                )
            }
        }

        // 1. วันที่มี 1 ดวง: ชิดซ้ายล่าง มีคำสั้น "ค่าไฟ" และไม่สร้าง Text semantics ซ้ำบน DayCell
        val dec5CellNode = rule.onNodeWithTag(MonthTags.dayCell(dec5))
            .assertIsDisplayed()
            .assertContentDescriptionContains("สติ๊กเกอร์ จ่ายค่าไฟ", substring = true)
            .fetchSemanticsNode()
        assertFalse(
            "DayCell merged node must not carry SemanticsProperties.Text",
            dec5CellNode.config.contains(SemanticsProperties.Text),
        )

        val dec5Chip = rule.onNodeWithTag(
            MonthTags.dayStickerChip(dec5, StickerType.ELECTRIC_BILL),
            useUnmergedTree = true,
        ).assertIsDisplayed().fetchSemanticsNode()
        assertEquals("ค่าไฟ", dec5Chip.config[StickerChipLabelKey])
        val dec5CellBounds = dec5CellNode.boundsInRoot
        val dec5ChipBounds = dec5Chip.boundsInRoot
        assertTrue(
            "Sticker chip should sit in bottom-left area of DayCell",
            dec5ChipBounds.top > dec5CellBounds.center.y && dec5ChipBounds.left < dec5CellBounds.center.x,
        )

        // 2. วันนี้ + 2 แผ่น + สติ๊กเกอร์ 3 ดวง: ย่อเป็นไอคอนล้วน ไม่ทับป้าย "วันนี้" หรือ "2 แผ่น"
        val pageBadgeBounds = rule.onNodeWithTag(MonthTags.dayPageBadge(dec15Today), useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        val slotBounds = rule.onNodeWithTag(MonthTags.dayStickerSlot(dec15Today), useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Sticker slot top (${slotBounds.top}) must stay strictly below multi-page badge bottom (${pageBadgeBounds.bottom})",
            slotBounds.top >= pageBadgeBounds.bottom + 2f,
        )
        for (type in listOf(StickerType.DOCTOR, StickerType.MEDICINE, StickerType.ALMS)) {
            val node = rule.onNodeWithTag(MonthTags.dayStickerChip(dec15Today, type), useUnmergedTree = true)
                .assertIsDisplayed()
                .fetchSemanticsNode()
            assertEquals("", node.config[StickerChipLabelKey])
        }
        rule.onNodeWithTag(MonthTags.dayStickerOverflow(dec15Today), useUnmergedTree = true)
            .assertDoesNotExist()

        // 3. วันที่มี 5 ดวง: แสดง 3 ไอคอนแรก + ป้าย "+2"
        for (type in listOf(StickerType.DOCTOR, StickerType.MEDICINE, StickerType.ALMS)) {
            rule.onNodeWithTag(MonthTags.dayStickerChip(dec20Overflow, type), useUnmergedTree = true)
                .assertIsDisplayed()
        }
        rule.onNodeWithTag(MonthTags.dayStickerChip(dec20Overflow, StickerType.ELECTRIC_BILL), useUnmergedTree = true)
            .assertDoesNotExist()
        val overflowNode = rule.onNodeWithTag(MonthTags.dayStickerOverflow(dec20Overflow), useUnmergedTree = true)
            .assertIsDisplayed()
            .fetchSemanticsNode()
        assertEquals("+2", overflowNode.config[StickerChipLabelKey])
    }

    @Test
    fun draggingOverStickerChipOnMonthScreen_commitsInkStrokeNormally_andToolRailHasNoStickerButton() {
        val dec8 = LocalDate.of(2026, 12, 8)
        val repoWithSticker = object : InkRepository by NoOpInkRepository {
            override fun stickers(
                startDate: LocalDate,
                endDate: LocalDate,
            ): Flow<Map<LocalDate, List<ResolvedSticker>>> =
                flowOf(mapOf(dec8 to listOf(resolved(StickerType.DOCTOR, dec8))))

            override suspend fun getStickers(
                startDate: LocalDate,
                endDate: LocalDate,
            ): Map<LocalDate, List<ResolvedSticker>> =
                mapOf(dec8 to listOf(resolved(StickerType.DOCTOR, dec8)))
        }
        val clock = object : AppClock {
            override fun today(): LocalDate = dec8
            override fun epochMillis(): Long = 1_796_700_000_000L
            override fun elapsedRealtimeMillis(): Long = 20_000L
            override fun millisUntilNextMidnight(): Long = 86_400_000L
        }
        val vm = MonthViewModel(
            calendarEngine = engine,
            holidayProvider = emptyHolidays,
            clock = clock,
            inkRepository = repoWithSticker,
            toolPreferences = InMemoryToolPreferences(),
        )

        try {
            rule.setContent {
                Box(Modifier.requiredSize(960.dp, 600.dp)) {
                    MonthScreen(
                        viewModel = vm,
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.waitForIdle()

            // ปุ่มแปะสติ๊กเกอร์ต้องไม่อยู่บนหน้าเดือน / tool-rail
            rule.onNodeWithTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN).assertDoesNotExist()

            val chipNode = rule.onNodeWithTag(
                MonthTags.dayStickerChip(dec8, StickerType.DOCTOR),
                useUnmergedTree = true,
            ).assertIsDisplayed().fetchSemanticsNode()

            // ลากเส้นหมึกเริ่มจากกลางชิปสติ๊กเกอร์ไปทางขวาในช่องวันเดิม
            val startX = chipNode.positionOnScreen.x + chipNode.boundsInWindow.width * 0.5f
            val startY = chipNode.positionOnScreen.y + chipNode.boundsInWindow.height * 0.5f
            dispatchDrag(startX, startY, startX + 36f, startY - 6f)
            rule.waitForIdle()

            assertEquals(1, vm.uiState.value.strokes.count { it.date == dec8.toString() })
            rule.onNodeWithTag(MonthTags.MONTH_COMMITTED_INK).assertIsDisplayed()
        } finally {
            vm.close()
        }
    }

    private fun dispatchDrag(x0: Float, y0: Float, x1: Float, y1: Float) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, t: Long, x: Float, y: Float) {
            val props = arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    toolType = MotionEvent.TOOL_TYPE_FINGER
                },
            )
            val coords = arrayOf(
                MotionEvent.PointerCoords().apply {
                    this.x = x
                    this.y = y
                    pressure = 0.5f
                    size = 0.1f
                    touchMajor = 12f
                    touchMinor = 12f
                },
            )
            val ev = MotionEvent.obtain(
                downTime,
                t,
                action,
                1,
                props,
                coords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0,
            )
            try {
                inst.sendPointerSync(ev)
            } finally {
                ev.recycle()
            }
        }
        send(MotionEvent.ACTION_DOWN, downTime, x0, y0)
        val steps = 4
        for (i in 1..steps) {
            val f = i.toFloat() / steps
            send(MotionEvent.ACTION_MOVE, downTime + i * 12L, x0 + (x1 - x0) * f, y0 + (y1 - y0) * f)
        }
        send(MotionEvent.ACTION_UP, downTime + 64L, x1, y1)
    }
}
