package com.thaicalendar.desk.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarFonts

/**
 * แป้นเลขอารบิก 3×4 ปุ่มละ 88×72dp ตาม DESIGN.md และ EXPERIENCE.md
 * - ใช้ได้ทั้ง PIN 4 หลัก และรหัสกู้ 8 หลัก
 * - เมื่อ [lockoutSeconds] > 0 แป้นจาง กดไม่มีผล และแสดงข้อความนับถอยหลัง
 */
@Composable
fun PinPad(
    title: String,
    enteredLength: Int,
    expectedLength: Int,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    errorMessage: String? = null,
    lockoutSeconds: Int = 0,
    onForgotPin: (() -> Unit)? = null,
    forgotLabel: String = "ลืม PIN",
) {
    val isLockedOut = lockoutSeconds > 0

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SettingsTags.PIN_PAD_ROOT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            color = CalendarColors.Navy,
            textAlign = TextAlign.Center,
        )

        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 18.sp,
                color = CalendarColors.PrintInk,
                textAlign = TextAlign.Center,
            )
        }

        // จุดแสดงจำนวนหลักที่ใส่แล้ว
        PinDotsRow(
            enteredLength = enteredLength,
            expectedLength = expectedLength,
            modifier = Modifier.testTag(SettingsTags.PIN_PAD_DOTS),
        )

        // ข้อความสถานะ (พัก 60 วินาที หรือ PIN ผิด)
        Box(
            modifier = Modifier.height(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isLockedOut) {
                Text(
                    text = "ลองใหม่ได้ใน $lockoutSeconds วินาที",
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CalendarColors.Red,
                    modifier = Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag(SettingsTags.PIN_PAD_LOCKOUT_TEXT),
                )
            } else if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CalendarColors.PrintInk,
                    modifier = Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag(SettingsTags.PIN_PAD_MESSAGE),
                )
            }
        }

        // แป้นตัวเลข 3×4 ปุ่มละ 88×72dp
        val padRows = listOf(
            listOf(1, 2, 3),
            listOf(4, 5, 6),
            listOf(7, 8, 9),
        )
        Column(
            modifier = Modifier.alpha(if (isLockedOut) 0.35f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            padRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { digit ->
                        PinDigitButton(
                            label = digit.toString(),
                            enabled = !isLockedOut,
                            testTag = SettingsTags.pinDigit(digit),
                            onClick = { onDigit(digit) },
                        )
                    }
                }
            }
            // แถวที่ 4: ว่าง | 0 | ลบ
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Spacer(modifier = Modifier.size(width = 88.dp, height = 72.dp))
                PinDigitButton(
                    label = "0",
                    enabled = !isLockedOut,
                    testTag = SettingsTags.pinDigit(0),
                    onClick = { onDigit(0) },
                )
                PinDigitButton(
                    label = "ลบ",
                    enabled = !isLockedOut && enteredLength > 0,
                    testTag = SettingsTags.PIN_PAD_DELETE_BTN,
                    onClick = onDelete,
                    isTextAction = true,
                )
            }
        }

        if (onForgotPin != null) {
            TextButton(
                onClick = onForgotPin,
                modifier = Modifier.testTag(SettingsTags.PIN_PAD_FORGOT_BTN),
            ) {
                Text(
                    text = forgotLabel,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = CalendarColors.Navy,
                )
            }
        }
    }
}

@Composable
private fun PinDotsRow(
    enteredLength: Int,
    expectedLength: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.semantics {
            contentDescription = "ใส่แล้ว $enteredLength จาก $expectedLength หลัก"
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until expectedLength) {
            if (expectedLength == 8 && i == 4) {
                Spacer(modifier = Modifier.width(8.dp))
            }
            val filled = i < enteredLength
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(if (filled) CalendarColors.Navy else CalendarColors.Paper)
                    .border(2.dp, CalendarColors.Navy, CircleShape),
            )
        }
    }
}

@Composable
private fun PinDigitButton(
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
    isTextAction: Boolean = false,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(2.dp, CalendarColors.Navy),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = CalendarColors.Paper,
            contentColor = CalendarColors.PrintInk,
            disabledContainerColor = CalendarColors.PaperEmpty,
            disabledContentColor = CalendarColors.PrintInk,
        ),
        modifier = Modifier
            .size(width = 88.dp, height = 72.dp)
            .testTag(testTag),
    ) {
        Text(
            text = label,
            fontFamily = if (isTextAction) CalendarFonts.Sarabun else CalendarFonts.Kanit,
            fontWeight = FontWeight.Bold,
            fontSize = if (isTextAction) 20.sp else 28.sp,
            color = CalendarColors.PrintInk,
        )
    }
}
