package com.thaicalendar.desk.month

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeVariant
import java.time.DayOfWeek

/**
 * แถวชื่อวัน (weekday-row) 7 คอลัมน์ เริ่มวันอาทิตย์:
 * - ธีมใหม่ (DESIGN.md): พื้นขาว ชื่อวันไทยเต็ม (Kanit 600) + อักษรจีน (Noto Sans TC 500) + แถบสีหนา 8dp ใต้ชื่อ
 *   อาทิตย์แดง เสาร์ฟ้า (`#2B53C4`) วันอื่นกรมท่า (`#172E7A`) ไม่มีชื่อวันภาษาอังกฤษ
 * - ธีมอื่นของรุ่น: วาดโดย `CalendarThemeVariant.WeekdayRow`
 */
@Composable
fun WeekdayRow(
    weekdays: List<WeekdayHeaderUiModel>,
    modifier: Modifier = Modifier,
) {
    LocalCalendarThemeVariant.current.WeekdayRow(weekdays = weekdays, modifier = modifier)
}

@Composable
internal fun ModernWeekdayRow(
    weekdays: List<WeekdayHeaderUiModel>,
    modifier: Modifier = Modifier,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(metrics.weekdayHeight)
            .background(colors.paper)
            .testTag(MonthTags.WEEKDAY_ROW),
        horizontalArrangement = Arrangement.spacedBy(metrics.cellGap),
    ) {
        for (item in weekdays) {
            val colColor = when (item.dayOfWeek) {
                DayOfWeek.SUNDAY -> colors.red
                DayOfWeek.SATURDAY -> colors.saturday
                else -> colors.navy
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = ThaiText.thaiWeekdayFull(item.dayOfWeek),
                        fontFamily = CalendarFonts.Kanit,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = metrics.weekdayThaiSize.value.sp,
                        lineHeight = (metrics.weekdayThaiSize.value * 1.15f).sp,
                        color = colColor,
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                    )
                    if (item.chineseChar != null) {
                        Text(
                            text = item.chineseChar,
                            fontFamily = CalendarFonts.NotoSansTc,
                            fontWeight = FontWeight.Medium,
                            fontSize = metrics.weekdayChineseSize.value.sp,
                            lineHeight = metrics.weekdayChineseSize.value.sp,
                            color = colColor,
                            maxLines = 1,
                            softWrap = false,
                            style = compactTextStyle(),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(metrics.weekdayBarHeight)
                        .background(colColor),
                )
            }
        }
    }
}
