package com.thaicalendar.desk.month

import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ink.CommittedStrokeRenderer
import com.thaicalendar.desk.ink.DaySheetInkOverlay
import com.thaicalendar.desk.ink.DaySheetSurfaceLayout
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.ink.ToolRailTouchGuard
import com.thaicalendar.desk.ink.ToolState
import com.thaicalendar.desk.spike.InputTool
import com.thaicalendar.desk.spike.PalmRejectionFilter
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeVariant
import com.thaicalendar.desk.ui.theme.CustomStickerIconRegistry
import com.thaicalendar.desk.ui.theme.LotusMark
import com.thaicalendar.desk.ui.theme.StickerBellIcon
import com.thaicalendar.desk.ui.theme.StickerPalette
import com.thaicalendar.desk.ui.theme.StickerVectorIcon
import com.thaicalendar.desk.ui.theme.StickerVisuals
import com.thaicalendar.ink.CUSTOM_STICKER_MAX_LABEL_LENGTH
import com.thaicalendar.ink.CustomSticker
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerCategory
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.customStickerTypeId
import com.thaicalendar.inkstore.StrokeDraft
import java.time.LocalDate

/**
 * หน้าขยายช่องวัน (`day-sheet`, CAP-7, Story 8) ตาม DESIGN.md + EXPERIENCE.md + `key-day-sheet.html`:
 * - แทนที่พื้นที่ฝั่งซ้ายของหน้าเดือน (คง `tool-rail` ด้านขวาไว้ครบ 5 ปุ่ม)
 * - พื้นหลังกรมท่าทึบ `#17206B` (ไม่ใช้ฉากโปร่งแสง เพื่อความเร็วบน Kindle)
 * - คอลัมน์ซ้าย: ชื่อวันเต็ม, เลขวันที่ใหญ่ (120dp/136dp), เดือน-ปี พ.ศ., ข้างขึ้น-แรมพร้อมเลขเดือน,
 *   วันจีนเต็ม (ซ่อนเมื่อปิดวันจีน), ชื่อวันหยุดเต็ม (ป้ายแดง `#C4101A` ขึ้นบรรทัดใหม่ได้), ปุ่ม "ย่อกลับ" ล่างสุด
 * - แผ่นเขียนขวา (`pad`): ขาว `#FFFFFF` มุมมน `4dp` สัดส่วนตรงกับช่องวันจริง (`cellWidth / cellHeight`)
 *   เรียงจากล่างขึ้นบน: เงา `DayCell` จาง 16% → เส้นทึบขอบบนแถบจด + เส้นประกลางแถบจด (A12) → เส้นที่บันทึกแล้ว (clip ขอบ) → ชั้นเขียน/ลบสด
 */
@Composable
fun DaySheet(
    cell: MonthCellUiModel.Day,
    rowCount: Int,
    dayStrokes: List<InkStroke>,
    cellWidthPx: Float,
    cellHeightPx: Float,
    noticeBarText: String?,
    renderPath: RenderPath,
    overlayReady: Boolean,
    isDrawingLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    epochMillisProvider: () -> Long,
    toolStateProvider: () -> ToolState,
    onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit,
    onEraseCommitted: (List<String>) -> Unit,
    onDrawingInProgressChanged: (Boolean) -> Unit,
    onUserInteraction: () -> Unit,
    onStylusBlockingProviderReady: (((Long) -> Boolean) -> Unit)?,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    currentPage: Int = 0,
    pageCount: Int = 1,
    onSelectPage: (Int) -> Unit = {},
    onPreviousPage: () -> Unit = {},
    onNextPage: () -> Unit = {},
    onAddPage: () -> Unit = {},
    onAddSticker: (LocalDate, StickerType, StickerRecurrence, Boolean) -> Unit = { _, _, _, _ -> },
    customStickers: List<CustomSticker> = emptyList(),
    frequentStickerTypes: List<StickerType> = MonthUiState.DEFAULT_FREQUENT_STICKER_TYPES,
    onCreateCustomSticker: (String, String, String) -> Unit = { _, _, _ -> },
    onAddCustomStickerPlacement: (String, LocalDate, StickerRecurrence, Boolean) -> Unit = { _, _, _, _ -> },
    onDeleteCustomSticker: (String) -> Unit = {},
    onSkipStickerDate: (List<String>, LocalDate) -> Unit = { _, _ -> },
    onStopStickerFromDate: (List<String>, LocalDate) -> Unit = { _, _ -> },
    onSetStickerRemind: (List<String>, Boolean) -> Unit = { _, _ -> },
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val themeStyle = LocalCalendarThemeStyle.current
    val density = LocalDensity.current.density
    val fallbackAspect = 122f / 98f
    val validCellW = if (cellWidthPx > 0f && cellWidthPx.isFinite()) cellWidthPx else 122f * density
    val validCellH = if (cellHeightPx > 0f && cellHeightPx.isFinite()) cellHeightPx else 98f * density
    val aspectRatio = (validCellW / validCellH).takeIf { it > 0.1f && it.isFinite() } ?: fallbackAspect
    var stickerPanel by remember(cell.date) {
        mutableStateOf<DaySheetStickerPanelState>(DaySheetStickerPanelState.Closed)
    }

    val managedSticker = (stickerPanel as? DaySheetStickerPanelState.Manage)?.let { manage ->
        cell.stickers.firstOrNull { it.stickerTypeId == manage.stickerTypeId }
    }
    LaunchedEffect(stickerPanel, managedSticker) {
        if (stickerPanel is DaySheetStickerPanelState.Manage && managedSticker == null) {
            stickerPanel = DaySheetStickerPanelState.Closed
        }
    }

    BackHandler(enabled = stickerPanel != DaySheetStickerPanelState.Closed) {
        onUserInteraction()
        val current = stickerPanel
        stickerPanel = if (current is DaySheetStickerPanelState.CreateCustom) {
            DaySheetStickerPanelState.Picker(
                recurrence = current.returnRecurrence,
                remindEnabled = current.returnRemindEnabled,
                selectedTab = STICKER_TAB_CUSTOM,
            )
        } else {
            DaySheetStickerPanelState.Closed
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(MonthTags.DAY_SHEET_ROOT),
    ) {
        // พื้นหลังกรมท่าทึบ แยกเป็นชั้นลูกด้านล่างเพื่อบล็อกไม่ให้การแตะทะลุลงหน้าเดือน โดยไม่แย่ง touch จาก AndroidView ของ pad
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.navy)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
        )
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
        ) {
            // จอแนวตั้ง (มือถือ): ข้อมูลวันอยู่ด้านบน แผ่นเขียนอยู่ด้านล่าง; จอแนวนอน: ข้อมูลวันซ้าย แผ่นเขียนขวา
            val isPortraitSheet = maxWidth < maxHeight
            val sheetContent: @Composable (Modifier, Modifier) -> Unit = { infoModifier, restModifier ->
                // คอลัมน์ซ้าย: ข้อมูลวันเต็ม + รายการสติ๊กเกอร์ + "+ แปะสติ๊กเกอร์" + ปุ่ม "ย่อกลับ"
                DaySheetInfoColumn(
                    cell = cell,
                    isLocked = isDrawingLocked,
                    isStylusBlockingFinger = isStylusBlockingFinger,
                    isPickerOpen = stickerPanel is DaySheetStickerPanelState.Picker ||
                        stickerPanel is DaySheetStickerPanelState.CreateCustom,
                    managedStickerTypeId = (stickerPanel as? DaySheetStickerPanelState.Manage)?.stickerTypeId,
                    onToggleStickerPicker = {
                        onUserInteraction()
                        stickerPanel = if (stickerPanel is DaySheetStickerPanelState.Picker) {
                            DaySheetStickerPanelState.Closed
                        } else {
                            DaySheetStickerPanelState.Picker()
                        }
                    },
                    onManageSticker = { stickerTypeId ->
                        onUserInteraction()
                        stickerPanel = DaySheetStickerPanelState.Manage(stickerTypeId)
                    },
                    onCollapse = onCollapse,
                    modifier = infoModifier,
                )

                // ฝั่งขวา: แสดงแผงสติ๊กเกอร์เมื่อเปิดอยู่ (ไม่ซ้อนกับ SurfaceView ของหมึกสด) หรือแสดงแถบสลับแผ่น + แผ่นเขียน
                val pageStrokes = remember(dayStrokes, currentPage) {
                    dayStrokes.filter { it.page == currentPage }
                }
                when (val panel = stickerPanel) {
                    DaySheetStickerPanelState.Closed -> {
                        Column(
                            modifier = restModifier,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DaySheetPageBar(
                                currentPage = currentPage,
                                pageCount = pageCount,
                                isDrawingLocked = isDrawingLocked,
                                isStylusBlockingFinger = isStylusBlockingFinger,
                                onSelectPage = onSelectPage,
                                onPreviousPage = onPreviousPage,
                                onNextPage = onNextPage,
                                onAddPage = onAddPage,
                            )

                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = if (isPortraitSheet) Alignment.TopCenter else Alignment.Center,
                            ) {
                                val stackReservePx = if (pageCount > 1) with(LocalDensity.current) { 5.dp.toPx() } else 0f
                                val maxW = (constraints.maxWidth.toFloat() - stackReservePx).coerceAtLeast(1f)
                                val maxH = (constraints.maxHeight.toFloat() - stackReservePx).coerceAtLeast(1f)
                                val (padWPx, padHPx) = fitAspectRatio(maxW, maxH, aspectRatio)
                                val padWDp = with(LocalDensity.current) { padWPx.toDp() }
                                val padHDp = with(LocalDensity.current) { padHPx.toDp() }
                                val cellWDp = with(LocalDensity.current) { validCellW.toDp() }
                                val cellHDp = with(LocalDensity.current) { validCellH.toDp() }
                                val zoomScale = (padWPx / validCellW).coerceAtLeast(0.01f)
                                val hasInfoLine = LocalCalendarThemeVariant.current.hasCellInfoLine(cell)
                                val stripTopRatio = writingStripTopRatio(
                                    metrics = metrics,
                                    rowCount = rowCount,
                                    hasLunar = hasInfoLine,
                                    cellHeightPx = validCellH,
                                    density = density,
                                    themeStyle = themeStyle,
                                )

                                DaySheetPad(
                                    cell = cell,
                                    rowCount = rowCount,
                                    dayStrokes = pageStrokes,
                                    currentPage = currentPage,
                                    pageCount = pageCount,
                                    padWidthPx = padWPx,
                                    padHeightPx = padHPx,
                                    padWidthDp = padWDp,
                                    padHeightDp = padHDp,
                                    cellWidthDp = cellWDp,
                                    cellHeightDp = cellHDp,
                                    zoomScale = zoomScale,
                                    stripTopRatio = stripTopRatio,
                                    renderPath = renderPath,
                                    overlayReady = overlayReady,
                                    epochMillisProvider = epochMillisProvider,
                                    toolStateProvider = toolStateProvider,
                                    onStrokeCommitted = onStrokeCommitted,
                                    onEraseCommitted = onEraseCommitted,
                                    onDrawingInProgressChanged = onDrawingInProgressChanged,
                                    onUserInteraction = onUserInteraction,
                                    onStylusBlockingProviderReady = onStylusBlockingProviderReady,
                                )
                            }
                        }
                    }
                    is DaySheetStickerPanelState.Picker -> {
                        DaySheetStickerPickerPanel(
                            cell = cell,
                            recurrence = panel.recurrence,
                            remindEnabled = panel.remindEnabled,
                            selectedTab = panel.selectedTab,
                            frequentStickerTypes = frequentStickerTypes,
                            customStickers = customStickers,
                            isDrawingLocked = isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            onSelectTab = { tabId ->
                                onUserInteraction()
                                stickerPanel = panel.copy(selectedTab = tabId)
                            },
                            onSelectRecurrence = { rec ->
                                onUserInteraction()
                                stickerPanel = panel.copy(recurrence = rec)
                            },
                            onToggleRemind = {
                                onUserInteraction()
                                stickerPanel = panel.copy(remindEnabled = !panel.remindEnabled)
                            },
                            onPickStickerType = { type ->
                                onUserInteraction()
                                val existing = cell.stickers.firstOrNull { it.stickerTypeId == type.id }
                                if (existing != null) {
                                    stickerPanel = DaySheetStickerPanelState.Manage(type.id)
                                } else {
                                    onAddSticker(cell.date, type, panel.recurrence, panel.remindEnabled)
                                    stickerPanel = DaySheetStickerPanelState.Closed
                                }
                            },
                            onPickCustomSticker = { custom ->
                                onUserInteraction()
                                val typeId = customStickerTypeId(custom.id)
                                val existing = cell.stickers.firstOrNull { it.stickerTypeId == typeId }
                                if (existing != null) {
                                    stickerPanel = DaySheetStickerPanelState.Manage(typeId)
                                } else {
                                    onAddCustomStickerPlacement(
                                        custom.id,
                                        cell.date,
                                        panel.recurrence,
                                        panel.remindEnabled,
                                    )
                                    stickerPanel = DaySheetStickerPanelState.Closed
                                }
                            },
                            onOpenCreateCustom = {
                                onUserInteraction()
                                stickerPanel = DaySheetStickerPanelState.CreateCustom(
                                    returnRecurrence = panel.recurrence,
                                    returnRemindEnabled = panel.remindEnabled,
                                )
                            },
                            onBackToPad = {
                                onUserInteraction()
                                stickerPanel = DaySheetStickerPanelState.Closed
                            },
                            modifier = restModifier,
                        )
                    }
                    is DaySheetStickerPanelState.CreateCustom -> {
                        DaySheetStickerCreatePanel(
                            state = panel,
                            isDrawingLocked = isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            onStateChange = { updated ->
                                onUserInteraction()
                                stickerPanel = updated
                            },
                            onSave = {
                                val trimmed = panel.label.trim()
                                if (trimmed.isNotEmpty()) {
                                    onUserInteraction()
                                    onCreateCustomSticker(trimmed, panel.iconKey, panel.colorKey)
                                    stickerPanel = DaySheetStickerPanelState.Picker(
                                        recurrence = panel.returnRecurrence,
                                        remindEnabled = panel.returnRemindEnabled,
                                        selectedTab = STICKER_TAB_CUSTOM,
                                    )
                                }
                            },
                            onCancel = {
                                onUserInteraction()
                                stickerPanel = DaySheetStickerPanelState.Picker(
                                    recurrence = panel.returnRecurrence,
                                    remindEnabled = panel.returnRemindEnabled,
                                    selectedTab = STICKER_TAB_CUSTOM,
                                )
                            },
                            modifier = restModifier,
                        )
                    }
                    is DaySheetStickerPanelState.Manage -> {
                        if (managedSticker != null) {
                            DaySheetStickerManagePanel(
                                cell = cell,
                                sticker = managedSticker,
                                isDrawingLocked = isDrawingLocked,
                                isStylusBlockingFinger = isStylusBlockingFinger,
                                onToggleRemind = {
                                    onUserInteraction()
                                    onSetStickerRemind(
                                        managedSticker.backingRuleIds,
                                        !managedSticker.isRemindEnabled,
                                    )
                                },
                                onSkipToday = {
                                    onUserInteraction()
                                    onSkipStickerDate(managedSticker.backingRuleIds, cell.date)
                                    stickerPanel = DaySheetStickerPanelState.Closed
                                },
                                onStopFromToday = {
                                    onUserInteraction()
                                    onStopStickerFromDate(managedSticker.backingRuleIds, cell.date)
                                    stickerPanel = DaySheetStickerPanelState.Closed
                                },
                                onDeleteCustomDefinition = managedSticker.customStickerId?.let { customId ->
                                    {
                                        onUserInteraction()
                                        onDeleteCustomSticker(customId)
                                    }
                                },
                                onBackToPad = {
                                    onUserInteraction()
                                    stickerPanel = DaySheetStickerPanelState.Closed
                                },
                                modifier = restModifier,
                            )
                        } else {
                            Spacer(modifier = restModifier)
                        }
                    }
                }
            }
            if (isPortraitSheet) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    sheetContent(
                        Modifier.fillMaxWidth().fillMaxHeight(0.36f),
                        Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sheetContent(
                        Modifier.width(metrics.daySheetLeftColumnWidth).fillMaxHeight(),
                        Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }

        // แถบแจ้งเตือน (แสดงใน day-sheet ได้เมื่อพื้นที่เต็ม/เก็บไม่ได้/ไฟล์เสีย โดยไม่บังการเขียน)
        NoticeBar(
            text = noticeBarText,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
private fun DaySheetInfoColumn(
    cell: MonthCellUiModel.Day,
    isLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    isPickerOpen: Boolean,
    managedStickerTypeId: String?,
    onToggleStickerPicker: () -> Unit,
    onManageSticker: (String) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val themeStyle = LocalCalendarThemeStyle.current
    val themeVariant = LocalCalendarThemeVariant.current
    val localDensity = LocalDensity.current
    val infoTextSp = with(localDensity) { metrics.daySheetInfoTextSize.toSp() }
    val infoLineSp = with(localDensity) { (metrics.daySheetInfoTextSize * 1.35f).toSp() }
    val numberSp = with(localDensity) { metrics.daySheetNumberSize.toSp() }
    val numberLineRatio = themeVariant.daySheetNumberLineRatio
    val numberLineSp = with(localDensity) { (metrics.daySheetNumberSize * numberLineRatio).toSp() }
    val subInfoDp = (metrics.daySheetInfoTextSize.value - 2f).coerceAtLeast(16f).dp
    val subInfoSp = with(localDensity) { subInfoDp.toSp() }
    val subInfoLineSp = with(localDensity) { (subInfoDp * 1.35f).toSp() }
    val holidayLineSp = with(localDensity) { (subInfoDp * 1.3f).toSp() }
    val chineseSp = with(localDensity) { metrics.daySheetChineseTextSize.toSp() }
    val chineseLineSp = with(localDensity) { (metrics.daySheetChineseTextSize * 1.4f).toSp() }

    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // ชื่อวันเต็ม (เช่น พฤหัสบดี)
            Text(
                text = cell.weekdayFullText,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = infoTextSp,
                lineHeight = infoLineSp,
                color = colors.paper,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
            )

            // เลขวันที่ใหญ่ (120dp compact / 136dp regular)
            Text(
                text = cell.dayNumberText,
                fontFamily = themeVariant.daySheetNumberFont,
                fontWeight = themeVariant.daySheetNumberWeight,
                fontSize = numberSp,
                lineHeight = numberLineSp,
                color = colors.paper,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
            )

            // เดือนและปี พ.ศ. (เช่น ธันวาคม 2569)
            Text(
                text = cell.monthYearText,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = infoTextSp,
                lineHeight = infoLineSp,
                color = colors.paper,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
            )

            // ดอกบัววันพระในธีมใหม่ (แทนป้าย "พระ" ตามผลลอง Kindle 2026-12-07)
            if (themeStyle == CalendarThemeStyle.MODERN && cell.isWanPhra) {
                LotusMark(
                    contentDescription = "วันพระ",
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .width(28.dp)
                        .testTag(MonthTags.dayLotus(cell.date)),
                )
            }

            // ข้างขึ้น-แรมพร้อมเลขเดือน (แสดงเสมอแม้วันหยุด, ตัวหนาเมื่อเป็นวันพระ)
            if (cell.lunarFullText != null) {
                Text(
                    text = cell.lunarFullText,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = if (cell.isWanPhra) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = subInfoSp,
                    lineHeight = subInfoLineSp,
                    color = colors.paper,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    style = compactTextStyle(),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            // วันจีนเต็ม (ซ่อนเมื่อปิดวันจีน)
            if (cell.chineseFullText != null) {
                Text(
                    text = cell.chineseFullText,
                    fontFamily = themeVariant.daySheetChineseFont,
                    fontWeight = themeVariant.daySheetChineseWeight,
                    fontSize = chineseSp,
                    lineHeight = chineseLineSp,
                    color = colors.paper,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    style = compactTextStyle(),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }

            // เลขมงคลประจำวัน (โหราศาสตร์ไทย เพื่อความบันเทิง)
            cell.luckyNumbers?.let { lucky ->
                LuckyNumbersCard(lucky = lucky, modifier = Modifier.padding(top = 10.dp))
            }

            // ชื่อวันหยุดเต็ม (ป้ายแดง #C4101A มุมมน 4dp ขึ้นบรรทัดใหม่ได้ไม่ตัดคำ; หรือเทศกาล/วันสำคัญเมื่อไม่มีวันหยุดราชการ)
            if (cell.fullHolidayName != null) {
                val badgeModifier = if (cell.isFullHolidayRed) {
                    Modifier
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.red)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                } else {
                    Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp)
                }
                Box(
                    modifier = badgeModifier.testTag(MonthTags.DAY_SHEET_HOLIDAY_LABEL),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cell.fullHolidayName,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = subInfoSp,
                        lineHeight = holidayLineSp,
                        color = colors.paper,
                        textAlign = TextAlign.Center,
                        softWrap = true,
                        style = compactTextStyle(),
                    )
                }
            }

            // ส่วนรายการสติ๊กเกอร์ที่แปะอยู่ในวันนี้ (ผูกกับวัน ไม่แยกตามแผ่นลายมือ)
            if (cell.stickers.isNotEmpty()) {
                val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * localDensity.density
                Box(
                    modifier = Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.paper.copy(alpha = 0.22f)),
                )
                Text(
                    text = "สติ๊กเกอร์ของวันนี้",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = colors.selected,
                    maxLines = 1,
                    softWrap = false,
                    style = compactTextStyle(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(MonthTags.DAY_SHEET_STICKER_LIST),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (sticker in cell.stickers) {
                        DaySheetPlacedStickerChip(
                            sticker = sticker,
                            isSelected = managedStickerTypeId == sticker.stickerTypeId,
                            enabled = !isLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            palmThresholdPx = palmThresholdPx,
                            onClick = { onManageSticker(sticker.stickerTypeId) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // ปุ่ม "+ แปะสติ๊กเกอร์" (พื้นเหลืองอ่อน ขอบแดง สูง >= 48dp ตาม DESIGN.md)
        DaySheetAddStickerButton(
            isPickerOpen = isPickerOpen,
            isLocked = isLocked,
            isStylusBlockingFinger = isStylusBlockingFinger,
            onClick = onToggleStickerPicker,
        )

        Spacer(Modifier.height(8.dp))

        // ปุ่ม "ย่อกลับ" ล่างสุด (พื้นขาว ตัวหนังสือกรมท่า มุมมน 12dp สูง ≥ 64dp ทำงานเมื่อยกนิ้วในปุ่ม)
        DaySheetCollapseButton(
            isLocked = isLocked,
            isStylusBlockingFinger = isStylusBlockingFinger,
            onCollapse = onCollapse,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DaySheetCollapseButton(
    isLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onCollapse: () -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val currentLocked by rememberUpdatedState(isLocked)
    val currentStylusBlocking by rememberUpdatedState(isStylusBlockingFinger)
    val currentOnCollapse by rememberUpdatedState(onCollapse)

    val touchGuard = remember(density) {
        ToolRailTouchGuard(
            palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density,
            isDrawingInProgress = { currentLocked },
            isStylusBlockingFinger = { timeMs -> currentStylusBlocking(timeMs) },
        )
    }
    val touchState = remember { CollapseButtonTouchState() }
    val shape = RoundedCornerShape(metrics.buttonCorner)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(shape)
            .background(colors.paper)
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
                        touchState.pressed = touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(index), event.eventTime)
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        touchState.pressed = false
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
                        if (accept) currentOnCollapse()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        touchState.pressed = false
                        true
                    }
                    else -> true
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = DAY_SHEET_COLLAPSE_LABEL
                role = Role.Button
                onClick(label = DAY_SHEET_COLLAPSE_LABEL) {
                    if (currentLocked) {
                        false
                    } else {
                        currentOnCollapse()
                        true
                    }
                }
            }
            .testTag(MonthTags.DAY_SHEET_COLLAPSE_BTN),
        contentAlignment = Alignment.Center,
    ) {
        val collapseTextSp = with(LocalDensity.current) { 24.dp.toSp() }
        val collapseLineSp = with(LocalDensity.current) { 30.dp.toSp() }
        Text(
            text = DAY_SHEET_COLLAPSE_LABEL,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.ExtraBold,
            fontSize = collapseTextSp,
            lineHeight = collapseLineSp,
            color = colors.navy,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

private class CollapseButtonTouchState {
    var pressed: Boolean = false
    var widthPx: Int = 0
    var heightPx: Int = 0
}

@Composable
private fun DaySheetPad(
    cell: MonthCellUiModel.Day,
    rowCount: Int,
    dayStrokes: List<InkStroke>,
    currentPage: Int,
    pageCount: Int,
    padWidthPx: Float,
    padHeightPx: Float,
    padWidthDp: androidx.compose.ui.unit.Dp,
    padHeightDp: androidx.compose.ui.unit.Dp,
    cellWidthDp: androidx.compose.ui.unit.Dp,
    cellHeightDp: androidx.compose.ui.unit.Dp,
    zoomScale: Float,
    stripTopRatio: Float,
    renderPath: RenderPath,
    overlayReady: Boolean,
    epochMillisProvider: () -> Long,
    toolStateProvider: () -> ToolState,
    onStrokeCommitted: (StrokeDraft, InkStroke) -> Unit,
    onEraseCommitted: (List<String>) -> Unit,
    onDrawingInProgressChanged: (Boolean) -> Unit,
    onUserInteraction: () -> Unit,
    onStylusBlockingProviderReady: (((Long) -> Boolean) -> Unit)?,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val themeStyle = LocalCalendarThemeStyle.current
    val density = LocalDensity.current.density
    val strokePaint = remember { CommittedStrokeRenderer.newStrokePaint() }
    val dotPaint = remember { CommittedStrokeRenderer.newDotPaint() }
    val path = remember { android.graphics.Path() }
    val surfaceLayout = remember(cell.date, padWidthPx, padHeightPx, density) {
        if (padWidthPx > 0f && padHeightPx > 0f) {
            DaySheetSurfaceLayout.forDate(
                date = cell.date,
                widthPx = padWidthPx,
                heightPx = padHeightPx,
                density = density,
            )
        } else {
            null
        }
    }

    val padShape = RoundedCornerShape(metrics.daySheetPadCorner)

    Box(
        modifier = Modifier.size(
            width = if (pageCount > 1) padWidthDp + 5.dp else padWidthDp,
            height = if (pageCount > 1) padHeightDp + 5.dp else padHeightDp,
        ),
    ) {
        // ขอบกระดาษซ้อนแบน (+5dp/+5dp) เมื่อมี >= 2 แผ่น (ห้ามใช้เงาเบลอ)
        if (pageCount > 1) {
            Box(
                modifier = Modifier
                    .offset(x = 5.dp, y = 5.dp)
                    .size(width = padWidthDp, height = padHeightDp)
                    .clip(padShape)
                    .background(Color(0xFFDCEBE9))
                    .border(1.dp, Color(0xFFAFCFCB), padShape),
            )
        }

        Box(
            modifier = Modifier
                .size(width = padWidthDp, height = padHeightDp)
                .clip(padShape)
                .background(colors.paper)
                .testTag(MonthTags.DAY_SHEET_PAD),
        ) {
        // 1. เงาตัวพิมพ์ของช่องวันจาง 16% (ขนาดเท่าช่องจริงแล้วขยายด้วย zoomScale จากมุมซ้ายบน ไม่มีขอบตาราง)
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .requiredSize(width = cellWidthDp, height = cellHeightDp)
                .graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                    alpha = 0.16f
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            DayCell(
                cell = cell,
                rowCount = rowCount,
                drawRightBorder = false,
                drawBottomBorder = false,
                isGhost = true,
            )
        }

        // 2. ขอบบนแถบจด (ธีมใหม่: เส้นประ, ธีมอื่นของรุ่น: ตามที่ธีมกำหนด) + เส้นประหนึ่งเส้นกึ่งกลางแถบจด (A12)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stripY = stripTopRatio * size.height
            val ruleY = (stripY + size.height) * 0.5f
            val linePx = 2.dp.toPx()
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()), 0f)
            drawLine(
                color = colors.daySheetStripLine,
                start = Offset(0f, stripY),
                end = Offset(size.width, stripY),
                strokeWidth = linePx,
                pathEffect = if (themeStyle == CalendarThemeStyle.MODERN) dashEffect else null,
            )
            drawLine(
                color = colors.daySheetRuleLine,
                start = Offset(0f, ruleY),
                end = Offset(size.width, ruleY),
                strokeWidth = linePx,
                pathEffect = dashEffect,
            )
        }

        // 3. เส้นหมึกที่บันทึกแล้วของวันนั้น (clip ที่ขอบแผ่น, ใช้ daySheetDisplayWidth ไม่บังคับขั้นต่ำ 1.25dp)
        if (dayStrokes.isNotEmpty() && surfaceLayout != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawIntoCanvas { composeCanvas ->
                    CommittedStrokeRenderer.drawSingleCellStrokes(
                        canvas = composeCanvas.nativeCanvas,
                        strokes = dayStrokes,
                        placement = surfaceLayout.placement,
                        density = density,
                        strokePaint = strokePaint,
                        dotPaint = dotPaint,
                        path = path,
                        minDisplayWidthPx = 0f,
                    )
                }
            }
        }

        // 4. ชั้นเขียน/ยางลบสด (ติดตั้งหลังแอนิเมชันขยายเสร็จ เพื่อไม่ให้ InProgressStrokesView อยู่ใต้ scale transform — R-006)
        if (overlayReady) {
            DaySheetInkOverlay(
                date = cell.date,
                strokes = dayStrokes,
                renderPath = renderPath,
                epochMillisProvider = epochMillisProvider,
                onStrokeCommitted = onStrokeCommitted,
                onDrawingInProgressChanged = onDrawingInProgressChanged,
                onUserInteraction = onUserInteraction,
                onStylusBlockingProviderReady = onStylusBlockingProviderReady,
                modifier = Modifier.fillMaxSize(),
                toolStateProvider = toolStateProvider,
                onEraseCommitted = onEraseCommitted,
                currentPage = currentPage,
            )
        }

        // 5. ลายน้ำมุมขวาบน "แผ่นที่ X / N" เมื่อมี >= 2 แผ่น
        if (pageCount > 1) {
            Text(
                text = "แผ่นที่ ${currentPage + 1} / $pageCount",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = colors.navy.copy(alpha = 0.45f),
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 10.dp)
                    .testTag(MonthTags.DAY_SHEET_PAGE_WATERMARK),
            )
        }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DaySheetPageBar(
    currentPage: Int,
    pageCount: Int,
    isDrawingLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onSelectPage: (Int) -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onAddPage: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density
    val barShape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(Color(0xFF053835))
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(MonthTags.DAY_SHEET_PAGE_BAR),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val canPrev = currentPage > 0 && !isDrawingLocked
        PageBarActionButton(
            label = "‹ แผ่นก่อน",
            contentDesc = if (currentPage > 0) "แผ่นก่อนหน้า แผ่นที่ $currentPage" else "แผ่นก่อนหน้า",
            enabled = canPrev,
            isStylusBlockingFinger = isStylusBlockingFinger,
            palmThresholdPx = palmThresholdPx,
            onClick = onPreviousPage,
            testTag = MonthTags.DAY_SHEET_PREV_PAGE,
        )

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (pageIndex in 0 until pageCount) {
                val isSelected = pageIndex == currentPage
                val pillShape = RoundedCornerShape(8.dp)
                val pillBg = if (isSelected) colors.paper else Color(0xFF13706A)
                val pillFg = if (isSelected) colors.navy else colors.paper
                val pillContentDesc = "แผ่นที่ ${pageIndex + 1} จาก $pageCount แผ่น"
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(pillShape)
                        .background(pillBg)
                        .then(
                            if (isSelected) {
                                Modifier.border(2.dp, colors.paper, pillShape)
                            } else {
                                Modifier
                            },
                        )
                        .guardedPageBarTouch(
                            enabled = !isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            palmThresholdPx = palmThresholdPx,
                            contentDesc = pillContentDesc,
                            isSelected = isSelected,
                            onClick = { onSelectPage(pageIndex) },
                        )
                        .padding(horizontal = 12.dp)
                        .testTag(MonthTags.daySheetPagePill(pageIndex)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${pageIndex + 1}",
                        fontFamily = CalendarFonts.Kanit,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = pillFg,
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }

        when {
            currentPage + 1 < pageCount -> {
                PageBarActionButton(
                    label = "แผ่นถัดไป ›",
                    contentDesc = "แผ่นถัดไป แผ่นที่ ${currentPage + 2}",
                    enabled = !isDrawingLocked,
                    isStylusBlockingFinger = isStylusBlockingFinger,
                    palmThresholdPx = palmThresholdPx,
                    onClick = onNextPage,
                    testTag = MonthTags.DAY_SHEET_NEXT_PAGE,
                )
            }
            pageCount < InkFormat.MAX_PAGES_PER_DAY -> {
                PageBarActionButton(
                    label = "+ เพิ่มแผ่น",
                    contentDesc = "เพิ่มแผ่นใหม่ แผ่นที่ ${pageCount + 1}",
                    enabled = !isDrawingLocked,
                    isStylusBlockingFinger = isStylusBlockingFinger,
                    palmThresholdPx = palmThresholdPx,
                    onClick = onAddPage,
                    isAccent = true,
                    testTag = MonthTags.DAY_SHEET_ADD_PAGE,
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .padding(horizontal = 10.dp)
                        .semantics(mergeDescendants = true) {}
                        .testTag(MonthTags.DAY_SHEET_PAGE_MAX_HINT),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "ครบ ${InkFormat.MAX_PAGES_PER_DAY} แผ่น",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = colors.paper.copy(alpha = 0.8f),
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PageBarActionButton(
    label: String,
    contentDesc: String,
    enabled: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    palmThresholdPx: Float,
    onClick: () -> Unit,
    testTag: String,
    isAccent: Boolean = false,
) {
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(8.dp)
    val bg = when {
        !enabled -> Color(0xFF0A4A46)
        isAccent -> colors.paper
        else -> Color(0xFF167B74)
    }
    val fg = when {
        !enabled -> colors.paper.copy(alpha = 0.4f)
        isAccent -> colors.navy
        else -> colors.paper
    }
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(bg)
            .guardedPageBarTouch(
                enabled = enabled,
                isStylusBlockingFinger = isStylusBlockingFinger,
                palmThresholdPx = palmThresholdPx,
                contentDesc = contentDesc,
                isSelected = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = fg,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.guardedPageBarTouch(
    enabled: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    palmThresholdPx: Float,
    contentDesc: String,
    isSelected: Boolean?,
    onClick: () -> Unit,
): Modifier {
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnClick by rememberUpdatedState(onClick)
    val currentStylusBlocking by rememberUpdatedState(isStylusBlockingFinger)
    val touchState = remember { CollapseButtonTouchState() }
    val touchGuard = remember(palmThresholdPx) {
        ToolRailTouchGuard(
            palmThresholdPx = palmThresholdPx,
            isDrawingInProgress = { !currentEnabled },
            isStylusBlockingFinger = { t -> currentStylusBlocking(t) },
        )
    }
    return this
        .onSizeChanged { size ->
            touchState.widthPx = size.width
            touchState.heightPx = size.height
        }
        .pointerInteropFilter { event ->
            val count = event.pointerCount.coerceAtLeast(1)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val tool = InputTool.fromToolType(event.getToolType(0))
                    touchState.pressed = touchGuard.shouldAcceptTouch(tool, event.getTouchMajor(0), event.eventTime)
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    touchState.pressed = false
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
                    if (accept) currentOnClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    touchState.pressed = false
                    true
                }
                else -> true
            }
        }
        .semantics(mergeDescendants = true) {
            contentDescription = contentDesc
            role = Role.Button
            if (isSelected != null) {
                selected = isSelected
            }
            onClick(label = contentDesc) {
                if (!currentEnabled) {
                    false
                } else {
                    currentOnClick()
                    true
                }
            }
        }
}

internal const val DAY_SHEET_COLLAPSE_LABEL: String = "ย่อกลับ"
internal const val DAY_SHEET_ADD_STICKER_LABEL: String = "+ แปะสติ๊กเกอร์"
internal const val DAY_SHEET_STICKER_BACK_LABEL: String = "กลับแผ่นเขียน"
internal const val STICKER_TAB_FREQUENT: String = "frequent"
internal const val STICKER_TAB_CUSTOM: String = "custom"

private sealed interface DaySheetStickerPanelState {
    data object Closed : DaySheetStickerPanelState
    data class Picker(
        val recurrence: StickerRecurrence = StickerRecurrence.NONE,
        val remindEnabled: Boolean = true,
        val selectedTab: String = STICKER_TAB_FREQUENT,
    ) : DaySheetStickerPanelState
    data class CreateCustom(
        val label: String = "",
        val iconKey: String = "star",
        val colorKey: String = "blue",
        val returnRecurrence: StickerRecurrence = StickerRecurrence.NONE,
        val returnRemindEnabled: Boolean = true,
    ) : DaySheetStickerPanelState
    data class Manage(
        val stickerTypeId: String,
    ) : DaySheetStickerPanelState
}

@Composable
private fun DaySheetAddStickerButton(
    isPickerOpen: Boolean,
    isLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onClick: () -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density
    val shape = RoundedCornerShape(metrics.buttonCorner)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clip(shape)
            .background(colors.selected)
            .border(width = if (isPickerOpen) 3.5.dp else 2.dp, color = colors.red, shape = shape)
            .guardedPageBarTouch(
                enabled = !isLocked,
                isStylusBlockingFinger = isStylusBlockingFinger,
                palmThresholdPx = palmThresholdPx,
                contentDesc = "แปะสติ๊กเกอร์",
                isSelected = isPickerOpen,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(MonthTags.DAY_SHEET_ADD_STICKER_BTN),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = DAY_SHEET_ADD_STICKER_LABEL,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 17.sp,
            lineHeight = 22.sp,
            color = colors.printInk,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
        )
    }
}

@Composable
private fun DaySheetPlacedStickerChip(
    sticker: ResolvedSticker,
    isSelected: Boolean,
    enabled: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    palmThresholdPx: Float,
    onClick: () -> Unit,
) {
    val pair = StickerVisuals.colorsFor(sticker)
    val suffix = StickerVisuals.recurrenceChipSuffix(sticker.recurrence)
    val displayText = if (suffix != null) {
        "${sticker.labelThai} · $suffix"
    } else {
        sticker.labelThai
    }
    val remindDesc = if (sticker.isRemindEnabled) "เปิดเตือน" else "ปิดเตือน"
    val contentDesc = "จัดการสติ๊กเกอร์ ${sticker.labelThai} ${StickerVisuals.recurrenceDisplayLabel(sticker.recurrence)} $remindDesc"
    val shape = RoundedCornerShape(8.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(pair.background)
            .border(
                width = if (isSelected) 3.dp else 1.5.dp,
                color = pair.border,
                shape = shape,
            )
            .guardedPageBarTouch(
                enabled = enabled,
                isStylusBlockingFinger = isStylusBlockingFinger,
                palmThresholdPx = palmThresholdPx,
                contentDesc = contentDesc,
                isSelected = if (isSelected) true else null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(MonthTags.daySheetStickerChip(sticker.stickerTypeId)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StickerVectorIcon(
            sticker = sticker,
            tint = pair.foreground,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = displayText,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            color = pair.foreground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = compactTextStyle(),
            modifier = Modifier.weight(1f),
        )
        if (sticker.isRemindEnabled) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .testTag(MonthTags.daySheetStickerBell(sticker.stickerTypeId)),
                contentAlignment = Alignment.Center,
            ) {
                StickerBellIcon(
                    tint = pair.foreground,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaySheetStickerPickerPanel(
    cell: MonthCellUiModel.Day,
    recurrence: StickerRecurrence,
    remindEnabled: Boolean,
    selectedTab: String,
    frequentStickerTypes: List<StickerType>,
    customStickers: List<CustomSticker>,
    isDrawingLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onSelectTab: (String) -> Unit,
    onSelectRecurrence: (StickerRecurrence) -> Unit,
    onToggleRemind: () -> Unit,
    onPickStickerType: (StickerType) -> Unit,
    onPickCustomSticker: (CustomSticker) -> Unit,
    onOpenCreateCustom: () -> Unit,
    onBackToPad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density
    val cardShape = RoundedCornerShape(12.dp)

    val tabs = remember {
        buildList {
            add(STICKER_TAB_FREQUENT to "ใช้บ่อย")
            for (cat in StickerCategory.entries) {
                add(cat.id to cat.labelThai)
            }
            add(STICKER_TAB_CUSTOM to "สร้างเอง")
        }
    }

    Column(
        modifier = modifier
            .clip(cardShape)
            .background(colors.paper)
            .border(width = 2.dp, color = colors.navy, shape = cardShape)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag(MonthTags.STICKER_PICKER_PANEL),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // แถบหัวแผงแปะสติ๊กเกอร์ + ปุ่มกลับแผ่นเขียน
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "แปะสติ๊กเกอร์ (${cell.dayNumberText} ${cell.monthYearText})",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                color = colors.navy,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = compactTextStyle(),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            StickerPanelBackButton(
                enabled = !isDrawingLocked,
                isStylusBlockingFinger = isStylusBlockingFinger,
                palmThresholdPx = palmThresholdPx,
                onClick = onBackToPad,
            )
        }

        // แถบตัวเลือกการวนซ้ำ 3 ปุ่ม + สวิตช์ "เตือนนัดนี้"
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.paperEmpty)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "การวนซ้ำ:",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = colors.printInk,
                    style = compactTextStyle(),
                )
                for (option in StickerRecurrence.entries) {
                    val isSelected = recurrence == option
                    val optLabel = StickerVisuals.recurrenceDisplayLabel(option)
                    val optShape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                            .clip(optShape)
                            .background(if (isSelected) colors.selected else colors.paper)
                            .border(
                                width = if (isSelected) 2.dp else 1.5.dp,
                                color = if (isSelected) colors.red else colors.gridLine,
                                shape = optShape,
                            )
                            .guardedPageBarTouch(
                                enabled = !isDrawingLocked,
                                isStylusBlockingFinger = isStylusBlockingFinger,
                                palmThresholdPx = palmThresholdPx,
                                contentDesc = "การวนซ้ำ $optLabel",
                                isSelected = isSelected,
                                onClick = { onSelectRecurrence(option) },
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag(MonthTags.stickerRecurrenceOption(option)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = optLabel,
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                            fontSize = 15.sp,
                            lineHeight = 19.sp,
                            color = colors.printInk,
                            maxLines = 1,
                            softWrap = false,
                            style = compactTextStyle(),
                        )
                    }
                }
            }

            StickerRemindToggleButton(
                checked = remindEnabled,
                enabled = !isDrawingLocked,
                onClick = onToggleRemind,
                testTag = MonthTags.STICKER_PICKER_REMIND_TOGGLE,
            )
        }

        // แถบแท็บหมวดสติ๊กเกอร์ (เลื่อนแนวนอนได้)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for ((tabId, tabLabel) in tabs) {
                val isSelected = selectedTab == tabId
                val tabShape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(tabShape)
                        .background(if (isSelected) colors.navy else colors.paperEmpty)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) colors.navy else colors.gridLine,
                            shape = tabShape,
                        )
                        .guardedPageBarTouch(
                            enabled = !isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            palmThresholdPx = palmThresholdPx,
                            contentDesc = "หมวด $tabLabel",
                            isSelected = isSelected,
                            onClick = { onSelectTab(tabId) },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(MonthTags.stickerCategoryTab(tabId)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tabLabel,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = if (isSelected) colors.paper else colors.printInk,
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                    )
                }
            }
        }

        if (selectedTab == STICKER_TAB_CUSTOM) {
            // แท็บสร้างเอง
            val createShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(createShape)
                    .background(colors.selected)
                    .border(2.dp, colors.red, createShape)
                    .guardedPageBarTouch(
                        enabled = !isDrawingLocked,
                        isStylusBlockingFinger = isStylusBlockingFinger,
                        palmThresholdPx = palmThresholdPx,
                        contentDesc = "สร้างสติ๊กเกอร์เอง",
                        isSelected = null,
                        onClick = onOpenCreateCustom,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(MonthTags.STICKER_CREATE_OPEN_BTN),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+ สร้างสติ๊กเกอร์เอง",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    color = colors.printInk,
                    maxLines = 1,
                    softWrap = false,
                    style = compactTextStyle(),
                )
            }

            if (customStickers.isEmpty()) {
                Text(
                    text = "ยังไม่มีสติ๊กเกอร์ที่สร้างเอง กดปุ่มด้านบนเพื่อสร้างได้ทันที",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = colors.printInk.copy(alpha = 0.72f),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                val customRows = remember(customStickers) { customStickers.chunked(3) }
                for (rowItems in customRows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (custom in rowItems) {
                            val typeId = customStickerTypeId(custom.id)
                            val pair = StickerVisuals.colorsForColorKey(custom.colorKey)
                            val isAlreadyPlaced = cell.stickers.any { it.stickerTypeId == typeId }
                            val btnShape = RoundedCornerShape(10.dp)
                            val btnDesc = if (isAlreadyPlaced) {
                                "${custom.label} แปะแล้ว แตะเพื่อจัดการ"
                            } else {
                                "แปะสติ๊กเกอร์ ${custom.label}"
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 68.dp)
                                    .clip(btnShape)
                                    .background(pair.background)
                                    .border(
                                        width = if (isAlreadyPlaced) 2.5.dp else 1.5.dp,
                                        color = pair.border,
                                        shape = btnShape,
                                    )
                                    .guardedPageBarTouch(
                                        enabled = !isDrawingLocked,
                                        isStylusBlockingFinger = isStylusBlockingFinger,
                                        palmThresholdPx = palmThresholdPx,
                                        contentDesc = btnDesc,
                                        isSelected = if (isAlreadyPlaced) true else null,
                                        onClick = { onPickCustomSticker(custom) },
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag(MonthTags.stickerTypeButton(typeId)),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                StickerVectorIcon(
                                    iconKey = custom.iconKey,
                                    tint = pair.foreground,
                                    modifier = Modifier.size(26.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = custom.label,
                                        fontFamily = CalendarFonts.Sarabun,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp,
                                        lineHeight = 22.sp,
                                        color = pair.foreground,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        style = compactTextStyle(),
                                    )
                                    if (isAlreadyPlaced) {
                                        Text(
                                            text = "แปะแล้ว",
                                            fontFamily = CalendarFonts.Sarabun,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            lineHeight = 16.sp,
                                            color = pair.foreground,
                                            maxLines = 1,
                                            softWrap = false,
                                            style = compactTextStyle(),
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            val typesToDisplay = remember(selectedTab, frequentStickerTypes) {
                if (selectedTab == STICKER_TAB_FREQUENT) {
                    frequentStickerTypes
                } else {
                    val cat = StickerCategory.entries.firstOrNull { it.id == selectedTab }
                    if (cat != null) StickerType.byCategory(cat) else frequentStickerTypes
                }
            }
            val rows = remember(typesToDisplay) { typesToDisplay.chunked(3) }
            for (rowTypes in rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (type in rowTypes) {
                        val pair = StickerVisuals.colorsFor(type)
                        val isAlreadyPlaced = cell.stickers.any { it.stickerTypeId == type.id }
                        val btnShape = RoundedCornerShape(10.dp)
                        val btnDesc = if (isAlreadyPlaced) {
                            "${type.labelThai} แปะแล้ว แตะเพื่อจัดการ"
                        } else {
                            "แปะสติ๊กเกอร์ ${type.labelThai}"
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 68.dp)
                                .clip(btnShape)
                                .background(pair.background)
                                .border(
                                    width = if (isAlreadyPlaced) 2.5.dp else 1.5.dp,
                                    color = pair.border,
                                    shape = btnShape,
                                )
                                .guardedPageBarTouch(
                                    enabled = !isDrawingLocked,
                                    isStylusBlockingFinger = isStylusBlockingFinger,
                                    palmThresholdPx = palmThresholdPx,
                                    contentDesc = btnDesc,
                                    isSelected = if (isAlreadyPlaced) true else null,
                                    onClick = { onPickStickerType(type) },
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag(MonthTags.stickerTypeButton(type)),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            StickerVectorIcon(
                                type = type,
                                tint = pair.foreground,
                                modifier = Modifier.size(26.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = type.labelThai,
                                    fontFamily = CalendarFonts.Sarabun,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp,
                                    lineHeight = 22.sp,
                                    color = pair.foreground,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = compactTextStyle(),
                                )
                                if (isAlreadyPlaced) {
                                    Text(
                                        text = "แปะแล้ว",
                                        fontFamily = CalendarFonts.Sarabun,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        color = pair.foreground,
                                        maxLines = 1,
                                        softWrap = false,
                                        style = compactTextStyle(),
                                    )
                                }
                            }
                        }
                    }
                    repeat(3 - rowTypes.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            if (selectedTab == STICKER_TAB_FREQUENT) {
                val createShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clip(createShape)
                        .background(colors.paperEmpty)
                        .border(1.5.dp, colors.navy, createShape)
                        .guardedPageBarTouch(
                            enabled = !isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            palmThresholdPx = palmThresholdPx,
                            contentDesc = "สร้างสติ๊กเกอร์เอง",
                            isSelected = null,
                            onClick = onOpenCreateCustom,
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag(MonthTags.STICKER_CREATE_OPEN_BTN),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "+ สร้างสติ๊กเกอร์เอง",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                        color = colors.navy,
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaySheetStickerCreatePanel(
    state: DaySheetStickerPanelState.CreateCustom,
    isDrawingLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onStateChange: (DaySheetStickerPanelState.CreateCustom) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density
    val cardShape = RoundedCornerShape(12.dp)
    val previewColors = StickerVisuals.colorsForColorKey(state.colorKey)
    val canSave = state.label.trim().isNotEmpty() && !isDrawingLocked

    Column(
        modifier = modifier
            .clip(cardShape)
            .background(colors.paper)
            .border(width = 2.dp, color = colors.navy, shape = cardShape)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag(MonthTags.STICKER_CREATE_PANEL),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "สร้างสติ๊กเกอร์เอง",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            color = colors.navy,
            style = compactTextStyle(),
        )

        // ตัวอย่างชิปแบบสด
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "ตัวอย่าง:",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = colors.printInk,
            )
            val previewShape = RoundedCornerShape(8.dp)
            Row(
                modifier = Modifier
                    .clip(previewShape)
                    .background(previewColors.background)
                    .border(1.5.dp, previewColors.border, previewShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StickerVectorIcon(
                    iconKey = state.iconKey,
                    tint = previewColors.foreground,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = state.label.trim().ifEmpty { "ชื่อสติ๊กเกอร์" },
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = previewColors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // ช่องกรอกชื่อสั้น + ตัวนับสด
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(
                value = state.label,
                onValueChange = { incoming ->
                    val clamped = incoming.take(CUSTOM_STICKER_MAX_LABEL_LENGTH)
                    onStateChange(state.copy(label = clamped))
                },
                label = {
                    Text(
                        text = "ชื่อสติ๊กเกอร์",
                        fontFamily = CalendarFonts.Sarabun,
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(MonthTags.STICKER_CREATE_LABEL_INPUT),
            )
            Text(
                text = "สูงสุด $CUSTOM_STICKER_MAX_LABEL_LENGTH ตัวอักษร · พิมพ์แล้ว ${state.label.length}",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = colors.printInk.copy(alpha = 0.78f),
                modifier = Modifier.testTag(MonthTags.STICKER_CREATE_LABEL_COUNT),
            )
        }

        // กริดเลือกไอคอนเวกเตอร์
        Text(
            text = "เลือกไอคอน",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = colors.navy,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (iconKey in CustomStickerIconRegistry.selectableKeys) {
                val isSelected = state.iconKey == iconKey
                val itemShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(itemShape)
                        .background(if (isSelected) previewColors.background else colors.paperEmpty)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) previewColors.border else colors.gridLine,
                            shape = itemShape,
                        )
                        .guardedPageBarTouch(
                            enabled = !isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            palmThresholdPx = palmThresholdPx,
                            contentDesc = "ไอคอน $iconKey",
                            isSelected = isSelected,
                            onClick = { onStateChange(state.copy(iconKey = iconKey)) },
                        )
                        .testTag(MonthTags.stickerCreateIcon(iconKey)),
                    contentAlignment = Alignment.Center,
                ) {
                    StickerVectorIcon(
                        iconKey = iconKey,
                        tint = if (isSelected) previewColors.foreground else colors.printInk,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }

        // แถวเลือกชุดสีคอนทราสต์สูง 8 ชุด
        Text(
            text = "เลือกสี",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = colors.navy,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (option in StickerPalette.options) {
                val isSelected = state.colorKey == option.key
                val swatchShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(width = 64.dp, height = 48.dp)
                        .clip(swatchShape)
                        .background(option.colors.background)
                        .border(
                            width = if (isSelected) 3.5.dp else 1.5.dp,
                            color = option.colors.border,
                            shape = swatchShape,
                        )
                        .guardedPageBarTouch(
                            enabled = !isDrawingLocked,
                            isStylusBlockingFinger = isStylusBlockingFinger,
                            palmThresholdPx = palmThresholdPx,
                            contentDesc = "สี${option.labelThai}",
                            isSelected = isSelected,
                            onClick = { onStateChange(state.copy(colorKey = option.key)) },
                        )
                        .testTag(MonthTags.stickerCreateColor(option.key)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isSelected) "✓" else option.labelThai,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (isSelected) 20.sp else 13.sp,
                        color = option.colors.foreground,
                        maxLines = 1,
                    )
                }
            }
        }

        // ปุ่มบันทึก / ยกเลิก
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val btnShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 54.dp)
                    .clip(btnShape)
                    .background(colors.paperEmpty)
                    .border(1.5.dp, colors.navy, btnShape)
                    .guardedPageBarTouch(
                        enabled = !isDrawingLocked,
                        isStylusBlockingFinger = isStylusBlockingFinger,
                        palmThresholdPx = palmThresholdPx,
                        contentDesc = "ยกเลิก",
                        isSelected = null,
                        onClick = onCancel,
                    )
                    .testTag(MonthTags.STICKER_CREATE_CANCEL_BTN),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "ยกเลิก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = colors.navy,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 54.dp)
                    .clip(btnShape)
                    .background(if (canSave) colors.navy else colors.gridLine)
                    .clickable(enabled = canSave, role = Role.Button, onClick = onSave)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "บันทึกสติ๊กเกอร์"
                        role = Role.Button
                    }
                    .testTag(MonthTags.STICKER_CREATE_SAVE_BTN),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "บันทึก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = colors.paper,
                )
            }
        }
    }
}

@Composable
private fun DaySheetStickerManagePanel(
    cell: MonthCellUiModel.Day,
    sticker: ResolvedSticker,
    isDrawingLocked: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    onToggleRemind: () -> Unit,
    onSkipToday: () -> Unit,
    onStopFromToday: () -> Unit,
    onDeleteCustomDefinition: (() -> Unit)?,
    onBackToPad: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current.density
    val palmThresholdPx = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP * density
    val pair = StickerVisuals.colorsFor(sticker)
    val cardShape = RoundedCornerShape(12.dp)
    val recurrenceLabel = StickerVisuals.recurrenceDisplayLabel(sticker.recurrence)

    Column(
        modifier = modifier
            .clip(cardShape)
            .background(colors.paper)
            .border(width = 2.dp, color = colors.navy, shape = cardShape)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag(MonthTags.STICKER_MANAGE_PANEL),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ส่วนหัว: ไอคอนสติ๊กเกอร์ + ชื่อเต็ม + สถานะวนซ้ำ + ปุ่มกลับแผ่นเขียน
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val badgeShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(badgeShape)
                        .background(pair.background)
                        .border(1.5.dp, pair.border, badgeShape),
                    contentAlignment = Alignment.Center,
                ) {
                    StickerVectorIcon(
                        sticker = sticker,
                        tint = pair.foreground,
                        modifier = Modifier.size(28.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = sticker.labelThai,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        color = colors.navy,
                        maxLines = 1,
                        style = compactTextStyle(),
                    )
                    Text(
                        text = "การวนซ้ำ: $recurrenceLabel",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        color = colors.printInk,
                        maxLines = 1,
                        style = compactTextStyle(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            StickerPanelBackButton(
                enabled = !isDrawingLocked,
                isStylusBlockingFinger = isStylusBlockingFinger,
                palmThresholdPx = palmThresholdPx,
                onClick = onBackToPad,
            )
        }

        // แถวสวิตช์ "เตือนนัดนี้"
        StickerRemindToggleRow(
            checked = sticker.isRemindEnabled,
            enabled = !isDrawingLocked,
            onClick = onToggleRemind,
            testTag = MonthTags.STICKER_MANAGE_REMIND_TOGGLE,
        )

        // ปุ่มลบ: แยกกรณี "เฉพาะวันนี้" (1 ปุ่ม) กับชุดวนซ้ำ (2 ปุ่มชัด)
        if (sticker.recurrence == StickerRecurrence.NONE) {
            val delShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clip(delShape)
                    .background(colors.red)
                    .guardedPageBarTouch(
                        enabled = !isDrawingLocked,
                        isStylusBlockingFinger = isStylusBlockingFinger,
                        palmThresholdPx = palmThresholdPx,
                        contentDesc = "ลบสติ๊กเกอร์นี้",
                        isSelected = null,
                        onClick = onSkipToday,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag(MonthTags.STICKER_DELETE_SINGLE_BTN),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "ลบสติ๊กเกอร์นี้",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    color = colors.paper,
                    maxLines = 1,
                    style = compactTextStyle(),
                )
            }
        } else {
            val skipShape = RoundedCornerShape(10.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 58.dp)
                    .clip(skipShape)
                    .background(colors.selected)
                    .border(2.dp, colors.navy, skipShape)
                    .guardedPageBarTouch(
                        enabled = !isDrawingLocked,
                        isStylusBlockingFinger = isStylusBlockingFinger,
                        palmThresholdPx = palmThresholdPx,
                        contentDesc = "ลบเฉพาะวันนี้",
                        isSelected = null,
                        onClick = onSkipToday,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(MonthTags.STICKER_SKIP_TODAY_BTN),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "ลบเฉพาะวันนี้",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    color = colors.navy,
                    maxLines = 1,
                    style = compactTextStyle(),
                )
                Text(
                    text = "ซ่อนเฉพาะวันที่ ${cell.dayNumberText} ${cell.monthYearText} เดือนอื่นยังแสดงตามปกติ",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = colors.printInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = compactTextStyle(),
                )
            }

            val stopShape = RoundedCornerShape(10.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 58.dp)
                    .clip(stopShape)
                    .background(colors.red)
                    .guardedPageBarTouch(
                        enabled = !isDrawingLocked,
                        isStylusBlockingFinger = isStylusBlockingFinger,
                        palmThresholdPx = palmThresholdPx,
                        contentDesc = "หยุดวนซ้ำตั้งแต่วันนี้ไป",
                        isSelected = null,
                        onClick = onStopFromToday,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(MonthTags.STICKER_STOP_SERIES_BTN),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "หยุดวนซ้ำตั้งแต่วันนี้ไป",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    color = colors.paper,
                    maxLines = 1,
                    style = compactTextStyle(),
                )
                Text(
                    text = "เอาออกตั้งแต่วันนี้ไปจนถึงอนาคต คงประวัติเดือนก่อนหน้าไว้",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = colors.paper,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = compactTextStyle(),
                )
            }
        }

        if (onDeleteCustomDefinition != null) {
            val secShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 50.dp)
                    .clip(secShape)
                    .background(colors.paperEmpty)
                    .border(1.5.dp, colors.navy, secShape)
                    .guardedPageBarTouch(
                        enabled = !isDrawingLocked,
                        isStylusBlockingFinger = isStylusBlockingFinger,
                        palmThresholdPx = palmThresholdPx,
                        contentDesc = "ลบออกจากคลังเลือก",
                        isSelected = null,
                        onClick = onDeleteCustomDefinition,
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag(MonthTags.STICKER_DELETE_CUSTOM_DEF_BTN),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "ลบออกจากคลังเลือก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = colors.navy,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StickerPanelBackButton(
    enabled: Boolean,
    isStylusBlockingFinger: (Long) -> Boolean,
    palmThresholdPx: Float,
    onClick: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 96.dp, minHeight = 48.dp)
            .clip(shape)
            .background(colors.paper)
            .border(1.5.dp, colors.navy, shape)
            .guardedPageBarTouch(
                enabled = enabled,
                isStylusBlockingFinger = isStylusBlockingFinger,
                palmThresholdPx = palmThresholdPx,
                contentDesc = DAY_SHEET_STICKER_BACK_LABEL,
                isSelected = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(MonthTags.STICKER_PANEL_BACK_BTN),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = DAY_SHEET_STICKER_BACK_LABEL,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            color = colors.navy,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
        )
    }
}

@Composable
private fun StickerRemindToggleButton(
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(if (checked) colors.selected else colors.paper)
            .border(
                width = if (checked) 2.dp else 1.5.dp,
                color = if (checked) colors.navy else colors.gridLine,
                shape = shape,
            )
            .clickable(enabled = enabled, role = Role.Switch, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "เตือนนัดนี้"
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StickerBellIcon(
            tint = if (checked) colors.navy else colors.gridLine,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = "เตือนนัดนี้",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.sp,
            lineHeight = 19.sp,
            color = colors.navy,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
        )
    }
}

@Composable
private fun StickerRemindToggleRow(
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
            .clip(shape)
            .background(if (checked) colors.selected else colors.paperEmpty)
            .border(
                width = if (checked) 2.dp else 1.5.dp,
                color = if (checked) colors.navy else colors.gridLine,
                shape = shape,
            )
            .clickable(enabled = enabled, role = Role.Switch, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "เตือนนัดนี้"
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StickerBellIcon(
                tint = if (checked) colors.navy else colors.gridLine,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = "เตือนนัดนี้",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                lineHeight = 23.sp,
                color = colors.navy,
                maxLines = 1,
                style = compactTextStyle(),
            )
        }
        Text(
            text = if (checked) "เปิดอยู่" else "ปิดอยู่",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            color = if (checked) colors.navy else colors.printInk,
            maxLines = 1,
            style = compactTextStyle(),
        )
    }
}

/** คำนวณขนาดแผ่นเขียนที่ใหญ่ที่สุดใน `(maxWidth, maxHeight)` โดยคงสัดส่วน `aspectRatio = cellW / cellH` พอดี */
internal fun fitAspectRatio(maxWidth: Float, maxHeight: Float, aspectRatio: Float): Pair<Float, Float> {
    if (maxWidth <= 0f || maxHeight <= 0f || aspectRatio <= 0f || !aspectRatio.isFinite()) {
        return maxWidth.coerceAtLeast(1f) to maxHeight.coerceAtLeast(1f)
    }
    val byHeightW = maxHeight * aspectRatio
    return if (byHeightW <= maxWidth) {
        byHeightW to maxHeight
    } else {
        maxWidth to (maxWidth / aspectRatio)
    }
}
