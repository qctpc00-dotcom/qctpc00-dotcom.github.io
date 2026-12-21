package com.thaicalendar.calendar

import java.time.LocalDate

/** ข้อมูลปฏิทินไทย-จีนครบชุดสำหรับวันที่สากลหนึ่งวัน */
data class DayInfo(
    val date: LocalDate,
    val buddhistEraYear: Int,
    val yearZodiac: ZodiacAnimal,
    val thaiLunar: ThaiLunarDate?,
    val chineseLunar: ChineseLunarDate?,
    val buddhistObservances: List<BuddhistObservance>,
    val thaiFestivals: List<ThaiFestival>,
    val chineseFestivals: List<ChineseFestival>,
)
