package com.thaicalendar.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class StickerModelsTest {

    @Test
    fun standardStickerTypesHave117EntriesAndPreserveOriginal36Ordinals() {
        val original36Ids = listOf(
            "doctor", "medicine", "alms", "electric_bill", "water_bill", "general_bill",
            "blood_test", "vaccine", "dentist", "physio", "pickup_medicine", "health_check", "exercise",
            "internet_bill", "gas_bill", "rent_fee", "credit_bill", "insurance_tax", "income", "transfer_save",
            "trash", "home_repair", "water_plants", "laundry", "refuel", "car_service",
            "birthday", "merit", "pray", "family_visit", "anniversary", "travel", "meeting",
            "parcel", "pet", "important",
        )
        val originalSix = listOf(
            Triple("doctor", "หาหมอ", "หาหมอ"),
            Triple("medicine", "กินยา", "กินยา"),
            Triple("alms", "ใส่บาตร", "ใส่บาตร"),
            Triple("electric_bill", "จ่ายค่าไฟ", "ค่าไฟ"),
            Triple("water_bill", "จ่ายค่าน้ำ", "ค่าน้ำ"),
            Triple("general_bill", "จ่ายบิล", "จ่ายบิล"),
        )
        assertEquals(9, StickerCategory.entries.size)
        assertEquals(117, StickerType.entries.size)
        assertEquals(117, StickerType.entries.map { it.id }.distinct().size)
        val firstSix = StickerType.entries.take(6).map { Triple(it.id, it.labelThai, it.shortLabelThai) }
        assertEquals(originalSix, firstSix)
        assertEquals(original36Ids, StickerType.entries.take(36).map { it.id })

        assertEquals(6, StickerType.byCategory(StickerCategory.SHOPPING_FOOD).size)
        assertEquals(17, StickerType.byCategory(StickerCategory.HEALTH).size)
        assertEquals(18, StickerType.byCategory(StickerCategory.BILLS).size)
        assertEquals(14, StickerType.byCategory(StickerCategory.HOME_CAR).size)
        assertEquals(19, StickerType.byCategory(StickerCategory.MERIT_FAMILY).size)
        assertEquals(11, StickerType.byCategory(StickerCategory.WORK_OFFICE).size)
        assertEquals(11, StickerType.byCategory(StickerCategory.SPORTS_FITNESS).size)
        assertEquals(12, StickerType.byCategory(StickerCategory.HOBBY_LEARNING).size)
        assertEquals(9, StickerType.byCategory(StickerCategory.OTHER).size)
        assertEquals(
            117,
            StickerCategory.entries.sumOf { StickerType.byCategory(it).size },
        )

        for (type in StickerType.entries) {
            assertEquals(type, StickerType.fromId(type.id))
        }
        assertNull(StickerType.fromId("unknown"))
    }

    @Test
    fun customStickerAndCustomRuleValidation() {
        val customId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val custom = CustomSticker(
            id = customId,
            label = "นัดนวด",
            iconKey = "star",
            colorKey = "blue",
            deviceId = "dev-a",
            createdAt = 1000L,
        )
        assertEquals("custom:$customId", custom.stickerTypeId)
        assertEquals(false, custom.isDeleted)

        val rule = StickerRule(
            id = "r-custom",
            v = 1,
            stickerType = customStickerTypeId(customId),
            anchorDate = "2026-12-20",
            recurrence = StickerRecurrence.NONE.code,
            remind = 1,
            deviceId = "dev-a",
            createdAt = 1000L,
        )
        assertNull(rule.type)
        assertEquals(customId, rule.customStickerId)

        // Blank label rejected
        assertThrows(IllegalArgumentException::class.java) {
            CustomSticker(
                id = customId,
                label = "   ",
                iconKey = "star",
                colorKey = "blue",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Label > 20 chars rejected
        assertThrows(IllegalArgumentException::class.java) {
            CustomSticker(
                id = customId,
                label = "ก".repeat(21),
                iconKey = "star",
                colorKey = "blue",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Uppercase UUID rejected
        assertThrows(IllegalArgumentException::class.java) {
            CustomSticker(
                id = customId.uppercase(),
                label = "ทดสอบ",
                iconKey = "star",
                colorKey = "blue",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Invalid custom stickerType rejected
        assertThrows(IllegalArgumentException::class.java) {
            StickerRule(
                id = "r-bad-custom",
                v = 1,
                stickerType = "custom:not-a-uuid",
                anchorDate = "2026-12-20",
                recurrence = 0,
                remind = 1,
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
    }

    @Test
    fun recurrenceCodesMapProperly() {
        assertEquals(StickerRecurrence.NONE, StickerRecurrence.fromCode(0))
        assertEquals(StickerRecurrence.MONTHLY, StickerRecurrence.fromCode(1))
        assertEquals(StickerRecurrence.YEARLY, StickerRecurrence.fromCode(2))
        assertNull(StickerRecurrence.fromCode(-1))
        assertNull(StickerRecurrence.fromCode(3))
    }

    @Test
    fun stickerRuleRejectsInvalidCalendarDateAndInvalidV1Fields() {
        // Non-existent calendar date 2026-02-30
        assertThrows(IllegalArgumentException::class.java) {
            StickerRule(
                id = "r1",
                type = StickerType.DOCTOR,
                anchorDate = "2026-02-30",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Non-ISO format
        assertThrows(IllegalArgumentException::class.java) {
            StickerRule(
                id = "r1",
                v = 1,
                stickerType = "doctor",
                anchorDate = "2026-2-5",
                recurrence = 0,
                remind = 1,
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Unknown v1 stickerType
        assertThrows(IllegalArgumentException::class.java) {
            StickerRule(
                id = "r1",
                v = 1,
                stickerType = "unknown_type",
                anchorDate = "2026-12-18",
                recurrence = 0,
                remind = 1,
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Invalid v1 recurrence
        assertThrows(IllegalArgumentException::class.java) {
            StickerRule(
                id = "r1",
                v = 1,
                stickerType = "doctor",
                anchorDate = "2026-12-18",
                recurrence = 3,
                remind = 1,
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Invalid v1 remind
        assertThrows(IllegalArgumentException::class.java) {
            StickerRule(
                id = "r1",
                v = 1,
                stickerType = "doctor",
                anchorDate = "2026-12-18",
                recurrence = 0,
                remind = 2,
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
    }

    @Test
    fun rawStickerRuleAcceptsFutureVersionAndRejectsV1() {
        val raw = RawStickerRule(
            id = "raw-1",
            v = 2,
            stickerType = "future_sticker",
            anchorDate = "2027-05-01",
            recurrence = 7,
            remind = 1,
            deviceId = "dev-future",
            createdAt = 5000L,
        )
        assertEquals(2, raw.v)
        assertEquals("future_sticker", raw.stickerType)

        assertThrows(IllegalArgumentException::class.java) {
            RawStickerRule(
                id = "raw-v1",
                v = 1,
                stickerType = "doctor",
                anchorDate = "2027-05-01",
                recurrence = 0,
                remind = 1,
                deviceId = "dev-a",
                createdAt = 5000L,
            )
        }
    }

    @Test
    fun stickerEventValidatesKindEffectiveDateAndTargetId() {
        // Valid skip_date & stop_from
        val skip = StickerEvent(
            id = "e1",
            ruleId = "r1",
            kind = StickerEvent.KIND_SKIP_DATE,
            effectiveDate = "2027-02-05",
            actionId = "act-1",
            deviceId = "dev-a",
            createdAt = 1000L,
        )
        assertEquals(LocalDate.of(2027, 2, 5), skip.parsedEffectiveDate)
        assertEquals("r1", skip.targetId)

        // Missing effectiveDate on skip_date
        assertThrows(IllegalArgumentException::class.java) {
            StickerEvent(
                id = "e2",
                ruleId = "r1",
                kind = StickerEvent.KIND_SKIP_DATE,
                effectiveDate = null,
                actionId = "act-1",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Non-null effectiveDate on remind_off
        assertThrows(IllegalArgumentException::class.java) {
            StickerEvent(
                id = "e3",
                ruleId = "r1",
                kind = StickerEvent.KIND_REMIND_OFF,
                effectiveDate = "2027-02-05",
                actionId = "act-1",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Non-null effectiveDate on restore
        assertThrows(IllegalArgumentException::class.java) {
            StickerEvent(
                id = "e4",
                ruleId = "r1",
                kind = StickerEvent.KIND_RESTORE,
                targetId = "e1",
                effectiveDate = "2027-02-05",
                actionId = "act-1",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Mismatched targetId != ruleId for non-restore v1 event
        assertThrows(IllegalArgumentException::class.java) {
            StickerEvent(
                id = "e5",
                ruleId = "r1",
                kind = StickerEvent.KIND_STOP_FROM,
                targetId = "other-id",
                effectiveDate = "2027-02-05",
                actionId = "act-1",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
        // Invalid calendar date on effectiveDate
        assertThrows(IllegalArgumentException::class.java) {
            StickerEvent(
                id = "e6",
                ruleId = "r1",
                kind = StickerEvent.KIND_STOP_FROM,
                effectiveDate = "2027-02-29",
                actionId = "act-1",
                deviceId = "dev-a",
                createdAt = 1000L,
            )
        }
    }
}
