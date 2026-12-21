package com.thaicalendar.desk.ink

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.thaicalendar.desk.month.MonthTags
import com.thaicalendar.desk.month.MonthUiState
import com.thaicalendar.desk.spike.FloatArrayList
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.inkstore.StrokeDraft
import java.time.LocalDate

/**
 * ชั้นรับเส้นหมึกที่กำลังลาก (persistent live ink overlay) เพียง 1 instance นอก `AnimatedContent` (R-006):
 * - ไม่สร้าง/ทำลาย `InProgressStrokesView` ใหม่ตอนพลิกเดือน
 * - รองรับ Dual Path: [RenderPath.INK] (`androidx.ink` front-buffer บน API 29+) และ [RenderPath.CANVAS] (API 28 + Compose UI tests)
 * - ใช้ [MonthInkGestureRouter] เดียวกันทั้งสองทาง และส่ง [onStrokeCommitted] ทันทีที่ `ACTION_UP` (ไม่รอ `onStrokesFinished`)
 */
@Composable
fun MonthInkOverlay(
    state: MonthUiState,
    renderPath: RenderPath,
    epochMillisProvider: () -> Long,
    onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit,
    onDrawingInProgressChanged: (Boolean) -> Unit,
    onUserInteraction: () -> Unit,
    onStylusBlockingProviderReady: (((Long) -> Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    toolStateProvider: () -> ToolState = { ToolState.DEFAULT },
    onEraseCommitted: (List<String>) -> Unit = {},
    onOpenDaySheet: (LocalDate) -> Unit = {},
    isDaySheetOpen: Boolean = false,
    visibleStrokes: List<InkStroke> = state.strokes,
    pageProvider: (LocalDate) -> Int = { 0 },
) {
    val metrics = LocalCalendarMetrics.current
    val currentToolState by rememberUpdatedState(toolStateProvider)
    val currentOnEraseCommitted by rememberUpdatedState(onEraseCommitted)
    val currentOnOpenDaySheet by rememberUpdatedState(onOpenDaySheet)
    val currentPageProvider by rememberUpdatedState(pageProvider)
    val currentOnStrokeCommitted by rememberUpdatedState(onStrokeCommitted)
    val currentOnDrawingChanged by rememberUpdatedState(onDrawingInProgressChanged)
    val currentOnUserInteraction by rememberUpdatedState(onUserInteraction)
    val currentEpochMillis by rememberUpdatedState(epochMillisProvider)
    val currentOnStylusProviderReady by rememberUpdatedState(onStylusBlockingProviderReady)

    val hostRef = remember(renderPath) { OverlayHostHolder() }
    val lifecycleOwner = LocalLifecycleOwner.current

    // พลิกเดือนหรือเปิด day-sheet ระหว่างลากเส้น → ยกเลิกเส้น/timer ที่ยังไม่จบอย่างปลอดภัยโดยไม่บันทึกและไม่ทำลาย overlay view
    LaunchedEffect(state.displayedMonth, isDaySheetOpen) {
        hostRef.view?.cancelActiveStroke()
    }

    // Activity onPause ระหว่างลากเส้น → ยกเลิกเส้นที่ยังไม่จบอย่างปลอดภัย
    DisposableEffect(lifecycleOwner, renderPath) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                hostRef.view?.cancelActiveStroke()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            hostRef.view?.cancelActiveStroke()
        }
    }

    androidx.compose.runtime.key(renderPath) {
        AndroidView(
            // ซ่อนชั้น overlay โปร่งใสจาก accessibility เพื่อไม่ให้บัง TalkBack/UIAutomator ของตารางเดือนและช่องวันด้านล่าง
            modifier = modifier.clearAndSetSemantics {
                testTag = MonthTags.MONTH_INK_OVERLAY
                hideFromAccessibility()
            },
            factory = { context ->
                val callbacks = MonthInkHostCallbacks(
                    epochMillis = { currentEpochMillis() },
                    onStrokeCommitted = { draft, preview -> currentOnStrokeCommitted(draft, preview) },
                    onDrawingInProgressChanged = { inProgress -> currentOnDrawingChanged(inProgress) },
                    onUserInteraction = { currentOnUserInteraction() },
                    toolState = { currentToolState() },
                    onEraseCommitted = { ids -> currentOnEraseCommitted(ids) },
                    onOpenDaySheet = { date -> currentOnOpenDaySheet(date) },
                    pageProvider = { date -> currentPageProvider(date) },
                )
                val view: View = when (renderPath) {
                    RenderPath.INK -> InkMonthOverlayView(context, callbacks)
                    RenderPath.CANVAS -> CanvasMonthOverlayView(context, callbacks)
                }
                val host = view as MonthInkHostView
                hostRef.view = host
                currentOnStylusProviderReady?.invoke(host::isStylusBlockingFinger)
                host.updateMonthState(state, visibleStrokes, metrics, isDaySheetOpen)
                view
            },
            update = { view ->
                val host = view as MonthInkHostView
                hostRef.view = host
                host.updateMonthState(state, visibleStrokes, metrics, isDaySheetOpen)
            },
        )
    }
}

private class OverlayHostHolder {
    var view: MonthInkHostView? = null
}

private interface MonthInkHostView {
    fun updateMonthState(
        state: MonthUiState,
        visibleStrokes: List<InkStroke>,
        metrics: CalendarMetrics,
        isDaySheetOpen: Boolean,
    )
    fun cancelActiveStroke()
    fun isStylusBlockingFinger(timeMs: Long): Boolean
}

private class MonthInkHostCallbacks(
    val epochMillis: () -> Long,
    val onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit,
    val onDrawingInProgressChanged: (Boolean) -> Unit,
    val onUserInteraction: () -> Unit,
    val toolState: () -> ToolState,
    val onEraseCommitted: (List<String>) -> Unit,
    val onOpenDaySheet: (LocalDate) -> Unit,
    val pageProvider: (LocalDate) -> Int,
)

/**
 * พรีวิวยางลบ (มติผู้ใช้ 2026-12-05): วงกลมขอบชมพู `#F0A19C` ขนาดเท่ารัศมียางลบใต้นิ้ว + เส้นที่โดนจาง
 * (วาดซ้ำด้วยสีกระดาษ alpha 70% กว้างกว่าเดิม 1px — ถูกกว่า saveLayer ทุกเฟรมบน Kindle) ไม่ทิ้งรอยเมื่อยกนิ้ว
 * เส้นจางค้างไว้จนกว่ารายการเส้นเปลี่ยน (ViewModel ซ่อนเส้นที่ลบแล้ว) เพื่อไม่ให้เส้นกระพริบเต็มก่อนหาย
 */
internal class EraserPreview(
    private val density: Float,
    /** ต้องเป็นค่าเดียวกับที่ส่งให้ [MonthInkGestureRouter] (`eraserRadiusDp`) เพื่อให้วงกลมตรงพื้นที่ลบจริง */
    private val eraserRadiusDp: Float,
) {
    private val faded = ArrayList<InkStroke>()
    private val fadedIds = HashSet<String>()
    private var ringVisible = false
    private var ringX = 0f
    private var ringY = 0f
    private var lingerUntilStrokesChange: List<InkStroke>? = null

    private var lookupSource: List<InkStroke>? = null
    private var lookup: Map<String, InkStroke> = emptyMap()
    private var placementsLayout: MonthGridLayout? = null
    private var placements: Map<String, DayCellPlacement> = emptyMap()

    private val fadeColor = Color.argb((MonthInkDefaults.ERASE_FADE_ALPHA * 255f).toInt(), 255, 255, 255)
    private val fadePaint = CommittedStrokeRenderer.newStrokePaint()
    private val fadeDotPaint = CommittedStrokeRenderer.newDotPaint()
    private val path = Path()
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = MonthInkDefaults.ERASER_RING_ARGB
        strokeWidth = MonthInkDefaults.ERASER_RING_WIDTH_DP * density
    }

    val isShowing: Boolean
        get() = ringVisible || faded.isNotEmpty()

    fun start(x: Float, y: Float, newHits: List<String>, strokes: List<InkStroke>) {
        faded.clear()
        fadedIds.clear()
        lingerUntilStrokesChange = null
        ringVisible = true
        ringX = x
        ringY = y
        addHits(newHits, strokes)
    }

    fun move(x: Float, y: Float, newHits: List<String>, strokes: List<InkStroke>) {
        if (!ringVisible) return
        ringX = x
        ringY = y
        addHits(newHits, strokes)
    }

    /** ยกนิ้วแล้วมีเส้นให้ลบ: ซ่อนวงกลม แต่คงเส้นจางไว้จนกว่ารายการเส้นจะเปลี่ยน */
    fun finish(strokes: List<InkStroke>) {
        ringVisible = false
        if (faded.isEmpty()) {
            clear()
        } else {
            lingerUntilStrokesChange = strokes
        }
    }

    fun clear() {
        ringVisible = false
        faded.clear()
        fadedIds.clear()
        lingerUntilStrokesChange = null
    }

    /** @return true ถ้าต้องวาดใหม่ */
    fun onStrokesChanged(strokes: List<InkStroke>): Boolean {
        val linger = lingerUntilStrokesChange ?: return false
        if (linger === strokes) return false
        clear()
        return true
    }

    private fun addHits(newHits: List<String>, strokes: List<InkStroke>) {
        if (newHits.isEmpty()) return
        if (lookupSource !== strokes) {
            lookupSource = strokes
            lookup = strokes.associateBy { it.id }
        }
        for (id in newHits) {
            if (!fadedIds.add(id)) continue
            lookup[id]?.let { faded.add(it) }
        }
    }

    fun draw(canvas: Canvas, layout: MonthGridLayout?) {
        if (faded.isNotEmpty() && layout != null) {
            if (placementsLayout != layout) {
                placementsLayout = layout
                placements = layout.placementsByDateIso()
            }
            for (stroke in faded) {
                val placement = placements[stroke.date] ?: continue
                CommittedStrokeRenderer.drawStroke(
                    canvas = canvas,
                    stroke = stroke,
                    placement = placement,
                    density = layout.density,
                    strokePaint = fadePaint,
                    dotPaint = fadeDotPaint,
                    path = path,
                    colorOverride = fadeColor,
                    extraWidthPx = MonthInkDefaults.ERASE_FADE_EXTRA_WIDTH_PX,
                )
            }
        }
        if (ringVisible) {
            canvas.drawCircle(ringX, ringY, eraserRadiusDp * density, ringPaint)
        }
    }

    fun drawSingleCell(canvas: Canvas, placement: DayCellPlacement?, minDisplayWidthPx: Float = 0f) {
        if (faded.isNotEmpty() && placement != null) {
            for (stroke in faded) {
                if (stroke.date != placement.dateIso) continue
                CommittedStrokeRenderer.drawStroke(
                    canvas = canvas,
                    stroke = stroke,
                    placement = placement,
                    density = density,
                    strokePaint = fadePaint,
                    dotPaint = fadeDotPaint,
                    path = path,
                    colorOverride = fadeColor,
                    extraWidthPx = MonthInkDefaults.ERASE_FADE_EXTRA_WIDTH_PX,
                    minDisplayWidthPx = minDisplayWidthPx,
                )
            }
        }
        if (ringVisible) {
            canvas.drawCircle(ringX, ringY, eraserRadiusDp * density, ringPaint)
        }
    }
}

/** ชั้นวาดพรีวิวยางลบเหนือ `InProgressStrokesView` บนทาง Ink (ไม่รับ touch → ส่งต่อให้ View ด้านล่าง) */
@SuppressLint("ViewConstructor")
internal class EraserPreviewView(
    context: Context,
    private val preview: EraserPreview,
    private val layoutProvider: () -> MonthGridLayout?,
    private val singleCellPlacementProvider: (() -> DayCellPlacement?)? = null,
) : View(context) {
    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onDraw(canvas: Canvas) {
        val single = singleCellPlacementProvider?.invoke()
        if (single != null) {
            preview.drawSingleCell(canvas, single, minDisplayWidthPx = 0f)
        } else {
            preview.draw(canvas, layoutProvider())
        }
    }
}

/**
 * ทาง Ink (API 29+): ถือ `InProgressStrokesView` ตัวเดียวตลอดอายุหน้าเดือน
 * - ใช้ `StockBrushes.pressurePen(version = StockBrushes.PressurePenVersion.V1)` สำหรับปากกา และ `StockBrushes.marker()` สำหรับนิ้ว
 * - ส่ง [MonthInkHostCallbacks.onStrokeCommitted] ทันทีที่ `ACTION_UP` ไม่รอ `onStrokesFinished` (R-001)
 */
@SuppressLint("ViewConstructor")
private class InkMonthOverlayView(
    context: Context,
    private val callbacks: MonthInkHostCallbacks,
) : FrameLayout(context), MonthInkHostView {

    private val density = resources.displayMetrics.density
    private val xdpi = resources.displayMetrics.xdpi

    private var monthState: MonthUiState? = null
    private var visibleStrokes: List<InkStroke> = emptyList()
    private var currentMetrics: CalendarMetrics = CalendarMetrics.Compact
    private var daySheetOpen: Boolean = false
    private var gridLayout: MonthGridLayout? = null
    private var deferredDownEvent: MotionEvent? = null
    private var longPressPointerId: Int? = null

    private val disambiguator = CellGestureDisambiguator()

    private val longPressRunnable = Runnable {
        val pid = longPressPointerId ?: return@Runnable
        longPressPointerId = null
        when (val outcome = router.onLongPressTimeout(pid)) {
            MonthInkGestureRouter.LongPressOutcome.Ignored -> Unit
            is MonthInkGestureRouter.LongPressOutcome.OpenDaySheet -> {
                recycleDeferredDown()
                if (outcome.cancelLiveStroke) {
                    inProgressView.cancelUnfinishedStrokes()
                }
                clearEraserPreview()
                callbacks.onUserInteraction()
                callbacks.onOpenDaySheet(outcome.date)
            }
        }
    }

    private fun scheduleLongPress(pointerId: Int) {
        cancelLongPressTimer()
        longPressPointerId = pointerId
        postDelayed(longPressRunnable, disambiguator.longPressTimeoutMs)
    }

    private fun cancelLongPressTimer() {
        removeCallbacks(longPressRunnable)
        longPressPointerId = null
    }

    private fun recycleDeferredDown() {
        deferredDownEvent?.recycle()
        deferredDownEvent = null
    }

    private val inProgressView = InProgressStrokesView(context)
    private val predictor = MotionEventPredictor.newInstance(inProgressView)

    private data class BrushKey(val isPen: Boolean, val argb: Int, val widthMultiplier: Float)

    /** brush ต่อ (ปากกา/นิ้ว, สี, ขนาดหัวปากกา) สร้างครั้งแรกที่ใช้ */
    private val brushes = HashMap<BrushKey, Brush>(12)

    private fun brushFor(isPen: Boolean, argb: Int, widthMultiplier: Float): Brush {
        val scale = if (widthMultiplier.isFinite() && widthMultiplier > 0f) widthMultiplier else 1f
        val key = BrushKey(isPen, argb, scale)
        return brushes.getOrPut(key) {
            if (isPen) {
                Brush.createWithColorIntArgb(
                    StockBrushes.pressurePen(version = StockBrushes.PressurePenVersion.V1),
                    argb,
                    MonthInkDefaults.MONTH_PEN_MAX_WIDTH_DP * scale * density,
                    0.1f,
                )
            } else {
                Brush.createWithColorIntArgb(
                    StockBrushes.marker(),
                    argb,
                    MonthInkDefaults.MONTH_FINGER_WIDTH_DP * scale * density,
                    0.1f,
                )
            }
        }
    }

    private val eraserRadiusDp = MonthInkDefaults.ERASER_RADIUS_DP
    private val eraserPreview = EraserPreview(density, eraserRadiusDp)
    private val previewView = EraserPreviewView(context, eraserPreview, layoutProvider = { gridLayout })

    private val router = MonthInkGestureRouter(
        palmFilter = PalmRejectionFilter(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
        ),
        colorArgbProvider = { callbacks.toolState().penColor.argb },
        toolModeProvider = { callbacks.toolState().mode },
        strokesProvider = { visibleStrokes },
        eraserRadiusDp = eraserRadiusDp,
        epochMillisProvider = callbacks.epochMillis,
        elapsedRealtimeMsProvider = SystemClock::elapsedRealtime,
        onDrawingInProgressChanged = callbacks.onDrawingInProgressChanged,
        widthMultiplierProvider = { callbacks.toolState().activeStrokeWidthMultiplier },
        disambiguator = disambiguator,
        pageProvider = callbacks.pageProvider,
    )

    private fun currentStrokes(): List<InkStroke> = visibleStrokes

    private fun clearEraserPreview() {
        if (eraserPreview.isShowing) {
            eraserPreview.clear()
            previewView.invalidate()
        }
    }

    private val samplesBuffer = ArrayList<TouchSample>(32)

    private val finishedListener = object : InProgressStrokesFinishedListener {
        override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
            val keys = strokes.keys.toSet()
            // ลบออกจาก front-buffer ในเฟรมถัดไป เพื่อให้ชั้น committed/pending วาดทับเรียบร้อยก่อน (กันเส้นกระพริบ)
            inProgressView.post {
                inProgressView.removeFinishedStrokes(keys)
            }
        }
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        inProgressView.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(inProgressView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(previewView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        inProgressView.setOnTouchListener { v, event -> handleTouch(v, event) }
        inProgressView.eagerInit()
    }

    override fun updateMonthState(
        state: MonthUiState,
        visibleStrokes: List<InkStroke>,
        metrics: CalendarMetrics,
        isDaySheetOpen: Boolean,
    ) {
        monthState = state
        this.visibleStrokes = visibleStrokes
        currentMetrics = metrics
        if (isDaySheetOpen && !daySheetOpen) {
            cancelActiveStroke()
        }
        daySheetOpen = isDaySheetOpen
        rebuildGridLayout()
        if (eraserPreview.onStrokesChanged(visibleStrokes)) previewView.invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGridLayout()
    }

    private fun rebuildGridLayout() {
        val state = monthState ?: return
        if (width <= 0 || height <= 0) {
            gridLayout = null
            return
        }
        gridLayout = MonthGridLayout(
            widthPx = width.toFloat(),
            heightPx = height.toFloat(),
            rowCount = state.rowCount,
            cells = state.cells,
            density = density,
            xdpi = xdpi,
            metrics = currentMetrics,
            cellGapPx = currentMetrics.cellGap.value * density,
        )
    }

    override fun cancelActiveStroke() {
        cancelLongPressTimer()
        recycleDeferredDown()
        val wasErasing = router.isErasing
        val canceled = router.cancelActiveStroke(SystemClock.uptimeMillis())
        if (canceled != null && !wasErasing) {
            inProgressView.cancelUnfinishedStrokes()
        }
        clearEraserPreview()
    }

    override fun isStylusBlockingFinger(timeMs: Long): Boolean =
        router.isStylusBlockingFinger(timeMs)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as? View)?.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        inProgressView.addFinishedStrokesListener(finishedListener)
    }

    override fun onDetachedFromWindow() {
        cancelActiveStroke()
        inProgressView.removeFinishedStrokesListener(finishedListener)
        super.onDetachedFromWindow()
    }

    private fun handleTouch(view: View, event: MotionEvent): Boolean {
        if (daySheetOpen) return false
        predictor.record(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    view.requestUnbufferedDispatch(event)
                    if (router.hasPendingPointers) {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        val staleWasErase = router.isErasing
                        val stale = router.onCancelAll(event.eventTime)
                        if (stale != null && !staleWasErase) {
                            inProgressView.cancelUnfinishedStrokes()
                        }
                        clearEraserPreview()
                    }
                }
                val layout = gridLayout ?: return true
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val tool = InputTool.fromToolType(event.getToolType(index))
                when (
                    val outcome = router.onPointerDown(
                        layout = layout,
                        pointerId = id,
                        tool = tool,
                        x = event.getX(index),
                        y = event.getY(index),
                        pressure = event.getPressure(index),
                        touchMajorPx = event.getTouchMajor(index),
                        eventTimeMs = event.eventTime,
                    )
                ) {
                    is MonthInkGestureRouter.DownOutcome.Started -> {
                        callbacks.onUserInteraction()
                        recycleDeferredDown()
                        outcome.canceledPointerId?.let {
                            if (outcome.canceledWasErase) {
                                clearEraserPreview()
                            } else if (!outcome.canceledWasDeferred) {
                                inProgressView.cancelStroke(event, it)
                            }
                        }
                        val toolState = callbacks.toolState()
                        inProgressView.startStroke(
                            event,
                            id,
                            brushFor(tool.isPen, toolState.penColor.argb, toolState.activeStrokeWidthMultiplier),
                        )
                        if (outcome.armLongPress) {
                            scheduleLongPress(id)
                        } else {
                            cancelLongPressTimer()
                        }
                    }
                    is MonthInkGestureRouter.DownOutcome.PendingDayNumber -> {
                        outcome.canceledPointerId?.let {
                            if (outcome.canceledWasErase) {
                                clearEraserPreview()
                            } else if (!outcome.canceledWasDeferred) {
                                inProgressView.cancelStroke(event, it)
                            }
                        }
                        recycleDeferredDown()
                        if (!outcome.isEraser) {
                            deferredDownEvent = MotionEvent.obtain(event)
                        }
                        if (outcome.armLongPress) {
                            scheduleLongPress(id)
                        } else {
                            cancelLongPressTimer()
                        }
                    }
                    is MonthInkGestureRouter.DownOutcome.EraseStarted -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        callbacks.onUserInteraction()
                        outcome.canceledPointerId?.let {
                            if (!outcome.canceledWasErase && !outcome.canceledWasDeferred) {
                                inProgressView.cancelStroke(event, it)
                            }
                        }
                        eraserPreview.start(outcome.x, outcome.y, outcome.newHits, currentStrokes())
                        previewView.invalidate()
                    }
                    is MonthInkGestureRouter.DownOutcome.CanceledOnly -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        if (outcome.canceledWasErase) {
                            clearEraserPreview()
                        } else if (!outcome.canceledWasDeferred) {
                            inProgressView.cancelStroke(event, outcome.canceledPointerId)
                        }
                    }
                    MonthInkGestureRouter.DownOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val activeId = router.activePointerId ?: return true
                val index = event.findPointerIndex(activeId)
                if (index < 0) return true
                collectSamples(event, index, samplesBuffer)
                when (
                    val outcome = router.onPointerMove(
                        pointerId = activeId,
                        samples = samplesBuffer,
                        currentTouchMajorPx = event.getTouchMajor(index),
                    )
                ) {
                    is MonthInkGestureRouter.MoveOutcome.StillPendingDeferred -> Unit
                    is MonthInkGestureRouter.MoveOutcome.DeferredStrokeStarted -> {
                        cancelLongPressTimer()
                        callbacks.onUserInteraction()
                        val brush = brushFor(
                            outcome.tool.isPen,
                            outcome.colorArgb,
                            callbacks.toolState().activeStrokeWidthMultiplier,
                        )
                        val downEvt = deferredDownEvent
                        if (downEvt != null && downEvt.findPointerIndex(activeId) >= 0) {
                            inProgressView.startStroke(downEvt, activeId, brush)
                            recycleDeferredDown()
                            val predicted = predictor.predict()
                            try {
                                inProgressView.addToStroke(
                                    event = event,
                                    pointerId = activeId,
                                    prediction = predicted?.takeIf { it.findPointerIndex(activeId) >= 0 },
                                )
                            } finally {
                                predicted?.recycle()
                            }
                        } else {
                            recycleDeferredDown()
                            inProgressView.startStroke(event, activeId, brush)
                        }
                    }
                    is MonthInkGestureRouter.MoveOutcome.DeferredEraseStarted -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        callbacks.onUserInteraction()
                        eraserPreview.start(outcome.x, outcome.y, outcome.newHits, currentStrokes())
                        previewView.invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.CancelLongPressAndAppended -> {
                        cancelLongPressTimer()
                        val predicted = predictor.predict()
                        try {
                            inProgressView.addToStroke(
                                event = event,
                                pointerId = activeId,
                                prediction = predicted?.takeIf { it.findPointerIndex(activeId) >= 0 },
                            )
                        } finally {
                            predicted?.recycle()
                        }
                    }
                    is MonthInkGestureRouter.MoveOutcome.Appended -> {
                        val predicted = predictor.predict()
                        try {
                            inProgressView.addToStroke(
                                event = event,
                                pointerId = activeId,
                                prediction = predicted?.takeIf { it.findPointerIndex(activeId) >= 0 },
                            )
                        } finally {
                            predicted?.recycle()
                        }
                    }
                    is MonthInkGestureRouter.MoveOutcome.EraseMoved -> {
                        eraserPreview.move(outcome.x, outcome.y, outcome.newHits, currentStrokes())
                        previewView.invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.CanceledByPalm -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        if (!outcome.wasDeferred) {
                            if (outcome.wasErase) {
                                clearEraserPreview()
                            } else {
                                inProgressView.cancelStroke(event, outcome.pointerId)
                            }
                        }
                    }
                    MonthInkGestureRouter.MoveOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val canceledFlag = (event.flags and MonthInkDefaults.FLAG_CANCELED) != 0
                if (id == router.activePointerId && !canceledFlag) {
                    // รีเซ็ต idle timer ก่อน router.onPointerUp แจ้ง drawingInProgress=false เพื่อกัน pendingAutoReturn แทรกก่อน commitStroke
                    callbacks.onUserInteraction()
                }
                when (
                    val outcome = router.onPointerUp(
                        pointerId = id,
                        x = event.getX(index),
                        y = event.getY(index),
                        pressure = event.getPressure(index),
                        eventTimeMs = event.eventTime,
                        isCanceledFlag = canceledFlag,
                    )
                ) {
                    is MonthInkGestureRouter.UpOutcome.OpenDaySheet -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        callbacks.onOpenDaySheet(outcome.date)
                    }
                    is MonthInkGestureRouter.UpOutcome.Finished -> {
                        cancelLongPressTimer()
                        val hadDeferred = deferredDownEvent != null
                        recycleDeferredDown()
                        // เขียนลง DB และแสดงในชั้น committed/pending ทันทีที่ ACTION_UP (ไม่รอ onStrokesFinished)
                        callbacks.onStrokeCommitted(outcome.draft, outcome.previewStroke)
                        if (!hadDeferred) {
                            inProgressView.finishStroke(event, id)
                        }
                    }
                    is MonthInkGestureRouter.UpOutcome.EraseFinished -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        eraserPreview.finish(currentStrokes())
                        previewView.invalidate()
                        callbacks.onEraseCommitted(outcome.strokeIds)
                    }
                    is MonthInkGestureRouter.UpOutcome.Canceled -> {
                        cancelLongPressTimer()
                        recycleDeferredDown()
                        if (!outcome.wasDeferred) {
                            if (outcome.wasErase) clearEraserPreview() else inProgressView.cancelStroke(event, id)
                        }
                    }
                    MonthInkGestureRouter.UpOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelLongPressTimer()
                recycleDeferredDown()
                val wasErasing = router.isErasing
                val canceledId = router.onCancelAll(event.eventTime)
                if (canceledId != null && !wasErasing) {
                    inProgressView.cancelUnfinishedStrokes()
                }
                clearEraserPreview()
            }
        }
        return true
    }
}

/**
 * ทาง Canvas (API 28 / Kindle Fire HD 8 และ Compose UI tests บนทุก API):
 * วาดเฉพาะเส้นที่กำลังลากด้วย historical points + MotionEventPredictor + quad midpoint smoothing
 * แล้วส่ง [MonthInkHostCallbacks.onStrokeCommitted] ทันทีที่ `ACTION_UP`
 */
@SuppressLint("ViewConstructor")
private class CanvasMonthOverlayView(
    context: Context,
    private val callbacks: MonthInkHostCallbacks,
) : View(context), MonthInkHostView {

    private class LiveCanvasStroke(val tool: InputTool, val colorArgb: Int, val widthMultiplier: Float) {
        val xs = FloatArrayList()
        val ys = FloatArrayList()
        val widths = FloatArrayList()
        val predicted = FloatArrayList()

        fun clear() {
            xs.clear()
            ys.clear()
            widths.clear()
            predicted.clear()
        }
    }

    private val density = resources.displayMetrics.density
    private val xdpi = resources.displayMetrics.xdpi

    private var monthState: MonthUiState? = null
    private var visibleStrokes: List<InkStroke> = emptyList()
    private var currentMetrics: CalendarMetrics = CalendarMetrics.Compact
    private var daySheetOpen: Boolean = false
    private var gridLayout: MonthGridLayout? = null
    private var longPressPointerId: Int? = null

    private val disambiguator = CellGestureDisambiguator()

    private val longPressRunnable = Runnable {
        val pid = longPressPointerId ?: return@Runnable
        longPressPointerId = null
        when (val outcome = router.onLongPressTimeout(pid)) {
            MonthInkGestureRouter.LongPressOutcome.Ignored -> Unit
            is MonthInkGestureRouter.LongPressOutcome.OpenDaySheet -> {
                if (outcome.cancelLiveStroke) {
                    liveStroke = null
                }
                eraserPreview.clear()
                invalidate()
                callbacks.onUserInteraction()
                callbacks.onOpenDaySheet(outcome.date)
            }
        }
    }

    private fun scheduleLongPress(pointerId: Int) {
        cancelLongPressTimer()
        longPressPointerId = pointerId
        postDelayed(longPressRunnable, disambiguator.longPressTimeoutMs)
    }

    private fun cancelLongPressTimer() {
        removeCallbacks(longPressRunnable)
        longPressPointerId = null
    }

    private val predictor = MotionEventPredictor.newInstance(this)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MonthInkDefaults.PEN_BLUE_ARGB
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MonthInkDefaults.PEN_BLUE_ARGB
        style = Paint.Style.FILL
    }
    private val segmentPath = Path()
    private val samplesBuffer = ArrayList<TouchSample>(32)

    private var liveStroke: LiveCanvasStroke? = null

    private val eraserRadiusDp = MonthInkDefaults.ERASER_RADIUS_DP
    private val eraserPreview = EraserPreview(density, eraserRadiusDp)

    private val router = MonthInkGestureRouter(
        palmFilter = PalmRejectionFilter(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
        ),
        colorArgbProvider = { callbacks.toolState().penColor.argb },
        toolModeProvider = { callbacks.toolState().mode },
        strokesProvider = { visibleStrokes },
        eraserRadiusDp = eraserRadiusDp,
        epochMillisProvider = callbacks.epochMillis,
        elapsedRealtimeMsProvider = SystemClock::elapsedRealtime,
        onDrawingInProgressChanged = callbacks.onDrawingInProgressChanged,
        widthMultiplierProvider = { callbacks.toolState().activeStrokeWidthMultiplier },
        disambiguator = disambiguator,
        pageProvider = callbacks.pageProvider,
    )

    private fun currentStrokes(): List<InkStroke> = visibleStrokes

    init {
        setWillNotDraw(false)
        setBackgroundColor(Color.TRANSPARENT)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as? View)?.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onDetachedFromWindow() {
        cancelActiveStroke()
        super.onDetachedFromWindow()
    }

    override fun updateMonthState(
        state: MonthUiState,
        visibleStrokes: List<InkStroke>,
        metrics: CalendarMetrics,
        isDaySheetOpen: Boolean,
    ) {
        monthState = state
        this.visibleStrokes = visibleStrokes
        currentMetrics = metrics
        if (isDaySheetOpen && !daySheetOpen) {
            cancelActiveStroke()
        }
        daySheetOpen = isDaySheetOpen
        rebuildGridLayout()
        if (eraserPreview.onStrokesChanged(visibleStrokes)) invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGridLayout()
    }

    private fun rebuildGridLayout() {
        val state = monthState ?: return
        if (width <= 0 || height <= 0) {
            gridLayout = null
            return
        }
        gridLayout = MonthGridLayout(
            widthPx = width.toFloat(),
            heightPx = height.toFloat(),
            rowCount = state.rowCount,
            cells = state.cells,
            density = density,
            xdpi = xdpi,
            metrics = currentMetrics,
            cellGapPx = currentMetrics.cellGap.value * density,
        )
    }

    override fun cancelActiveStroke() {
        cancelLongPressTimer()
        val canceled = router.cancelActiveStroke(SystemClock.uptimeMillis())
        if (canceled != null || liveStroke != null || eraserPreview.isShowing) {
            liveStroke = null
            eraserPreview.clear()
            invalidate()
        }
    }

    override fun isStylusBlockingFinger(timeMs: Long): Boolean =
        router.isStylusBlockingFinger(timeMs)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (daySheetOpen) return false
        predictor.record(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    requestUnbufferedDispatch(event)
                    if (router.hasPendingPointers || liveStroke != null) {
                        cancelLongPressTimer()
                        router.onCancelAll(event.eventTime)
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                }
                val layout = gridLayout ?: return true
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val tool = InputTool.fromToolType(event.getToolType(index))
                val x = event.getX(index)
                val y = event.getY(index)
                val pressure = event.getPressure(index)
                when (
                    val outcome = router.onPointerDown(
                        layout = layout,
                        pointerId = id,
                        tool = tool,
                        x = x,
                        y = y,
                        pressure = pressure,
                        touchMajorPx = event.getTouchMajor(index),
                        eventTimeMs = event.eventTime,
                    )
                ) {
                    is MonthInkGestureRouter.DownOutcome.Started -> {
                        callbacks.onUserInteraction()
                        if (outcome.canceledWasErase) eraserPreview.clear()
                        val toolState = callbacks.toolState()
                        val s = LiveCanvasStroke(tool, toolState.penColor.argb, toolState.activeStrokeWidthMultiplier)
                        appendLivePoint(s, x, y, pressure)
                        liveStroke = s
                        invalidate()
                        if (outcome.armLongPress) {
                            scheduleLongPress(id)
                        } else {
                            cancelLongPressTimer()
                        }
                    }
                    is MonthInkGestureRouter.DownOutcome.PendingDayNumber -> {
                        if (outcome.canceledPointerId != null) {
                            liveStroke = null
                            eraserPreview.clear()
                            invalidate()
                        }
                        if (outcome.armLongPress) {
                            scheduleLongPress(id)
                        } else {
                            cancelLongPressTimer()
                        }
                    }
                    is MonthInkGestureRouter.DownOutcome.EraseStarted -> {
                        cancelLongPressTimer()
                        callbacks.onUserInteraction()
                        liveStroke = null
                        eraserPreview.start(outcome.x, outcome.y, outcome.newHits, currentStrokes())
                        invalidate()
                    }
                    is MonthInkGestureRouter.DownOutcome.CanceledOnly -> {
                        cancelLongPressTimer()
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                    MonthInkGestureRouter.DownOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val activeId = router.activePointerId ?: return true
                val index = event.findPointerIndex(activeId)
                if (index < 0) return true
                collectSamples(event, index, samplesBuffer)
                when (
                    val outcome = router.onPointerMove(
                        pointerId = activeId,
                        samples = samplesBuffer,
                        currentTouchMajorPx = event.getTouchMajor(index),
                    )
                ) {
                    is MonthInkGestureRouter.MoveOutcome.StillPendingDeferred -> Unit
                    is MonthInkGestureRouter.MoveOutcome.DeferredStrokeStarted -> {
                        cancelLongPressTimer()
                        callbacks.onUserInteraction()
                        val s = LiveCanvasStroke(
                            outcome.tool,
                            outcome.colorArgb,
                            callbacks.toolState().activeStrokeWidthMultiplier,
                        )
                        for (sample in outcome.bufferedSamples) {
                            appendLivePoint(s, sample.x, sample.y, sample.pressure)
                        }
                        liveStroke = s
                        invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.DeferredEraseStarted -> {
                        cancelLongPressTimer()
                        callbacks.onUserInteraction()
                        liveStroke = null
                        eraserPreview.start(outcome.x, outcome.y, outcome.newHits, currentStrokes())
                        invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.CancelLongPressAndAppended -> {
                        cancelLongPressTimer()
                        appendCanvasMovePoints(activeId)
                    }
                    is MonthInkGestureRouter.MoveOutcome.EraseMoved -> {
                        eraserPreview.move(outcome.x, outcome.y, outcome.newHits, currentStrokes())
                        invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.Appended -> {
                        appendCanvasMovePoints(activeId)
                    }
                    is MonthInkGestureRouter.MoveOutcome.CanceledByPalm -> {
                        cancelLongPressTimer()
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                    MonthInkGestureRouter.MoveOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val canceledFlag = (event.flags and MonthInkDefaults.FLAG_CANCELED) != 0
                if (id == router.activePointerId && !canceledFlag) {
                    // รีเซ็ต idle timer ก่อน router.onPointerUp แจ้ง drawingInProgress=false เพื่อกัน pendingAutoReturn แทรกก่อน commitStroke
                    callbacks.onUserInteraction()
                }
                when (
                    val outcome = router.onPointerUp(
                        pointerId = id,
                        x = event.getX(index),
                        y = event.getY(index),
                        pressure = event.getPressure(index),
                        eventTimeMs = event.eventTime,
                        isCanceledFlag = canceledFlag,
                    )
                ) {
                    is MonthInkGestureRouter.UpOutcome.OpenDaySheet -> {
                        cancelLongPressTimer()
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                        callbacks.onOpenDaySheet(outcome.date)
                    }
                    is MonthInkGestureRouter.UpOutcome.Finished -> {
                        cancelLongPressTimer()
                        liveStroke = null
                        invalidate()
                        callbacks.onStrokeCommitted(outcome.draft, outcome.previewStroke)
                    }
                    is MonthInkGestureRouter.UpOutcome.EraseFinished -> {
                        cancelLongPressTimer()
                        eraserPreview.finish(currentStrokes())
                        invalidate()
                        callbacks.onEraseCommitted(outcome.strokeIds)
                    }
                    is MonthInkGestureRouter.UpOutcome.Canceled -> {
                        cancelLongPressTimer()
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                    MonthInkGestureRouter.UpOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelLongPressTimer()
                router.onCancelAll(event.eventTime)
                if (liveStroke != null || eraserPreview.isShowing) {
                    liveStroke = null
                    eraserPreview.clear()
                    invalidate()
                }
            }
        }
        return true
    }

    private fun appendCanvasMovePoints(activeId: Int) {
        val s = liveStroke ?: return
        for (sample in samplesBuffer) {
            appendLivePoint(s, sample.x, sample.y, sample.pressure)
        }
        s.predicted.clear()
        val predicted = predictor.predict()
        try {
            val pi = predicted?.findPointerIndex(activeId) ?: -1
            if (predicted != null && pi >= 0) {
                for (h in 0 until predicted.historySize) {
                    s.predicted.add(predicted.getHistoricalX(pi, h))
                    s.predicted.add(predicted.getHistoricalY(pi, h))
                }
                s.predicted.add(predicted.getX(pi))
                s.predicted.add(predicted.getY(pi))
            }
        } finally {
            predicted?.recycle()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (eraserPreview.isShowing) eraserPreview.draw(canvas, gridLayout)
        val s = liveStroke ?: return
        val n = s.xs.size
        if (n == 0) return
        paint.color = s.colorArgb
        dotPaint.color = s.colorArgb
        val x0 = s.xs[0]
        val y0 = s.ys[0]
        if (n == 1) {
            canvas.drawCircle(x0, y0, s.widths[0] / 2f, dotPaint)
            return
        }
        var startX = x0
        var startY = y0
        var hasMovement = false
        for (i in 1 until n) {
            val xi = s.xs[i]
            val yi = s.ys[i]
            if (!hasMovement && (kotlin.math.abs(xi - x0) >= 0.5f || kotlin.math.abs(yi - y0) >= 0.5f)) {
                hasMovement = true
            }
            val cx = s.xs[i - 1]
            val cy = s.ys[i - 1]
            val last = i == n - 1
            val endX = if (last) xi else (cx + xi) * 0.5f
            val endY = if (last) yi else (cy + yi) * 0.5f
            segmentPath.rewind()
            segmentPath.moveTo(startX, startY)
            if (i == 1) segmentPath.lineTo(endX, endY) else segmentPath.quadTo(cx, cy, endX, endY)
            paint.strokeWidth = (s.widths[i - 1] + s.widths[i]) * 0.5f
            canvas.drawPath(segmentPath, paint)
            startX = endX
            startY = endY
        }
        if (!hasMovement) {
            canvas.drawCircle(x0, y0, s.widths[0] / 2f, dotPaint)
        }
        if (s.predicted.size >= 2) {
            segmentPath.rewind()
            segmentPath.moveTo(s.xs[n - 1], s.ys[n - 1])
            var k = 0
            while (k + 1 < s.predicted.size) {
                segmentPath.lineTo(s.predicted[k], s.predicted[k + 1])
                k += 2
            }
            paint.strokeWidth = s.widths[n - 1]
            canvas.drawPath(segmentPath, paint)
        }
    }

    private fun appendLivePoint(s: LiveCanvasStroke, x: Float, y: Float, pressure: Float) {
        val n = s.xs.size
        if (n > 0 && s.xs[n - 1] == x && s.ys[n - 1] == y) return
        s.xs.add(x)
        s.ys.add(y)
        s.widths.add(
            MonthInkDefaults.liveStrokeWidthPx(
                s.tool,
                pressure,
                density,
                widthMultiplier = s.widthMultiplier,
            ),
        )
    }
}

internal fun collectSamples(event: MotionEvent, pointerIndex: Int, out: ArrayList<TouchSample>) {
    out.clear()
    for (h in 0 until event.historySize) {
        out.add(
            TouchSample(
                x = event.getHistoricalX(pointerIndex, h),
                y = event.getHistoricalY(pointerIndex, h),
                pressure = event.getHistoricalPressure(pointerIndex, h),
                eventTimeMs = event.getHistoricalEventTime(h),
            ),
        )
    }
    out.add(
        TouchSample(
            x = event.getX(pointerIndex),
            y = event.getY(pointerIndex),
            pressure = event.getPressure(pointerIndex),
            eventTimeMs = event.eventTime,
        ),
    )
}
