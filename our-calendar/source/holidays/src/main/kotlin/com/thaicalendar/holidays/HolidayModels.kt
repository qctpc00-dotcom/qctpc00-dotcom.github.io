package com.thaicalendar.holidays

import com.thaicalendar.calendar.ThaiYearTypeEntry
import java.nio.file.Path
import java.time.LocalDate
import java.util.Collections

/** สถานะความครบถ้วนของข้อมูลวันหยุดประจำปี พ.ศ. สำหรับแถบแจ้งเตือน (notice-bar) */
enum class HolidayYearStatus {
    /** มีข้อมูลวันหยุดครบทั้งราชการและธนาคารแล้ว */
    COMPLETE,

    /** มีข้อมูลเพียงบางส่วน (เช่น ประกาศ ธปท. แล้ว แต่รอประกาศ ครม.) */
    PARTIAL,

    /** ไม่มีข้อมูลวันหยุดของปีนั้นในชุดข้อมูล */
    MISSING,
}

/** คำอธิบายความครอบคลุมของข้อมูลวันหยุดในหนึ่งปี พ.ศ. */
data class HolidayYearCoverage(
    val beYear: Int,
    val status: HolidayYearStatus,
    val note: String? = null,
)

/** รายการวันหยุดหนึ่งวันในชุดข้อมูลกลาง (ชุดฝังในแอปหรือแคชจาก GitHub) */
data class HolidayEntry(
    val date: LocalDate,
    val name: String,
    val gov: Boolean,
    val bank: Boolean,
    val substitute: Boolean = false,
) {
    init {
        require(date.year in 0..9999) { "Holiday date year must be in 0..9999 (date=$date)" }
        require(name.isNotBlank()) { "Holiday name must not be blank (date=$date)" }
        require(gov || bank) { "Holiday must have gov=true or bank=true (date=$date)" }
    }
}

/** ชุดข้อมูลวันหยุดและชนิดปีจันทรคติจากไฟล์ JSON schemaVersion = 1 */
class HolidayCatalog(
    val schemaVersion: Int,
    val dataVersion: Long,
    val updatedAt: LocalDate,
    years: Map<Int, HolidayYearCoverage>,
    holidays: List<HolidayEntry>,
    thaiLunarYearTypes: List<ThaiYearTypeEntry>,
) {
    val years: Map<Int, HolidayYearCoverage> = Collections.unmodifiableMap(LinkedHashMap(years))
    val holidays: List<HolidayEntry> = Collections.unmodifiableList(holidays.toList())
    val thaiLunarYearTypes: List<ThaiYearTypeEntry> = Collections.unmodifiableList(thaiLunarYearTypes.toList())
    val holidaysByDate: Map<LocalDate, HolidayEntry>

    init {
        require(schemaVersion == CURRENT_SCHEMA_VERSION) {
            "Unsupported schemaVersion: $schemaVersion (expected $CURRENT_SCHEMA_VERSION)"
        }
        require(dataVersion > 0L) { "dataVersion must be positive: $dataVersion" }
        for ((yearKey, coverage) in this.years) {
            require(yearKey == coverage.beYear) {
                "years key $yearKey does not match coverage.beYear ${coverage.beYear}"
            }
        }
        val byDate = LinkedHashMap<LocalDate, HolidayEntry>(this.holidays.size)
        for (entry in this.holidays) {
            require(byDate.put(entry.date, entry) == null) {
                "Duplicate holiday date in catalog: ${entry.date}"
            }
        }
        holidaysByDate = Collections.unmodifiableMap(byDate)

        val seenLunarYears = HashSet<Int>(this.thaiLunarYearTypes.size)
        for (entry in this.thaiLunarYearTypes) {
            require(seenLunarYears.add(entry.beYear)) {
                "Duplicate beYear in thaiLunarYearTypes: ${entry.beYear}"
            }
        }
    }

    fun yearStatus(beYear: Int): HolidayYearStatus =
        years[beYear]?.status ?: HolidayYearStatus.MISSING

    fun yearCoverage(beYear: Int): HolidayYearCoverage =
        years[beYear] ?: HolidayYearCoverage(beYear = beYear, status = HolidayYearStatus.MISSING)

    fun copy(
        schemaVersion: Int = this.schemaVersion,
        dataVersion: Long = this.dataVersion,
        updatedAt: LocalDate = this.updatedAt,
        years: Map<Int, HolidayYearCoverage> = this.years,
        holidays: List<HolidayEntry> = this.holidays,
        thaiLunarYearTypes: List<ThaiYearTypeEntry> = this.thaiLunarYearTypes,
    ): HolidayCatalog = HolidayCatalog(
        schemaVersion = schemaVersion,
        dataVersion = dataVersion,
        updatedAt = updatedAt,
        years = years,
        holidays = holidays,
        thaiLunarYearTypes = thaiLunarYearTypes,
    )

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is HolidayCatalog &&
                schemaVersion == other.schemaVersion &&
                dataVersion == other.dataVersion &&
                updatedAt == other.updatedAt &&
                years == other.years &&
                holidays == other.holidays &&
                thaiLunarYearTypes == other.thaiLunarYearTypes
            )

    override fun hashCode(): Int {
        var result = schemaVersion
        result = 31 * result + dataVersion.hashCode()
        result = 31 * result + updatedAt.hashCode()
        result = 31 * result + years.hashCode()
        result = 31 * result + holidays.hashCode()
        result = 31 * result + thaiLunarYearTypes.hashCode()
        return result
    }

    override fun toString(): String =
        "HolidayCatalog(schemaVersion=$schemaVersion, dataVersion=$dataVersion, updatedAt=$updatedAt, " +
            "years=${years.keys}, holidays=${holidays.size}, thaiLunarYearTypes=${thaiLunarYearTypes.size})"

    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 1
    }
}

/** แหล่งที่มาของวันหยุดที่ผ่านการผสานทั้ง 3 ชั้นแล้ว */
enum class HolidaySource {
    /** ชุดข้อมูลที่ฝังมากับแอป */
    BUNDLED,

    /** แคชที่ดึงจากไฟล์ JSON บน GitHub */
    REMOTE_CACHE,

    /** วันหยุดที่ผู้ใช้เพิ่มเองในเครื่อง */
    USER_CUSTOM,

    /** วันหยุดกลางที่ผู้ใช้แก้ไขชื่อหรือธงในเครื่อง */
    USER_MODIFIED,
}

/** การแก้ไขวันหยุดของผู้ใช้ในเครื่อง (อยู่ชั้นบนสุดและไม่ถูกลบเมื่อดึง JSON ใหม่) */
sealed interface UserHolidayOverride {
    val date: LocalDate

    /** เพิ่มวันหยุดใหม่ หรือแก้ไขชื่อ/ธงของวันหยุดที่มีอยู่ */
    data class Upsert(
        override val date: LocalDate,
        val name: String,
        val gov: Boolean = true,
        val bank: Boolean = true,
        val substitute: Boolean = false,
    ) : UserHolidayOverride {
        init {
            require(date.year in 0..9999) { "Override date year must be in 0..9999 (date=$date)" }
            require(name.isNotBlank()) { "Override holiday name must not be blank (date=$date)" }
            require(gov || bank) { "Override holiday must have gov=true or bank=true (date=$date)" }
        }
    }

    /** ปิดวันหยุดของวันที่ระบุ (ไม่แสดงเป็นวันหยุดแม้ชุดข้อมูลกลางจะมีวันนั้น) */
    data class Disable(
        override val date: LocalDate,
    ) : UserHolidayOverride {
        init {
            require(date.year in 0..9999) { "Override date year must be in 0..9999 (date=$date)" }
        }
    }
}

/** ผลลัพธ์วันหยุดของหนึ่งวันที่พร้อมนำไปแสดงผลบนปฏิทิน */
data class ResolvedHoliday(
    val date: LocalDate,
    val name: String,
    val displayLabel: String,
    val gov: Boolean,
    val bank: Boolean,
    val substitute: Boolean,
    val source: HolidaySource,
) {
    /** วันหยุดทั้งราชการและธนาคารถือเป็นวันหยุด (เลขสีแดง) ทั้งหมด */
    val isHoliday: Boolean get() = true
}

/** ข้อมูลเมตาของการซิงก์จาก GitHub (ETag และเวลาตรวจล่าสุดเป็น epoch ms แบบ UTC) */
data class HolidaySyncMetadata(
    val etag: String? = null,
    val lastCheckedEpochMs: Long? = null,
    val lastUpdatedEpochMs: Long? = null,
)

/** สถานะสุขภาพของไฟล์ข้อมูลในเครื่องสำหรับรายงานหรือแจ้งเตือนใน UI */
data class HolidayRepositoryDiagnostics(
    val activeDataVersion: Long,
    val activeBaseSource: HolidaySource,
    val cachedRemoteCorrupt: Boolean,
    val cachedRemoteError: String?,
    val userOverridesRecoveredFromCorrupt: Boolean,
    val corruptUserOverridesBackup: Path?,
    val userOverridesError: String?,
    val lastCheckedEpochMs: Long?,
    val lastUpdatedEpochMs: Long?,
)

/** ผลลัพธ์การเรียก [HolidayRepository.refreshNow] หรือ [HolidayRepository.refreshIfStale] */
sealed interface HolidayRefreshResult {
    /** ดึง JSON ใหม่สำเร็จและผ่านการตรวจสอบครบทุกกฎ */
    data class Updated(
        val dataVersion: Long,
        val appliedAsActive: Boolean,
    ) : HolidayRefreshResult

    /** ปลายทางตอบ 304 Not Modified — ไม่มีการเขียนไฟล์แคชทับ */
    data object NotModified : HolidayRefreshResult

    /** เพิ่งตรวจไปไม่นาน (ยังไม่ครบช่วง maxAge) — ไม่ยิง HTTP */
    data class SkippedFresh(
        val lastCheckedEpochMs: Long,
    ) : HolidayRefreshResult

    /** ไม่สามารถเชื่อมต่อเครือข่ายได้หรือหมดเวลา — ข้อมูลเดิมไม่เปลี่ยนแปลง */
    data class Offline(
        val reason: String,
    ) : HolidayRefreshResult

    /** JSON ปลายทางเสีย, schema ไม่รองรับ, ข้อมูลไม่ถูกต้อง, หรือขนาดเกินขีดจำกัด — ข้อมูลเดิมไม่เปลี่ยนแปลง */
    data class InvalidPayload(
        val reason: String,
    ) : HolidayRefreshResult

    /** เซิร์ฟเวอร์ตอบสถานะ HTTP ผิดพลาด (เช่น 404, 500) — ข้อมูลเดิมไม่เปลี่ยนแปลง */
    data class HttpError(
        val statusCode: Int,
        val message: String,
    ) : HolidayRefreshResult

    /** URL ปลายทางไม่ผ่านกฎความปลอดภัย (เช่น ไม่ใช่ HTTPS) */
    data class InvalidUrl(
        val reason: String,
    ) : HolidayRefreshResult
}
