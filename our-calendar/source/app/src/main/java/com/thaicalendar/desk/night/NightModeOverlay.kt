package com.thaicalendar.desk.night

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thaicalendar.desk.month.consumeAllAndDismissOnUp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import java.time.ZonedDateTime

object NightModeTags {
    const val NIGHT_OVERLAY = "night_mode_overlay"
    const val NIGHT_CONTENT = "night_mode_content"
    const val NIGHT_CLOCK_TEXT = "night_mode_clock_text"
    const val NIGHT_DATE_TEXT = "night_mode_date_text"
}

/** สีตัวอักษรขาวนวลลดความจ้าบนพื้นดำสนิท (DESIGN.md night-screen: คอนทราสต์ ~14.4:1) */
private val NightSoftWhite = Color(0xFFD8D6D0)

/**
 * ปรับความสว่างเฉพาะหน้าต่างแอป (`window.attributes.screenBrightness`) ขณะแสดง `night-screen` (~5%)
 * และคืนค่าเดิมของระบบ (`BRIGHTNESS_OVERRIDE_NONE`) ทันทีเมื่อออก — ไม่ต้องขอสิทธิ์ `WRITE_SETTINGS`
 */
internal fun applyWindowNightDim(window: Window, dimmed: Boolean) {
    val target = if (dimmed) {
        NightModeSettings.DIM_SCREEN_BRIGHTNESS
    } else {
        WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
    val attrs = window.attributes
    if (attrs.screenBrightness != target) {
        attrs.screenBrightness = target
        window.attributes = attrs
    }
}

/**
 * หน้าจอกลางคืน `night-screen` (CAP-8, DESIGN.md / EXPERIENCE.md):
 * - พื้นหลังดำสนิทเต็มจอ ทับหน้าเดือน/แถบหัว/tool-rail
 * - แสดงเฉพาะนาฬิกา 24 ชั่วโมง `HH:mm` (Kanit 112dp compact / 132dp regular) กับวันที่เต็ม (Sarabun 28dp / 32dp)
 * - ขยับกลุ่มข้อความรายนาทีภายใน ±16dp × ±12dp กันจอเบิร์น
 * - แตะที่ใดก็ได้ 1 ครั้ง (หรือกด Back) = ปลุกกลับหน้าเดือนทันที กิน touch ทั้งหมดไม่ให้เกิดจุดหมึกหรือกดปุ่มข้างใต้
 */
@Composable
fun NightModeOverlay(
    dateTime: ZonedDateTime,
    onWake: () -> Unit,
    modifier: Modifier = Modifier,
    fullScreenHeightDp: Dp? = null,
) {
    val currentOnWake by rememberUpdatedState(onWake)
    BackHandler { currentOnWake() }

    val minuteOfDay = dateTime.hour * 60 + dateTime.minute
    val clockText = NightModeSettings.formatNightClock(dateTime)
    val dateText = NightModeSettings.formatNightDateThai(dateTime.toLocalDate())
    val (offsetXDp, offsetYDp) = NightModeSettings.burnInOffsetDp(minuteOfDay)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag(NightModeTags.NIGHT_OVERLAY)
            .consumeAllAndDismissOnUp { currentOnWake() },
    ) {
        val sizeClass = CalendarSizeClass.fromFullHeightDp(fullScreenHeightDp ?: maxHeight)
        val isRegular = sizeClass == CalendarSizeClass.REGULAR
        val density = LocalDensity.current
        val clockFontSize = with(density) { (if (isRegular) 132.dp else 112.dp).toSp() }
        val dateFontSize = with(density) { (if (isRegular) 32.dp else 28.dp).toSp() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .displayCutoutPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .offset(x = offsetXDp.dp, y = offsetYDp.dp)
                    .semantics(mergeDescendants = true) {
                        paneTitle = "โหมดกลางคืน $clockText $dateText"
                        onClick(label = "ปลุกหน้าจอปฏิทิน") {
                            currentOnWake()
                            true
                        }
                    }
                    .testTag(NightModeTags.NIGHT_CONTENT),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = clockText,
                    fontFamily = CalendarFonts.Kanit,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = clockFontSize,
                    lineHeight = clockFontSize,
                    color = NightSoftWhite,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(NightModeTags.NIGHT_CLOCK_TEXT),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = dateText,
                    fontFamily = CalendarFonts.Sarabun,
                    fontWeight = FontWeight.Medium,
                    fontSize = dateFontSize,
                    color = NightSoftWhite,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(NightModeTags.NIGHT_DATE_TEXT),
                )
            }
        }
    }
}
