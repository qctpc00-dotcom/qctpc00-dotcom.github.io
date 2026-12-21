package com.thaicalendar.holidays

import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarYearType
import com.thaicalendar.calendar.ThaiYearTypeEntry
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HolidayJsonCodecTest {

    @Test
    fun catalogRoundTripPreservesAllFields() {
        val original = HolidayCatalog(
            schemaVersion = 1,
            dataVersion = 2026120401L,
            updatedAt = LocalDate.of(2026, 12, 4),
            years = mapOf(
                2569 to HolidayYearCoverage(2569, HolidayYearStatus.COMPLETE),
                2570 to HolidayYearCoverage(2570, HolidayYearStatus.PARTIAL, "รอประกาศ ครม."),
            ),
            holidays = listOf(
                HolidayEntry(LocalDate.of(2026, 1, 1), "วันขึ้นปีใหม่", gov = true, bank = true, substitute = false),
                HolidayEntry(LocalDate.of(2027, 5, 3), "ชดเชยวันแรงงานแห่งชาติ", gov = false, bank = true, substitute = true),
            ),
            thaiLunarYearTypes = listOf(
                ThaiYearTypeEntry(2571, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.PROJECTED),
                ThaiYearTypeEntry(2573, ThaiLunarYearType.NORMAL, ThaiLunarDataStatus.ANNOUNCED),
            ),
        )

        val encoded = HolidayJsonCodec.encodeCatalog(original)
        val decoded = HolidayJsonCodec.decodeCatalog(encoded)

        assertEquals(original, decoded)
    }

    @Test
    fun rejectsMalformedJsonAndNonObjectRoot() {
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog("{ broken json")
        }
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog("[]")
        }
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val json = """
            {
              "schemaVersion": 99,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": []
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(json)
        }
    }

    @Test
    fun rejectsStringTypedNumbersAndBooleans() {
        val stringSchema = """
            {
              "schemaVersion": "1",
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": []
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(stringSchema)
        }

        val stringBool = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": "true", "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(stringBool)
        }
    }

    @Test
    fun rejectsDuplicateHolidayDates() {
        val json = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true },
                { "date": "2026-01-01", "name": "ซ้ำ", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(json)
        }
    }

    @Test
    fun rejectsInvalidDateBlankNameAndEmptyFlags() {
        val badDate = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-02-30", "name": "ไม่มีจริง", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(badDate) }

        val blankName = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "   ", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(blankName) }

        val emptyFlags = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": false, "bank": false }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(emptyFlags) }
    }

    @Test
    fun rejectsHolidayInUndeclaredYearAndInvalidLunarYearTypes() {
        val undeclaredYear = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2027-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(undeclaredYear) }

        val badLunarType = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true }
              ],
              "thaiLunarYearTypes": [
                { "beYear": 2573, "type": "UNKNOWN", "status": "ANNOUNCED" }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(badLunarType) }

        val duplicateLunarYear = """
            {
              "schemaVersion": 1,
              "dataVersion": 1,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true }
              ],
              "thaiLunarYearTypes": [
                { "beYear": 2573, "type": "NORMAL", "status": "ANNOUNCED" },
                { "beYear": 2573, "type": "ATHIKAWAN", "status": "ANNOUNCED" }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(duplicateLunarYear) }
    }

    @Test
    fun acceptsUtf8BomAndRejectsReplacementCharEmptyCompleteYearNonPositiveVersionAndMissingYearHoliday() {
        val validJson = """
            {
              "schemaVersion": 1,
              "dataVersion": 10,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()

        // Leading UTF-8 BOM is accepted
        val withBom = HolidayJsonCodec.decodeCatalog("\uFEFF$validJson")
        assertEquals(10L, withBom.dataVersion)

        // Replacement char U+FFFD is rejected
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(validJson.replace("วันขึ้นปีใหม่", "วัน\uFFFDปีใหม่"))
        }

        // Declared complete/partial year with 0 holidays is rejected
        val emptyCompleteYear = """
            {
              "schemaVersion": 1,
              "dataVersion": 10,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "complete" } },
              "holidays": []
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(emptyCompleteYear) }

        val emptyPartialYear = """
            {
              "schemaVersion": 1,
              "dataVersion": 10,
              "updatedAt": "2026-12-04",
              "years": {
                "2569": { "status": "complete" },
                "2570": { "status": "partial" }
              },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(emptyPartialYear) }

        // dataVersion <= 0 is rejected
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(validJson.replace("\"dataVersion\": 10", "\"dataVersion\": 0"))
        }
        assertThrows(HolidayJsonException::class.java) {
            HolidayJsonCodec.decodeCatalog(validJson.replace("\"dataVersion\": 10", "\"dataVersion\": -5"))
        }

        // Holiday in year declared as 'missing' is rejected
        val holidayInMissingYear = """
            {
              "schemaVersion": 1,
              "dataVersion": 10,
              "updatedAt": "2026-12-04",
              "years": { "2569": { "status": "missing" } },
              "holidays": [
                { "date": "2026-01-01", "name": "วันขึ้นปีใหม่", "gov": true, "bank": true }
              ]
            }
        """.trimIndent()
        assertThrows(HolidayJsonException::class.java) { HolidayJsonCodec.decodeCatalog(holidayInMissingYear) }
    }

    @Test
    fun rejectsInvalidUserOverridesAndSyncMetadata() {
        val badOverridesCases = listOf(
            """{"schemaVersion": 2, "overrides": []}""",
            """{"schemaVersion": 1, "overrides": [{"date": "2026-05-01", "action": "unknown"}]}""",
            """{"schemaVersion": 1, "overrides": [{"date": "2026-05-01", "action": "disable"}, {"date": "2026-05-01", "action": "disable"}]}""",
            """{"schemaVersion": 1, "overrides": [{"date": "2026-05-01", "action": "upsert", "name": "  ", "gov": true, "bank": true}]}""",
            """{"schemaVersion": 1, "overrides": [{"date": "2026-05-01", "action": "upsert", "name": "วันหยุด", "gov": false, "bank": false}]}""",
            """{"schemaVersion": 1, "overrides": [{"date": "2026-05-01", "action": "upsert", "name": "วัน\uFFFDหยุด", "gov": true, "bank": true}]}""",
            """{"schemaVersion": 1, "overrides": [{"date": "2026-05-01", "action": "upsert", "name": "วัน${'\uFFFD'}หยุด", "gov": true, "bank": true}]}""",
        )
        for (raw in badOverridesCases) {
            assertThrows("Expected HolidayJsonException for $raw", HolidayJsonException::class.java) {
                HolidayJsonCodec.decodeUserOverrides(raw)
            }
        }

        val badMetadataCases = listOf(
            """{"schemaVersion": 2}""",
            """{"schemaVersion": 1, "lastCheckedEpochMs": -1}""",
            """{"schemaVersion": 1, "lastUpdatedEpochMs": -10}""",
            """{"schemaVersion": 1, "etag": "\"abc\r\nX-Injected: 1\""}""",
            """{"schemaVersion": 1, "etag": "\"abc\u0000\""}""",
        )
        for (raw in badMetadataCases) {
            assertThrows("Expected HolidayJsonException for $raw", HolidayJsonException::class.java) {
                HolidayJsonCodec.decodeSyncMetadata(raw)
            }
        }
    }

    @Test
    fun userOverridesAndSyncMetadataRoundTrip() {
        val overrides = mapOf(
            LocalDate.of(2026, 6, 15) to UserHolidayOverride.Upsert(
                date = LocalDate.of(2026, 6, 15),
                name = "วันหยุดครอบครัว",
                gov = true,
                bank = false,
                substitute = false,
            ),
            LocalDate.of(2026, 5, 1) to UserHolidayOverride.Disable(LocalDate.of(2026, 5, 1)),
        )
        val encodedOverrides = HolidayJsonCodec.encodeUserOverrides(overrides)
        assertEquals(overrides, HolidayJsonCodec.decodeUserOverrides(encodedOverrides))

        val metadata = HolidaySyncMetadata(
            etag = "\"v1-abc\"",
            lastCheckedEpochMs = 1_796_342_400_000L,
            lastUpdatedEpochMs = 1_796_342_400_000L,
        )
        val encodedMeta = HolidayJsonCodec.encodeSyncMetadata(metadata)
        assertEquals(metadata, HolidayJsonCodec.decodeSyncMetadata(encodedMeta))
    }
}
