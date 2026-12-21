package com.thaicalendar.inkstore

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumentation entry points invoked by `tools/power-cut-test.sh`.
 * When run as part of normal `connectedDebugAndroidTest` (no `powercut_prefix` arg), both methods
 * return cleanly as no-ops so they never interfere with the standard test suite.
 */
@RunWith(AndroidJUnit4::class)
class PowerCutHookTest {

    private val args = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun writeOneStroke() = runBlocking {
        val prefix = args.getString("powercut_prefix") ?: return@runBlocking
        val dbName = args.getString("powercut_db") ?: "powercut.db"
        val round = args.getString("powercut_round")?.toIntOrNull()
            ?: throw IllegalArgumentException("Missing powercut_round")
        val strokeId = strokeIdForRound(prefix, round)

        val store = InkStore(context, context.getDatabasePath(dbName))
        // Intentionally do NOT close() if caller cuts power right after instrumentation finishes;
        // WriteResult.Success guarantees SQLite has already fsynced the TRUNCATE journal commit.
        val points = expectedPoints(round)
        val res = store.write(
            StrokeDraft(
                id = strokeId,
                date = "2026-12-10",
                tool = InkTool.STYLUS,
                color = 0xFF000000.toInt(),
                widthU = 120,
                frameWidthUm = 35_000,
                points = points,
            ),
        )
        assertTrue("write failed: $res", res is WriteResult.Success)
    }

    @Test
    fun verifyStrokeExists() = runBlocking {
        val prefix = args.getString("powercut_prefix") ?: return@runBlocking
        val dbName = args.getString("powercut_db") ?: "powercut.db"
        val round = args.getString("powercut_round")?.toIntOrNull()
            ?: throw IllegalArgumentException("Missing powercut_round")

        val store = InkStore(context, context.getDatabasePath(dbName))
        try {
            store.awaitReady()
            assertEquals(StoreHealth.Healthy, store.health.value)
            val strokes = store.strokes("2026-12-01", "2026-12-31").first()
            val byId = strokes.associateBy { it.id }
            assertEquals("Expected all $round prior strokes to survive", round, strokes.size)
            for (r in 1..round) {
                val expectedId = strokeIdForRound(prefix, r)
                val found = byId[expectedId]
                assertTrue(
                    "Missing stroke $expectedId (round $r/$round) after power cut (found ${strokes.size} strokes)",
                    found != null,
                )
                assertEquals("Corrupted points for $expectedId", expectedPoints(r), found!!.points)
            }
        } finally {
            store.close()
        }
    }

    private fun strokeIdForRound(prefix: String, round: Int): String = "$prefix-r$round"

    private fun expectedPoints(round: Int): List<StrokePoint> =
        List(20) { i ->
            StrokePoint(
                x = 1000 + round * 50 + i * 33,
                y = 2000 + round * 40 + i * 21,
                p = 400 + i * 25,
                t = i * 10,
            )
        }
}
