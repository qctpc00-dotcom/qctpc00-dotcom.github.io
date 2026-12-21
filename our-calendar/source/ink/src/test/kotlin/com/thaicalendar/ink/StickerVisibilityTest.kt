package com.thaicalendar.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StickerVisibilityTest {

    private fun rule(
        id: String,
        type: StickerType = StickerType.ELECTRIC_BILL,
        anchorDate: String = "2027-01-05",
        recurrence: StickerRecurrence = StickerRecurrence.MONTHLY,
        remind: Boolean = true,
        createdAt: Long = 1000L,
    ) = StickerRule(
        id = id,
        type = type,
        anchorDate = anchorDate,
        recurrence = recurrence,
        remind = remind,
        deviceId = "dev-a",
        createdAt = createdAt,
    )

    private fun skip(
        id: String,
        ruleId: String,
        date: String,
        actionId: String = "act-$id",
        createdAt: Long = 2000L,
    ) = StickerEvent(
        id = id,
        ruleId = ruleId,
        kind = StickerEvent.KIND_SKIP_DATE,
        effectiveDate = date,
        actionId = actionId,
        deviceId = "dev-a",
        createdAt = createdAt,
    )

    private fun stop(
        id: String,
        ruleId: String,
        fromDate: String,
        actionId: String = "act-$id",
        createdAt: Long = 2000L,
    ) = StickerEvent(
        id = id,
        ruleId = ruleId,
        kind = StickerEvent.KIND_STOP_FROM,
        effectiveDate = fromDate,
        actionId = actionId,
        deviceId = "dev-a",
        createdAt = createdAt,
    )

    private fun restore(
        id: String,
        ruleId: String,
        targetEventId: String,
        actionId: String = "act-$id",
        createdAt: Long = 3000L,
    ) = StickerEvent(
        id = id,
        ruleId = ruleId,
        kind = StickerEvent.KIND_RESTORE,
        targetId = targetEventId,
        actionId = actionId,
        deviceId = "dev-a",
        createdAt = createdAt,
    )

    private fun remindOff(
        id: String,
        ruleId: String,
        actionId: String = "act-$id",
        createdAt: Long = 2000L,
    ) = StickerEvent(
        id = id,
        ruleId = ruleId,
        kind = StickerEvent.KIND_REMIND_OFF,
        actionId = actionId,
        deviceId = "dev-a",
        createdAt = createdAt,
    )

    private fun remindOn(
        id: String,
        ruleId: String,
        actionId: String = "act-$id",
        createdAt: Long = 2000L,
    ) = StickerEvent(
        id = id,
        ruleId = ruleId,
        kind = StickerEvent.KIND_REMIND_ON,
        actionId = actionId,
        deviceId = "dev-a",
        createdAt = createdAt,
    )

    @Test
    fun monthlyEndOfMonth29To31ClampsToLastDayAndNeverMatchesBeforeAnchor() {
        val jan31 = rule("r-31", anchorDate = "2027-01-31", recurrence = StickerRecurrence.MONTHLY)

        // Never before anchorDate
        assertFalse(StickerVisibility.matchesDate(jan31, LocalDate.of(2026, 12, 31)))
        assertFalse(StickerVisibility.matchesDate(jan31, LocalDate.of(2027, 1, 30)))

        // 12+ months including non-leap Feb 2027, 30-day Apr 2027, and leap Feb 2028
        val range = StickerVisibility.resolveForDateRange(
            rules = listOf(jan31),
            events = emptyList(),
            startDate = LocalDate.of(2027, 1, 1),
            endDate = LocalDate.of(2028, 3, 31),
        )
        val expectedDates = listOf(
            LocalDate.of(2027, 1, 31),
            LocalDate.of(2027, 2, 28),
            LocalDate.of(2027, 3, 31),
            LocalDate.of(2027, 4, 30),
            LocalDate.of(2027, 5, 31),
            LocalDate.of(2027, 6, 30),
            LocalDate.of(2027, 7, 31),
            LocalDate.of(2027, 8, 31),
            LocalDate.of(2027, 9, 30),
            LocalDate.of(2027, 10, 31),
            LocalDate.of(2027, 11, 30),
            LocalDate.of(2027, 12, 31),
            LocalDate.of(2028, 1, 31),
            LocalDate.of(2028, 2, 29), // Leap year hits 29th, NOT 28th
            LocalDate.of(2028, 3, 31),
        )
        assertEquals(expectedDates, range.keys.toList())
    }

    @Test
    fun yearlyLeapDayFeb29ClampsToFeb28InNonLeapYears() {
        val leapRule = rule(
            id = "r-leap",
            type = StickerType.DOCTOR,
            anchorDate = "2028-02-29",
            recurrence = StickerRecurrence.YEARLY,
        )

        assertFalse(StickerVisibility.matchesDate(leapRule, LocalDate.of(2027, 2, 28)))
        assertFalse(StickerVisibility.matchesDate(leapRule, LocalDate.of(2028, 2, 28)))
        assertTrue(StickerVisibility.matchesDate(leapRule, LocalDate.of(2028, 2, 29)))
        assertTrue(StickerVisibility.matchesDate(leapRule, LocalDate.of(2029, 2, 28)))
        assertTrue(StickerVisibility.matchesDate(leapRule, LocalDate.of(2030, 2, 28)))
        assertTrue(StickerVisibility.matchesDate(leapRule, LocalDate.of(2031, 2, 28)))
        assertFalse(StickerVisibility.matchesDate(leapRule, LocalDate.of(2032, 2, 28)))
        assertTrue(StickerVisibility.matchesDate(leapRule, LocalDate.of(2032, 2, 29)))
    }

    @Test
    fun skipDateAndStopFromAndRestoreAreOrderAndClockIndependent() {
        val monthly5th = rule("r1", anchorDate = "2027-01-05", recurrence = StickerRecurrence.MONTHLY)
        val skipFeb = skip("e-skip-feb", "r1", "2027-02-05", createdAt = 999_999L)
        val stopApr = stop("e-stop-apr", "r1", "2027-04-05", createdAt = 100L)

        // Without restore: Jan & Mar visible; Feb skipped; Apr+ stopped
        for (perm in permutations(listOf(skipFeb, stopApr))) {
            val map = StickerVisibility.resolveForDateRange(
                rules = listOf(monthly5th),
                events = perm,
                startDate = LocalDate.of(2027, 1, 1),
                endDate = LocalDate.of(2027, 6, 30),
            )
            assertEquals(
                listOf(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 3, 5)),
                map.keys.toList(),
            )
        }

        // With restore targeting stop_from (even with older createdAt): Apr+ reappear, Feb still skipped
        val restoreStop = restore("e-restore-stop", "r1", targetEventId = "e-stop-apr", createdAt = 1L)
        for (perm in permutations(listOf(skipFeb, stopApr, restoreStop, skipFeb))) {
            val map = StickerVisibility.resolveForDateRange(
                rules = listOf(monthly5th, monthly5th),
                events = perm,
                startDate = LocalDate.of(2027, 1, 1),
                endDate = LocalDate.of(2027, 5, 31),
            )
            assertEquals(
                listOf(
                    LocalDate.of(2027, 1, 5),
                    LocalDate.of(2027, 3, 5),
                    LocalDate.of(2027, 4, 5),
                    LocalDate.of(2027, 5, 5),
                ),
                map.keys.toList(),
            )
        }
    }

    @Test
    fun remindToggleCyclesWithoutClockForBothDefaultTrueAndDefaultFalse() {
        // Rule starting with remind = true: true -> remind_off (false) -> restore (true) -> remind_off2 (false)
        val rTrue = rule("r-true", remind = true)
        assertTrue(StickerVisibility.isRemindEnabled(rTrue, emptyList()))

        val off1 = remindOff("off-1", "r-true", createdAt = 5000L)
        assertFalse(StickerVisibility.isRemindEnabled(rTrue, listOf(off1)))

        val restoreOff1 = restore("res-1", "r-true", targetEventId = "off-1", createdAt = 10L)
        for (perm in permutations(listOf(off1, restoreOff1))) {
            assertTrue(StickerVisibility.isRemindEnabled(rTrue, perm))
        }

        val off2 = remindOff("off-2", "r-true", createdAt = 1L)
        for (perm in permutations(listOf(off1, restoreOff1, off2))) {
            assertFalse(StickerVisibility.isRemindEnabled(rTrue, perm))
        }

        // Rule starting with remind = false: false -> remind_on (true) -> restore (false)
        val rFalse = rule("r-false", remind = false)
        assertFalse(StickerVisibility.isRemindEnabled(rFalse, emptyList()))

        val on1 = remindOn("on-1", "r-false", createdAt = 9000L)
        assertTrue(StickerVisibility.isRemindEnabled(rFalse, listOf(on1)))

        val restoreOn1 = restore("res-on-1", "r-false", targetEventId = "on-1", createdAt = 5L)
        for (perm in permutations(listOf(on1, restoreOn1))) {
            assertFalse(StickerVisibility.isRemindEnabled(rFalse, perm))
        }
    }

    @Test
    fun duplicateStickerTypeOnSameDayCollapsesDeterministicByRuleId() {
        val date = LocalDate.of(2027, 3, 10)
        val rLaterId = StickerRule(
            id = "b-rule",
            type = StickerType.WATER_BILL,
            anchorDate = "2027-01-10",
            recurrence = StickerRecurrence.MONTHLY,
            remind = true,
            deviceId = "dev-b",
            createdAt = 100L, // earlier clock, larger id
        )
        val rSmallerId = StickerRule(
            id = "a-rule",
            type = StickerType.WATER_BILL,
            anchorDate = "2027-03-10",
            recurrence = StickerRecurrence.NONE,
            remind = false,
            deviceId = "dev-a",
            createdAt = 9999L, // later clock, smaller id -> wins as primary!
        )
        val rDoctor = StickerRule(
            id = "c-doc",
            type = StickerType.DOCTOR,
            anchorDate = "2027-03-10",
            recurrence = StickerRecurrence.NONE,
            remind = false,
            deviceId = "dev-a",
            createdAt = 500L,
        )

        for (perm in permutations(listOf(rLaterId, rSmallerId, rDoctor))) {
            val resolved = StickerVisibility.resolveForDate(perm, emptyList(), date)
            // Ordered by StickerType: DOCTOR first, WATER_BILL second
            assertEquals(listOf(StickerType.DOCTOR, StickerType.WATER_BILL), resolved.map { it.type })

            val water = resolved[1]
            assertEquals(StickerRecurrence.NONE, water.recurrence)
            assertEquals(LocalDate.of(2027, 3, 10), water.anchorDate)
            assertEquals(listOf("a-rule", "b-rule"), water.backingRuleIds)
            // True because b-rule has remind enabled
            assertTrue(water.isRemindEnabled)
        }
    }

    @Test
    fun isRuleActiveAtAllDetectsFullyStoppedOrSkippedRules() {
        val oneShot = rule("r-one", anchorDate = "2027-01-15", recurrence = StickerRecurrence.NONE)
        assertTrue(StickerVisibility.isRuleActiveAtAll(oneShot, emptyList()))
        assertFalse(StickerVisibility.isRuleActiveAtAll(oneShot, listOf(skip("s1", "r-one", "2027-01-15"))))
        assertFalse(StickerVisibility.isRuleActiveAtAll(oneShot, listOf(stop("st1", "r-one", "2027-01-15"))))

        val monthly = rule("r-mon", anchorDate = "2027-01-05", recurrence = StickerRecurrence.MONTHLY)
        // Stopped at anchorDate -> dead everywhere
        assertFalse(StickerVisibility.isRuleActiveAtAll(monthly, listOf(stop("st2", "r-mon", "2027-01-05"))))
        // Stopped in Feb, Jan still visible -> active!
        assertTrue(StickerVisibility.isRuleActiveAtAll(monthly, listOf(stop("st3", "r-mon", "2027-02-05"))))
        // Jan skipped AND stopped from Feb -> 0 visible dates -> inactive!
        assertFalse(
            StickerVisibility.isRuleActiveAtAll(
                monthly,
                listOf(skip("sk-jan", "r-mon", "2027-01-05"), stop("st-feb", "r-mon", "2027-02-05")),
            ),
        )
        // Huge range stop_from completes instantaneously via Pigeonhole bound
        assertTrue(
            StickerVisibility.isRuleActiveAtAll(
                monthly,
                listOf(stop("st-far", "r-mon", "9999-12-31")),
            ),
        )
    }

    @Test
    fun activeEventsToRestoreForActionIsIdempotentAndIgnoresFutureVersions() {
        val e1 = skip("e1", "r1", "2027-02-05", actionId = "act-batch")
        val e2 = skip("e2", "r2", "2027-02-05", actionId = "act-batch")
        val futureRule = StickerRule(
            id = "r-v2",
            v = 2,
            stickerType = "future_type",
            anchorDate = "2027-02-05",
            recurrence = 9,
            remind = 1,
            deviceId = "dev-future",
            createdAt = 1000L,
        )
        val futureEvent = StickerEvent(
            id = "e-v2",
            v = 2,
            ruleId = "r1",
            kind = 99,
            targetId = "r1",
            effectiveDate = null,
            actionId = "act-batch",
            deviceId = "dev-future",
            createdAt = 2000L,
        )

        val rules = listOf(rule("r1", anchorDate = "2027-02-05", recurrence = StickerRecurrence.NONE), futureRule)
        assertEquals(listOf("r1"), StickerVisibility.activeRules(rules, emptyList()).map { it.id })

        val toRestore = StickerVisibility.activeEventsToRestoreForAction("act-batch", listOf(e1, e2, futureEvent))
        assertEquals(listOf("e1", "e2"), toRestore.map { it.id })

        val restores = toRestore.mapIndexed { idx, ev ->
            restore("res-$idx", ev.ruleId, ev.id, actionId = "act-undo")
        }
        assertTrue(
            StickerVisibility.activeEventsToRestoreForAction(
                "act-batch",
                listOf(e1, e2, futureEvent) + restores,
            ).isEmpty(),
        )
    }

    @Test
    fun customStickersResolveWithOrderingSoftDeleteAndMissingFallback() {
        val date = LocalDate.of(2027, 4, 15)
        val idA = "00000000-0000-4000-8000-00000000000a"
        val idB = "00000000-0000-4000-8000-00000000000b"
        val idMissing = "00000000-0000-4000-8000-00000000000c"

        val customA = CustomSticker(
            id = idA,
            label = "นัดนวด",
            iconKey = "heart",
            colorKey = "pink",
            deletedAt = 9999L, // soft-deleted must still render!
            deviceId = "dev-a",
            createdAt = 1000L,
        )
        val customB = CustomSticker(
            id = idB,
            label = "รดน้ำ",
            iconKey = "water_plants",
            colorKey = "green",
            deviceId = "dev-a",
            createdAt = 1100L,
        )
        val rDoc = rule("r-doc", StickerType.DOCTOR, "2027-04-15", StickerRecurrence.NONE)
        val rB = StickerRule(
            id = "r-b",
            v = 1,
            stickerType = customStickerTypeId(idB),
            anchorDate = "2027-04-15",
            recurrence = 0,
            remind = 1,
            deviceId = "dev-a",
            createdAt = 1200L,
        )
        val rA = StickerRule(
            id = "r-a",
            v = 1,
            stickerType = customStickerTypeId(idA),
            anchorDate = "2027-04-15",
            recurrence = 0,
            remind = 0,
            deviceId = "dev-a",
            createdAt = 1300L,
        )
        val rMissing = StickerRule(
            id = "r-m",
            v = 1,
            stickerType = customStickerTypeId(idMissing),
            anchorDate = "2027-04-15",
            recurrence = 0,
            remind = 1,
            deviceId = "dev-a",
            createdAt = 1400L,
        )

        val resolved = StickerVisibility.resolveForDate(
            rules = listOf(rMissing, rB, rA, rDoc),
            events = emptyList(),
            date = date,
            customStickers = mapOf(idA to customA, idB to customB),
        )
        assertEquals(
            listOf("doctor", "custom:$idA", "custom:$idB", "custom:$idMissing"),
            resolved.map { it.stickerTypeId },
        )
        assertEquals("นัดนวด", resolved[1].labelThai)
        assertEquals("heart", resolved[1].iconKey)
        assertEquals("pink", resolved[1].colorKey)
        assertEquals("สติ๊กเกอร์", resolved[3].labelThai)
        assertEquals("star", resolved[3].iconKey)
        assertEquals("slate", resolved[3].colorKey)
    }

    @Test
    fun frequentStickerTypesCountsActiveRulesAndPadsToLimit() {
        val rules = listOf(
            rule("r1", StickerType.PET, "2027-01-01", StickerRecurrence.NONE),
            rule("r2", StickerType.PET, "2027-01-02", StickerRecurrence.NONE),
            rule("r3", StickerType.BIRTHDAY, "2027-01-03", StickerRecurrence.NONE),
            rule("r4", StickerType.TRASH, "2027-01-04", StickerRecurrence.NONE),
        )
        val events = listOf(skip("s-trash", "r4", "2027-01-04"))
        val top = StickerVisibility.frequentStickerTypes(rules, events, limit = 6)
        assertEquals(6, top.size)
        assertEquals(StickerType.PET, top[0])
        assertEquals(StickerType.BIRTHDAY, top[1])
        assertFalse(top.subList(0, 2).contains(StickerType.TRASH))
    }

    private fun <T> permutations(items: List<T>): List<List<T>> {
        if (items.size <= 1) return listOf(items)
        val out = ArrayList<List<T>>()
        for (i in items.indices) {
            val head = items[i]
            val rest = items.take(i) + items.drop(i + 1)
            for (tail in permutations(rest)) {
                out.add(listOf(head) + tail)
            }
        }
        return out
    }
}
