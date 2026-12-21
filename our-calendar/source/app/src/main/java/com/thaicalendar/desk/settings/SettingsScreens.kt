package com.thaicalendar.desk.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.kiosk.KioskController
import com.thaicalendar.desk.kiosk.KioskStatus
import com.thaicalendar.desk.month.HolidayEditor
import com.thaicalendar.desk.night.NightModeSettings
import com.thaicalendar.desk.reminder.ReminderDeviceControls
import com.thaicalendar.inkstore.StoreHealth
import androidx.compose.runtime.collectAsState
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarTheme
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.CalendarThemes
import com.thaicalendar.desk.ui.theme.DayNumberDisplaySettings
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.holidays.HolidayRefreshResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SettingsSubScreen {
    MAIN,
    HOLIDAYS,
    REMINDERS,
    REMINDER_READINESS,
    NIGHT_MODE,
    DAY_NUMBER_DISPLAY,
    BACKUP,
    KIOSK,
    CHANGE_PIN,
    LICENSES,
    ;

    /** หน้าที่ปุ่ม "กลับ"/Back พาไป (MAIN → `null` = ออกไปหน้าเดือน) */
    val parent: SettingsSubScreen?
        get() = when (this) {
            MAIN -> null
            REMINDER_READINESS -> REMINDERS
            else -> MAIN
        }
}

/**
 * หน้าการตั้งค่าและหน้าย่อย (Material 3, ใช้ sp ขยายตามระบบ, settings-row สูง ≥ 72dp)
 */
@Composable
fun SettingsFlow(
    subScreen: SettingsSubScreen,
    showChineseCalendar: Boolean,
    kioskStatus: KioskStatus,
    isDefaultLauncher: Boolean,
    resumeGeneration: Int,
    pinGate: PinGate,
    kioskController: KioskController,
    inkRepository: InkRepository,
    backupService: BackupService,
    onNavigateSubScreen: (SettingsSubScreen) -> Unit,
    onExitToMonth: () -> Unit,
    onToggleShowChineseCalendar: (Boolean) -> Unit,
    onRefreshHolidays: suspend () -> HolidayRefreshResult,
    themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    onSelectThemeStyle: (CalendarThemeStyle) -> Unit = {},
    onShowingRecoveryCodeChanged: (Boolean) -> Unit = {},
    onPauseIdleTimerChanged: (Boolean) -> Unit = {},
    onInkCleared: () -> Unit = {},
    holidayEditor: HolidayEditor? = null,
    /** Story 14: ที่เก็บค่าการเตือน + ตัวอ่านเครื่อง — `null` = ไม่แสดงแถว "การเตือน" */
    reminderSettingsStore: AppSettingsStore? = null,
    reminderDevice: ReminderDeviceControls? = null,
    /** Story 14: แก้ค่าการเตือน → ตั้งเวลาเตือนใหม่ทันที */
    onRequestReminderReschedule: (reason: String) -> Unit = {},
    /** Story 16: ค่าโหมดกลางคืน — แสดงแถว "โหมดกลางคืน" ใต้ "การเตือน" */
    nightModeSettings: NightModeSettings = NightModeSettings.DEFAULT,
    onUpdateNightModeSettings: (NightModeSettings) -> Unit = {},
    /** Story 24: รูปแบบตัวเลขวันที่และขอบขาวรอบเส้นหมึก */
    dayNumberDisplaySettings: DayNumberDisplaySettings = DayNumberDisplaySettings.DEFAULT,
    onUpdateDayNumberDisplaySettings: (DayNumberDisplaySettings) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var showingRecoveryCode by remember { mutableStateOf(false) }
    var isBackupBusy by remember { mutableStateOf(false) }
    var cancelBackupPinStep by remember { mutableStateOf<(() -> Unit)?>(null) }
    val contentScrollState = rememberScrollState()
    val uiScope = rememberCoroutineScope()
    val storeHealth by inkRepository.health.collectAsState()

    LaunchedEffect(subScreen) {
        contentScrollState.scrollTo(0)
    }

    CalendarTheme(themeStyle = themeStyle, lockFontScale = false) {
        val colors = LocalCalendarColors.current
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(colors.paper)
                .displayCutoutPadding()
                .testTag(SettingsTags.SETTINGS_ROOT),
        ) {
            val title = when (subScreen) {
                SettingsSubScreen.MAIN -> "การตั้งค่า"
                SettingsSubScreen.HOLIDAYS -> "วันหยุด"
                SettingsSubScreen.REMINDERS -> "การเตือน"
                SettingsSubScreen.REMINDER_READINESS -> "ความพร้อมของการเตือน"
                SettingsSubScreen.NIGHT_MODE -> "โหมดกลางคืน"
                SettingsSubScreen.DAY_NUMBER_DISPLAY -> "ตัวเลขวันที่และเส้นหมึก"
                SettingsSubScreen.BACKUP -> "สำรองข้อมูล"
                SettingsSubScreen.KIOSK -> "หน้าจอหลักของเครื่อง"
                SettingsSubScreen.CHANGE_PIN -> "เปลี่ยน PIN"
                SettingsSubScreen.LICENSES -> "ใบอนุญาตโอเพนซอร์ส"
            }
            val backLabel = if (subScreen == SettingsSubScreen.MAIN) "กลับหน้าปฏิทิน" else "กลับ"
            SettingsTopBar(
                title = title,
                backLabel = backLabel,
                showBack = !showingRecoveryCode && !isBackupBusy,
                onBack = {
                    val cancelPin = cancelBackupPinStep
                    if (subScreen == SettingsSubScreen.BACKUP && cancelPin != null) {
                        cancelPin()
                    } else if (subScreen == SettingsSubScreen.MAIN) {
                        onExitToMonth()
                    } else {
                        onNavigateSubScreen(subScreen.parent ?: SettingsSubScreen.MAIN)
                    }
                },
            )
            HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // ฟอร์มชื่อวันหยุด: เลื่อนช่องและปุ่ม "ตกลง" ขึ้นพ้นแป้นพิมพ์ (Kindle แนวนอน ฟอนต์ใหญ่สุด)
                    .imePadding()
                    .verticalScroll(contentScrollState)
                    .padding(horizontal = 32.dp, vertical = 20.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth(),
                ) {
                    when (subScreen) {
                        SettingsSubScreen.MAIN -> SettingsMainList(
                            remindersValue = if (reminderSettingsStore != null && reminderDevice != null) {
                                remember(resumeGeneration) {
                                    remindersMainRowValue(
                                        settings = reminderSettingsStore.loadReminderSettings(),
                                        readiness = currentReminderReadiness(reminderSettingsStore, reminderDevice),
                                    )
                                }
                            } else {
                                null
                            },
                            onOpenReminders = { onNavigateSubScreen(SettingsSubScreen.REMINDERS) },
                            nightModeValue = nightModeSettings.mainRowSummary(),
                            onOpenNightMode = { onNavigateSubScreen(SettingsSubScreen.NIGHT_MODE) },
                            dayNumberDisplayValue = dayNumberDisplaySettings.mainRowSummary(),
                            onOpenDayNumberDisplay = { onNavigateSubScreen(SettingsSubScreen.DAY_NUMBER_DISPLAY) },
                            showChineseCalendar = showChineseCalendar,
                            themeStyle = themeStyle,
                            kioskStatus = kioskStatus,
                            hasCorruptionRecovery = storeHealth is StoreHealth.RecoveredFromCorruption,
                            onToggleShowChineseCalendar = onToggleShowChineseCalendar,
                            onSelectThemeStyle = onSelectThemeStyle,
                            onOpenHolidays = { onNavigateSubScreen(SettingsSubScreen.HOLIDAYS) },
                            onOpenBackup = { onNavigateSubScreen(SettingsSubScreen.BACKUP) },
                            onOpenKiosk = { onNavigateSubScreen(SettingsSubScreen.KIOSK) },
                            onOpenChangePin = { onNavigateSubScreen(SettingsSubScreen.CHANGE_PIN) },
                            onOpenLicenses = { onNavigateSubScreen(SettingsSubScreen.LICENSES) },
                        )

                        SettingsSubScreen.HOLIDAYS -> if (holidayEditor != null) {
                            HolidayEditorSection(editor = holidayEditor) { onRefreshed ->
                                HolidaysSettingsSubScreen(
                                    onRefreshHolidays = onRefreshHolidays,
                                    onRefreshed = onRefreshed,
                                )
                            }
                        } else {
                            HolidaysSettingsSubScreen(onRefreshHolidays = onRefreshHolidays)
                        }

                        SettingsSubScreen.REMINDERS ->
                            if (reminderSettingsStore != null && reminderDevice != null) {
                                ReminderSettingsSubScreen(
                                    store = reminderSettingsStore,
                                    device = reminderDevice,
                                    resumeGeneration = resumeGeneration,
                                    onRequestReminderReschedule = onRequestReminderReschedule,
                                    onOpenReadiness = { onNavigateSubScreen(SettingsSubScreen.REMINDER_READINESS) },
                                )
                            }

                        SettingsSubScreen.REMINDER_READINESS ->
                            if (reminderSettingsStore != null && reminderDevice != null) {
                                ReminderReadinessSubScreen(
                                    store = reminderSettingsStore,
                                    device = reminderDevice,
                                    resumeGeneration = resumeGeneration,
                                )
                            }

                        SettingsSubScreen.NIGHT_MODE -> NightModeSettingsSubScreen(
                            settings = nightModeSettings,
                            onUpdateSettings = onUpdateNightModeSettings,
                        )

                        SettingsSubScreen.DAY_NUMBER_DISPLAY -> DayNumberDisplaySettingsSubScreen(
                            settings = dayNumberDisplaySettings,
                            onUpdateSettings = onUpdateDayNumberDisplaySettings,
                        )

                        SettingsSubScreen.BACKUP -> BackupSubScreen(
                            inkRepository = inkRepository,
                            backupService = backupService,
                            pinGate = pinGate,
                            onInkCleared = onInkCleared,
                            onRequestReminderReschedule = onRequestReminderReschedule,
                            onBusyChanged = { isBackupBusy = it },
                            onPauseIdleTimerChanged = onPauseIdleTimerChanged,
                            onPinStepCancelHandlerChanged = { handler ->
                                cancelBackupPinStep = handler
                                uiScope.launch { contentScrollState.scrollTo(0) }
                            },
                        )

                        SettingsSubScreen.KIOSK -> KioskSettingsSubScreen(
                            kioskStatus = kioskStatus,
                            isDefaultLauncher = isDefaultLauncher,
                            resumeGeneration = resumeGeneration,
                            kioskController = kioskController,
                        )

                        SettingsSubScreen.CHANGE_PIN -> ChangePinSubScreen(
                            pinGate = pinGate,
                            onShowingRecoveryCodeChanged = { showing ->
                                showingRecoveryCode = showing
                                onShowingRecoveryCodeChanged(showing)
                            },
                            onFinished = {
                                showingRecoveryCode = false
                                onShowingRecoveryCodeChanged(false)
                                onNavigateSubScreen(SettingsSubScreen.MAIN)
                            },
                        )

                        SettingsSubScreen.LICENSES -> LicensesSubScreen()
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTopBar(
    title: String,
    backLabel: String,
    showBack: Boolean = true,
    onBack: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .background(colors.paper)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (showBack) {
            OutlinedButton(
                onClick = onBack,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(2.dp, colors.navy),
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .testTag(SettingsTags.SETTINGS_BACK_BTN),
            ) {
                Text(
                    text = "‹ $backLabel",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = colors.navy,
                )
            }
        }
        Text(
            text = title,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = colors.navy,
        )
    }
}

@Composable
private fun SettingsMainList(
    remindersValue: String?,
    onOpenReminders: () -> Unit,
    nightModeValue: String,
    onOpenNightMode: () -> Unit,
    dayNumberDisplayValue: String,
    onOpenDayNumberDisplay: () -> Unit,
    showChineseCalendar: Boolean,
    themeStyle: CalendarThemeStyle,
    kioskStatus: KioskStatus,
    hasCorruptionRecovery: Boolean,
    onToggleShowChineseCalendar: (Boolean) -> Unit,
    onSelectThemeStyle: (CalendarThemeStyle) -> Unit,
    onOpenHolidays: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenKiosk: () -> Unit,
    onOpenChangePin: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    var showThemeDialog by remember { mutableStateOf(false) }

    // 1. สวิตช์แสดงวันจีน (เปิดเป็นค่าเริ่มต้น มีผลทันทีกับหน้าเดือนและ day-sheet; ลอยกระทงไม่ซ่อน)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(SettingsTags.SETTINGS_ROW_CHINESE)
            .clickable(role = Role.Switch) { onToggleShowChineseCalendar(!showChineseCalendar) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "แสดงวันจีน",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.printInk,
            )
            Text(
                text = "แสดงวันจีน อักษรจีน และเทศกาลจีนบนปฏิทิน (วันลอยกระทงยังแสดงอยู่เสมอ)",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 16.sp,
                color = colors.printInk,
            )
        }
        Switch(
            checked = showChineseCalendar,
            onCheckedChange = onToggleShowChineseCalendar,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.paper,
                checkedTrackColor = colors.red,
            ),
            modifier = Modifier.testTag(SettingsTags.SETTINGS_SWITCH_CHINESE),
        )
    }
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 2. แถว "ธีม" (มีผลทันที จำค่าข้ามการเปิดเครื่อง) — แสดงเฉพาะรุ่นที่มีมากกว่า 1 ธีม (รุ่น public มีธีมเดียว)
    if (CalendarThemeStyle.entries.size > 1) {
        SettingsNavigationRow(
            title = "ธีม",
            value = themeStyle.displayThai,
            testTag = SettingsTags.SETTINGS_ROW_THEME,
            onClick = { showThemeDialog = true },
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
    }

    if (showThemeDialog) {
        ThemePickerDialog(
            currentTheme = themeStyle,
            onSelect = { selected ->
                onSelectThemeStyle(selected)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    // 3. วันหยุด
    SettingsNavigationRow(
        title = "วันหยุด",
        value = "ดู เพิ่ม และแก้วันหยุด",
        testTag = SettingsTags.SETTINGS_ROW_HOLIDAYS,
        onClick = onOpenHolidays,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 3.1 การเตือน (Story 14 — ต่อจาก "วันหยุด" ตามที่ผู้ใช้ตัดสิน)
    if (remindersValue != null) {
        SettingsNavigationRow(
            title = "การเตือน",
            value = remindersValue,
            testTag = SettingsTags.SETTINGS_ROW_REMINDERS,
            onClick = onOpenReminders,
        )
        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
    }

    // 3.2 โหมดกลางคืน (Story 16 — CAP-8)
    SettingsNavigationRow(
        title = "โหมดกลางคืน",
        value = nightModeValue,
        testTag = SettingsTags.SETTINGS_ROW_NIGHT_MODE,
        onClick = onOpenNightMode,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 3.3 ตัวเลขวันที่และเส้นหมึก (Story 24)
    SettingsNavigationRow(
        title = "ตัวเลขวันที่และเส้นหมึก",
        value = dayNumberDisplayValue,
        testTag = SettingsTags.SETTINGS_ROW_DAY_NUMBER_DISPLAY,
        onClick = onOpenDayNumberDisplay,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 4. สำรองข้อมูล
    SettingsNavigationRow(
        title = "สำรองข้อมูล",
        value = if (hasCorruptionRecovery) "มีข้อความเตือนไฟล์เดิม" else "ส่งออกและนำเข้าไฟล์ลายมือ",
        testTag = SettingsTags.SETTINGS_ROW_BACKUP,
        onClick = onOpenBackup,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 5. หน้าจอหลักของเครื่อง
    SettingsNavigationRow(
        title = "หน้าจอหลักของเครื่อง",
        value = kioskStatus.displayThai,
        testTag = SettingsTags.SETTINGS_ROW_KIOSK,
        onClick = onOpenKiosk,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 6. เปลี่ยน PIN
    SettingsNavigationRow(
        title = "เปลี่ยน PIN",
        value = "ตั้ง PIN 4 หลักใหม่",
        testTag = SettingsTags.SETTINGS_ROW_CHANGE_PIN,
        onClick = onOpenChangePin,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)

    // 7. ใบอนุญาตโอเพนซอร์ส
    SettingsNavigationRow(
        title = "ใบอนุญาตโอเพนซอร์ส",
        value = "ฟอนต์ ไลบรารี และข้อมูลที่ใช้",
        testTag = SettingsTags.SETTINGS_ROW_LICENSES,
        onClick = onOpenLicenses,
    )
    HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
}

@Composable
private fun SettingsNavigationRow(
    title: String,
    value: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick)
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
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = value,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = colors.navy,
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

@Composable
private fun ThemePickerDialog(
    currentTheme: CalendarThemeStyle,
    onSelect: (CalendarThemeStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.paper,
        modifier = Modifier.testTag(SettingsTags.SETTINGS_THEME_DIALOG),
        title = {
            Text(
                text = "เลือกธีมปฏิทิน",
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
                CalendarThemes.all.forEachIndexed { index, variant ->
                    if (index > 0) {
                        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
                    }
                    ThemeOptionRow(
                        title = variant.style.displayThai,
                        description = variant.settingsDescription,
                        selected = currentTheme == variant.style,
                        testTag = SettingsTags.themeOption(variant.style),
                        onClick = { onSelect(variant.style) },
                    )
                }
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
private fun ThemeOptionRow(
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
            colors = RadioButtonDefaults.colors(
                selectedColor = colors.red,
                unselectedColor = colors.navy,
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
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
                fontSize = 15.sp,
                color = colors.printInk,
            )
        }
    }
}

@Composable
private fun HolidaysSettingsSubScreen(
    onRefreshHolidays: suspend () -> HolidayRefreshResult,
    onRefreshed: () -> Unit = {},
) {
    val colors = LocalCalendarColors.current
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "อัปเดตข้อมูลวันหยุดประจำปีล่าสุดจากอินเทอร์เน็ต",
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 20.sp,
            color = colors.printInk,
        )
        Button(
            onClick = {
                if (isRefreshing) return@Button
                isRefreshing = true
                statusMessage = "กำลังดึงข้อมูลวันหยุด..."
                scope.launch {
                    val result = try {
                        onRefreshHolidays()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        HolidayRefreshResult.Offline("error")
                    }
                    statusMessage = formatHolidayRefreshResult(result)
                    isRefreshing = false
                    onRefreshed()
                }
            },
            enabled = !isRefreshing,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.red,
                contentColor = colors.paper,
            ),
            modifier = Modifier
                .heightIn(min = 64.dp)
                .testTag(SettingsTags.HOLIDAYS_REFRESH_BTN),
        ) {
            Text(
                text = "ดึงข้อมูลวันหยุดใหม่",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
            )
        }

        if (!statusMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.selected, RoundedCornerShape(12.dp))
                    .border(1.dp, colors.gridLine, RoundedCornerShape(12.dp))
                    .padding(16.dp),
            ) {
                Text(
                    text = statusMessage.orEmpty(),
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    color = colors.printInk,
                    modifier = Modifier.testTag(SettingsTags.HOLIDAYS_STATUS_TEXT),
                )
            }
        }
    }
}

internal fun formatHolidayRefreshResult(result: HolidayRefreshResult): String = when (result) {
    is HolidayRefreshResult.Updated ->
        if (result.appliedAsActive) "อัปเดตข้อมูลวันหยุดแล้ว" else "ข้อมูลวันหยุดเป็นปัจจุบันแล้ว"
    HolidayRefreshResult.NotModified,
    is HolidayRefreshResult.SkippedFresh -> "ข้อมูลวันหยุดเป็นปัจจุบันแล้ว"
    is HolidayRefreshResult.Offline -> "ยังดึงข้อมูลไม่ได้ ลองใหม่เมื่อต่ออินเทอร์เน็ต"
    is HolidayRefreshResult.HttpError,
    is HolidayRefreshResult.InvalidPayload,
    is HolidayRefreshResult.InvalidUrl -> "ดึงข้อมูลไม่สำเร็จ ลองใหม่อีกครั้ง"
}

@Composable
private fun KioskSettingsSubScreen(
    kioskStatus: KioskStatus,
    isDefaultLauncher: Boolean,
    resumeGeneration: Int,
    kioskController: KioskController,
) {
    val colors = LocalCalendarColors.current
    var attemptHomeGen by rememberSaveable { mutableIntStateOf(-1) }
    val showFallbackNotice = !isDefaultLauncher &&
        (attemptHomeGen == -2 || (attemptHomeGen >= 0 && resumeGeneration > attemptHomeGen))

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.selected, RoundedCornerShape(12.dp))
                .border(1.dp, colors.gridLine, RoundedCornerShape(12.dp))
                .padding(16.dp),
        ) {
            Text(
                text = "สถานะ: ${kioskStatus.displayThai}",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = colors.navy,
                modifier = Modifier.testTag(SettingsTags.KIOSK_STATUS_TEXT),
            )
        }

        if (!isDefaultLauncher) {
            Button(
                onClick = {
                    val launched = kioskController.requestDefaultHomeLauncher()
                    attemptHomeGen = if (launched) resumeGeneration else -2
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.red,
                    contentColor = colors.paper,
                ),
                modifier = Modifier
                    .heightIn(min = 64.dp)
                    .testTag(SettingsTags.KIOSK_SET_HOME_BTN),
            ) {
                Text(
                    text = "ตั้งเป็นหน้าจอหลัก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                )
            }

            if (showFallbackNotice) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.paperEmpty, RoundedCornerShape(12.dp))
                        .border(1.dp, colors.gridLine, RoundedCornerShape(12.dp))
                        .padding(16.dp)
                        .testTag(SettingsTags.KIOSK_FALLBACK_NOTICE),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "เครื่องนี้ตั้งเป็นหน้าจอหลักไม่ได้",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = colors.navy,
                    )
                    Text(
                        text = "ใช้งานปฏิทินได้ตามปกติ หรือกด \"ออกจากโหมดปฏิทิน\" ด้านล่างเพื่อกลับหน้าจอหลักของเครื่อง",
                        fontFamily = CalendarFonts.Sarabun,
                        fontSize = 18.sp,
                        color = colors.printInk,
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = colors.gridLine)
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = { kioskController.exitCalendarMode() },
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(2.dp, colors.navy),
            modifier = Modifier
                .heightIn(min = 64.dp)
                .testTag(SettingsTags.KIOSK_EXIT_MODE_BTN),
        ) {
            Text(
                text = "ออกจากโหมดปฏิทิน",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = colors.navy,
            )
        }
    }
}

@Composable
private fun ChangePinSubScreen(
    pinGate: PinGate,
    onShowingRecoveryCodeChanged: (Boolean) -> Unit,
    onFinished: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val coroutineScope = rememberCoroutineScope()
    var firstPin by remember { mutableStateOf("") }
    var enteredPin by remember { mutableStateOf("") }
    var isConfirm by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var newRecoveryCode by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { onShowingRecoveryCodeChanged(false) }
    }

    if (newRecoveryCode != null) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "เปลี่ยน PIN แล้ว จดรหัสกู้ใหม่เก็บไว้",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = colors.navy,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "รหัสกู้เก่าใช้ไม่ได้แล้ว จดรหัสใหม่นี้ใส่กระดาษ แอปจะแสดงเพียงครั้งเดียว",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = colors.printInk,
                textAlign = TextAlign.Center,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.selected, RoundedCornerShape(12.dp))
                    .border(2.dp, colors.red, RoundedCornerShape(12.dp))
                    .padding(vertical = 24.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = Pbkdf2PinHasher.formatRecoveryCode(newRecoveryCode.orEmpty()),
                    fontFamily = CalendarFonts.Kanit,
                    fontWeight = FontWeight.Bold,
                    fontSize = 38.sp,
                    color = colors.navy,
                    letterSpacing = 4.sp,
                    modifier = Modifier.testTag(SettingsTags.CHANGE_PIN_RECOVERY_CODE),
                )
            }
            Button(
                onClick = {
                    newRecoveryCode = null
                    onFinished()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.red,
                    contentColor = colors.paper,
                ),
                modifier = Modifier
                    .heightIn(min = 64.dp)
                    .testTag(SettingsTags.CHANGE_PIN_DONE_BTN),
            ) {
                Text(
                    text = "จดไว้แล้ว กลับหน้าการตั้งค่า",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                )
            }
        }
    } else {
        PinPad(
            title = if (isConfirm) "ใส่ PIN ใหม่อีกครั้งเพื่อยืนยัน" else "ใส่ PIN ใหม่ 4 หลัก",
            enteredLength = enteredPin.length,
            expectedLength = Pbkdf2PinHasher.PIN_LENGTH,
            errorMessage = errorMessage,
            onDigit = { digit ->
                if (isBusy) return@PinPad
                if (enteredPin.length < Pbkdf2PinHasher.PIN_LENGTH) {
                    errorMessage = null
                    val next = enteredPin + digit.toString()
                    if (next.length == Pbkdf2PinHasher.PIN_LENGTH) {
                        if (!isConfirm) {
                            firstPin = next
                            enteredPin = ""
                            isConfirm = true
                        } else if (next == firstPin) {
                            isBusy = true
                            val confirmedPin = next
                            firstPin = ""
                            enteredPin = ""
                            isConfirm = false
                            coroutineScope.launch {
                                val recovery = withContext(Dispatchers.Default) {
                                    pinGate.setPinAndGenerateRecovery(confirmedPin)
                                }
                                newRecoveryCode = recovery
                                isBusy = false
                                onShowingRecoveryCodeChanged(true)
                            }
                        } else {
                            firstPin = ""
                            enteredPin = ""
                            isConfirm = false
                            errorMessage = "PIN สองครั้งไม่ตรงกัน ตั้งใหม่"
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
}
