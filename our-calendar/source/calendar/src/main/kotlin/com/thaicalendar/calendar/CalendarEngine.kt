package com.thaicalendar.calendar

import java.time.LocalDate

/** ผลลัพธ์การสร้าง [CalendarEngine] เมื่อส่งชนิดปีจันทรคติไทยเพิ่มเติมเข้ามา */
data class CalendarEngineLoadResult(
    val engine: CalendarEngine,
    val mergeResult: ThaiYearTypeMergeResult,
)

/**
 * เอนจินปฏิทินไทย-จีนแบบ offline ล้วน ไม่มี dependency กับ Android เครือข่าย นาฬิกา หรือเขตเวลาของเครื่อง
 */
class CalendarEngine(
    val thaiYearTypes: ThaiYearTypeTable = ThaiYearTypeTable.default(),
) {
    private val thaiCalculator = ThaiLunarCalculator(thaiYearTypes)

    fun dayInfo(date: LocalDate): DayInfo {
        val epochDay = date.toEpochDay()
        val thaiLunar = thaiCalculator.calculateEpochDay(epochDay)
        val chineseLunar = ChineseLunarCalculator.calculateEpochDay(epochDay)
        return DayInfo(
            date = date,
            buddhistEraYear = date.year + 543,
            yearZodiac = ZodiacAnimal.forGregorianYear(date.year),
            thaiLunar = thaiLunar,
            chineseLunar = chineseLunar,
            buddhistObservances = ObservanceCalculator.buddhistObservances(thaiLunar),
            thaiFestivals = ObservanceCalculator.thaiFestivals(thaiLunar),
            chineseFestivals = ObservanceCalculator.chineseFestivals(chineseLunar),
        )
    }

    companion object {
        /**
         * สร้างเอนจินโดยผสานชนิดปีจันทรคติไทยเพิ่มเติมเข้ากับตารางตั้งต้น
         * ปีที่ขาดช่วงจะถูกปฏิเสธและรายงานใน [CalendarEngineLoadResult.mergeResult] โดยคงข้อมูลเดิมไว้
         */
        fun withAdditionalThaiYearTypes(
            additions: Collection<ThaiYearTypeEntry>,
            base: ThaiYearTypeTable = ThaiYearTypeTable.default(),
        ): CalendarEngineLoadResult {
            val mergeResult = base.merge(additions)
            return CalendarEngineLoadResult(
                engine = CalendarEngine(mergeResult.table),
                mergeResult = mergeResult,
            )
        }
    }
}
