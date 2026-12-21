package com.thaicalendar.desk.ui.theme

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.thaicalendar.desk.edition.EditionThemes
import com.thaicalendar.desk.month.ModernCalendarTheme
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthUiState
import com.thaicalendar.desk.month.WeekdayHeaderUiModel

/**
 * ทุกอย่างที่ต่างกันระหว่างธีมหน้าเดือน: สี ขนาด เรขาคณิตแถบจด/เลขวันที่ และ composable ของช่องวัน หัวเดือน แถวชื่อวัน
 *
 * `main` มีแค่ [ModernCalendarTheme]; ธีมอื่นมาจาก `edition/EditionThemes.kt` ของรุ่นที่ build อยู่
 * (`public` ว่าง, `home` มีธีมเพิ่ม) — โค้ดใน `main` ห้ามแยกกรณีด้วยชื่อธีมอื่นนอกจาก [CalendarThemeStyle.MODERN]
 *
 * หมายเหตุ: abstract composable ห้ามมีค่าเริ่มต้นของพารามิเตอร์ ผู้เรียกต้องส่งครบ
 */
interface CalendarThemeVariant {
    val style: CalendarThemeStyle

    /** คำอธิบายสั้นใต้ชื่อธีมในกล่องเลือกธีมของการตั้งค่า */
    val settingsDescription: String

    val palette: CalendarColorPalette

    fun metrics(sizeClass: CalendarSizeClass): CalendarMetrics

    /** ระยะจากขอบบนช่องวันถึงขอบบนแถบจด (dp) — แหล่งความจริงของ `writingStripTopRatio` */
    fun writingStripTopDp(metrics: CalendarMetrics, rowCount: Int, hasInfoLine: Boolean): Float

    /** ระยะเว้นบนก่อนเลขวันที่ (dp) — ใช้คำนวณ `dayNumberHitRect` */
    fun dayNumberTopPadDp(rowCount: Int): Float

    /** ความสูงแถวเลขวันที่เทียบขนาดตัวเลข */
    val dayNumberLineHeightRatio: Float

    /** ช่องวันนี้มีบรรทัดข้อมูลวัน (ข้างขึ้น-แรม/ชื่อวันหยุด) ใต้เลขหรือไม่ — ให้ day-sheet คำนวณแถบจดตรงกับหน้าเดือน */
    fun hasCellInfoLine(cell: MonthCellUiModel.Day): Boolean

    /** กรอบ/ขอบของแผ่นหน้าเดือน (ต่อท้าย `fillMaxSize()` และ modifier TalkBack) */
    fun monthContainerModifier(metrics: CalendarMetrics, colors: CalendarColorPalette): Modifier

    /** ฟอนต์เลขวันที่ใหญ่ใน day-sheet */
    val daySheetNumberFont: FontFamily
    val daySheetNumberWeight: FontWeight
    val daySheetNumberLineRatio: Float

    /** ฟอนต์วันจีนเต็มใน day-sheet */
    val daySheetChineseFont: FontFamily
    val daySheetChineseWeight: FontWeight

    @Composable
    fun EmptyDayCell(
        cell: MonthCellUiModel.Empty,
        drawRightBorder: Boolean,
        drawBottomBorder: Boolean,
        modifier: Modifier,
    )

    @Composable
    fun DayCell(
        cell: MonthCellUiModel.Day,
        rowCount: Int,
        drawRightBorder: Boolean,
        drawBottomBorder: Boolean,
        modifier: Modifier,
        isGhost: Boolean,
        multiPageBadgeText: String?,
    )

    @Composable
    fun WeekdayRow(
        weekdays: List<WeekdayHeaderUiModel>,
        modifier: Modifier,
    )

    @Composable
    fun RowScope.MonthHeaderContent(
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
    )
}

/** ทะเบียนธีมของรุ่นที่ build อยู่: [ModernCalendarTheme] ก่อนเสมอ ตามด้วย `EditionThemes.variants` */
object CalendarThemes {
    val all: List<CalendarThemeVariant>
        get() = listOf<CalendarThemeVariant>(ModernCalendarTheme) + EditionThemes.variants

    /** ธีมที่รุ่นนี้ไม่มี → [ModernCalendarTheme] */
    fun variantFor(style: CalendarThemeStyle): CalendarThemeVariant =
        if (style == CalendarThemeStyle.MODERN) {
            ModernCalendarTheme
        } else {
            EditionThemes.variants.firstOrNull { it.style == style } ?: ModernCalendarTheme
        }
}
