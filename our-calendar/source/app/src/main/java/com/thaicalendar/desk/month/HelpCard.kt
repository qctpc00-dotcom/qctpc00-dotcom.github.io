package com.thaicalendar.desk.month

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.EraserToolIcon
import com.thaicalendar.desk.ui.theme.HelpMonthPickerIcon
import com.thaicalendar.desk.ui.theme.HelpSettingsHoldIcon
import com.thaicalendar.desk.ui.theme.HelpWriteCellIcon
import com.thaicalendar.desk.ui.theme.HelpZoomDayIcon
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.RedoToolIcon
import com.thaicalendar.desk.ui.theme.UndoToolIcon
import kotlinx.coroutines.delay

/**
 * รายการหนึ่งบรรทัดในการ์ดวิธีใช้ — ข้อความตรงตามตาราง Voice and Tone ใน EXPERIENCE.md
 */
internal data class HelpCardLine(
    val title: String,
    val detail: String,
    val iconKind: HelpCardIconKind,
)

internal enum class HelpCardIconKind {
    WRITE_CELL,
    TOOLS_TRIO,
    ZOOM_DAY,
    MONTH_PICKER,
    SETTINGS_HOLD,
}

internal const val HELP_CARD_TITLE = "วิธีใช้"
internal const val HELP_CARD_FOOTER = "แตะที่ไหนก็ได้เพื่อปิด"

internal val HELP_CARD_LINES: List<HelpCardLine> = listOf(
    HelpCardLine(
        title = "แตะช่องวันที่",
        detail = "เปิดโน้ตของวันนั้น พิมพ์หรือกด \"พูด\" ได้",
        iconKind = HelpCardIconKind.WRITE_CELL,
    ),
    HelpCardLine(
        title = "ปัดซ้าย-ขวาบนตาราง",
        detail = "เปลี่ยนไปเดือนก่อนหน้า หรือเดือนถัดไป",
        iconKind = HelpCardIconKind.TOOLS_TRIO,
    ),
    HelpCardLine(
        title = "ปุ่ม ☰",
        detail = "วันสำคัญ ค้นหาโน้ต สำรองโน้ต ตั้งค่า",
        iconKind = HelpCardIconKind.ZOOM_DAY,
    ),
    HelpCardLine(
        title = "แตะชื่อเดือน",
        detail = "เลือกเดือนหรือปีที่อยากดู",
        iconKind = HelpCardIconKind.MONTH_PICKER,
    ),
    HelpCardLine(
        title = "แตะค้างชื่อเดือน 3 วินาที",
        detail = "เข้าการตั้งค่า (ต้องใส่ PIN)",
        iconKind = HelpCardIconKind.SETTINGS_HOLD,
    ),
)

/**
 * การ์ด "วิธีใช้" หน้าเดียว 5 บรรทัด (DESIGN.md: `help-card`, EXPERIENCE.md: A17):
 * - พื้นขาวทึบเต็มพื้นที่ใต้แถบหัวเดือน ไม่มีพื้นโปร่งแสง ไม่มีเงา
 * - กรอบแดง 5dp มุม 14dp กว้าง 600dp (compact) / 680dp (regular) กึ่งกลางพื้นที่
 * - แตะที่ไหนก็ได้แล้วปล่อยนิ้ว = ปิด โดยกินการแตะทั้งหมดไม่ให้หลุดไปข้างใต้
 * - ไม่แตะ 2 นาที ([MonthViewModel.AUTO_RETURN_TIMEOUT_MS]) ปิดเองผ่าน [onAutoDismiss]
 */
@Composable
fun HelpCard(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onAutoDismiss: () -> Unit = onDismiss,
    autoDismissTimeoutMs: Long = MonthViewModel.AUTO_RETURN_TIMEOUT_MS,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnAutoDismiss by rememberUpdatedState(onAutoDismiss)
    val cardShape = RoundedCornerShape(metrics.frameCorner)
    val isRegular = metrics.sizeClass == CalendarSizeClass.REGULAR

    LaunchedEffect(autoDismissTimeoutMs) {
        delay(autoDismissTimeoutMs)
        currentOnAutoDismiss()
    }

    Box(
        modifier = modifier
            .background(colors.paper)
            .consumeAllAndDismissOnUp { currentOnDismiss() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(metrics.helpCardWidth)
                .clip(cardShape)
                .background(colors.paper)
                .border(
                    width = metrics.frameStroke,
                    color = colors.red,
                    shape = cardShape,
                )
                .semantics {
                    paneTitle = HELP_CARD_TITLE
                    isTraversalGroup = true
                }
                .testTag(MonthTags.HELP_CARD)
                .padding(
                    start = 28.dp,
                    end = 28.dp,
                    top = if (isRegular) 18.dp else 16.dp,
                    bottom = if (isRegular) 16.dp else 14.dp,
                ),
        ) {
            Text(
                text = HELP_CARD_TITLE,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.ExtraBold,
                fontSize = metrics.helpTitleSize.value.sp,
                lineHeight = (metrics.helpTitleSize.value * 1.2f).sp,
                color = colors.navy,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier
                    .padding(bottom = if (isRegular) 8.dp else 6.dp)
                    .semantics { heading() },
            )

            HELP_CARD_LINES.forEach { line ->
                HorizontalDivider(
                    thickness = 1.dp,
                    color = colors.stripLine,
                )
                HelpCardRow(line = line)
            }

            Text(
                text = HELP_CARD_FOOTER,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = metrics.helpFooterSize.value.sp,
                lineHeight = (metrics.helpFooterSize.value * 1.25f).sp,
                color = colors.red,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = compactTextStyle(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isRegular) 8.dp else 6.dp)
                    .semantics {
                        onClick(label = "ปิดวิธีใช้") {
                            currentOnDismiss()
                            true
                        }
                    },
            )
        }
    }
}

@Composable
private fun HelpCardRow(line: HelpCardLine) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.helpCardRowHeight)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(metrics.helpIconSize)
                .clearAndSetSemantics { hideFromAccessibility() },
            contentAlignment = Alignment.Center,
        ) {
            when (line.iconKind) {
                HelpCardIconKind.WRITE_CELL -> HelpVectorIllustration(HelpWriteCellIcon)
                HelpCardIconKind.TOOLS_TRIO -> HelpToolsTrioIllustration()
                HelpCardIconKind.ZOOM_DAY -> HelpVectorIllustration(HelpZoomDayIcon)
                HelpCardIconKind.MONTH_PICKER -> HelpVectorIllustration(HelpMonthPickerIcon)
                HelpCardIconKind.SETTINGS_HOLD -> HelpVectorIllustration(HelpSettingsHoldIcon)
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = line.title,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.ExtraBold,
                fontSize = metrics.helpLineSize.value.sp,
                lineHeight = (metrics.helpLineSize.value * 1.25f).sp,
                color = colors.printInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = compactTextStyle(),
            )
            Text(
                text = line.detail,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Medium,
                fontSize = metrics.helpDetailSize.value.sp,
                lineHeight = (metrics.helpDetailSize.value * 1.25f).sp,
                color = colors.printInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = compactTextStyle(),
            )
        }
    }
}

@Composable
private fun HelpVectorIllustration(imageVector: ImageVector) {
    val metrics = LocalCalendarMetrics.current
    Image(
        imageVector = imageVector,
        contentDescription = null,
        modifier = Modifier.size(metrics.helpIconSize),
    )
}

@Composable
private fun HelpToolsTrioIllustration() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EraserToolIcon(modifier = Modifier.size(21.dp))
            UndoToolIcon(modifier = Modifier.size(21.dp))
        }
        RedoToolIcon(modifier = Modifier.size(21.dp))
    }
}

/**
 * กินการแตะ/ลาก/แตะค้างทุกจุดในพื้นที่นี้จนยกทุกนิ้ว แล้วจึงเรียก [onDismiss]
 * เพื่อไม่ให้การแตะครั้งที่ปิดการ์ดหลุดไปสร้างจุดหมึก กดปุ่มเครื่องมือ พลิกเดือน หรือเริ่มนับแตะค้างเข้าการตั้งค่า
 */
internal fun Modifier.consumeAllAndDismissOnUp(
    onDismiss: () -> Unit,
): Modifier = composed {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            down.consume()
            var sawRelease = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                if (event.type == PointerEventType.Release) {
                    sawRelease = true
                }
                if (event.changes.none { it.pressed }) {
                    if (sawRelease) {
                        currentOnDismiss()
                    }
                    break
                }
            }
        }
    }
}
