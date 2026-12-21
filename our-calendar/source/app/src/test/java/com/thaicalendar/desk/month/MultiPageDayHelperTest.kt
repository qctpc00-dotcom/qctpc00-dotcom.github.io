package com.thaicalendar.desk.month

import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MultiPageDayHelperTest {

    private fun stroke(id: String, date: String, page: Int = 0) = InkStroke(
        id = id,
        date = date,
        page = page,
        tool = InkTool.STYLUS.code,
        color = 0xFF000000.toInt(),
        widthU = 120,
        points = listOf(StrokePoint(100, 100, 500, 0)),
        deviceId = "dev-1",
        createdAt = 1_700_000_000_000L,
    )

    @Test
    fun nonEmptyPagesByDateSkipsEmptyMiddlePagesAndSortsAscending() {
        val strokes = listOf(
            stroke("s1", "2026-12-16", page = 2),
            stroke("s2", "2026-12-16", page = 0),
            stroke("s3", "2026-12-16", page = 2),
            stroke("s4", "2026-12-15", page = 1),
        )
        val map = nonEmptyPagesByDate(strokes)
        assertEquals(listOf(0, 2), map["2026-12-16"])
        assertEquals(listOf(1), map["2026-12-15"])
        assertNull(map["2026-12-14"])
    }

    @Test
    fun displayedPageAndBadgeTextHandleSingleMultiAndReducedMotion() {
        val pagesMap = mapOf(
            "2026-12-15" to listOf(1),
            "2026-12-16" to listOf(0, 2, 4),
        )
        // <= 1 non-empty page -> no badge, always shows that page
        assertNull(badgeTextFor("2026-12-14", pagesMap, cycleTick = 0, reducedMotion = false))
        assertNull(badgeTextFor("2026-12-15", pagesMap, cycleTick = 1, reducedMotion = false))
        assertEquals(1, displayedPageFor("2026-12-15", pagesMap, cycleTick = 5, reducedMotion = false))

        // >= 2 non-empty pages -> cycles across [0, 2, 4]
        assertEquals(0, displayedPageFor("2026-12-16", pagesMap, cycleTick = 0, reducedMotion = false))
        assertEquals("1/3", badgeTextFor("2026-12-16", pagesMap, cycleTick = 0, reducedMotion = false))
        assertEquals(2, displayedPageFor("2026-12-16", pagesMap, cycleTick = 1, reducedMotion = false))
        assertEquals("2/3", badgeTextFor("2026-12-16", pagesMap, cycleTick = 1, reducedMotion = false))
        assertEquals(4, displayedPageFor("2026-12-16", pagesMap, cycleTick = 2, reducedMotion = false))
        assertEquals("3/3", badgeTextFor("2026-12-16", pagesMap, cycleTick = 2, reducedMotion = false))
        assertEquals(0, displayedPageFor("2026-12-16", pagesMap, cycleTick = 3, reducedMotion = false))

        // reducedMotion -> stays on first non-empty page with "N แผ่น"
        assertEquals(0, displayedPageFor("2026-12-16", pagesMap, cycleTick = 2, reducedMotion = true))
        assertEquals("3 แผ่น", badgeTextFor("2026-12-16", pagesMap, cycleTick = 2, reducedMotion = true))
    }

    @Test
    fun partitionAndVisibleMonthStrokesIsolateMultiPageDaysForZeroRebake() {
        val single0 = stroke("single0", "2026-12-15", page = 0)
        val multi0 = stroke("m0", "2026-12-16", page = 0)
        val multi2 = stroke("m2", "2026-12-16", page = 2)
        val all = listOf(single0, multi0, multi2)
        val pagesMap = nonEmptyPagesByDate(all)

        val partitioned = partitionMonthStrokes(all, pagesMap)
        assertEquals(listOf("single0"), partitioned.staticStrokes.map { it.id })
        assertEquals(listOf("m0"), partitioned.multiPageStrokesByDatePage["2026-12-16" to 0]?.map { it.id })
        assertEquals(listOf("m2"), partitioned.multiPageStrokesByDatePage["2026-12-16" to 2]?.map { it.id })

        val visibleTick0 = visibleMonthStrokes(all, pagesMap, cycleTick = 0, reducedMotion = false)
        assertEquals(listOf("single0", "m0"), visibleTick0.map { it.id })

        val visibleTick1 = visibleMonthStrokes(all, pagesMap, cycleTick = 1, reducedMotion = false)
        assertEquals(listOf("single0", "m2"), visibleTick1.map { it.id })
    }

    @Test
    fun initialDaySheetPageCountCoversMaxNonEmptyAndInitialPage() {
        assertEquals(1, initialDaySheetPageCount(emptyList(), initialPage = 0))
        assertEquals(3, initialDaySheetPageCount(listOf(0, 2), initialPage = 0))
        assertEquals(5, initialDaySheetPageCount(listOf(0, 2), initialPage = 4))
        assertEquals(InkFormat.MAX_PAGES_PER_DAY, initialDaySheetPageCount(listOf(9), initialPage = 9))
    }
}
