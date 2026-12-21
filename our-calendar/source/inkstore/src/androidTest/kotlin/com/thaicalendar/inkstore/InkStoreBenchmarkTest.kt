package com.thaicalendar.inkstore

import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Measures ACTION_UP -> commit latency for 200 strokes:
 * 1. Idle (empty DB)
 * 2. Under load (observing a 3,000-stroke month via [InkStore.strokes])
 *
 * Reports p50/p95/p99/max to Instrumentation status and Logcat (`InkBenchmark`).
 */
@RunWith(AndroidJUnit4::class)
class InkStoreBenchmarkTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var testDir: File

    @Before
    fun setUp() {
        testDir = File(context.cacheDir, "bench-test-${UUID.randomUUID()}")
        testDir.mkdirs()
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    private fun realisticPoints(seed: Int): List<StrokePoint> =
        List(40) { i ->
            StrokePoint(
                x = 500 + ((seed * 31 + i * 47) % 9000),
                y = 500 + ((seed * 19 + i * 29) % 7000),
                p = 300 + (i * 15) % 700,
                t = i * 8,
            )
        }

    private fun percentileMs(sortedNanos: LongArray, p: Double): Double {
        val idx = ((p / 100.0) * (sortedNanos.size - 1)).toInt().coerceIn(0, sortedNanos.lastIndex)
        return sortedNanos[idx] / 1_000_000.0
    }

    @Test
    fun measureCommitLatencyIdleAndUnder3000StrokeLoad() = runBlocking {
        // 1) Idle: 200 strokes on fresh DB
        val idleStore = InkStore(context, File(testDir, "bench-idle.db"))
        val idleLatencies = LongArray(200)
        try {
            idleStore.awaitReady()
            for (i in 0 until 200) {
                val draft = StrokeDraft(
                    date = "2026-12-%02d".format((i % 28) + 1),
                    tool = InkTool.STYLUS,
                    color = 0xFF000000.toInt(),
                    widthU = 120,
                    frameWidthUm = 35_000,
                    points = realisticPoints(i),
                )
                val t0 = System.nanoTime()
                val res = idleStore.write(draft)
                idleLatencies[i] = System.nanoTime() - t0
                assertTrue(res is WriteResult.Success)
            }
        } finally {
            idleStore.close()
        }

        // 2) Loaded: seed 3,000 strokes across Dec 2026, observe month Flow, and measure 200 more writes
        val loadedStore = InkStore(context, File(testDir, "bench-loaded.db"))
        val loadedLatencies = LongArray(200)
        try {
            loadedStore.awaitReady()
            val devId = loadedStore.deviceId()
            val seedStrokes = List(3_000) { i ->
                InkStroke(
                    id = "seed-$i",
                    date = "2026-12-%02d".format((i % 31) + 1),
                    tool = InkTool.STYLUS.code,
                    color = 0xFF000000.toInt(),
                    widthU = 120,
                    frameWidthUm = 35_000,
                    points = realisticPoints(i),
                    deviceId = devId,
                    createdAt = 1_796_860_800_000L + i,
                )
            }
            val seedRes = loadedStore.merge(InkBatch(seedStrokes, emptyList()))
            assertEquals(WriteResult.Success(MergeResult(3_000, 0)), seedRes)

            // Active collector simulating Month view reloading while writing
            val observerJob = launch(Dispatchers.Default) {
                loadedStore.strokes("2026-12-01", "2026-12-31").collect { /* simulate UI load */ }
            }
            try {
                // Ensure initial 3,000-stroke query has loaded
                assertEquals(3_000, loadedStore.strokes("2026-12-01", "2026-12-31").first().size)

                for (i in 0 until 200) {
                    val draft = StrokeDraft(
                        date = "2026-12-%02d".format((i % 31) + 1),
                        tool = InkTool.STYLUS,
                        color = 0xFF000000.toInt(),
                        widthU = 120,
                        frameWidthUm = 35_000,
                        points = realisticPoints(3_000 + i),
                    )
                    val t0 = System.nanoTime()
                    val res = loadedStore.write(draft)
                    loadedLatencies[i] = System.nanoTime() - t0
                    assertTrue(res is WriteResult.Success)
                }
            } finally {
                observerJob.cancel()
            }
        } finally {
            loadedStore.close()
        }

        idleLatencies.sort()
        loadedLatencies.sort()

        val summary = buildString {
            append("device=${Build.MANUFACTURER} ${Build.MODEL} (API ${Build.VERSION.SDK_INT}) | ")
            append(
                "idle(200): p50=%.2fms p95=%.2fms p99=%.2fms max=%.2fms | ".format(
                    percentileMs(idleLatencies, 50.0),
                    percentileMs(idleLatencies, 95.0),
                    percentileMs(idleLatencies, 99.0),
                    idleLatencies.last() / 1_000_000.0,
                ),
            )
            append(
                "loaded3000(200): p50=%.2fms p95=%.2fms p99=%.2fms max=%.2fms".format(
                    percentileMs(loadedLatencies, 50.0),
                    percentileMs(loadedLatencies, 95.0),
                    percentileMs(loadedLatencies, 99.0),
                    loadedLatencies.last() / 1_000_000.0,
                ),
            )
        }
        Log.i("InkBenchmark", summary)
        instrumentation.sendStatus(
            0,
            Bundle().apply { putString("InkBenchmark", summary) },
        )
    }
}
