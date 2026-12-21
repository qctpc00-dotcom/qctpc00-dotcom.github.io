package com.thaicalendar.desk.month

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics

/**
 * แถบแจ้งเตือน (notice-bar) ตาม DESIGN.md และ EXPERIENCE.md (A7, A15):
 * - พื้นเหลืองอ่อน (#FFF1C9) ตัวหนังสือดำ (#14192B) ฟอนต์ ≥ 14dp เสมอ
 * - สูงเท่าแถวชื่อวัน (`weekdayHeight`: 28dp compact / 34dp regular) วางทับแถวชื่อวันใต้แถบหัวเดือน
 *   โดยไม่ดันตารางลงและไม่บังแถวแรกของตาราง
 * - แตะปิดบนหน้าเดือนไม่ได้
 */
@Composable
fun NoticeBar(
    text: String?,
    modifier: Modifier = Modifier,
) {
    if (text == null) return
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    // ปรับขนาดฟอนต์สำหรับข้อความ A15 ที่ยาว (82 ตัวอักษร) ให้อ่านครบ 1 บรรทัดโดยไม่ถูกตัดและไม่ต่ำกว่า 14dp
    val fontSizeDp = when {
        text.length > LONG_NOTICE_THRESHOLD && metrics.sizeClass == CalendarSizeClass.COMPACT -> 14.dp
        text.length > LONG_NOTICE_THRESHOLD -> 16.dp
        else -> metrics.noticeBarTextSize
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(metrics.weekdayHeight)
            .background(colors.selected)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawLine(
                    color = colors.gridLine,
                    start = Offset(0f, size.height - stroke / 2f),
                    end = Offset(size.width, size.height - stroke / 2f),
                    strokeWidth = stroke,
                )
            }
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            }
            .testTag(MonthTags.NOTICE_BAR)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = fontSizeDp.value.sp,
            lineHeight = (fontSizeDp.value * 1.20f).sp,
            color = colors.printInk,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = compactTextStyle(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private const val LONG_NOTICE_THRESHOLD = 45
