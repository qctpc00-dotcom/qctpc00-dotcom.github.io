package com.thaicalendar.desk.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.thaicalendar.desk.R

/**
 * ชุดฟอนต์ OFL แบบ static ที่ฝังในแอป (ไม่ดาวน์โหลดตอนรัน ใช้งานได้บน API 28+)
 */
object CalendarFonts {
    /** Kanit SemiBold/Bold — ธีมใหม่: เลขวันที่, ชื่อเดือนและปี, ปุ่มเดือนข้างเคียง, ชื่อวัน, ปุ่ม ? */
    val Kanit: FontFamily = FontFamily(
        Font(R.font.kanit_semibold, weight = FontWeight.SemiBold),
        Font(R.font.kanit_bold, weight = FontWeight.Bold),
    )

    /** Sarabun — ตัวหนังสือไทยขนาดเล็กทั้งหมดและการตั้งค่า */
    val Sarabun: FontFamily = FontFamily(
        Font(R.font.sarabun_regular, weight = FontWeight.Normal),
        Font(R.font.sarabun_medium, weight = FontWeight.Medium),
        Font(R.font.sarabun_semibold, weight = FontWeight.SemiBold),
        Font(R.font.sarabun_bold, weight = FontWeight.Bold),
        Font(R.font.sarabun_extrabold, weight = FontWeight.ExtraBold),
        Font(R.font.sarabun_extrabold_italic, weight = FontWeight.ExtraBold, style = FontStyle.Italic),
    )

    /** Noto Sans TC Medium/Bold (subset) — ธีมใหม่: อักษรจีนทั้งหมดของ :calendar */
    val NotoSansTc: FontFamily = FontFamily(
        Font(R.font.noto_sans_tc_medium, weight = FontWeight.Medium),
        Font(R.font.noto_sans_tc_bold, weight = FontWeight.Bold),
    )
}

val LocalCalendarThemeStyle = staticCompositionLocalOf { CalendarThemeStyle.DEFAULT }
val LocalCalendarThemeVariant = staticCompositionLocalOf<CalendarThemeVariant> { com.thaicalendar.desk.month.ModernCalendarTheme }
val LocalCalendarColors = staticCompositionLocalOf { CalendarColorPalette.Modern }
val LocalCalendarMetrics = staticCompositionLocalOf { CalendarMetrics.Compact }

/**
 * ธีมสว่างของปฏิทินไทยลายมือ: [CalendarThemeStyle.MODERN] (ค่าเริ่มต้น) หรือธีมของรุ่นที่ build อยู่ ([CalendarThemes])
 * ธีมที่รุ่นนี้ไม่มีจะใช้ธีมใหม่แทน
 *
 * เมื่อ [lockFontScale] เป็น true (ค่าเริ่มต้นของหน้าเดือน) จะตรึง `fontScale = 1f`
 * เพื่อให้ขนาดตัวอักษรในตารางเป็นหน่วย dp คงที่ไม่ขยายจนล้นช่องหรือทับแถบจดบน API 28–35
 * (หน้าการตั้งค่าให้ส่ง `lockFontScale = false` เพื่อให้ขยายตามระบบ)
 */
@Composable
fun CalendarTheme(
    sizeClass: CalendarSizeClass = CalendarSizeClass.COMPACT,
    themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    lockFontScale: Boolean = true,
    densityScale: Float = 1f,
    content: @Composable () -> Unit,
) {
    val variant = remember(themeStyle) { CalendarThemes.variantFor(themeStyle) }
    val colors = variant.palette
    val metrics = remember(sizeClass, variant) { variant.metrics(sizeClass) }
    val colorScheme = remember(colors) {
        lightColorScheme(
            primary = colors.red,
            onPrimary = colors.paper,
            secondary = colors.navy,
            onSecondary = colors.paper,
            background = colors.paper,
            onBackground = colors.printInk,
            surface = colors.paper,
            onSurface = colors.printInk,
            surfaceVariant = colors.paperEmpty,
            onSurfaceVariant = colors.printInk,
            outline = colors.gridLine,
        )
    }
    val currentDensity = LocalDensity.current
    // densityScale < 1: ย่อทั้งหน้าตามสัดส่วน (ใช้บนมือถือที่จอเล็กกว่าแบบแท็บเล็ต) — dp และ sp ย่อเท่ากันทุกจุด
    val effectiveDensity = remember(currentDensity, lockFontScale, densityScale) {
        if (lockFontScale) {
            Density(density = currentDensity.density * densityScale, fontScale = 1f)
        } else if (densityScale != 1f) {
            Density(density = currentDensity.density * densityScale, fontScale = currentDensity.fontScale)
        } else {
            currentDensity
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(
            LocalCalendarThemeStyle provides variant.style,
            LocalCalendarThemeVariant provides variant,
            LocalCalendarColors provides colors,
            LocalCalendarMetrics provides metrics,
            LocalDensity provides effectiveDensity,
            content = content,
        )
    }
}
