package com.thaicalendar.ink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InkVisibilityTest {

    private fun stroke(id: String, v: Int = 1) = InkStroke(
        id = id,
        v = v,
        date = "2026-12-10",
        tool = InkTool.STYLUS.code,
        color = 0xFF000000.toInt(),
        widthU = 100,
        points = listOf(StrokePoint(100, 100, 500, 0)),
        deviceId = "dev-a",
        createdAt = 1000L,
    )

    private fun erase(id: String, strokeId: String, actionId: String, deviceId: String = "dev-a") =
        InkEvent(
            id = id,
            kind = InkEvent.KIND_ERASE,
            targetId = strokeId,
            actionId = actionId,
            deviceId = deviceId,
            createdAt = 2000L,
        )

    private fun restore(id: String, eraseEventId: String, actionId: String, deviceId: String = "dev-a") =
        InkEvent(
            id = id,
            kind = InkEvent.KIND_RESTORE,
            targetId = eraseEventId,
            actionId = actionId,
            deviceId = deviceId,
            createdAt = 3000L,
        )

    @Test
    fun allPermutationsOfArrivalOrderProduceIdenticalVisibility() {
        val s1 = stroke("s1")
        val s2 = stroke("s2")
        val e1 = erase("e1", strokeId = "s1", actionId = "act-1")
        val r1 = restore("r1", eraseEventId = "e1", actionId = "act-2")
        val e2 = erase("e2", strokeId = "s2", actionId = "act-3")

        val allEvents = listOf(e1, r1, e2)
        // Test all 3! = 6 permutations of events and both permutations of strokes
        for (evPerm in permutations(allEvents)) {
            for (stPerm in permutations(listOf(s1, s2))) {
                val visible = InkVisibility.visibleStrokes(stPerm, evPerm).map { it.id }.toSet()
                assertEquals("events=$evPerm strokes=$stPerm", setOf("s1"), visible)
            }
        }
    }

    @Test
    fun concurrentErasesFromTwoDevicesRequireBothUndosToRestore() {
        val s1 = stroke("s1")
        val eraseA = erase("eA", strokeId = "s1", actionId = "actA", deviceId = "dev-a")
        val eraseB = erase("eB", strokeId = "s1", actionId = "actB", deviceId = "dev-b")
        val restoreA = restore("rA", eraseEventId = "eA", actionId = "undoA", deviceId = "dev-a")
        val restoreB = restore("rB", eraseEventId = "eB", actionId = "undoB", deviceId = "dev-b")

        assertFalse(InkVisibility.isVisible(s1, listOf(eraseA)))
        assertFalse(InkVisibility.isVisible(s1, listOf(eraseA, eraseB)))
        // Only A undoes -> still hidden because B's erase is active
        assertFalse(InkVisibility.isVisible(s1, listOf(eraseA, eraseB, restoreA)))
        // Both A and B undo -> visible in every arrival order
        for (perm in permutations(listOf(eraseA, eraseB, restoreA, restoreB))) {
            assertTrue("perm=$perm", InkVisibility.isVisible(s1, perm))
        }
    }

    @Test
    fun activeErasesForActionIsIdempotentOnceRestored() {
        val e1 = erase("e1", "s1", actionId = "act-erase-3")
        val e2 = erase("e2", "s2", actionId = "act-erase-3")
        val e3 = erase("e3", "s3", actionId = "act-erase-3")
        val events = listOf(e1, e2, e3)

        val toRestore = InkVisibility.activeErasesForAction("act-erase-3", events)
        assertEquals(listOf("e1", "e2", "e3"), toRestore.map { it.id })

        val restores = toRestore.mapIndexed { idx, e ->
            restore("r$idx", eraseEventId = e.id, actionId = "act-undo")
        }
        assertTrue(InkVisibility.activeErasesForAction("act-erase-3", events + restores).isEmpty())
    }

    @Test
    fun futureVersionStrokesAreHiddenNotDisplayed() {
        val v1 = stroke("s1", v = 1)
        val v2 = stroke("s2", v = 2)
        val visible = InkVisibility.visibleStrokes(listOf(v1, v2), emptyList())
        assertEquals(listOf("s1"), visible.map { it.id })
    }

    @Test
    fun futureVersionEventsDoNotAffectVisibilityOrUndo() {
        val s1 = stroke("s1")
        val s2 = stroke("s2")
        val v1EraseS2 = erase("e-v1", strokeId = "s2", actionId = "act-v1")

        // Future-version (v = 2) events: erase targeting s1, restore targeting e-v1, unknown kind=99
        val v2EraseS1 = InkEvent(
            id = "e-v2",
            v = 2,
            kind = InkEvent.KIND_ERASE,
            targetId = "s1",
            actionId = "act-v2",
            deviceId = "dev-future",
            createdAt = 5000L,
        )
        val v2RestoreS2 = InkEvent(
            id = "r-v2",
            v = 2,
            kind = InkEvent.KIND_RESTORE,
            targetId = "e-v1",
            actionId = "act-v2-restore",
            deviceId = "dev-future",
            createdAt = 5100L,
        )
        val v2UnknownKind = InkEvent(
            id = "u-v2",
            v = 2,
            kind = 99,
            targetId = "s1",
            actionId = "act-v2-unknown",
            deviceId = "dev-future",
            createdAt = 5200L,
        )

        val events = listOf(v1EraseS2, v2EraseS1, v2RestoreS2, v2UnknownKind)

        // s1 stays visible (v2 erase & unknown kind ignored); s2 stays hidden (v2 restore ignored)
        assertTrue(InkVisibility.isVisible(s1, events))
        assertFalse(InkVisibility.isVisible(s2, events))
        assertEquals(listOf("s1"), InkVisibility.visibleStrokes(listOf(s1, s2), events).map { it.id })
        assertEquals(setOf("s2"), InkVisibility.hiddenStrokeIds(events))
        assertEquals(setOf("e-v1"), InkVisibility.activeEraseIds(events))
        assertEquals(listOf("e-v1"), InkVisibility.activeErasesForAction("act-v1", events).map { it.id })
        assertTrue(InkVisibility.activeErasesForAction("act-v2", events).isEmpty())
    }

    @Test
    fun deduplicatesRepeatedStrokesAndEvents() {
        val s1 = stroke("s1")
        val e1 = erase("e1", "s1", "a1")
        val r1 = restore("r1", "e1", "a2")
        val visible = InkVisibility.visibleStrokes(listOf(s1, s1), listOf(e1, e1, r1, r1))
        assertEquals(1, visible.size)
        assertEquals("s1", visible[0].id)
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
