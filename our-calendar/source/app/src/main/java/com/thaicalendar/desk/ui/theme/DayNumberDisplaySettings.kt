package com.thaicalendar.desk.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * รูปแบบการแสดงตัวเลขวันที่บนหน้าเดือน (Story 24)
 */
enum class DayNumberDisplayMode(
    val storageKey: String,
    val label: String,
    val description: String,
) {
    NORMAL(
        storageKey = "normal",
        label = "ปกติ",
        description = "ตัวเลขเข้มชัด 100% (ค่าเริ่มต้น)",
    ),
    FADED(
        storageKey = "faded",
        label = "จางลง",
        description = "ตัวเลขจางทั้งปฏิทิน (45%)",
    ),
    FAINT(
        storageKey = "faint",
        label = "จางมาก",
        description = "ตัวเลขเป็นลายน้ำจาง (25%)",
    ),
    TOP_LEFT_SMALL(
        storageKey = "top_left_small",
        label = "เล็กมุมบน",
        description = "ย่อตัวเลขไว้ซ้ายบน เปิดพื้นที่กลางช่องให้เขียนเต็มๆ",
    ),
    AUTO_FADE_WITH_INK(
        storageKey = "auto_fade_with_ink",
        label = "จางอัตโนมัติ",
        description = "ช่องว่างเข้ม 100% · ช่องมีลายมือจางเหลือ 35%",
    ),
    HIDE_WITH_INK(
        storageKey = "hide_with_ink",
        label = "ซ่อนเลขเมื่อมีลายมือ",
        description = "ช่องว่างแสดงปกติ · ช่องมีลายมือซ่อนเลข (เหมาะกับเน้นอ่านลายมือ)",
    ),
    ;

    companion object {
        fun fromStorageKey(key: String?): DayNumberDisplayMode =
            entries.firstOrNull { it.storageKey == key } ?: NORMAL
    }
}

/**
 * การตั้งค่าตัวเลขวันที่และขอบขาวรอบเส้นหมึกบนหน้าเดือน (เก็บเฉพาะเครื่องใน SharedPreferences)
 */
data class DayNumberDisplaySettings(
    val mode: DayNumberDisplayMode = DayNumberDisplayMode.NORMAL,
    val inkHaloEnabled: Boolean = false,
) {
    /** ข้อความสรุปสั้นสำหรับ subtitle ของแถวในหน้าการตั้งค่าหลัก */
    fun mainRowSummary(): String =
        if (inkHaloEnabled) "${mode.label} · ขอบขาวเส้นหมึก" else mode.label

    companion object {
        val DEFAULT = DayNumberDisplaySettings()
    }
}

/**
 * สเปกการวาดตัวเลขวันที่ที่คำนวณแล้ว (pure Kotlin สำหรับแชร์ระหว่าง UI ทั้งสองรุ่นและ JVM unit test)
 */
data class DayNumberRenderSpec(
    val alpha: Float,
    val isHidden: Boolean,
    val isTopLeftSmall: Boolean,
)

fun resolveDayNumberRenderSpec(
    mode: DayNumberDisplayMode,
    hasInk: Boolean,
): DayNumberRenderSpec = when (mode) {
    DayNumberDisplayMode.NORMAL -> DayNumberRenderSpec(
        alpha = 1.0f,
        isHidden = false,
        isTopLeftSmall = false,
    )
    DayNumberDisplayMode.FADED -> DayNumberRenderSpec(
        alpha = 0.45f,
        isHidden = false,
        isTopLeftSmall = false,
    )
    DayNumberDisplayMode.FAINT -> DayNumberRenderSpec(
        alpha = 0.25f,
        isHidden = false,
        isTopLeftSmall = false,
    )
    DayNumberDisplayMode.TOP_LEFT_SMALL -> DayNumberRenderSpec(
        alpha = 0.90f,
        isHidden = false,
        isTopLeftSmall = true,
    )
    DayNumberDisplayMode.AUTO_FADE_WITH_INK -> DayNumberRenderSpec(
        alpha = if (hasInk) 0.35f else 1.0f,
        isHidden = false,
        isTopLeftSmall = false,
    )
    DayNumberDisplayMode.HIDE_WITH_INK -> DayNumberRenderSpec(
        alpha = 1.0f,
        isHidden = hasInk,
        isTopLeftSmall = false,
    )
}

/** ส่งค่าการแสดงตัวเลขวันที่และขอบขาวเส้นหมึกผ่าน CompositionLocal ไปยังหน้าเดือนและช่องวัน */
val LocalDayNumberDisplaySettings = staticCompositionLocalOf { DayNumberDisplaySettings.DEFAULT }
