package com.thaicalendar.desk.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.backup.AndroidBackupDocumentStorage
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.kiosk.KioskController
import com.thaicalendar.desk.month.MonthScreen
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.night.NightModeEvaluator
import com.thaicalendar.desk.night.NightModeOverlay
import com.thaicalendar.desk.night.NightModeSettings
import com.thaicalendar.desk.reminder.AndroidReminderDeviceControls
import com.thaicalendar.desk.reminder.ReminderBus
import com.thaicalendar.desk.reminder.ReminderCardOverlay
import com.thaicalendar.desk.reminder.ReminderDeviceControls
import com.thaicalendar.desk.settings.AppSettingsStore
import com.thaicalendar.desk.settings.Pbkdf2PinHasher
import com.thaicalendar.desk.settings.PinGate
import com.thaicalendar.desk.settings.PinPad
import com.thaicalendar.desk.settings.PinVerifyResult
import com.thaicalendar.desk.settings.SettingsFlow
import com.thaicalendar.desk.settings.SettingsSubScreen
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.setup.FirstRunFlow
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarTheme
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalDayNumberDisplaySettings
import com.thaicalendar.holidays.HolidayRefreshResult
import java.time.Instant
import java.time.ZonedDateTime

sealed interface AppRoute {
    data object FirstRun : AppRoute
    data object Month : AppRoute
    data object PinUnlock : AppRoute
    data class Settings(val subScreen: SettingsSubScreen = SettingsSubScreen.MAIN) : AppRoute
}

private enum class PinUnlockMode {
    VERIFY_PIN,
    VERIFY_RECOVERY,
    RESET_PIN_FIRST,
    RESET_PIN_CONFIRM,
    SHOW_NEW_RECOVERY,
}

/**
 * ตัวสลับหน้าระดับแอป (ไม่เพิ่ม navigation library):
 * - ตั้งครั้งแรก (`FirstRun`) → หน้าเดือน (`Month`) ↔ `pin-pad` (`PinUnlock`) → การตั้งค่า (`Settings`)
 * - Back บนหน้าเดือน (ไม่มี day-sheet) ไม่ทำอะไร; Back ใน `pin-pad` / การตั้งค่า / หน้าย่อย กลับขึ้นหนึ่งชั้นจนถึงหน้าเดือน
 * - Idle timer (ใช้ `AppClock.elapsedRealtimeMillis`): `pin-pad` 30 วิ / การตั้งค่า 2 นาที → กลับหน้าเดือน
 * - คำแนะนำครั้งเดียวหลังจบตั้งครั้งแรก: "เข้าการตั้งค่า: แตะค้างชื่อเดือน 3 วินาที" (หายเมื่อแตะจอครั้งถัดไป)
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AppRoot(
    monthViewModel: MonthViewModel,
    settingsStore: AppSettingsStore,
    pinGate: PinGate,
    kioskController: KioskController,
    clock: AppClock,
    resumeGeneration: Int,
    onRefreshHolidays: suspend () -> HolidayRefreshResult,
    modifier: Modifier = Modifier,
    inkRepository: InkRepository = NoOpInkRepository,
    backupService: BackupService? = null,
    fullScreenHeightDp: Dp? = null,
    reducedMotionOverride: Boolean? = null,
    renderPathOverride: RenderPath? = null,
    /** Story 13: ตั้งเวลาเตือนใหม่ (เหตุผลสำหรับ log) — เรียกหลังออกจากหน้าการตั้งค่า */
    onRequestReminderReschedule: (reason: String) -> Unit = {},
    /** Story 14: ตัวอ่าน/ควบคุมเครื่องของหน้าการเตือน (เทสต์ฉีดตัวปลอม) — `null` = ตัวจริง */
    reminderDevice: ReminderDeviceControls? = null,
    /** Story 16: ปรับความสว่างหน้าต่างแอปเมื่อเข้า/ออก night-screen (`true` = หรี่ ~5%, `false` = คืนค่าเดิม) */
    onNightDimChanged: (dimmed: Boolean) -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val resolvedReminderDevice = remember(reminderDevice, context) {
        reminderDevice ?: AndroidReminderDeviceControls(context)
    }
    val resolvedBackupService = remember(backupService, inkRepository, clock, context) {
        backupService ?: BackupService(
            inkRepository = inkRepository,
            storage = AndroidBackupDocumentStorage(context),
            clock = clock,
        )
    }
    var route by remember {
        mutableStateOf<AppRoute>(
            if (settingsStore.needsFirstRun()) AppRoute.FirstRun else AppRoute.Month,
        )
    }
    var showChineseCalendar by remember { mutableStateOf(settingsStore.loadShowChineseCalendar()) }
    var themeStyle by remember { mutableStateOf(settingsStore.loadThemeStyle()) }
    var nightModeSettings by remember { mutableStateOf(settingsStore.loadNightModeSettings()) }
    var dayNumberDisplaySettings by remember { mutableStateOf(settingsStore.loadDayNumberDisplaySettings()) }
    var showOnceSettingsHint by remember {
        mutableStateOf(!settingsStore.needsFirstRun() && !settingsStore.isSettingsHintShown())
    }
    var isShowingRecoveryCode by remember { mutableStateOf(false) }
    var pauseSettingsIdleTimer by remember { mutableStateOf(false) }

    // รีเช็กสถานะ launcher ทุกครั้งที่กลับมาหน้าแอป (onResume) หรือสลับหน้า
    val isDefaultLauncher = remember(resumeGeneration, route) {
        kioskController.isDefaultHomeLauncher()
    }
    val kioskStatus = remember(resumeGeneration, route, isDefaultLauncher) {
        kioskController.currentStatus()
    }

    // ตัวนับ idle ของ pin-pad (30 วินาที) และหน้าการตั้งค่า (2 นาที) โดยอ้างอิง AppClock.elapsedRealtimeMillis
    var lastInteractElapsedMs by remember { mutableLongStateOf(clock.elapsedRealtimeMillis()) }
    val recordInteraction: () -> Unit = {
        lastInteractElapsedMs = clock.elapsedRealtimeMillis()
    }

    LaunchedEffect(route) {
        lastInteractElapsedMs = clock.elapsedRealtimeMillis()
    }

    val currentClock by rememberUpdatedState(clock)
    LaunchedEffect(route, isShowingRecoveryCode, pauseSettingsIdleTimer) {
        if (isShowingRecoveryCode || pauseSettingsIdleTimer) return@LaunchedEffect
        val timeoutMs = when (route) {
            AppRoute.PinUnlock -> PIN_PAD_IDLE_TIMEOUT_MS
            is AppRoute.Settings -> SETTINGS_IDLE_TIMEOUT_MS
            else -> return@LaunchedEffect
        }
        lastInteractElapsedMs = currentClock.elapsedRealtimeMillis()
        while (true) {
            val elapsed = (currentClock.elapsedRealtimeMillis() - lastInteractElapsedMs).coerceAtLeast(0L)
            val remaining = timeoutMs - elapsed
            if (remaining <= 0L) {
                route = AppRoute.Month
                break
            }
            delay(remaining.coerceAtMost(IDLE_POLL_INTERVAL_MS))
        }
    }

    // ---- Story 13: reminder-card + สถานะการเขียน/ความพร้อมเตือน ----
    val activeReminder by ReminderBus.active.collectAsState()
    val isDrawingInProgress by monthViewModel.isDrawingInProgress.collectAsState()
    val isReminderCardVisible = activeReminder != null && route == AppRoute.Month
    val currentReminderCardVisible by rememberUpdatedState(isReminderCardVisible)
    LaunchedEffect(isDrawingInProgress) {
        ReminderBus.setDrawingInProgress(isDrawingInProgress)
    }
    LaunchedEffect(monthViewModel) {
        ReminderBus.reminderUnavailable.collect { monthViewModel.setReminderUnavailable(it) }
    }

    // ---- Story 16: โหมดกลางคืน (CAP-8) ----
    var lastNightActivityElapsedMs by remember { mutableLongStateOf(clock.elapsedRealtimeMillis()) }
    var currentMinuteEpoch by remember { mutableLongStateOf(clock.epochMillis() / 60_000L) }
    var currentZoneId by remember { mutableStateOf(clock.zoneId()) }
    var isNightIdleReached by remember { mutableStateOf(false) }
    val recordNightActivity: () -> Unit = {
        lastNightActivityElapsedMs = currentClock.elapsedRealtimeMillis()
        isNightIdleReached = false
        currentMinuteEpoch = currentClock.epochMillis() / 60_000L
        currentZoneId = currentClock.zoneId()
    }
    LaunchedEffect(route) {
        // ออกจากหน้าอื่น (เช่น การตั้งค่า / ตั้งครั้งแรก) กลับมาหน้าเดือน → เริ่มนับไม่แตะ 5 นาทีใหม่ ไม่ตัดหน้าทันที
        recordNightActivity()
    }
    LaunchedEffect(route, nightModeSettings, resumeGeneration) {
        currentMinuteEpoch = currentClock.epochMillis() / 60_000L
        currentZoneId = currentClock.zoneId()
        isNightIdleReached =
            (currentClock.elapsedRealtimeMillis() - lastNightActivityElapsedMs).coerceAtLeast(0L) >=
                NightModeSettings.IDLE_REENTER_MS
        if (!nightModeSettings.enabled || route != AppRoute.Month) return@LaunchedEffect
        while (true) {
            delay(IDLE_POLL_INTERVAL_MS)
            val minKey = currentClock.epochMillis() / 60_000L
            if (minKey != currentMinuteEpoch) {
                currentMinuteEpoch = minKey
            }
            val zone = currentClock.zoneId()
            if (zone != currentZoneId) {
                currentZoneId = zone
            }
            val idleNow =
                (currentClock.elapsedRealtimeMillis() - lastNightActivityElapsedMs).coerceAtLeast(0L) >=
                    NightModeSettings.IDLE_REENTER_MS
            if (idleNow != isNightIdleReached) {
                isNightIdleReached = idleNow
            }
        }
    }
    val nowZoned = remember(currentMinuteEpoch, currentZoneId, resumeGeneration) {
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(currentClock.epochMillis()), currentZoneId)
    }
    val isNightScreenVisible = NightModeEvaluator.shouldShowNightScreen(
        settings = nightModeSettings,
        isOnMonthRoute = route == AppRoute.Month,
        isDrawingInProgress = isDrawingInProgress,
        hasActiveReminder = activeReminder != null,
        currentMinuteOfDay = nowZoned.hour * 60 + nowZoned.minute,
        nowElapsedMs = if (isNightIdleReached) {
            lastNightActivityElapsedMs + NightModeSettings.IDLE_REENTER_MS
        } else {
            lastNightActivityElapsedMs
        },
        lastActivityElapsedMs = lastNightActivityElapsedMs,
    )
    val currentNightScreenVisible by rememberUpdatedState(isNightScreenVisible)
    val currentOnNightDimChanged by rememberUpdatedState(onNightDimChanged)
    LaunchedEffect(isNightScreenVisible) {
        currentOnNightDimChanged(isNightScreenVisible)
    }
    DisposableEffect(Unit) {
        onDispose { currentOnNightDimChanged(false) }
    }
    // ออกจากการตั้งค่า (รวมแก้วันหยุด) → ตั้งเวลาเตือนใหม่ · Story 14: แก้ค่าการเตือนตั้งใหม่ทันทีอีกทางหนึ่ง
    val currentOnReschedule by rememberUpdatedState(onRequestReminderReschedule)
    var wasInSettings by remember { mutableStateOf(route is AppRoute.Settings) }
    LaunchedEffect(route) {
        val inSettings = route is AppRoute.Settings
        if (wasInSettings && !inSettings) currentOnReschedule("settings-exit")
        wasInSettings = inSettings
    }

    // Back บนหน้าเดือน (เมื่อไม่มี day-sheet) ไม่ทำอะไร (กันออกแอป)
    val monthUiState by monthViewModel.uiState.collectAsState()
    val backActivity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    BackHandler(enabled = route == AppRoute.Month && monthUiState.openedDayDate == null) {
        // ปฏิทินของเรา: ปุ่มย้อนกลับที่หน้าเดือน = ออกจากแอป (ยกเว้นตอนตั้งเป็นหน้าหลักของเครื่อง)
        if (!kioskController.isDefaultHomeLauncher()) backActivity?.finish()
    }
    BackHandler(enabled = route == AppRoute.FirstRun) {
        // ไม่ข้ามหน้าตั้งครั้งแรกด้วยปุ่ม Back
    }
    BackHandler(enabled = route == AppRoute.PinUnlock) {
        if (!isShowingRecoveryCode) {
            route = AppRoute.Month
        }
    }
    BackHandler(enabled = route is AppRoute.Settings) {
        if (isShowingRecoveryCode || pauseSettingsIdleTimer) return@BackHandler
        val current = route as? AppRoute.Settings ?: return@BackHandler
        route = current.subScreen.parent?.let { AppRoute.Settings(it) } ?: AppRoute.Month
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        // ปฏิทินของเรา: ใช้เต็มจอทั้งแนวตั้งและแนวนอน (ต้นฉบับบังคับกรอบ 16:10 + ขอบดำเมื่อจอแนวตั้ง)
        val frameModifier = Modifier.fillMaxSize()
        Box(
            modifier = frameModifier
                .semantics { testTagsAsResourceId = true }
                .pointerInput(route, showOnceSettingsHint) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val downOrUp = event.changes.any {
                                it.changedToDownIgnoreConsumed() || it.changedToUpIgnoreConsumed()
                            }
                            // แตะที่ปิด reminder-card หรือปลุก night-screen ไม่นับเป็นการแตะบนหน้าเดือนระหว่างกดลง
                            if (downOrUp && !currentReminderCardVisible && !currentNightScreenVisible) {
                                recordInteraction()
                                recordNightActivity()
                                if (route == AppRoute.Month && showOnceSettingsHint &&
                                    event.changes.any { it.changedToDownIgnoreConsumed() }
                                ) {
                                    showOnceSettingsHint = false
                                    settingsStore.setSettingsHintShown(true)
                                }
                            }
                        }
                    }
                },
        ) {
        CompositionLocalProvider(LocalDayNumberDisplaySettings provides dayNumberDisplaySettings) {
        when (val current = route) {
            AppRoute.FirstRun -> {
                FirstRunFlow(
                    clock = clock,
                    pinGate = pinGate,
                    settingsStore = settingsStore,
                    kioskController = kioskController,
                    isDefaultLauncher = isDefaultLauncher,
                    resumeGeneration = resumeGeneration,
                    reminderDevice = resolvedReminderDevice,
                    onCompleted = {
                        if (!settingsStore.isSettingsHintShown()) {
                            showOnceSettingsHint = true
                        }
                        route = AppRoute.Month
                    },
                )
            }

            AppRoute.Month -> {
                MonthScreen(
                    viewModel = monthViewModel,
                    themeStyle = themeStyle,
                    fullScreenHeightDp = fullScreenHeightDp,
                    reducedMotionOverride = reducedMotionOverride,
                    renderPathOverride = renderPathOverride,
                    clock = clock,
                    onRequestSettings = {
                        route = AppRoute.PinUnlock
                    },
                    settingsOnceHintText = if (showOnceSettingsHint) {
                        SETTINGS_ONCE_HINT_TEXT
                    } else {
                        null
                    },
                )
            }

            AppRoute.PinUnlock -> {
                PinUnlockScreen(
                    pinGate = pinGate,
                    themeStyle = themeStyle,
                    onShowingRecoveryCodeChanged = { isShowingRecoveryCode = it },
                    onUnlocked = {
                        isShowingRecoveryCode = false
                        route = AppRoute.Settings(SettingsSubScreen.MAIN)
                    },
                    onCancel = {
                        isShowingRecoveryCode = false
                        route = AppRoute.Month
                    },
                )
            }

            is AppRoute.Settings -> {
                SettingsFlow(
                    subScreen = current.subScreen,
                    showChineseCalendar = showChineseCalendar,
                    themeStyle = themeStyle,
                    kioskStatus = kioskStatus,
                    isDefaultLauncher = isDefaultLauncher,
                    resumeGeneration = resumeGeneration,
                    pinGate = pinGate,
                    kioskController = kioskController,
                    inkRepository = inkRepository,
                    backupService = resolvedBackupService,
                    onNavigateSubScreen = { nextSub ->
                        route = AppRoute.Settings(nextSub)
                    },
                    onExitToMonth = {
                        isShowingRecoveryCode = false
                        pauseSettingsIdleTimer = false
                        route = AppRoute.Month
                    },
                    onToggleShowChineseCalendar = { enabled ->
                        showChineseCalendar = enabled
                        settingsStore.saveShowChineseCalendar(enabled)
                        monthViewModel.setShowChineseCalendar(enabled)
                    },
                    onSelectThemeStyle = { selected ->
                        themeStyle = selected
                        settingsStore.saveThemeStyle(selected)
                    },
                    onRefreshHolidays = onRefreshHolidays,
                    onShowingRecoveryCodeChanged = { isShowingRecoveryCode = it },
                    onPauseIdleTimerChanged = { pauseSettingsIdleTimer = it },
                    onInkCleared = { monthViewModel.onAllInkCleared() },
                    holidayEditor = monthViewModel,
                    reminderSettingsStore = settingsStore,
                    reminderDevice = resolvedReminderDevice,
                    onRequestReminderReschedule = onRequestReminderReschedule,
                    nightModeSettings = nightModeSettings,
                    onUpdateNightModeSettings = { updated ->
                        val clean = updated.sanitized()
                        nightModeSettings = clean
                        settingsStore.saveNightModeSettings(clean)
                    },
                    dayNumberDisplaySettings = dayNumberDisplaySettings,
                    onUpdateDayNumberDisplaySettings = { updated ->
                        dayNumberDisplaySettings = updated
                        settingsStore.saveDayNumberDisplaySettings(updated)
                    },
                )
            }
        }
        }

        // โหมดกลางคืน (CAP-8): ทับหน้าเดือน/day-sheet/การ์ดวิธีใช้ แต่อยู่ใต้ reminder-card
        if (isNightScreenVisible) {
            NightModeOverlay(
                dateTime = nowZoned,
                onWake = recordNightActivity,
                fullScreenHeightDp = fullScreenHeightDp,
            )
        }

        // ชั้นบนสุด: reminder-card ทับหน้าเดือน/day-sheet/การ์ดวิธีใช้/night-screen (หน้าอื่นเล่นเสียงอย่างเดียว)
        val reminder = activeReminder
        if (reminder != null && isReminderCardVisible) {
            ReminderCardOverlay(
                reminder = reminder,
                onDismiss = {
                    // ผู้ใช้แตะปิดการ์ดเอง → กลับหน้าเดือนและเริ่มนับไม่แตะ 5 นาทีใหม่ (ส่วนการ์ดหมดเวลาเองจะกลับ night-screen ทันที)
                    recordNightActivity()
                    ReminderBus.dismiss()
                },
                themeStyle = themeStyle,
                fullScreenHeightDp = fullScreenHeightDp,
            )
        }
        }
    }
}

@Composable
private fun PinUnlockScreen(
    pinGate: PinGate,
    themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    onShowingRecoveryCodeChanged: (Boolean) -> Unit,
    onUnlocked: () -> Unit,
    onCancel: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(PinUnlockMode.VERIFY_PIN) }
    var entered by remember { mutableStateOf("") }
    var firstNewPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var lockoutSeconds by remember { mutableStateOf(pinGate.remainingLockoutSeconds()) }
    var newRecoveryCode by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { onShowingRecoveryCodeChanged(false) }
    }

    // ปุ่ม Back ฮาร์ดแวร์ในหน้าใส่รหัสกู้ กลับไปหน้าใส่ PIN (ตรงกับปุ่มบนจอ)
    BackHandler(enabled = mode == PinUnlockMode.VERIFY_RECOVERY) {
        mode = PinUnlockMode.VERIFY_PIN
        entered = ""
        errorMessage = null
    }
    BackHandler(enabled = mode == PinUnlockMode.SHOW_NEW_RECOVERY) {
        // ไม่ให้กด Back ข้ามรหัสกู้ที่แสดงครั้งเดียวโดยไม่ยืนยัน
    }

    // นับถอยหลังสถานะพักทุก 1 วินาที (รองรับทั้งเวลาจริงและ FakeAppClock)
    LaunchedEffect(lockoutSeconds > 0, mode) {
        while (true) {
            val remaining = pinGate.remainingLockoutSeconds()
            lockoutSeconds = remaining
            if (remaining <= 0) break
            delay(LOCKOUT_TICK_MS)
        }
    }

    CalendarTheme(themeStyle = themeStyle, lockFontScale = false) {
        val colors = LocalCalendarColors.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .displayCutoutPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            if (mode != PinUnlockMode.SHOW_NEW_RECOVERY) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            when (mode) {
                                PinUnlockMode.VERIFY_RECOVERY -> {
                                    mode = PinUnlockMode.VERIFY_PIN
                                    entered = ""
                                    errorMessage = null
                                }
                                else -> onCancel()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(2.dp, colors.navy),
                        modifier = Modifier
                            .heightIn(min = 52.dp)
                            .testTag(SettingsTags.PIN_PAD_BACK_BTN),
                    ) {
                        Text(
                            text = if (mode == PinUnlockMode.VERIFY_RECOVERY) "‹ กลับใส่ PIN" else "‹ กลับหน้าปฏิทิน",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = colors.navy,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                if (mode == PinUnlockMode.SHOW_NEW_RECOVERY) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 640.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = "ตั้ง PIN ใหม่แล้ว จดรหัสกู้ใหม่เก็บไว้",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = colors.navy,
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
                                onUnlocked()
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
                                text = "จดไว้แล้ว เข้าการตั้งค่า",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                            )
                        }
                    }
                } else {
                    val expectedLength = if (mode == PinUnlockMode.VERIFY_RECOVERY) {
                        Pbkdf2PinHasher.RECOVERY_CODE_LENGTH
                    } else {
                        Pbkdf2PinHasher.PIN_LENGTH
                    }
                    val title = when (mode) {
                        PinUnlockMode.VERIFY_PIN -> "ใส่ PIN 4 หลักเพื่อเข้าการตั้งค่า"
                        PinUnlockMode.VERIFY_RECOVERY -> "ใส่รหัสกู้ PIN 8 หลัก"
                        PinUnlockMode.RESET_PIN_FIRST -> "ตั้ง PIN ใหม่ 4 หลัก"
                        PinUnlockMode.RESET_PIN_CONFIRM -> "ใส่ PIN ใหม่อีกครั้งเพื่อยืนยัน"
                        PinUnlockMode.SHOW_NEW_RECOVERY -> ""
                    }
                    PinPad(
                        title = title,
                        enteredLength = entered.length,
                        expectedLength = expectedLength,
                        errorMessage = errorMessage,
                        lockoutSeconds = if (mode == PinUnlockMode.VERIFY_PIN || mode == PinUnlockMode.VERIFY_RECOVERY) {
                            lockoutSeconds
                        } else {
                            0
                        },
                        onForgotPin = if (mode == PinUnlockMode.VERIFY_PIN) {
                            {
                                mode = PinUnlockMode.VERIFY_RECOVERY
                                entered = ""
                                errorMessage = null
                                lockoutSeconds = pinGate.remainingLockoutSeconds()
                            }
                        } else {
                            null
                        },
                        onDigit = { digit ->
                            if (isBusy) return@PinPad
                            val effectiveLocked = (mode == PinUnlockMode.VERIFY_PIN || mode == PinUnlockMode.VERIFY_RECOVERY) &&
                                pinGate.remainingLockoutSeconds().also { lockoutSeconds = it } > 0
                            if (effectiveLocked) return@PinPad
                            if (entered.length >= expectedLength) return@PinPad

                            errorMessage = null
                            val next = entered + digit.toString()
                            if (next.length < expectedLength) {
                                entered = next
                                return@PinPad
                            }

                            when (mode) {
                                PinUnlockMode.VERIFY_PIN -> {
                                    isBusy = true
                                    entered = ""
                                    coroutineScope.launch {
                                        val res = withContext(Dispatchers.Default) { pinGate.verifyPin(next) }
                                        isBusy = false
                                        when (res) {
                                            PinVerifyResult.Success -> onUnlocked()
                                            is PinVerifyResult.WrongCode -> {
                                                errorMessage = "PIN ไม่ถูก ลองอีกครั้ง"
                                            }
                                            is PinVerifyResult.LockedOut -> {
                                                errorMessage = null
                                                lockoutSeconds = res.remainingSeconds
                                            }
                                        }
                                    }
                                }

                                PinUnlockMode.VERIFY_RECOVERY -> {
                                    isBusy = true
                                    entered = ""
                                    coroutineScope.launch {
                                        val res = withContext(Dispatchers.Default) { pinGate.verifyRecoveryCode(next) }
                                        isBusy = false
                                        when (res) {
                                            PinVerifyResult.Success -> {
                                                firstNewPin = ""
                                                errorMessage = null
                                                mode = PinUnlockMode.RESET_PIN_FIRST
                                            }
                                            is PinVerifyResult.WrongCode -> {
                                                errorMessage = "รหัสกู้ไม่ถูก ลองอีกครั้ง"
                                            }
                                            is PinVerifyResult.LockedOut -> {
                                                errorMessage = null
                                                lockoutSeconds = res.remainingSeconds
                                            }
                                        }
                                    }
                                }

                                PinUnlockMode.RESET_PIN_FIRST -> {
                                    firstNewPin = next
                                    entered = ""
                                    mode = PinUnlockMode.RESET_PIN_CONFIRM
                                }

                                PinUnlockMode.RESET_PIN_CONFIRM -> {
                                    if (next == firstNewPin) {
                                        isBusy = true
                                        firstNewPin = ""
                                        entered = ""
                                        errorMessage = null
                                        coroutineScope.launch {
                                            val recovery = withContext(Dispatchers.Default) {
                                                pinGate.setPinAndGenerateRecovery(next)
                                            }
                                            newRecoveryCode = recovery
                                            isBusy = false
                                            onShowingRecoveryCodeChanged(true)
                                            mode = PinUnlockMode.SHOW_NEW_RECOVERY
                                        }
                                    } else {
                                        firstNewPin = ""
                                        entered = ""
                                        errorMessage = "PIN สองครั้งไม่ตรงกัน ตั้งใหม่"
                                        mode = PinUnlockMode.RESET_PIN_FIRST
                                    }
                                }

                                PinUnlockMode.SHOW_NEW_RECOVERY -> Unit
                            }
                        },
                        onDelete = {
                            if (entered.isNotEmpty()) {
                                entered = entered.dropLast(1)
                            }
                        },
                    )
                }
            }
        }
    }
}

const val SETTINGS_ONCE_HINT_TEXT = "เข้าการตั้งค่า: แตะค้างชื่อเดือน 3 วินาที"
const val PIN_PAD_IDLE_TIMEOUT_MS = 30_000L
const val SETTINGS_IDLE_TIMEOUT_MS = 120_000L
private const val IDLE_POLL_INTERVAL_MS = 500L
private const val LOCKOUT_TICK_MS = 1_000L
