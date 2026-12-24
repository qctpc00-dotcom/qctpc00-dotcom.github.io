package com.thaicalendar.desk.settings

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.reminder.ReadinessFix
import com.thaicalendar.desk.reminder.ReadinessIssue
import com.thaicalendar.desk.reminder.ReminderDeviceControls
import com.thaicalendar.desk.reminder.ReminderReadiness
import com.thaicalendar.desk.reminder.ReminderReadinessEvaluator
import com.thaicalendar.desk.reminder.ReminderSettings
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.reminder.ReminderTiming
import com.thaicalendar.desk.reminder.formatMinuteOfDay
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import java.util.Locale
import kotlin.math.roundToInt

/** เหตุผลใน log เมื่อแก้ค่าการเตือน (ตั้งเวลาเตือนใหม่ทันที) */
const val REMINDER_SETTINGS_RESCHEDULE_REASON = "reminder-settings"

/** อ่านความพร้อมปัจจุบัน (ค่าจริงจากเครื่อง + เสียงล้มล่าสุดที่เก็บไว้) */
internal fun currentReminderReadiness(store: AppSettingsStore, device: ReminderDeviceControls): ReminderReadiness =
    ReminderReadinessEvaluator.evaluate(device.readReadinessInput(soundFailed = store.loadReminderHealth().soundFailed))

/** ค่าของแถว "การเตือน" ในหน้าการตั้งค่าหลัก */
internal fun remindersMainRowValue(settings: ReminderSettings, readiness: ReminderReadiness): String = when {
    !settings.isAnythingEnabled -> "ปิดอยู่"
    readiness.isReady -> "พร้อมเตือน"
    else -> "ยังไม่พร้อม"
}

/**
 * หน้าย่อย การตั้งค่า → การเตือน (EXPERIENCE/DESIGN settings-row การเตือน)
 * แก้ค่าใดๆ → บันทึกผ่าน [AppSettingsStore.saveReminderSettings] + [onRequestReminderReschedule] ทันที
 */
@Composable
internal fun ReminderSettingsSubScreen(
    store: AppSettingsStore,
    device: ReminderDeviceControls,
    resumeGeneration: Int,
    onRequestReminderReschedule: (reason: String) -> Unit,
    onOpenReadiness: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    var settings by remember { mutableStateOf(store.loadReminderSettings().sanitized()) }
    var readinessTick by remember { mutableIntStateOf(0) }
    val readiness = remember(resumeGeneration, readinessTick) { currentReminderReadiness(store, device) }
    var pickerTiming by remember { mutableStateOf<ReminderTiming?>(null) }
    var soundPickerOpen by remember { mutableStateOf(false) }

    fun update(next: ReminderSettings) {
        val sanitized = next.sanitized()
        if (sanitized == settings) return
        settings = sanitized
        store.saveReminderSettings(sanitized)
        onRequestReminderReschedule(REMINDER_SETTINGS_RESCHEDULE_REASON)
    }

    // ออกจากหน้า → หยุดเสียงลองฟัง
    DisposableEffect(device) {
        onDispose { device.stopTestSound() }
    }

    Column(modifier = Modifier.fillMaxWidth().testTag(SettingsTags.REMINDERS_ROOT)) {
        ReminderSwitchRow(
            title = "เตือนวันพระ",
            checked = settings.wanPhraOn,
            rowTag = SettingsTags.REMINDER_ROW_WAN_PHRA,
            switchTag = SettingsTags.REMINDER_SWITCH_WAN_PHRA,
            onCheckedChange = { update(settings.copy(wanPhraOn = it)) },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
        ReminderSwitchRow(
            title = "เตือนวันหยุด",
            checked = settings.holidayOn,
            rowTag = SettingsTags.REMINDER_ROW_HOLIDAY,
            switchTag = SettingsTags.REMINDER_SWITCH_HOLIDAY,
            onCheckedChange = { update(settings.copy(holidayOn = it)) },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
        ReminderSwitchRow(
            title = "เตือนนัดสติ๊กเกอร์",
            checked = settings.stickerOn,
            rowTag = SettingsTags.REMINDER_ROW_STICKER,
            switchTag = SettingsTags.REMINDER_SWITCH_STICKER,
            onCheckedChange = { update(settings.copy(stickerOn = it)) },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        // ปิดทุกประเภท = ไม่เตือนเลย → แถวเวลาจางลงและกดไม่ได้
        val timesEnabled = settings.wanPhraOn || settings.holidayOn || settings.stickerOn
        ReminderTimeRow(
            title = "เย็นวันก่อน",
            on = settings.eveOn,
            minuteOfDay = settings.eveMinuteOfDay,
            enabled = timesEnabled,
            switchTag = SettingsTags.REMINDER_SWITCH_EVE,
            timeTag = SettingsTags.REMINDER_TIME_EVE,
            rowTag = SettingsTags.REMINDER_ROW_EVE,
            onToggle = { update(settings.copy(eveOn = it)) },
            onPickTime = { pickerTiming = ReminderTiming.EVE },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
        ReminderTimeRow(
            title = "เช้าวันนั้น",
            on = settings.morningOn,
            minuteOfDay = settings.morningMinuteOfDay,
            enabled = timesEnabled,
            switchTag = SettingsTags.REMINDER_SWITCH_MORNING,
            timeTag = SettingsTags.REMINDER_TIME_MORNING,
            rowTag = SettingsTags.REMINDER_ROW_MORNING,
            onToggle = { update(settings.copy(morningOn = it)) },
            onPickTime = { pickerTiming = ReminderTiming.MORNING },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        ReminderVolumeRow(
            device = device,
            resumeGeneration = resumeGeneration,
            soundMode = settings.soundMode,
            onVolumeChanged = { readinessTick++ },
            modifier = Modifier.padding(vertical = 12.dp),
        )
        // Story 15b: แถว "เสียงเตือน" ใต้แถวความดัง (DESIGN settings-row)
        ReminderSoundRow(
            mode = settings.soundMode,
            onClick = { soundPickerOpen = true },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        ReminderReadinessRow(readiness = readiness, onClick = onOpenReadiness)
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
    }

    pickerTiming?.let { timing ->
        ReminderTimePickerDialog(
            timing = timing,
            initialMinuteOfDay = settings.minuteOfDay(timing),
            onConfirm = { minute ->
                pickerTiming = null
                update(settings.withMinute(timing, minute))
            },
            onDismiss = { pickerTiming = null },
        )
    }

    if (soundPickerOpen) {
        ReminderSoundPickerDialog(
            current = settings.soundMode,
            onSelect = { mode ->
                soundPickerOpen = false
                update(settings.copy(soundMode = mode))
            },
            onDismiss = { soundPickerOpen = false },
        )
    }
}

@Composable
private fun ReminderSwitchRow(
    title: String,
    checked: Boolean,
    rowTag: String,
    switchTag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(rowTag)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = colors.printInk,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = colors.paper, checkedTrackColor = colors.red),
            modifier = Modifier.testTag(switchTag),
        )
    }
}

@Composable
private fun ReminderTimeRow(
    title: String,
    on: Boolean,
    minuteOfDay: Int,
    enabled: Boolean,
    switchTag: String,
    timeTag: String,
    rowTag: String,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .testTag(rowTag)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = title,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = colors.printInk,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = onPickTime,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(2.dp, colors.navy),
            modifier = Modifier
                .heightIn(min = 56.dp)
                .testTag(timeTag),
        ) {
            Text(
                text = formatMinuteOfDay(minuteOfDay),
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = colors.navy,
            )
        }
        Switch(
            checked = on,
            onCheckedChange = onToggle,
            enabled = enabled,
            colors = SwitchDefaults.colors(checkedThumbColor = colors.paper, checkedTrackColor = colors.red),
            modifier = Modifier.testTag(switchTag),
        )
    }
}

/**
 * แถว "ความดัง" = แถบเลื่อน `STREAM_ALARM` ของเครื่อง (จุดจับ 48dp) + ปุ่ม "ลองฟัง"
 * อ่านค่าใหม่ทุกครั้งที่กลับมาหน้า ([resumeGeneration]) · 0 → "ปิดเสียงอยู่ จะไม่ได้ยินการเตือน" สีแดง
 * ใช้ทั้งหน้าการเตือนและขั้น "ลองฟังเสียงเตือน" ของตั้งครั้งแรก
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderVolumeRow(
    device: ReminderDeviceControls,
    resumeGeneration: Int,
    soundMode: ReminderSoundMode = ReminderSoundMode.DEFAULT,
    modifier: Modifier = Modifier,
    onVolumeChanged: () -> Unit = {},
) {
    val colors = LocalCalendarColors.current
    val minVolume = remember(device, resumeGeneration) { device.minAlarmVolume() }
    val maxVolume = remember(device, resumeGeneration) { device.maxAlarmVolume().coerceAtLeast(minVolume + 1) }
    var volume by remember(device, resumeGeneration) { mutableFloatStateOf(device.alarmVolume().toFloat()) }
    val isMuted = volume.toInt() <= 0
    val sliderState = remember(device, resumeGeneration, minVolume, maxVolume) {
        SliderState(
            volume.coerceIn(minVolume.toFloat(), maxVolume.toFloat()),
            (maxVolume - minVolume - 1).coerceAtLeast(0),
            minVolume.toFloat()..maxVolume.toFloat(),
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "ความดัง",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.printInk,
            )
            Slider(
                state = sliderState,
                onValueChange = { v: Float ->
                    val step = v.roundToInt()
                    if (step != volume.toInt()) {
                        device.setAlarmVolume(step)
                        // อ่านค่าจริงกลับ (บางเครื่องไม่ยอมให้ลงถึง 0 หรือห้ามปรับระหว่างห้ามรบกวน)
                        volume = device.alarmVolume().toFloat()
                        onVolumeChanged()
                    }
                    sliderState.value = volume.coerceIn(minVolume.toFloat(), maxVolume.toFloat())
                },
                colors = SliderDefaults.colors(
                    thumbColor = colors.navy,
                    activeTrackColor = colors.navy,
                    inactiveTrackColor = colors.gridLine,
                ),
                thumb = { _: SliderState ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(colors.navy, CircleShape)
                            .border(3.dp, colors.paper, CircleShape),
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "ความดังเสียงเตือน" }
                    .testTag(SettingsTags.REMINDER_VOLUME_SLIDER),
            )
            Button(
                onClick = { device.playTestSound(soundMode) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.red, contentColor = colors.paper),
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .testTag(SettingsTags.REMINDER_TRY_CHIME_BTN),
            ) {
                Text(
                    text = "ลองฟัง",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                )
            }
        }
        if (isMuted) {
            Text(
                text = "✘ " + ReadinessIssue.ALARM_VOLUME_ZERO.causeThai,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = colors.red,
                modifier = Modifier.testTag(SettingsTags.REMINDER_VOLUME_WARNING),
            )
        }
    }
}

/**
 * แถว "เสียงเตือน" (Story 15b, ใต้แถวความดัง): แสดงโหมดที่ใช้อยู่ แตะแล้วเลือกจากสองตัวเลือก
 * เปลี่ยนแล้วมีผลกับการเตือนครั้งถัดไปทันที (ไม่ต้องรีบูต — ค่าเก็บใน store และ service อ่านตอนยิง)
 */
@Composable
private fun ReminderSoundRow(mode: ReminderSoundMode, onClick: () -> Unit) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(SettingsTags.REMINDER_ROW_SOUND)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "เสียงเตือน",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = colors.printInk,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = mode.displayThai,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = colors.navy,
                modifier = Modifier.testTag(SettingsTags.REMINDER_SOUND_VALUE),
            )
            Text(
                text = "›",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = colors.red,
            )
        }
    }
}

/** กล่องเลือกเสียงเตือน (เลียนแบบ ThemePickerDialog): เสียงพูด (AI) / เสียงสัญญาณ */
@Composable
private fun ReminderSoundPickerDialog(
    current: ReminderSoundMode,
    onSelect: (ReminderSoundMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paper,
        modifier = Modifier.testTag(SettingsTags.REMINDER_SOUND_DIALOG),
        title = {
            Text(
                text = "เลือกเสียงเตือน",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.navy,
            )
        },
        text = {
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReminderSoundOption(
                    title = ReminderSoundMode.VOICE.displayThai,
                    description = "พูดข้อความเตือนเป็นภาษาไทย (ค่าเริ่มต้น)",
                    selected = current == ReminderSoundMode.VOICE,
                    testTag = SettingsTags.REMINDER_SOUND_OPTION_VOICE,
                    onClick = { onSelect(ReminderSoundMode.VOICE) },
                )
                HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
                ReminderSoundOption(
                    title = ReminderSoundMode.CHIME.displayThai,
                    description = "เสียงสัญญาณ 2 ครั้ง ไม่มีคำพูด",
                    selected = current == ReminderSoundMode.CHIME,
                    testTag = SettingsTags.REMINDER_SOUND_OPTION_CHIME,
                    onClick = { onSelect(ReminderSoundMode.CHIME) },
                )
                HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
                ReminderSoundOption(
                    title = ReminderSoundMode.SILENT.displayThai,
                    description = "ขึ้นการ์ดเตือนบนจออย่างเดียว ไม่มีเสียง",
                    selected = current == ReminderSoundMode.SILENT,
                    testTag = SettingsTags.REMINDER_SOUND_OPTION_CHIME + "_silent",
                    onClick = { onSelect(ReminderSoundMode.SILENT) },
                )
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(2.dp, colors.navy),
                modifier = Modifier.heightIn(min = 52.dp),
            ) {
                Text(
                    text = "ปิด",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.navy,
                )
            }
        },
    )
}

@Composable
private fun ReminderSoundOption(
    title: String,
    description: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag(testTag)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = colors.red, unselectedColor = colors.navy),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = colors.printInk,
            )
            Text(
                text = description,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 16.sp,
                color = colors.printInk,
            )
        }
    }
}

/** แถว "ความพร้อม": ✔ "พร้อมเตือน" กรมท่า / ✘ สาเหตุแรก + "แตะเพื่อดูวิธีแก้" แดง (เครื่องหมาย+คำ ไม่ใช้สีอย่างเดียว) */
@Composable
private fun ReminderReadinessRow(readiness: ReminderReadiness, onClick: () -> Unit) {
    val colors = LocalCalendarColors.current
    val first = readiness.firstBlocking
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(SettingsTags.REMINDER_READINESS_ROW)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "ความพร้อม",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = colors.printInk,
        )
        Text(
            text = if (first == null) "✔ พร้อมเตือน" else "✘ ${first.causeThai} แตะเพื่อดูวิธีแก้",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = if (first == null) colors.navy else colors.red,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(1f)
                .testTag(SettingsTags.REMINDER_READINESS_TEXT),
        )
        Text(
            text = "›",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = colors.red,
        )
    }
}

/** ตัวเลือกเวลา: ชั่วโมง + นาที (00/15/30/45) บนแป้นใหญ่ เฉพาะเวลาในช่วงที่อนุญาต */
@Composable
private fun ReminderTimePickerDialog(
    timing: ReminderTiming,
    initialMinuteOfDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val allowed = remember(timing) { ReminderSettings.allowedMinutes(timing).toSet() }
    val hours = remember(timing) { allowed.map { it / 60 }.distinct().sorted() }
    var selected by remember(timing, initialMinuteOfDay) {
        mutableIntStateOf(ReminderSettings.sanitizeMinute(timing, initialMinuteOfDay))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paper,
        modifier = Modifier.testTag(SettingsTags.REMINDER_TIME_PICKER),
        title = {
            Text(
                text = (if (timing == ReminderTiming.EVE) "เย็นวันก่อน" else "เช้าวันนั้น") + " ${formatMinuteOfDay(selected)}",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = colors.navy,
                modifier = Modifier.testTag(SettingsTags.REMINDER_TIME_PICKER_VALUE),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PickerLabel("ชั่วโมง")
                hours.chunked(PICKER_COLUMNS).forEach { rowHours ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowHours.forEach { hour ->
                            PickerKey(
                                label = "%02d".format(Locale.US, hour),
                                selected = selected / 60 == hour,
                                enabled = true,
                                testTag = SettingsTags.reminderTimeHour(hour),
                                onClick = {
                                    val keepMinute = hour * 60 + selected % 60
                                    // นาทีเดิมใช้ไม่ได้ในชั่วโมงนี้ (เช่น 22:15) → ใช้นาทีแรกที่ใช้ได้
                                    selected = if (keepMinute in allowed) keepMinute else allowed.filter { it / 60 == hour }.min()
                                },
                            )
                        }
                    }
                }
                PickerLabel("นาที")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PICKER_MINUTES.forEach { minute ->
                        val candidate = (selected / 60) * 60 + minute
                        PickerKey(
                            label = "%02d".format(Locale.US, minute),
                            selected = selected % 60 == minute,
                            enabled = candidate in allowed,
                            testTag = SettingsTags.reminderTimeMinute(minute),
                            onClick = { selected = candidate },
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
                    .testTag(SettingsTags.REMINDER_TIME_PICKER_OK),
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
                    .testTag(SettingsTags.REMINDER_TIME_PICKER_CANCEL),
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
private fun PickerLabel(text: String) {
    Text(
        text = text,
        fontFamily = CalendarFonts.Sarabun,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        color = LocalCalendarColors.current.printInk,
    )
}

@Composable
private fun PickerKey(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(64.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .background(if (selected) colors.red else colors.paper, shape)
            .border(2.dp, if (selected) colors.red else colors.navy, shape)
            .testTag(testTag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = if (selected) colors.paper else colors.navy,
        )
    }
}

/**
 * หน้าย่อยคำแนะนำความพร้อม: รายการตรวจทุกข้อ (✔/✘ + วิธีแก้ + ปุ่มเปิดหน้าระบบเมื่อเครื่องมีหน้านั้น)
 * + คำแนะนำต่อยี่ห้อเครื่อง · ตรวจใหม่ทุกครั้งที่กลับมาจากหน้าระบบ ([resumeGeneration])
 */
@Composable
internal fun ReminderReadinessSubScreen(
    store: AppSettingsStore,
    device: ReminderDeviceControls,
    resumeGeneration: Int,
) {
    val colors = LocalCalendarColors.current
    val context = LocalContext.current
    var recheckTick by remember { mutableIntStateOf(0) }
    val input = remember(resumeGeneration, recheckTick) {
        device.readReadinessInput(soundFailed = store.loadReminderHealth().soundFailed)
    }
    val readiness = remember(input) { ReminderReadinessEvaluator.evaluate(input) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        recheckTick++
        if (!granted) {
            // ปฏิเสธถาวร (ระบบไม่ถามอีก) → เปิดหน้าแจ้งเตือนของแอปให้เปิดเอง
            val activity = context.findActivity()
            val canAskAgain = activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
            if (!canAskAgain) device.open(ReadinessFix.REQUEST_NOTIFICATIONS)
        }
    }

    fun onFix(fix: ReadinessFix) {
        if (fix == ReadinessFix.REQUEST_NOTIFICATIONS && device.needsNotificationPermissionRequest()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            device.open(fix)
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag(SettingsTags.READINESS_ROOT),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (readiness.isReady) "✔ พร้อมเตือน" else "✘ ยังไม่พร้อมเตือน แก้ตามข้อที่มีเครื่องหมาย ✘",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = if (readiness.isReady) colors.navy else colors.red,
            modifier = Modifier.testTag(SettingsTags.READINESS_SUMMARY),
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

        ReminderReadinessEvaluator.applicableChecks(input).forEach { issue ->
            val failing = issue in readiness.blocking || issue in readiness.advisory
            ReadinessCheckItem(
                issue = issue,
                failing = failing,
                canOpenFix = issue.fix?.let { fix ->
                    fix == ReadinessFix.REQUEST_NOTIFICATIONS && device.needsNotificationPermissionRequest() || device.canOpen(fix)
                } ?: false,
                onFix = { issue.fix?.let(::onFix) },
            )
            HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.selected, RoundedCornerShape(12.dp))
                .border(1.dp, colors.gridLine, RoundedCornerShape(12.dp))
                .padding(16.dp)
                .testTag(SettingsTags.READINESS_ADVICE),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "คำแนะนำสำหรับเครื่องนี้",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = colors.navy,
            )
            ReminderReadinessEvaluator.adviceFor(device.manufacturer).forEach { line ->
                Text(
                    text = "• $line",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 18.sp,
                    color = colors.printInk,
                )
            }
        }
    }
}

@Composable
private fun ReadinessCheckItem(
    issue: ReadinessIssue,
    failing: Boolean,
    canOpenFix: Boolean,
    onFix: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val mark = when {
        !failing -> "✔"
        issue.isBlocking -> "✘"
        else -> "ⓘ"
    }
    val markColor = when {
        !failing -> colors.navy
        issue.isBlocking -> colors.red
        else -> colors.navy
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(SettingsTags.readinessItem(issue))
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$mark ${if (failing) issue.causeThai else issue.okThai}",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = markColor,
        )
        if (failing) {
            Text(
                text = issue.howToFixThai,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = colors.printInk,
            )
            val fix = issue.fix
            if (fix != null && canOpenFix) {
                OutlinedButton(
                    onClick = onFix,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(2.dp, colors.navy),
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .widthIn(min = 160.dp)
                        .testTag(SettingsTags.readinessFixButton(issue)),
                ) {
                    Text(
                        text = fix.buttonThai,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = colors.navy,
                    )
                }
            } else if (fix != null) {
                Text(
                    text = "เครื่องนี้ไม่มีปุ่มลัดไปหน้าตั้งค่านี้ ให้เปิดการตั้งค่าของเครื่องแล้วทำตามข้างบนเอง",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 16.sp,
                    color = colors.printInk,
                    modifier = Modifier.testTag(SettingsTags.readinessManualHint(issue)),
                )
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private const val DISABLED_ALPHA = 0.38f
private const val PICKER_COLUMNS = 6
private val PICKER_MINUTES = listOf(0, 15, 30, 45)
