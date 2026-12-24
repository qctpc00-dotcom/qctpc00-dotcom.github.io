package com.thaicalendar.desk.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.PenToolIcon
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

private val Bg: Color @Composable get() = tone(Color(0xFFF4F8F7), Color(0xFF0E1514))
private val Gold = Color(0xFFFFCB47)
private val Muted: Color @Composable get() = tone(Color(0xFF4F6B67), Color(0xFF9DB5B1))
private val NoteBlue: Color @Composable get() = tone(Color(0xFF1546B0), Color(0xFF9DB7FF))
private val PhraOrange = Color(0xFFE8913A)

/** วันเริ่มต้นที่เลือกเมื่อเปิดเดือน: วันนี้ถ้าอยู่ในเดือนนั้น ไม่งั้นวันที่ 1 */
internal fun defaultSelectedDate(month: YearMonth, today: LocalDate): LocalDate =
    if (YearMonth.from(today) == month) today else month.atDay(1)

/**
 * หน้าหลักของมือถือแนวตั้ง (แบบ B+C):
 * ตารางเดือนกะทัดรัด (มีจุดบอกวันหยุด/วันพระ/โน้ต) + การ์ดวันที่เลือก + รายการ "ต่อไปในเดือนนี้" + ปุ่มลอย "เขียน"
 * แตะการ์ดหรือปุ่ม "เขียน" เพื่อเปิดหน้าเขียนของวัน (day-sheet เดิม)
 */
@Composable
internal fun PhoneMonthHome(
    state: MonthUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onReturnToday: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenMonthYearPicker: () -> Unit,
    onRequestSettings: () -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    var selected by remember(state.displayedMonth) {
        mutableStateOf(defaultSelectedDate(state.displayedMonth, state.today))
    }
    val days = remember(state.cells) { state.cells.filterIsInstance<MonthCellUiModel.Day>() }
    val selectedCell = days.firstOrNull { it.date == selected } ?: days.firstOrNull()
    val upcoming = remember(days, selected) {
        days.filter { it.date > selected && hasSomething(it) }
    }
    val currentOnPrev by rememberUpdatedState(onPreviousMonth)
    val currentOnNext by rememberUpdatedState(onNextMonth)
    val currentInteract by rememberUpdatedState(onUserInteraction)

    Box(modifier = modifier.fillMaxSize().background(Bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "month") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(4.dp, RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
                        .clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
                        .background(colors.paper)
                        .padding(bottom = 10.dp),
                ) {
                    PhoneHeader(
                        state = state,
                        onPrev = { currentInteract(); currentOnPrev() },
                        onNext = { currentInteract(); currentOnNext() },
                        onToday = { currentInteract(); onReturnToday() },
                        onTitleTap = { currentInteract(); onOpenMonthYearPicker() },
                        onTitleLongPress = onRequestSettings,
                    )
                    PhoneMonthGrid(
                        state = state,
                        selected = selected,
                        onSelect = { date ->
                            currentInteract()
                            selected = date
                        },
                        onSwipe = { next ->
                            currentInteract()
                            if (next) currentOnNext() else currentOnPrev()
                        },
                    )
                }
            }
            if (selectedCell != null) {
                item(key = "selected") {
                    SelectedDayCard(
                        cell = selectedCell,
                        isToday = selectedCell.date == state.today,
                        onClick = { currentInteract(); onOpenDay(selectedCell.date) },
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                }
            }
            item(key = "upcoming-title") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ต่อไปในเดือนนี้",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = colors.navy,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "วันหยุด · วันพระ · โน้ต",
                        fontFamily = CalendarFonts.Sarabun,
                        fontSize = 13.sp,
                        color = Muted,
                    )
                }
            }
            if (upcoming.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "ไม่มีวันสำคัญหลังวันนี้ในเดือนนี้",
                        fontFamily = CalendarFonts.Sarabun,
                        fontSize = 15.sp,
                        color = Muted,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }
            }
            items(upcoming, key = { it.date.toEpochDay() }) { cell ->
                UpcomingRow(
                    cell = cell,
                    onClick = { currentInteract(); selected = cell.date },
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
            }
        }

        // ปุ่มลอย "เขียน" เปิดหน้าเขียนของวันที่เลือก
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 24.dp)
                .shadow(10.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(colors.red)
                .clickable { currentInteract(); onOpenDay(selected) }
                .semantics {
                    contentDescription = "จดโน้ตวันที่ ${selected.dayOfMonth}"
                    role = Role.Button
                }
                .height(56.dp)
                .padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PenToolIcon(inkColor = colors.paper, modifier = Modifier.size(22.dp))
            Text("จดโน้ต", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = colors.paper)
        }
    }
}

private fun hasSomething(cell: MonthCellUiModel.Day): Boolean =
    cell.fullHolidayName != null || cell.isWanPhra || cell.stickers.isNotEmpty() || TextNotes.get(cell.date) != null

@Composable
private fun RoundIconButton(label: String, glyph: String, onClick: () -> Unit) {
    val colors = LocalCalendarColors.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Bg)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontFamily = CalendarFonts.Kanit, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = colors.navy)
    }
}

@Composable
private fun PhoneHeader(
    state: MonthUiState,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onTitleTap: () -> Unit,
    onTitleLongPress: () -> Unit,
) {
    val colors = LocalCalendarColors.current
    val openEvents = LocalOpenMonthEvents.current
    val currentLong by rememberUpdatedState(onTitleLongPress)
    val currentTap by rememberUpdatedState(onTitleTap)
    val title = state.thaiMonthYearTitle
    val split = title.lastIndexOf(' ')
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { currentTap() }, onLongPress = { currentLong() })
                }
                .semantics { contentDescription = "$title แตะเพื่อเลือกเดือน" },
        ) {
            Text(
                text = buildAnnotatedString {
                    if (split > 0) {
                        withStyle(SpanStyle(color = colors.navy)) { append(title.substring(0, split + 1)) }
                        withStyle(SpanStyle(color = colors.red)) { append(title.substring(split + 1)) }
                    } else {
                        withStyle(SpanStyle(color = colors.navy)) { append(title) }
                    }
                },
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.Bold,
                fontSize = 25.sp,
                lineHeight = 29.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = listOfNotNull(state.thaiZodiac, state.chineseSolarMonth, state.chineseZodiac).joinToString(" · ")
            Text(sub, fontFamily = CalendarFonts.Sarabun, fontSize = 13.sp, lineHeight = 17.sp, color = Muted, maxLines = 1)
        }
        if (!state.isCurrentMonth) {
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.navy)
                    .clickable(onClick = onToday)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("วันนี้", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = colors.paper)
            }
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        RoundIconButton("ออกจากแอป", "✕") { exitApp(ctx) }
        if (openEvents != null) RoundIconButton("เมนู: วันสำคัญ วิดเจ็ต ออกจากแอป", "☰", openEvents)
        RoundIconButton(state.prevMonthTalkBack, "‹", onPrev)
        RoundIconButton(state.nextMonthTalkBack, "›", onNext)
    }
}

@Composable
private fun PhoneMonthGrid(
    state: MonthUiState,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onSwipe: (next: Boolean) -> Unit,
) {
    val colors = LocalCalendarColors.current
    var dragX by remember { mutableFloatStateOf(0f) }
    val currentSwipe by rememberUpdatedState(onSwipe)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragX = 0f },
                    onDragEnd = {
                        if (abs(dragX) > 60.dp.toPx()) currentSwipe(dragX < 0)
                        dragX = 0f
                    },
                    onDragCancel = { dragX = 0f },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragX += amount
                    },
                )
            },
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
            state.weekdays.forEachIndexed { i, w ->
                Text(
                    text = w.thaiShort.removeSuffix("."),
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = if (i == 0) colors.red else if (i == 6) colors.saturday else Muted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        state.cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { cell ->
                    Box(modifier = Modifier.weight(1f).height(46.dp), contentAlignment = Alignment.Center) {
                        if (cell is MonthCellUiModel.Day) {
                            DayDot(cell = cell, isSelected = cell.date == selected, onClick = { onSelect(cell.date) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayDot(cell: MonthCellUiModel.Day, isSelected: Boolean, onClick: () -> Unit) {
    val colors = LocalCalendarColors.current
    val numColor = when (cell.numberTone) {
        DayNumberTone.HOLIDAY_OR_SUNDAY_RED -> colors.red
        DayNumberTone.SATURDAY_BLUE -> colors.saturday
        DayNumberTone.WEEKDAY_NAVY -> colors.printInk
    }
    Column(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = cell.talkBackDescription },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .then(
                    when {
                        isSelected -> Modifier.background(colors.navy)
                        cell.isToday -> Modifier.border(2.dp, colors.red, CircleShape)
                        else -> Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = cell.dayNumberText,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = if (isSelected) colors.paper else numColor,
            )
        }
        Row(modifier = Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (cell.fullHolidayName != null && cell.isFullHolidayRed) Dot(colors.red)
            if (cell.isWanPhra) Dot(PhraOrange)
            if (TextNotes.get(cell.date) != null || cell.stickers.isNotEmpty()) Dot(NoteBlue)
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.padding(top = 1.dp).size(5.dp).clip(CircleShape).background(color))
}

@Composable
private fun SelectedDayCard(
    cell: MonthCellUiModel.Day,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    val lucky = cell.luckyNumbers
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(tone(colors.navy, Color(0xFF0F4A45)))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "เปิดหน้าเขียนวันที่ ${cell.dayNumberText}" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(cell.dayNumberText, fontFamily = CalendarFonts.Kanit, fontWeight = FontWeight.Bold, fontSize = 44.sp, lineHeight = 46.sp, color = Color.White)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = cell.weekdayFullText + if (isToday) " · วันนี้" else "",
                fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp, color = Color.White, maxLines = 1,
            )
            val lunarLine = listOfNotNull(cell.lunarFullText, cell.chineseFullText).joinToString(" · ")
            if (lunarLine.isNotEmpty()) {
                Text(lunarLine, fontFamily = CalendarFonts.Sarabun, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val third = when {
                cell.fullHolidayName != null -> cell.fullHolidayName
                cell.stickers.isNotEmpty() -> cell.stickers.joinToString(" · ") { it.labelThai }
                else -> null
            }
            if (third != null) {
                Text(third, fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 19.sp, color = Gold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                text = TextNotes.get(cell.date)?.let { "✎ " + it.lineSequence().first() } ?: "✎ แตะเพื่อจดโน้ต (พิมพ์หรือพูด)",
                fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp, color = Color(0xFFBFE3DE), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (lucky != null) {
            Column(
                modifier = Modifier
                    .border(1.5.dp, Gold, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("เลขมงคล", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 13.sp, color = Gold)
                Text(lucky.twoDigit, fontFamily = CalendarFonts.Kanit, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 22.sp, color = Gold)
                Text(lucky.threeDigit, fontFamily = CalendarFonts.Kanit, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, color = Color.White)
            }
        }
    }
}

@Composable
private fun UpcomingRow(cell: MonthCellUiModel.Day, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalCalendarColors.current
    val accent = if (cell.numberTone == DayNumberTone.HOLIDAY_OR_SUNDAY_RED) colors.red else colors.navy
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(1.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(colors.paper)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(cell.dayNumberText, fontFamily = CalendarFonts.Kanit, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 24.sp, color = accent)
            Text(shortThaiWeekday(cell.date), fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp, color = accent, maxLines = 1, softWrap = false)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            cell.lunarFullText?.let {
                Text(it, fontFamily = CalendarFonts.Sarabun, fontSize = 12.sp, lineHeight = 15.sp, color = Muted, maxLines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                cell.fullHolidayName?.let {
                    Tag(it, if (cell.isFullHolidayRed) tone(Color(0xFFFBE4DD), Color(0xFF4A2219)) else tone(Color(0xFFE3F1EF), Color(0xFF1F3532)), if (cell.isFullHolidayRed) tone(Color(0xFFB22F12), Color(0xFFFFB3A0)) else colors.navy, Modifier.weight(1f, fill = false))
                }
                if (cell.isWanPhra) Tag("วันพระ", tone(Color(0xFFFDEBD6), Color(0xFF45311A)), tone(Color(0xFF9A5310), Color(0xFFFFC98A)))
                TextNotes.get(cell.date)?.let { Tag("✎ " + it.lineSequence().first(), tone(Color(0xFFE4EBFA), Color(0xFF1E2A44)), NoteBlue, Modifier.weight(1f, fill = false)) }
                if (cell.stickers.isNotEmpty()) Tag(cell.stickers.first().shortLabelThai, tone(Color(0xFFE4EBFA), Color(0xFF1E2A44)), NoteBlue)
            }
        }
    }
}

@Composable
private fun Tag(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontFamily = CalendarFonts.Sarabun,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 1.dp),
    )
}


/** ชื่อวันแบบสั้นที่ไม่ล้นกรอบเล็ก (พฤหัสบดี → พฤหัส) */
internal fun shortThaiWeekday(date: LocalDate): String = when (date.dayOfWeek) {
    java.time.DayOfWeek.SUNDAY -> "อาทิตย์"
    java.time.DayOfWeek.MONDAY -> "จันทร์"
    java.time.DayOfWeek.TUESDAY -> "อังคาร"
    java.time.DayOfWeek.WEDNESDAY -> "พุธ"
    java.time.DayOfWeek.THURSDAY -> "พฤหัส"
    java.time.DayOfWeek.FRIDAY -> "ศุกร์"
    java.time.DayOfWeek.SATURDAY -> "เสาร์"
}
