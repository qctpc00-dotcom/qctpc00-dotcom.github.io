package com.thaicalendar.holidays

import com.sun.net.httpserver.HttpServer
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarYearType
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HolidayRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun offlineFirstLaunchUsesBundledDataAndCoversIoMatrixLabels() {
        val dir = tempFolder.newFolder("offline").toPath()
        val repo = HolidayRepository(
            storageDir = dir,
            fetcher = { _, _ -> RemoteFetchResponse.Offline("no network") },
        )

        // 2026-01-01: both gov & bank (Thu) -> no suffix
        val jan1 = repo.holidayOn(LocalDate.of(2026, 1, 1))
        assertNotNull(jan1)
        assertTrue(jan1!!.isHoliday)
        assertEquals("วันขึ้นปีใหม่", jan1.displayLabel)
        assertEquals(HolidaySource.BUNDLED, jan1.source)

        // 2026-05-01: bank only (Fri) -> (ธนาคาร)
        val may1 = repo.holidayOn(LocalDate.of(2026, 5, 1))
        assertEquals("วันแรงงานแห่งชาติ (ธนาคาร)", may1!!.displayLabel)

        // 2026-05-13: gov only (Wed) -> (ราชการ)
        val may13 = repo.holidayOn(LocalDate.of(2026, 5, 13))
        assertEquals("วันพืชมงคล (ราชการ)", may13!!.displayLabel)

        // 2026-12-05: gov only (Sat) -> no suffix
        val dec5 = repo.holidayOn(LocalDate.of(2026, 12, 5))
        assertEquals("วันพ่อแห่งชาติ", dec5!!.displayLabel)

        // 2026-12-16: special Cabinet + BOT holiday
        val dec16 = repo.holidayOn(LocalDate.of(2026, 12, 16))
        assertNotNull(dec16)
        assertTrue(dec16!!.gov && dec16.bank)
        assertTrue(dec16.displayLabel.contains("พระราชพิธี"))

        // 2570 partial status + key dates
        assertEquals(HolidayYearStatus.COMPLETE, repo.yearStatus(2569))
        assertEquals(HolidayYearStatus.PARTIAL, repo.yearStatus(2570))
        assertEquals("วันขึ้นปีใหม่", repo.holidayOn(LocalDate.of(2027, 1, 1))!!.displayLabel)
        assertTrue(repo.holidayOn(LocalDate.of(2027, 5, 3))!!.displayLabel.endsWith("(ธนาคาร)"))
        assertTrue(repo.holidayOn(LocalDate.of(2027, 7, 19))!!.displayLabel.endsWith("(ธนาคาร)"))

        // 2571 missing year
        assertEquals(HolidayYearStatus.MISSING, repo.yearStatus(2571))
        assertNull(repo.holidayOn(LocalDate.of(2028, 1, 1)))

        // Offline refresh does not throw and leaves bundled data intact
        val refresh = repo.refreshNow()
        assertTrue(refresh is HolidayRefreshResult.Offline)
        assertEquals(24, repo.holidaysInBeYear(2569).size)
    }

    @Test
    fun newerBundledVersionWinsOverOlderCachedRemote() {
        val dir = tempFolder.newFolder("bundled-newer").toPath()
        val olderCacheJson = buildCatalogJson(
            dataVersion = 2L,
            holidaysJson = """
                { "date": "2026-01-01", "name": "ชื่อเก่าจากแคช", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )
        Files.writeString(dir.resolve(HolidayFileStore.CACHED_REMOTE_FILENAME), olderCacheJson, StandardCharsets.UTF_8)

        val newerBundled = HolidayJsonCodec.decodeCatalog(
            buildCatalogJson(
                dataVersion = 5L,
                holidaysJson = """
                    { "date": "2026-01-01", "name": "ชื่อใหม่จากแอป", "gov": true, "bank": true, "substitute": false }
                """.trimIndent(),
            ),
        )

        val repo = HolidayRepository(
            storageDir = dir,
            bundledCatalog = newerBundled,
        )

        assertEquals(5L, repo.activeCatalog().dataVersion)
        assertEquals(HolidaySource.BUNDLED, repo.activeBaseSource())
        assertEquals("ชื่อใหม่จากแอป", repo.holidayOn(LocalDate.of(2026, 1, 1))!!.displayLabel)
    }

    @Test
    fun notModified304DoesNotRewriteCacheFile() {
        val dir = tempFolder.newFolder("not-modified").toPath()
        val bundled = HolidayRepository.loadBundledCatalog()
        val remoteJson = buildCatalogJson(
            dataVersion = bundled.dataVersion + 1,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )
        var mode = 200
        var seenIfNoneMatch: String? = null
        val repo = HolidayRepository(
            storageDir = dir,
            fetcher = { _, etag ->
                seenIfNoneMatch = etag
                if (mode == 200) {
                    RemoteFetchResponse.Success(body = remoteJson, etag = "\"etag-1\"")
                } else {
                    RemoteFetchResponse.NotModified(etag = "\"etag-1\"")
                }
            },
        )

        val t0 = Instant.parse("2026-12-04T00:00:00Z")
        val r1 = repo.refreshNow(now = t0)
        assertTrue(r1 is HolidayRefreshResult.Updated)

        val cachePath = dir.resolve(HolidayFileStore.CACHED_REMOTE_FILENAME)
        val initialBytes = Files.readAllBytes(cachePath)
        val initialMtime = Files.getLastModifiedTime(cachePath)

        mode = 304
        val t1 = t0.plus(Duration.ofDays(8))
        val r2 = repo.refreshNow(now = t1)
        assertEquals(HolidayRefreshResult.NotModified, r2)
        assertEquals("\"etag-1\"", seenIfNoneMatch)
        assertEquals(initialMtime, Files.getLastModifiedTime(cachePath))
        assertEquals(String(initialBytes, StandardCharsets.UTF_8), Files.readString(cachePath, StandardCharsets.UTF_8))
    }

    @Test
    fun invalidRemotePayloadOrOversizedResponsePreservesExistingCache() {
        val dir = tempFolder.newFolder("invalid-payload").toPath()
        val bundled = HolidayRepository.loadBundledCatalog()
        val goodRemote = buildCatalogJson(
            dataVersion = bundled.dataVersion + 10,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่ (อัปเดต)", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )

        var nextResponse: RemoteFetchResponse = RemoteFetchResponse.Success(goodRemote, "\"good\"")
        val repo = HolidayRepository(
            storageDir = dir,
            fetcher = { _, _ -> nextResponse },
        )
        assertTrue(repo.refreshNow() is HolidayRefreshResult.Updated)

        val badResponses = listOf(
            RemoteFetchResponse.Success("{ broken", "\"bad1\""),
            RemoteFetchResponse.Success(
                goodRemote.replace("\"schemaVersion\": 1", "\"schemaVersion\": 99"),
                "\"bad2\"",
            ),
            RemoteFetchResponse.Success(
                buildCatalogJson(
                    dataVersion = bundled.dataVersion + 20,
                    holidaysJson = """
                        { "date": "2026-01-01", "name": "ซ้ำ 1", "gov": true, "bank": true },
                        { "date": "2026-01-01", "name": "ซ้ำ 2", "gov": true, "bank": true }
                    """.trimIndent(),
                ),
                "\"bad3\"",
            ),
            RemoteFetchResponse.PayloadTooLarge(HttpUrlConnectionHolidayFetcher.DEFAULT_MAX_BYTES),
        )

        for (bad in badResponses) {
            nextResponse = bad
            val result = repo.refreshNow()
            assertTrue("Expected InvalidPayload for $bad, got $result", result is HolidayRefreshResult.InvalidPayload)
            assertEquals(bundled.dataVersion + 10, repo.activeCatalog().dataVersion)
            assertEquals("วันขึ้นปีใหม่ (อัปเดต)", repo.holidayOn(LocalDate.of(2026, 1, 1))!!.displayLabel)
        }
    }

    @Test
    fun userOverridesSurviveRemoteSyncAndRestartAndResetRestoresBase() {
        val dir = tempFolder.newFolder("overrides-sync").toPath()
        val bundled = HolidayRepository.loadBundledCatalog()
        val remoteV2 = buildCatalogJson(
            dataVersion = bundled.dataVersion + 5,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่จากรีโมต", "gov": true, "bank": true, "substitute": false },
                { "date": "2026-05-01", "name": "วันแรงงานแห่งชาติ", "gov": false, "bank": true, "substitute": false },
                { "date": "2026-09-09", "name": "วันหยุดพิเศษใหม่", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
            thaiLunarJson = """
                { "beYear": 2573, "type": "NORMAL", "status": "ANNOUNCED" },
                { "beYear": 2575, "type": "ATHIKAMAT", "status": "PROJECTED" }
            """.trimIndent(),
        )

        withHttpServer(remoteV2, "\"v2\"") { url ->
            val fetcher = HttpUrlConnectionHolidayFetcher(
                connectTimeoutMs = 2_000,
                readTimeoutMs = 2_000,
                maxBytes = HttpUrlConnectionHolidayFetcher.DEFAULT_MAX_BYTES,
                allowLoopbackHttpForTests = true,
            )
            val repo = HolidayRepository(
                storageDir = dir,
                remoteUrl = url,
                fetcher = fetcher,
            )

            // User adds custom holiday, edits Jan 1, disables May 1
            val customDate = LocalDate.of(2026, 6, 15)
            val editedDate = LocalDate.of(2026, 1, 1)
            val disabledDate = LocalDate.of(2026, 5, 1)

            repo.upsertOverride(customDate, name = "วันหยุดครอบครัว", gov = true, bank = true)
            repo.upsertOverride(editedDate, name = "ปีใหม่บ้านเรา", gov = true, bank = true)
            repo.disableHoliday(disabledDate)

            // Sync from real mock HTTP server
            val refresh = repo.refreshNow()
            assertTrue(refresh is HolidayRefreshResult.Updated)
            assertTrue((refresh as HolidayRefreshResult.Updated).appliedAsActive)

            // Recreate repository on the exact same storage directory to verify full disk persistence
            val reopened = HolidayRepository(
                storageDir = dir,
                remoteUrl = url,
                fetcher = fetcher,
            )

            // New remote holiday is visible
            assertEquals("วันหยุดพิเศษใหม่", reopened.holidayOn(LocalDate.of(2026, 9, 9))!!.displayLabel)
            assertEquals(HolidaySource.REMOTE_CACHE, reopened.holidayOn(LocalDate.of(2026, 9, 9))!!.source)

            // All user overrides survived the sync + restart
            assertEquals("วันหยุดครอบครัว", reopened.holidayOn(customDate)!!.displayLabel)
            assertEquals(HolidaySource.USER_CUSTOM, reopened.holidayOn(customDate)!!.source)
            assertEquals("ปีใหม่บ้านเรา", reopened.holidayOn(editedDate)!!.displayLabel)
            assertEquals(HolidaySource.USER_MODIFIED, reopened.holidayOn(editedDate)!!.source)
            assertNull(reopened.holidayOn(disabledDate))
            assertNotNull(reopened.baseHolidayOn(disabledDate))

            // holidaysInMonth includes custom and excludes disabled
            assertEquals(listOf(customDate), reopened.holidaysInMonth(2026, 6).map { it.date })
            assertTrue(reopened.holidaysInMonth(2026, 5).isEmpty())

            // Reset overrides restores remote base catalog values
            reopened.resetOverride(editedDate)
            reopened.resetOverride(disabledDate)
            reopened.resetOverride(customDate)
            assertEquals("วันขึ้นปีใหม่จากรีโมต", reopened.holidayOn(editedDate)!!.displayLabel)
            assertEquals("วันแรงงานแห่งชาติ (ธนาคาร)", reopened.holidayOn(disabledDate)!!.displayLabel)
            assertNull(reopened.holidayOn(customDate))

            // Verify thaiLunarYearTypes integration with Story 2 CalendarEngine
            val calendarLoad = CalendarEngine.withAdditionalThaiYearTypes(reopened.additionalThaiYearTypes())
            assertEquals(listOf(2573), calendarLoad.mergeResult.acceptedYears)
            assertEquals(listOf(2575), calendarLoad.mergeResult.rejectedYears)
            assertEquals(2573, calendarLoad.engine.thaiYearTypes.lastBeYear)
        }
    }

    @Test
    fun corruptCacheFallsBackToBundledAndCorruptOverridesAreBackedUp() {
        val dir = tempFolder.newFolder("corrupt-recovery").toPath()
        Files.writeString(dir.resolve(HolidayFileStore.CACHED_REMOTE_FILENAME), "not-valid-cache", StandardCharsets.UTF_8)
        Files.writeString(dir.resolve(HolidayFileStore.USER_OVERRIDES_FILENAME), "not-valid-overrides", StandardCharsets.UTF_8)
        Files.writeString(
            dir.resolve(HolidayFileStore.SYNC_METADATA_FILENAME),
            HolidayJsonCodec.encodeSyncMetadata(HolidaySyncMetadata(etag = "\"stale-etag\"", lastCheckedEpochMs = 1000L)),
            StandardCharsets.UTF_8,
        )

        val fixedClock = Clock.fixed(Instant.ofEpochMilli(1_796_342_400_000L), ZoneOffset.UTC)
        var capturedEtag: String? = "UNSET"
        val bundled = HolidayRepository.loadBundledCatalog()
        val healingJson = buildCatalogJson(
            dataVersion = bundled.dataVersion + 1,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )

        val repo = HolidayRepository(
            storageDir = dir,
            clock = fixedClock,
            fetcher = { _, etag ->
                capturedEtag = etag
                RemoteFetchResponse.Success(healingJson, "\"healed-etag\"")
            },
        )

        val diag = repo.diagnostics()
        assertTrue(diag.cachedRemoteCorrupt)
        assertEquals(HolidaySource.BUNDLED, diag.activeBaseSource)
        assertTrue(diag.userOverridesRecoveredFromCorrupt)
        assertNotNull(diag.corruptUserOverridesBackup)
        assertEquals(
            "not-valid-overrides",
            Files.readString(diag.corruptUserOverridesBackup!!, StandardCharsets.UTF_8),
        )
        assertEquals("วันขึ้นปีใหม่", repo.holidayOn(LocalDate.of(2026, 1, 1))!!.displayLabel)

        // Refresh must NOT send stale ETag when cache is corrupt, allowing self-healing
        val healResult = repo.refreshNow()
        assertTrue(healResult is HolidayRefreshResult.Updated)
        assertNull("Expected null ETag when cache was corrupt", capturedEtag)
        assertFalse(repo.diagnostics().cachedRemoteCorrupt)
        assertEquals(HolidaySource.REMOTE_CACHE, repo.activeBaseSource())
    }

    @Test
    fun refreshIfStaleSkipsWithin7DaysAndFetchesAfter7Days() {
        val dir = tempFolder.newFolder("stale-check").toPath()
        val calls = AtomicInteger(0)
        val bundled = HolidayRepository.loadBundledCatalog()
        val remoteJson = buildCatalogJson(
            dataVersion = bundled.dataVersion + 1,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )

        val repo = HolidayRepository(
            storageDir = dir,
            fetcher = { _, etag ->
                calls.incrementAndGet()
                if (etag == "\"v1\"") RemoteFetchResponse.NotModified("\"v1\"")
                else RemoteFetchResponse.Success(remoteJson, "\"v1\"")
            },
        )

        val day0 = Instant.parse("2026-12-04T00:00:00Z")
        val first = repo.refreshIfStale(now = day0)
        assertTrue(first is HolidayRefreshResult.Updated)
        assertEquals(1, calls.get())

        // 3 days later -> fresh, must NOT hit HTTP
        val day3 = day0.plus(Duration.ofDays(3))
        val skipped = repo.refreshIfStale(now = day3)
        assertTrue(skipped is HolidayRefreshResult.SkippedFresh)
        assertEquals(1, calls.get())

        // 7 days later -> stale, hits HTTP and gets 304
        val day7 = day0.plus(Duration.ofDays(7))
        val refreshed = repo.refreshIfStale(now = day7)
        assertEquals(HolidayRefreshResult.NotModified, refreshed)
        assertEquals(2, calls.get())
    }

    @Test
    fun syncMetadataPersistsAcrossRestartAnd304AdvancesOnlyLastChecked() {
        val dir = tempFolder.newFolder("meta-persist").toPath()
        val bundled = HolidayRepository.loadBundledCatalog()
        val remoteJson = buildCatalogJson(
            dataVersion = bundled.dataVersion + 1,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )

        val seenEtags = mutableListOf<String?>()
        var return304 = false
        val fetcher = HolidayRemoteFetcher { _, etag ->
            seenEtags.add(etag)
            if (return304) RemoteFetchResponse.NotModified("\"v1-etag\"")
            else RemoteFetchResponse.Success(remoteJson, "\"v1-etag\"")
        }

        val day0 = Instant.parse("2026-12-04T00:00:00Z")
        val repo1 = HolidayRepository(storageDir = dir, fetcher = fetcher)
        assertTrue(repo1.refreshIfStale(now = day0) is HolidayRefreshResult.Updated)
        assertEquals(listOf<String?>(null), seenEtags)

        // Restart repository on same dir: metadata must persist and skip within 7 days
        val repo2 = HolidayRepository(storageDir = dir, fetcher = fetcher)
        val diag2 = repo2.diagnostics()
        assertEquals(day0.toEpochMilli(), diag2.lastCheckedEpochMs)
        assertEquals(day0.toEpochMilli(), diag2.lastUpdatedEpochMs)

        val day3 = day0.plus(Duration.ofDays(3))
        assertTrue(repo2.refreshIfStale(now = day3) is HolidayRefreshResult.SkippedFresh)
        assertEquals(1, seenEtags.size)

        // After 7 days, sends persisted ETag; 304 advances lastCheckedEpochMs while keeping lastUpdatedEpochMs
        return304 = true
        val day8 = day0.plus(Duration.ofDays(8))
        assertEquals(HolidayRefreshResult.NotModified, repo2.refreshIfStale(now = day8))
        assertEquals(listOf(null, "\"v1-etag\""), seenEtags)
        assertEquals(day8.toEpochMilli(), repo2.diagnostics().lastCheckedEpochMs)
        assertEquals(day0.toEpochMilli(), repo2.diagnostics().lastUpdatedEpochMs)

        // Subsequent refreshIfStale within 7 days of day8 is SkippedFresh (even after restart)
        val repo3 = HolidayRepository(storageDir = dir, fetcher = fetcher)
        assertTrue(repo3.refreshIfStale(now = day8.plus(Duration.ofDays(2))) is HolidayRefreshResult.SkippedFresh)
        assertEquals(2, seenEtags.size)
    }

    @Test
    fun antiDowngradePreventsPersistingOlderThanBundledOrExistingCache() {
        val dir = tempFolder.newFolder("anti-downgrade").toPath()
        val bundled = HolidayJsonCodec.decodeCatalog(
            buildCatalogJson(
                dataVersion = 10L,
                holidaysJson = """
                    { "date": "2026-01-01", "name": "วันขึ้นปีใหม่ (ฝัง)", "gov": true, "bank": true, "substitute": false }
                """.trimIndent(),
            ),
        )
        val olderThanBundled = buildCatalogJson(
            dataVersion = 5L,
            holidaysJson = """
                { "date": "2026-01-01", "name": "เก่ากว่าฝัง", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )
        val newerThanBundled = buildCatalogJson(
            dataVersion = 20L,
            holidaysJson = """
                { "date": "2026-01-01", "name": "ใหม่สุด (v20)", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )
        val olderThanExisting = buildCatalogJson(
            dataVersion = 15L,
            holidaysJson = """
                { "date": "2026-01-01", "name": "เก่ากว่าแคช (v15)", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )

        var bodyToServe = olderThanBundled
        val repo = HolidayRepository(
            storageDir = dir,
            bundledCatalog = bundled,
            fetcher = { _, _ -> RemoteFetchResponse.Success(bodyToServe, "\"e\"") },
        )

        // Remote (5) < bundled (10): must NOT persist cache and appliedAsActive == false
        val r1 = repo.refreshNow()
        assertEquals(HolidayRefreshResult.Updated(dataVersion = 5L, appliedAsActive = false), r1)
        assertFalse(Files.exists(dir.resolve(HolidayFileStore.CACHED_REMOTE_FILENAME)))
        assertEquals(10L, repo.activeCatalog().dataVersion)

        // Remote (20) > bundled (10): persisted and applied
        bodyToServe = newerThanBundled
        val r2 = repo.refreshNow()
        assertEquals(HolidayRefreshResult.Updated(dataVersion = 20L, appliedAsActive = true), r2)
        assertEquals(20L, repo.activeCatalog().dataVersion)

        // Remote (15) < existing cache (20): must NOT downgrade cache and appliedAsActive == false
        bodyToServe = olderThanExisting
        val r3 = repo.refreshNow()
        assertEquals(HolidayRefreshResult.Updated(dataVersion = 15L, appliedAsActive = false), r3)
        assertEquals(20L, repo.activeCatalog().dataVersion)
        assertEquals("ใหม่สุด (v20)", repo.holidayOn(LocalDate.of(2026, 1, 1))!!.displayLabel)
    }

    @Test
    fun refreshIfStaleSelfHealsCorruptOrMissingCacheAndRejectsUnexpected304() {
        val dir = tempFolder.newFolder("self-heal").toPath()
        val bundled = HolidayRepository.loadBundledCatalog()
        val freshJson = buildCatalogJson(
            dataVersion = bundled.dataVersion + 2,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่ (ซ่อมแล้ว)", "gov": true, "bank": true, "substitute": false }
            """.trimIndent(),
        )
        val day0 = Instant.parse("2026-12-04T00:00:00Z")
        val day1 = day0.plus(Duration.ofDays(1))

        // 1. Corrupt cache within 7 days must bypass SkippedFresh and self-heal
        Files.writeString(dir.resolve(HolidayFileStore.CACHED_REMOTE_FILENAME), "corrupt!", StandardCharsets.UTF_8)
        Files.writeString(
            dir.resolve(HolidayFileStore.SYNC_METADATA_FILENAME),
            HolidayJsonCodec.encodeSyncMetadata(HolidaySyncMetadata(etag = "\"stale\"", lastCheckedEpochMs = day0.toEpochMilli())),
            StandardCharsets.UTF_8,
        )
        val repoCorrupt = HolidayRepository(
            storageDir = dir,
            fetcher = { _, _ -> RemoteFetchResponse.Success(freshJson, "\"healed\"") },
        )
        assertTrue(repoCorrupt.refreshIfStale(now = day1) is HolidayRefreshResult.Updated)
        assertFalse(repoCorrupt.diagnostics().cachedRemoteCorrupt)

        // 2. Missing cache file while metadata still holds an ETag must bypass SkippedFresh
        Files.delete(dir.resolve(HolidayFileStore.CACHED_REMOTE_FILENAME))
        val repoMissingCache = HolidayRepository(
            storageDir = dir,
            fetcher = { _, etag ->
                assertNull(etag)
                RemoteFetchResponse.Success(freshJson, "\"re-fetched\"")
            },
        )
        assertTrue(repoMissingCache.refreshIfStale(now = day1.plus(Duration.ofHours(1))) is HolidayRefreshResult.Updated)

        // 3. Unexpected 304 when no ETag was sent returns HttpError(304) and does not stamp lastCheckedEpochMs
        val dir304 = tempFolder.newFolder("unexpected-304").toPath()
        val repo304 = HolidayRepository(
            storageDir = dir304,
            fetcher = { _, _ -> RemoteFetchResponse.NotModified(etag = null) },
        )
        val res304 = repo304.refreshNow(now = day0)
        assertTrue(res304 is HolidayRefreshResult.HttpError)
        assertEquals(304, (res304 as HolidayRefreshResult.HttpError).statusCode)
        assertNull(repo304.diagnostics().lastCheckedEpochMs)
    }

    @Test
    fun yearlyQueriesWithOverridesNegativeClockAndInvalidMonthValidation() {
        val dir = tempFolder.newFolder("queries-edge").toPath()
        val negativeClock = Clock.fixed(Instant.ofEpochMilli(-5_000L), ZoneOffset.UTC)
        val bundled = HolidayRepository.loadBundledCatalog()
        val remoteJson = buildCatalogJson(
            dataVersion = bundled.dataVersion + 1,
            holidaysJson = """
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true, "substitute": false },
                { "date": "2026-05-01", "name": "วันแรงงานแห่งชาติ", "gov": false, "bank": true, "substitute": false }
            """.trimIndent(),
        )
        val repo = HolidayRepository(
            storageDir = dir,
            clock = negativeClock,
            fetcher = { _, _ -> RemoteFetchResponse.Success(remoteJson, "\"neg\"") },
        )

        // Negative clock epoch is clamped to 0 so sync-metadata reloads cleanly on restart
        assertTrue(repo.refreshNow(now = Instant.ofEpochMilli(-1_000L)) is HolidayRefreshResult.Updated)
        val reopened = HolidayRepository(storageDir = dir, clock = negativeClock)
        assertEquals(0L, reopened.diagnostics().lastCheckedEpochMs)
        assertEquals(0L, reopened.diagnostics().lastUpdatedEpochMs)

        // Custom, modified, and disabled overrides reflected in holidaysInBeYear and holidaysInGregorianYear
        val customDate = LocalDate.of(2026, 8, 20)
        reopened.upsertOverride(customDate, name = "วันครบรอบ", gov = true, bank = true)
        reopened.upsertOverride(LocalDate.of(2026, 1, 1), name = "ปีใหม่พิเศษ", gov = true, bank = true)
        reopened.disableHoliday(LocalDate.of(2026, 5, 1))

        val byBeYear = reopened.holidaysInBeYear(2569)
        val byGregYear = reopened.holidaysInGregorianYear(2026)
        assertEquals(byGregYear, byBeYear)
        assertEquals(listOf(LocalDate.of(2026, 1, 1), customDate), byBeYear.map { it.date })
        assertEquals("ปีใหม่พิเศษ", byBeYear[0].displayLabel)
        assertEquals(HolidaySource.USER_MODIFIED, byBeYear[0].source)
        assertEquals("วันครบรอบ", byBeYear[1].displayLabel)
        assertEquals(HolidaySource.USER_CUSTOM, byBeYear[1].source)

        // Invalid month arguments throw IllegalArgumentException
        assertThrows(IllegalArgumentException::class.java) { reopened.holidaysInMonth(2026, 0) }
        assertThrows(IllegalArgumentException::class.java) { reopened.holidaysInMonth(2026, 13) }
    }

    private fun buildCatalogJson(
        dataVersion: Long,
        holidaysJson: String,
        thaiLunarJson: String = "",
    ): String = """
        {
          "schemaVersion": 1,
          "dataVersion": $dataVersion,
          "updatedAt": "2026-12-04",
          "years": {
            "2569": { "status": "complete" }
          },
          "holidays": [
            $holidaysJson
          ],
          "thaiLunarYearTypes": [
            $thaiLunarJson
          ]
        }
    """.trimIndent()

    private fun withHttpServer(body: String, etag: String, block: (String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val executor = Executors.newCachedThreadPool()
        server.executor = executor
        server.createContext("/v1/calendar-data.json") { exchange ->
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.responseHeaders.add("ETag", etag)
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}/v1/calendar-data.json")
        } finally {
            server.stop(0)
            executor.shutdownNow()
        }
    }
}
