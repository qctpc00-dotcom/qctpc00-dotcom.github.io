package com.thaicalendar.desk.month

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import com.thaicalendar.desk.ui.theme.LocalCalendarMetrics
import com.thaicalendar.desk.ui.theme.LocalCalendarThemeVariant
import com.thaicalendar.desk.ui.theme.LocalDayNumberDisplaySettings
import com.thaicalendar.desk.ui.theme.resolveDayNumberRenderSpec
import com.thaicalendar.desk.ui.theme.CalendarThemeVariant
import com.thaicalendar.desk.ui.theme.CalendarThemes
import com.thaicalendar.desk.ui.theme.LotusMark

/**
 * ข้อมูลบรรทัดเดียวใต้เลขวันที่ของธีมใหม่ (pure Kotlin สำหรับแชร์ระหว่าง UI และ JVM unit test):
 * - วันหยุด/วันสำคัญ/เทศกาล (เมื่อมี `bottomLabelText`) แสดงชื่อแทนข้างขึ้น-แรม เพื่อให้แถบจดว่างเท่าช่องอื่น
 * - ถ้าไม่มี `bottomLabelText` (รวมกรณีปิดวันจีนที่ซ่อนเทศกาลจีน) กลับไปแสดงข้างขึ้น-แรม (`lunarText`)
 * - วันพระมีป้าย "พระ" นำหน้าเสมอ (ทั้งวันธรรมดาและวันหยุด)
 */
data class ModernCellInfoLine(
    val showPhraPill: Boolean,
    val text: String?,
    val isHolidayLabel: Boolean,
    val isLabelText: Boolean,
    val isRed: Boolean,
    val isBold: Boolean,
)

fun resolveModernCellInfoLine(cell: MonthCellUiModel.Day): ModernCellInfoLine {
    val label = cell.bottomLabelText
    return if (label != null) {
        ModernCellInfoLine(
            showPhraPill = cell.isWanPhra,
            text = label,
            isHolidayLabel = cell.bottomLabelIsHoliday,
            isLabelText = true,
            isRed = cell.bottomLabelIsHoliday,
            isBold = true,
        )
    } else {
        ModernCellInfoLine(
            showPhraPill = cell.isWanPhra,
            text = cell.lunarText,
            isHolidayLabel = false,
            isLabelText = false,
            isRed = cell.isWanPhra,
            isBold = cell.isWanPhra,
        )
    }
}

/**
 * ช่องว่างหัว/ท้ายเดือน (empty-cell) พื้นเทาอ่อน ไม่มีตัวหนังสือ เขียนไม่ได้
 */
@Composable
fun EmptyDayCell(
    cell: MonthCellUiModel.Empty,
    drawRightBorder: Boolean,
    drawBottomBorder: Boolean,
    modifier: Modifier = Modifier,
) {
    LocalCalendarThemeVariant.current.EmptyDayCell(
        cell = cell,
        drawRightBorder = drawRightBorder,
        drawBottomBorder = drawBottomBorder,
        modifier = modifier,
    )
}

@Composable
internal fun ModernEmptyDayCell(
    cell: MonthCellUiModel.Empty,
    modifier: Modifier = Modifier,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val cardShape = RoundedCornerShape(metrics.cardCorner)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(cardShape)
            .background(colors.paperEmpty)
            .border(width = metrics.cardBorderWidth, color = colors.emptyBorder, shape = cardShape)
            .testTag(MonthTags.emptyCell(cell.index)),
    )
}

/**
 * ช่องวันจริง (day-cell) ตาม DESIGN.md:
 * - ธีมใหม่: การ์ดมุมมน 6dp ขอบ 1.5dp (วันนี้ขอบแดง 4dp + ป้ายแดง "วันนี้" มุมซ้ายบน),
 *   เลขวันที่ Kanit 700 กึ่งกลาง, บรรทัดข้อมูลวัน (ป้าย "พระ" + ข้างขึ้น-แรม หรือชื่อวันหยุดแทนข้างขึ้น-แรม),
 *   แถบจดว่างมีเส้นประ 1dp คั่นด้านบน, วันจีน/ฤดูลักษณ์แนวตั้งลอยมุมขวาบน
 * - ธีมอื่นของรุ่น: วาดโดย [CalendarThemeVariant.DayCell]
 */
@Composable
fun DayCell(
    cell: MonthCellUiModel.Day,
    rowCount: Int,
    drawRightBorder: Boolean,
    drawBottomBorder: Boolean,
    modifier: Modifier = Modifier,
    isGhost: Boolean = false,
    multiPageBadgeText: String? = null,
) {
    LocalCalendarThemeVariant.current.DayCell(
        cell = cell,
        rowCount = rowCount,
        drawRightBorder = drawRightBorder,
        drawBottomBorder = drawBottomBorder,
        modifier = modifier,
        isGhost = isGhost,
        multiPageBadgeText = multiPageBadgeText,
    )
}

@Composable
internal fun ModernDayCell(
    cell: MonthCellUiModel.Day,
    rowCount: Int,
    modifier: Modifier = Modifier,
    isGhost: Boolean = false,
    multiPageBadgeText: String? = null,
) {
    val metrics = LocalCalendarMetrics.current
    val colors = LocalCalendarColors.current
    val dayNumberDisplaySettings = LocalDayNumberDisplaySettings.current
    val numberRenderSpec = resolveDayNumberRenderSpec(
        mode = dayNumberDisplaySettings.mode,
        hasInk = cell.strokeCount > 0,
    )
    val dayNumberDp = metrics.dayNumberSize(rowCount)
    val numberRowHeight = dayNumberDp * MODERN_DAY_NUMBER_LINE_HEIGHT_RATIO
    val baseNumberColor = when (cell.numberTone) {
        DayNumberTone.WEEKDAY_NAVY -> colors.navy
        DayNumberTone.SATURDAY_BLUE -> colors.saturday
        DayNumberTone.HOLIDAY_OR_SUNDAY_RED -> colors.red
    }
    val numberColor = baseNumberColor.copy(alpha = baseNumberColor.alpha * numberRenderSpec.alpha)
    val topLeftSmallDp = (dayNumberDp * 0.48f).coerceAtLeast(14.dp)
    val cardShape = RoundedCornerShape(metrics.cardCorner)
    val borderColor = if (cell.isToday && !isGhost) colors.red else colors.gridLine
    val borderWidth = if (cell.isToday && !isGhost) metrics.todayBorderWidth else metrics.cardBorderWidth
    val infoLine = resolveModernCellInfoLine(cell)

    val semanticsModifier = if (isGhost) {
        Modifier.clearAndSetSemantics {}
    } else {
        Modifier
            .semantics(mergeDescendants = true) {
                contentDescription = cell.talkBackDescription
                dayCellStrokeCount = cell.strokeCount
            }
            .testTag(MonthTags.dayCell(cell.date))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(cardShape)
            .background(colors.paper)
            .then(
                if (isGhost) {
                    Modifier
                } else {
                    Modifier.border(width = borderWidth, color = borderColor, shape = cardShape)
                },
            )
            .then(semanticsModifier),
    ) {
        // 1. คอลัมน์หลัก (กึ่งกลางแนวนอน): เลขวันที่ → บรรทัดข้อมูลวัน → แถบจดว่าง
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val topPad = if (rowCount >= 6) 2.dp else 3.dp
            Spacer(Modifier.height(topPad))

            // เลขวันที่ใหญ่กลางช่อง (Kanit 700, letterSpacing -1dp) — หรือเว้นว่างเมื่อ isHidden / isTopLeftSmall
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(numberRowHeight),
                contentAlignment = Alignment.Center,
            ) {
                if (!numberRenderSpec.isHidden && !numberRenderSpec.isTopLeftSmall) {
                    TightDigitText(
                        text = cell.dayNumberText,
                        fontSizeDp = dayNumberDp,
                        color = numberColor,
                        fontFamily = CalendarFonts.Kanit,
                        fontWeight = FontWeight.Bold,
                        capHeightRatio = 0.72f,
                        letterSpacing = (-1).sp,
                        modifier = if (isGhost) {
                            Modifier
                        } else {
                            Modifier.clearAndSetSemantics {
                                testTag = MonthTags.dayNumber(cell.date)
                            }
                        },
                    )
                }
            }

            // บรรทัดข้อมูลวัน (ป้าย "พระ" + ชื่อวันหยุด/เทศกาล หรือข้างขึ้น-แรม)
            if (infoLine.showPhraPill || infoLine.text != null) {
                val infoFontDp = maxOf(metrics.lunarSize, metrics.holidayLabelSize, metrics.phraPillTextSize)
                val infoHeight = infoFontDp * MODERN_INFO_LINE_HEIGHT_RATIO + 2.dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(infoHeight)
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (infoLine.showPhraPill) {
                        val lotusWidth = if (metrics.sizeClass == CalendarSizeClass.COMPACT) 18.dp else 20.dp
                        LotusMark(
                            modifier = Modifier
                                .width(lotusWidth)
                                .then(
                                    if (isGhost) {
                                        Modifier
                                    } else {
                                        Modifier.clearAndSetSemantics {
                                            testTag = MonthTags.dayLotus(cell.date)
                                        }
                                    },
                                ),
                        )
                    }

                    if (infoLine.text != null) {
                        val textSizeDp = if (infoLine.isLabelText) metrics.holidayLabelSize else metrics.lunarSize
                        val textModifier = if (!isGhost && infoLine.isLabelText) {
                            Modifier.clearAndSetSemantics {
                                testTag = MonthTags.dayLabel(cell.date)
                            }
                        } else {
                            Modifier.clearAndSetSemantics {}
                        }
                        Text(
                            text = infoLine.text,
                            fontFamily = CalendarFonts.Sarabun,
                            fontWeight = if (infoLine.isBold) FontWeight.Bold else FontWeight.Medium,
                            fontSize = textSizeDp.value.sp,
                            lineHeight = (textSizeDp.value * MODERN_INFO_LINE_HEIGHT_RATIO).sp,
                            color = if (infoLine.isRed) colors.red else colors.printInk,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            style = compactTextStyle(),
                            modifier = textModifier,
                        )
                    }
                }
            }

            // แถบจด (writing-strip) ว่างจากตัวพิมพ์ทุกชนิด มีเส้นประบาง 1dp คั่นด้านบน เว้นขอบซ้ายขวา 4dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .drawBehind {
                        val insetPx = 4.dp.toPx()
                        val y = 1.dp.toPx()
                        if (size.width > insetPx * 2f) {
                            drawLine(
                                color = colors.stripLine,
                                start = Offset(insetPx, y),
                                end = Offset(size.width - insetPx, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(4.dp.toPx(), 3.dp.toPx()),
                                    0f,
                                ),
                            )
                        }
                    },
            )
        }

        // 2. ลอยมุมขวาบน: วันจีนแนวตั้ง (初一/十五 สีแดงหนา 700 ไม่มีกรอบแดง) + ฤดูลักษณ์แนวตั้งสีแดง
        if (cell.chineseDayText != null || cell.solarTermChinese != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = if (rowCount >= 6) 2.dp else 3.dp, end = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                if (cell.chineseDayText != null) {
                    VerticalChineseText(
                        text = cell.chineseDayText,
                        fontSizeDp = metrics.chineseDaySize,
                        color = if (cell.isChineseDayBoxed) colors.red else colors.printInk,
                        fontFamily = CalendarFonts.NotoSansTc,
                        fontWeight = if (cell.isChineseDayBoxed) FontWeight.Bold else FontWeight.Medium,
                        decorative = true,
                    )
                }
                if (cell.solarTermChinese != null) {
                    VerticalChineseText(
                        text = cell.solarTermChinese,
                        fontSizeDp = metrics.solarTermSize,
                        color = colors.red,
                        fontFamily = CalendarFonts.NotoSansTc,
                        fontWeight = FontWeight.Bold,
                        decorative = true,
                    )
                }
            }
        }

        // 3. ลอยมุมซ้ายบน: ป้ายแดง "วันนี้" + เลขเล็กมุมบน (ถ้าเลือก TOP_LEFT_SMALL) + ป้ายกรมท่า "1/N"
        val showTopLeftSmallNumber = !numberRenderSpec.isHidden && numberRenderSpec.isTopLeftSmall
        if (((cell.isToday || multiPageBadgeText != null) && !isGhost) || showTopLeftSmallNumber) {
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if ((cell.isToday && !isGhost) || showTopLeftSmallNumber) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (cell.isToday && !isGhost) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(bottomEnd = 8.dp))
                                    .background(colors.red)
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                    .clearAndSetSemantics {
                                        testTag = MonthTags.dayTodayBadge(cell.date)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "วันนี้",
                                    fontFamily = CalendarFonts.Sarabun,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = metrics.todayBadgeTextSize.value.sp,
                                    lineHeight = (metrics.todayBadgeTextSize.value * 1.25f).sp,
                                    color = colors.paper,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = compactTextStyle(),
                                )
                            }
                        }
                        if (showTopLeftSmallNumber) {
                            TightDigitText(
                                text = cell.dayNumberText,
                                fontSizeDp = topLeftSmallDp,
                                color = numberColor,
                                fontFamily = CalendarFonts.Kanit,
                                fontWeight = FontWeight.SemiBold,
                                capHeightRatio = 0.72f,
                                letterSpacing = (-0.5).sp,
                                modifier = Modifier
                                    .padding(
                                        start = if (cell.isToday && !isGhost) 0.dp else 6.dp,
                                        top = if (rowCount >= 6) 2.dp else 3.dp,
                                    )
                                    .then(
                                        if (isGhost) {
                                            Modifier
                                        } else {
                                            Modifier.clearAndSetSemantics {
                                                testTag = MonthTags.dayNumber(cell.date)
                                            }
                                        },
                                    ),
                            )
                        }
                    }
                }
                if (multiPageBadgeText != null && !isGhost) {
                    MultiPageBadgePill(
                        text = multiPageBadgeText,
                        date = cell.date,
                    )
                }
            }
        }

        // 4. ชิปสติ๊กเกอร์สำเร็จรูปชิดมุมซ้ายล่าง (CAP-12: แสดงอย่างเดียว ลายมือวาดทับชั้นบนสุด)
        if (cell.stickers.isNotEmpty() && !isGhost) {
            DayStickerSlot(
                date = cell.date,
                stickers = cell.stickers,
                forceIconOnly = false,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 4.dp, bottom = 3.dp),
            )
        }

        // 5. รอยพับมุมกระดาษขวาล่าง (เวกเตอร์แบน ไม่มีเงาเบลอ) เมื่อมี >= 2 แผ่นที่มีเส้น
        if (multiPageBadgeText != null && !isGhost) {
            MultiPageFoldedCorner(
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
internal fun MultiPageBadgePill(
    text: String,
    date: java.time.LocalDate,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    val metrics = LocalCalendarMetrics.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(bottomEnd = 7.dp, topEnd = 4.dp))
            .background(colors.navy)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = CalendarFonts.Kanit,
            fontWeight = FontWeight.Bold,
            fontSize = metrics.todayBadgeTextSize.value.sp,
            lineHeight = (metrics.todayBadgeTextSize.value * 1.15f).sp,
            color = colors.paper,
            maxLines = 1,
            softWrap = false,
            style = compactTextStyle(),
            modifier = Modifier.semantics {
                testTag = MonthTags.dayPageBadge(date)
            },
        )
    }
}

@Composable
internal fun MultiPageFoldedCorner(
    modifier: Modifier = Modifier,
) {
    val colors = LocalCalendarColors.current
    Canvas(modifier = modifier.size(14.dp)) {
        val w = size.width
        val h = size.height
        // พื้นหลังมุมตัดด้านนอก (สีเส้นตาราง)
        val cutPath = Path().apply {
            moveTo(w, 0f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path = cutPath, color = colors.gridLine.copy(alpha = 0.55f))

        // สามเหลี่ยมพับด้านใน (สีกระดาษอ่อน)
        val flapPath = Path().apply {
            moveTo(0f, h)
            lineTo(w, 0f)
            lineTo(0f, 0f)
            close()
        }
        drawPath(path = flapPath, color = Color.White.copy(alpha = 0.85f))

        // เส้นขอบรอยพับแบน
        drawLine(
            color = colors.gridLine,
            start = Offset(0f, h),
            end = Offset(w, 0f),
            strokeWidth = 1.dp.toPx(),
        )
    }
}

internal const val MODERN_DAY_NUMBER_LINE_HEIGHT_RATIO = 0.88f
internal const val MODERN_INFO_LINE_HEIGHT_RATIO = 1.20f

/** Semantics hook (B-02) ให้ Compose UI tests อ่านจำนวนเส้นหมึกของช่องวันได้โดยตรง */
val DayCellStrokeCountKey = SemanticsPropertyKey<Int>("DayCellStrokeCount")
var SemanticsPropertyReceiver.dayCellStrokeCount by DayCellStrokeCountKey

/** กรอบสี่เหลี่ยมพิกัด px (pure Kotlin สำหรับใช้ร่วมกันระหว่าง layout, disambiguator และ JVM tests) */
data class CellRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun contains(x: Float, y: Float): Boolean =
        x.isFinite() && y.isFinite() && x >= left && x <= right && y >= top && y <= bottom
}

/**
 * แหล่งความจริงเดียวของสัดส่วนขอบบนแถบจด (`writing-strip`) เทียบความสูงช่องวัน (0..1)
 * ตรงกับเลย์เอาต์จริงใน [DayCell] ของธีมที่เลือก (คำนวณโดย [CalendarThemeVariant.writingStripTopDp])
 */
fun writingStripTopRatio(
    metrics: CalendarMetrics,
    rowCount: Int,
    hasLunar: Boolean,
    cellHeightPx: Float,
    density: Float,
    themeStyle: CalendarThemeStyle = metrics.themeStyle,
): Float {
    if (cellHeightPx <= 0f || !cellHeightPx.isFinite() || density <= 0f || !density.isFinite()) {
        return 0.65f
    }
    val stripTopDp = CalendarThemes.variantFor(themeStyle).writingStripTopDp(metrics, rowCount, hasLunar)
    val stripTopPx = stripTopDp * density
    return (stripTopPx / cellHeightPx).coerceIn(0f, 1f)
}

/**
 * แหล่งความจริงเดียวของพื้นที่แตะเลขวันที่ในช่องวัน (EXPERIENCE.md):
 * อย่างน้อย `72×48dp` กึ่งกลางที่ตัวเลข จำกัดให้อยู่ภายในกรอบช่องวันนั้น ตามธีมที่ใช้อยู่
 */
fun dayNumberHitRect(
    cellLeftPx: Float,
    cellTopPx: Float,
    cellWidthPx: Float,
    cellHeightPx: Float,
    metrics: CalendarMetrics,
    rowCount: Int,
    density: Float,
    minWidthDp: Float = 72f,
    minHeightDp: Float = 48f,
    themeStyle: CalendarThemeStyle = metrics.themeStyle,
): CellRect {
    val variant = CalendarThemes.variantFor(themeStyle)
    val topPadDp = variant.dayNumberTopPadDp(rowCount)
    val numberHeightRatio = variant.dayNumberLineHeightRatio
    val topPadPx = topPadDp * density
    val numberRowHeightPx = metrics.dayNumberSize(rowCount).value * numberHeightRatio * density
    val centerX = cellLeftPx + cellWidthPx * 0.5f
    val centerY = cellTopPx + topPadPx + numberRowHeightPx * 0.5f

    val hitW = minOf(cellWidthPx, minWidthDp * density).coerceAtLeast(0f)
    val hitH = minOf(cellHeightPx, minHeightDp * density).coerceAtLeast(0f)

    val maxLeft = (cellLeftPx + cellWidthPx - hitW).coerceAtLeast(cellLeftPx)
    val maxTop = (cellTopPx + cellHeightPx - hitH).coerceAtLeast(cellTopPx)
    val left = (centerX - hitW * 0.5f).coerceIn(cellLeftPx, maxLeft)
    val top = (centerY - hitH * 0.5f).coerceIn(cellTopPx, maxTop)
    return CellRect(left = left, top = top, right = left + hitW, bottom = top + hitH)
}
