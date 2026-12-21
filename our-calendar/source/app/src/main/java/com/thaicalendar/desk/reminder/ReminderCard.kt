package com.thaicalendar.desk.reminder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.month.consumeAllAndDismissOnUp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.CalendarTheme
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LotusMark
import com.thaicalendar.desk.ui.theme.StickerVectorIcon
import com.thaicalendar.desk.ui.theme.StickerVisuals
import com.thaicalendar.ink.StickerType

/** testTag ของ reminder-card (ใช้ทั้ง Compose UI test และ Maestro ผ่าน `testTagsAsResourceId`) */
object ReminderTags {
    const val REMINDER_CARD_OVERLAY = "reminder_card_overlay"
    const val REMINDER_CARD = "reminder_card"
    const val REMINDER_CARD_MESSAGE = "reminder_card_message"
    const val REMINDER_CARD_DATE = "reminder_card_date"
    const val REMINDER_CARD_LOTUS = "reminder_card_lotus"
    const val REMINDER_CARD_STICKER_ICON = "reminder_card_sticker_icon"
    const val REMINDER_CARD_STICKER_CHIPS = "reminder_card_sticker_chips"
    const val REMINDER_CARD_STICKER_BANNER = "reminder_card_sticker_banner"
}

const val REMINDER_CARD_FOOTER = "แตะที่ไหนก็ได้เพื่อปิด"

/**
 * reminder-card (DESIGN.md `reminder-card`, EXPERIENCE.md component reminder-card):
 * - ชั้นบนสุดของแอป ทับหน้าเดือน/day-sheet/การ์ดวิธีใช้ · พื้นขาวทึบใต้แถบหัวเดือน (แถบหัวยังเห็น) ทั้งความกว้างจอ
 * - การ์ดกรอบแดง 5dp มุม `frame` กว้าง `help-card-width`: ดอกบัว 64dp (วันพระ) · ข้อความตัวใหญ่สีแดงขนาด month-title ·
 *   วันที่เต็มสีหมึกพิมพ์ · "แตะที่ไหนก็ได้เพื่อปิด" กรมท่า 16dp หนา 700 · ไม่มีปุ่มข้างใน
 * - แตะที่ใดก็ได้ (รวมแถบหัว) = [onDismiss] หลังยกนิ้ว แตะถูกกินทั้งหมด (ไม่เกิดหมึก ไม่กดปุ่ม) · ปุ่ม Back ปิดได้
 * - TalkBack อ่านข้อความเมื่อการ์ดขึ้น (live region)
 * การปิดเอง 5 นาทีหลังเสียงจบอยู่ที่ [ReminderBus.markSoundFinished]
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderCardOverlay(
    reminder: ActiveReminder,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    fullScreenHeightDp: Dp? = null,
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // ประกาศหลังทุก BackHandler ของหน้าอื่น → ชนะเสมอระหว่างการ์ดแสดง
    BackHandler { currentOnDismiss() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag(ReminderTags.REMINDER_CARD_OVERLAY)
            .consumeAllAndDismissOnUp { currentOnDismiss() },
    ) {
        val sizeClass = CalendarSizeClass.fromFullHeightDp(fullScreenHeightDp ?: maxHeight)
        CalendarTheme(sizeClass = sizeClass, themeStyle = themeStyle, lockFontScale = true) {
            val metrics = LocalCalendarMetrics.current
            val colors = LocalCalendarColors.current
            val isRegular = metrics.sizeClass == CalendarSizeClass.REGULAR
            val cardShape = RoundedCornerShape(metrics.frameCorner)
            val dateText = ReminderService.fullThaiDate(reminder.targetDate)

            Column(modifier = Modifier.fillMaxSize().displayCutoutPadding()) {
                // แถบหัวเดือนยังเห็น (ไม่มีพื้น) แต่แตะแล้วปิดการ์ดเหมือนจุดอื่น
                Spacer(modifier = Modifier.fillMaxWidth().height(metrics.headerHeight))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(colors.paper),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .width(metrics.helpCardWidth)
                            .clip(cardShape)
                            .background(colors.paper)
                            .border(width = metrics.frameStroke, color = colors.red, shape = cardShape)
                            .semantics(mergeDescendants = true) {
                                paneTitle = reminder.message
                                liveRegion = LiveRegionMode.Assertive
                                onClick(label = "ปิดการเตือน") {
                                    currentOnDismiss()
                                    true
                                }
                            }
                            .testTag(ReminderTags.REMINDER_CARD)
                            .padding(horizontal = 28.dp, vertical = if (isRegular) 24.dp else 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isRegular) 12.dp else 8.dp),
                    ) {
                        if (reminder.isWanPhra) {
                            LotusMark(
                                modifier = Modifier
                                    .height(LOTUS_SIZE)
                                    // testTag ต้องอยู่ในบล็อก clearAndSetSemantics (modifier หลังจากนั้นถูกล้าง)
                                    .clearAndSetSemantics {
                                        testTag = ReminderTags.REMINDER_CARD_LOTUS
                                        hideFromAccessibility()
                                    },
                            )
                        } else if (reminder.stickerBanner == null && reminder.stickerItems.isNotEmpty()) {
                            ReminderTopStickerIcon(item = reminder.stickerItems.first())
                        }
                        Text(
                            text = reminder.message,
                            fontFamily = CalendarFonts.Kanit,
                            fontWeight = FontWeight.Bold,
                            fontSize = metrics.monthTitleSize.value.sp,
                            lineHeight = (metrics.monthTitleSize.value * 1.2f).sp,
                            color = colors.red,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(ReminderTags.REMINDER_CARD_MESSAGE),
                        )
                        val banner = reminder.stickerBanner
                        if (banner != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.selected)
                                    .border(width = 2.dp, color = colors.red, shape = RoundedCornerShape(10.dp))
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .testTag(ReminderTags.REMINDER_CARD_STICKER_BANNER),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = banner,
                                    fontFamily = CalendarFonts.Sarabun,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    lineHeight = 26.sp,
                                    color = colors.navy,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else if (reminder.stickerItems.size >= 2) {
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(ReminderTags.REMINDER_CARD_STICKER_CHIPS),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                reminder.stickerItems.forEach { item ->
                                    ReminderStickerChip(item = item)
                                }
                            }
                        }
                        Text(
                            text = dateText,
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (isRegular) 26.sp else 22.sp,
                            lineHeight = if (isRegular) 32.sp else 28.sp,
                            color = colors.printInk,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(ReminderTags.REMINDER_CARD_DATE),
                        )
                        Text(
                            text = REMINDER_CARD_FOOTER,
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                            color = colors.navy,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

private val LOTUS_SIZE = 64.dp

@Composable
private fun ReminderTopStickerIcon(item: ReminderStickerItem) {
    val builtIn = StickerType.fromId(item.stickerTypeId)
    val pair = if (builtIn != null) StickerVisuals.colorsFor(builtIn) else StickerVisuals.colorsForColorKey(item.colorKey ?: "slate")
    val iconModifier = Modifier
        .size(LOTUS_SIZE)
        .clearAndSetSemantics {
            testTag = ReminderTags.REMINDER_CARD_STICKER_ICON
            hideFromAccessibility()
        }
    if (builtIn != null) {
        StickerVectorIcon(type = builtIn, tint = pair.foreground, modifier = iconModifier)
    } else {
        StickerVectorIcon(iconKey = item.iconKey ?: "star", tint = pair.foreground, modifier = iconModifier)
    }
}

@Composable
private fun ReminderStickerChip(item: ReminderStickerItem) {
    val builtIn = StickerType.fromId(item.stickerTypeId)
    val pair = if (builtIn != null) StickerVisuals.colorsFor(builtIn) else StickerVisuals.colorsForColorKey(item.colorKey ?: "slate")
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(pair.background)
            .border(width = 1.5.dp, color = pair.border, shape = shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (builtIn != null) {
            StickerVectorIcon(type = builtIn, tint = pair.foreground, modifier = Modifier.size(20.dp))
        } else {
            StickerVectorIcon(iconKey = item.iconKey ?: "star", tint = pair.foreground, modifier = Modifier.size(20.dp))
        }
        Text(
            text = item.labelThai,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            color = pair.foreground,
        )
    }
}
