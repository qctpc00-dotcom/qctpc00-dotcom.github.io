package com.thaicalendar.desk.ink

import android.content.Context
import android.content.SharedPreferences
import java.util.EnumMap

/**
 * สีปากกา 3 สีของหน้าเดือน (A1, Story 7) — แหล่งเดียวของค่า ARGB, ชื่อบนปุ่ม และชื่อที่ TalkBack อ่าน
 */
enum class PenColor(
    val argb: Int,
    /** ชื่อไทยใต้ไอคอนบนปุ่ม */
    val label: String,
    /** ชื่อที่ TalkBack อ่าน (ต่อท้าย " เลือกอยู่" เมื่อเลือกอยู่) */
    val talkBackName: String,
    /** ค่าที่เก็บใน SharedPreferences (ห้ามเปลี่ยนหลังปล่อยใช้) */
    val prefValue: String,
) {
    BLUE(0xFF1546B0.toInt(), "น้ำเงิน", "ปากกาน้ำเงิน", "blue"),
    RED(0xFFC81E28.toInt(), "แดง", "ปากกาแดง", "red"),
    BLACK(0xFF1A1A1A.toInt(), "ดำ", "ปากกาดำ", "black"),
    ;

    companion object {
        val DEFAULT: PenColor = BLUE

        fun fromPrefValue(value: String?): PenColor =
            entries.firstOrNull { it.prefValue == value } ?: DEFAULT
    }
}

/**
 * ขนาดหัวปากกา 5 ระดับ (ต่อยอด CAP-3, Story 18) — จำแยกตามสีปากกา
 * ค่าเริ่มต้นของทุกสีคือ [NORMAL] (`1.0×` เท่าขนาดปัจจุบัน)
 */
enum class PenBrushSize(
    val multiplier: Float,
    /** ชื่อสั้นภาษาไทย */
    val label: String,
    /** ชื่อที่ TalkBack อ่านบนปุ่มจุดกลม */
    val talkBackName: String,
    /** เส้นผ่านศูนย์กลางจุดกลมบนแผงลอย `brush-size-popover` (dp) */
    val popoverDotDp: Int,
    /** เส้นผ่านศูนย์กลางจุดสีมุมขวาบนปุ่มปากกาใน `tool-rail` (dp) */
    val badgeDotDp: Int,
    /** ค่าที่เก็บใน SharedPreferences (ห้ามเปลี่ยนหลังปล่อยใช้) */
    val prefValue: String,
) {
    EXTRA_SMALL(0.55f, "เล็กมาก", "ขนาดหัวปากกา เล็กมาก", 6, 5, "xs"),
    SMALL(0.75f, "เล็ก", "ขนาดหัวปากกา เล็ก", 9, 7, "small"),
    NORMAL(1.0f, "ปกติ", "ขนาดหัวปากกา ปกติ", 12, 9, "normal"),
    LARGE(1.6f, "ใหญ่", "ขนาดหัวปากกา ใหญ่", 17, 12, "large"),
    EXTRA_LARGE(2.4f, "ใหญ่มาก", "ขนาดหัวปากกา ใหญ่มาก", 23, 15, "xl"),
    ;

    companion object {
        val DEFAULT: PenBrushSize = NORMAL

        fun defaultMap(): Map<PenColor, PenBrushSize> =
            PenColor.entries.associateWith { DEFAULT }

        fun fromPrefValue(value: String?): PenBrushSize =
            entries.firstOrNull { it.prefValue == value } ?: DEFAULT
    }
}

/** เครื่องมือที่เลือกบน `tool-rail` (`NONE` = ปลดการเลือกเพื่อดู/แตะวันที่โดยไม่เผลอเขียน; ยางลบไม่ถูกจำข้ามการเปิดแอป) */
enum class ToolMode { NONE, PEN, ERASER }

/** สถานะ `tool-rail` ที่ ViewModel ส่งให้ UI (แยกจาก `MonthUiState`) */
data class ToolState(
    val mode: ToolMode = ToolMode.PEN,
    val penColor: PenColor = PenColor.DEFAULT,
    val penBrushSizes: Map<PenColor, PenBrushSize> = PenBrushSize.defaultMap(),
    val isBrushSizePopoverOpen: Boolean = false,
    val canUndo: Boolean = false,
    /** มีขั้นที่เพิ่งย้อนและทำซ้ำได้ในขอบเขตที่เห็น (เดือน / วันใน `day-sheet`) → แสดงปุ่ม "ทำซ้ำ" */
    val canRedo: Boolean = false,
) {
    val activePenBrushSize: PenBrushSize
        get() = penBrushSizes[penColor] ?: PenBrushSize.DEFAULT

    val activeStrokeWidthMultiplier: Float
        get() = activePenBrushSize.multiplier

    fun brushSizeFor(color: PenColor): PenBrushSize =
        penBrushSizes[color] ?: PenBrushSize.DEFAULT

    companion object {
        val DEFAULT = ToolState()
    }
}

/** ที่จำสีปากกาล่าสุดและขนาดหัวปากกาแยกตามสีข้ามการเปิดแอป/เครื่อง */
interface ToolPreferences {
    /** อ่านไม่ได้ → [PenColor.DEFAULT] */
    fun loadPenColor(): PenColor

    fun savePenColor(color: PenColor)

    /** อ่านไม่ได้ → [PenBrushSize.DEFAULT] */
    fun loadPenBrushSize(color: PenColor): PenBrushSize = PenBrushSize.DEFAULT

    fun savePenBrushSize(color: PenColor, size: PenBrushSize) {}
}

/** ตัวจริงบน Android: เก็บใน `SharedPreferences` ของแอป */
class SharedPreferencesToolPreferences(context: Context) : ToolPreferences {
    private val prefs: SharedPreferences? = try {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    } catch (_: Exception) {
        null
    }

    override fun loadPenColor(): PenColor = try {
        PenColor.fromPrefValue(prefs?.getString(KEY_PEN_COLOR, null))
    } catch (_: Exception) {
        PenColor.DEFAULT
    }

    override fun savePenColor(color: PenColor) {
        try {
            prefs?.edit()?.putString(KEY_PEN_COLOR, color.prefValue)?.apply()
        } catch (_: Exception) {
            // เก็บสีไม่ได้ไม่ควรขวางการเขียน — เปิดใหม่จะได้สีเริ่มต้น
        }
    }

    override fun loadPenBrushSize(color: PenColor): PenBrushSize = try {
        PenBrushSize.fromPrefValue(prefs?.getString(brushSizeKey(color), null))
    } catch (_: Exception) {
        PenBrushSize.DEFAULT
    }

    override fun savePenBrushSize(color: PenColor, size: PenBrushSize) {
        try {
            prefs?.edit()?.putString(brushSizeKey(color), size.prefValue)?.apply()
        } catch (_: Exception) {
            // เก็บขนาดไม่ได้ไม่ควรขวางการเขียน — เปิดใหม่จะได้ขนาดเริ่มต้น
        }
    }

    companion object {
        const val PREFS_NAME: String = "tool_preferences"
        const val KEY_PEN_COLOR: String = "pen_color"
        fun brushSizeKey(color: PenColor): String = "pen_size_${color.prefValue}"
    }
}

/** ตัวในหน่วยความจำ สำหรับเทสต์และ preview */
class InMemoryToolPreferences(
    private var stored: PenColor = PenColor.DEFAULT,
    initialBrushSizes: Map<PenColor, PenBrushSize> = emptyMap(),
) : ToolPreferences {
    var saveCount: Int = 0
        private set
    var sizeSaveCount: Int = 0
        private set
    private val storedSizes = EnumMap<PenColor, PenBrushSize>(PenColor::class.java).apply {
        for (color in PenColor.entries) {
            put(color, initialBrushSizes[color] ?: PenBrushSize.DEFAULT)
        }
    }

    override fun loadPenColor(): PenColor = stored

    override fun savePenColor(color: PenColor) {
        stored = color
        saveCount++
    }

    override fun loadPenBrushSize(color: PenColor): PenBrushSize =
        storedSizes[color] ?: PenBrushSize.DEFAULT

    override fun savePenBrushSize(color: PenColor, size: PenBrushSize) {
        storedSizes[color] = size
        sizeSaveCount++
    }
}
