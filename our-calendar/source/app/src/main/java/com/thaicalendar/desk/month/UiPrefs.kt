package com.thaicalendar.desk.month

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.thaicalendar.desk.ui.theme.CalendarColorPalette

/** ค่าหน้าตาของ "ปฏิทินของเรา" (โหมดมืด) — เก็บใน SharedPreferences */
object UiPrefs {
    private const val PREFS = "ui_prefs"
    val dark = mutableStateOf(false)
    private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        loaded = true
        dark.value = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("dark", false)
    }

    fun setDark(context: Context, value: Boolean) {
        dark.value = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("dark", value).apply()
    }

    /** ชุดสีโหมดมืด: พื้นเขียวเข้มเกือบดำ ตัวอักษรเขียวอมฟ้าสว่าง ส้มแดงอ่อนลง */
    val DarkPalette = CalendarColorPalette.Modern.copy(
        paper = Color(0xFF18211F),
        paperEmpty = Color(0xFF111816),
        emptyBorder = Color(0xFF22302D),
        navy = Color(0xFF4FC2B6),
        navyPressed = Color(0xFF3AA095),
        saturday = Color(0xFF6BB8DE),
        red = Color(0xFFFF8566),
        redPressed = Color(0xFFE0694B),
        gridLine = Color(0xFF3A5552),
        stripLine = Color(0xFF2A3D3B),
        daySheetStripLine = Color(0xFF3A5552),
        daySheetRuleLine = Color(0xFF2A3D3B),
        lotusFill = Color(0xFF5A3A30),
        selected = Color(0xFF3B3420),
        printInk = Color(0xFFE3EFEC),
    )
}

val LocalIsDarkCalendar = staticCompositionLocalOf { false }

/** เลือกสีตามโหมด (สว่าง/มืด) สำหรับสีที่กำหนดตายตัวในหน้าใหม่ๆ */
@Composable
internal fun tone(light: Color, dark: Color): Color = if (LocalIsDarkCalendar.current) dark else light
