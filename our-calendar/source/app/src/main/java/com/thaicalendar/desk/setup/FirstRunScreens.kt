package com.thaicalendar.desk.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.thaicalendar.desk.kiosk.KioskController
import com.thaicalendar.desk.reminder.AndroidReminderDeviceControls
import com.thaicalendar.desk.reminder.ReminderDeviceControls
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.settings.AppSettingsStore
import com.thaicalendar.desk.settings.Pbkdf2PinHasher
import com.thaicalendar.desk.settings.PinGate
import com.thaicalendar.desk.settings.PinPad
import com.thaicalendar.desk.settings.ReminderVolumeRow
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

private enum class FirstRunStep {
    DATE_CHECK,
    SET_PIN_FIRST,
    SET_PIN_CONFIRM,
    SHOW_RECOVERY,
    SET_HOME_LAUNCHER,
    TRY_CHIME,
}

/**
 * หน้าตั้งครั้งแรกเมื่อเปิดแอปและยังไม่มี PIN (รวมเครื่องที่มีลายมือเดิมหลังอัปเดตแอป — ลายมือเดิมไม่ถูกแตะ):
 * 1. ตรวจวันที่และเวลา (ถูกแล้ว / ตั้งวันที่)
 * 2. ตั้ง PIN 4 หลักสองรอบ (ไม่ตรงให้ตั้งใหม่)
 * 3. แสดงรหัสกู้ 8 หลักครั้งเดียว (`1234 5678`)
 * 4. ตั้งเป็นหน้าจอหลักของเครื่อง (ถ้าตั้งไม่ได้ แจ้งสั้นๆ และให้ไปขั้นถัดไปได้เลย)
 * 5. ลองฟังเสียงเตือน (Story 14): แถบความดังเสียงนาฬิกาปลุก + ปุ่มลองฟัง แล้ว "เริ่มใช้งานปฏิทิน" (ไม่ลองก็ได้)
 */
@Composable
fun FirstRunFlow(
    clock: AppClock,
    pinGate: PinGate,
    settingsStore: AppSettingsStore,
    kioskController: KioskController,
    isDefaultLauncher: Boolean,
    resumeGeneration: Int,
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    /** Story 14: ความดัง/ลองฟังในขั้น TRY_CHIME — `null` = ตัวจริงของเครื่อง */
    reminderDevice: ReminderDeviceControls? = null,
) {
    val coroutineScope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext
    val device = remember(reminderDevice, appContext) {
        reminderDevice ?: AndroidReminderDeviceControls(appContext)
    }
    var stepName by rememberSaveable { mutableStateOf(FirstRunStep.DATE_CHECK.name) }
    val step = remember(stepName) {
        runCatching { FirstRunStep.valueOf(stepName) }.getOrDefault(FirstRunStep.DATE_CHECK)
    }
    fun setStep(next: FirstRunStep) { stepName = next.name }

    var firstPin by remember { mutableStateOf("") }
    var enteredPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var generatedRecoveryCode by remember { mutableStateOf<String?>(null) }
    // -1 = ยังไม่ได้กด, -2 = เปิดหน้าระบบไม่สำเร็จให้แสดงคำแนะนำทันที, >= 0 = resumeGeneration ตอนกด
    var attemptHomeGen by rememberSaveable { mutableIntStateOf(-1) }
    var clockTick by remember { mutableIntStateOf(0) }

    // หาก Activity ถูกสร้างใหม่ระหว่างหน้าแสดงรหัสกู้ (PIN เก็บแล้ว) ให้ข้ามไปหน้าตั้งหน้าจอหลักอย่างปลอดภัย
    LaunchedEffect(step, generatedRecoveryCode) {
        if (step == FirstRunStep.SHOW_RECOVERY && generatedRecoveryCode == null) {
            setStep(FirstRunStep.SET_HOME_LAUNCHER)
        }
    }

    // อัปเดตเวลาทุก 15 วินาทีขณะอยู่หน้าตรวจวันที่
    LaunchedEffect(step) {
        if (step != FirstRunStep.DATE_CHECK) return@LaunchedEffect
        while (true) {
            delay(15_000L)
            clockTick++
        }
    }

    // อ่านวันที่/เวลาปัจจุบันใหม่ทุกครั้งที่กลับมาหน้านี้หรือครบจังหวะนาฬิกา
    val dateTimeText = remember(resumeGeneration, step, clockTick) {
        formatThaiDateTime(clock)
    }

    val showHomeFallbackNotice = !isDefaultLauncher &&
        (attemptHomeGen == -2 || (attemptHomeGen >= 0 && resumeGeneration > attemptHomeGen))

    CalendarTheme(lockFontScale = false) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(CalendarColors.Paper)
                .displayCutoutPadding()
                .testTag(SettingsTags.FIRST_RUN_ROOT)
                .padding(horizontal = 32.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (step) {
                    FirstRunStep.DATE_CHECK -> {
                        Text(
                            text = "ตั้งค่าปฏิทินครั้งแรก",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            color = CalendarColors.Navy,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "ตรวจสอบวันที่และเวลาของเครื่องก่อนเริ่มใช้งาน",
                            fontFamily = CalendarFonts.Sarabun,
                            fontSize = 20.sp,
                            color = CalendarColors.PrintInk,
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CalendarColors.Selected, RoundedCornerShape(12.dp))
                                .border(2.dp, CalendarColors.GridLine, RoundedCornerShape(12.dp))
                                .padding(20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dateTimeText,
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                color = CalendarColors.PrintInk,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { kioskController.openDateSettings() },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(2.dp, CalendarColors.Navy),
                                modifier = Modifier
                                    .heightIn(min = 64.dp)
                                    .testTag(SettingsTags.FIRST_RUN_DATE_SETTINGS_BTN),
                            ) {
                                Text(
                                    text = "ตั้งวันที่",
                                    fontFamily = CalendarFonts.Sarabun,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    color = CalendarColors.Navy,
                                )
                            }
                            Button(
                                onClick = {
                                    enteredPin = ""
                                    firstPin = ""
                                    pinError = null
                                    setStep(FirstRunStep.SET_PIN_FIRST)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CalendarColors.Red,
                                    contentColor = CalendarColors.Paper,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 64.dp)
                                    .testTag(SettingsTags.FIRST_RUN_DATE_OK_BTN),
                            ) {
                                Text(
                                    text = "ถูกแล้ว",
                                    fontFamily = CalendarFonts.Sarabun,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                )
                            }
                        }
                    }

                    FirstRunStep.SET_PIN_FIRST, FirstRunStep.SET_PIN_CONFIRM -> {
                        val isConfirm = step == FirstRunStep.SET_PIN_CONFIRM
                        PinPad(
                            title = if (isConfirm) "ใส่ PIN อีกครั้งเพื่อยืนยัน" else "ตั้ง PIN 4 หลักสำหรับคนดูแลเครื่อง",
                            subtitle = if (isConfirm) "ใส่เลข 4 หลักเดิมอีกครั้ง" else "ใช้สำหรับเข้าหน้าการตั้งค่าเท่านั้น",
                            enteredLength = enteredPin.length,
                            expectedLength = Pbkdf2PinHasher.PIN_LENGTH,
                            errorMessage = pinError,
                            onDigit = { digit ->
                                if (isBusy) return@PinPad
                                if (enteredPin.length < Pbkdf2PinHasher.PIN_LENGTH) {
                                    pinError = null
                                    val next = enteredPin + digit.toString()
                                    if (next.length == Pbkdf2PinHasher.PIN_LENGTH) {
                                        if (!isConfirm) {
                                            firstPin = next
                                            enteredPin = ""
                                            setStep(FirstRunStep.SET_PIN_CONFIRM)
                                        } else if (next == firstPin) {
                                            isBusy = true
                                            val confirmedPin = next
                                            firstPin = ""
                                            enteredPin = ""
                                            pinError = null
                                            coroutineScope.launch {
                                                val recovery = withContext(Dispatchers.Default) {
                                                    pinGate.setPinAndGenerateRecovery(confirmedPin)
                                                }
                                                generatedRecoveryCode = recovery
                                                isBusy = false
                                                setStep(FirstRunStep.SHOW_RECOVERY)
                                            }
                                        } else {
                                            firstPin = ""
                                            enteredPin = ""
                                            pinError = "PIN สองครั้งไม่ตรงกัน ตั้งใหม่"
                                            setStep(FirstRunStep.SET_PIN_FIRST)
                                        }
                                    } else {
                                        enteredPin = next
                                    }
                                }
                            },
                            onDelete = {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                }
                            },
                        )
                    }

                    FirstRunStep.SHOW_RECOVERY -> {
                        val formatted = Pbkdf2PinHasher.formatRecoveryCode(generatedRecoveryCode.orEmpty())
                        Text(
                            text = "จดรหัสกู้ PIN เก็บไว้",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            color = CalendarColors.Navy,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "จดรหัส 8 หลักนี้ใส่กระดาษเก็บไว้ ใช้เมื่อลืม PIN แอปจะแสดงเพียงครั้งเดียว",
                            fontFamily = CalendarFonts.Sarabun,
                            fontSize = 20.sp,
                            color = CalendarColors.PrintInk,
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CalendarColors.Selected, RoundedCornerShape(12.dp))
                                .border(2.dp, CalendarColors.Red, RoundedCornerShape(12.dp))
                                .padding(vertical = 24.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = formatted,
                                fontFamily = CalendarFonts.Kanit,
                                fontWeight = FontWeight.Bold,
                                fontSize = 40.sp,
                                color = CalendarColors.Navy,
                                letterSpacing = 4.sp,
                                modifier = Modifier.testTag(SettingsTags.FIRST_RUN_RECOVERY_CODE),
                            )
                        }
                        Button(
                            onClick = {
                                generatedRecoveryCode = null
                                setStep(FirstRunStep.SET_HOME_LAUNCHER)
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CalendarColors.Red,
                                contentColor = CalendarColors.Paper,
                            ),
                            modifier = Modifier
                                .heightIn(min = 64.dp)
                                .testTag(SettingsTags.FIRST_RUN_RECOVERY_DONE_BTN),
                        ) {
                            Text(
                                text = "จดไว้แล้ว ดำเนินการต่อ",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                            )
                        }
                    }

                    FirstRunStep.SET_HOME_LAUNCHER -> {
                        Text(
                            text = "ตั้งเป็นหน้าจอหลักของเครื่อง",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            color = CalendarColors.Navy,
                            textAlign = TextAlign.Center,
                        )
                        if (isDefaultLauncher) {
                            Text(
                                text = "ตั้งเป็นหน้าจอหลักของเครื่องแล้ว พร้อมใช้งานปฏิทิน",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp,
                                color = CalendarColors.PrintInk,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Text(
                                text = "ตั้งปฏิทินนี้เป็นหน้าจอหลัก เพื่อให้เปิดปฏิทินทันทีเมื่อเปิดเครื่อง และกันการกดออกโดยไม่ตั้งใจ",
                                fontFamily = CalendarFonts.Sarabun,
                                fontSize = 20.sp,
                                color = CalendarColors.PrintInk,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    val launched = kioskController.requestDefaultHomeLauncher()
                                    attemptHomeGen = if (launched) resumeGeneration else -2
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CalendarColors.Red,
                                    contentColor = CalendarColors.Paper,
                                ),
                                modifier = Modifier
                                    .heightIn(min = 64.dp)
                                    .testTag(SettingsTags.FIRST_RUN_SET_HOME_BTN),
                            ) {
                                Text(
                                    text = "ตั้งเป็นหน้าจอหลัก",
                                    fontFamily = CalendarFonts.Sarabun,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                )
                            }

                            if (showHomeFallbackNotice) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(CalendarColors.Selected, RoundedCornerShape(12.dp))
                                        .border(2.dp, CalendarColors.GridLine, RoundedCornerShape(12.dp))
                                        .padding(16.dp)
                                        .testTag(SettingsTags.FIRST_RUN_FALLBACK_NOTICE),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "เครื่องนี้ตั้งเป็นหน้าจอหลักไม่ได้",
                                        fontFamily = CalendarFonts.Sarabun,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp,
                                        color = CalendarColors.Navy,
                                    )
                                    Text(
                                        text = "กด \"ข้ามไปก่อน\" ด้านล่างเพื่อไปต่อได้เลย",
                                        fontFamily = CalendarFonts.Sarabun,
                                        fontSize = 18.sp,
                                        color = CalendarColors.PrintInk,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { setStep(FirstRunStep.TRY_CHIME) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(2.dp, CalendarColors.Navy),
                            modifier = Modifier
                                .heightIn(min = 64.dp)
                                .testTag(SettingsTags.FIRST_RUN_NEXT_BTN),
                        ) {
                            Text(
                                text = if (isDefaultLauncher) "ถัดไป" else "ข้ามไปก่อน",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = CalendarColors.Navy,
                            )
                        }
                    }

                    FirstRunStep.TRY_CHIME -> {
                        // ออกจากขั้นนี้ (จบ/หน้าถูกปิด) → หยุดเสียงลองฟัง
                        DisposableEffect(device) {
                            onDispose { device.stopTestSound() }
                        }
                        val soundMode = settingsStore.loadReminderSettings().soundMode
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(SettingsTags.FIRST_RUN_TRY_CHIME_ROOT),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text(
                                text = "ลองฟังเสียงเตือน",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp,
                                color = CalendarColors.Navy,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = firstRunTryChimeDescription(soundMode),
                                fontFamily = CalendarFonts.Sarabun,
                                fontSize = 20.sp,
                                color = CalendarColors.PrintInk,
                                textAlign = TextAlign.Center,
                            )
                            ReminderVolumeRow(
                                device = device,
                                resumeGeneration = resumeGeneration,
                                soundMode = soundMode,
                            )
                            Text(
                                text = "ปรับได้ภายหลังที่ การตั้งค่า → การเตือน",
                                fontFamily = CalendarFonts.Sarabun,
                                fontSize = 18.sp,
                                color = CalendarColors.PrintInk,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                device.stopTestSound()
                                settingsStore.setFirstRunCompleted(true)
                                onCompleted()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CalendarColors.Red,
                                contentColor = CalendarColors.Paper,
                            ),
                            modifier = Modifier
                                .heightIn(min = 64.dp)
                                .testTag(SettingsTags.FIRST_RUN_FINISH_BTN),
                        ) {
                            Text(
                                text = "เริ่มใช้งานปฏิทิน",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * ข้อความขั้น "ลองฟังเสียงเตือน" ของการตั้งครั้งแรก ตามโหมดเสียงที่เลือก (Story 15b)
 * ค่าเริ่มต้นของแอปคือเสียงพูด (AI)
 */
internal fun firstRunTryChimeDescription(mode: ReminderSoundMode): String = when (mode) {
    ReminderSoundMode.VOICE ->
        "ปฏิทินจะพูดเตือนวันพระและวันหยุดเป็นภาษาไทย กด \"ลองฟัง\" แล้วปรับความดังให้ได้ยินชัด"
    ReminderSoundMode.CHIME ->
        "ปฏิทินจะส่งเสียงสัญญาณเตือนวันพระและวันหยุด กด \"ลองฟัง\" แล้วปรับความดังให้ได้ยินชัด"
    ReminderSoundMode.SILENT ->
        "ปฏิทินจะขึ้นการ์ดเตือนวันพระและวันหยุดบนจอ โดยไม่มีเสียง"
}

internal fun formatThaiDateTime(clock: AppClock, zoneId: ZoneId = ZoneId.systemDefault()): String {
    val zdt = ZonedDateTime.ofInstant(clock.instant(), zoneId)
    val date: LocalDate = zdt.toLocalDate()
    val dayOfWeek = when (date.dayOfWeek) {
        DayOfWeek.SUNDAY -> "วันอาทิตย์"
        DayOfWeek.MONDAY -> "วันจันทร์"
        DayOfWeek.TUESDAY -> "วันอังคาร"
        DayOfWeek.WEDNESDAY -> "วันพุธ"
        DayOfWeek.THURSDAY -> "วันพฤหัสบดี"
        DayOfWeek.FRIDAY -> "วันศุกร์"
        DayOfWeek.SATURDAY -> "วันเสาร์"
    }
    val monthName = THAI_MONTH_NAMES[date.monthValue - 1]
    val beYear = date.year + 543
    val time = String.format(Locale.US, "%02d:%02d", zdt.hour, zdt.minute)
    return "${dayOfWeek}ที่ ${date.dayOfMonth} $monthName พ.ศ. $beYear  เวลา $time น."
}

private val THAI_MONTH_NAMES = listOf(
    "มกราคม", "กุมภาพันธ์", "มีนาคม", "เมษายน", "พฤษภาคม", "มิถุนายน",
    "กรกฎาคม", "สิงหาคม", "กันยายน", "ตุลาคม", "พฤศจิกายน", "ธันวาคม",
)
