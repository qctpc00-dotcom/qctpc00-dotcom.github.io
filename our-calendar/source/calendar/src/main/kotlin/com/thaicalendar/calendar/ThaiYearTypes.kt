package com.thaicalendar.calendar

import java.time.LocalDate
import java.util.Collections

/**
 * ชนิดปีจันทรคติไทย (ปฏิทินราชการ)
 *
 * - [NORMAL] (ปกติ): 354 วัน — เดือนคี่ 29 วัน เดือนคู่ 30 วัน
 * - [ATHIKAWAN] (อธิกวาร): 355 วัน — เดือน 7 มี 30 วัน
 * - [ATHIKAMAT] (อธิกมาส): 384 วัน — เดือน 8 สองหน หนละ 30 วัน
 */
enum class ThaiLunarYearType(val totalDays: Int) {
    NORMAL(354),
    ATHIKAWAN(355),
    ATHIKAMAT(384),
}

/** สถานะแหล่งที่มาของข้อมูลจันทรคติไทย */
enum class ThaiLunarDataStatus {
    /** ยืนยันจากประกาศทางการแล้ว */
    ANNOUNCED,

    /** คาดการณ์ล่วงหน้า ยังไม่มีประกาศทางการ */
    PROJECTED,
}

/** รายการชนิดปีจันทรคติไทยสำหรับปี พ.ศ. หนึ่งปี (ผูกกับ พ.ศ. ที่วันมาฆบูชาอยู่) */
data class ThaiYearTypeEntry(
    val beYear: Int,
    val type: ThaiLunarYearType,
    val status: ThaiLunarDataStatus,
)

/** ผลลัพธ์การผสานชนิดปีจันทรคติที่ส่งเพิ่มเข้ามา */
data class ThaiYearTypeMergeResult(
    val table: ThaiYearTypeTable,
    val acceptedYears: List<Int>,
    val rejectedYears: List<Int>,
) {
    val isFullyAccepted: Boolean
        get() = rejectedYears.isEmpty()
}

/**
 * ตารางชนิดปีจันทรคติไทยแบบต่อเนื่องนับจาก พ.ศ. 2535
 *
 * ชนิดปี 2535–2570 มาจากประกาศวันหยุด ธปท. (รวบรวมใน hyper-calendar, BSD-3-Clause)
 * และยืนยันต้นฉบับเองสำหรับ 2563, 2564, 2569, 2570; ปี 2571–2572 เป็นค่าคาดการณ์
 */
class ThaiYearTypeTable private constructor(
    rawEntries: List<ThaiYearTypeEntry>,
) {
    val entries: List<ThaiYearTypeEntry> = Collections.unmodifiableList(rawEntries.toList())

    init {
        require(entries.isNotEmpty()) { "ThaiYearTypeTable must not be empty" }
        require(entries.first().beYear == FIRST_BE_YEAR) {
            "ThaiYearTypeTable must start at BE $FIRST_BE_YEAR"
        }
        for (i in 1 until entries.size) {
            require(entries[i].beYear == entries[i - 1].beYear + 1) {
                "ThaiYearTypeTable years must be contiguous: ${entries[i - 1].beYear} -> ${entries[i].beYear}"
            }
        }
    }

    val firstBeYear: Int get() = entries.first().beYear
    val lastBeYear: Int get() = entries.last().beYear

    /**
     * ผสานชนิดปีเพิ่มเติม (เช่น จาก JSON อัปเดตใน Story 3)
     *
     * - ปฏิเสธปีที่ซ้ำกันในชุดเดียวกันทั้งหมด (เพื่อไม่ให้ขึ้นกับลำดับที่ส่งมา)
     * - ปฏิเสธการลดระดับปีที่ [ThaiLunarDataStatus.ANNOUNCED] แล้วเป็น [ThaiLunarDataStatus.PROJECTED]
     *   หรือการเปลี่ยนชนิดปีของปีที่ประกาศทางการแล้ว
     * - ปีใหม่ต้องต่อเนื่องจากปีสุดท้ายในตารางโดยไม่ขาดช่วง ปีที่ขาดช่วงจะถูกปฏิเสธและคงข้อมูลเดิมไว้
     */
    fun merge(additions: Collection<ThaiYearTypeEntry>): ThaiYearTypeMergeResult {
        if (additions.isEmpty()) {
            return ThaiYearTypeMergeResult(this, emptyList(), emptyList())
        }

        val duplicateYears = additions.groupingBy { it.beYear }.eachCount().filterValues { it > 1 }.keys
        val byYear = entries.associateBy { it.beYear }.toMutableMap()
        var currentMaxYear = lastBeYear
        val accepted = mutableListOf<Int>()
        val rejected = mutableListOf<Int>()
        val reportedDuplicate = mutableSetOf<Int>()

        for (candidate in additions.sortedBy { it.beYear }) {
            val year = candidate.beYear
            if (year in duplicateYears) {
                if (reportedDuplicate.add(year)) {
                    rejected.add(year)
                }
                continue
            }
            when {
                year < FIRST_BE_YEAR -> rejected.add(year)
                year <= currentMaxYear -> {
                    val existing = byYear.getValue(year)
                    val altersAnnounced = existing.status == ThaiLunarDataStatus.ANNOUNCED &&
                        (candidate.status != ThaiLunarDataStatus.ANNOUNCED || candidate.type != existing.type)
                    if (altersAnnounced) {
                        rejected.add(year)
                    } else {
                        byYear[year] = candidate
                        accepted.add(year)
                    }
                }
                year == currentMaxYear + 1 -> {
                    byYear[year] = candidate
                    currentMaxYear = year
                    accepted.add(year)
                }
                else -> rejected.add(year)
            }
        }

        if (accepted.isEmpty()) {
            return ThaiYearTypeMergeResult(this, emptyList(), rejected)
        }
        val mergedList = (FIRST_BE_YEAR..currentMaxYear).map { byYear.getValue(it) }
        return ThaiYearTypeMergeResult(ThaiYearTypeTable(mergedList), accepted, rejected)
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is ThaiYearTypeTable && entries == other.entries)

    override fun hashCode(): Int = entries.hashCode()

    override fun toString(): String =
        "ThaiYearTypeTable(years=${firstBeYear}..${lastBeYear}, size=${entries.size})"

    companion object {
        const val FIRST_BE_YEAR: Int = 2535

        /** วันขึ้น 1 ค่ำ เดือน 1 ของปีจันทรคติ 2535 = 7 ธันวาคม 2534 (1991-12-07) */
        val EPOCH_START_DATE: LocalDate = LocalDate.of(1991, 12, 7)
        internal val EPOCH_START_DAY: Long = EPOCH_START_DATE.toEpochDay()

        // 2535..2570 (36 ปี ประกาศแล้ว):
        // 2535..2549: N M N N M V N M V N M N M V N
        // 2550..2565: M N V M N M N N M V N M N V M N
        // 2566..2570: M N V M N
        private const val ANNOUNCED_CODES_2535_2570 =
            "NMNNMVNMVNMNMVN" +
                "MNVMNMNNMVNMNVMN" +
                "MNVMN"

        // 2571..2572 (2 ปี คาดการณ์): 2571 = ปกติ (N), 2572 = อธิกมาส (M)
        private const val PROJECTED_CODES_2571_2572 = "NM"

        private val DEFAULT_TABLE: ThaiYearTypeTable = buildDefaultTable()

        fun default(): ThaiYearTypeTable = DEFAULT_TABLE

        private fun buildDefaultTable(): ThaiYearTypeTable {
            val list = mutableListOf<ThaiYearTypeEntry>()
            var beYear = FIRST_BE_YEAR
            for (code in ANNOUNCED_CODES_2535_2570) {
                list.add(ThaiYearTypeEntry(beYear++, decode(code), ThaiLunarDataStatus.ANNOUNCED))
            }
            for (code in PROJECTED_CODES_2571_2572) {
                list.add(ThaiYearTypeEntry(beYear++, decode(code), ThaiLunarDataStatus.PROJECTED))
            }
            return ThaiYearTypeTable(list)
        }

        private fun decode(code: Char): ThaiLunarYearType = when (code) {
            'N' -> ThaiLunarYearType.NORMAL
            'V' -> ThaiLunarYearType.ATHIKAWAN
            'M' -> ThaiLunarYearType.ATHIKAMAT
            else -> error("Unknown Thai lunar year type code: $code")
        }
    }
}
