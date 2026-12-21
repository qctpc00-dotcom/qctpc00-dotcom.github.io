package com.thaicalendar.desk.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.desk.month.HolidayEditResult
import com.thaicalendar.desk.month.HolidayEditor
import com.thaicalendar.desk.month.HolidayEditorRow
import com.thaicalendar.desk.month.HolidayEditorRowStatus
import com.thaicalendar.desk.month.HolidayEditorRows
import com.thaicalendar.desk.month.HolidayEditorYear
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarFonts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** โหมดของหน้าย่อย "วันหยุด" */
private sealed interface HolidayEditorMode {
    data object List : HolidayEditorMode
    data class PickDate(val initialMonth: YearMonth) : HolidayEditorMode
    data class Form(val date: LocalDate, val existing: HolidayEditorRow?) : HolidayEditorMode
}

private enum class ConfirmKind { DISABLE, DELETE }

/**
 * Story 9 improve: หน้าย่อย "วันหยุด" (อยู่หลัง PIN)
 * - รายการวันหยุดทีละปี (‹ › เปลี่ยนปี) รวมข้อมูลกลางและที่เพิ่มเอง วันที่ปิดอยู่แสดงจาง
 * - "+ เพิ่มวันหยุด" → ปฏิทินเดือนเล็กเลือกวัน → ฟอร์มชื่ออย่างเดียว
 * - แตะแถว → ฟอร์มแก้ + ปิด / ใช้ค่าเดิม / ลบ (ปิดหรือลบต้องยืนยัน)
 * - ปุ่ม "ดึงข้อมูลวันหยุดใหม่" อยู่ท้ายรายการเหมือนเดิม
 */
@Composable
internal fun HolidayEditorSection(
    editor: HolidayEditor,
    refreshContent: @Composable (onRefreshed: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val today = remember(editor) { editor.holidayEditorToday() }
    var year by rememberSaveable { mutableIntStateOf(today.year) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var yearData by remember { mutableStateOf<HolidayEditorYear?>(null) }
    var mode by remember { mutableStateOf<HolidayEditorMode>(HolidayEditorMode.List) }
    var lookingUp by remember { mutableStateOf(false) }

    LaunchedEffect(year, reloadKey) {
        yearData = try {
            editor.holidayEditorYear(year)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            HolidayEditorYear(gregorianYear = year, rows = emptyList(), hasBaseData = false)
        }
    }

    // กลับรายการทุกครั้งให้โหลดใหม่ (เผื่อการเขียนจบหลังผู้ใช้กดกลับ)
    fun backToList() {
        reloadKey++
        mode = HolidayEditorMode.List
    }

    BackHandler(enabled = mode != HolidayEditorMode.List) { backToList() }

    when (val current = mode) {
        HolidayEditorMode.List -> HolidayListView(
            year = year,
            data = yearData?.takeIf { it.gregorianYear == year },
            onPrevYear = { year -= 1 },
            onNextYear = { year += 1 },
            onAdd = {
                val start = if (year == today.year) YearMonth.from(today) else YearMonth.of(year, 1)
                mode = HolidayEditorMode.PickDate(start)
            },
            onRowClick = { row -> mode = HolidayEditorMode.Form(row.date, row) },
            refreshContent = { refreshContent { reloadKey++ } },
        )

        is HolidayEditorMode.PickDate -> HolidayDatePicker(
            initialMonth = current.initialMonth,
            today = today,
            onPick = onPick@{ date ->
                if (lookingUp) return@onPick
                lookingUp = true
                scope.launch {
                    val lookup = try {
                        Result.success(editor.holidayEditorYear(date.year).rows.firstOrNull { it.date == date })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    } finally {
                        lookingUp = false
                    }
                    // ผู้ใช้กดยกเลิก/กลับระหว่างค้น → ไม่เปิดฟอร์ม; ค้นไม่สำเร็จ → อยู่หน้าเลือกวันต่อ (กันเขียนทับวันหยุดเดิม)
                    if (mode === current && lookup.isSuccess) {
                        mode = HolidayEditorMode.Form(date, lookup.getOrNull())
                    }
                }
            },
            onCancel = { backToList() },
        )

        is HolidayEditorMode.Form -> HolidayForm(
            date = current.date,
            existing = current.existing,
            editor = editor,
            onDone = { date ->
                year = date.year
                backToList()
            },
            onCancel = { backToList() },
        )
    }
}

@Composable
private fun HolidayListView(
    year: Int,
    data: HolidayEditorYear?,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
    onAdd: () -> Unit,
    onRowClick: (HolidayEditorRow) -> Unit,
    refreshContent: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArrowButton(text = "‹", tag = SettingsTags.HOLIDAYS_PREV_YEAR, onClick = onPrevYear)
            Text(
                text = HolidayEditorRows.thaiYearTitle(year),
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = CalendarColors.Navy,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .testTag(SettingsTags.HOLIDAYS_YEAR_TITLE),
            )
            ArrowButton(text = "›", tag = SettingsTags.HOLIDAYS_NEXT_YEAR, onClick = onNextYear)
        }

        Button(
            onClick = onAdd,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CalendarColors.Red,
                contentColor = CalendarColors.Paper,
            ),
            modifier = Modifier
                .heightIn(min = 64.dp)
                .testTag(SettingsTags.HOLIDAYS_ADD_BTN),
        ) {
            Text(
                text = "+ เพิ่มวันหยุด",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
            )
        }

        if (data != null) {
            if (!data.hasBaseData) {
                Text(
                    text = HolidayEditorRows.missingYearText(year),
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 20.sp,
                    color = CalendarColors.PrintInk,
                    modifier = Modifier.testTag(SettingsTags.HOLIDAYS_EMPTY_TEXT),
                )
            }
            HorizontalDivider(thickness = 1.dp, color = CalendarColors.GridLine)
            Column(modifier = Modifier.fillMaxWidth()) {
                for (row in data.rows) {
                    HolidayRowItem(row = row, onClick = { onRowClick(row) })
                    HorizontalDivider(thickness = 1.dp, color = CalendarColors.GridLine)
                }
            }
        }

        refreshContent()
    }
}

@Composable
private fun HolidayRowItem(row: HolidayEditorRow, onClick: () -> Unit) {
    val disabled = row.status == HolidayEditorRowStatus.DISABLED
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag(SettingsTags.holidayRow(row.date))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp)
            .alpha(if (disabled) 0.45f else 1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = HolidayEditorRows.thaiShortDate(row.date),
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = if (disabled) CalendarColors.PrintInk else CalendarColors.Red,
            modifier = Modifier.widthIn(min = 120.dp),
        )
        Text(
            text = row.name,
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 20.sp,
            color = CalendarColors.PrintInk,
            modifier = Modifier.weight(1f),
        )
        val badge = when (row.status) {
            HolidayEditorRowStatus.DISABLED -> "ปิดอยู่"
            HolidayEditorRowStatus.EDITED, HolidayEditorRowStatus.USER_ADDED -> "แก้เอง"
            HolidayEditorRowStatus.BASE -> null
        }
        if (badge != null) {
            Text(
                text = badge,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = CalendarColors.Navy,
                modifier = Modifier
                    .border(1.dp, CalendarColors.Navy, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag(SettingsTags.holidayRowBadge(row.date)),
            )
        }
        Text(
            text = "›",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = CalendarColors.Red,
        )
    }
}

@Composable
private fun ArrowButton(text: String, tag: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(2.dp, CalendarColors.Navy),
        modifier = Modifier
            .heightIn(min = 56.dp)
            .widthIn(min = 72.dp)
            .testTag(tag),
    ) {
        Text(
            text = text,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = CalendarColors.Navy,
        )
    }
}

private val PICKER_WEEKDAYS = listOf(
    DayOfWeek.SUNDAY to "อา",
    DayOfWeek.MONDAY to "จ",
    DayOfWeek.TUESDAY to "อ",
    DayOfWeek.WEDNESDAY to "พ",
    DayOfWeek.THURSDAY to "พฤ",
    DayOfWeek.FRIDAY to "ศ",
    DayOfWeek.SATURDAY to "ส",
)

/** ปฏิทินเดือนเล็กสำหรับเลือกวัน (‹ › เปลี่ยนเดือน แตะวันเพื่อเลือก ไม่ต้องพิมพ์ตัวเลข) */
@Composable
private fun HolidayDatePicker(
    initialMonth: YearMonth,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
    onCancel: () -> Unit,
) {
    var month by remember(initialMonth) { mutableStateOf(initialMonth) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(SettingsTags.DATE_PICKER),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "เลือกวันที่จะเป็นวันหยุด",
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 20.sp,
            color = CalendarColors.PrintInk,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ArrowButton(text = "‹", tag = SettingsTags.DATE_PICKER_PREV) { month = month.minusMonths(1) }
            Text(
                text = "${ThaiText.thaiMonthFull(month.month)} ${ThaiText.toThaiDigits(month.year + HolidayEditorRows.BE_YEAR_OFFSET)}",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                color = CalendarColors.Navy,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .testTag(SettingsTags.DATE_PICKER_TITLE),
            )
            ArrowButton(text = "›", tag = SettingsTags.DATE_PICKER_NEXT) { month = month.plusMonths(1) }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            for ((dow, label) in PICKER_WEEKDAYS) {
                Text(
                    text = label,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = if (dow == DayOfWeek.SUNDAY) CalendarColors.Red else CalendarColors.Navy,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        val lead = month.atDay(1).dayOfWeek.value % 7
        val days = month.lengthOfMonth()
        val rows = (lead + days + 6) / 7
        for (r in 0 until rows) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 7) {
                    val dayNumber = r * 7 + c - lead + 1
                    if (dayNumber in 1..days) {
                        val date = month.atDay(dayNumber)
                        val isToday = date == today
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .then(
                                    if (isToday) {
                                        Modifier.border(2.dp, CalendarColors.Red, RoundedCornerShape(10.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .background(CalendarColors.PaperEmpty, RoundedCornerShape(10.dp))
                                .testTag(if (isToday) SettingsTags.DATE_PICKER_TODAY else SettingsTags.datePickerDay(date))
                                .clickable(role = Role.Button) { onPick(date) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dayNumber.toString(),
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                color = if (date.dayOfWeek == DayOfWeek.SUNDAY) CalendarColors.Red else CalendarColors.Navy,
                            )
                        }
                    } else {
                        Box(modifier = Modifier.weight(1f).heightIn(min = 56.dp))
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(2.dp, CalendarColors.Navy),
            modifier = Modifier
                .heightIn(min = 64.dp)
                .testTag(SettingsTags.DATE_PICKER_CANCEL),
        ) {
            Text(
                text = "ยกเลิก",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = CalendarColors.Navy,
            )
        }
    }
}

/** ฟอร์มเพิ่ม/แก้วันหยุด: ชื่อ (≤ 40 ตัวอักษร) อย่างเดียว (ธงราชการ/ธนาคารคงเดิมของแถว, เพิ่มใหม่ = ทั้งสอง) + ปุ่มตามสถานะแถว */
@Composable
private fun HolidayForm(
    date: LocalDate,
    existing: HolidayEditorRow?,
    editor: HolidayEditor,
    onDone: (LocalDate) -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(date) { mutableStateOf(existing?.name.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<ConfirmKind?>(null) }
    val validation = HolidayEditorRows.validate(name)

    fun run(action: suspend () -> HolidayEditResult) {
        if (busy) return
        busy = true
        errorMessage = null
        scope.launch {
            val result = try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                HolidayEditResult.Failure(e.message)
            }
            busy = false
            when (result) {
                HolidayEditResult.Success -> onDone(date)
                is HolidayEditResult.Invalid -> errorMessage = result.reason
                is HolidayEditResult.Failure -> errorMessage = HolidayEditorRows.ERROR_WRITE_FAILED
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(SettingsTags.HOLIDAY_FORM),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (existing == null) "เพิ่มวันหยุด" else "แก้วันหยุด",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = CalendarColors.Navy,
        )
        Text(
            text = "วัน${ThaiText.thaiWeekdayFull(date.dayOfWeek)}ที่ ${ThaiText.toThaiDigits(date.dayOfMonth)} " +
                "${ThaiText.thaiMonthFull(date.month)} ${ThaiText.toThaiDigits(date.year + HolidayEditorRows.BE_YEAR_OFFSET)}",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            color = CalendarColors.Red,
            modifier = Modifier.testTag(SettingsTags.HOLIDAY_FORM_DATE),
        )
        if (existing?.status == HolidayEditorRowStatus.DISABLED) {
            Text(
                text = "วันหยุดนี้ปิดอยู่ กด \"ใช้ค่าเดิม\" เพื่อเปิดกลับ",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = CalendarColors.PrintInk,
            )
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(HolidayEditorRows.MAX_NAME_LENGTH) },
            label = { Text("ชื่อวันหยุด", fontFamily = CalendarFonts.Sarabun, fontSize = 18.sp) },
            singleLine = true,
            textStyle = TextStyle(fontFamily = CalendarFonts.Sarabun, fontSize = 22.sp, color = CalendarColors.PrintInk),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CalendarColors.Navy,
                unfocusedBorderColor = CalendarColors.GridLine,
                focusedLabelColor = CalendarColors.Navy,
                cursorColor = CalendarColors.Navy,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(SettingsTags.HOLIDAY_FORM_NAME),
        )
        if (validation != null) {
            Text(
                text = validation,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = CalendarColors.Red,
                modifier = Modifier.testTag(SettingsTags.HOLIDAY_FORM_HINT),
            )
        }

        if (errorMessage != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CalendarColors.Selected, RoundedCornerShape(12.dp))
                    .border(1.dp, CalendarColors.Red, RoundedCornerShape(12.dp))
                    .padding(16.dp),
            ) {
                Text(
                    text = errorMessage.orEmpty(),
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    color = CalendarColors.PrintInk,
                    modifier = Modifier.testTag(SettingsTags.HOLIDAY_FORM_ERROR),
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(
                onClick = {
                    val unchanged = existing != null && name.trim() == existing.name
                    if (unchanged) onCancel() else run { editor.upsertHoliday(date, name, existing?.gov ?: true, existing?.bank ?: true) }
                },
                // วันที่ปิดอยู่เปิดกลับได้ทาง "ใช้ค่าเดิม" เท่านั้น (ไม่ให้ "ตกลง" เปิดกลับเงียบๆ)
                enabled = validation == null && !busy && existing?.status != HolidayEditorRowStatus.DISABLED,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CalendarColors.Red,
                    contentColor = CalendarColors.Paper,
                ),
                modifier = Modifier
                    .heightIn(min = 64.dp)
                    .widthIn(min = 140.dp)
                    .testTag(SettingsTags.HOLIDAY_FORM_OK),
            ) {
                Text("ตกลง", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            }
            OutlinedButton(
                onClick = onCancel,
                enabled = !busy,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(2.dp, CalendarColors.Navy),
                modifier = Modifier
                    .heightIn(min = 64.dp)
                    .widthIn(min = 140.dp)
                    .testTag(SettingsTags.HOLIDAY_FORM_CANCEL),
            ) {
                Text(
                    "ยกเลิก",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = CalendarColors.Navy,
                )
            }
        }

        if (existing != null) {
            HorizontalDivider(thickness = 1.dp, color = CalendarColors.GridLine)
            when {
                existing.canDisable -> SecondaryAction("ปิดวันหยุดนี้", SettingsTags.HOLIDAY_FORM_DISABLE, busy) {
                    confirm = ConfirmKind.DISABLE
                }
                existing.canResetToBase -> SecondaryAction("ใช้ค่าเดิม", SettingsTags.HOLIDAY_FORM_RESET, busy) {
                    run { editor.resetHoliday(date) }
                }
                existing.canDelete -> SecondaryAction("ลบวันหยุดนี้", SettingsTags.HOLIDAY_FORM_DELETE, busy) {
                    confirm = ConfirmKind.DELETE
                }
            }
        }
    }

    val kind = confirm
    if (kind != null) {
        val shortDate = HolidayEditorRows.thaiShortDate(date)
        AlertDialog(
            onDismissRequest = { confirm = null },
            // dialog อยู่คนละหน้าต่าง ต้องเปิด testTagsAsResourceId เองให้ Maestro เห็น id
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(SettingsTags.HOLIDAY_CONFIRM_DIALOG),
            title = {
                Text(
                    text = if (kind == ConfirmKind.DISABLE) "ปิดวันหยุดนี้ไหม" else "ลบวันหยุดนี้ไหม",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = CalendarColors.Navy,
                )
            },
            text = {
                Text(
                    text = if (kind == ConfirmKind.DISABLE) {
                        "$shortDate จะไม่เป็นวันหยุดบนปฏิทิน กด \"ใช้ค่าเดิม\" เพื่อเปิดกลับได้ภายหลัง"
                    } else {
                        "$shortDate จะไม่เป็นวันหยุดบนปฏิทินอีก"
                    },
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 20.sp,
                    color = CalendarColors.PrintInk,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = null
                        if (kind == ConfirmKind.DISABLE) {
                            run { editor.disableHoliday(date) }
                        } else {
                            run { editor.resetHoliday(date) }
                        }
                    },
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .testTag(SettingsTags.HOLIDAY_CONFIRM_OK),
                ) {
                    Text(
                        text = if (kind == ConfirmKind.DISABLE) "ปิดวันหยุด" else "ลบ",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = CalendarColors.Red,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirm = null },
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .testTag(SettingsTags.HOLIDAY_CONFIRM_CANCEL),
                ) {
                    Text(
                        text = "ยกเลิก",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = CalendarColors.Navy,
                    )
                }
            },
            containerColor = CalendarColors.Paper,
        )
    }
}

@Composable
private fun SecondaryAction(label: String, tag: String, busy: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = !busy,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(2.dp, CalendarColors.Red),
        modifier = Modifier
            .heightIn(min = 64.dp)
            .testTag(tag),
    ) {
        Text(
            text = label,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = CalendarColors.Red,
        )
    }
}
