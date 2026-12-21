package com.thaicalendar.desk.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.DayNumberDisplayMode
import com.thaicalendar.desk.ui.theme.DayNumberDisplaySettings
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.resolveDayNumberRenderSpec

/**
 * หน้าย่อย การตั้งค่า → ตัวเลขวันที่และเส้นหมึก (Story 24):
 * - การ์ดตัวอย่างสด 2 ช่อง (ช่องว่าง + ช่องที่มีลายมือ 3 สีทับ)
 * - ส่วนที่ 1: รูปแบบตัวเลขวันที่ (Radio list ครบ 6 ตัวเลือก)
 * - ส่วนที่ 2: สวิตช์ "ขอบขาวรอบเส้นหมึก" (Halo)
 */
@Composable
internal fun DayNumberDisplaySettingsSubScreen(
    settings: DayNumberDisplaySettings,
    onUpdateSettings: (DayNumberDisplaySettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SettingsTags.DAY_NUMBER_DISPLAY_SCREEN),
    ) {
        // การ์ดตัวอย่างสดด้านบน
        Text(
            text = "ตัวอย่างบนหน้าเดือน",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = colors.navy,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DayNumberPreviewCard(
                dayNumber = "14",
                lunarLabel = "ขึ้น 5 ค่ำ",
                caption = "ช่องว่าง",
                hasInk = false,
                settings = settings,
                testTag = SettingsTags.DAY_NUMBER_DISPLAY_PREVIEW_EMPTY,
                modifier = Modifier.weight(1f),
            )
            DayNumberPreviewCard(
                dayNumber = "15",
                lunarLabel = "วันพระ",
                caption = "ช่องมีลายมือ",
                hasInk = true,
                settings = settings,
                testTag = SettingsTags.DAY_NUMBER_DISPLAY_PREVIEW_INK,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(Modifier.height(24.dp))
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
        Spacer(Modifier.height(16.dp))

        // ส่วนที่ 1: รูปแบบตัวเลขวันที่
        Text(
            text = "รูปแบบตัวเลขวันที่",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = colors.navy,
        )
        Spacer(Modifier.height(4.dp))
        Column(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            DayNumberDisplayMode.entries.forEach { mode ->
                val selected = settings.mode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .testTag(SettingsTags.dayNumberDisplayMode(mode.storageKey))
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onUpdateSettings(settings.copy(mode = mode)) },
                        )
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = colors.red,
                            unselectedColor = colors.navy,
                        ),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.label,
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = colors.printInk,
                        )
                        Text(
                            text = mode.description,
                            fontFamily = CalendarFonts.Sarabun,
                            fontSize = 15.sp,
                            color = colors.printInk.copy(alpha = 0.78f),
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
            }
        }

        Spacer(Modifier.height(20.dp))

        // ส่วนที่ 2: เส้นหมึก (ขอบขาวรอบเส้นหมึก / Halo)
        Text(
            text = "เส้นหมึก",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = colors.navy,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .testTag(SettingsTags.ROW_INK_HALO)
                .clickable(role = Role.Switch) {
                    onUpdateSettings(settings.copy(inkHaloEnabled = !settings.inkHaloEnabled))
                }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "ขอบขาวรอบเส้นหมึก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = colors.printInk,
                )
                Text(
                    text = "ช่วยให้เขียนปากกาสีทับตัวเลขแล้วแยกออกง่ายขึ้น (อาจกินแรงเครื่องมากขึ้นเล็กน้อยบนแท็บเล็ตรุ่นเก่า)",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 15.sp,
                    color = colors.printInk.copy(alpha = 0.78f),
                )
            }
            Switch(
                checked = settings.inkHaloEnabled,
                onCheckedChange = { checked ->
                    onUpdateSettings(settings.copy(inkHaloEnabled = checked))
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.paper,
                    checkedTrackColor = colors.red,
                ),
                modifier = Modifier.testTag(SettingsTags.SWITCH_INK_HALO),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
    }
}

@Composable
private fun DayNumberPreviewCard(
    dayNumber: String,
    lunarLabel: String,
    caption: String,
    hasInk: Boolean,
    settings: DayNumberDisplaySettings,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    val spec = resolveDayNumberRenderSpec(settings.mode, hasInk = hasInk)
    val baseColor = if (hasInk) colors.red else colors.navy
    val numberColor = baseColor.copy(alpha = baseColor.alpha * spec.alpha)
    val cardShape = RoundedCornerShape(10.dp)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(cardShape)
                .background(colors.paper)
                .border(1.5.dp, colors.gridLine, cardShape)
                .testTag(testTag),
        ) {
            if (!spec.isHidden && spec.isTopLeftSmall) {
                Text(
                    text = dayNumber,
                    fontFamily = CalendarFonts.Kanit,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 22.sp,
                    color = numberColor,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 10.dp, top = 6.dp),
                )
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!spec.isHidden && !spec.isTopLeftSmall) {
                        Text(
                            text = dayNumber,
                            fontFamily = CalendarFonts.Kanit,
                            fontWeight = FontWeight.Bold,
                            fontSize = 44.sp,
                            lineHeight = 46.sp,
                            color = numberColor,
                        )
                    }
                }
                Text(
                    text = lunarLabel,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (hasInk) colors.red else colors.printInk,
                )
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .padding(horizontal = 8.dp),
                ) {
                    drawLine(
                        color = colors.stripLine,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f),
                    )
                }
            }

            // ชั้นลายมือตัวอย่าง 3 สีทับตัวเลข (น้ำเงิน / แดง / ดำ)
            if (hasInk) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val strokeW = 3.2.dp.toPx()
                    val haloW = strokeW + 4.dp.toPx()

                    val bluePath = Path().apply {
                        moveTo(w * 0.16f, h * 0.30f)
                        cubicTo(w * 0.36f, h * 0.14f, w * 0.62f, h * 0.56f, w * 0.84f, h * 0.28f)
                    }
                    val redPath = Path().apply {
                        moveTo(w * 0.18f, h * 0.68f)
                        cubicTo(w * 0.42f, h * 0.42f, w * 0.60f, h * 0.78f, w * 0.82f, h * 0.58f)
                    }
                    val blackPath = Path().apply {
                        moveTo(w * 0.24f, h * 0.46f)
                        cubicTo(w * 0.44f, h * 0.24f, w * 0.58f, h * 0.32f, w * 0.74f, h * 0.78f)
                    }

                    val strokes = listOf(
                        bluePath to Color(0xFF1C4E9E),
                        redPath to Color(0xFFC8322B),
                        blackPath to Color(0xFF222222),
                    )
                    if (settings.inkHaloEnabled) {
                        strokes.forEach { (p, _) ->
                            drawPath(
                                path = p,
                                color = colors.paper,
                                style = Stroke(width = haloW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                        }
                    }
                    strokes.forEach { (p, c) ->
                        drawPath(
                            path = p,
                            color = c,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = caption,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = colors.printInk,
        )
    }
}
