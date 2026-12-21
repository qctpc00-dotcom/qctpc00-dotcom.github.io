package com.thaicalendar.desk.month

import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.ToolMode
import com.thaicalendar.desk.ink.ToolRailTouchGuard
import com.thaicalendar.desk.ink.ToolState
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.EraserToolIcon
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.PenToolIcon
import com.thaicalendar.desk.ui.theme.RedoToolIcon
import com.thaicalendar.desk.ui.theme.UndoToolIcon

/**
 * แถบเครื่องมือด้านขวา (tool-rail) ขนาดจริง (88dp compact / 104dp regular) — Story 7 เปิดครบ 5 ปุ่ม:
 * - ปากกา น้ำเงิน แดง ดำ (เลือกได้ทีละหนึ่ง) และยางลบ: ปุ่มที่เลือกอยู่ = พื้น `#FFF1C9` ขอบแดง 5dp, ปุ่มอื่นพื้นขาว ขอบกรมท่า 2dp
 * - ย้อนกลับ: จาง 40% และแตะแล้วไม่เกิดอะไรเมื่อไม่มีอะไรให้ย้อน
 * - ทำซ้ำ (ใต้ย้อนกลับ): แสดงเฉพาะเมื่อ [ToolState.canRedo]; ตอนซ่อนจองที่ว่างขนาดเท่าปุ่มไว้ (แถบไม่ขยับ)
 *   ไม่รับแตะ และ TalkBack ไม่อ่าน
 * - ทำงานเมื่อยกนิ้วในปุ่ม; ชื่อไทยใต้ไอคอนเสมอ; TalkBack อ่าน "ปากกาน้ำเงิน เลือกอยู่" / "ปากกาแดง" / "ยางลบ" / "ย้อนกลับ" / "ทำซ้ำ"
 * - ล็อกไม่รับแตะระหว่างที่มีเส้นหรือยางลบกำลังลากอยู่ (`isLocked = true`) และกันสันมือ (`> 75dp`) / นิ้วช่วง cooldown ปากกา (R-002)
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ToolRail(
    modifier: Modifier = Modifier,
    toolState: ToolState = ToolState.DEFAULT,
    isLocked: Boolean = false,
    isStylusBlockingFinger: (Long) -> Boolean = { false },
    onSelectPen: (PenColor) -> Unit = {},
    onLongPressPen: (PenColor) -> Unit = {},
    onDragBrushSizeMove: (Offset) -> Unit = {},
    onDragBrushSizeEnd: (Boolean) -> Unit = {},
    onSelectEraser: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onPenCenterYInRoot: (PenColor, Float) -> Unit = { _, _ -> },
    /** true = แถบแนวนอนด้านล่าง (จอแนวตั้ง), false = แถบแนวตั้งด้านขวา (จอแนวนอน) */
    horizontal: Boolean = false,
    /** ไม่ null = แสดงปุ่มพับเก็บแถบท้ายสุด */
    onCollapse: (() -> Unit)? = null,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val currentLocked by rememberUpdatedState(isLocked)
    val currentStylusBlocking by rememberUpdatedState(isStylusBlockingFinger)

    val touchGuard = remember(density) {
        ToolRailTouchGuard(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
            isDrawingInProgress = { currentLocked },
            isStylusBlockingFinger = { timeMs -> currentStylusBlocking(timeMs) },
        )
    }

    val lockModifier = Modifier
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (currentLocked) {
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        }
        .toolRailGuardFilter(touchGuard)

    val railButtons: @Composable () -> Unit = {
        for (color in PenColor.entries) {
            val selected = toolState.mode == ToolMode.PEN && toolState.penColor == color
            val brushSize = toolState.brushSizeFor(color)
            ToolButton(
                label = color.label,
                talkBackName = color.talkBackName,
                testTag = penTag(color),
                selected = selected,
                enabled = true,
                touchGuard = touchGuard,
                isRailLocked = { currentLocked },
                onClick = { onSelectPen(color) },
                onLongPress = { onLongPressPen(color) },
                onLongPressMove = onDragBrushSizeMove,
                onLongPressEnd = onDragBrushSizeEnd,
                extraModifier = Modifier.onGloballyPositioned { coords ->
                    onPenCenterYInRoot(color, coords.boundsInRoot().center.y)
                },
                badge = {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 5.dp, end = 5.dp)
                            .size(brushSize.badgeDotDp.dp)
                            .clip(CircleShape)
                            .background(Color(color.argb))
                            .testTag(MonthTags.penSizeBadge(color)),
                    )
                },
                icon = { PenToolIcon(inkColor = Color(color.argb), modifier = Modifier.size(metrics.toolIconSize)) },
            )
        }
        ToolButton(
            label = "ยางลบ",
            talkBackName = "ยางลบ",
            testTag = MonthTags.TOOL_ERASER,
            selected = toolState.mode == ToolMode.ERASER,
            enabled = true,
            touchGuard = touchGuard,
            isRailLocked = { currentLocked },
            onClick = onSelectEraser,
            icon = { EraserToolIcon(modifier = Modifier.size(metrics.toolIconSize)) },
        )

        // ช่องว่างก่อนปุ่มย้อนกลับกว้างกว่าช่องอื่นตาม DESIGN.md
        Spacer(Modifier.size(16.dp))

        ToolButton(
            label = "ย้อนกลับ",
            talkBackName = "ย้อนกลับ",
            testTag = MonthTags.TOOL_UNDO,
            selected = false,
            enabled = toolState.canUndo,
            touchGuard = touchGuard,
            isRailLocked = { currentLocked },
            onClick = onUndo,
            icon = { UndoToolIcon(modifier = Modifier.size(metrics.toolIconSize)) },
        )

        // ทำซ้ำ: จองที่ไว้เสมอ ตอนไม่มีอะไรให้ทำซ้ำเป็นช่องว่าง (ไม่ใช่ปุ่มจาง) — ไม่มี node ให้แตะหรือให้ TalkBack อ่าน
        Box(modifier = Modifier.size(metrics.toolButtonSize)) {
            if (toolState.canRedo) {
                ToolButton(
                    label = "ทำซ้ำ",
                    talkBackName = "ทำซ้ำ",
                    testTag = MonthTags.TOOL_REDO,
                    selected = false,
                    enabled = true,
                    touchGuard = touchGuard,
                    isRailLocked = { currentLocked },
                    onClick = onRedo,
                    icon = { RedoToolIcon(modifier = Modifier.size(metrics.toolIconSize)) },
                )
            }
        }

        if (onCollapse != null) {
            RailCollapseButton(horizontal = horizontal, onClick = onCollapse)
        }
    }

    if (horizontal) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(metrics.railWidth)
                .background(colors.paper)
                .then(lockModifier)
                .padding(horizontal = 14.dp)
                .testTag(MonthTags.TOOL_RAIL),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            railButtons()
        }
    } else {
        Column(
            modifier = modifier
                .width(metrics.railWidth)
                .fillMaxHeight()
                .background(colors.paper)
                .then(lockModifier)
                .padding(vertical = 14.dp)
                .testTag(MonthTags.TOOL_RAIL),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            railButtons()
        }
    }
}

private fun penTag(color: PenColor): String = when (color) {
    PenColor.BLUE -> MonthTags.TOOL_PEN_BLUE
    PenColor.RED -> MonthTags.TOOL_PEN_RED
    PenColor.BLACK -> MonthTags.TOOL_PEN_BLACK
}

/** ข้อความ TalkBack ของปุ่มเครื่องมือ: ชื่อ + " เลือกอยู่" เมื่อเลือกอยู่ */
internal fun toolTalkBackLabel(talkBackName: String, selected: Boolean): String =
    if (selected) "$talkBackName เลือกอยู่" else talkBackName

@Composable
private fun ToolButton(
    label: String,
    talkBackName: String,
    testTag: String,
    selected: Boolean,
    enabled: Boolean,
    touchGuard: ToolRailTouchGuard,
    isRailLocked: () -> Boolean,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onLongPressMove: ((Offset) -> Unit)? = null,
    onLongPressEnd: ((Boolean) -> Unit)? = null,
    extraModifier: Modifier = Modifier,
    badge: (@Composable BoxScope.() -> Unit)? = null,
    icon: @Composable () -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(metrics.buttonCorner)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentEnabled by rememberUpdatedState(enabled)
    val talkBack = toolTalkBackLabel(talkBackName, selected)

    Box(
        modifier = Modifier
            .size(metrics.toolButtonSize)
            .then(extraModifier)
            .clip(shape)
            .background(if (selected) colors.selected else colors.paper)
            .border(
                width = if (selected) 5.dp else 2.dp,
                color = if (selected) colors.red else colors.navy,
                shape = shape,
            )
            .toolButtonTouch(
                touchGuard = touchGuard,
                isEnabled = { currentEnabled },
                onClick = { currentOnClick() },
                onLongPress = onLongPress,
                onLongPressMove = onLongPressMove,
                onLongPressEnd = onLongPressEnd,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = talkBack
                role = Role.Button
                this.selected = selected
                if (enabled) {
                    onClick(label = label) {
                        // ระหว่างลากเส้น/ยางลบ แถบเครื่องมือล็อก: TalkBack ก็กดไม่ได้เหมือนการแตะ
                        if (isRailLocked()) {
                            false
                        } else {
                            currentOnClick()
                            true
                        }
                    }
                    if (currentOnLongPress != null) {
                        onLongClick(label = "เลือกขนาดหัวปากกา") {
                            if (isRailLocked()) {
                                false
                            } else {
                                currentOnLongPress?.invoke()
                                true
                            }
                        }
                    }
                } else {
                    disabled()
                }
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        // DESIGN.md: ปุ่มที่ใช้ไม่ได้ ไอคอนและชื่อจาง 40% (ขอบยังทึบ 100%)
        Column(
            modifier = Modifier.alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            icon()
            Text(
                text = label,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = metrics.toolLabelSize.value.sp,
                lineHeight = (metrics.toolLabelSize.value * 1.25f).sp,
                color = colors.printInk,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        badge?.invoke(this)
    }
}

/**
 * แผงลอยเลือกขนาดหัวปากกา 5 ระดับ (`brush-size-popover`, Story 18):
 * - ปุ่ม `56×56dp` 5 ปุ่ม แสดงเฉพาะจุดวงกลมสีเดียวกับปากกาตามขนาดจริง (ไม่มีตัวอักษรบนปุ่ม)
 * - TalkBack อ่านชื่อขนาดภาษาไทยครบ 5 ระดับ + สถานะเลือกอยู่
 */
@Composable
fun BrushSizePopover(
    penColor: PenColor,
    selectedSize: PenBrushSize,
    isLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onSelectSize: (PenBrushSize) -> Unit,
    modifier: Modifier = Modifier,
    hoveredSize: PenBrushSize? = null,
    onOptionBoundsChanged: (PenBrushSize, Rect) -> Unit = { _, _ -> },
) {
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val currentLocked by rememberUpdatedState(isLocked)
    val currentStylusBlocking by rememberUpdatedState(isStylusBlockingFinger)
    val currentOnSelectSize by rememberUpdatedState(onSelectSize)

    val touchGuard = remember(density) {
        ToolRailTouchGuard(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
            isDrawingInProgress = { currentLocked },
            isStylusBlockingFinger = { timeMs -> currentStylusBlocking(timeMs) },
        )
    }

    val popoverShape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = popoverShape)
            .clip(popoverShape)
            .background(colors.paper)
            .border(width = 3.dp, color = colors.navy, shape = popoverShape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(MonthTags.BRUSH_SIZE_POPOVER),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val optionShape = RoundedCornerShape(12.dp)
        for (size in PenBrushSize.entries) {
            val isSelected = size == selectedSize
            val isHighlighted = if (hoveredSize != null) size == hoveredSize else isSelected
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .onGloballyPositioned { coords ->
                        onOptionBoundsChanged(size, coords.boundsInRoot())
                    }
                    .clip(optionShape)
                    .background(if (isHighlighted) colors.selected else colors.paper)
                    .border(
                        width = if (isHighlighted) 3.5.dp else 2.dp,
                        color = if (isHighlighted) colors.red else colors.gridLine,
                        shape = optionShape,
                    )
                    .toolButtonTouch(
                        touchGuard = touchGuard,
                        isEnabled = { true },
                        onClick = { currentOnSelectSize(size) },
                    )
                    .semantics(mergeDescendants = true) {
                        contentDescription = size.talkBackName
                        role = Role.Button
                        this.selected = isSelected
                        onClick(label = size.talkBackName) {
                            if (currentLocked) {
                                false
                            } else {
                                currentOnSelectSize(size)
                                true
                            }
                        }
                    }
                    .testTag(MonthTags.brushSizeOption(size)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(size.popoverDotDp.dp)
                        .clip(CircleShape)
                        .background(Color(penColor.argb))
                        .clearAndSetSemantics {},
                )
            }
        }
    }
}

private const val DISABLED_CONTENT_ALPHA = 0.40f
private const val PEN_LONG_PRESS_TIMEOUT_MS = 380L

/**
 * รับการแตะของปุ่มเครื่องมือด้วย MotionEvent เอง (ไม่ใช้ `clickable`) เพื่อให้ตัวกันสันมือ/ล็อกตัดสินก่อนเสมอ:
 * - แตะสั้น = ทำงานเมื่อยกนิ้ว (`ACTION_UP`) ภายในปุ่ม
 * - กดค้าง ([onLongPress]) = เปิดแผงขนาดหัวปากกา แล้วส่งพิกัด [onLongPressMove] ขณะลากนิ้วไปปล่อยเลือกขนาด ([onLongPressEnd])
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.toolButtonTouch(
    touchGuard: ToolRailTouchGuard,
    isEnabled: () -> Boolean,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    onLongPressMove: ((Offset) -> Unit)? = null,
    onLongPressEnd: ((Boolean) -> Unit)? = null,
): Modifier {
    val state = remember { ToolButtonTouchState() }
    val scope = rememberCoroutineScope()
    val touchSlopPx = LocalViewConfiguration.current.touchSlop
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnLongPressMove by rememberUpdatedState(onLongPressMove)
    val currentOnLongPressEnd by rememberUpdatedState(onLongPressEnd)
    var buttonPosInRoot by remember { mutableStateOf(Offset.Zero) }

    return this
        .onGloballyPositioned { coords ->
            buttonPosInRoot = coords.positionInRoot()
        }
        .onSizeChanged { state.widthPx = it.width; state.heightPx = it.height }
        .pointerInteropFilter { event ->
            val count = event.pointerCount
            if (count <= 0) return@pointerInteropFilter false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    state.longPressJob?.cancel()
                    state.longPressTriggered = false
                    val index = event.actionIndex.coerceIn(0, count - 1)
                    val tool = InputTool.fromToolType(event.getToolType(index))
                    val accepted = touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)
                    state.pressed = accepted
                    state.downX = event.getX(index)
                    state.downY = event.getY(index)
                    if (accepted && currentOnLongPress != null && isEnabled()) {
                        state.longPressJob = scope.launch {
                            delay(PEN_LONG_PRESS_TIMEOUT_MS)
                            if (state.pressed && !state.longPressTriggered) {
                                state.longPressTriggered = true
                                currentOnLongPress?.invoke()
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    // หลายนิ้ว = ไม่นับเป็นการแตะปุ่ม
                    state.longPressJob?.cancel()
                    if (state.longPressTriggered) {
                        currentOnLongPressEnd?.invoke(false)
                    }
                    state.pressed = false
                    state.longPressTriggered = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (state.pressed) {
                        for (i in 0 until count) {
                            val tool = InputTool.fromToolType(event.getToolType(i))
                            if (!touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(i), event.eventTime)) {
                                state.longPressJob?.cancel()
                                if (state.longPressTriggered) {
                                    currentOnLongPressEnd?.invoke(false)
                                }
                                state.pressed = false
                                state.longPressTriggered = false
                                break
                            }
                        }
                    }
                    if (state.pressed) {
                        val x = event.getX(0)
                        val y = event.getY(0)
                        if (state.longPressTriggered) {
                            currentOnLongPressMove?.invoke(buttonPosInRoot + Offset(x, y))
                        } else if (hypot(x - state.downX, y - state.downY) > touchSlopPx) {
                            state.longPressJob?.cancel()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    state.longPressJob?.cancel()
                    val index = event.actionIndex.coerceIn(0, count - 1)
                    val x = event.getX(index)
                    val y = event.getY(index)
                    val wasLongPress = state.longPressTriggered
                    val wasPressed = state.pressed
                    state.pressed = false
                    state.longPressTriggered = false
                    if (wasLongPress) {
                        currentOnLongPressEnd?.invoke(true)
                    } else if (wasPressed) {
                        val inside = x >= 0f && y >= 0f && x <= state.widthPx && y <= state.heightPx
                        val tool = InputTool.fromToolType(event.getToolType(index))
                        val accept = inside && isEnabled() &&
                            touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)
                        if (accept) currentOnClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    state.longPressJob?.cancel()
                    if (state.longPressTriggered) {
                        currentOnLongPressEnd?.invoke(false)
                    }
                    state.pressed = false
                    state.longPressTriggered = false
                    true
                }
                else -> true
            }
        }
}

private class ToolButtonTouchState {
    var pressed: Boolean = false
    var longPressTriggered: Boolean = false
    var downX: Float = 0f
    var downY: Float = 0f
    var widthPx: Int = 0
    var heightPx: Int = 0
    var longPressJob: Job? = null
}

/**
 * ดูด event ทิ้งทั้ง gesture เมื่อถูกล็อกระหว่างลากเส้น, เป็นสันมือ (`> 75dp`), หรือเป็นนิ้วช่วง cooldown ปากกา
 * ใช้ `event.actionIndex` และตรวจครบทุก action (`DOWN`/`POINTER_DOWN`/`MOVE`/`UP`/`POINTER_UP`/`CANCEL`)
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.toolRailGuardFilter(touchGuard: ToolRailTouchGuard): Modifier {
    val state = remember { ToolRailGestureFilterState() }
    return this.pointerInteropFilter { event ->
        val count = event.pointerCount
        if (count <= 0) return@pointerInteropFilter false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val index = event.actionIndex.coerceIn(0, count - 1)
                val tool = InputTool.fromToolType(event.getToolType(index))
                state.rejectingGesture = !touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)
                state.rejectingGesture
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val index = event.actionIndex.coerceIn(0, count - 1)
                val tool = InputTool.fromToolType(event.getToolType(index))
                if (!touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)) {
                    state.rejectingGesture = true
                }
                state.rejectingGesture
            }
            MotionEvent.ACTION_MOVE -> {
                if (!state.rejectingGesture) {
                    for (i in 0 until count) {
                        val tool = InputTool.fromToolType(event.getToolType(i))
                        if (!touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(i), event.eventTime)) {
                            state.rejectingGesture = true
                            break
                        }
                    }
                }
                state.rejectingGesture
            }
            MotionEvent.ACTION_POINTER_UP -> state.rejectingGesture
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val consume = state.rejectingGesture
                state.rejectingGesture = false
                consume
            }
            else -> state.rejectingGesture
        }
    }
}

private class ToolRailGestureFilterState {
    var rejectingGesture: Boolean = false
}
