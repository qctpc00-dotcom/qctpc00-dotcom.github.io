package com.thaicalendar.desk.settings

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.backup.ExportResult
import com.thaicalendar.desk.backup.ImportPreviewResult
import com.thaicalendar.desk.backup.ImportResult
import com.thaicalendar.desk.backup.ResetPreviewResult
import com.thaicalendar.desk.backup.ResetResult
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.inkstore.StoreHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BackupSubScreen(
    inkRepository: InkRepository,
    backupService: BackupService,
    pinGate: PinGate? = null,
    onInkCleared: () -> Unit = {},
    onRequestReminderReschedule: (reason: String) -> Unit = {},
    onBusyChanged: (Boolean) -> Unit = {},
    onPauseIdleTimerChanged: (Boolean) -> Unit = {},
    onPinStepCancelHandlerChanged: ((() -> Unit)?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val storeHealth by inkRepository.health.collectAsState()

    var isBusy by remember { mutableStateOf(false) }
    var isSafPickerOpen by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<ImportPreviewResult.Ready?>(null) }
    var pendingReset by remember { mutableStateOf<ResetPreviewResult.Ready?>(null) }
    var resetPinTarget by remember { mutableStateOf<ResetPreviewResult.Ready?>(null) }
    var resetEnteredPin by remember { mutableStateOf("") }
    var resetPinError by remember { mutableStateOf<String?>(null) }
    var resetLockoutSeconds by remember { mutableStateOf(0) }

    val cancelResetPin: () -> Unit = {
        if (!isBusy) {
            resetPinTarget = null
            resetEnteredPin = ""
            resetPinError = null
        }
    }

    BackHandler(enabled = resetPinTarget != null && !isBusy) {
        cancelResetPin()
    }

    LaunchedEffect(resetPinTarget != null, resetLockoutSeconds > 0) {
        val gate = pinGate ?: return@LaunchedEffect
        if (resetPinTarget == null) return@LaunchedEffect
        while (true) {
            val remaining = gate.remainingLockoutSeconds()
            resetLockoutSeconds = remaining
            if (remaining <= 0) break
            delay(1_000L)
        }
    }

    LaunchedEffect(isBusy) {
        onBusyChanged(isBusy)
    }
    LaunchedEffect(isBusy, isSafPickerOpen, pendingImport, pendingReset, resetPinTarget) {
        onPauseIdleTimerChanged(
            isBusy ||
                isSafPickerOpen ||
                pendingImport != null ||
                pendingReset != null ||
                resetPinTarget != null,
        )
    }
    LaunchedEffect(resetPinTarget != null) {
        onPinStepCancelHandlerChanged(if (resetPinTarget != null) cancelResetPin else null)
    }
    DisposableEffect(Unit) {
        onDispose {
            onBusyChanged(false)
            onPauseIdleTimerChanged(false)
            onPinStepCancelHandlerChanged(null)
        }
    }

    val handleExportUri: (Uri?) -> Unit = { uri ->
        isSafPickerOpen = false
        if (uri != null && !isBusy) {
            isBusy = true
            statusMessage = null
            scope.launch {
                try {
                    when (val result = backupService.exportToUri(uri)) {
                        is ExportResult.Success -> {
                            isErrorStatus = false
                            val countText = BackupService.formatStrokeCount(result.visibleStrokeCount)
                            val suffix = formatStickerSuffix(result.stickerCount)
                            statusMessage = "ส่งออกลายมือ $countText เส้นแล้ว$suffix\nไฟล์: ${result.fileName}"
                        }
                        ExportResult.Failure -> {
                            isErrorStatus = true
                            statusMessage = "ส่งออกไม่สำเร็จ เลือกที่เก็บใหม่"
                        }
                    }
                } finally {
                    isBusy = false
                }
            }
        }
    }

    val handleImportUri: (Uri?) -> Unit = { uri ->
        isSafPickerOpen = false
        if (uri != null && !isBusy) {
            isBusy = true
            statusMessage = null
            scope.launch {
                try {
                    when (val preview = backupService.readPreview(uri)) {
                        is ImportPreviewResult.Ready -> {
                            pendingImport = preview
                        }
                        ImportPreviewResult.Empty -> {
                            isErrorStatus = false
                            statusMessage = "ไฟล์นี้ไม่มีลายมือ"
                        }
                        ImportPreviewResult.InvalidFile -> {
                            isErrorStatus = true
                            statusMessage = "เปิดไฟล์นี้ไม่ได้ ข้อมูลในเครื่องไม่เปลี่ยน"
                        }
                    }
                } finally {
                    isBusy = false
                }
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = handleExportUri,
    )

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = handleImportUri,
    )

    val activeResetPinTarget = resetPinTarget
    if (activeResetPinTarget != null && pinGate != null) {
        val resetSuffix = formatStickerSuffix(activeResetPinTarget.stickerCount)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .testTag(SettingsTags.BACKUP_ROOT),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PinPad(
                title = "ใส่ PIN 4 หลักเพื่อล้างลายมือทั้งหมด",
                subtitle = "จะล้างลายมือทั้งหมด ${BackupService.formatStrokeCount(activeResetPinTarget.visibleStrokeCount)} เส้น$resetSuffix ออกจากเครื่องนี้ถาวร ย้อนกลับไม่ได้",
                enteredLength = resetEnteredPin.length,
                expectedLength = Pbkdf2PinHasher.PIN_LENGTH,
                errorMessage = resetPinError,
                lockoutSeconds = resetLockoutSeconds,
                onDigit = { digit ->
                    if (isBusy) return@PinPad
                    val locked = pinGate.remainingLockoutSeconds().also { resetLockoutSeconds = it } > 0
                    if (locked) return@PinPad
                    if (resetEnteredPin.length >= Pbkdf2PinHasher.PIN_LENGTH) return@PinPad

                    resetPinError = null
                    val next = resetEnteredPin + digit.toString()
                    if (next.length < Pbkdf2PinHasher.PIN_LENGTH) {
                        resetEnteredPin = next
                        return@PinPad
                    }

                    isBusy = true
                    resetEnteredPin = ""
                    scope.launch {
                        try {
                            val verifyRes = withContext(Dispatchers.Default) {
                                pinGate.verifyPin(next)
                            }
                            when (verifyRes) {
                                PinVerifyResult.Success -> {
                                    when (backupService.resetAllInk()) {
                                        ResetResult.Success -> {
                                            resetPinTarget = null
                                            onInkCleared()
                                            onRequestReminderReschedule("backup-reset")
                                            isErrorStatus = false
                                            statusMessage = "ล้างลายมือทั้งหมดแล้ว"
                                        }
                                        ResetResult.Failure -> {
                                            resetPinTarget = null
                                            isErrorStatus = true
                                            statusMessage = "ล้างลายมือไม่สำเร็จ ลองใหม่อีกครั้ง"
                                        }
                                    }
                                }
                                is PinVerifyResult.WrongCode -> {
                                    resetPinError = "PIN ไม่ถูก ลองอีกครั้ง"
                                }
                                is PinVerifyResult.LockedOut -> {
                                    resetPinError = null
                                    resetLockoutSeconds = verifyRes.remainingSeconds
                                }
                            }
                        } finally {
                            isBusy = false
                        }
                    }
                },
                onDelete = {
                    if (!isBusy && resetEnteredPin.isNotEmpty()) {
                        resetEnteredPin = resetEnteredPin.dropLast(1)
                    }
                },
            )

            if (isBusy) {
                Row(
                    modifier = Modifier.testTag(SettingsTags.BACKUP_PROGRESS),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = CalendarColors.Navy,
                        strokeWidth = 3.dp,
                    )
                    Text(
                        text = "กำลังทำงาน...",
                        fontFamily = CalendarFonts.Sarabun,
                        fontSize = 18.sp,
                        color = CalendarColors.Navy,
                    )
                }
            }

            OutlinedButton(
                onClick = cancelResetPin,
                enabled = !isBusy,
                border = BorderStroke(2.dp, CalendarColors.Navy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .heightIn(min = 56.dp)
                    .testTag(SettingsTags.BACKUP_RESET_PIN_CANCEL_BTN),
            ) {
                Text(
                    text = "ยกเลิก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CalendarColors.Navy,
                )
            }
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SettingsTags.BACKUP_ROOT),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (storeHealth is StoreHealth.RecoveredFromCorruption) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CalendarColors.Selected, RoundedCornerShape(12.dp))
                    .border(2.dp, CalendarColors.Red, RoundedCornerShape(12.dp))
                    .padding(20.dp)
                    .testTag(SettingsTags.BACKUP_RECOVERY_NOTICE),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = CalendarColors.PrintInk,
                )
                Button(
                    onClick = {
                        if (isBusy) return@Button
                        isBusy = true
                        scope.launch {
                            try {
                                inkRepository.acknowledgeRecovery()
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = CalendarColors.Red),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .testTag(SettingsTags.BACKUP_ACK_RECOVERY_BTN),
                ) {
                    Text(
                        text = "รับทราบแล้ว",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CalendarColors.Paper,
                    )
                }
            }
        }

        Text(
            text = "ส่งออกลายมือทั้งหมดเป็นไฟล์สำรอง หรือนำเข้าไฟล์สำรองจากเครื่องอื่น การนำเข้าจะเพิ่มเฉพาะเส้นที่ยังไม่มี ของเดิมในเครื่องยังอยู่ครบ",
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 18.sp,
            color = CalendarColors.PrintInk,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Button(
                onClick = {
                    if (isBusy || isSafPickerOpen) return@Button
                    isSafPickerOpen = true
                    try {
                        createDocumentLauncher.launch(backupService.defaultExportFileName())
                    } catch (_: ActivityNotFoundException) {
                        isSafPickerOpen = false
                        isErrorStatus = true
                        statusMessage = "เปิดตัวเลือกไฟล์ไม่ได้"
                    }
                },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = CalendarColors.Navy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 60.dp)
                    .testTag(SettingsTags.BACKUP_EXPORT_BTN),
            ) {
                Text(
                    text = "ส่งออกไฟล์",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = CalendarColors.Paper,
                )
            }

            OutlinedButton(
                onClick = {
                    if (isBusy || isSafPickerOpen) return@OutlinedButton
                    isSafPickerOpen = true
                    try {
                        openDocumentLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*"))
                    } catch (_: ActivityNotFoundException) {
                        isSafPickerOpen = false
                        isErrorStatus = true
                        statusMessage = "เปิดตัวเลือกไฟล์ไม่ได้"
                    }
                },
                enabled = !isBusy,
                border = BorderStroke(2.dp, CalendarColors.Navy),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 60.dp)
                    .testTag(SettingsTags.BACKUP_IMPORT_BTN),
            ) {
                Text(
                    text = "นำเข้าไฟล์",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = CalendarColors.Navy,
                )
            }
        }

        if (isBusy) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(SettingsTags.BACKUP_PROGRESS),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = CalendarColors.Navy,
                    strokeWidth = 3.dp,
                )
                Text(
                    text = "กำลังทำงาน...",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 18.sp,
                    color = CalendarColors.Navy,
                )
            }
        }

        statusMessage?.let { msg ->
            Text(
                text = msg,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                color = if (isErrorStatus) CalendarColors.Red else CalendarColors.Navy,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = if (isErrorStatus) CalendarColors.Selected else CalendarColors.Paper,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = if (isErrorStatus) CalendarColors.Red else CalendarColors.GridLine,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .padding(16.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(SettingsTags.BACKUP_STATUS_TEXT),
            )
        }

        if (pinGate != null) {
            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(thickness = 1.dp, color = CalendarColors.GridLine)
            Text(
                text = "หากต้องการเริ่มใช้ปฏิทินใหม่ทั้งเครื่อง สามารถล้างลายมือทั้งหมดออกจากเครื่องนี้ได้ แนะนำให้ส่งออกไฟล์สำรองเก็บไว้ก่อน (PIN และการตั้งค่าวันหยุดยังอยู่ครบ)",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 17.sp,
                color = CalendarColors.PrintInk,
            )
            OutlinedButton(
                onClick = {
                    if (isBusy || isSafPickerOpen) return@OutlinedButton
                    isBusy = true
                    statusMessage = null
                    scope.launch {
                        try {
                            when (val preview = backupService.prepareResetPreview()) {
                                is ResetPreviewResult.Ready -> {
                                    pendingReset = preview
                                }
                                ResetPreviewResult.Empty -> {
                                    isErrorStatus = false
                                    statusMessage = "ไม่มีลายมือในเครื่อง"
                                }
                                ResetPreviewResult.Failure -> {
                                    isErrorStatus = true
                                    statusMessage = "ล้างลายมือไม่สำเร็จ ลองใหม่อีกครั้ง"
                                }
                            }
                        } finally {
                            isBusy = false
                        }
                    }
                },
                enabled = !isBusy,
                border = BorderStroke(2.dp, CalendarColors.Red),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .testTag(SettingsTags.BACKUP_RESET_BTN),
            ) {
                Text(
                    text = "ล้างลายมือทั้งหมด",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = CalendarColors.Red,
                )
            }
        }
    }

    pendingReset?.let { target ->
        val resetSuffix = formatStickerSuffix(target.stickerCount)
        AlertDialog(
            onDismissRequest = {
                if (!isBusy) pendingReset = null
            },
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(SettingsTags.BACKUP_RESET_DIALOG),
            title = {
                Text(
                    text = "ยืนยันล้างลายมือทั้งหมด",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = CalendarColors.Red,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "จะล้างลายมือทั้งหมด ${BackupService.formatStrokeCount(target.visibleStrokeCount)} เส้น$resetSuffix ออกจากเครื่องนี้ถาวร ย้อนกลับไม่ได้ แนะนำให้ส่งออกไฟล์สำรองเก็บไว้ก่อน",
                        fontFamily = CalendarFonts.Sarabun,
                        fontSize = 18.sp,
                        color = CalendarColors.PrintInk,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isBusy || pinGate == null) return@Button
                        resetPinTarget = target
                        pendingReset = null
                        resetEnteredPin = ""
                        resetPinError = null
                        resetLockoutSeconds = pinGate.remainingLockoutSeconds()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CalendarColors.Red),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(SettingsTags.BACKUP_RESET_PROCEED_PIN_BTN),
                ) {
                    Text(
                        text = "ใส่ PIN เพื่อล้าง",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CalendarColors.Paper,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingReset = null },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(SettingsTags.BACKUP_RESET_CANCEL_BTN),
                ) {
                    Text(
                        text = "ยกเลิก",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CalendarColors.Navy,
                    )
                }
            },
        )
    }

    pendingImport?.let { preview ->
        AlertDialog(
            onDismissRequest = {
                if (!isBusy) pendingImport = null
            },
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(SettingsTags.BACKUP_IMPORT_DIALOG),
            title = {
                Text(
                    text = "ยืนยันนำเข้าไฟล์ลายมือ",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = CalendarColors.Navy,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (preview.fileName.isNotBlank()) {
                        Text(
                            text = "ไฟล์: ${preview.fileName}",
                            fontFamily = CalendarFonts.Sarabun,
                            fontSize = 17.sp,
                            color = CalendarColors.PrintInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (preview.dateRangeThai.isNotBlank()) {
                        Text(
                            text = "ช่วงเดือน: ${preview.dateRangeThai}",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = CalendarColors.PrintInk,
                        )
                    }
                    Text(
                        text = "จำนวนลายมือในไฟล์: ${BackupService.formatStrokeCount(preview.strokeCount)} เส้น${formatStickerSuffix(preview.stickerCount)}",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CalendarColors.PrintInk,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "การนำเข้าจะเพิ่มเฉพาะเส้นที่ยังไม่มี ของเดิมในเครื่องยังอยู่ครบ",
                        fontFamily = CalendarFonts.Sarabun,
                        fontSize = 17.sp,
                        color = CalendarColors.PrintInk,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isBusy) return@Button
                        val batchToImport = preview.batch
                        pendingImport = null
                        statusMessage = null
                        isBusy = true
                        scope.launch {
                            try {
                                when (val result = backupService.importBatch(batchToImport)) {
                                    is ImportResult.Success -> {
                                        onRequestReminderReschedule("backup-import")
                                        isErrorStatus = false
                                        val insertedText = BackupService.formatStrokeCount(result.insertedStrokes)
                                        val suffix = formatStickerSuffix(result.insertedStickers)
                                        statusMessage = "เพิ่มลายมือ $insertedText เส้น ของเดิมยังอยู่ครบ$suffix"
                                    }
                                    ImportResult.Failure -> {
                                        isErrorStatus = true
                                        statusMessage = "นำเข้าไม่สำเร็จ ข้อมูลในเครื่องไม่เปลี่ยน"
                                    }
                                }
                            } finally {
                                isBusy = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CalendarColors.Navy),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(SettingsTags.BACKUP_IMPORT_CONFIRM_BTN),
                ) {
                    Text(
                        text = "นำเข้า",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CalendarColors.Paper,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingImport = null },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(SettingsTags.BACKUP_IMPORT_CANCEL_BTN),
                ) {
                    Text(
                        text = "ยกเลิก",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CalendarColors.Navy,
                    )
                }
            },
        )
    }
}

private fun formatStickerSuffix(stickerCount: Int): String =
    if (stickerCount > 0) {
        " · สติ๊กเกอร์ ${BackupService.formatStrokeCount(stickerCount)} รายการ"
    } else {
        ""
    }
