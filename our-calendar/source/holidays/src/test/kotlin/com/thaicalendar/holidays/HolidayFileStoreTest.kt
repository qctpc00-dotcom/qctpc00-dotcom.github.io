package com.thaicalendar.holidays

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HolidayFileStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun atomicWritesLeaveNoTemporaryFilesAndRoundTripCleanly() {
        val dir = tempFolder.newFolder("store").toPath()
        val store = HolidayFileStore(dir)

        val validJson = minimalCatalogJson(dataVersion = 10)
        val parsed = store.writeCachedRemote(validJson)
        assertEquals(10L, parsed.dataVersion)

        val loaded = store.readCachedRemote()
        assertTrue(loaded is CachedRemoteReadResult.Loaded)
        assertEquals(10L, (loaded as CachedRemoteReadResult.Loaded).catalog.dataVersion)

        val overrides = mapOf(
            LocalDate.of(2026, 6, 15) to UserHolidayOverride.Upsert(
                date = LocalDate.of(2026, 6, 15),
                name = "วันหยุดครอบครัว",
                gov = true,
                bank = true,
            ),
        )
        store.writeUserOverrides(overrides)
        val readOverrides = store.readUserOverrides(corruptTimestampEpochMs = 1000L)
        assertFalse(readOverrides.recoveredFromCorrupt)
        assertEquals(overrides, readOverrides.overrides)

        store.writeSyncMetadata(HolidaySyncMetadata(etag = "\"e1\"", lastCheckedEpochMs = 1234L, lastUpdatedEpochMs = 1234L))
        assertEquals("\"e1\"", store.readSyncMetadata().etag)

        val tempFiles = Files.list(dir).use { stream ->
            stream.filter { ".tmp." in it.fileName.toString() }.toList()
        }
        assertTrue("Expected no leftover temp files, found: $tempFiles", tempFiles.isEmpty())
    }

    @Test
    fun writeCachedRemoteRejectsInvalidJsonWithoutOverwritingExistingCache() {
        val dir = tempFolder.newFolder("reject-invalid").toPath()
        val store = HolidayFileStore(dir)

        store.writeCachedRemote(minimalCatalogJson(dataVersion = 20))

        assertThrows(HolidayJsonException::class.java) {
            store.writeCachedRemote("{ invalid json")
        }

        val loaded = store.readCachedRemote()
        assertTrue(loaded is CachedRemoteReadResult.Loaded)
        assertEquals(20L, (loaded as CachedRemoteReadResult.Loaded).catalog.dataVersion)
    }

    @Test
    fun corruptCachedRemoteReturnsCorruptWithoutThrowing() {
        val dir = tempFolder.newFolder("corrupt-cache").toPath()
        val store = HolidayFileStore(dir)

        Files.writeString(store.cachedRemotePath, "<<<corrupt>>>", StandardCharsets.UTF_8)

        val result = store.readCachedRemote()
        assertTrue(result is CachedRemoteReadResult.Corrupt)
    }

    @Test
    fun corruptUserOverridesAreQuarantinedWithTimestampAndNeverDeleted() {
        val dir = tempFolder.newFolder("corrupt-overrides").toPath()
        val store = HolidayFileStore(dir)

        val garbage1 = "corrupt-data-1"
        Files.writeString(store.userOverridesPath, garbage1, StandardCharsets.UTF_8)

        val result1 = store.readUserOverrides(corruptTimestampEpochMs = 1_796_342_400_000L)
        assertTrue(result1.recoveredFromCorrupt)
        assertTrue(result1.overrides.isEmpty())
        val backup1 = result1.backupPath
        assertNotNull(backup1)
        assertEquals("user-overrides.json.corrupt-1796342400000", backup1!!.fileName.toString())
        assertEquals(garbage1, Files.readString(backup1, StandardCharsets.UTF_8))
        assertFalse(Files.exists(store.userOverridesPath))

        // Second corruption with identical timestamp must not overwrite the first backup
        val garbage2 = "corrupt-data-2"
        Files.writeString(store.userOverridesPath, garbage2, StandardCharsets.UTF_8)
        val result2 = store.readUserOverrides(corruptTimestampEpochMs = 1_796_342_400_000L)
        assertTrue(result2.recoveredFromCorrupt)
        val backup2 = result2.backupPath
        assertNotNull(backup2)
        assertEquals("user-overrides.json.corrupt-1796342400000-1", backup2!!.fileName.toString())
        assertEquals(garbage1, Files.readString(backup1, StandardCharsets.UTF_8))
        assertEquals(garbage2, Files.readString(backup2, StandardCharsets.UTF_8))
    }

    @Test
    fun corruptSyncMetadataFallsBackToEmptyMetadata() {
        val dir = tempFolder.newFolder("corrupt-meta").toPath()
        val store = HolidayFileStore(dir)

        Files.writeString(store.syncMetadataPath, "not json", StandardCharsets.UTF_8)

        assertEquals(HolidaySyncMetadata(), store.readSyncMetadata())
    }

    @Test
    fun semanticInvalidJsonAndInvalidUtf8InUserOverridesAreQuarantined() {
        val dir = tempFolder.newFolder("semantic-and-utf8-corrupt").toPath()
        val store = HolidayFileStore(dir)

        val semanticInvalid = """{"schemaVersion": 99, "overrides": []}"""
        Files.writeString(store.userOverridesPath, semanticInvalid, StandardCharsets.UTF_8)
        val res1 = store.readUserOverrides(corruptTimestampEpochMs = 5000L)
        assertTrue(res1.recoveredFromCorrupt)
        assertTrue(res1.overrides.isEmpty())
        val backup1 = res1.backupPath
        assertNotNull(backup1)
        assertEquals(semanticInvalid, Files.readString(backup1!!, StandardCharsets.UTF_8))

        val invalidUtf8Bytes = byteArrayOf(0x7B, 0xFF.toByte(), 0xFE.toByte(), 0x7D)
        Files.write(store.userOverridesPath, invalidUtf8Bytes)
        val res2 = store.readUserOverrides(corruptTimestampEpochMs = 6000L)
        assertTrue(res2.recoveredFromCorrupt)
        assertTrue(res2.overrides.isEmpty())
        val backup2 = res2.backupPath
        assertNotNull(backup2)
        assertTrue(Files.readAllBytes(backup2!!).contentEquals(invalidUtf8Bytes))
    }

    private fun minimalCatalogJson(dataVersion: Long): String = """
        {
          "schemaVersion": 1,
          "dataVersion": $dataVersion,
          "updatedAt": "2026-12-04",
          "years": {
            "2569": { "status": "complete" }
          },
          "holidays": [
            { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true, "substitute": false }
          ],
          "thaiLunarYearTypes": []
        }
    """.trimIndent()
}
