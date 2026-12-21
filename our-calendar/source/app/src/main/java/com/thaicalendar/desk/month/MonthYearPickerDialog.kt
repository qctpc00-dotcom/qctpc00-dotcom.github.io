package com.thaicalendar.desk.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.calendar.ZodiacAnimal
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import java.time.Month
import java.time.YearMonth

/**
 * หน้าต่างเลือกปี (พ.ศ./ค.ศ.) และเดือนโดยตรง (1992–2100 / พ.ศ. 2535–2643)
 * - แตะที่ปีตรงกลางเพื่อสลับเป็นตาราง 12 ปี (กระโดดไปปีไกลเช่น 2020 ได้ใน 2 แตะ)
 * - แตะเดือน ม.ค.–ธ.ค. เพื่อไปเดือนนั้นทันที
 * - ออกแบบเพื่อผู้สูงอายุ: พื้นขาวกรอบแดง ปุ่มใหญ่ ตัวหนังสือชัด ไม่มีคำอังกฤษหรือคำว่า "บันทึก"
 */
@Composable
fun MonthYearPickerDialog(
    displayedMonth: YearMonth,
    todayMonth: YearMonth,
    showChineseCalendar: Boolean,
    onSelectMonth: (YearMonth) -> Unit,
    onReturnToday: () -> Unit,
    onDismiss: () -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val isCompact = metrics.sizeClass == CalendarSizeClass.COMPACT
    var selectedYear by remember(displayedMonth) {
        mutableIntStateOf(displayedMonth.year.coerceIn(MIN_PICKER_YEAR, MAX_PICKER_YEAR))
    }
    var pickingYearGrid by remember { mutableStateOf(false) }
    var yearPageStart by remember(selectedYear) {
        mutableIntStateOf(alignYearPageStart(selectedYear))
    }

    val shape = RoundedCornerShape(metrics.frameCorner)

    // ฉากหลังทึบโทนกรมท่าโปร่งน้อย (ไม่ใช้ blur เพื่อความเร็วบน Kindle) แตะนอกกรอบเพื่อปิด
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x99082826))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    onUserInteraction()
                    onDismiss()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isCompact) 660.dp else 760.dp)
                .fillMaxWidth(0.76f)
                .clip(shape)
                .background(colors.paper)
                .border(width = 4.dp, color = colors.red, shape = shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onUserInteraction() },
                )
                .padding(horizontal = 20.dp, vertical = if (isCompact) 14.dp else 18.dp)
                .testTag(MonthTags.MONTH_YEAR_PICKER_DIALOG),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 14.dp),
        ) {
            // แถบหัวเลือกปี (‹ | พ.ศ. 2569 (2026) ▾ | ›)
            val canGoPrev = if (pickingYearGrid) {
                yearPageStart > MIN_PICKER_YEAR
            } else {
                selectedYear > MIN_PICKER_YEAR
            }
            val canGoNext = if (pickingYearGrid) {
                yearPageStart + YEARS_PER_PAGE - 1 < MAX_PICKER_YEAR
            } else {
                selectedYear < MAX_PICKER_YEAR
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PickerStepButton(
                    symbol = "‹",
                    talkBack = if (pickingYearGrid) "ช่วงปีก่อนหน้า" else "ปีก่อนหน้า",
                    enabled = canGoPrev,
                    testTag = MonthTags.PICKER_YEAR_PREV_BTN,
                    onClick = {
                        onUserInteraction()
                        if (pickingYearGrid) {
                            yearPageStart = (yearPageStart - YEARS_PER_PAGE).coerceAtLeast(MIN_PICKER_YEAR)
                        } else {
                            selectedYear = (selectedYear - 1).coerceAtLeast(MIN_PICKER_YEAR)
                        }
                    },
                )

                val beYear = selectedYear + BE_YEAR_OFFSET
                val zodiac = ZodiacAnimal.forGregorianYear(selectedYear)
                val zodiacText = buildString {
                    append(ThaiText.thaiZodiacYear(zodiac))
                    if (showChineseCalendar) {
                        append(" ")
                        append(ThaiText.chineseZodiacYear(zodiac))
                    }
                }
                val pageEnd = (yearPageStart + YEARS_PER_PAGE - 1).coerceAtMost(MAX_PICKER_YEAR)
                val centerTitle = if (pickingYearGrid) {
                    "พ.ศ. ${yearPageStart + BE_YEAR_OFFSET} – ${pageEnd + BE_YEAR_OFFSET}"
                } else {
                    "พ.ศ. $beYear  ($selectedYear) ${if (pickingYearGrid) "▴" else "▾"}"
                }
                val centerSubtitle = if (pickingYearGrid) {
                    "ค.ศ. $yearPageStart – $pageEnd · แตะเลือกปี"
                } else {
                    "$zodiacText · แตะเพื่อเปลี่ยนปีเร็ว"
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(metrics.buttonCorner))
                        .background(if (pickingYearGrid) colors.selected else Color.Transparent)
                        .border(
                            width = 2.dp,
                            color = if (pickingYearGrid) colors.red else colors.gridLine,
                            shape = RoundedCornerShape(metrics.buttonCorner),
                        )
                        .clickable(role = Role.Button) {
                            onUserInteraction()
                            if (!pickingYearGrid) {
                                yearPageStart = alignYearPageStart(selectedYear)
                            }
                            pickingYearGrid = !pickingYearGrid
                        }
                        .semantics(mergeDescendants = true) {
                            contentDescription = if (pickingYearGrid) {
                                "กลับไปเลือกเดือนของปี $beYear"
                            } else {
                                "ปี พ.ศ. $beYear ค.ศ. $selectedYear แตะเพื่อเลือกปีจากรายการ"
                            }
                            role = Role.Button
                        }
                        .testTag(MonthTags.PICKER_YEAR_TOGGLE_BTN)
                        .padding(vertical = 8.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = centerTitle,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (isCompact) 24.sp else 28.sp,
                        lineHeight = if (isCompact) 30.sp else 34.sp,
                        color = colors.navy,
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Text(
                        text = centerSubtitle,
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isCompact) 14.sp else 16.sp,
                        lineHeight = if (isCompact) 18.sp else 20.sp,
                        color = colors.red,
                        maxLines = 1,
                        softWrap = false,
                        style = compactTextStyle(),
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }

                PickerStepButton(
                    symbol = "›",
                    talkBack = if (pickingYearGrid) "ช่วงปีถัดไป" else "ปีถัดไป",
                    enabled = canGoNext,
                    testTag = MonthTags.PICKER_YEAR_NEXT_BTN,
                    onClick = {
                        onUserInteraction()
                        if (pickingYearGrid) {
                            yearPageStart = (yearPageStart + YEARS_PER_PAGE)
                                .coerceAtMost(MAX_PICKER_YEAR - YEARS_PER_PAGE + 1)
                        } else {
                            selectedYear = (selectedYear + 1).coerceAtMost(MAX_PICKER_YEAR)
                        }
                    },
                )
            }

            // ตาราง 4×3: เลือกปี (เมื่อ pickingYearGrid=true) หรือเลือกเดือน ม.ค.–ธ.ค.
            if (pickingYearGrid) {
                YearGrid(
                    startYear = yearPageStart,
                    selectedYear = selectedYear,
                    todayYear = todayMonth.year,
                    isCompact = isCompact,
                    onYearClick = { year ->
                        onUserInteraction()
                        selectedYear = year
                        pickingYearGrid = false
                    },
                )
            } else {
                MonthGridPicker(
                    selectedYear = selectedYear,
                    displayedMonth = displayedMonth,
                    todayMonth = todayMonth,
                    isCompact = isCompact,
                    onMonthClick = { monthValue ->
                        onUserInteraction()
                        onSelectMonth(YearMonth.of(selectedYear, monthValue))
                    },
                )
            }

            // แถบปุ่มล่าง: กลับวันนี้ + ปิด
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PickerFooterButton(
                    label = "กลับวันนี้",
                    backgroundColor = colors.red,
                    pressedColor = colors.redPressed,
                    textColor = colors.paper,
                    borderColor = colors.red,
                    testTag = MonthTags.PICKER_RETURN_TODAY_BTN,
                    onClick = {
                        onUserInteraction()
                        onReturnToday()
                    },
                )
                PickerFooterButton(
                    label = "ปิด",
                    backgroundColor = colors.paper,
                    pressedColor = colors.selected,
                    textColor = colors.navy,
                    borderColor = colors.navy,
                    testTag = MonthTags.PICKER_CLOSE_BTN,
                    onClick = {
                        onUserInteraction()
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun MonthGridPicker(
    selectedYear: Int,
    displayedMonth: YearMonth,
    todayMonth: YearMonth,
    isCompact: Boolean,
    onMonthClick: (Int) -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val cellHeight = if (isCompact) 66.dp else 76.dp
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (col in 0 until 4) {
                    val monthValue = row * 4 + col + 1
                    val month = Month.of(monthValue)
                    val target = YearMonth.of(selectedYear, monthValue)
                    val isSelected = target == displayedMonth
                    val isToday = target == todayMonth
                    val bgColor = if (isSelected) colors.selected else colors.paper
                    val borderColor = when {
                        isSelected || isToday -> colors.red
                        else -> colors.navy
                    }
                    val borderWidth = if (isSelected) 3.dp else 2.dp
                    val shape = RoundedCornerShape(metrics.buttonCorner)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(cellHeight)
                            .clip(shape)
                            .background(bgColor)
                            .border(width = borderWidth, color = borderColor, shape = shape)
                            .clickable(role = Role.Button) { onMonthClick(monthValue) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = "${ThaiText.thaiMonthFull(month)} ${selectedYear + BE_YEAR_OFFSET}"
                                role = Role.Button
                            }
                            .testTag(MonthTags.pickerMonth(monthValue))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = ThaiText.thaiMonthFull(month),
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (isCompact) 18.sp else 20.sp,
                            lineHeight = if (isCompact) 22.sp else 25.sp,
                            color = if (isToday) colors.red else colors.navy,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            style = compactTextStyle(),
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        Text(
                            text = if (isToday) "เดือน $monthValue · วันนี้" else "เดือน $monthValue",
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            color = if (isToday) colors.red else colors.printInk,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            style = compactTextStyle(),
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YearGrid(
    startYear: Int,
    selectedYear: Int,
    todayYear: Int,
    isCompact: Boolean,
    onYearClick: (Int) -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val cellHeight = if (isCompact) 66.dp else 76.dp
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in 0 until 3) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (col in 0 until 4) {
                    val year = startYear + row * 4 + col
                    val inRange = year in MIN_PICKER_YEAR..MAX_PICKER_YEAR
                    if (!inRange) {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .height(cellHeight),
                        )
                    } else {
                        val beYear = year + BE_YEAR_OFFSET
                        val isSelected = year == selectedYear
                        val isToday = year == todayYear
                        val bgColor = if (isSelected) colors.selected else colors.paper
                        val borderColor = when {
                            isSelected || isToday -> colors.red
                            else -> colors.navy
                        }
                        val borderWidth = if (isSelected) 3.dp else 2.dp
                        val shape = RoundedCornerShape(metrics.buttonCorner)

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(cellHeight)
                                .clip(shape)
                                .background(bgColor)
                                .border(width = borderWidth, color = borderColor, shape = shape)
                                .clickable(role = Role.Button) { onYearClick(year) }
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "พ.ศ. $beYear ค.ศ. $year"
                                    role = Role.Button
                                }
                                .testTag(MonthTags.pickerYear(year))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = beYear.toString(),
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = if (isCompact) 20.sp else 22.sp,
                                lineHeight = if (isCompact) 25.sp else 28.sp,
                                color = if (isToday) colors.red else colors.navy,
                                maxLines = 1,
                                softWrap = false,
                                style = compactTextStyle(),
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                            Text(
                                text = "ค.ศ. $year",
                                fontFamily = CalendarFonts.Sarabun,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                                color = if (isToday) colors.red else colors.printInk,
                                maxLines = 1,
                                softWrap = false,
                                style = compactTextStyle(),
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerStepButton(
    symbol: String,
    talkBack: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val shape = RoundedCornerShape(metrics.buttonCorner)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = Modifier
            .width(72.dp)
            .height(60.dp)
            .clip(shape)
            .background(if (pressed && enabled) colors.selected else colors.paper)
            .border(width = 2.dp, color = colors.navy, shape = shape)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = talkBack
                role = Role.Button
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = symbol,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 34.sp,
            lineHeight = 36.sp,
            color = colors.red,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun PickerFooterButton(
    label: String,
    backgroundColor: Color,
    pressedColor: Color,
    textColor: Color,
    borderColor: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    val metrics = LocalCalendarMetrics.current
    val shape = RoundedCornerShape(metrics.buttonCorner)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = Modifier
            .height(52.dp)
            .widthIn(min = 120.dp)
            .clip(shape)
            .background(if (pressed) pressedColor else backgroundColor)
            .border(width = 2.dp, color = borderColor, shape = shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(testTag)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            lineHeight = 22.sp,
            color = textColor,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
        )
    }
}

private fun alignYearPageStart(year: Int): Int {
    val clamped = year.coerceIn(MIN_PICKER_YEAR, MAX_PICKER_YEAR)
    // จัดกลุ่ม 12 ปีให้อยู่รอบปีที่เลือก (เช่น 2026 อยู่ในกลุ่ม 2019–2030 หรือ 2020–2031 เพื่อให้เห็นปีใกล้เคียงทั้งอดีตและอนาคต)
    val start = clamped - (clamped - MIN_PICKER_YEAR) % YEARS_PER_PAGE
    // ถ้าปีที่เลือกอยู่ต้นกลุ่มมากเกินไป ให้เลื่อนมาเห็นปีย้อนหลังอย่างน้อย 4 ปี
    return start.coerceIn(MIN_PICKER_YEAR, MAX_PICKER_YEAR - YEARS_PER_PAGE + 1)
}

internal const val MIN_PICKER_YEAR = 1992
internal const val MAX_PICKER_YEAR = 2100
private const val YEARS_PER_PAGE = 12
private const val BE_YEAR_OFFSET = 543
