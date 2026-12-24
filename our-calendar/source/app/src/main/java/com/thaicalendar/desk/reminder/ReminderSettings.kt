package com.thaicalendar.desk.reminder

import java.time.LocalDate

/**
 * โหมดเสียงเตือน (Story 15b — ผู้ใช้ตัดสิน 2026-12-12: ค่าเริ่มต้น = เสียงพูด)
 */
enum class ReminderSoundMode {
    /** เสียงพูดไทย (AI) ที่สร้างล่วงหน้าด้วย Google Cloud Text-to-Speech */
    VOICE,

    /** เสียงสัญญาณที่สร้างเองด้วยสคริปต์ (ทางสำรองเมื่อชื่อวันหยุดไม่มีคลิป) */
    CHIME,

    /** ปฏิทินของเรา: ไม่มีเสียง — ขึ้นการ์ดเตือนอย่างเดียว */
    SILENT,
    ;

    /** ค่าที่เก็บใน prefs — ห้ามเปลี่ยนโดยไม่ย้ายค่าเดิมของเครื่องที่ติดตั้งแล้ว */
    val storageKey: String
        get() = when (this) {
            VOICE -> "voice"
            CHIME -> "chime"
            SILENT -> "silent"
        }

    /** ชื่อที่แสดงในหน้าการเตือน (EXPERIENCE/DESIGN settings-row) */
    val displayThai: String
        get() = when (this) {
            VOICE -> "เสียงพูด (AI)"
            CHIME -> "เสียงสัญญาณ"
            SILENT -> "ไม่มีเสียง"
        }

    companion object {
        val DEFAULT: ReminderSoundMode = VOICE

        /** ค่าเก่า/ค่าเสีย/ไม่รู้จัก → [DEFAULT] (เสียงพูด) */
        fun fromStorageKey(raw: String?): ReminderSoundMode =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

/**
 * ค่าการเตือน CAP-13 (EXPERIENCE settings-row การเตือน) — story 13 ใช้ค่าเริ่มต้น หน้าแก้ค่าอยู่ story 14
 * เวลาเก็บเป็นนาทีนับจากเที่ยงคืน (0..1439)
 */
data class ReminderSettings(
    val wanPhraOn: Boolean = true,
    val holidayOn: Boolean = true,
    val stickerOn: Boolean = true,
    val eveOn: Boolean = true,
    val eveMinuteOfDay: Int = DEFAULT_EVE_MINUTE,
    val morningOn: Boolean = true,
    val morningMinuteOfDay: Int = DEFAULT_MORNING_MINUTE,
    /** Story 15b: เสียงพูด (AI) หรือเสียงสัญญาณ */
    val soundMode: ReminderSoundMode = ReminderSoundMode.DEFAULT,
) {
    /** ปิดทุกประเภท หรือปิดทั้งสองช่วงเวลา = ไม่ตั้งเตือนเลย */
    val isAnythingEnabled: Boolean get() = (wanPhraOn || holidayOn || stickerOn) && (eveOn || morningOn)

    fun isTimingOn(timing: ReminderTiming): Boolean = when (timing) {
        ReminderTiming.EVE -> eveOn
        ReminderTiming.MORNING -> morningOn
    }

    fun minuteOfDay(timing: ReminderTiming): Int = when (timing) {
        ReminderTiming.EVE -> eveMinuteOfDay
        ReminderTiming.MORNING -> morningMinuteOfDay
    }.coerceIn(0, MINUTES_PER_DAY - 1)

    /**
     * Story 14: ปรับเวลาให้อยู่ในช่วงที่อนุญาตและตรงจังหวะ 15 นาที (ปัดลง แล้ว coerce เข้าช่วง)
     * กันค่าเก่า/ค่าเสียใน prefs — เย็นอยู่หลังเช้าเสมอ ตัวคำนวณจึงไม่ต้องรู้เรื่องลำดับเวลา
     */
    fun sanitized(): ReminderSettings = copy(
        eveMinuteOfDay = sanitizeMinute(ReminderTiming.EVE, eveMinuteOfDay),
        morningMinuteOfDay = sanitizeMinute(ReminderTiming.MORNING, morningMinuteOfDay),
    )

    /** ตั้งเวลาของช่วง [timing] (ผ่าน [sanitized]) */
    fun withMinute(timing: ReminderTiming, minute: Int): ReminderSettings = when (timing) {
        ReminderTiming.EVE -> copy(eveMinuteOfDay = minute)
        ReminderTiming.MORNING -> copy(morningMinuteOfDay = minute)
    }.sanitized()

    companion object {
        const val DEFAULT_EVE_MINUTE = 18 * 60
        const val DEFAULT_MORNING_MINUTE = 7 * 60
        const val MINUTES_PER_DAY = 24 * 60
        const val STEP_MINUTES = 15

        /** เช้าวันนั้น 04:00–11:45 (ผู้ใช้ตัดสิน 2026-12-10) */
        val MORNING_RANGE: IntRange = 4 * 60..11 * 60 + 45

        /** เย็นวันก่อน 12:00–22:00 (ผู้ใช้ตัดสิน 2026-12-10) */
        val EVE_RANGE: IntRange = 12 * 60..22 * 60

        val DEFAULT = ReminderSettings()

        fun allowedRange(timing: ReminderTiming): IntRange = when (timing) {
            ReminderTiming.EVE -> EVE_RANGE
            ReminderTiming.MORNING -> MORNING_RANGE
        }

        /** เวลาที่เลือกได้ทั้งหมดของช่วง [timing] ทีละ 15 นาที */
        fun allowedMinutes(timing: ReminderTiming): List<Int> =
            (allowedRange(timing) step STEP_MINUTES).toList()

        fun sanitizeMinute(timing: ReminderTiming, minute: Int): Int {
            val range = allowedRange(timing)
            val clamped = minute.coerceIn(range.first, range.last)
            return clamped - Math.floorMod(clamped - range.first, STEP_MINUTES)
        }
    }
}

/** เวลาแบบเลขอารบิก 24 ชั่วโมง เช่น `18:00` (DESIGN settings-row) */
fun formatMinuteOfDay(minuteOfDay: Int): String {
    val m = Math.floorMod(minuteOfDay, ReminderSettings.MINUTES_PER_DAY)
    return "%02d:%02d".format(java.util.Locale.US, m / 60, m % 60)
}

/**
 * กุญแจของครั้งเตือน = วันเป้าหมาย + ช่วงเวลา ใช้กันยิงซ้ำ (เทียบลำดับ ไม่ใช่เวลานาฬิกา จึงทนนาฬิกาถอยหลัง)
 * ลำดับตามเวลาจริง: เย็นวันก่อน (EVE) ของวัน D มาก่อนเช้า (MORNING) ของวัน D และก่อนทุกครั้งของวัน D+1
 */
data class ReminderSlotKey(
    val targetDate: LocalDate,
    val timing: ReminderTiming,
) : Comparable<ReminderSlotKey> {
    override fun compareTo(other: ReminderSlotKey): Int {
        val byDate = targetDate.compareTo(other.targetDate)
        return if (byDate != 0) byDate else timing.ordinal.compareTo(other.timing.ordinal)
    }

    /** รูปแบบเก็บถาวร เช่น `2026-12-16|EVE` */
    fun encode(): String = "$targetDate$SEPARATOR${timing.name}"

    companion object {
        private const val SEPARATOR = "|"

        /** ถอดจาก [encode]; ข้อมูลเสียหรือไม่รู้จัก → `null` (ถือว่ายังไม่เคยยิง) */
        fun decode(raw: String?): ReminderSlotKey? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(SEPARATOR)
            if (parts.size != 2) return null
            return try {
                ReminderSlotKey(LocalDate.parse(parts[0]), ReminderTiming.valueOf(parts[1]))
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** ข้อมูลสติ๊กเกอร์สำหรับแสดงบนการ์ดเตือน (Kotlin ล้วน เพื่อส่งผ่าน Intent/ReminderBus) */
data class ReminderStickerItem(
    val stickerTypeId: String,
    val labelThai: String,
    val iconKey: String? = null,
    val colorKey: String? = null,
)

/** ครั้งเตือนหนึ่งครั้งที่คำนวณได้ */
data class ReminderSlot(
    /** เวลาเตือนตามนาฬิกาผนัง (epoch ms) */
    val fireAtEpochMs: Long,
    val targetDate: LocalDate,
    val timing: ReminderTiming,
    /** ข้อความการ์ดจาก [ReminderMessageBuilder] */
    val message: String,
    /** แสดงดอกบัวบนการ์ด (วันพระหรือวันสำคัญทางพุทธ และเปิดเตือนวันพระ) */
    val isWanPhra: Boolean,
    /**
     * Story 15b: คีย์คลิปเสียงพูดของ [VoiceClipKeys] ตามลำดับที่ต้องพูด (ว่าง = ใช้เสียงสัญญาณ)
     * เก็บไว้ใน slot เพื่อให้เปลี่ยนโหมดเสียงแล้วมีผลกับการเตือนครั้งถัดไปทันทีโดยไม่ต้องตั้งเวลาใหม่
     */
    val voiceClips: List<String> = emptyList(),
    /** Story 22: แถบป้าย "มีนัด: ..." กรณีตรงวันพระ/วันหยุด */
    val stickerBanner: String? = null,
    /** Story 22: รายการสติ๊กเกอร์ที่เตือนในวันนั้นสำหรับแสดงไอคอน/ชิปบนการ์ด */
    val stickerItems: List<ReminderStickerItem> = emptyList(),
) {
    val key: ReminderSlotKey get() = ReminderSlotKey(targetDate, timing)
}

/**
 * ความพร้อมของการเตือน (notice-bar "ปฏิทินเตือนไม่ได้ เรียกคนดูแลเครื่อง")
 * แต่ละสาเหตุหายเองเมื่อกลับมาพร้อม: ตั้งเวลาได้ / เล่นเสียงสำเร็จครั้งถัดไป
 */
data class ReminderHealth(
    val cannotSchedule: Boolean = false,
    val soundFailed: Boolean = false,
) {
    val isUnavailable: Boolean get() = cannotSchedule || soundFailed

    companion object {
        val OK = ReminderHealth()
    }
}
