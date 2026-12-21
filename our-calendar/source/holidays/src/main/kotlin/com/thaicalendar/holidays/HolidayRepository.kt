package com.thaicalendar.holidays

import com.thaicalendar.calendar.ThaiYearTypeEntry
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * ศูนย์กลางข้อมูลวันหยุดไทยและชนิดปีจันทรคติเพิ่มเติมแบบผสาน 3 ชั้น:
 * 1. ชุดฝังในแอป (`calendar-data-bundled.json`)
 * 2. แคชจาก GitHub (`cached-remote.json`) — ใช้แทนชุดฝังเฉพาะเมื่อ `dataVersion` สูงกว่า เพื่อไม่ให้แคชเก่าทับ APK ใหม่
 * 3. รายการแก้ไขของผู้ใช้ในเครื่อง (`user-overrides.json`) — อยู่เหนือสุดและไม่ถูกลบเมื่อดึง JSON ใหม่
 *
 * ทำงานแบบ offline-first, ไม่พึ่ง Android API หรือ Google Play Services, และไม่ขึ้นกับเขตเวลาของเครื่อง
 */
class HolidayRepository(
    storageDir: Path,
    private val remoteUrl: String = DEFAULT_REMOTE_URL,
    private val fetcher: HolidayRemoteFetcher = HttpUrlConnectionHolidayFetcher(),
    private val clock: Clock = Clock.systemUTC(),
    private val bundledCatalog: HolidayCatalog = loadBundledCatalog(),
) {
    private val lock = Any()
    private val refreshLock = Any()
    private val fileStore = HolidayFileStore(storageDir)

    private var cachedRemote: HolidayCatalog? = null
    private var cachedRemoteCorrupt: Boolean = false
    private var cachedRemoteError: String? = null

    private var userOverrides: Map<LocalDate, UserHolidayOverride> = emptyMap()
    private var userOverridesRecoveredFromCorrupt: Boolean = false
    private var corruptUserOverridesBackup: Path? = null
    private var userOverridesError: String? = null

    private var syncMetadata: HolidaySyncMetadata = HolidaySyncMetadata()

    init {
        when (val remoteResult = fileStore.readCachedRemote()) {
            is CachedRemoteReadResult.Missing -> {
                cachedRemote = null
                cachedRemoteCorrupt = false
                cachedRemoteError = null
            }
            is CachedRemoteReadResult.Loaded -> {
                cachedRemote = remoteResult.catalog
                cachedRemoteCorrupt = false
                cachedRemoteError = null
            }
            is CachedRemoteReadResult.Corrupt -> {
                cachedRemote = null
                cachedRemoteCorrupt = true
                cachedRemoteError = remoteResult.error
            }
        }

        syncMetadata = fileStore.readSyncMetadata()

        val overridesResult = fileStore.readUserOverrides(clock.millis().coerceAtLeast(0L))
        userOverrides = overridesResult.overrides
        userOverridesRecoveredFromCorrupt = overridesResult.recoveredFromCorrupt
        corruptUserOverridesBackup = overridesResult.backupPath
        userOverridesError = overridesResult.error
    }

    /** คืนข้อมูลวันหยุดที่ผสานทั้ง 3 ชั้นแล้วสำหรับวันที่ระบุ หรือ `null` ถ้าไม่ใช่วันหยุด */
    fun holidayOn(date: LocalDate): ResolvedHoliday? = synchronized(lock) {
        resolveDateLocked(date)
    }

    fun isHoliday(date: LocalDate): Boolean = holidayOn(date) != null

    /** รายการวันหยุดทั้งหมดในปี พ.ศ. ที่ระบุ เรียงตามวันที่ (รวมรายการเพิ่มเองและตัดรายการที่ผู้ใช้ปิดออกแล้ว) */
    fun holidaysInBeYear(beYear: Int): List<ResolvedHoliday> =
        holidaysInGregorianYear(beYear - BE_YEAR_OFFSET)

    /** รายการวันหยุดทั้งหมดในปี ค.ศ. ที่ระบุ เรียงตามวันที่ */
    fun holidaysInGregorianYear(year: Int): List<ResolvedHoliday> = synchronized(lock) {
        val candidateDates = LinkedHashSet<LocalDate>()
        for (date in activeCatalogLocked().holidaysByDate.keys) {
            if (date.year == year) candidateDates.add(date)
        }
        for (date in userOverrides.keys) {
            if (date.year == year) candidateDates.add(date)
        }
        candidateDates
            .asSequence()
            .sorted()
            .mapNotNull { resolveDateLocked(it) }
            .toList()
    }

    /** รายการวันหยุดทั้งหมดในเดือนที่ระบุ (ค.ศ., เดือน 1..12) เรียงตามวันที่ */
    fun holidaysInMonth(year: Int, month: Int): List<ResolvedHoliday> = synchronized(lock) {
        require(month in 1..12) { "Month must be in 1..12, got $month" }
        val candidateDates = LinkedHashSet<LocalDate>()
        for (date in activeCatalogLocked().holidaysByDate.keys) {
            if (date.year == year && date.monthValue == month) candidateDates.add(date)
        }
        for (date in userOverrides.keys) {
            if (date.year == year && date.monthValue == month) candidateDates.add(date)
        }
        candidateDates
            .asSequence()
            .sorted()
            .mapNotNull { resolveDateLocked(it) }
            .toList()
    }

    /** สถานะความครบถ้วนของข้อมูลวันหยุดประจำปี พ.ศ. สำหรับ `notice-bar` ใน Story 4 */
    fun yearStatus(beYear: Int): HolidayYearStatus = synchronized(lock) {
        activeCatalogLocked().yearStatus(beYear)
    }

    fun yearCoverage(beYear: Int): HolidayYearCoverage = synchronized(lock) {
        activeCatalogLocked().yearCoverage(beYear)
    }

    /** คืนรายการวันหยุดจากข้อมูลกลางที่ใช้งานอยู่ (ไม่รวม override ของผู้ใช้) สำหรับหน้าตั้งค่า */
    fun baseHolidayOn(date: LocalDate): HolidayEntry? = synchronized(lock) {
        activeCatalogLocked().holidaysByDate[date]
    }

    /** คืนสำเนาของรายการแก้ไขทั้งหมดที่ผู้ใช้ตั้งไว้ในเครื่อง */
    fun userOverrides(): Map<LocalDate, UserHolidayOverride> = synchronized(lock) {
        userOverrides.toMap()
    }

    /** ส่งออกชนิดปีจันทรคติเพิ่มเติมเพื่อส่งต่อให้ `CalendarEngine.withAdditionalThaiYearTypes(...)` ของ Story 2 */
    fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = synchronized(lock) {
        activeCatalogLocked().thaiLunarYearTypes
    }

    fun activeCatalog(): HolidayCatalog = synchronized(lock) {
        activeCatalogLocked()
    }

    fun activeBaseSource(): HolidaySource = synchronized(lock) {
        activeBaseSourceLocked()
    }

    fun diagnostics(): HolidayRepositoryDiagnostics = synchronized(lock) {
        HolidayRepositoryDiagnostics(
            activeDataVersion = activeCatalogLocked().dataVersion,
            activeBaseSource = activeBaseSourceLocked(),
            cachedRemoteCorrupt = cachedRemoteCorrupt,
            cachedRemoteError = cachedRemoteError,
            userOverridesRecoveredFromCorrupt = userOverridesRecoveredFromCorrupt,
            corruptUserOverridesBackup = corruptUserOverridesBackup,
            userOverridesError = userOverridesError,
            lastCheckedEpochMs = syncMetadata.lastCheckedEpochMs,
            lastUpdatedEpochMs = syncMetadata.lastUpdatedEpochMs,
        )
    }

    /** เพิ่มวันหยุดใหม่ หรือแก้ไขชื่อ/ธงของวันหยุดที่มีอยู่ บันทึกลงดิสก์แบบ atomic */
    fun upsertOverride(
        date: LocalDate,
        name: String,
        gov: Boolean = true,
        bank: Boolean = true,
        substitute: Boolean = false,
    ) {
        val override = UserHolidayOverride.Upsert(
            date = date,
            name = name.trim(),
            gov = gov,
            bank = bank,
            substitute = substitute,
        )
        synchronized(lock) {
            val updated = LinkedHashMap(userOverrides)
            updated[date] = override
            fileStore.writeUserOverrides(updated)
            userOverrides = updated
        }
    }

    /** ปิดวันหยุดของวันที่ระบุ (ไม่แสดงเป็นวันหยุดแม้ชุดข้อมูลกลางจะมีวันนั้น) */
    fun disableHoliday(date: LocalDate) {
        val disable = UserHolidayOverride.Disable(date)
        synchronized(lock) {
            val updated = LinkedHashMap(userOverrides)
            updated[date] = disable
            fileStore.writeUserOverrides(updated)
            userOverrides = updated
        }
    }

    /** ลบการแก้ไขของผู้ใช้ในวันที่ระบุ เพื่อคืนค่ากลับไปใช้ข้อมูลกลาง */
    fun resetOverride(date: LocalDate) {
        synchronized(lock) {
            if (!userOverrides.containsKey(date)) return
            val updated = LinkedHashMap(userOverrides)
            updated.remove(date)
            fileStore.writeUserOverrides(updated)
            userOverrides = updated
        }
    }

    /**
     * ดึงข้อมูลใหม่จาก GitHub แบบเงียบเมื่อเกินอายุ [maxAge] (ค่าเริ่มต้น 7 วัน)
     * ถ้ายังไม่ครบกำหนดจะคืน [HolidayRefreshResult.SkippedFresh] โดยไม่ยิง HTTP
     */
    fun refreshIfStale(
        now: Instant = clock.instant(),
        maxAge: Duration = DEFAULT_MAX_AGE,
    ): HolidayRefreshResult {
        require(!maxAge.isNegative) { "maxAge must not be negative: $maxAge" }
        val nowMs = now.toEpochMilli().coerceAtLeast(0L)
        return synchronized(refreshLock) {
            val freshCheckMs = synchronized(lock) {
                val lastChecked = syncMetadata.lastCheckedEpochMs
                val cacheHealthy = !cachedRemoteCorrupt && (cachedRemote != null || syncMetadata.etag == null)
                if (lastChecked != null && cacheHealthy) {
                    val elapsedMs = nowMs - lastChecked
                    if (elapsedMs >= 0L && elapsedMs < maxAge.toMillis()) {
                        lastChecked
                    } else {
                        null
                    }
                } else {
                    null
                }
            }
            if (freshCheckMs != null) {
                HolidayRefreshResult.SkippedFresh(lastCheckedEpochMs = freshCheckMs)
            } else {
                refreshNowLocked(nowMs)
            }
        }
    }

    /** ดึงข้อมูลใหม่จาก GitHub ทันที (รองรับ ETag/304, ตรวจ JSON ครบก่อนบันทึก, ไม่ลบ override ของผู้ใช้) */
    fun refreshNow(now: Instant = clock.instant()): HolidayRefreshResult {
        val nowMs = now.toEpochMilli().coerceAtLeast(0L)
        return synchronized(refreshLock) {
            refreshNowLocked(nowMs)
        }
    }

    private fun refreshNowLocked(nowMs: Long): HolidayRefreshResult {
        val etagToSend = synchronized(lock) {
            if (cachedRemote != null && !cachedRemoteCorrupt) syncMetadata.etag else null
        }

        val response = fetcher.fetch(remoteUrl, etagToSend)

        return when (response) {
            is RemoteFetchResponse.Offline -> HolidayRefreshResult.Offline(response.reason)
            is RemoteFetchResponse.InvalidUrl -> HolidayRefreshResult.InvalidUrl(response.reason)
            is RemoteFetchResponse.HttpError -> HolidayRefreshResult.HttpError(response.statusCode, response.message)
            is RemoteFetchResponse.PayloadTooLarge ->
                HolidayRefreshResult.InvalidPayload("Payload exceeds limit of ${response.maxBytes} bytes")

            is RemoteFetchResponse.NotModified -> {
                if (etagToSend == null) {
                    return HolidayRefreshResult.HttpError(
                        statusCode = 304,
                        message = "Unexpected 304 Not Modified without cached ETag",
                    )
                }
                synchronized(lock) {
                    val updatedMeta = syncMetadata.copy(
                        etag = response.etag ?: syncMetadata.etag,
                        lastCheckedEpochMs = nowMs,
                    )
                    persistSyncMetadataBestEffortLocked(updatedMeta)
                }
                HolidayRefreshResult.NotModified
            }

            is RemoteFetchResponse.Success -> {
                val parsed = try {
                    HolidayJsonCodec.decodeCatalog(response.body)
                } catch (e: HolidayJsonException) {
                    return HolidayRefreshResult.InvalidPayload(e.message ?: "Invalid holiday JSON")
                }

                synchronized(lock) {
                    val existing = cachedRemote
                    val shouldPersistRemote =
                        parsed.dataVersion >= bundledCatalog.dataVersion &&
                            (existing == null || cachedRemoteCorrupt || parsed.dataVersion >= existing.dataVersion)

                    if (shouldPersistRemote) {
                        fileStore.writeCachedRemote(response.body)
                        cachedRemote = parsed
                        cachedRemoteCorrupt = false
                        cachedRemoteError = null
                    }

                    val updatedMeta = HolidaySyncMetadata(
                        etag = if (shouldPersistRemote) response.etag else syncMetadata.etag,
                        lastCheckedEpochMs = nowMs,
                        lastUpdatedEpochMs = if (shouldPersistRemote) nowMs else syncMetadata.lastUpdatedEpochMs,
                    )
                    persistSyncMetadataBestEffortLocked(updatedMeta)

                    val appliedAsActive =
                        activeBaseSourceLocked() == HolidaySource.REMOTE_CACHE &&
                            activeCatalogLocked().dataVersion == parsed.dataVersion
                    HolidayRefreshResult.Updated(
                        dataVersion = parsed.dataVersion,
                        appliedAsActive = appliedAsActive,
                    )
                }
            }
        }
    }

    private fun persistSyncMetadataBestEffortLocked(updatedMeta: HolidaySyncMetadata) {
        try {
            fileStore.writeSyncMetadata(updatedMeta)
            syncMetadata = updatedMeta
        } catch (_: IOException) {
            // Best-effort metadata persistence: do not fail refresh after cache write or 304
        }
    }

    private fun activeCatalogLocked(): HolidayCatalog {
        val remote = cachedRemote
        return if (remote != null && remote.dataVersion > bundledCatalog.dataVersion) {
            remote
        } else {
            bundledCatalog
        }
    }

    private fun activeBaseSourceLocked(): HolidaySource {
        val remote = cachedRemote
        return if (remote != null && remote.dataVersion > bundledCatalog.dataVersion) {
            HolidaySource.REMOTE_CACHE
        } else {
            HolidaySource.BUNDLED
        }
    }

    private fun resolveDateLocked(date: LocalDate): ResolvedHoliday? {
        val baseCatalog = activeCatalogLocked()
        val baseEntry = baseCatalog.holidaysByDate[date]
        return when (val override = userOverrides[date]) {
            is UserHolidayOverride.Disable -> null
            is UserHolidayOverride.Upsert -> ResolvedHoliday(
                date = date,
                name = override.name,
                displayLabel = HolidayLabelFormatter.format(
                    date = date,
                    name = override.name,
                    gov = override.gov,
                    bank = override.bank,
                ),
                gov = override.gov,
                bank = override.bank,
                substitute = override.substitute,
                source = if (baseEntry != null) HolidaySource.USER_MODIFIED else HolidaySource.USER_CUSTOM,
            )
            null -> baseEntry?.let { entry ->
                ResolvedHoliday(
                    date = entry.date,
                    name = entry.name,
                    displayLabel = HolidayLabelFormatter.format(entry),
                    gov = entry.gov,
                    bank = entry.bank,
                    substitute = entry.substitute,
                    source = activeBaseSourceLocked(),
                )
            }
        }
    }

    companion object {
        const val DEFAULT_REMOTE_URL: String = HttpUrlConnectionHolidayFetcher.DEFAULT_REMOTE_URL
        const val BUNDLED_RESOURCE_PATH: String = "/com/thaicalendar/holidays/calendar-data-bundled.json"
        val DEFAULT_MAX_AGE: Duration = Duration.ofDays(7)
        private const val BE_YEAR_OFFSET: Int = 543

        fun loadBundledCatalog(): HolidayCatalog {
            val stream = HolidayRepository::class.java.getResourceAsStream(BUNDLED_RESOURCE_PATH)
                ?: throw IOException("Bundled holiday resource not found: $BUNDLED_RESOURCE_PATH")
            val raw = stream.use { it.readBytes().toString(StandardCharsets.UTF_8) }
            return HolidayJsonCodec.decodeCatalog(raw)
        }
    }
}
