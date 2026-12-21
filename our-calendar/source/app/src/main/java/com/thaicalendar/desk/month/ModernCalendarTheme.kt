package com.thaicalendar.desk.month

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thaicalendar.desk.ui.theme.CalendarColorPalette
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.CalendarThemeVariant

/**
 * ธีมใหม่ (แนว ค รอบ 4, DESIGN.md) — ค่าเริ่มต้นและมีในทุกรุ่น
 */
object ModernCalendarTheme : CalendarThemeVariant {
    override val style: CalendarThemeStyle = CalendarThemeStyle.MODERN

    override val settingsDescription: String = "การ์ดมุมมน เลขใหญ่กลางช่อง ไม่มีภาษาอังกฤษ"

    override val palette: CalendarColorPalette = CalendarColorPalette.Modern

    override fun metrics(sizeClass: CalendarSizeClass): CalendarMetrics = CalendarMetrics.modernFor(sizeClass)

    override fun writingStripTopDp(metrics: CalendarMetrics, rowCount: Int, hasInfoLine: Boolean): Float {
        val topPadDp = dayNumberTopPadDp(rowCount)
        val numberHeightDp = metrics.dayNumberSize(rowCount).value * MODERN_DAY_NUMBER_LINE_HEIGHT_RATIO
        val infoHeightDp = if (hasInfoLine) {
            val infoFontDp = maxOf(
                metrics.lunarSize.value,
                metrics.holidayLabelSize.value,
                metrics.phraPillTextSize.value,
            )
            infoFontDp * MODERN_INFO_LINE_HEIGHT_RATIO + 2f
        } else {
            0f
        }
        return topPadDp + numberHeightDp + infoHeightDp
    }

    override fun dayNumberTopPadDp(rowCount: Int): Float = if (rowCount >= 6) 2f else 3f

    override val dayNumberLineHeightRatio: Float = MODERN_DAY_NUMBER_LINE_HEIGHT_RATIO

    override fun hasCellInfoLine(cell: MonthCellUiModel.Day): Boolean {
        val infoLine = resolveModernCellInfoLine(cell)
        return infoLine.showPhraPill || infoLine.text != null
    }

    override fun monthContainerModifier(metrics: CalendarMetrics, colors: CalendarColorPalette): Modifier =
        // DESIGN.md: ไม่มีกรอบนอก ขอบซ้าย 8dp ขวา 6dp บน 4dp ล่าง 6dp
        Modifier
            .background(colors.paper)
            .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 6.dp)

    override val daySheetNumberFont: FontFamily get() = CalendarFonts.Kanit
    override val daySheetNumberWeight: FontWeight = FontWeight.Bold
    override val daySheetNumberLineRatio: Float = 0.90f
    override val daySheetChineseFont: FontFamily get() = CalendarFonts.NotoSansTc
    override val daySheetChineseWeight: FontWeight = FontWeight.Medium

    @Composable
    override fun EmptyDayCell(
        cell: MonthCellUiModel.Empty,
        drawRightBorder: Boolean,
        drawBottomBorder: Boolean,
        modifier: Modifier,
    ) {
        ModernEmptyDayCell(cell = cell, modifier = modifier)
    }

    @Composable
    override fun DayCell(
        cell: MonthCellUiModel.Day,
        rowCount: Int,
        drawRightBorder: Boolean,
        drawBottomBorder: Boolean,
        modifier: Modifier,
        isGhost: Boolean,
        multiPageBadgeText: String?,
    ) {
        ModernDayCell(
            cell = cell,
            rowCount = rowCount,
            modifier = modifier,
            isGhost = isGhost,
            multiPageBadgeText = multiPageBadgeText,
        )
    }

    @Composable
    override fun WeekdayRow(weekdays: List<WeekdayHeaderUiModel>, modifier: Modifier) {
        ModernWeekdayRow(weekdays = weekdays, modifier = modifier)
    }

    @Composable
    override fun RowScope.MonthHeaderContent(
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
        ModernMonthHeaderContent(
            state = state,
            titleInteractionModifier = titleInteractionModifier,
            onPreviousMonth = onPreviousMonth,
            onNextMonth = onNextMonth,
            onReturnToday = onReturnToday,
            onUserInteraction = onUserInteraction,
            onOpenHelp = onOpenHelp,
            showHelpButton = showHelpButton,
            isDrawingLocked = isDrawingLocked,
            isStylusBlockingFinger = isStylusBlockingFinger,
        )
    }
}
