package com.thaicalendar.desk.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.PenToolIcon
import java.time.LocalDate
import kotlin.math.abs

/**
 * ส่วนเสริมหน้าเดือนของ "ปฏิทินของเรา":
 * - ปุ่มรายการวันสำคัญบนแถบหัว + หน้าต่างรายการ
 * - โหมดดู (พับแถบเครื่องมือ): ปัดซ้าย-ขวาบนตารางเปลี่ยนเดือน แตะช่องเปิดหน้าขยายวัน
 * - ปุ่มพับ/กางแถบเครื่องมือ
 */

/** ตัวเปิดหน้าการตั้งค่า (ผ่านรหัส PIN เหมือนกดค้างที่ชื่อเดือน) */
val LocalOpenSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

/** ตัวเปิดหน้าต่างรายการวันสำคัญ (null = ไม่แสดงปุ่มบนแถบหัว) */
val LocalOpenMonthEvents = staticCompositionLocalOf<(() -> Unit)?> { null }

/** ปุ่มกลมรูปรายการ ข้างปุ่ม "?" บนแถบหัวเดือน */
@Composable
internal fun EventsHeaderButton(onClick: () -> Unit) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    Box(
        modifier = Modifier
            .size(metrics.helpButtonTarget)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "วันสำคัญของเดือนนี้"
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(metrics.helpButtonSize)
                .clip(CircleShape)
                .background(colors.navy),
            contentAlignment = Alignment.Center,
        ) {
            ListGlyph(color = colors.paper, modifier = Modifier.size(metrics.helpButtonSize * 0.5f))
        }
    }
}

@Composable
private fun ListGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = h * 0.13f
        for (i in 0..2) {
            val y = h * (0.18f + 0.32f * i)
            drawCircle(color, radius = stroke * 0.75f, center = Offset(w * 0.1f, y))
            drawLine(color, Offset(w * 0.32f, y), Offset(w * 0.98f, y), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

/** หนึ่งแถวในรายการวันสำคัญ */
internal data class MonthEventRow(
    val date: LocalDate,
    val dayNumber: String,
    val weekday: String,
    val isRedDay: Boolean,
    val lines: List<Pair<String, Boolean>>, // ข้อความ, เป็นสีแดงไหม
)

internal fun buildMonthEventRows(state: MonthUiState): List<MonthEventRow> =
    state.cells.filterIsInstance<MonthCellUiModel.Day>().mapNotNull { cell ->
        val lines = ArrayList<Pair<String, Boolean>>()
        cell.fullHolidayName?.let { lines += it.trim() to cell.isFullHolidayRed }
        if (cell.isWanPhra) lines += ("วันพระ" + (cell.lunarFullText?.let { " · $it" } ?: "")) to false
        cell.stickers.forEach { lines += it.labelThai to false }
        TextNotes.get(cell.date)?.let { lines += ("✎ " + it.lineSequence().first()) to false }
        val lucky = cell.luckyNumbers
        LotteryDates.labelFor(cell.date)?.let { label ->
            lines += (label + if (lucky != null && LotteryDates.isDrawDay(cell.date)) " · เลขมงคล ${lucky.twoDigit} / ${lucky.threeDigit}" else "") to false
        }
        if (lines.isEmpty()) {
            null
        } else {
            MonthEventRow(
                date = cell.date,
                dayNumber = cell.dayNumberText,
                weekday = cell.weekdayFullText,
                isRedDay = cell.numberTone == DayNumberTone.HOLIDAY_OR_SUNDAY_RED,
                lines = lines,
            )
        }
    }

/** หน้าต่างรายการวันหยุด วันพระ และสติ๊กเกอร์ของเดือนที่ดูอยู่ — แตะแถวเพื่อเปิดหน้าขยายวัน */
@Composable
internal fun MonthEventsDialog(
    state: MonthUiState,
    onDismiss: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenSearchResult: (LocalDate) -> Unit = onOpenDay,
) {
    val colors = LocalCalendarColors.current
    val rows = buildMonthEventRows(state)
    var query by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    val results = androidx.compose.runtime.remember(query) { TextNotes.search(query) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.paper),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.navy)
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "วันสำคัญ",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = colors.paper.copy(alpha = 0.85f),
                    )
                    Text(
                        text = state.thaiMonthYearTitle,
                        fontFamily = CalendarFonts.Kanit,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        color = colors.paper,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .semantics { contentDescription = "ปิด" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✕", fontSize = 24.sp, color = colors.paper, fontWeight = FontWeight.Bold)
                }
            }
            UpdateBanner()
            NotesSearchField(query = query, onQueryChange = { query = it })
            if (query.isNotBlank()) {
                NotesSearchResults(results = results, onPick = onOpenSearchResult)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 8.dp),
                ) {
                    item(key = "sound") { ReminderSoundToggle() }
                    item(key = "dark") { DarkModeToggle() }
                    item(key = "backup") { NotesBackupRow() }
                    item(key = "settings") { SettingsMenuButton() }
                    item(key = "widget") { WidgetPinButton() }
                    item(key = "exit") { ExitAppButton() }
                    if (rows.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = "เดือนนี้ไม่มีวันหยุด วันพระ หรือสติ๊กเกอร์",
                                fontFamily = CalendarFonts.Sarabun,
                                fontSize = 18.sp,
                                color = colors.printInk,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                    items(rows, key = { it.date.toEpochDay() }) { row ->
                        EventRowItem(row = row, onClick = { onOpenDay(row.date) })
                    }
                }
            }
        }
    }
}

@Composable
private fun EventRowItem(row: MonthEventRow, onClick: () -> Unit) {
    val colors = LocalCalendarColors.current
    val accent = if (row.isRedDay) colors.red else colors.navy
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .width(72.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.10f))
                .border(1.5.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = row.dayNumber,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 30.sp,
                color = accent,
            )
            Text(
                text = shortThaiWeekday(row.date),
                softWrap = false,
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                lineHeight = 15.sp,
                color = accent,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            row.lines.forEach { (text, red) ->
                Text(
                    text = text,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = if (red) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    color = if (red) colors.red else colors.printInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * โหมดดู: ชั้นโปร่งใสทับตาราง — ปัดซ้าย/ขวาเปลี่ยนเดือน แตะช่องวันเปิดหน้าขยายวัน
 * (ใช้ตอนพับแถบเครื่องมือ จึงไม่ชนกับการเขียนด้วยนิ้ว)
 */
internal fun Modifier.viewModeGestures(
    cells: List<MonthCellUiModel>,
    rowCount: Int,
    gridSize: () -> IntSize,
    cellGapPx: Float,
    swipeThresholdPx: Float,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onInteract: () -> Unit,
): Modifier = this.pointerInput(cells, rowCount, cellGapPx, swipeThresholdPx) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        onInteract()
        var dx = 0f
        var dy = 0f
        var moved = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val delta = change.positionChange()
            dx += delta.x
            dy += delta.y
            if (abs(dx) > viewConfiguration.touchSlop || abs(dy) > viewConfiguration.touchSlop) moved = true
            change.consume()
            if (!change.pressed) break
        }
        if (moved) {
            if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.2f) {
                if (dx < 0) onNext() else onPrevious()
            }
        } else {
            val size = gridSize()
            if (size.width > 0 && size.height > 0 && rowCount > 0) {
                val cellW = (size.width - cellGapPx * 6f) / 7f
                val cellH = (size.height - cellGapPx * (rowCount - 1)) / rowCount
                val col = (down.position.x / (cellW + cellGapPx)).toInt().coerceIn(0, 6)
                val row = (down.position.y / (cellH + cellGapPx)).toInt().coerceIn(0, rowCount - 1)
                val cell = cells.getOrNull(row * 7 + col)
                if (cell is MonthCellUiModel.Day) onOpenDay(cell.date)
            }
        }
    }
}

/** ปุ่มเล็กบนแถบเครื่องมือ สำหรับพับเก็บแถบ */
@Composable
internal fun RailCollapseButton(horizontal: Boolean, onClick: () -> Unit) {
    val colors = LocalCalendarColors.current
    val currentOnClick by rememberUpdatedState(onClick)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(colors.paperEmpty)
            .clickable { currentOnClick() }
            .semantics {
                contentDescription = "ซ่อนแถบเครื่องมือ (โหมดดู ปัดเปลี่ยนเดือนได้)"
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (horizontal) "⌄" else "›",
            fontSize = 28.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            color = colors.navy,
        )
    }
}

/** ปุ่มลอย "เขียน" มุมล่างขวา ตอนแถบเครื่องมือพับอยู่ — แตะเพื่อกางแถบกลับ */
@Composable
internal fun ExpandToolsFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalCalendarColors.current
    Row(
        modifier = modifier
            .shadow(8.dp, RoundedCornerShape(32.dp))
            .clip(RoundedCornerShape(32.dp))
            .background(colors.navy)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = "เปิดแถบเครื่องมือเขียน"
                role = Role.Button
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.paper),
            contentAlignment = Alignment.Center,
        ) {
            PenToolIcon(inkColor = colors.navy, modifier = Modifier.size(24.dp))
        }
        Text(
            text = "เขียน",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = colors.paper,
        )
    }
}


/** การ์ดเลขมงคลประจำวันในหน้าขยายวัน (พื้นเข้ม ตัวเลขสีทอง) */
@Composable
internal fun LuckyNumbersCard(lucky: LuckyNumbers, modifier: Modifier = Modifier) {
    val colors = LocalCalendarColors.current
    val gold = Color(0xFFFFCB47)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.5.dp, gold.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "เลขมงคลวันนี้ ${lucky.twoDigit} และ ${lucky.threeDigit} เพื่อความบันเทิง"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "✦ เลขมงคลวันนี้",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            lineHeight = 18.sp,
            color = gold,
            maxLines = 1,
        )
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = lucky.twoDigit,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                lineHeight = 38.sp,
                color = gold,
            )
            Text(
                text = lucky.threeDigit,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 34.sp,
                color = colors.paper,
            )
        }
        if (lucky.extras.isNotEmpty()) {
            Text(
                text = "เลขรอง " + lucky.extras.joinToString(" · "),
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                color = colors.paper,
                maxLines = 1,
            )
        }
        Text(
            text = "ดาว${lucky.planetName} (${lucky.planetNumber}) · เพื่อความบันเทิง",
            fontFamily = CalendarFonts.Sarabun,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            color = colors.paper.copy(alpha = 0.75f),
            maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}


/** ปุ่ม "เพิ่มวิดเจ็ตวันนี้บนหน้าจอหลัก" — ให้ระบบเด้งถามวางวิดเจ็ตเลย (Xiaomi บางรุ่นหาในรายการวิดเจ็ตยาก) */
@Composable
internal fun WidgetPinButton() {
    val colors = LocalCalendarColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var message by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(tone(Color(0xFFFFF3CF), Color(0xFF3A3218)))
                .clickable {
                    val ok = com.thaicalendar.desk.widget.TodayWidget.requestPin(context)
                    message = if (ok) {
                        "กด \"เพิ่ม\" ที่หน้าต่างที่เด้งขึ้นมา (ถ้าไม่เด้ง ให้เปิดสิทธิ์ \"สร้างทางลัดบนหน้าจอหลัก\" ของแอปในการตั้งค่า)"
                    } else {
                        "หน้าจอหลักนี้ไม่รองรับการวางให้อัตโนมัติ: กดค้างที่ว่างบนหน้าจอหลัก > วิดเจ็ต > ปฏิทินของเรา"
                    }
                }
                .semantics {
                    contentDescription = "เพิ่มวิดเจ็ตวันนี้บนหน้าจอหลัก"
                    role = Role.Button
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("＋", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = tone(Color(0xFF7A5600), Color(0xFFFFD86B)))
            Text(
                text = "เพิ่มวิดเจ็ต \"วันนี้\" บนหน้าจอหลัก",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = tone(Color(0xFF7A5600), Color(0xFFFFD86B)),
            )
        }
        message?.let {
            Text(
                text = it,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                color = colors.printInk,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}


/** ปุ่ม "ออกจากแอป" (ปิดหน้าปฏิทิน กลับไปหน้าจอหลักของเครื่อง) */
@Composable
internal fun ExitAppButton() {
    val colors = LocalCalendarColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(2.dp, colors.red, RoundedCornerShape(14.dp))
            .clickable { exitApp(context) }
            .semantics {
                contentDescription = "ออกจากแอป"
                role = Role.Button
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("✕", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = colors.red)
        Text("ออกจากแอป", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = colors.red)
    }
}

/** ออกจากแอป: ปิด activity (ถ้าแอปเป็นหน้าหลักของเครื่อง ระบบจะเปิดกลับมาเอง) */
internal fun exitApp(context: android.content.Context) {
    var c = context
    while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
    (c as? android.app.Activity)?.finish()
}


/** สวิตช์เปิด/ปิดเสียงเตือน (วันพระ วันหยุด สติ๊กเกอร์) — ปิด = ขึ้นการ์ดเตือนอย่างเดียว ไม่ต้องเข้าหน้าตั้งค่า */
@Composable
internal fun ReminderSoundToggle() {
    val colors = LocalCalendarColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = androidx.compose.runtime.remember(context) {
        com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore(context.applicationContext)
    }
    var silent by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(
            runCatching { store.loadReminderSettings().soundMode == com.thaicalendar.desk.reminder.ReminderSoundMode.SILENT }
                .getOrDefault(false),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tone(Color(0xFFE3F1EF), Color(0xFF1F3532)))
            .clickable {
                val current = store.loadReminderSettings()
                val next = if (silent) com.thaicalendar.desk.reminder.ReminderSoundMode.VOICE
                else com.thaicalendar.desk.reminder.ReminderSoundMode.SILENT
                store.saveReminderSettings(current.copy(soundMode = next))
                silent = !silent
            }
            .semantics {
                contentDescription = if (silent) "เสียงเตือนปิดอยู่ แตะเพื่อเปิด" else "เสียงเตือนเปิดอยู่ แตะเพื่อปิด"
                role = Role.Switch
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (silent) "🔕" else "🔔", fontSize = 20.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (silent) "เสียงเตือน: ปิด" else "เสียงเตือน: เปิด",
                fontFamily = CalendarFonts.Sarabun,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = colors.navy,
            )
            Text(
                text = if (silent) "ขึ้นการ์ดเตือนอย่างเดียว ไม่มีเสียง" else "พูดเตือนวันพระ วันหยุด และสติ๊กเกอร์",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 14.sp,
                color = colors.printInk,
            )
        }
        // สวิตช์
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(if (silent) tone(Color(0xFFB8C9C6), Color(0xFF4A5E5B)) else colors.navy)
                .padding(3.dp),
            contentAlignment = if (silent) Alignment.CenterStart else Alignment.CenterEnd,
        ) {
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).background(colors.paper))
        }
    }
}


@Composable
private fun MenuRow(
    icon: String,
    title: String,
    subtitle: String?,
    bg: Color,
    fg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(icon, fontSize = 20.sp)
        Column {
            Text(title, fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = fg)
            if (subtitle != null) {
                Text(subtitle, fontFamily = CalendarFonts.Sarabun, fontSize = 13.sp, lineHeight = 17.sp, color = fg.copy(alpha = 0.8f))
            }
        }
    }
}

/** ปุ่มเข้าหน้าการตั้งค่า (ถามรหัสก่อนเหมือนเดิม) */
@Composable
internal fun SettingsMenuButton() {
    val colors = LocalCalendarColors.current
    val open = LocalOpenSettings.current ?: return
    MenuRow(
        icon = "⚙",
        title = "ตั้งค่า",
        subtitle = "การเตือน ปฏิทินจีน วันหยุด (ต้องใส่รหัส)",
        bg = tone(Color(0xFFEEF5F4), Color(0xFF1C2826)),
        fg = colors.navy,
        onClick = open,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 10.dp),
    )
}

/** สำรอง / กู้คืนโน้ตตัวพิมพ์ เป็นไฟล์ .json (เลือกเก็บในเครื่องหรือ Google Drive ได้จากหน้าต่างเลือกไฟล์ของระบบ) */
@Composable
internal fun NotesBackupRow() {
    val colors = LocalCalendarColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var message by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val saveLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            message = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(TextNotes.exportJson(context).toByteArray()) }
                "สำรองโน้ตเรียบร้อย"
            }.getOrElse { "สำรองไม่สำเร็จ: ${it.message}" }
        }
    }
    val openLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            message = runCatching {
                val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                val n = TextNotes.importJson(context, text)
                if (n < 0) "ไฟล์นี้ไม่ใช่ไฟล์สำรองโน้ต" else "กู้คืนโน้ตแล้ว $n วัน"
            }.getOrElse { "กู้คืนไม่สำเร็จ: ${it.message}" }
        }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MenuRow(
                icon = "💾",
                title = "สำรองโน้ต",
                subtitle = null,
                bg = tone(Color(0xFFE4EBFA), Color(0xFF1E2A44)),
                fg = tone(Color(0xFF1546B0), Color(0xFF9DB7FF)),
                onClick = {
                    val today = java.time.LocalDate.now()
                    saveLauncher.launch("ปฏิทินของเรา-โน้ต-$today.json")
                },
                modifier = Modifier.weight(1f),
            )
            MenuRow(
                icon = "📂",
                title = "กู้คืนโน้ต",
                subtitle = null,
                bg = tone(Color(0xFFE4EBFA), Color(0xFF1E2A44)),
                fg = tone(Color(0xFF1546B0), Color(0xFF9DB7FF)),
                onClick = { openLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                modifier = Modifier.weight(1f),
            )
        }
        message?.let {
            Text(it, fontFamily = CalendarFonts.Sarabun, fontSize = 14.sp, color = colors.printInk, modifier = Modifier.padding(top = 6.dp))
        }
    }
}


@Composable
private fun NotesSearchField(query: String, onQueryChange: (String) -> Unit) {
    val colors = LocalCalendarColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tone(Color(0xFFF4F8F7), Color(0xFF111816)))
            .border(1.5.dp, colors.gridLine, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (query.isEmpty()) {
            Text("🔍 ค้นหาโน้ต (พิมพ์คำที่จดไว้)", fontFamily = CalendarFonts.Sarabun, fontSize = 17.sp, color = Color(0xFF6B8A86))
        }
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = CalendarFonts.Sarabun, fontSize = 17.sp, color = colors.printInk),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "ค้นหาโน้ต" },
        )
    }
}

@Composable
private fun NotesSearchResults(results: List<Pair<LocalDate, String>>, onPick: (LocalDate) -> Unit) {
    val colors = LocalCalendarColors.current
    if (results.isEmpty()) {
        Text("ไม่พบโน้ตที่มีคำนี้", fontFamily = CalendarFonts.Sarabun, fontSize = 16.sp, color = colors.printInk, modifier = Modifier.padding(18.dp))
        return
    }
    val months = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.")
    LazyColumn(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
        items(results, key = { it.first.toEpochDay() }) { (date, text) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPick(date) }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(date.dayOfMonth.toString(), fontFamily = CalendarFonts.Kanit, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = colors.navy)
                    Text("${months[date.monthValue - 1]} ${(date.year + 543) % 100}", fontFamily = CalendarFonts.Sarabun, fontSize = 13.sp, color = colors.navy, softWrap = false)
                }
                Text(text, fontFamily = CalendarFonts.Sarabun, fontSize = 17.sp, lineHeight = 22.sp, color = colors.printInk, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** แถบ "มีรุ่นใหม่" — กดเพื่อเปิดหน้าดาวน์โหลด */
@Composable
internal fun UpdateBanner() {
    val latest = com.thaicalendar.desk.update.UpdateChecker.latest.value ?: return
    val context = androidx.compose.ui.platform.LocalContext.current
    MenuRow(
        icon = "⬆",
        title = "มีรุ่นใหม่ $latest",
        subtitle = "แตะเพื่อไปหน้าดาวน์โหลด แล้วติดตั้งทับได้เลย",
        bg = Color(0xFFD23C1C),
        fg = Color.White,
        onClick = {
            runCatching {
                context.startActivity(
                    android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(com.thaicalendar.desk.update.UpdateChecker.PAGE_URL))
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 12.dp),
    )
}


/** สวิตช์โหมดมืด */
@Composable
internal fun DarkModeToggle() {
    val colors = LocalCalendarColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val dark = UiPrefs.dark.value
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(tone(Color(0xFFEEF5F4), Color(0xFF1C2826)))
            .clickable { UiPrefs.setDark(context, !dark) }
            .semantics {
                contentDescription = if (dark) "โหมดมืดเปิดอยู่ แตะเพื่อปิด" else "โหมดมืดปิดอยู่ แตะเพื่อเปิด"
                role = Role.Switch
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(if (dark) "🌙" else "☀", fontSize = 20.sp)
        Text(
            text = if (dark) "โหมดมืด: เปิด" else "โหมดมืด: ปิด",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = colors.navy,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(width = 52.dp, height = 30.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(if (dark) colors.navy else tone(Color(0xFFB8C9C6), Color(0xFF4A5E5B)))
                .padding(3.dp),
            contentAlignment = if (dark) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).background(Color.White))
        }
    }
}
