package com.thaicalendar.desk.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.StickerVectorIcon
import com.thaicalendar.desk.ui.theme.StickerVisuals
import com.thaicalendar.ink.ResolvedSticker
import java.time.LocalDate

/** จำนวนไอคอนสติ๊กเกอร์สูงสุดที่เรียงแนวนอนบนช่องวันหน้าเดือนก่อนแสดงป้าย `+N` (DESIGN.md) */
const val MAX_VISIBLE_DAY_CELL_STICKER_ICONS: Int = 3

/** Semantics hook สำหรับตรวจข้อความสั้นของชิปบนหน้าเดือนโดยไม่ไปสร้าง `SemanticsProperties.Text` ซ้ำบน `DayCell` */
val StickerChipLabelKey = SemanticsPropertyKey<String>("StickerChipLabel")
var SemanticsPropertyReceiver.stickerChipLabel by StickerChipLabelKey

/** โหมดแสดงผลของชิปสติ๊กเกอร์มุมซ้ายล่างบนช่องวันหน้าเดือน (pure Kotlin สำหรับทดสอบบน JVM) */
sealed interface DayStickerDisplayModel {
    data object Hidden : DayStickerDisplayModel

    data class SingleWithLabel(
        val sticker: ResolvedSticker,
        val shortLabel: String,
    ) : DayStickerDisplayModel

    data class IconStrip(
        val visible: List<ResolvedSticker>,
        val overflowCount: Int,
    ) : DayStickerDisplayModel {
        val overflowLabel: String?
            get() = if (overflowCount > 0) "+$overflowCount" else null
    }
}

/**
 * คำนวณรูปแบบการแสดง `sticker-chip` บนช่องวันหน้าเดือน:
 * - ว่าง -> [DayStickerDisplayModel.Hidden]
 * - 1 ดวง และ `!forceIconOnly` -> [DayStickerDisplayModel.SingleWithLabel] (ไอคอน + คำสั้น)
 * - 1 ดวงแต่ `forceIconOnly == true` (มีป้ายกึ่งกลางล่างในช่อง) หรือ >= 2 ดวง -> [DayStickerDisplayModel.IconStrip]
 *   เรียงตามลำดับชุดมาตรฐาน สูงสุด 3 ไอคอน และถ้าเกิน 3 แสดงป้าย `+N`
 */
fun resolveDayStickerDisplay(
    stickers: List<ResolvedSticker>,
    forceIconOnly: Boolean = false,
): DayStickerDisplayModel {
    if (stickers.isEmpty()) return DayStickerDisplayModel.Hidden
    val ordered = stickers
        .distinctBy { it.stickerTypeId }
        .sortedWith(
            Comparator { a, b ->
                val ta = a.type
                val tb = b.type
                when {
                    ta != null && tb != null -> ta.ordinal.compareTo(tb.ordinal)
                    ta != null && tb == null -> -1
                    ta == null && tb != null -> 1
                    else -> a.stickerTypeId.compareTo(b.stickerTypeId)
                }
            },
        )
    if (ordered.size == 1 && !forceIconOnly) {
        val single = ordered.first()
        return DayStickerDisplayModel.SingleWithLabel(
            sticker = single,
            shortLabel = single.shortLabelThai,
        )
    }
    val visible = ordered.take(MAX_VISIBLE_DAY_CELL_STICKER_ICONS)
    val overflow = (ordered.size - MAX_VISIBLE_DAY_CELL_STICKER_ICONS).coerceAtLeast(0)
    return DayStickerDisplayModel.IconStrip(
        visible = visible,
        overflowCount = overflow,
    )
}

/**
 * แถบชิปสติ๊กเกอร์แบนไม่มีเงาเบลอ วางชิดมุมซ้ายล่าง (`BottomStart`) ของช่องวันหน้าเดือน
 * ไม่ดัก pointer events เพื่อให้การแตะหรือลากทับชิปบนหน้าเดือนเป็นการเขียนตามปกติ
 */
@Composable
internal fun DayStickerSlot(
    date: LocalDate,
    stickers: List<ResolvedSticker>,
    modifier: Modifier = Modifier,
    forceIconOnly: Boolean = false,
) {
    val display = remember(stickers, forceIconOnly) {
        resolveDayStickerDisplay(stickers = stickers, forceIconOnly = forceIconOnly)
    }
    if (display is DayStickerDisplayModel.Hidden) return

    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val density = LocalDensity.current
    val isCompact = metrics.sizeClass == CalendarSizeClass.COMPACT
    val chipHeight = if (isCompact) 18.dp else 20.dp
    val iconSize = 13.dp
    val textSizeSp = with(density) { (if (isCompact) 12.dp else 13.dp).toSp() }
    val lineHeightSp = with(density) { (if (isCompact) 14.dp else 15.dp).toSp() }
    val overflowTextSizeSp = with(density) { (if (isCompact) 11.dp else 12.dp).toSp() }
    val overflowLineHeightSp = with(density) { (if (isCompact) 13.dp else 14.dp).toSp() }
    val chipShape = RoundedCornerShape(5.dp)

    Row(
        modifier = modifier.semantics {
            testTag = MonthTags.dayStickerSlot(date)
        },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (display) {
            DayStickerDisplayModel.Hidden -> Unit
            is DayStickerDisplayModel.SingleWithLabel -> {
                val pair = StickerVisuals.colorsFor(display.sticker)
                Row(
                    modifier = Modifier
                        .height(chipHeight)
                        .clip(chipShape)
                        .background(pair.background)
                        .border(width = 1.5.dp, color = pair.border, shape = chipShape)
                        .padding(horizontal = if (isCompact) 5.dp else 6.dp)
                        .clearAndSetSemantics {
                            testTag = MonthTags.dayStickerChip(date, display.sticker.stickerTypeId)
                            stickerChipLabel = display.shortLabel
                        },
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StickerVectorIcon(
                        sticker = display.sticker,
                        tint = pair.foreground,
                        modifier = Modifier.size(iconSize),
                    )
                    Text(
                        text = display.shortLabel,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = textSizeSp,
                        lineHeight = lineHeightSp,
                        color = pair.foreground,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = compactTextStyle(),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            is DayStickerDisplayModel.IconStrip -> {
                for (sticker in display.visible) {
                    val pair = StickerVisuals.colorsFor(sticker)
                    Box(
                        modifier = Modifier
                            .size(chipHeight)
                            .clip(chipShape)
                            .background(pair.background)
                            .border(width = 1.5.dp, color = pair.border, shape = chipShape)
                            .clearAndSetSemantics {
                                testTag = MonthTags.dayStickerChip(date, sticker.stickerTypeId)
                                stickerChipLabel = ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        StickerVectorIcon(
                            sticker = sticker,
                            tint = pair.foreground,
                            modifier = Modifier.size(iconSize),
                        )
                    }
                }
                val overflowText = display.overflowLabel
                if (overflowText != null) {
                    Box(
                        modifier = Modifier
                            .height(chipHeight)
                            .clip(chipShape)
                            .background(colors.navy)
                            .padding(horizontal = 4.dp)
                            .clearAndSetSemantics {
                                testTag = MonthTags.dayStickerOverflow(date)
                                stickerChipLabel = overflowText
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = overflowText,
                            fontFamily = CalendarFonts.Kanit,
                            fontWeight = FontWeight.Bold,
                            fontSize = overflowTextSizeSp,
                            lineHeight = overflowLineHeightSp,
                            color = colors.paper,
                            maxLines = 1,
                            softWrap = false,
                            style = compactTextStyle(),
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
    }
}
