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
import com.thaicalendar.desk.spike.FloatArrayList
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.inkstore.StrokeDraft
import java.time.LocalDate

/**
 * ชั้นรับเส้นหมึกและยางลบสดสำหรับ `day-sheet` (Story 8, R-006):
 * - แยก instance จาก `MonthInkOverlay` และติดตั้งเฉพาะเมื่อ `day-sheet` เปิดนิ่งแล้ว (ไม่อยู่ใต้ scale transform)
 * - ใช้ความหนาปากกาสำหรับ `day-sheet`: นิ้ว `6dp` / ปากกาสูงสุด `8dp` (มติผู้ใช้ 2026-12-05), ไม่บังคับขั้นต่ำ `1.25dp`
 * - ใช้ [DaySheetSurfaceLayout] ผูกทุกเส้นกับ [date] และ clip ที่ขอบแผ่นเขียน
 * - ยกเลิกเส้นสดสะอาดเมื่อ `ON_PAUSE` / detach / เปลี่ยนวัน / เริ่มย่อกลับ
 */
@Composable
fun DaySheetInkOverlay(
    date: LocalDate,
    strokes: List<InkStroke>,
    renderPath: RenderPath,
    epochMillisProvider: () -> Long,
    onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit,
    onDrawingInProgressChanged: (Boolean) -> Unit,
    onUserInteraction: () -> Unit,
    onStylusBlockingProviderReady: (((Long) -> Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    toolStateProvider: () -> ToolState = { ToolState.DEFAULT },
    onEraseCommitted: (List<String>) -> Unit = {},
    currentPage: Int = 0,
) {
    val currentToolState by rememberUpdatedState(toolStateProvider)
    val currentOnEraseCommitted by rememberUpdatedState(onEraseCommitted)
    val currentOnStrokeCommitted by rememberUpdatedState(onStrokeCommitted)
    val currentOnDrawingChanged by rememberUpdatedState(onDrawingInProgressChanged)
    val currentOnUserInteraction by rememberUpdatedState(onUserInteraction)
    val currentEpochMillis by rememberUpdatedState(epochMillisProvider)
    val currentOnStylusProviderReady by rememberUpdatedState(onStylusBlockingProviderReady)

    val hostRef = remember(renderPath) { DaySheetOverlayHostHolder() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(date, currentPage) {
        hostRef.view?.cancelActiveStroke()
    }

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
            currentOnStylusProviderReady?.invoke { false }
        }
    }

    androidx.compose.runtime.key(renderPath) {
        AndroidView(
            modifier = modifier.clearAndSetSemantics {
                testTag = MonthTags.DAY_SHEET_INK_OVERLAY
                hideFromAccessibility()
            },
            factory = { context ->
                val callbacks = DaySheetInkHostCallbacks(
                    epochMillis = { currentEpochMillis() },
                    onStrokeCommitted = { draft, preview -> currentOnStrokeCommitted(draft, preview) },
                    onDrawingInProgressChanged = { inProgress -> currentOnDrawingChanged(inProgress) },
                    onUserInteraction = { currentOnUserInteraction() },
                    toolState = { currentToolState() },
                    onEraseCommitted = { ids -> currentOnEraseCommitted(ids) },
                )
                val view: View = when (renderPath) {
                    RenderPath.INK -> InkDaySheetOverlayView(context, callbacks)
                    RenderPath.CANVAS -> CanvasDaySheetOverlayView(context, callbacks)
                }
                val host = view as DaySheetInkHostView
                hostRef.view = host
                currentOnStylusProviderReady?.invoke(host::isStylusBlockingFinger)
                host.updateDayState(date, currentPage, strokes)
                view
            },
            update = { view ->
                val host = view as DaySheetInkHostView
                hostRef.view = host
                host.updateDayState(date, currentPage, strokes)
            },
        )
    }
}

private class DaySheetOverlayHostHolder {
    var view: DaySheetInkHostView? = null
}

private interface DaySheetInkHostView {
    fun updateDayState(date: LocalDate, page: Int, strokes: List<InkStroke>)
    fun cancelActiveStroke()
    fun isStylusBlockingFinger(timeMs: Long): Boolean
}

private class DaySheetInkHostCallbacks(
    val epochMillis: () -> Long,
    val onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit,
    val onDrawingInProgressChanged: (Boolean) -> Unit,
    val onUserInteraction: () -> Unit,
    val toolState: () -> ToolState,
    val onEraseCommitted: (List<String>) -> Unit,
)

@SuppressLint("ViewConstructor")
private class InkDaySheetOverlayView(
    context: Context,
    private val callbacks: DaySheetInkHostCallbacks,
) : FrameLayout(context), DaySheetInkHostView {

    private val density = resources.displayMetrics.density
    private val xdpi = resources.displayMetrics.xdpi

    private var currentDate: LocalDate? = null
    private var activePage: Int = 0
    private var dayStrokes: List<InkStroke> = emptyList()
    private var surfaceLayout: DaySheetSurfaceLayout? = null

    private val inProgressView = InProgressStrokesView(context)
    private val predictor = MotionEventPredictor.newInstance(inProgressView)

    private data class BrushKey(val isPen: Boolean, val argb: Int, val widthMultiplier: Float)

    private val brushes = HashMap<BrushKey, Brush>(12)

    private fun brushFor(isPen: Boolean, argb: Int, widthMultiplier: Float): Brush {
        val scale = if (widthMultiplier.isFinite() && widthMultiplier > 0f) widthMultiplier else 1f
        val key = BrushKey(isPen, argb, scale)
        return brushes.getOrPut(key) {
            if (isPen) {
                Brush.createWithColorIntArgb(
                    StockBrushes.pressurePen(version = StockBrushes.PressurePenVersion.V1),
                    argb,
                    MonthInkDefaults.DAY_SHEET_PEN_MAX_WIDTH_DP * scale * density,
                    0.1f,
                )
            } else {
                Brush.createWithColorIntArgb(
                    StockBrushes.marker(),
                    argb,
                    MonthInkDefaults.DAY_SHEET_FINGER_WIDTH_DP * scale * density,
                    0.1f,
                )
            }
        }
    }

    private val eraserRadiusDp = MonthInkDefaults.ERASER_RADIUS_DP
    private val eraserPreview = EraserPreview(density, eraserRadiusDp)
    private val previewView = EraserPreviewView(
        context = context,
        preview = eraserPreview,
        layoutProvider = { null },
        singleCellPlacementProvider = { surfaceLayout?.placement },
    )

    private val router = MonthInkGestureRouter(
        palmFilter = PalmRejectionFilter(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
        ),
        colorArgbProvider = { callbacks.toolState().penColor.argb },
        toolModeProvider = { callbacks.toolState().mode },
        strokesProvider = { dayStrokes },
        eraserRadiusDp = eraserRadiusDp,
        epochMillisProvider = callbacks.epochMillis,
        onDrawingInProgressChanged = callbacks.onDrawingInProgressChanged,
        widthConfig = MonthInkDefaults.DAY_SHEET_WIDTH_CONFIG,
        widthMultiplierProvider = { callbacks.toolState().activeStrokeWidthMultiplier },
        disambiguator = null,
        pageProvider = { activePage },
    )

    private val samplesBuffer = ArrayList<TouchSample>(32)

    private val finishedListener = object : InProgressStrokesFinishedListener {
        override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
            val keys = strokes.keys.toSet()
            inProgressView.post {
                inProgressView.removeFinishedStrokes(keys)
            }
        }
    }

    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = true
        clipToPadding = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        inProgressView.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(inProgressView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(previewView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        inProgressView.setOnTouchListener { v, event -> handleTouch(v, event) }
        inProgressView.eagerInit()
    }

    override fun updateDayState(date: LocalDate, page: Int, strokes: List<InkStroke>) {
        if (activePage != page) {
            cancelActiveStroke()
        }
        currentDate = date
        activePage = page
        dayStrokes = strokes
        val current = surfaceLayout
        if (current == null || current.placement.date != date ||
            current.widthPx != width.toFloat() || current.heightPx != height.toFloat()
        ) {
            rebuildSurfaceLayout()
        }
        if (eraserPreview.onStrokesChanged(strokes)) previewView.invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildSurfaceLayout()
    }

    private fun rebuildSurfaceLayout() {
        val date = currentDate ?: return
        if (width <= 0 || height <= 0) {
            surfaceLayout = null
            return
        }
        surfaceLayout = DaySheetSurfaceLayout.forDate(
            date = date,
            widthPx = width.toFloat(),
            heightPx = height.toFloat(),
            density = density,
            xdpi = xdpi,
        )
    }

    private fun clearEraserPreview() {
        if (eraserPreview.isShowing) {
            eraserPreview.clear()
            previewView.invalidate()
        }
    }

    override fun cancelActiveStroke() {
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
        predictor.record(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    view.requestUnbufferedDispatch(event)
                    if (router.hasPendingPointers) {
                        val staleWasErase = router.isErasing
                        val stale = router.onCancelAll(event.eventTime)
                        if (stale != null && !staleWasErase) {
                            inProgressView.cancelUnfinishedStrokes()
                        }
                        clearEraserPreview()
                    }
                }
                val surface = surfaceLayout ?: return true
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val tool = InputTool.fromToolType(event.getToolType(index))
                when (
                    val outcome = router.onPointerDownSingleCell(
                        surface = surface,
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
                        outcome.canceledPointerId?.let {
                            if (outcome.canceledWasErase) clearEraserPreview() else inProgressView.cancelStroke(event, it)
                        }
                        val toolState = callbacks.toolState()
                        inProgressView.startStroke(
                            event,
                            id,
                            brushFor(tool.isPen, toolState.penColor.argb, toolState.activeStrokeWidthMultiplier),
                        )
                    }
                    is MonthInkGestureRouter.DownOutcome.EraseStarted -> {
                        callbacks.onUserInteraction()
                        outcome.canceledPointerId?.let {
                            if (!outcome.canceledWasErase) inProgressView.cancelStroke(event, it)
                        }
                        eraserPreview.start(outcome.x, outcome.y, outcome.newHits, dayStrokes)
                        previewView.invalidate()
                    }
                    is MonthInkGestureRouter.DownOutcome.CanceledOnly -> {
                        if (outcome.canceledWasErase) {
                            clearEraserPreview()
                        } else {
                            inProgressView.cancelStroke(event, outcome.canceledPointerId)
                        }
                    }
                    is MonthInkGestureRouter.DownOutcome.PendingDayNumber,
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
                    is MonthInkGestureRouter.MoveOutcome.Appended,
                    is MonthInkGestureRouter.MoveOutcome.CancelLongPressAndAppended -> {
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
                        eraserPreview.move(outcome.x, outcome.y, outcome.newHits, dayStrokes)
                        previewView.invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.CanceledByPalm -> {
                        if (outcome.wasErase) {
                            clearEraserPreview()
                        } else {
                            inProgressView.cancelStroke(event, outcome.pointerId)
                        }
                    }
                    is MonthInkGestureRouter.MoveOutcome.DeferredStrokeStarted,
                    is MonthInkGestureRouter.MoveOutcome.DeferredEraseStarted,
                    is MonthInkGestureRouter.MoveOutcome.StillPendingDeferred,
                    MonthInkGestureRouter.MoveOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val canceledFlag = (event.flags and MonthInkDefaults.FLAG_CANCELED) != 0
                if (id == router.activePointerId && !canceledFlag) {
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
                    is MonthInkGestureRouter.UpOutcome.Finished -> {
                        callbacks.onStrokeCommitted(outcome.draft, outcome.previewStroke)
                        inProgressView.finishStroke(event, id)
                    }
                    is MonthInkGestureRouter.UpOutcome.EraseFinished -> {
                        eraserPreview.finish(dayStrokes)
                        previewView.invalidate()
                        callbacks.onEraseCommitted(outcome.strokeIds)
                    }
                    is MonthInkGestureRouter.UpOutcome.Canceled -> {
                        if (outcome.wasErase) clearEraserPreview() else inProgressView.cancelStroke(event, id)
                    }
                    is MonthInkGestureRouter.UpOutcome.OpenDaySheet,
                    MonthInkGestureRouter.UpOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_CANCEL -> {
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

@SuppressLint("ViewConstructor")
private class CanvasDaySheetOverlayView(
    context: Context,
    private val callbacks: DaySheetInkHostCallbacks,
) : View(context), DaySheetInkHostView {

    private class LiveCanvasStroke(val tool: InputTool, val colorArgb: Int, val widthMultiplier: Float) {
        val xs = FloatArrayList()
        val ys = FloatArrayList()
        val widths = FloatArrayList()
        val predicted = FloatArrayList()
    }

    private val density = resources.displayMetrics.density
    private val xdpi = resources.displayMetrics.xdpi

    private var currentDate: LocalDate? = null
    private var activePage: Int = 0
    private var dayStrokes: List<InkStroke> = emptyList()
    private var surfaceLayout: DaySheetSurfaceLayout? = null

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
        strokesProvider = { dayStrokes },
        eraserRadiusDp = eraserRadiusDp,
        epochMillisProvider = callbacks.epochMillis,
        onDrawingInProgressChanged = callbacks.onDrawingInProgressChanged,
        widthConfig = MonthInkDefaults.DAY_SHEET_WIDTH_CONFIG,
        widthMultiplierProvider = { callbacks.toolState().activeStrokeWidthMultiplier },
        disambiguator = null,
        pageProvider = { activePage },
    )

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

    override fun updateDayState(date: LocalDate, page: Int, strokes: List<InkStroke>) {
        if (activePage != page) {
            cancelActiveStroke()
        }
        currentDate = date
        activePage = page
        dayStrokes = strokes
        val current = surfaceLayout
        if (current == null || current.placement.date != date ||
            current.widthPx != width.toFloat() || current.heightPx != height.toFloat()
        ) {
            rebuildSurfaceLayout()
        }
        if (eraserPreview.onStrokesChanged(strokes)) invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildSurfaceLayout()
    }

    private fun rebuildSurfaceLayout() {
        val date = currentDate ?: return
        if (width <= 0 || height <= 0) {
            surfaceLayout = null
            return
        }
        surfaceLayout = DaySheetSurfaceLayout.forDate(
            date = date,
            widthPx = width.toFloat(),
            heightPx = height.toFloat(),
            density = density,
            xdpi = xdpi,
        )
    }

    override fun cancelActiveStroke() {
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
        predictor.record(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    requestUnbufferedDispatch(event)
                    if (router.hasPendingPointers || liveStroke != null) {
                        router.onCancelAll(event.eventTime)
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                }
                val surface = surfaceLayout ?: return true
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val tool = InputTool.fromToolType(event.getToolType(index))
                val x = event.getX(index)
                val y = event.getY(index)
                val pressure = event.getPressure(index)
                when (
                    val outcome = router.onPointerDownSingleCell(
                        surface = surface,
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
                    }
                    is MonthInkGestureRouter.DownOutcome.EraseStarted -> {
                        callbacks.onUserInteraction()
                        liveStroke = null
                        eraserPreview.start(outcome.x, outcome.y, outcome.newHits, dayStrokes)
                        invalidate()
                    }
                    is MonthInkGestureRouter.DownOutcome.CanceledOnly -> {
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                    is MonthInkGestureRouter.DownOutcome.PendingDayNumber,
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
                    is MonthInkGestureRouter.MoveOutcome.EraseMoved -> {
                        eraserPreview.move(outcome.x, outcome.y, outcome.newHits, dayStrokes)
                        invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.Appended,
                    is MonthInkGestureRouter.MoveOutcome.CancelLongPressAndAppended -> {
                        val s = liveStroke ?: return true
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
                    is MonthInkGestureRouter.MoveOutcome.CanceledByPalm -> {
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                    is MonthInkGestureRouter.MoveOutcome.DeferredStrokeStarted,
                    is MonthInkGestureRouter.MoveOutcome.DeferredEraseStarted,
                    is MonthInkGestureRouter.MoveOutcome.StillPendingDeferred,
                    MonthInkGestureRouter.MoveOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val id = event.getPointerId(index)
                val canceledFlag = (event.flags and MonthInkDefaults.FLAG_CANCELED) != 0
                if (id == router.activePointerId && !canceledFlag) {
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
                    is MonthInkGestureRouter.UpOutcome.Finished -> {
                        liveStroke = null
                        invalidate()
                        callbacks.onStrokeCommitted(outcome.draft, outcome.previewStroke)
                    }
                    is MonthInkGestureRouter.UpOutcome.EraseFinished -> {
                        eraserPreview.finish(dayStrokes)
                        invalidate()
                        callbacks.onEraseCommitted(outcome.strokeIds)
                    }
                    is MonthInkGestureRouter.UpOutcome.Canceled -> {
                        liveStroke = null
                        eraserPreview.clear()
                        invalidate()
                    }
                    is MonthInkGestureRouter.UpOutcome.OpenDaySheet,
                    MonthInkGestureRouter.UpOutcome.Ignored -> Unit
                }
            }

            MotionEvent.ACTION_CANCEL -> {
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

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(0, 0, width, height)
        if (eraserPreview.isShowing) {
            eraserPreview.drawSingleCell(canvas, surfaceLayout?.placement, minDisplayWidthPx = 0f)
        }
        val s = liveStroke
        if (s != null && s.xs.size > 0) {
            val n = s.xs.size
            paint.color = s.colorArgb
            dotPaint.color = s.colorArgb
            val x0 = s.xs[0]
            val y0 = s.ys[0]
            if (n == 1) {
                canvas.drawCircle(x0, y0, s.widths[0] / 2f, dotPaint)
            } else {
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
        }
        canvas.restore()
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
                MonthInkDefaults.DAY_SHEET_WIDTH_CONFIG,
                s.widthMultiplier,
            ),
        )
    }
}
