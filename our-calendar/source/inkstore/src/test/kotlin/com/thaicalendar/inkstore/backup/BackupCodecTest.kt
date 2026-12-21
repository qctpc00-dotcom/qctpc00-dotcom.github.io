package com.thaicalendar.inkstore.backup

import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.RawStickerRule
import com.thaicalendar.ink.RawStroke
import com.thaicalendar.ink.StickerEvent
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64

class BackupCodecTest {

    private val devA = "11111111-1111-4111-8111-111111111111"
    private val stroke1Id = "22222222-2222-4222-8222-222222222222"
    private val stroke2Id = "33333333-3333-4333-8333-333333333333"
    private val rawStrokeId = "44444444-4444-4444-8444-444444444444"
    private val eraseEventId = "55555555-5555-4555-8555-555555555555"
    private val restoreEventId = "66666666-6666-4666-8666-666666666666"
    private val actionId1 = "77777777-7777-4777-8777-777777777777"
    private val actionId2 = "88888888-8888-4888-8888-888888888888"
    private val rule1Id = "99999999-9999-4999-8999-999999999999"
    private val rule2Id = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val rawRuleId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
    private val stEvent1Id = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
    private val stEvent2Id = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
    private val stEvent3Id = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"

    @Test
    fun roundTripPreservesStrokesEventsAndFutureVersionRawStrokes() {
        val batch = InkBatch(
            strokes = listOf(
                InkStroke(
                    id = stroke1Id,
                    v = 1,
                    date = "2026-12-17",
                    tool = InkTool.STYLUS.code,
                    color = 0xFF0D2B52.toInt(),
                    widthU = 180,
                    frameWidthUm = 24_000,
                    points = listOf(
                        StrokePoint(120, 340, 450, 0),
                        StrokePoint(180, 390, 520, 16),
                        StrokePoint(-20, 12000, 0, 32),
                    ),
                    author = "ยาย",
                    deviceId = devA,
                    createdAt = 1_765_000_000_000L,
                    seq = 42L,
                ),
                InkStroke(
                    id = stroke2Id,
                    v = 1,
                    date = "2026-12-18",
                    page = 2,
                    tool = InkTool.FINGER.code,
                    color = 0xFFC62828.toInt(),
                    widthU = 220,
                    frameWidthUm = 0,
                    points = listOf(StrokePoint(5000, 4000, 1000, 0)),
                    author = null,
                    deviceId = devA,
                    createdAt = 1_765_000_100_000L,
                    seq = 43L,
                ),
            ),
            events = listOf(
                InkEvent(
                    id = eraseEventId,
                    v = 1,
                    kind = InkEvent.KIND_ERASE,
                    targetId = stroke2Id,
                    actionId = actionId1,
                    author = null,
                    deviceId = devA,
                    createdAt = 1_765_000_200_000L,
                    seq = 9L,
                ),
                InkEvent(
                    id = restoreEventId,
                    v = 1,
                    kind = InkEvent.KIND_RESTORE,
                    targetId = eraseEventId,
                    actionId = actionId2,
                    author = "นิด",
                    deviceId = devA,
                    createdAt = 1_765_000_300_000L,
                    seq = 10L,
                ),
            ),
            unknownVersionStrokes = listOf(
                RawStroke(
                    id = rawStrokeId,
                    v = 2,
                    date = "2026-12-19",
                    tool = 99,
                    color = 0xFF123456.toInt(),
                    widthU = 150,
                    frameWidthUm = 20_000,
                    pointsBlob = byteArrayOf(2, 9, 8, 7, -1),
                    author = null,
                    deviceId = devA,
                    createdAt = 1_765_000_400_000L,
                    seq = 44L,
                ),
            ),
        )

        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 1_765_000_500_000L)
        val json = out.toString(Charsets.UTF_8.name())

        // Must NOT export local seq or ink_meta
        assertFalse(json.contains("\"seq\""))
        assertFalse(json.contains("ink_meta"))

        val decoded = BackupCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(batch.strokes.map { it.copy(seq = 0L) }, decoded.strokes)
        assertEquals(batch.events.map { it.copy(seq = 0L) }, decoded.events)
        assertEquals(batch.unknownVersionStrokes.map { it.copy(seq = 0L) }, decoded.unknownVersionStrokes)
    }

    @Test
    fun goldenJsonMatchesContractExactly() {
        val batch = InkBatch(
            strokes = listOf(
                InkStroke(
                    id = stroke1Id,
                    v = 1,
                    date = "2026-12-05",
                    tool = 2,
                    color = -15914158,
                    widthU = 180,
                    frameWidthUm = 24000,
                    points = listOf(
                        StrokePoint(10, 20, 500, 0),
                        StrokePoint(30, 40, 600, 12),
                    ),
                    author = null,
                    deviceId = devA,
                    createdAt = 1700000000000L,
                    seq = 99L,
                ),
            ),
            events = emptyList(),
        )
        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 1700000001234L)
        val expected = """{"formatVersion":1,"exportedAt":1700000001234,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","page":0,"tool":2,"color":-15914158,"widthU":180,"frameWidthUm":24000,"points":[[10,20,500,0],[30,40,600,12]],"author":null,"deviceId":"$devA","createdAt":1700000000000}],"events":[]}"""
        assertEquals(expected, out.toString(Charsets.UTF_8.name()))

        val parsed = BackupCodec.read(ByteArrayInputStream(expected.toByteArray(Charsets.UTF_8)))
        assertEquals(1, parsed.strokes.size)
        assertEquals(0, parsed.events.size)
    }

    @Test
    fun emptyBatchRoundTripsCleanly() {
        val batch = InkBatch(strokes = emptyList(), events = emptyList())
        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 123L)
        val decoded = BackupCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertTrue(decoded.strokes.isEmpty())
        assertTrue(decoded.events.isEmpty())
        assertTrue(decoded.unknownVersionStrokes.isEmpty())
    }

    @Test
    fun futureFormatVersionIsRejected() {
        val json = """{"formatVersion":2,"exportedAt":1700000000000,"strokes":[],"events":[]}"""
        assertThrows(BackupFormatException::class.java) {
            BackupCodec.read(ByteArrayInputStream(json.toByteArray()))
        }
    }

    @Test
    fun truncatedJsonIsRejected() {
        val json = """{"formatVersion":1,"exportedAt":1700000000000,"strokes":[{"id":"$stroke1Id""""
        assertThrows(BackupFormatException::class.java) {
            BackupCodec.read(ByteArrayInputStream(json.toByteArray()))
        }
    }

    @Test
    fun trailingTokensAfterRootAreRejected() {
        val json = """{"formatVersion":1,"exportedAt":1700000000000,"strokes":[],"events":[]} garbage"""
        assertThrows(BackupFormatException::class.java) {
            BackupCodec.read(ByteArrayInputStream(json.toByteArray()))
        }
    }

    @Test
    fun invalidStrokeRowsAreRejected() {
        val invalidPayloads = listOf(
            // missing id
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"v":1,"date":"2026-12-05","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // invalid uuid
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"not-a-uuid","v":1,"date":"2026-12-05","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // invalid calendar date
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-02-30","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // 0 points
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // decreasing t
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,10],[1,1,500,9]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // pressure > 1000
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,1001,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // unknown tool
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","tool":3,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // negative createdAt
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":-1}],"events":[]}""",
            // negative page
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","page":-1,"tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // v1 page >= 10
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","page":10,"tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
            // non-integer page
            """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","page":"1","tool":1,"color":0,"widthU":10,"frameWidthUm":0,"points":[[0,0,500,0]],"deviceId":"$devA","createdAt":1}],"events":[]}""",
        )

        for (payload in invalidPayloads) {
            assertThrows("Expected BackupFormatException for: $payload", BackupFormatException::class.java) {
                BackupCodec.read(ByteArrayInputStream(payload.toByteArray()))
            }
        }
    }

    @Test
    fun legacyBackupWithoutPageFieldDefaultsToZero() {
        val legacyJson = """{"formatVersion":1,"exportedAt":1700000001234,"strokes":[{"id":"$stroke1Id","v":1,"date":"2026-12-05","tool":2,"color":-15914158,"widthU":180,"frameWidthUm":24000,"points":[[10,20,500,0]],"author":null,"deviceId":"$devA","createdAt":1700000000000}],"events":[]}"""
        val parsed = BackupCodec.read(ByteArrayInputStream(legacyJson.toByteArray()))
        assertEquals(1, parsed.strokes.size)
        assertEquals(0, parsed.strokes[0].page)
    }

    @Test
    fun negativeEventCreatedAtIsRejected() {
        val json = """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[{"id":"$eraseEventId","v":1,"kind":1,"targetId":"$stroke1Id","actionId":"$actionId1","deviceId":"$devA","createdAt":-5}]}"""
        assertThrows(BackupFormatException::class.java) {
            BackupCodec.read(ByteArrayInputStream(json.toByteArray()))
        }
    }

    @Test
    fun invalidEventKindIsRejected() {
        val json = """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[{"id":"$eraseEventId","v":1,"kind":9,"targetId":"$stroke1Id","actionId":"$actionId1","deviceId":"$devA","createdAt":1}]}"""
        assertThrows(BackupFormatException::class.java) {
            BackupCodec.read(ByteArrayInputStream(json.toByteArray()))
        }
    }

    @Test
    fun futureStrokeRequiresValidBase64PointsBlob() {
        val validBlob = Base64.getEncoder().encodeToString(byteArrayOf(2, 3, 4))
        val validJson = """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$rawStrokeId","v":2,"date":"2026-12-05","tool":99,"color":0,"widthU":10,"frameWidthUm":0,"pointsBlob":"$validBlob","deviceId":"$devA","createdAt":1}],"events":[]}"""
        val parsed = BackupCodec.read(ByteArrayInputStream(validJson.toByteArray()))
        assertEquals(1, parsed.unknownVersionStrokes.size)
        assertTrue(byteArrayOf(2, 3, 4).contentEquals(parsed.unknownVersionStrokes[0].pointsBlob))

        val badBase64Json = """{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"$rawStrokeId","v":2,"date":"2026-12-05","tool":99,"color":0,"widthU":10,"frameWidthUm":0,"pointsBlob":"!!!not-base64!!!","deviceId":"$devA","createdAt":1}],"events":[]}"""
        assertThrows(BackupFormatException::class.java) {
            BackupCodec.read(ByteArrayInputStream(badBase64Json.toByteArray()))
        }
    }

    @Test
    fun futureVersionRawStrokeAcceptsPageTenOrGreaterAndRoundTrips() {
        val raw = RawStroke(
            id = rawStrokeId,
            v = 2,
            date = "2026-12-19",
            page = 25,
            tool = 99,
            color = 0xFF123456.toInt(),
            widthU = 150,
            frameWidthUm = 20_000,
            pointsBlob = byteArrayOf(2, 9, 8, 7),
            author = null,
            deviceId = devA,
            createdAt = 1_765_000_400_000L,
        )
        val out = ByteArrayOutputStream()
        BackupCodec.write(InkBatch(strokes = emptyList(), events = emptyList(), unknownVersionStrokes = listOf(raw)), out, exportedAt = 123L)
        val decoded = BackupCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(1, decoded.unknownVersionStrokes.size)
        assertEquals(25, decoded.unknownVersionStrokes[0].page)
    }

    @Test
    fun stickerFieldsOmittedWhenEmptyAndRoundTripWithV1AndFutureVersions() {
        val noStickersOut = ByteArrayOutputStream()
        BackupCodec.write(InkBatch(strokes = emptyList(), events = emptyList()), noStickersOut, exportedAt = 100L)
        val noStickersJson = noStickersOut.toString(Charsets.UTF_8.name())
        assertFalse(noStickersJson.contains("stickerRules"))
        assertFalse(noStickersJson.contains("stickerEvents"))

        val batch = InkBatch(
            strokes = emptyList(),
            events = emptyList(),
            stickerRules = listOf(
                StickerRule(
                    id = rule1Id,
                    type = StickerType.ELECTRIC_BILL,
                    anchorDate = "2027-01-31",
                    recurrence = StickerRecurrence.MONTHLY,
                    remind = true,
                    author = "นิด",
                    deviceId = devA,
                    createdAt = 1_770_000_000_000L,
                    seq = 12L,
                ),
                StickerRule(
                    id = rule2Id,
                    type = StickerType.DOCTOR,
                    anchorDate = "2028-02-29",
                    recurrence = StickerRecurrence.YEARLY,
                    remind = false,
                    author = null,
                    deviceId = devA,
                    createdAt = 1_770_000_100_000L,
                    seq = 13L,
                ),
            ),
            unknownVersionStickerRules = listOf(
                RawStickerRule(
                    id = rawRuleId,
                    v = 2,
                    stickerType = "future_anniversary",
                    anchorDate = "2027-05-10",
                    recurrence = 7,
                    remind = 1,
                    author = null,
                    deviceId = devA,
                    createdAt = 1_770_000_200_000L,
                    seq = 14L,
                ),
            ),
            stickerEvents = listOf(
                StickerEvent(
                    id = stEvent1Id,
                    ruleId = rule1Id,
                    kind = StickerEvent.KIND_SKIP_DATE,
                    effectiveDate = "2027-02-28",
                    actionId = actionId1,
                    author = null,
                    deviceId = devA,
                    createdAt = 1_770_000_300_000L,
                    seq = 21L,
                ),
                StickerEvent(
                    id = stEvent2Id,
                    ruleId = rule1Id,
                    kind = StickerEvent.KIND_RESTORE,
                    targetId = stEvent1Id,
                    effectiveDate = null,
                    actionId = actionId2,
                    author = "ยาย",
                    deviceId = devA,
                    createdAt = 1_770_000_400_000L,
                    seq = 22L,
                ),
                StickerEvent(
                    id = stEvent3Id,
                    v = 2,
                    ruleId = rule2Id,
                    kind = 88,
                    targetId = rule1Id,
                    effectiveDate = "2028-03-01",
                    actionId = actionId2,
                    author = null,
                    deviceId = devA,
                    createdAt = 1_770_000_500_000L,
                    seq = 23L,
                ),
            ),
        )

        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 1_770_000_999_000L)
        val json = out.toString(Charsets.UTF_8.name())
        assertTrue(json.contains("\"stickerRules\""))
        assertTrue(json.contains("\"stickerEvents\""))
        assertFalse(json.contains("\"seq\""))

        val decoded = BackupCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(batch.stickerRules.map { it.copy(seq = 0L) }, decoded.stickerRules)
        assertEquals(
            batch.unknownVersionStickerRules.map { it.copy(seq = 0L) },
            decoded.unknownVersionStickerRules,
        )
        assertEquals(batch.stickerEvents.map { it.copy(seq = 0L) }, decoded.stickerEvents)
    }

    @Test
    fun partialStickerRootFieldsDefaultMissingHalfToEmptyList() {
        val rulesOnly = """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"alms","anchorDate":"2027-01-01","recurrence":0,"remind":1,"author":null,"deviceId":"$devA","createdAt":10}]}"""
        val parsedRulesOnly = BackupCodec.read(ByteArrayInputStream(rulesOnly.toByteArray()))
        assertEquals(1, parsedRulesOnly.stickerRules.size)
        assertTrue(parsedRulesOnly.stickerEvents.isEmpty())

        val eventsOnly = """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerEvents":[{"id":"$stEvent1Id","v":1,"ruleId":"$rule1Id","kind":4,"targetId":"$rule1Id","effectiveDate":null,"actionId":"$actionId1","author":null,"deviceId":"$devA","createdAt":10}]}"""
        val parsedEventsOnly = BackupCodec.read(ByteArrayInputStream(eventsOnly.toByteArray()))
        assertTrue(parsedEventsOnly.stickerRules.isEmpty())
        assertEquals(1, parsedEventsOnly.stickerEvents.size)
    }

    @Test
    fun invalidStickerRulesAndEventsAreRejected() {
        val upperUuid = rule2Id.uppercase()
        val invalidPayloads = listOf(
            // uppercase UUID
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$upperUuid","v":1,"stickerType":"doctor","anchorDate":"2027-01-01","recurrence":0,"remind":1,"deviceId":"$devA","createdAt":1}]}""",
            // non-existent calendar date
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"doctor","anchorDate":"2027-02-29","recurrence":0,"remind":1,"deviceId":"$devA","createdAt":1}]}""",
            // unknown v1 stickerType
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"unknown_type","anchorDate":"2027-01-01","recurrence":0,"remind":1,"deviceId":"$devA","createdAt":1}]}""",
            // v1 recurrence out of 0..2
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"doctor","anchorDate":"2027-01-01","recurrence":3,"remind":1,"deviceId":"$devA","createdAt":1}]}""",
            // string recurrence instead of int
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"doctor","anchorDate":"2027-01-01","recurrence":"1","remind":1,"deviceId":"$devA","createdAt":1}]}""",
            // remind out of 0..1
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"doctor","anchorDate":"2027-01-01","recurrence":0,"remind":2,"deviceId":"$devA","createdAt":1}]}""",
            // boolean remind instead of 0/1
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"doctor","anchorDate":"2027-01-01","recurrence":0,"remind":true,"deviceId":"$devA","createdAt":1}]}""",
            // duplicate field in stickerRule
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"v":1,"stickerType":"doctor","anchorDate":"2027-01-01","recurrence":0,"remind":1,"deviceId":"$devA","createdAt":1}]}""",
            // duplicate root stickerRules
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[],"stickerRules":[]}""",
            // skip_date missing effectiveDate
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerEvents":[{"id":"$stEvent1Id","v":1,"ruleId":"$rule1Id","kind":1,"targetId":"$rule1Id","effectiveDate":null,"actionId":"$actionId1","deviceId":"$devA","createdAt":1}]}""",
            // remind_off with non-null effectiveDate
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerEvents":[{"id":"$stEvent1Id","v":1,"ruleId":"$rule1Id","kind":4,"targetId":"$rule1Id","effectiveDate":"2027-01-01","actionId":"$actionId1","deviceId":"$devA","createdAt":1}]}""",
            // restore with non-null effectiveDate
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerEvents":[{"id":"$stEvent2Id","v":1,"ruleId":"$rule1Id","kind":3,"targetId":"$stEvent1Id","effectiveDate":"2027-01-01","actionId":"$actionId1","deviceId":"$devA","createdAt":1}]}""",
            // stop_from with targetId != ruleId
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerEvents":[{"id":"$stEvent1Id","v":1,"ruleId":"$rule1Id","kind":2,"targetId":"$rule2Id","effectiveDate":"2027-01-01","actionId":"$actionId1","deviceId":"$devA","createdAt":1}]}""",
            // unknown v1 stickerEvent kind
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerEvents":[{"id":"$stEvent1Id","v":1,"ruleId":"$rule1Id","kind":6,"targetId":"$rule1Id","effectiveDate":null,"actionId":"$actionId1","deviceId":"$devA","createdAt":1}]}""",
        )

        for (payload in invalidPayloads) {
            assertThrows("Expected BackupFormatException for: $payload", BackupFormatException::class.java) {
                BackupCodec.read(ByteArrayInputStream(payload.toByteArray()))
            }
        }
    }

    @Test
    fun customStickersRoundTripPreserveFutureVersionsAndBackwardCompat() {
        val customId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val futureCustomId = "11111111-2222-4333-8444-555555555556"
        val custom = com.thaicalendar.ink.CustomSticker(
            id = customId,
            label = "นัดนวด",
            iconKey = "heart",
            colorKey = "pink",
            deletedAt = 5000L,
            author = "ป้า",
            deviceId = devA,
            createdAt = 1000L,
        )
        val futureCustom = com.thaicalendar.ink.RawCustomSticker(
            id = futureCustomId,
            v = 2,
            label = "อนาคต",
            iconKey = "future_icon",
            colorKey = "future_color",
            deletedAt = null,
            author = null,
            deviceId = devA,
            createdAt = 2000L,
        )
        val customRule = StickerRule(
            id = rule1Id,
            v = 1,
            stickerType = "custom:$customId",
            anchorDate = "2027-05-10",
            recurrence = 1,
            remind = 1,
            author = "ป้า",
            deviceId = devA,
            createdAt = 1500L,
        )
        val batch = InkBatch(
            strokes = emptyList(),
            events = emptyList(),
            stickerRules = listOf(customRule),
            customStickers = listOf(custom),
            unknownVersionCustomStickers = listOf(futureCustom),
        )

        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 9999L)
        val json = out.toString(Charsets.UTF_8.name())
        assertTrue(json.contains("\"customStickers\""))
        assertTrue(json.contains("\"formatVersion\":1"))

        val decoded = BackupCodec.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals(listOf(custom), decoded.customStickers)
        assertEquals(listOf(futureCustom), decoded.unknownVersionCustomStickers)
        assertEquals(listOf(customRule), decoded.stickerRules)

        // Ink-only batch must NOT emit customStickers key
        val inkOnlyOut = ByteArrayOutputStream()
        BackupCodec.write(InkBatch(emptyList(), emptyList()), inkOnlyOut, exportedAt = 1L)
        assertTrue(!inkOnlyOut.toString(Charsets.UTF_8.name()).contains("customStickers"))

        // Reject invalid customSticker payloads
        val badCustomPayloads = listOf(
            // label > 20 chars
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"customStickers":[{"id":"$customId","v":1,"label":"${"ก".repeat(21)}","iconKey":"star","colorKey":"blue","deletedAt":null,"deviceId":"$devA","createdAt":1}]}""",
            // blank label
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"customStickers":[{"id":"$customId","v":1,"label":"   ","iconKey":"star","colorKey":"blue","deletedAt":null,"deviceId":"$devA","createdAt":1}]}""",
            // negative deletedAt
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"customStickers":[{"id":"$customId","v":1,"label":"ดี","iconKey":"star","colorKey":"blue","deletedAt":-1,"deviceId":"$devA","createdAt":1}]}""",
            // invalid custom: stickerType in stickerRules
            """{"formatVersion":1,"exportedAt":1,"strokes":[],"events":[],"stickerRules":[{"id":"$rule1Id","v":1,"stickerType":"custom:bad","anchorDate":"2027-01-01","recurrence":0,"remind":1,"deviceId":"$devA","createdAt":1}]}""",
        )
        for (payload in badCustomPayloads) {
            assertThrows("Expected BackupFormatException for: $payload", BackupFormatException::class.java) {
                BackupCodec.read(ByteArrayInputStream(payload.toByteArray()))
            }
        }
    }
}
