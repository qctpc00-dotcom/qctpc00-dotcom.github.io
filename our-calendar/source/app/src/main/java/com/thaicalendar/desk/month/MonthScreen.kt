package com.thaicalendar.desk.month

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.CompositionLocalProvider

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.time.SystemAppClock
import com.thaicalendar.desk.ui.theme.CalendarFonts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.thaicalendar.desk.ink.CommittedStrokeBitmapCache
import com.thaicalendar.desk.ink.MonthInkOverlay
import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.ToolMode
import com.thaicalendar.desk.ink.ToolState
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.CalendarTheme
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeVariant
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.inkstore.StrokeDraft
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/**
 * หน้าเดือนปฏิทินตั้งโต๊ะไทย-จีน (Story 4 + 6 + 7) แบบ Stateful เชื่อม [MonthViewModel]
 */
@Composable
fun MonthScreen(
    viewModel: MonthViewModel,
    modifier: Modifier = Modifier,
    themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    fullScreenHeightDp: Dp? = null,
    reducedMotionOverride: Boolean? = null,
    renderPathOverride: RenderPath? = null,
    clock: AppClock = remember { SystemAppClock() },
    onRequestSettings: () -> Unit = {},
    settingsOnceHintText: String? = null,
) {
    val state by viewModel.uiState.collectAsState()
    val isDrawingInProgress by viewModel.isDrawingInProgress.collectAsState()
    val toolState by viewModel.toolState.collectAsState()
    MonthScreenContent(
        state = state,
        themeStyle = themeStyle,
        onPreviousMonth = viewModel::goToPreviousMonth,
        onNextMonth = viewModel::goToNextMonth,
        onSelectMonth = viewModel::goToMonth,
        onReturnToday = viewModel::returnToToday,
        onUserInteraction = viewModel::onUserInteraction,
        onStrokeCommitted = viewModel::commitStroke,
        onDrawingInProgressChanged = viewModel::setDrawingInProgress,
        isDrawingInProgress = isDrawingInProgress,
        epochMillisProvider = viewModel::currentEpochMillis,
        toolState = toolState,
        onSelectPen = viewModel::selectPen,
        onLongPressPen = viewModel::openBrushSizePopover,
        onSelectPenBrushSize = viewModel::selectPenBrushSize,
        onDismissBrushSizePopover = viewModel::dismissBrushSizePopover,
        onSelectEraser = viewModel::selectEraser,
        onUndo = viewModel::undo,
        onRedo = viewModel::redo,
        onEraseCommitted = viewModel::eraseStrokes,
        onOpenDaySheet = { date -> viewModel.openDaySheet(date) },
        onOpenDaySheetWithPage = viewModel::openDaySheet,
        onSelectDaySheetPage = viewModel::selectDaySheetPage,
        onPreviousDaySheetPage = viewModel::goToPreviousDaySheetPage,
        onNextDaySheetPage = viewModel::goToNextDaySheetPage,
        onAddDaySheetPage = viewModel::addDaySheetPage,
        onAddSticker = viewModel::addSticker,
        onCreateCustomSticker = viewModel::createCustomSticker,
        onAddCustomStickerPlacement = viewModel::addCustomStickerPlacement,
        onDeleteCustomSticker = viewModel::deleteCustomSticker,
        onSkipStickerDate = viewModel::skipStickerDate,
        onStopStickerFromDate = viewModel::stopStickerFromDate,
        onSetStickerRemind = viewModel::setStickerRemind,
        onCloseDaySheet = viewModel::closeDaySheet,
        modifier = modifier,
        fullScreenHeightDp = fullScreenHeightDp,
        reducedMotionOverride = reducedMotionOverride,
        renderPathOverride = renderPathOverride,
        clock = clock,
        onRequestSettings = onRequestSettings,
        settingsOnceHintText = settingsOnceHintText,
    )
}

/**
 * หน้าเดือนแบบ Stateless สำหรับ Compose UI test และ preview
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MonthScreenContent(
    state: MonthUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onReturnToday: () -> Unit,
    themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    onSelectMonth: (YearMonth) -> Unit = {},
    onUserInteraction: () -> Unit = {},
    onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit = { _, _ -> },
    onDrawingInProgressChanged: (Boolean) -> Unit = {},
    isDrawingInProgress: Boolean = false,
    epochMillisProvider: () -> Long = System::currentTimeMillis,
    modifier: Modifier = Modifier,
    fullScreenHeightDp: Dp? = null,
    reducedMotionOverride: Boolean? = null,
    renderPathOverride: RenderPath? = null,
    toolState: ToolState = ToolState.DEFAULT,
    onSelectPen: (PenColor) -> Unit = {},
    onLongPressPen: (PenColor) -> Unit = {},
    onSelectPenBrushSize: (PenBrushSize) -> Unit = {},
    onDismissBrushSizePopover: () -> Unit = {},
    onSelectEraser: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onEraseCommitted: (List<String>) -> Unit = {},
    onOpenDaySheet: (LocalDate) -> Unit = {},
    onOpenDaySheetWithPage: ((LocalDate, Int) -> Unit)? = null,
    onSelectDaySheetPage: (Int) -> Unit = {},
    onPreviousDaySheetPage: () -> Unit = {},
    onNextDaySheetPage: () -> Unit = {},
    onAddDaySheetPage: () -> Unit = {},
    onAddSticker: (LocalDate, StickerType, StickerRecurrence, Boolean) -> Unit = { _, _, _, _ -> },
    onCreateCustomSticker: (String, String, String) -> Unit = { _, _, _ -> },
    onAddCustomStickerPlacement: (String, LocalDate, StickerRecurrence, Boolean) -> Unit = { _, _, _, _ -> },
    onDeleteCustomSticker: (String) -> Unit = {},
    onSkipStickerDate: (List<String>, LocalDate) -> Unit = { _, _ -> },
    onStopStickerFromDate: (List<String>, LocalDate) -> Unit = { _, _ -> },
    onSetStickerRemind: (List<String>, Boolean) -> Unit = { _, _ -> },
    onCloseDaySheet: () -> Unit = {},
    clock: AppClock = remember { SystemAppClock() },
    onRequestSettings: () -> Unit = {},
    settingsOnceHintText: String? = null,
    isMultiPageCyclePaused: Boolean = false,
    multiPageCycleIntervalMs: Long = MULTI_PAGE_CYCLE_INTERVAL_MS,
    initialRailCollapsed: Boolean = false,
    initialShowEvents: Boolean = false,
) {
    val currentToolState by rememberUpdatedState(toolState)
    val currentOnDismissBrushSizePopover by rememberUpdatedState(onDismissBrushSizePopover)
    val systemReducedMotion = rememberSystemReducedMotion(LocalContext.current)
    val reducedMotion = reducedMotionOverride ?: systemReducedMotion
    val effectiveRenderPath = renderPathOverride ?: RenderPath.defaultFor(Build.VERSION.SDK_INT)
    val currentOnInteract by rememberUpdatedState(onUserInteraction)
    val committedBitmapCache = remember { CommittedStrokeBitmapCache() }
    var showMonthYearPicker by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    // แถบเครื่องมือพับเก็บ = โหมดดู (ปัดเปลี่ยนเดือนบนตารางได้) และหน้าต่างรายการวันสำคัญ
    var railCollapsed by rememberSaveable { mutableStateOf(initialRailCollapsed) }
    var showEvents by remember { mutableStateOf(initialShowEvents) }
    // ผลค้นหาโน้ตในเดือนอื่น: เปลี่ยนเดือนก่อน แล้วค่อยเปิดหน้าโน้ตของวันนั้น
    var pendingOpenDate by remember { mutableStateOf<LocalDate?>(null) }
    val openEvents: () -> Unit = remember { { showEvents = true } }
    var settingsHoldProgress by remember { mutableStateOf<Float?>(null) }
    var localDrawingInProgress by remember { mutableStateOf(false) }
    var monthStylusBlockingProvider by remember { mutableStateOf<(Long) -> Boolean>({ false }) }
    var daySheetStylusBlockingProvider by remember { mutableStateOf<(Long) -> Boolean>({ false }) }
    val railLocked = isDrawingInProgress || localDrawingInProgress
    val nonEmptyPagesByDate = remember(state.strokes) { nonEmptyPagesByDate(state.strokes) }
    val hasMultiPageDay = remember(nonEmptyPagesByDate) {
        nonEmptyPagesByDate.values.any { it.size >= 2 }
    }
    var cycleTick by remember(state.displayedMonth) { mutableStateOf(0) }

    // วัดขนาดและตำแหน่งของพื้นที่ฝั่งซ้ายและตารางเดือน สำหรับสัดส่วน `day-sheet` และจุดศูนย์กลางแอนิเมชัน 200ms
    var leftPaneOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var leftPaneSize by remember { mutableStateOf(IntSize.Zero) }
    var gridOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    var rootOriginInRoot by remember { mutableStateOf(Offset.Zero) }
    var toolRailBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var brushSizePopoverBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var brushSizeOptionBoundsInRoot by remember { mutableStateOf<Map<PenBrushSize, Rect>>(emptyMap()) }
    var hoveredBrushSize by remember { mutableStateOf<PenBrushSize?>(null) }
    var penCenterYsInRoot by remember { mutableStateOf<Map<PenColor, Float>>(emptyMap()) }
    var popoverHeightPx by remember { mutableStateOf(0) }

    // สถานะแอนิเมชันขยาย/หด `day-sheet` (200ms หรือทันทีเมื่อ reducedMotion)
    val openedCell = state.openedDayCell
    var renderedDayCell by remember { mutableStateOf(openedCell) }
    var renderedRowCount by remember { mutableStateOf(state.rowCount) }
    val daySheetProgress = remember { Animatable(if (openedCell != null) 1f else 0f) }

    LaunchedEffect(openedCell, state.rowCount, reducedMotion) {
        if (openedCell != null) {
            renderedDayCell = openedCell
            renderedRowCount = state.rowCount
            if (reducedMotion) {
                daySheetProgress.snapTo(1f)
            } else if (daySheetProgress.value < 1f) {
                daySheetProgress.animateTo(1f, animationSpec = tween(DAY_SHEET_ANIM_DURATION_MS))
            }
        } else if (renderedDayCell != null) {
            if (reducedMotion) {
                daySheetProgress.snapTo(0f)
                renderedDayCell = null
            } else {
                daySheetProgress.animateTo(0f, animationSpec = tween(DAY_SHEET_ANIM_DURATION_MS))
                renderedDayCell = null
            }
        }
    }

    val activeDayCell = openedCell ?: renderedDayCell
    val isDaySheetVisible = activeDayCell != null && (state.openedDayDate != null || daySheetProgress.value > 0f)
    val cyclePaused = isDaySheetVisible || showHelp || showMonthYearPicker || railLocked || isMultiPageCyclePaused
    val railVisible = !railCollapsed || isDaySheetVisible
    LaunchedEffect(state.displayedMonth, pendingOpenDate) {
        val target = pendingOpenDate
        if (target != null && YearMonth.from(target) == state.displayedMonth) {
            pendingOpenDate = null
            val page = displayedPageFor(
                dateIso = target.toString(),
                nonEmptyPagesByDate = nonEmptyPagesByDate,
                cycleTick = cycleTick,
                reducedMotion = reducedMotion,
            )
            if (onOpenDaySheetWithPage != null) onOpenDaySheetWithPage(target, page) else onOpenDaySheet(target)
        }
    }
    val openDayFromMonth: (LocalDate) -> Unit = { date ->
        val page = displayedPageFor(
            dateIso = date.toString(),
            nonEmptyPagesByDate = nonEmptyPagesByDate,
            cycleTick = cycleTick,
            reducedMotion = reducedMotion,
        )
        if (onOpenDaySheetWithPage != null) {
            onOpenDaySheetWithPage(date, page)
        } else {
            onOpenDaySheet(date)
        }
    }

    LaunchedEffect(hasMultiPageDay, reducedMotion, cyclePaused, multiPageCycleIntervalMs) {
        if (hasMultiPageDay && !reducedMotion && !cyclePaused && multiPageCycleIntervalMs > 0L) {
            while (true) {
                kotlinx.coroutines.delay(multiPageCycleIntervalMs)
                cycleTick++
            }
        }
    }

    val dismissHelpByUser: () -> Unit = {
        if (showHelp) {
            showHelp = false
            currentOnInteract()
        }
    }

    // ปุ่ม Back ของระบบย่อ day-sheet กลับหน้าเดือน และปิดการ์ดวิธีใช้เมื่อเปิดอยู่
    BackHandler(enabled = state.openedDayDate != null) {
        onCloseDaySheet()
    }
    BackHandler(enabled = showHelp) {
        dismissHelpByUser()
    }
    BackHandler(enabled = toolState.isBrushSizePopoverOpen) {
        onDismissBrushSizePopover()
    }

    // ถ้า day-sheet หรือหน้าต่างเลือกปี/เดือนเปิดอยู่ ให้ปิดการ์ดวิธีใช้
    LaunchedEffect(isDaySheetVisible, showMonthYearPicker) {
        if (isDaySheetVisible || showMonthYearPicker) {
            showHelp = false
            onDismissBrushSizePopover()
        }
    }

    LaunchedEffect(showHelp) {
        if (showHelp) {
            onDismissBrushSizePopover()
        }
    }

    LaunchedEffect(toolState.isBrushSizePopoverOpen) {
        if (!toolState.isBrushSizePopoverOpen) {
            brushSizePopoverBoundsInRoot = null
            brushSizeOptionBoundsInRoot = emptyMap()
            hoveredBrushSize = null
        }
    }

    // ถ้าเดือนเปลี่ยน (เช่น คืนเดือนอัตโนมัติครบ 2 นาที หรือเลือกเดือนแล้ว) ให้ปิดหน้าต่างเลือกปี/เดือนเอง
    LaunchedEffect(state.displayedMonth) {
        showMonthYearPicker = false
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(CalendarColors.Paper)
            .displayCutoutPadding()
            .onGloballyPositioned { coords ->
                rootOriginInRoot = coords.positionInRoot()
            }
            .semantics { testTagsAsResourceId = true }
            .pointerInput(Unit) {
                // ดักเฉพาะจังหวะแตะลง/ยกนิ้วแบบไม่ consume เพื่อรีเซ็ตตัวนับคืนเดือน 2 นาที (A9)
                // และหุบแผงขนาดหัวปากกาทันทีเมื่อเริ่มเขียนหรือแตะนอกแผงโดยไม่กินจุดแรกของเส้น
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val downChanges = event.changes.filter { it.changedToDownIgnoreConsumed() }
                        if (downChanges.isNotEmpty() && currentToolState.isBrushSizePopoverOpen) {
                            val popBounds = brushSizePopoverBoundsInRoot
                            val railBounds = toolRailBoundsInRoot
                            val tappedOutside = downChanges.any { change ->
                                val posInRoot = rootOriginInRoot + change.position
                                val inPopover = popBounds?.contains(posInRoot) == true
                                val inRail = railBounds?.contains(posInRoot) == true
                                !inPopover && !inRail
                            }
                            if (tappedOutside) {
                                currentOnDismissBrushSizePopover()
                            }
                        }
                        if (downChanges.isNotEmpty() || event.changes.any { it.changedToUpIgnoreConsumed() }) {
                            currentOnInteract()
                        }
                    }
                }
            },
    ) {
        val effectiveHeightDp = fullScreenHeightDp ?: maxHeight
        val sizeClass = CalendarSizeClass.fromFullHeightDp(effectiveHeightDp)
        val isPortrait = maxWidth < maxHeight
        val densityScale = calendarDensityScale(maxWidth, maxHeight)
        // มือถือแนวตั้ง: ใช้หน้าแบบ B+C (ตารางเล็ก + การ์ดวัน + รายการ) แทนแผ่นปฏิทินตั้งโต๊ะ
        val phoneMode = isPortrait && maxWidth < 600.dp
        val outerDensity = LocalDensity.current
        val phoneDensity = remember(outerDensity) { Density(outerDensity.density, fontScale = 1f) }
        // ปฏิทินของเรา: ไม่มีการเขียนลายมือแล้ว จึงไม่แสดงแถบเครื่องมือเขียน
        val railShown = false

        CalendarTheme(
            sizeClass = sizeClass,
            themeStyle = themeStyle,
            lockFontScale = true,
            densityScale = densityScale,
        ) {
            val darkMode = UiPrefs.dark.value
            CompositionLocalProvider(
                LocalCalendarColors provides if (darkMode) UiPrefs.DarkPalette else LocalCalendarColors.current,
                LocalIsDarkCalendar provides darkMode,
            ) {
            val metrics = LocalCalendarMetrics.current
            val colors = LocalCalendarColors.current
            val themeVariant = LocalCalendarThemeVariant.current

            CompositionLocalProvider(LocalOpenMonthEvents provides openEvents, LocalOpenSettings provides onRequestSettings) {
            Box(modifier = Modifier.fillMaxSize()) {
                    val leftPane: @Composable (Modifier) -> Unit = { paneModifier ->
                        Box(
                            modifier = paneModifier
                                .onGloballyPositioned { coords ->
                                    leftPaneOriginInRoot = coords.positionInRoot()
                                    leftPaneSize = coords.size
                                },
                        ) {
                            // แผ่นปฏิทินกรอบแดงด้านซ้าย (หัวเดือน + หัววัน + ตารางวัน) — ซ่อนจาก TalkBack ระหว่างที่ day-sheet เปิดทับอยู่
                            val monthA11yModifier = if (isDaySheetVisible) {
                                Modifier.clearAndSetSemantics { hideFromAccessibility() }
                            } else {
                                Modifier
                            }
                            // กรอบ/ขอบของแผ่นหน้าเดือนตามธีม (ธีมใหม่: ไม่มีกรอบนอก ขอบซ้าย 8dp ขวา 6dp บน 4dp ล่าง 6dp)
                            val monthContainerModifier = Modifier
                                .fillMaxSize()
                                .then(monthA11yModifier)
                                .then(themeVariant.monthContainerModifier(metrics, colors))
                            if (phoneMode) {
                                CompositionLocalProvider(LocalDensity provides phoneDensity) {
                                    PhoneMonthHome(
                                        state = state,
                                        onPreviousMonth = onPreviousMonth,
                                        onNextMonth = onNextMonth,
                                        onReturnToday = onReturnToday,
                                        onOpenDay = openDayFromMonth,
                                        onOpenMonthYearPicker = { showMonthYearPicker = true },
                                        onRequestSettings = onRequestSettings,
                                        onUserInteraction = onUserInteraction,
                                        modifier = Modifier.then(monthA11yModifier),
                                    )
                                }
                            } else {
                            Box(
                                modifier = monthContainerModifier,
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    MonthHeader(
                                        state = state,
                                        onPreviousMonth = if (showHelp) dismissHelpByUser else onPreviousMonth,
                                        onNextMonth = if (showHelp) dismissHelpByUser else onNextMonth,
                                        onReturnToday = if (showHelp) dismissHelpByUser else onReturnToday,
                                        onOpenMonthYearPicker = if (showHelp) {
                                            dismissHelpByUser
                                        } else {
                                            { showMonthYearPicker = true }
                                        },
                                        onUserInteraction = onUserInteraction,
                                        reducedMotion = reducedMotion,
                                        clock = clock,
                                        onRequestSettings = if (showHelp) dismissHelpByUser else onRequestSettings,
                                        onSettingsHoldProgressChanged = { progress ->
                                            settingsHoldProgress = if (showHelp) null else progress
                                        },
                                        onOpenHelp = if (showHelp) dismissHelpByUser else { { showHelp = true } },
                                        showHelpButton = !isDaySheetVisible && !showMonthYearPicker,
                                        isDrawingLocked = railLocked,
                                        isStylusBlockingFinger = monthStylusBlockingProvider,
                                    )

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                    ) {
                                        // ซ่อนแถวชื่อวันและตารางจาก TalkBack ระหว่างที่การ์ดวิธีใช้เปิดทับอยู่
                                        val gridA11yModifier = if (showHelp) {
                                            Modifier.clearAndSetSemantics { hideFromAccessibility() }
                                        } else {
                                            Modifier
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(gridA11yModifier),
                                        ) {
                                            WeekdayRow(weekdays = state.weekdays)

                                            if (themeVariant.style == CalendarThemeStyle.MODERN) {
                                                Spacer(modifier = Modifier.height(metrics.cellGap))
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .onGloballyPositioned { coords ->
                                                        gridOriginInRoot = coords.positionInRoot()
                                                        gridSize = coords.size
                                                    },
                                            ) {
                                                if (reducedMotion) {
                                                    MonthGrid(
                                                        state = state,
                                                        bitmapCache = committedBitmapCache,
                                                        nonEmptyPagesByDate = nonEmptyPagesByDate,
                                                        cycleTick = cycleTick,
                                                        reducedMotion = reducedMotion,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    AnimatedContent(
                                                        targetState = state,
                                                        contentKey = { it.displayedMonth },
                                                        transitionSpec = {
                                                            if (targetState.navigationDirection == MonthNavigationDirection.NONE) {
                                                                EnterTransition.None togetherWith ExitTransition.None
                                                            } else if (targetState.navigationDirection == MonthNavigationDirection.NEXT) {
                                                                slideInHorizontally(tween(MONTH_FLIP_DURATION_MS)) { width -> width } togetherWith
                                                                    slideOutHorizontally(tween(MONTH_FLIP_DURATION_MS)) { width -> -width }
                                                            } else {
                                                                slideInHorizontally(tween(MONTH_FLIP_DURATION_MS)) { width -> -width } togetherWith
                                                                    slideOutHorizontally(tween(MONTH_FLIP_DURATION_MS)) { width -> width }
                                                            }
                                                        },
                                                        label = "month_grid_flip",
                                                        modifier = Modifier.fillMaxSize(),
                                                    ) { target ->
                                                        val targetPages = if (target === state) {
                                                            nonEmptyPagesByDate
                                                        } else {
                                                            nonEmptyPagesByDate(target.strokes)
                                                        }
                                                        MonthGrid(
                                                            state = target,
                                                            bitmapCache = committedBitmapCache,
                                                            nonEmptyPagesByDate = targetPages,
                                                            cycleTick = cycleTick,
                                                            reducedMotion = reducedMotion,
                                                        )
                                                    }
                                                }

                                                val visibleStrokesForMonth = remember(
                                                    state.strokes,
                                                    nonEmptyPagesByDate,
                                                    cycleTick,
                                                    reducedMotion,
                                                ) {
                                                    visibleMonthStrokes(
                                                        strokes = emptyList(), // ปฏิทินของเรา: ซ่อนลายมือเก่า (ข้อมูลยังเก็บอยู่)
                                                        nonEmptyPagesByDate = nonEmptyPagesByDate,
                                                        cycleTick = cycleTick,
                                                        reducedMotion = reducedMotion,
                                                    )
                                                }

                                                // ชั้นเส้นกำลังลากเพียง 1 instance นอก AnimatedContent (R-006)
                                                MonthInkOverlay(
                                                    state = state,
                                                    renderPath = effectiveRenderPath,
                                                    epochMillisProvider = epochMillisProvider,
                                                    onStrokeCommitted = onStrokeCommitted,
                                                    onDrawingInProgressChanged = { inProgress ->
                                                        localDrawingInProgress = inProgress
                                                        onDrawingInProgressChanged(inProgress)
                                                    },
                                                    onUserInteraction = onUserInteraction,
                                                    onStylusBlockingProviderReady = { provider ->
                                                        monthStylusBlockingProvider = provider
                                                    },
                                                    modifier = Modifier.fillMaxSize(),
                                                    toolStateProvider = { currentToolState },
                                                    onEraseCommitted = onEraseCommitted,
                                                    onOpenDaySheet = { date ->
                                                        val page = displayedPageFor(
                                                            dateIso = date.toString(),
                                                            nonEmptyPagesByDate = nonEmptyPagesByDate,
                                                            cycleTick = cycleTick,
                                                            reducedMotion = reducedMotion,
                                                        )
                                                        if (onOpenDaySheetWithPage != null) {
                                                            onOpenDaySheetWithPage(date, page)
                                                        } else {
                                                            onOpenDaySheet(date)
                                                        }
                                                    },
                                                    isDaySheetOpen = isDaySheetVisible || showHelp,
                                                    visibleStrokes = emptyList(),
                                                    pageProvider = { date ->
                                                        displayedPageFor(
                                                            dateIso = date.toString(),
                                                            nonEmptyPagesByDate = nonEmptyPagesByDate,
                                                            cycleTick = cycleTick,
                                                            reducedMotion = reducedMotion,
                                                        )
                                                    },
                                                )

                                                // โหมดดู (แถบเครื่องมือพับ): ปัดเปลี่ยนเดือน แตะเปิดวัน — ทับชั้นเขียนไว้
                                                if (!isDaySheetVisible && !showHelp) {
                                                    val cellGapPxForView = with(LocalDensity.current) { metrics.cellGap.toPx() }
                                                    val swipePx = with(LocalDensity.current) { metrics.swipeFlipThreshold.toPx() }
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .viewModeGestures(
                                                                cells = state.cells,
                                                                rowCount = state.rowCount,
                                                                gridSize = { gridSize },
                                                                cellGapPx = cellGapPxForView,
                                                                swipeThresholdPx = swipePx,
                                                                onPrevious = onPreviousMonth,
                                                                onNext = onNextMonth,
                                                                onOpenDay = openDayFromMonth,
                                                                onInteract = onUserInteraction,
                                                            ),
                                                    )
                                                }
                                            }
                                        }

                                        // การ์ดวิธีใช้พื้นขาวทึบทับแถวชื่อวันและตาราง แต่อยู่ใต้ notice-bar
                                        if (showHelp) {
                                            HelpCard(
                                                onDismiss = dismissHelpByUser,
                                                onAutoDismiss = { showHelp = false },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }

                                        // notice-bar สูงเท่า weekday-row วางทับแถวชื่อวันโดยไม่ดันหรือบังตาราง
                                        // ลำดับซ้อนทับ: วงแหวนแตะค้างเข้าการตั้งค่า > คำแนะนำครั้งเดียวหลังตั้งเครื่อง > notice-bar ปกติ
                                        val holdProgress = settingsHoldProgress
                                        if (holdProgress != null) {
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .fillMaxWidth()
                                                    .height(metrics.weekdayHeight)
                                                    .background(colors.selected)
                                                    .padding(horizontal = 16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                                            ) {
                                                CircularProgressIndicator(
                                                    progress = { holdProgress },
                                                    color = colors.red,
                                                    trackColor = colors.paper,
                                                    strokeWidth = 3.dp,
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .testTag(SettingsTags.SETTINGS_HOLD_RING),
                                                )
                                                Text(
                                                    text = "กดค้างต่อเพื่อเข้าการตั้งค่า",
                                                    fontFamily = CalendarFonts.Sarabun,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = colors.printInk,
                                                    modifier = Modifier.testTag(SettingsTags.SETTINGS_HOLD_HINT),
                                                )
                                            }
                                        } else if (!settingsOnceHintText.isNullOrBlank()) {
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .fillMaxWidth()
                                                    .height(metrics.weekdayHeight)
                                                    .background(colors.selected)
                                                    .padding(horizontal = 16.dp)
                                                    .testTag(SettingsTags.SETTINGS_ONCE_HINT),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.Center,
                                            ) {
                                                Text(
                                                    text = settingsOnceHintText,
                                                    fontFamily = CalendarFonts.Sarabun,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp,
                                                    color = colors.printInk,
                                                )
                                            }
                                        } else {
                                            NoticeBar(
                                                text = state.noticeBarText,
                                                modifier = Modifier.align(Alignment.TopCenter),
                                            )
                                        }
                                    }
                                }
                            }
                            }

                            // หน้าขยายช่องวัน (`day-sheet`) ซ้อนทับพื้นที่ฝั่งซ้ายทั้งหมดพร้อมแอนิเมชัน 200ms จากตำแหน่งช่องจริง
                            if (isDaySheetVisible && activeDayCell != null) {
                                val cellGapPx = with(LocalDensity.current) { metrics.cellGap.toPx() }
                                val cellW = if (gridSize.width > 0) {
                                    ((gridSize.width - cellGapPx * 6f) / 7f).coerceAtLeast(0f)
                                } else {
                                    0f
                                }
                                val cellH = if (gridSize.height > 0 && renderedRowCount > 0) {
                                    ((gridSize.height - cellGapPx * (renderedRowCount - 1)) / renderedRowCount.toFloat())
                                        .coerceAtLeast(0f)
                                } else {
                                    0f
                                }
                                val progressVal = daySheetProgress.value
                                val origin = computeCellTransformOrigin(
                                    cellDate = activeDayCell.date,
                                    cells = state.cells,
                                    rowCount = renderedRowCount,
                                    gridOriginInRoot = gridOriginInRoot,
                                    gridSize = gridSize,
                                    leftPaneOriginInRoot = leftPaneOriginInRoot,
                                    leftPaneSize = leftPaneSize,
                                    cellGapPx = cellGapPx,
                                )
                                val minScale = if (leftPaneSize.width > 0 && cellW > 0f) {
                                    (cellW / leftPaneSize.width.toFloat()).coerceIn(0.12f, 0.5f)
                                } else {
                                    0.2f
                                }
                                val currentScale = minScale + (1f - minScale) * progressVal
                                val overlayReady = state.openedDayDate != null && (reducedMotion || progressVal >= 0.999f)
                                val activeDateIso = activeDayCell.date.toString()
                                val dayStrokes = remember(state.strokes, activeDateIso) {
                                    state.strokes.filter { it.date == activeDateIso }
                                }

                                // หน้าโน้ตของวันใช้ชุดสีเดิม (พื้นเขียวเข้มอยู่แล้ว) ทั้งโหมดสว่างและโหมดมืด

                                CompositionLocalProvider(

                                    LocalCalendarColors provides com.thaicalendar.desk.ui.theme.CalendarColorPalette.Modern,

                                    LocalIsDarkCalendar provides false,

                                ) {

                                DaySheet(
                                    cell = activeDayCell,
                                    rowCount = renderedRowCount,
                                    dayStrokes = dayStrokes,
                                    cellWidthPx = if (phoneMode) 0f else cellW,
                                    cellHeightPx = if (phoneMode) 0f else cellH,
                                    noticeBarText = state.noticeBarText,
                                    renderPath = effectiveRenderPath,
                                    overlayReady = overlayReady,
                                    isDrawingLocked = railLocked,
                                    isStylusBlockingFinger = daySheetStylusBlockingProvider,
                                    epochMillisProvider = epochMillisProvider,
                                    toolStateProvider = { currentToolState },
                                    onStrokeCommitted = onStrokeCommitted,
                                    onEraseCommitted = onEraseCommitted,
                                    onDrawingInProgressChanged = { inProgress ->
                                        localDrawingInProgress = inProgress
                                        onDrawingInProgressChanged(inProgress)
                                    },
                                    onUserInteraction = onUserInteraction,
                                    onStylusBlockingProviderReady = { provider ->
                                        daySheetStylusBlockingProvider = provider
                                    },
                                    onCollapse = onCloseDaySheet,
                                    currentPage = state.openedDayPage,
                                    pageCount = state.openedDayPageCount,
                                    onSelectPage = onSelectDaySheetPage,
                                    onPreviousPage = onPreviousDaySheetPage,
                                    onNextPage = onNextDaySheetPage,
                                    onAddPage = onAddDaySheetPage,
                                    onAddSticker = onAddSticker,
                                    customStickers = state.customStickers,
                                    frequentStickerTypes = state.frequentStickerTypes,
                                    onCreateCustomSticker = onCreateCustomSticker,
                                    onAddCustomStickerPlacement = onAddCustomStickerPlacement,
                                    onDeleteCustomSticker = onDeleteCustomSticker,
                                    onSkipStickerDate = onSkipStickerDate,
                                    onStopStickerFromDate = onStopStickerFromDate,
                                    onSetStickerRemind = onSetStickerRemind,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            if (!reducedMotion && progressVal < 0.999f) {
                                                scaleX = currentScale
                                                scaleY = currentScale
                                                alpha = progressVal.coerceIn(0f, 1f)
                                                transformOrigin = origin
                                            }
                                        },
                                )

                                }
                            }
                        }
                    }

                    val toolRail: @Composable () -> Unit = {
                        // แถบเครื่องมือด้านขวา: ปากกา 3 สี ยางลบ ย้อนกลับ; ล็อกระหว่างลากเส้น/ยางลบและกันสันมือ
                        ToolRail(
                            modifier = Modifier.onGloballyPositioned { coords ->
                                toolRailBoundsInRoot = coords.boundsInRoot()
                            },
                            toolState = toolState,
                            isLocked = railLocked,
                            isStylusBlockingFinger = { timeMs ->
                                if (state.openedDayDate != null) {
                                    daySheetStylusBlockingProvider(timeMs)
                                } else {
                                    monthStylusBlockingProvider(timeMs)
                                }
                            },
                            onSelectPen = if (showHelp) { _ -> dismissHelpByUser() } else onSelectPen,
                            onLongPressPen = if (showHelp) { _ -> dismissHelpByUser() } else { color ->
                                hoveredBrushSize = null
                                onLongPressPen(color)
                            },
                            onDragBrushSizeMove = { posInRoot ->
                                hoveredBrushSize = brushSizeOptionBoundsInRoot.entries
                                    .firstOrNull { (_, rect) -> rect.contains(posInRoot) }
                                    ?.key
                            },
                            onDragBrushSizeEnd = { committed ->
                                val picked = hoveredBrushSize
                                hoveredBrushSize = null
                                if (committed && picked != null) {
                                    onSelectPenBrushSize(picked)
                                } else if (!committed) {
                                    onDismissBrushSizePopover()
                                }
                            },
                            onSelectEraser = if (showHelp) dismissHelpByUser else onSelectEraser,
                            onUndo = if (showHelp) dismissHelpByUser else onUndo,
                            onRedo = if (showHelp) dismissHelpByUser else onRedo,
                            onPenCenterYInRoot = { color, centerY ->
                                if (penCenterYsInRoot[color] != centerY) {
                                    penCenterYsInRoot = penCenterYsInRoot + (color to centerY)
                                }
                            },
                            horizontal = isPortrait,
                            onCollapse = if (phoneMode) null else ({
                                onDismissBrushSizePopover()
                                railCollapsed = true
                            }),
                        )
                    }

                    // จอแนวตั้ง: แผ่นปฏิทินด้านบน + แถบเครื่องมือแนวนอนด้านล่าง; จอแนวนอน: แถบเครื่องมือด้านขวา
                    if (isPortrait) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            leftPane(Modifier.weight(1f).fillMaxWidth())
                            if (railShown) toolRail()
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxSize()) {
                            leftPane(Modifier.weight(1f).fillMaxHeight())
                            if (railShown) toolRail()
                        }
                    }

                if (toolState.mode == ToolMode.PEN && toolState.isBrushSizePopoverOpen && !showHelp) {
                    val selectedCenterY = penCenterYsInRoot[toolState.penColor]
                    val topOffsetPx = if (selectedCenterY != null && popoverHeightPx > 0) {
                        (selectedCenterY - rootOriginInRoot.y - popoverHeightPx / 2f)
                            .roundToInt()
                            .coerceAtLeast(8)
                    } else {
                        16
                    }
                    BrushSizePopover(
                        penColor = toolState.penColor,
                        selectedSize = toolState.activePenBrushSize,
                        isLocked = railLocked,
                        isStylusBlockingFinger = { timeMs ->
                            if (state.openedDayDate != null) {
                                daySheetStylusBlockingProvider(timeMs)
                            } else {
                                monthStylusBlockingProvider(timeMs)
                            }
                        },
                        onSelectSize = onSelectPenBrushSize,
                        hoveredSize = hoveredBrushSize,
                        onOptionBoundsChanged = { size, rect ->
                            brushSizeOptionBoundsInRoot = brushSizeOptionBoundsInRoot + (size to rect)
                        },
                        // จอแนวตั้ง: แผงลอยอยู่เหนือแถบเครื่องมือด้านล่าง; จอแนวนอน: ข้างปากกาที่เลือก
                        modifier = if (isPortrait) {
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = metrics.railWidth + 10.dp)
                        } else {
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(end = metrics.railWidth + 10.dp)
                                .offset { IntOffset(0, topOffsetPx) }
                        }
                            .onGloballyPositioned { coords ->
                                brushSizePopoverBoundsInRoot = coords.boundsInRoot()
                                popoverHeightPx = coords.size.height
                            },
                    )
                }

                if (false) {
                    ExpandToolsFab(
                        onClick = {
                            onUserInteraction()
                            railCollapsed = false
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(20.dp),
                    )
                }

                // ชั้นกินการแตะโปร่งใสทับทั้งหน้า (รวมแถบหัวเดือนและ tool-rail) เฉพาะตอนการ์ดเปิด
                if (showHelp) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clearAndSetSemantics { hideFromAccessibility() }
                            .consumeAllAndDismissOnUp(dismissHelpByUser),
                    )
                }
            }

            }

            if (showEvents) CompositionLocalProvider(LocalOpenSettings provides onRequestSettings) {
                MonthEventsDialog(
                    state = state,
                    onDismiss = { showEvents = false },
                    onOpenDay = { date ->
                        showEvents = false
                        openDayFromMonth(date)
                    },
                    onOpenSearchResult = { date ->
                        showEvents = false
                        if (YearMonth.from(date) == state.displayedMonth) {
                            openDayFromMonth(date)
                        } else {
                            pendingOpenDate = date
                            onSelectMonth(YearMonth.from(date))
                        }
                    },
                )
            }

            if (showMonthYearPicker) {
                MonthYearPickerDialog(
                    displayedMonth = state.displayedMonth,
                    todayMonth = YearMonth.from(state.today),
                    showChineseCalendar = state.showChineseCalendar,
                    onSelectMonth = { target ->
                        showMonthYearPicker = false
                        onSelectMonth(target)
                    },
                    onReturnToday = {
                        showMonthYearPicker = false
                        onReturnToday()
                    },
                    onDismiss = { showMonthYearPicker = false },
                    onUserInteraction = onUserInteraction,
                )
            }
                    }
}
    }
}

internal fun isReducedMotionScale(scale: Float): Boolean = scale == 0f

/** ขนาดหน้าที่ออกแบบไว้ (แท็บเล็ตแนวนอน compact) และความกว้างอ้างอิงของจอแนวตั้ง */
private val DESIGN_LANDSCAPE_WIDTH = 960.dp
private val DESIGN_LANDSCAPE_HEIGHT = 600.dp
private val DESIGN_PORTRAIT_WIDTH = 700.dp

/**
 * สัดส่วนย่อทั้งหน้าเมื่อจอเล็กกว่าแบบ (เช่นมือถือ): แนวนอนเทียบ 960×600dp, แนวตั้งเทียบความกว้าง 700dp
 * แท็บเล็ตที่ใหญ่พอได้ 1 (ไม่ย่อ) — ไม่ขยายเกินแบบ
 */
internal fun calendarDensityScale(width: Dp, height: Dp): Float {
    if (width <= 0.dp || height <= 0.dp) return 1f
    val scale = if (width >= height) {
        minOf(width / DESIGN_LANDSCAPE_WIDTH, height / DESIGN_LANDSCAPE_HEIGHT)
    } else {
        width / DESIGN_PORTRAIT_WIDTH
    }
    return scale.coerceIn(0.5f, 1f)
}

@Composable
private fun rememberSystemReducedMotion(context: Context): Boolean {
    val resolver = context.contentResolver
    var reduced by remember(resolver) { mutableStateOf(readSystemReducedMotion(context)) }
    DisposableEffect(resolver) {
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readSystemReducedMotion(context)
            }
        }
        try {
            resolver.registerContentObserver(uri, false, observer)
        } catch (_: SecurityException) {
            // ข้ามหากสภาพแวดล้อมไม่อนุญาตสังเกต Settings.Global
        }
        onDispose {
            try {
                resolver.unregisterContentObserver(observer)
            } catch (_: Exception) {
                // ignore
            }
        }
    }
    return reduced
}

private fun readSystemReducedMotion(context: Context): Boolean {
    return try {
        isReducedMotionScale(
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ),
        )
    } catch (_: Exception) {
        false
    }
}

private fun computeCellTransformOrigin(
    cellDate: LocalDate,
    cells: List<MonthCellUiModel>,
    rowCount: Int,
    gridOriginInRoot: Offset,
    gridSize: IntSize,
    leftPaneOriginInRoot: Offset,
    leftPaneSize: IntSize,
    cellGapPx: Float = 0f,
): TransformOrigin {
    if (gridSize.width <= 0 || gridSize.height <= 0 || leftPaneSize.width <= 0 || leftPaneSize.height <= 0 || rowCount <= 0) {
        return TransformOrigin.Center
    }
    val idx = cells.indexOfFirst { it is MonthCellUiModel.Day && it.date == cellDate }
    if (idx < 0) return TransformOrigin.Center
    val row = idx / 7
    val col = idx % 7
    val gap = cellGapPx.coerceAtLeast(0f)
    val cellW = ((gridSize.width - gap * 6f) / 7f).coerceAtLeast(0f)
    val cellH = ((gridSize.height - gap * (rowCount - 1)) / rowCount.toFloat()).coerceAtLeast(0f)
    val cx = (gridOriginInRoot.x - leftPaneOriginInRoot.x) + col * (cellW + gap) + 0.5f * cellW
    val cy = (gridOriginInRoot.y - leftPaneOriginInRoot.y) + row * (cellH + gap) + 0.5f * cellH
    return TransformOrigin(
        pivotFractionX = (cx / leftPaneSize.width.toFloat()).coerceIn(0f, 1f),
        pivotFractionY = (cy / leftPaneSize.height.toFloat()).coerceIn(0f, 1f),
    )
}

private const val MONTH_FLIP_DURATION_MS = 250
private const val DAY_SHEET_ANIM_DURATION_MS = 200
