package com.thaicalendar.calendar

import java.time.LocalDate

/** ข้างขึ้น หรือ ข้างแรม */
enum class LunarPhase {
    WAXING,
    WANING,
}

/**
 * ข้อมูลวันจันทรคติไทย (ปฏิทินราชการ)
 *
 * - [lunarYearBe] คือปี พ.ศ. จันทรคติที่ผูกกับวันมาฆบูชา เริ่มที่ขึ้น ๑ ค่ำ เดือน ๑ (ราว พ.ย./ธ.ค. ของปีก่อนหน้า)
 *   ต่างจาก [DayInfo.buddhistEraYear] ที่เปลี่ยนวันที่ 1 มกราคม
 * - [status] คือสถานะความแน่นอนของวันข้างขึ้น-แรมในวันนี้ (6 เดือนแรกของปีถัดจากปีที่ประกาศแล้วจะเป็น [ThaiLunarDataStatus.ANNOUNCED]
 *   เพราะโครงเดือน 1–6 คงที่ไม่ขึ้นกับชนิดปี)
 * - [yearTypeStatus] คือสถานะความแน่นอนของ [yearType] และวันสำคัญทางพุทธศาสนาที่ขึ้นกับชนิดปี (เช่น มาฆบูชา/วิสาขบูชา)
 *   จะเป็น `null` เมื่อ [yearType] เป็น `null` (ช่วงท้าย 6 เดือนที่ยังไม่ทราบชนิดปี)
 */
data class ThaiLunarDate(
    val lunarYearBe: Int,
    val month: Int,
    val isFirstMonth8OfAthikamat: Boolean,
    val isSecondMonth8: Boolean,
    val phase: LunarPhase,
    val day: Int,
    val monthLength: Int,
    val isWanPhra: Boolean,
    val status: ThaiLunarDataStatus,
    val yearType: ThaiLunarYearType?,
    val yearTypeStatus: ThaiLunarDataStatus?,
)

internal class ThaiLunarCalculator(
    private val table: ThaiYearTypeTable,
) {
    private data class YearSpan(
        val beYear: Int,
        val startEpochDay: Long,
        val endEpochDayExclusive: Long,
        val yearType: ThaiLunarYearType?,
        val firstSixMonthsStatus: ThaiLunarDataStatus,
        val remainingMonthsStatus: ThaiLunarDataStatus,
    )

    private val spans: List<YearSpan>
    private val firstEpochDay: Long = ThaiYearTypeTable.EPOCH_START_DAY
    private val lastEpochDayExclusive: Long

    init {
        val built = ArrayList<YearSpan>(table.entries.size + 1)
        var cursor = firstEpochDay
        var allPrecedingAnnounced = true

        for (entry in table.entries) {
            val firstSixStatus = if (allPrecedingAnnounced) {
                ThaiLunarDataStatus.ANNOUNCED
            } else {
                ThaiLunarDataStatus.PROJECTED
            }
            val yearAnnounced = allPrecedingAnnounced && entry.status == ThaiLunarDataStatus.ANNOUNCED
            val remainingStatus = if (yearAnnounced) {
                ThaiLunarDataStatus.ANNOUNCED
            } else {
                ThaiLunarDataStatus.PROJECTED
            }
            val end = cursor + entry.type.totalDays
            built.add(
                YearSpan(
                    beYear = entry.beYear,
                    startEpochDay = cursor,
                    endEpochDayExclusive = end,
                    yearType = entry.type,
                    firstSixMonthsStatus = firstSixStatus,
                    remainingMonthsStatus = remainingStatus,
                ),
            )
            cursor = end
            allPrecedingAnnounced = yearAnnounced
        }

        // หกเดือนแรกของปีถัดจากปีสุดท้ายในตาราง (เดือน 1–6 = 177 วัน) ไม่ขึ้นกับชนิดปีของปีนั้น
        val tailStatus = if (allPrecedingAnnounced) {
            ThaiLunarDataStatus.ANNOUNCED
        } else {
            ThaiLunarDataStatus.PROJECTED
        }
        val tailEnd = cursor + FIRST_SIX_MONTHS_DAYS
        built.add(
            YearSpan(
                beYear = table.lastBeYear + 1,
                startEpochDay = cursor,
                endEpochDayExclusive = tailEnd,
                yearType = null,
                firstSixMonthsStatus = tailStatus,
                remainingMonthsStatus = tailStatus,
            ),
        )

        spans = built
        lastEpochDayExclusive = tailEnd
    }

    fun calculate(date: LocalDate): ThaiLunarDate? = calculateEpochDay(date.toEpochDay())

    internal fun calculateEpochDay(epochDay: Long): ThaiLunarDate? {
        if (epochDay < firstEpochDay || epochDay >= lastEpochDayExclusive) return null

        val span = findSpan(epochDay) ?: return null
        val offset = (epochDay - span.startEpochDay).toInt()
        return expandOffset(span, offset)
    }

    private fun findSpan(epochDay: Long): YearSpan? {
        var lo = 0
        var hi = spans.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val s = spans[mid]
            when {
                epochDay < s.startEpochDay -> hi = mid - 1
                epochDay >= s.endEpochDayExclusive -> lo = mid + 1
                else -> return s
            }
        }
        return null
    }

    private fun expandOffset(span: YearSpan, dayOffsetInYear: Int): ThaiLunarDate {
        var remaining = dayOffsetInYear
        val yearType = span.yearType
        val isAthikamat = yearType == ThaiLunarYearType.ATHIKAMAT
        val isAthikawan = yearType == ThaiLunarYearType.ATHIKAWAN

        // เดือน 1..6 (คงที่ทุกชนิดปี: 29, 30, 29, 30, 29, 30 = 177 วัน)
        for (month in 1..6) {
            val length = if (month % 2 == 1) 29 else 30
            if (remaining < length) {
                return buildDate(
                    span = span,
                    month = month,
                    isFirstMonth8OfAthikamat = false,
                    isSecondMonth8 = false,
                    dayInMonth = remaining + 1,
                    monthLength = length,
                    status = span.firstSixMonthsStatus,
                )
            }
            remaining -= length
        }

        // เดือน 7..12 (ต้องทราบชนิดปีแล้ว)
        requireNotNull(yearType) { "Offset $dayOffsetInYear exceeds first 6 months of unknown year ${span.beYear}" }

        // เดือน 7: 30 วันเฉพาะอธิกวาร นอกนั้น 29 วัน
        val month7Len = if (isAthikawan) 30 else 29
        if (remaining < month7Len) {
            return buildDate(
                span = span,
                month = 7,
                isFirstMonth8OfAthikamat = false,
                isSecondMonth8 = false,
                dayInMonth = remaining + 1,
                monthLength = month7Len,
                status = span.remainingMonthsStatus,
            )
        }
        remaining -= month7Len

        // เดือน 8 (หนแรก)
        if (remaining < 30) {
            return buildDate(
                span = span,
                month = 8,
                isFirstMonth8OfAthikamat = isAthikamat,
                isSecondMonth8 = false,
                dayInMonth = remaining + 1,
                monthLength = 30,
                status = span.remainingMonthsStatus,
            )
        }
        remaining -= 30

        // เดือน 8 หลัง (เฉพาะอธิกมาส)
        if (isAthikamat) {
            if (remaining < 30) {
                return buildDate(
                    span = span,
                    month = 8,
                    isFirstMonth8OfAthikamat = false,
                    isSecondMonth8 = true,
                    dayInMonth = remaining + 1,
                    monthLength = 30,
                    status = span.remainingMonthsStatus,
                )
            }
            remaining -= 30
        }

        // เดือน 9..12 (29, 30, 29, 30)
        for (month in 9..12) {
            val length = if (month % 2 == 1) 29 else 30
            if (remaining < length) {
                return buildDate(
                    span = span,
                    month = month,
                    isFirstMonth8OfAthikamat = false,
                    isSecondMonth8 = false,
                    dayInMonth = remaining + 1,
                    monthLength = length,
                    status = span.remainingMonthsStatus,
                )
            }
            remaining -= length
        }

        error("Unreachable offset $dayOffsetInYear in year ${span.beYear} (${span.yearType})")
    }

    private fun buildDate(
        span: YearSpan,
        month: Int,
        isFirstMonth8OfAthikamat: Boolean,
        isSecondMonth8: Boolean,
        dayInMonth: Int,
        monthLength: Int,
        status: ThaiLunarDataStatus,
    ): ThaiLunarDate {
        val phase = if (dayInMonth <= 15) LunarPhase.WAXING else LunarPhase.WANING
        val lunarDay = if (dayInMonth <= 15) dayInMonth else dayInMonth - 15
        val isWanPhra = lunarDay == 8 || lunarDay == 15 || (phase == LunarPhase.WANING && dayInMonth == monthLength)
        return ThaiLunarDate(
            lunarYearBe = span.beYear,
            month = month,
            isFirstMonth8OfAthikamat = isFirstMonth8OfAthikamat,
            isSecondMonth8 = isSecondMonth8,
            phase = phase,
            day = lunarDay,
            monthLength = monthLength,
            isWanPhra = isWanPhra,
            status = status,
            yearType = span.yearType,
            yearTypeStatus = if (span.yearType != null) span.remainingMonthsStatus else null,
        )
    }

    companion object {
        /** 29 + 30 + 29 + 30 + 29 + 30 = 177 วัน */
        private const val FIRST_SIX_MONTHS_DAYS: Long = 177L
    }
}
