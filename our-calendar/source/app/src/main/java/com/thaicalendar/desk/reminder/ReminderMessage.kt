package com.thaicalendar.desk.reminder

import com.thaicalendar.calendar.DayInfo
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.ResolvedSticker

/** เวลาเตือนเทียบกับวันเป้าหมาย */
enum class ReminderTiming {
    /** เย็นวันก่อน — วันเป้าหมายคือพรุ่งนี้ */
    EVE,

    /** เช้าวันนั้น — วันเป้าหมายคือวันนี้ */
    MORNING,
}

/**
 * แผนเสียงพูดของการเตือนหนึ่งครั้ง (Story 15b) — คีย์ของ [VoiceClipKeys] เรียงตามลำดับที่ต้องพูด
 *
 * @property leadKey วลีนำเต็มประโยคตามตาราง "ข้อความเตือน" (เช่น "พรุ่งนี้วันพระ", "พรุ่งนี้วันหยุด")
 * @property segments ท่อนต่อท้าย: "และวันหยุด", "ชดเชย", ชื่อวันหยุด
 */
data class Speech(
    val leadKey: String,
    val segments: List<String> = emptyList(),
) {
    /** คีย์ทั้งหมดตามลำดับที่ต้องพูด */
    val keys: List<String> get() = listOf(leadKey) + segments
}

/**
 * ผลลัพธ์ข้อความเตือนสำหรับแสดงบน `reminder-card` (Story 22)
 * @property headline ข้อความหัวการ์ดตัวใหญ่สีแดง
 * @property stickerBanner แถบป้าย `"มีนัด: ..."` กรณีตรงกับวันพระ/วันหยุดด้วย (`null` เมื่อเป็นนัดสติ๊กเกอร์เดี่ยวหรือไม่มีสติ๊กเกอร์)
 */
data class ReminderMessageResult(
    val headline: String,
    val stickerBanner: String? = null,
)

/**
 * สร้างข้อความเตือน + แผนเสียงพูดของ CAP-13 ตามตาราง "ข้อความเตือน" ใน EXPERIENCE.md
 * Kotlin ล้วน ไม่รู้เรื่อง UI และไม่มี `R` — story 13 ใช้แสดงในการ์ด, story 14 ใช้ในปุ่มลองฟัง,
 * story 15b ใช้ [speech] ส่งคีย์คลิปเสียงพูดไปกับ alarm, story 22 รองรับนัดสติ๊กเกอร์
 *
 * [buildWithStickers] และ [speech] อ่านตัวแปรชุดเดียวกัน (วันพระ/วันสำคัญทางพุทธ/ชื่อวันหยุด/ชดเชย/สติ๊กเกอร์)
 * ข้อความที่พูดจึงตรงกับการ์ดเสมอ
 */
object ReminderMessageBuilder {

    /** คืนค่าเฉพาะข้อความหัวการ์ด (backward-compatible สำหรับวันพระ/วันหยุด) */
    fun build(
        timing: ReminderTiming,
        dayInfo: DayInfo,
        holiday: ResolvedHoliday?,
        wanPhraOn: Boolean,
        holidayOn: Boolean,
    ): String? = buildWithStickers(
        timing = timing,
        dayInfo = dayInfo,
        holiday = holiday,
        wanPhraOn = wanPhraOn,
        holidayOn = holidayOn,
        stickers = emptyList(),
        stickerOn = false,
    )?.headline

    /**
     * สร้างข้อความหัวการ์ด + แถบป้ายสติ๊กเกอร์ (Story 22)
     * @param dayInfo ข้อมูลของ**วันเป้าหมาย** (EVE = พรุ่งนี้, MORNING = วันนี้)
     * @param holiday วันหยุดของวันเป้าหมาย (ชื่อรวมการแก้ของคนดูแลแล้ว) หรือ `null`
     * @param wanPhraOn สวิตช์เตือนวันพระ (ครอบคลุมวันสำคัญทางพุทธด้วย)
     * @param holidayOn สวิตช์เตือนวันหยุด
     * @param stickers สติ๊กเกอร์ที่แสดงผลในวันเป้าหมาย
     * @param stickerOn สวิตช์รวมเตือนนัดสติ๊กเกอร์
     * @return [ReminderMessageResult] หรือ `null` ถ้าวันนั้นไม่มีอะไรต้องเตือน
     */
    fun buildWithStickers(
        timing: ReminderTiming,
        dayInfo: DayInfo,
        holiday: ResolvedHoliday?,
        wanPhraOn: Boolean,
        holidayOn: Boolean,
        stickers: List<ResolvedSticker> = emptyList(),
        stickerOn: Boolean = true,
    ): ReminderMessageResult? {
        val parts = parts(dayInfo, holiday, wanPhraOn, holidayOn)
        val activeStickers = activeRemindStickers(stickers, stickerOn)
        val prefix = prefixOf(timing)
        val holidayPart = holidayPart(parts.holidayName)
        val baseHeadline = when {
            parts.religious != null && parts.showHoliday -> "$prefix${parts.religious} และ$holidayPart"
            parts.religious != null -> "$prefix${parts.religious}"
            parts.showHoliday -> "$prefix$holidayPart"
            else -> null
        }
        if (baseHeadline != null) {
            val banner = if (activeStickers.isNotEmpty()) {
                "มีนัด: ${activeStickers.joinToString(" · ") { it.labelThai.trim() }}"
            } else {
                null
            }
            return ReminderMessageResult(headline = baseHeadline, stickerBanner = banner)
        }
        if (activeStickers.isEmpty()) return null
        val names = activeStickers.map { it.labelThai.trim() }
        return ReminderMessageResult(
            headline = "${prefix}มีนัด ${formatStickerHeadlineList(names)}",
            stickerBanner = null,
        )
    }

    /**
     * แผนเสียงพูดของวันเดียวกัน (Story 15b + Story 22) — ต่อคลิปเป็นท่อน
     * @return `null` = พูดไม่ได้ทั้งการเตือน (ไม่มีอะไรต้องเตือน หรือชื่อวันหยุดไม่มีคลิป) → ใช้เสียงสัญญาณแทน
     */
    fun speech(
        timing: ReminderTiming,
        dayInfo: DayInfo,
        holiday: ResolvedHoliday?,
        wanPhraOn: Boolean,
        holidayOn: Boolean,
        stickers: List<ResolvedSticker> = emptyList(),
        stickerOn: Boolean = true,
    ): Speech? {
        val parts = parts(dayInfo, holiday, wanPhraOn, holidayOn)
        val activeStickers = activeRemindStickers(stickers, stickerOn)
        val religious = parts.religious
        val hasBase = religious != null || parts.showHoliday
        if (!hasBase && activeStickers.isEmpty()) return null

        val stickerSegments = stickerNameSegments(activeStickers)
        val eve = timing == ReminderTiming.EVE
        if (!hasBase) {
            val leadKey = if (eve) VoiceClipKeys.LEAD_EVE_STICKER else VoiceClipKeys.LEAD_MORNING_STICKER
            return Speech(leadKey = leadKey, segments = stickerSegments)
        }

        // ชื่อวันหยุดที่ไม่มีคลิป = พูดไม่ได้ทั้งการเตือน (เสียงสัญญาณแทน) — การ์ดยังแสดงตามเดิม
        val holidayName = parts.holidayName
        val holidaySegments: List<String> = when {
            !parts.showHoliday || holidayName == null || holidayName.isEmpty() -> emptyList()
            else -> holidaySegments(holidayName) ?: return null
        }

        val leadKey = when {
            religious == null -> if (eve) VoiceClipKeys.LEAD_EVE_HOLIDAY else VoiceClipKeys.LEAD_MORNING_HOLIDAY
            religious == WAN_PHRA && !parts.showHoliday ->
                if (eve) VoiceClipKeys.LEAD_EVE_WAN_PHRA else VoiceClipKeys.LEAD_MORNING_WAN_PHRA
            religious == WAN_PHRA -> if (eve) VoiceClipKeys.LEAD_EVE_BOTH else VoiceClipKeys.LEAD_MORNING_BOTH
            else -> observanceKey(religious, timing) ?: return null
        }

        // วันสำคัญทางพุทธ + วันหยุดชื่ออื่น: วลีนำเป็น "พรุ่งนี้วันมาฆบูชา" จึงต้องมีท่อน "และวันหยุด" ต่อท้าย
        val conjunction = if (religious != null && religious != WAN_PHRA && parts.showHoliday) {
            listOf(VoiceClipKeys.AND_HOLIDAY)
        } else {
            emptyList()
        }
        val stickerTail = if (activeStickers.isNotEmpty()) {
            listOf(VoiceClipKeys.AND_STICKER) + stickerSegments
        } else {
            emptyList()
        }
        return Speech(leadKey = leadKey, segments = conjunction + holidaySegments + stickerTail)
    }

    /** คัดเฉพาะสติ๊กเกอร์ที่เปิดเตือนรายดวงและเรียงตามลำดับมาตรฐานก่อนสร้างเอง */
    fun activeRemindStickers(
        stickers: List<ResolvedSticker>,
        stickerOn: Boolean,
    ): List<ResolvedSticker> {
        if (!stickerOn || stickers.isEmpty()) return emptyList()
        return stickers
            .filter { it.isRemindEnabled && it.labelThai.isNotBlank() }
            .distinctBy { it.stickerTypeId }
            .sortedWith(STICKER_ORDER_COMPARATOR)
    }

    private fun formatStickerHeadlineList(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        2 -> "${names[0]} และ${names[1]}"
        else -> "${names.dropLast(1).joinToString(" · ")} และ${names.last()}"
    }

    private fun stickerNameSegments(activeStickers: List<ResolvedSticker>): List<String> {
        val builtInKeys = activeStickers.mapNotNull { sticker ->
            sticker.type?.id?.let { VoiceClipKeys.STICKER_BY_ID[it] }
        }
        return when (builtInKeys.size) {
            0 -> emptyList()
            1 -> builtInKeys
            else -> builtInKeys.dropLast(1) + VoiceClipKeys.AND_CONJUNCTION + builtInKeys.last()
        }
    }

    private val STICKER_ORDER_COMPARATOR = Comparator<ResolvedSticker> { a, b ->
        val ta = a.type
        val tb = b.type
        when {
            ta != null && tb != null -> ta.ordinal.compareTo(tb.ordinal)
            ta != null && tb == null -> -1
            ta == null && tb != null -> 1
            else -> a.stickerTypeId.compareTo(b.stickerTypeId)
        }
    }

    /** ตัวแปรที่ทั้ง [build] และ [speech] ใช้ร่วมกัน (แหล่งเดียวของ "วันนั้นมีอะไร") */
    private class Parts(
        val religious: String?,
        /** ชื่อวันหยุด (ตัดช่องว่างแล้ว) หรือ `null` = ไม่มีวันหยุด/ปิดสวิตช์เตือนวันหยุด */
        val holidayName: String?,
        val showHoliday: Boolean,
    )

    private fun parts(
        dayInfo: DayInfo,
        holiday: ResolvedHoliday?,
        wanPhraOn: Boolean,
        holidayOn: Boolean,
    ): Parts {
        val lunar = dayInfo.thaiLunar
        // ไม่รู้ชนิดปี = ห้ามเดาวันสำคัญทางพุทธ (เอนจินคืนรายการว่างอยู่แล้ว กันซ้ำอีกชั้น)
        val observanceName = if (wanPhraOn && lunar?.yearType != null) {
            dayInfo.buddhistObservances.firstOrNull()?.let(ThaiText::buddhistObservanceName)
        } else {
            null
        }
        val religious = observanceName ?: if (wanPhraOn && lunar?.isWanPhra == true) WAN_PHRA else null

        val holidayName = if (holidayOn && holiday != null) holiday.name.trim() else null
        // วันหยุดชื่อเดียวกับวันพุทธ (เช่น วันมาฆบูชา) ไม่แสดงซ้ำ
        val showHoliday = holidayName != null && holidayName != observanceName
        return Parts(religious = religious, holidayName = holidayName, showHoliday = showHoliday)
    }

    private fun prefixOf(timing: ReminderTiming): String = when (timing) {
        ReminderTiming.EVE -> "พรุ่งนี้"
        ReminderTiming.MORNING -> "วันนี้"
    }

    private fun holidayPart(holidayName: String?): String =
        holidayName?.takeIf { it.isNotEmpty() }?.let { "$HOLIDAY $it" } ?: HOLIDAY

    /** คีย์ของ "พรุ่งนี้/วันนี้ + ชื่อวันสำคัญทางพุทธ" */
    private fun observanceKey(name: String, timing: ReminderTiming): String? = when (timing) {
        ReminderTiming.EVE -> VoiceClipKeys.OBSERVANCE_EVE_BY_NAME[name]
        ReminderTiming.MORNING -> VoiceClipKeys.OBSERVANCE_MORNING_BY_NAME[name]
    }

    /** ท่อนของชื่อวันหยุด: ["ชดเชย", ชื่อหลัก] หรือ [ชื่อหลัก]; ชื่อที่ไม่มีคลิป → `null` */
    private fun holidaySegments(holidayName: String): List<String>? {
        val substitute = holidayName.startsWith(SUBSTITUTE_PREFIX)
        val baseName = if (substitute) holidayName.removePrefix(SUBSTITUTE_PREFIX).trim() else holidayName
        val key = VoiceClipKeys.HOLIDAY_BY_NAME[baseName] ?: return null
        return if (substitute) listOf(VoiceClipKeys.SUBSTITUTE, key) else listOf(key)
    }

    private const val WAN_PHRA = "วันพระ"
    private const val HOLIDAY = "วันหยุด"

    /** คำนำของวันชดเชยในชื่อวันหยุด ("ชดเชยวันพ่อแห่งชาติ") — มีคลิปแยกเป็นท่อนของตัวเอง */
    private const val SUBSTITUTE_PREFIX = "ชดเชย"
}
