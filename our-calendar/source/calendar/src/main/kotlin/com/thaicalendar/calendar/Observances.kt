package com.thaicalendar.calendar

/** วันสำคัญทางพุทธศาสนาที่อิงปฏิทินจันทรคติไทย */
enum class BuddhistObservance {
    MAKHA_BUCHA,
    VISAKHA_BUCHA,
    ASALHA_BUCHA,
    KHAO_PHANSA,
    OK_PHANSA,
}

/** เทศกาลไทยที่อิงจันทรคติไทย (แยกชนิดจากเทศกาลจีน เพื่อไม่ให้ถูกซ่อนเมื่อปิดวันจีน) */
enum class ThaiFestival {
    LOY_KRATHONG,
}

/** เทศกาลจีนตามปฏิทินจันทรคติจีนและฤดูลักษณ์ (UTC+8) */
enum class ChineseFestival {
    CHINESE_NEW_YEAR_EVE,
    CHINESE_NEW_YEAR,
    QINGMING,
    DRAGON_BOAT,
    GHOST_FESTIVAL,
    MID_AUTUMN,
    VEGETARIAN_START,
    VEGETARIAN_END,
    DONGZHI,
}

internal object ObservanceCalculator {

    fun buddhistObservances(thai: ThaiLunarDate?): List<BuddhistObservance> {
        if (thai == null) return emptyList()
        // ถ้ายังไม่ทราบชนิดปี (เช่น 6 เดือนแรกของปีที่ยังไม่มีชนิดปีในตาราง) ห้ามเดามาฆบูชา/วิสาขบูชา
        val yearType = thai.yearType ?: return emptyList()
        val isAthikamat = yearType == ThaiLunarYearType.ATHIKAMAT

        val result = mutableListOf<BuddhistObservance>()
        val makhaMonth = if (isAthikamat) 4 else 3
        val visakhaMonth = if (isAthikamat) 7 else 6

        if (thai.phase == LunarPhase.WAXING && thai.day == 15) {
            when {
                thai.month == makhaMonth && !thai.isSecondMonth8 ->
                    result.add(BuddhistObservance.MAKHA_BUCHA)
                thai.month == visakhaMonth && !thai.isSecondMonth8 ->
                    result.add(BuddhistObservance.VISAKHA_BUCHA)
                thai.month == 8 && thai.isSecondMonth8 == isAthikamat ->
                    result.add(BuddhistObservance.ASALHA_BUCHA)
                thai.month == 11 ->
                    result.add(BuddhistObservance.OK_PHANSA)
            }
        } else if (thai.phase == LunarPhase.WANING && thai.day == 1) {
            if (thai.month == 8 && thai.isSecondMonth8 == isAthikamat) {
                result.add(BuddhistObservance.KHAO_PHANSA)
            }
        }
        return result
    }

    fun thaiFestivals(thai: ThaiLunarDate?): List<ThaiFestival> {
        if (thai == null) return emptyList()
        return if (thai.month == 12 && thai.phase == LunarPhase.WAXING && thai.day == 15) {
            listOf(ThaiFestival.LOY_KRATHONG)
        } else {
            emptyList()
        }
    }

    fun chineseFestivals(chinese: ChineseLunarDate?): List<ChineseFestival> {
        if (chinese == null) return emptyList()
        val result = mutableListOf<ChineseFestival>()

        // เทศกาลที่ผูกกับเลขเดือนจีน — ไม่เกิดซ้ำในเดือนซ้ำ (閏月)
        if (!chinese.isLeapMonth) {
            when {
                chinese.month == 12 && chinese.day == chinese.monthLength ->
                    result.add(ChineseFestival.CHINESE_NEW_YEAR_EVE)
                chinese.month == 1 && chinese.day == 1 ->
                    result.add(ChineseFestival.CHINESE_NEW_YEAR)
                chinese.month == 5 && chinese.day == 5 ->
                    result.add(ChineseFestival.DRAGON_BOAT)
                chinese.month == 7 && chinese.day == 15 ->
                    result.add(ChineseFestival.GHOST_FESTIVAL)
                chinese.month == 8 && chinese.day == 15 ->
                    result.add(ChineseFestival.MID_AUTUMN)
                chinese.month == 9 && chinese.day == 1 ->
                    result.add(ChineseFestival.VEGETARIAN_START)
                chinese.month == 9 && chinese.day == 9 ->
                    result.add(ChineseFestival.VEGETARIAN_END)
            }
        }

        // เทศกาลที่ผูกกับฤดูลักษณ์ (ดาราศาสตร์)
        when (chinese.solarTerm) {
            SolarTerm.QINGMING -> result.add(ChineseFestival.QINGMING)
            SolarTerm.DONGZHI -> result.add(ChineseFestival.DONGZHI)
            else -> Unit
        }

        return result
    }
}
