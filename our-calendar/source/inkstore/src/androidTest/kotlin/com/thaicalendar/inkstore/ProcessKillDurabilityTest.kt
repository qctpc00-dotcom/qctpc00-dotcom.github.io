package com.thaicalendar.inkstore

import android.content.Intent
import android.os.Process
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ProcessKillDurabilityTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var testDir: File

    @Before
    fun setUp() {
        testDir = File(context.cacheDir, "kill-test-${UUID.randomUUID()}")
        testDir.mkdirs()
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    @Test
    fun sigkillImmediatelyAfterWriteSuccessKeepsAllPoints20Of20Rounds() {
        val dbFile = File(testDir, "kill20.db")
        val expectedById = LinkedHashMap<String, List<com.thaicalendar.ink.StrokePoint>>()

        for (round in 0 until 20) {
            val strokeId = "kill-round-$round-${UUID.randomUUID()}"
            val pidFile = File(testDir, "round-$round.pid")
            val doneFile = File(testDir, "round-$round.done")
            expectedById[strokeId] = WriterService.buildRoundPoints(round)

            val intent = Intent(context, WriterService::class.java).apply {
                putExtra(WriterService.EXTRA_DB_PATH, dbFile.absolutePath)
                putExtra(WriterService.EXTRA_STROKE_ID, strokeId)
                putExtra(WriterService.EXTRA_ROUND, round)
                putExtra(WriterService.EXTRA_PID_FILE, pidFile.absolutePath)
                putExtra(WriterService.EXTRA_DONE_FILE, doneFile.absolutePath)
            }
            context.startService(intent)

            // Wait until :writer confirms WriteResult.Success
            val doneContent = waitForFileContent(doneFile, timeoutMs = 15_000L)
            assertTrue("Round $round failed: $doneContent", doneContent.startsWith("OK:"))
            val writerPid = doneContent.removePrefix("OK:").trim().toInt()
            assertTrue("Writer must run in separate process", writerPid != Process.myPid())

            // Immediately send SIGKILL (no DB close, no shutdown hooks)
            Process.killProcess(writerPid)
            waitForProcessExit(writerPid, timeoutMs = 10_000L)

            // Reopen database fresh and verify all rounds written so far survived intact point-for-point
            val reader = InkStore(context, dbFile)
            try {
                runBlocking {
                    val strokes = reader.strokes("2026-12-01", "2026-12-31").first()
                    assertEquals("Round $round stroke count", round + 1, strokes.size)
                    val latest = strokes.first { it.id == strokeId }
                    assertEquals("Round $round points", expectedById[strokeId], latest.points)
                }
            } finally {
                reader.close()
            }
        }
    }

    @Test
    fun uiAutomationTouchThenSigkill500msAfterActionUpPersistsStroke() {
        val dbFile = File(testDir, "touch-kill.db")
        val readyFile = File(testDir, "touch-ready.pid")

        val launchIntent = Intent(context, WriterTouchActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(WriterTouchActivity.EXTRA_DB_PATH, dbFile.absolutePath)
            putExtra(WriterTouchActivity.EXTRA_READY_FILE, readyFile.absolutePath)
        }
        context.startActivity(launchIntent)

        // Wait only until the activity window is ready to receive touch (NOT any write completion signal!)
        val writerPid = waitForFileContent(readyFile, timeoutMs = 15_000L).trim().toInt()
        assertTrue("Activity must run in :writer process", writerPid != Process.myPid())
        // Give window focus a short moment to settle before injecting touch
        SystemClock.sleep(400L)

        val dm = context.resources.displayMetrics
        val startX = dm.widthPixels * 0.25f
        val startY = dm.heightPixels * 0.35f
        val endX = dm.widthPixels * 0.70f
        val endY = dm.heightPixels * 0.65f

        val uiAutomation = instrumentation.uiAutomation
        val downTime = SystemClock.uptimeMillis()

        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        assertTrue("Inject ACTION_DOWN", uiAutomation.injectInputEvent(downEvent, true))
        downEvent.recycle()

        val steps = 10
        for (i in 1..steps) {
            val fraction = i.toFloat() / steps
            val x = startX + (endX - startX) * fraction
            val y = startY + (endY - startY) * fraction
            val eventTime = downTime + i * 12L
            SystemClock.sleep(12L)
            val moveEvent = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_MOVE, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            assertTrue("Inject ACTION_MOVE #$i", uiAutomation.injectInputEvent(moveEvent, true))
            moveEvent.recycle()
        }

        val upTime = downTime + (steps + 1) * 12L
        SystemClock.sleep(12L)
        val upEvent = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, endX, endY, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        assertTrue("Inject ACTION_UP", uiAutomation.injectInputEvent(upEvent, true))
        upEvent.recycle()

        // Kill 500ms after ACTION_UP WITHOUT waiting for any completion signal from :writer
        SystemClock.sleep(500L)
        Process.killProcess(writerPid)
        waitForProcessExit(writerPid, timeoutMs = 10_000L)

        val reader = InkStore(context, dbFile)
        try {
            runBlocking {
                val strokes = reader.strokes("2026-12-01", "2026-12-31").first()
                assertEquals("Expected persisted touch stroke after SIGKILL", 1, strokes.size)
                assertTrue(
                    "Expected multi-point stroke, got ${strokes[0].points.size} points",
                    strokes[0].points.size >= 5,
                )
            }
        } finally {
            reader.close()
        }
    }

    private fun waitForFileContent(file: File, timeoutMs: Long): String {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (file.exists() && file.length() > 0L) {
                val text = file.readText()
                if (text.isNotBlank()) return text
            }
            SystemClock.sleep(20L)
        }
        throw AssertionError("Timed out waiting for ${file.absolutePath}")
    }

    private fun waitForProcessExit(pid: Int, timeoutMs: Long) {
        val procDir = File("/proc/$pid")
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (procDir.exists() && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(20L)
        }
        assertTrue("Process $pid did not exit within ${timeoutMs}ms", !procDir.exists())
        // Small settle pause after kernel reaps PID
        SystemClock.sleep(50L)
    }
}
