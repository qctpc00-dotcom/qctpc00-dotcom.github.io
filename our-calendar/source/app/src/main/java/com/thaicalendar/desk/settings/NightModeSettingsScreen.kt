package com.thaicalendar.desk.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.night.NightModeSettings
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import java.util.Locale

private enum class NightTimeTarget {
    START,
    END,
}

private const val NIGHT_DISABLED_ALPHA = 0.4f
private const val NIGHT_PICKER_HOUR_COLUMNS = 8
private val NIGHT_PICKER_HOURS = (0..23).toList()
private val NIGHT_PICKER_MINUTES = listOf(0, 15, 30, 45)

/**
 * หน้าย่อย การตั้งค่า → โหมดกลางคืน (CAP-8, EXPERIENCE/DESIGN settings-row โหมดกลางคืน):
 * - สวิตช์ "โหมดกลางคืน" (เปิดเป็นค่าเริ่มต้น)
 * - แถว "เริ่ม" (22:00) และ "สิ้นสุด" (06:00) เลือกชั่วโมง 00..23 และนาทีทีละ 15 นาที
 * - ปิดสวิตช์แล้วแถวเวลาจางลงและกดไม่ได้ · แก้ค่าใดๆ บันทึกและมีผลทันที
 */
@Composable
internal fun NightModeSettingsSubScreen(
    settings: NightModeSettings,
    onUpdateSettings: (NightModeSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    var pickerTarget by remember { mutableStateOf<NightTimeTarget?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SettingsTags.NIGHT_MODE_ROOT),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .testTag(SettingsTags.NIGHT_MODE_ROW_ENABLED)
                .clickable(role = Role.Switch) {
                    onUpdateSettings(settings.copy(enabled = !settings.enabled))
                }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "โหมดกลางคืน",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = colors.printInk,
                )
                Text(
                    text = "หรี่แสงจอและแสดงเฉพาะนาฬิกากับวันที่เมื่อไม่ได้แตะจอในช่วงเวลากลางคืน แตะจอ 1 ครั้งเพื่อกลับมาดูปฏิทิน",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 16.sp,
                    color = colors.printInk,
                )
            }
            Switch(
                checked = settings.enabled,
                onCheckedChange = { checked ->
                    onUpdateSettings(settings.copy(enabled = checked))
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.paper,
                    checkedTrackColor = colors.red,
                ),
                modifier = Modifier.testTag(SettingsTags.NIGHT_MODE_SWITCH_ENABLED),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        NightTimeRow(
            title = "เริ่ม",
            description = "เวลาเริ่มเข้าโหมดกลางคืน",
            minuteOfDay = settings.startMinuteOfDay,
            enabled = settings.enabled,
            rowTag = SettingsTags.NIGHT_MODE_ROW_START,
            timeTag = SettingsTags.NIGHT_MODE_TIME_START,
            onClickTime = { pickerTarget = NightTimeTarget.START },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        NightTimeRow(
            title = "สิ้นสุด",
            description = "เวลากลับสู่หน้าปฏิทินตอนเช้า",
            minuteOfDay = settings.endMinuteOfDay,
            enabled = settings.enabled,
            rowTag = SettingsTags.NIGHT_MODE_ROW_END,
            timeTag = SettingsTags.NIGHT_MODE_TIME_END,
            onClickTime = { pickerTarget = NightTimeTarget.END },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        if (settings.enabled && settings.hasEmptyWindow) {
            Text(
                text = "เวลาเริ่มและสิ้นสุดตรงกัน โหมดกลางคืนจะไม่ทำงาน",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = colors.red,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .testTag(SettingsTags.NIGHT_MODE_SAME_TIME_HINT),
            )
        }
    }

    val activeTarget = pickerTarget
    if (activeTarget != null) {
        val initial = when (activeTarget) {
            NightTimeTarget.START -> settings.startMinuteOfDay
            NightTimeTarget.END -> settings.endMinuteOfDay
        }
        NightTimePickerDialog(
            labelPrefix = if (activeTarget == NightTimeTarget.START) "เริ่ม" else "สิ้นสุด",
            initialMinuteOfDay = initial,
            onConfirm = { picked ->
                val next = when (activeTarget) {
                    NightTimeTarget.START -> settings.copy(startMinuteOfDay = picked)
                    NightTimeTarget.END -> settings.copy(endMinuteOfDay = picked)
                }.sanitized()
                onUpdateSettings(next)
                pickerTarget = null
            },
            onDismiss = { pickerTarget = null },
        )
    }
}

@Composable
private fun NightTimeRow(
    title: String,
    description: String,
    minuteOfDay: Int,
    enabled: Boolean,
    rowTag: String,
    timeTag: String,
    onClickTime: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .alpha(if (enabled) 1f else NIGHT_DISABLED_ALPHA)
            .testTag(rowTag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClickTime)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.printInk,
            )
            Text(
                text = description,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 16.sp,
                color = colors.printInk,
            )
        }
        OutlinedButton(
            onClick = onClickTime,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(2.dp, colors.navy),
            modifier = Modifier
                .heightIn(min = 52.dp)
                .testTag(timeTag),
        ) {
            Text(
                text = NightModeSettings.formatNightMinuteOfDay(minuteOfDay),
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.navy,
            )
        }
    }
}

@Composable
private fun NightTimePickerDialog(
    labelPrefix: String,
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    var selected by remember(labelPrefix, initialMinuteOfDay) {
        mutableIntStateOf(NightModeSettings.sanitizeMinute(initialMinuteOfDay))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paper,
        modifier = Modifier.testTag(SettingsTags.NIGHT_TIME_PICKER),
        title = {
            Text(
                text = "$labelPrefix ${NightModeSettings.formatNightMinuteOfDay(selected)}",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = colors.navy,
                modifier = Modifier.testTag(SettingsTags.NIGHT_TIME_PICKER_VALUE),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ชั่วโมง",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.printInk,
                )
                NIGHT_PICKER_HOURS.chunked(NIGHT_PICKER_HOUR_COLUMNS).forEach { rowHours ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowHours.forEach { hour ->
                            NightPickerKey(
                                label = "%02d".format(Locale.US, hour),
                                selected = selected / 60 == hour,
                                testTag = SettingsTags.nightTimeHour(hour),
                                onClick = { selected = hour * 60 + (selected % 60) },
                            )
                        }
                    }
                }
                Text(
                    text = "นาที",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.printInk,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NIGHT_PICKER_MINUTES.forEach { minute ->
                        NightPickerKey(
                            label = "%02d".format(Locale.US, minute),
                            selected = selected % 60 == minute,
                            testTag = SettingsTags.nightTimeMinute(minute),
                            onClick = { selected = (selected / 60) * 60 + minute },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selected) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.red, contentColor = colors.paper),
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .testTag(SettingsTags.NIGHT_TIME_PICKER_OK),
            ) {
                Text(text = "ตกลง", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(2.dp, colors.navy),
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .testTag(SettingsTags.NIGHT_TIME_PICKER_CANCEL),
            ) {
                Text(
                    text = "ยกเลิก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = colors.navy,
                )
            }
        },
    )
}

@Composable
private fun NightPickerKey(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .size(54.dp)
            .background(if (selected) colors.red else colors.paper, shape)
            .border(2.dp, if (selected) colors.red else colors.navy, shape)
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = if (selected) colors.paper else colors.navy,
        )
    }
}
