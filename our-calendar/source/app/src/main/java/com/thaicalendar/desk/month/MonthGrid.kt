package com.thaicalendar.desk.month

import androidx.compose.ui.unit.sp

import androidx.compose.ui.Alignment

import androidx.compose.material3.Text

import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.thaicalendar.desk.ink.CommittedStrokeBitmapCache
import com.thaicalendar.desk.ink.CommittedStrokeRenderer
import com.thaicalendar.desk.ink.MonthGridLayout
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalDayNumberDisplaySettings
import kotlinx.coroutines.flow.conflate

/**
 * ตาราง 7 คอลัมน์ × 4..6 แถวสูงเท่ากันเต็มพื้นที่ + ชั้นเส้นหมึกที่เก็บแล้ว (R-004, R-007):
 * - ลายมือวาดชั้นบนสุดทับตัวพิมพ์เสมอ ตัวพิมพ์ไม่ขยับ
 * - เส้นที่ลากเลยช่องยังแสดงเต็มเส้น แต่ตัดที่ขอบตาราง (`clipToBounds`)
 * - ช่องไฟระหว่างการ์ดตาม `metrics.cellGap` ของธีม (ธีมใหม่ 4dp)
 */
@Composable
internal fun MonthGrid(
    state: MonthUiState,
    modifier: Modifier = Modifier,
    bitmapCache: CommittedStrokeBitmapCache? = null,
    nonEmptyPagesByDate: Map<String, List<Int>> = emptyMap(),
    cycleTick: Int = 0,
    reducedMotion: Boolean = false,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val displaySettings = LocalDayNumberDisplaySettings.current
    val haloColorArgb = if (displaySettings.inkHaloEnabled) colors.paper.toArgb() else null
    val localDensity = LocalDensity.current
    val density = localDensity.density
    val cellGapPx = with(localDensity) { metrics.cellGap.toPx() }
    val resolvedCache = bitmapCache ?: remember { CommittedStrokeBitmapCache() }
    val paints = remember { CommittedStrokeRenderer.ResolvedPaints() }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    var bakeGeneration by remember { mutableIntStateOf(0) }
    val partitioned = remember(state.strokes, nonEmptyPagesByDate) {
        partitionMonthStrokes(state.strokes, nonEmptyPagesByDate)
    }
    val latestState by rememberUpdatedState(state)
    val latestPartitioned by rememberUpdatedState(partitioned)

    LaunchedEffect(resolvedCache, state.displayedMonth, gridSize, density, metrics.cellGap, haloColorArgb) {
        val w = gridSize.width
        val h = gridSize.height
        if (w <= 0 || h <= 0) return@LaunchedEffect
        snapshotFlow { latestPartitioned.staticStrokes }
            .conflate()
            .collect { strokes ->
                val current = latestState
                val layout = MonthGridLayout(
                    widthPx = w.toFloat(),
                    heightPx = h.toFloat(),
                    rowCount = current.rowCount,
                    cells = current.cells,
                    density = density,
                    metrics = metrics,
                    cellGapPx = cellGapPx,
                )
                if (resolvedCache.prepare(current.displayedMonth, layout, w, h, strokes, haloColorArgb)) {
                    bakeGeneration++
                }
            }
    }

    SideEffect {
        if (partitioned.staticStrokes.isEmpty()) {
            resolvedCache.evictMonth(state.displayedMonth)
        }
    }

    val cellGap = metrics.cellGap

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { gridSize = it }
            .testTag(MonthTags.MONTH_GRID),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = if (cellGap > 0.dp) Arrangement.spacedBy(cellGap) else Arrangement.Top,
        ) {
            for (row in 0 until state.rowCount) {
                val isLastRow = row == state.rowCount - 1
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = if (cellGap > 0.dp) Arrangement.spacedBy(cellGap) else Arrangement.Start,
                ) {
                    for (col in 0 until 7) {
                        val cell = state.cells[row * 7 + col]
                        val drawRight = col < 6
                        val drawBottom = !isLastRow
                        val cellModifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                        when (cell) {
                            is MonthCellUiModel.Empty -> EmptyDayCell(
                                cell = cell,
                                drawRightBorder = drawRight,
                                drawBottomBorder = drawBottom,
                                modifier = cellModifier,
                            )
                            is MonthCellUiModel.Day -> Box(modifier = cellModifier) {
DayCell(
                                cell = cell,
                                rowCount = state.rowCount,
                                drawRightBorder = drawRight,
                                drawBottomBorder = drawBottom,
                                modifier = Modifier.fillMaxSize(),
                                multiPageBadgeText = badgeTextFor(
                                    dateIso = cell.date.toString(),
                                    nonEmptyPagesByDate = nonEmptyPagesByDate,
                                    cycleTick = cycleTick,
                                    reducedMotion = reducedMotion,
                                ),
                            )
                                TextNotes.get(cell.date)?.let { note ->
                                    Text(
                                        text = "✎ " + note.lineSequence().first(),
                                        fontFamily = com.thaicalendar.desk.ui.theme.CalendarFonts.Sarabun,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        lineHeight = 15.sp,
                                        color = tone(androidx.compose.ui.graphics.Color(0xFF1546B0), androidx.compose.ui.graphics.Color(0xFF9DB7FF)),
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (false && state.strokes.isNotEmpty()) { // ปฏิทินของเรา: ซ่อนลายมือเก่า
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(MonthTags.MONTH_COMMITTED_INK),
            ) {
                val widthPx = size.width.toInt()
                val heightPx = size.height.toInt()
                @Suppress("UNUSED_EXPRESSION")
                bakeGeneration
                if (widthPx > 0 && heightPx > 0) {
                    val layout = MonthGridLayout(
                        widthPx = size.width,
                        heightPx = size.height,
                        rowCount = state.rowCount,
                        cells = state.cells,
                        density = density,
                        metrics = metrics,
                        cellGapPx = cellGapPx,
                    )
                    if (partitioned.staticStrokes.isNotEmpty()) {
                        val resolved = resolvedCache.resolve(
                            month = state.displayedMonth,
                            layout = layout,
                            widthPx = widthPx,
                            heightPx = heightPx,
                            strokes = partitioned.staticStrokes,
                            haloColorArgb = haloColorArgb,
                        )
                        drawIntoCanvas { composeCanvas ->
                            CommittedStrokeRenderer.drawResolved(
                                canvas = composeCanvas.nativeCanvas,
                                resolved = resolved,
                                widthPx = size.width,
                                heightPx = size.height,
                                density = density,
                                paints = paints,
                                haloColorArgb = haloColorArgb,
                            )
                        }
                    }
                    if (partitioned.multiPageStrokesByDatePage.isNotEmpty()) {
                        val placements = layout.placementsByDateIso()
                        val haloExtraPx = if (haloColorArgb != null) {
                            CommittedStrokeRenderer.HALO_EXTRA_WIDTH_DP * density
                        } else {
                            0f
                        }
                        drawIntoCanvas { composeCanvas ->
                            val nativeCanvas = composeCanvas.nativeCanvas
                            for ((dateIso, pages) in nonEmptyPagesByDate) {
                                if (pages.size < 2) continue
                                val placement = placements[dateIso] ?: continue
                                val activePage = displayedPageFor(
                                    dateIso = dateIso,
                                    nonEmptyPagesByDate = nonEmptyPagesByDate,
                                    cycleTick = cycleTick,
                                    reducedMotion = reducedMotion,
                                )
                                val pageStrokes = partitioned.multiPageStrokesByDatePage[dateIso to activePage]
                                    ?: continue
                                if (haloColorArgb != null) {
                                    for (stroke in pageStrokes) {
                                        CommittedStrokeRenderer.drawStroke(
                                            canvas = nativeCanvas,
                                            stroke = stroke,
                                            placement = placement,
                                            density = density,
                                            strokePaint = paints.strokePaint,
                                            dotPaint = paints.dotPaint,
                                            path = paints.path,
                                            colorOverride = haloColorArgb,
                                            extraWidthPx = haloExtraPx,
                                        )
                                    }
                                }
                                for (stroke in pageStrokes) {
                                    CommittedStrokeRenderer.drawStroke(
                                        canvas = nativeCanvas,
                                        stroke = stroke,
                                        placement = placement,
                                        density = density,
                                        strokePaint = paints.strokePaint,
                                        dotPaint = paints.dotPaint,
                                        path = paints.path,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
