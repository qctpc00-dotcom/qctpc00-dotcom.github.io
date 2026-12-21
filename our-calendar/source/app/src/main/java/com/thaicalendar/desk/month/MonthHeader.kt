package com.thaicalendar.desk.month

import android.view.MotionEvent
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.ink.ToolRailTouchGuard
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.time.SystemAppClock
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeVariant
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * แถบหัวเดือน (month-header) ตาม DESIGN.md:
 * - ปัดซ้ายเกิน 64dp = เดือนถัดไป, ปัดขวาเกิน 64dp = เดือนก่อนหน้า, ไม่ถึงเด้งกลับ
 * - แตะชื่อเดือนข้างเคียง (เป้าแตะ ≥ 120×64dp) พลิกทีละเดือน
 * - ธีมใหม่ (ค่าเริ่มต้น): ซ้าย ปุ่ม "‹ พ.ย." + "กลับวันนี้" (เมื่อดูเดือนอื่น) · กลาง ชื่อเดือน+ปี พ.ศ.+ปีนักษัตร/จีน · ขวา ปุ่ม ? + "ม.ค. ›"
 * - ธีมอื่นของรุ่น (ถ้ามี): ใช้หัวเดือนที่ธีมนั้นกำหนดผ่าน `CalendarThemeVariant`
 */
@Composable
fun MonthHeader(
    state: MonthUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onReturnToday: () -> Unit,
    onOpenMonthYearPicker: () -> Unit = {},
    onUserInteraction: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    clock: AppClock = remember { SystemAppClock() },
    onRequestSettings: () -> Unit = {},
    onSettingsHoldProgressChanged: (Float?) -> Unit = {},
    onOpenHelp: () -> Unit = {},
    showHelpButton: Boolean = true,
    isDrawingLocked: Boolean = false,
    isStylusBlockingFinger: (Long) -> Boolean = { false },
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current
    val thresholdPx = with(density) { metrics.swipeFlipThreshold.toPx() }
    val maxDragPx = thresholdPx * 1.4f
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var snapBackJob by remember { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val currentOnPrev by rememberUpdatedState(onPreviousMonth)
    val currentOnNext by rememberUpdatedState(onNextMonth)
    val currentOnInteract by rememberUpdatedState(onUserInteraction)
    val currentReducedMotion by rememberUpdatedState(reducedMotion)
    val currentOnOpenPicker by rememberUpdatedState(onOpenMonthYearPicker)
    val currentClock by rememberUpdatedState(clock)
    val currentOnRequestSettings by rememberUpdatedState(onRequestSettings)
    val currentOnHoldProgress by rememberUpdatedState(onSettingsHoldProgressChanged)
    val currentOnOpenHelp by rememberUpdatedState(onOpenHelp)
    val holdSlopPx = with(density) { SETTINGS_HOLD_SLOP_DP.dp.toPx() }

    LaunchedEffect(thresholdPx) {
        snapBackJob?.cancel()
        snapBackJob = null
        dragOffsetPx = 0f
    }

    fun startSnapBack(durationMillis: Int) {
        snapBackJob?.cancel()
        if (currentReducedMotion || dragOffsetPx == 0f) {
            dragOffsetPx = 0f
            snapBackJob = null
            return
        }
        val startValue = dragOffsetPx
        snapBackJob = coroutineScope.launch {
            animate(
                initialValue = startValue,
                targetValue = 0f,
                animationSpec = tween(durationMillis = durationMillis),
            ) { value, _ ->
                dragOffsetPx = value
            }
            dragOffsetPx = 0f
        }
    }

    // ท่าทางและ semantics ของเขตแตะชื่อเดือน (เหมือนกันทุกธีม):
    // แตะสั้นเปิดหน้าต่างเลือกปี/เดือน; แตะค้าง 1 วิขึ้นวงแหวน ครบ 3 วิเปิด pin-pad
    val titleInteractionModifier = Modifier
        .pointerInput(holdSlopPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downPos = down.position
                val startElapsed = currentClock.elapsedRealtimeMillis()
                var cancelled = false
                var triggered = false
                try {
                    while (true) {
                        val event = withTimeoutOrNull(SETTINGS_HOLD_POLL_MS) {
                            awaitPointerEvent(PointerEventPass.Main)
                        }
                        if (event != null) {
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                val heldMs = (currentClock.elapsedRealtimeMillis() - startElapsed).coerceAtLeast(0L)
                                val isCleanRelease = change != null &&
                                    !change.isConsumed &&
                                    event.type == PointerEventType.Release
                                if (!cancelled && !triggered && isCleanRelease && heldMs < SETTINGS_HOLD_RING_MS) {
                                    change.consume()
                                    currentOnInteract()
                                    currentOnOpenPicker()
                                }
                                break
                            }
                            if (change.isConsumed || (change.position - downPos).getDistance() > holdSlopPx) {
                                cancelled = true
                                break
                            }
                        }
                        val heldMs = (currentClock.elapsedRealtimeMillis() - startElapsed).coerceAtLeast(0L)
                        if (heldMs >= SETTINGS_HOLD_TRIGGER_MS) {
                            triggered = true
                            currentOnHoldProgress(null)
                            currentOnInteract()
                            currentOnRequestSettings()
                            break
                        } else if (heldMs >= SETTINGS_HOLD_RING_MS) {
                            val progress = ((heldMs - SETTINGS_HOLD_RING_MS).toFloat() /
                                (SETTINGS_HOLD_TRIGGER_MS - SETTINGS_HOLD_RING_MS).toFloat()).coerceIn(0f, 1f)
                            currentOnHoldProgress(progress)
                        }
                    }
                } finally {
                    currentOnHoldProgress(null)
                }
            }
        }
        .semantics {
            contentDescription = "${state.thaiMonthYearTitle} แตะเพื่อเลือกปีและเดือน"
            role = Role.Button
            onClick {
                currentOnInteract()
                currentOnOpenPicker()
                true
            }
            onLongClick(label = "เข้าการตั้งค่า") {
                currentOnInteract()
                currentOnRequestSettings()
                true
            }
        }
        .testTag(MonthTags.MONTH_TITLE)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(metrics.headerHeight)
            .background(colors.paper)
            .testTag(MonthTags.MONTH_HEADER)
            .pointerInput(thresholdPx) {
                var accumulated = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        snapBackJob?.cancel()
                        snapBackJob = null
                        accumulated = 0f
                        currentOnInteract()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        accumulated += dragAmount
                        dragOffsetPx = accumulated.coerceIn(-maxDragPx, maxDragPx)
                    },
                    onDragCancel = {
                        accumulated = 0f
                        startSnapBack(durationMillis = 160)
                    },
                    onDragEnd = {
                        val delta = accumulated
                        accumulated = 0f
                        when {
                            delta < -thresholdPx -> {
                                snapBackJob?.cancel()
                                snapBackJob = null
                                dragOffsetPx = 0f
                                currentOnNext()
                            }
                            delta > thresholdPx -> {
                                snapBackJob?.cancel()
                                snapBackJob = null
                                dragOffsetPx = 0f
                                currentOnPrev()
                            }
                            else -> startSnapBack(durationMillis = 180)
                        }
                    },
                )
            }
            .graphicsLayer { translationX = dragOffsetPx * 0.35f },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        with(LocalCalendarThemeVariant.current) {
            MonthHeaderContent(
                state = state,
                titleInteractionModifier = titleInteractionModifier,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                onReturnToday = onReturnToday,
                onUserInteraction = onUserInteraction,
                onOpenHelp = { currentOnOpenHelp() },
                showHelpButton = showHelpButton,
                isDrawingLocked = isDrawingLocked,
                isStylusBlockingFinger = isStylusBlockingFinger,
            )
        }
    }
}

/**
 * แถบหัวเดือนธีมใหม่ (DESIGN.md แนว ค รอบ 4):
 * - แบ่งสามส่วน ซ้าย (`weight(1f)`) · กลาง (ตามเนื้อหา) · ขวา (`weight(1f)`)
 * - ซ้าย: ปุ่ม "‹ พ.ย." (96×48dp, จุดแตะ ≥ 120×64dp) + ปุ่ม "กลับวันนี้" ต่อท้ายเมื่อไม่ได้ดูเดือนปัจจุบัน
 * - กลาง: ชื่อเดือนสีกรมท่ากับปี พ.ศ. สีแดง (เขตแตะชื่อเดือน) + บล็อกสองบรรทัด ปีนักษัตรไทย / เดือนและปีจีน
 * - ขวา: ปุ่ม ? แล้วปุ่ม "ม.ค. ›" ห่างกัน 16dp (จุดแตะปุ่มเดือนไม่ขยายเข้าหาปุ่ม ?)
 */
@Composable
internal fun RowScope.ModernMonthHeaderContent(
    state: MonthUiState,
    titleInteractionModifier: Modifier,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onReturnToday: () -> Unit,
    onUserInteraction: () -> Unit,
    onOpenHelp: () -> Unit,
    showHelpButton: Boolean,
    isDrawingLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val compactWithReturn = !state.isCurrentMonth &&
        metrics.sizeClass == com.thaicalendar.desk.ui.theme.CalendarSizeClass.COMPACT
    val effectiveTitleSizeDp = if (compactWithReturn && state.thaiMonthYearTitle.length >= 13) {
        (metrics.monthTitleSize - 4.dp).coerceAtLeast(34.dp)
    } else {
        metrics.monthTitleSize
    }

    // 1. ฝั่งซ้าย: ปุ่มเดือนก่อน + ปุ่ม "กลับวันนี้" (เมื่อดูเดือนอื่น)
    Row(
        modifier = Modifier
            .then(if (compactWithReturn) Modifier else Modifier.weight(1f))
            .fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        ModernNeighborMonthButton(
            text = "‹ ${state.prevMonthShort}",
            visualAlignment = if (state.isCurrentMonth) Alignment.CenterStart else Alignment.Center,
            talkBackText = state.prevMonthTalkBack,
            testTag = MonthTags.MONTH_PREV_BTN,
            onClick = {
                onUserInteraction()
                onPreviousMonth()
            },
        )
        if (!state.isCurrentMonth) {
            ReturnTodayButton(
                onClick = {
                    onUserInteraction()
                    onReturnToday()
                },
                horizontalPadding = 10.dp,
            )
        }
    }

    // 2. กลาง: ชื่อเดือนสีกรมท่า + ปี พ.ศ. สีแดง (เขตแตะชื่อเดือน) + ปีนักษัตรไทย / เดือนและปีจีน
    Row(
        modifier = Modifier
            .then(if (compactWithReturn) Modifier.weight(1f) else Modifier)
            .fillMaxHeight()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(RoundedCornerShape(metrics.buttonCorner))
                .then(titleInteractionModifier)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            val titleAnnotated = remember(state.thaiMonthYearTitle, colors.navy, colors.red) {
                buildModernMonthTitleString(
                    title = state.thaiMonthYearTitle,
                    monthColor = colors.navy,
                    yearColor = colors.red,
                )
            }
            Text(
                text = titleAnnotated,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.Bold,
                fontSize = effectiveTitleSizeDp.value.sp,
                lineHeight = effectiveTitleSizeDp.value.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = compactTextStyle(),
            )
        }

        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = state.thaiZodiac,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.SemiBold,
                fontSize = metrics.zodiacSubtitleSize.value.sp,
                lineHeight = (metrics.zodiacSubtitleSize.value * 1.25f).sp,
                color = colors.printInk,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
            )
            if (state.showChineseCalendar && state.chineseSolarMonth != null && state.chineseZodiac != null) {
                Text(
                    text = "${state.chineseSolarMonth} · ${state.chineseZodiac}",
                    fontFamily = CalendarFonts.NotoSansTc,
                    fontWeight = FontWeight.Medium,
                    fontSize = metrics.chineseSolarMonthSize.value.sp,
                    lineHeight = (metrics.chineseSolarMonthSize.value * 1.25f).sp,
                    color = colors.red,
                    maxLines = 1,
                    softWrap = false,
                    style = compactTextStyle(),
                )
            }
        }
    }

    // 3. ฝั่งขวา: ปุ่ม ? ห่างปุ่มเดือนถัดไป 16dp + ปุ่มเดือนถัดไป
    Row(
        modifier = Modifier
            .then(if (compactWithReturn) Modifier else Modifier.weight(1f))
            .fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        val openEvents = LocalOpenMonthEvents.current
        if (openEvents != null && showHelpButton) {
            EventsHeaderButton(onClick = {
                onUserInteraction()
                openEvents()
            })
        }
        if (showHelpButton) {
            HelpHeaderButton(
                isLocked = isDrawingLocked,
                isStylusBlockingFinger = isStylusBlockingFinger,
                onClick = {
                    onUserInteraction()
                    onOpenHelp()
                },
            )
        } else {
            Spacer(modifier = Modifier.size(metrics.helpButtonTarget))
        }
        Spacer(modifier = Modifier.width(metrics.helpButtonGap))
        ModernNeighborMonthButton(
            text = "${state.nextMonthShort} ›",
            visualAlignment = Alignment.CenterEnd,
            talkBackText = state.nextMonthTalkBack,
            testTag = MonthTags.MONTH_NEXT_BTN,
            onClick = {
                onUserInteraction()
                onNextMonth()
            },
        )
    }
}

/**
 * ปุ่มเดือนข้างเคียงธีมใหม่ (DESIGN.md: `month-nav-button`):
 * - ปุ่มที่เห็น 96×48dp ขาว ขอบกรมท่า 2dp มุม 10dp ข้อความ Kanit 600 19dp
 * - จุดแตะ ≥ 120×64dp ขยายออกด้านนอกไม่ขยายเข้าหาปุ่ม ?
 */
@Composable
private fun ModernNeighborMonthButton(
    text: String,
    visualAlignment: Alignment,
    talkBackText: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(metrics.navButtonCorner)

    Box(
        modifier = Modifier
            .widthIn(min = metrics.headerTargetMinWidth)
            .height(metrics.headerHeight)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = talkBackText
                role = Role.Button
            }
            .testTag(testTag),
        contentAlignment = visualAlignment,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = metrics.navButtonWidth)
                .height(metrics.navButtonHeight)
                .clip(shape)
                .background(if (pressed) colors.selected else colors.paper)
                .border(width = 2.dp, color = colors.navy, shape = shape)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.SemiBold,
                fontSize = metrics.monthNeighborSize.value.sp,
                lineHeight = (metrics.monthNeighborSize.value * 1.15f).sp,
                color = colors.navy,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

private fun buildModernMonthTitleString(
    title: String,
    monthColor: Color,
    yearColor: Color,
) = buildAnnotatedString {
    val splitIdx = title.lastIndexOf(' ')
    if (splitIdx <= 0 || splitIdx >= title.length - 1) {
        withStyle(SpanStyle(color = monthColor)) { append(title) }
    } else {
        withStyle(SpanStyle(color = monthColor)) { append(title.substring(0, splitIdx)) }
        append(" ")
        withStyle(SpanStyle(color = yearColor)) { append(title.substring(splitIdx + 1)) }
    }
}

@Composable
internal fun ReturnTodayButton(
    onClick: () -> Unit,
    horizontalPadding: Dp = 20.dp,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = Modifier
            .height(metrics.returnTodayButtonHeight)
            .clip(RoundedCornerShape(metrics.buttonCorner))
            .background(if (pressed) colors.redPressed else colors.red)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(MonthTags.MONTH_RETURN_TODAY_BTN)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "กลับวันนี้",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = metrics.returnTodayTextSize.value.sp,
            lineHeight = (metrics.returnTodayTextSize.value * 1.5f).sp,
            color = colors.paper,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
        )
    }
}

/**
 * แสดงตัวอักษรจีนแนวตั้ง (เทียบเท่า `writing-mode: vertical-rl` ใน CSS)
 * รวมคำอ่านเป็นคำเดียวสำหรับ TalkBack (หรือซ่อนจาก accessibility เมื่อ [decorative] = true)
 */
@Composable
fun VerticalChineseText(
    text: String,
    fontSizeDp: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    decorative: Boolean = false,
    fontFamily: FontFamily = CalendarFonts.NotoSansTc,
    fontWeight: FontWeight = FontWeight.Medium,
) {
    val sp = fontSizeDp.value.sp
    val semanticMod = if (decorative) {
        Modifier.clearAndSetSemantics {}
    } else {
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = text
        }
    }
    Column(
        modifier = modifier.then(semanticMod),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        text.forEach { ch ->
            Text(
                text = ch.toString(),
                fontFamily = fontFamily,
                fontWeight = fontWeight,
                fontSize = sp,
                lineHeight = sp,
                color = color,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

/**
 * แสดงตัวเลขโดยจัดตำแหน่งจาก [FirstBaseline] จริงของฟอนต์
 * เพื่อให้ตัวเลข 0–9 แสดงเต็มตัวไม่โดนตัดครึ่งล่างบน Android API 28–35 และไม่เปลืองพื้นที่แนวตั้งเกิน cap-height จริง
 */
@Composable
internal fun TightDigitText(
    text: String,
    fontSizeDp: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily = CalendarFonts.Kanit,
    fontWeight: FontWeight = FontWeight.Bold,
    capHeightRatio: Float = 0.74f,
    letterSpacing: TextUnit = TextUnit.Unspecified,
) {
    val fontSizeSp = fontSizeDp.value.sp
    Text(
        text = text,
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        fontSize = fontSizeSp,
        lineHeight = (fontSizeDp.value * 1.25f).sp,
        letterSpacing = letterSpacing,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        modifier = modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(
                constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity),
            )
            val baseline = placeable[FirstBaseline]
            val fontSizePx = fontSizeDp.toPx()
            val capHeightPx = (fontSizePx * capHeightRatio).roundToInt()
            val padPx = 1.dp.roundToPx()
            val targetHeight = (capHeightPx + padPx * 2)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            val yOffset = if (baseline != AlignmentLine.Unspecified) {
                (targetHeight - padPx) - baseline
            } else {
                (targetHeight - placeable.height) / 2
            }
            layout(placeable.width, targetHeight) {
                placeable.placeRelative(x = 0, y = yOffset)
            }
        },
    )
}

internal fun compactTextStyle(): TextStyle = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)

internal const val SETTINGS_HOLD_RING_MS = 1_000L
internal const val SETTINGS_HOLD_TRIGGER_MS = 3_000L
private const val SETTINGS_HOLD_POLL_MS = 40L
private const val SETTINGS_HOLD_SLOP_DP = 8f

/**
 * ปุ่ม "?" เปิดการ์ดวิธีใช้ในแถบหัวเดือน (DESIGN.md: `help-button`, EXPERIENCE.md: A17):
 * - วงกลมขาวขอบกรมท่า 2dp ขนาด 36dp (compact) / 40dp (regular) จุดแตะ 48dp / 56dp กึ่งกลางที่วง
 * - ทำงานเมื่อยกนิ้วในจุดแตะ แตะค้างไม่มีผลพิเศษ ไม่รับแตะระหว่างลากเส้น และกันสันมือแบบเดียวกับ `tool-rail`
 * - TalkBack อ่าน "วิธีใช้" ไม่มีคำกำกับข้างนอก
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HelpHeaderButton(
    isLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onClick: () -> Unit,
) {
    val themeStyle = LocalCalendarThemeStyle.current
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val currentLocked by rememberUpdatedState(isLocked)
    val currentStylusBlocking by rememberUpdatedState(isStylusBlockingFinger)
    val currentOnClick by rememberUpdatedState(onClick)
    var visuallyPressed by remember { mutableStateOf(false) }

    val touchGuard = remember(density) {
        ToolRailTouchGuard(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
            isDrawingInProgress = { currentLocked },
            isStylusBlockingFinger = { timeMs -> currentStylusBlocking(timeMs) },
        )
    }
    val touchState = remember { HelpButtonTouchState() }

    Box(
        modifier = Modifier
            .size(metrics.helpButtonTarget)
            .onSizeChanged {
                touchState.widthPx = it.width
                touchState.heightPx = it.height
            }
            .pointerInteropFilter { event ->
                val count = event.pointerCount
                if (count <= 0) return@pointerInteropFilter false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val index = event.actionIndex.coerceIn(0, count - 1)
                        val tool = InputTool.fromToolType(event.getToolType(index))
                        val accepted = touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)
                        touchState.pressed = accepted
                        visuallyPressed = accepted
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        touchState.pressed = false
                        visuallyPressed = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (touchState.pressed) {
                            for (i in 0 until count) {
                                val tool = InputTool.fromToolType(event.getToolType(i))
                                if (!touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(i), event.eventTime)) {
                                    touchState.pressed = false
                                    break
                                }
                            }
                            val x = event.getX(0)
                            val y = event.getY(0)
                            val inside = x >= 0f && y >= 0f && x <= touchState.widthPx && y <= touchState.heightPx
                            visuallyPressed = touchState.pressed && inside
                        } else {
                            visuallyPressed = false
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val index = event.actionIndex.coerceIn(0, count - 1)
                        val canceledFlag = (event.flags and MonthInkDefaults.FLAG_CANCELED) != 0
                        val x = event.getX(index)
                        val y = event.getY(index)
                        val inside = x >= 0f && y >= 0f && x <= touchState.widthPx && y <= touchState.heightPx
                        val tool = InputTool.fromToolType(event.getToolType(index))
                        val accept = touchState.pressed && !canceledFlag && inside &&
                            touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)
                        touchState.pressed = false
                        visuallyPressed = false
                        if (accept) currentOnClick()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        touchState.pressed = false
                        visuallyPressed = false
                        true
                    }
                    else -> true
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = HELP_CARD_TITLE
                role = Role.Button
                onClick(label = HELP_CARD_TITLE) {
                    if (currentLocked) {
                        false
                    } else {
                        currentOnClick()
                        true
                    }
                }
            }
            .testTag(MonthTags.HELP_BUTTON),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(metrics.helpButtonSize)
                .clip(CircleShape)
                .background(if (visuallyPressed) colors.selected else colors.paper)
                .border(width = 2.dp, color = colors.navy, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "?",
                fontFamily = if (themeStyle == CalendarThemeStyle.MODERN) CalendarFonts.Kanit else CalendarFonts.Sarabun,
                fontWeight = if (themeStyle == CalendarThemeStyle.MODERN) FontWeight.Bold else FontWeight.ExtraBold,
                fontSize = metrics.helpButtonTextSize.value.sp,
                lineHeight = metrics.helpButtonTextSize.value.sp,
                color = colors.navy,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

private class HelpButtonTouchState {
    var pressed: Boolean = false
    var widthPx: Int = 0
    var heightPx: Int = 0
}
