package com.thaicalendar.desk.reminder

import com.thaicalendar.calendar.DayInfo
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.ink.ResolvedSticker
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** ข้อมูลของวันหนึ่งที่ตัวคำนวณต้องใช้: ข้อมูลปฏิทิน + วันหยุด (ชื่อรวมการแก้ของคนดูแลแล้ว) */
typealias ReminderDayLookup = (LocalDate) -> Pair<DayInfo, ResolvedHoliday?>

/**
 * ผลการคำนวณ
 * @property slot ครั้งเตือนถัดไปที่ต้องตั้ง (`fireAtEpochMs` อาจอยู่ในอดีตไม่เกิน [NextReminderCalculator.LATE_GRACE_MS]
 *   = เตือนทันที) หรือ `null` = ไม่มีอะไรต้องเตือน → ยกเลิก alarm ที่ค้าง
 * @property missedUpTo ครั้งเตือนล่าสุดที่เลยเวลาเกิน 15 นาทีและยังไม่ handled — ผู้เรียกบันทึกเป็น handled
 *   เพื่อไม่ให้เตือนย้อนหลังแม้นาฬิกาถอยหลังภายหลัง
 */
data class ReminderPlan(
    val slot: ReminderSlot?,
    val missedUpTo: ReminderSlotKey?,
)

/**
 * หา "ครั้งเตือนถัดไป" แบบ Kotlin ล้วน (ไม่แตะ Android) ตาม I/O Matrix ของ story 13
 *
 * - เดินวันเป้าหมายจากเมื่อวานไปข้างหน้าไม่เกิน [MAX_LOOKAHEAD_DAYS] วัน ต่อวันลอง EVE (เย็นวันก่อน) แล้ว MORNING
 * - ข้ามครั้งที่ปิดช่วงเวลา, วันที่ไม่มีข้อความ (builder คืน `null`) และครั้งที่ ≤ `lastHandledSlot` (เทียบกุญแจ ไม่ใช่นาฬิกา)
 * - เลยเวลาไม่เกิน [LATE_GRACE_MS] = ยังเตือน (ทันที) · เกินนั้น = ข้าม และรายงานใน [ReminderPlan.missedUpTo]
 * - `lastHandledSlot` ที่อยู่ล้ำอนาคตเกิน [HANDLED_FUTURE_TOLERANCE_DAYS] วัน ถือว่ามาจากนาฬิกาที่เคยตั้งผิดไปข้างหน้า
 *   จึงไม่นำมาใช้ (กันเงียบไปทั้งปีหลังคนดูแลแก้นาฬิกากลับ) แต่นาฬิกาถอยไม่กี่ชั่วโมงยังกันยิงซ้ำได้
 */
object NextReminderCalculator {

    const val LATE_GRACE_MS: Long = 15 * 60_000L
    const val MAX_LOOKAHEAD_DAYS: Long = 400L
    const val HANDLED_FUTURE_TOLERANCE_DAYS: Long = 2L

    fun next(
        nowEpochMs: Long,
        settings: ReminderSettings,
        dayLookup: ReminderDayLookup,
        lastHandledSlot: ReminderSlotKey?,
        zone: ZoneId = ZoneId.systemDefault(),
        stickerLookup: (LocalDate) -> List<ResolvedSticker> = { emptyList() },
    ): ReminderSlot? = plan(nowEpochMs, settings, dayLookup, lastHandledSlot, zone, stickerLookup).slot

    fun plan(
        nowEpochMs: Long,
        settings: ReminderSettings,
        dayLookup: ReminderDayLookup,
        lastHandledSlot: ReminderSlotKey?,
        zone: ZoneId = ZoneId.systemDefault(),
        stickerLookup: (LocalDate) -> List<ResolvedSticker> = { emptyList() },
    ): ReminderPlan {
        if (!settings.isAnythingEnabled) return ReminderPlan(slot = null, missedUpTo = null)

        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalDate()
        val handled = effectiveHandled(lastHandledSlot, today)
        var missed: ReminderSlotKey? = null

        var target = today.minusDays(1)
        val lastTarget = today.plusDays(MAX_LOOKAHEAD_DAYS)
        while (!target.isAfter(lastTarget)) {
            var day: Pair<DayInfo, ResolvedHoliday?>? = null
            var dayStickers: List<ResolvedSticker>? = null
            for (timing in ReminderTiming.entries) {
                if (!settings.isTimingOn(timing)) continue
                val key = ReminderSlotKey(target, timing)
                if (handled != null && key <= handled) continue

                val (dayInfo, holiday) = day ?: dayLookup(target).also { day = it }
                val stickers = dayStickers ?: (if (settings.stickerOn) stickerLookup(target) else emptyList()).also {
                    dayStickers = it
                }
                val msgResult = ReminderMessageBuilder.buildWithStickers(
                    timing = timing,
                    dayInfo = dayInfo,
                    holiday = holiday,
                    wanPhraOn = settings.wanPhraOn,
                    holidayOn = settings.holidayOn,
                    stickers = stickers,
                    stickerOn = settings.stickerOn,
                ) ?: continue

                val fireAt = fireAtEpochMs(key, settings, zone)
                if (nowEpochMs - fireAt > LATE_GRACE_MS) {
                    missed = key
                    continue
                }
                val speech = ReminderMessageBuilder.speech(
                    timing = timing,
                    dayInfo = dayInfo,
                    holiday = holiday,
                    wanPhraOn = settings.wanPhraOn,
                    holidayOn = settings.holidayOn,
                    stickers = stickers,
                    stickerOn = settings.stickerOn,
                )
                val stickerItems = ReminderMessageBuilder.activeRemindStickers(stickers, settings.stickerOn)
                    .map { s ->
                        ReminderStickerItem(
                            stickerTypeId = s.stickerTypeId,
                            labelThai = s.labelThai.trim(),
                            iconKey = s.iconKey,
                            colorKey = s.colorKey,
                        )
                    }
                return ReminderPlan(
                    slot = ReminderSlot(
                        fireAtEpochMs = fireAt,
                        targetDate = target,
                        timing = timing,
                        message = msgResult.headline,
                        isWanPhra = settings.wanPhraOn && isReligiousDay(dayInfo),
                        // ชื่อวันหยุดหรือสติ๊กเกอร์ที่ยังไม่มีคลิป → ว่าง = service ใช้เสียงสัญญาณ (การ์ดเหมือนเดิม)
                        voiceClips = speech?.keys ?: emptyList(),
                        stickerBanner = msgResult.stickerBanner,
                        stickerItems = stickerItems,
                    ),
                    missedUpTo = missed,
                )
            }
            target = target.plusDays(1)
        }
        return ReminderPlan(slot = null, missedUpTo = missed)
    }

    /** `lastHandledSlot` ที่เชื่อได้ ณ วัน [today] (ล้ำอนาคตเกิน [HANDLED_FUTURE_TOLERANCE_DAYS] วัน = มาจากนาฬิกาผิด → `null`) */
    fun effectiveHandled(lastHandledSlot: ReminderSlotKey?, today: LocalDate): ReminderSlotKey? =
        lastHandledSlot?.takeIf { !it.targetDate.isAfter(today.plusDays(HANDLED_FUTURE_TOLERANCE_DAYS)) }

    /** เวลาเตือนของกุญแจ: EVE = วันก่อนวันเป้าหมาย, MORNING = วันเป้าหมาย ตามเวลาในค่าการเตือน */
    fun fireAtEpochMs(key: ReminderSlotKey, settings: ReminderSettings, zone: ZoneId): Long {
        val fireDate = when (key.timing) {
            ReminderTiming.EVE -> key.targetDate.minusDays(1)
            ReminderTiming.MORNING -> key.targetDate
        }
        val minute = settings.minuteOfDay(key.timing)
        return fireDate.atTime(LocalTime.of(minute / 60, minute % 60))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    private fun isReligiousDay(dayInfo: DayInfo): Boolean {
        val lunar = dayInfo.thaiLunar ?: return false
        return lunar.isWanPhra || (lunar.yearType != null && dayInfo.buddhistObservances.isNotEmpty())
    }
}
