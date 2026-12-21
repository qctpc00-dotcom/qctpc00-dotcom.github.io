package com.thaicalendar.inkstore

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Process
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokeRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Instrumentation-only activity running in `android:process=":writer"`.
 * Receives raw `MotionEvent` touches injected via `UiAutomation`, records points using [StrokeRecorder],
 * and starts persisting immediately at `ACTION_UP` without signaling write completion to the caller.
 */
class WriterTouchActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var store: InkStore
    private var deviceId: String = "writer-touch"

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val dbPath = requireNotNull(intent.getStringExtra(EXTRA_DB_PATH)) { "Missing $EXTRA_DB_PATH" }
        val readyFilePath = intent.getStringExtra(EXTRA_READY_FILE)

        store = InkStore(
            context = applicationContext,
            dbFile = File(dbPath),
        )

        val surface = object : View(this) {
            private var recorder: StrokeRecorder? = null

            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        val w = width.coerceAtLeast(1).toDouble()
                        val h = height.coerceAtLeast(1).toDouble()
                        val frame = CellFrame.forDate(TEST_DATE, w, h)
                        val rec = StrokeRecorder(
                            date = TEST_DATE,
                            cellFrame = frame,
                            tool = InkTool.FINGER,
                            color = 0xFF000000.toInt(),
                            widthInCellUnits = 6.0,
                            frameWidthUm = 35_000,
                            deviceId = deviceId,
                        )
                        rec.addPoint(event.x, event.y, event.pressure, event.eventTime)
                        recorder = rec
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val rec = recorder ?: return true
                        for (h in 0 until event.historySize) {
                            rec.addPoint(
                                event.getHistoricalX(h),
                                event.getHistoricalY(h),
                                event.getHistoricalPressure(h),
                                event.getHistoricalEventTime(h),
                            )
                        }
                        rec.addPoint(event.x, event.y, event.pressure, event.eventTime)
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        val rec = recorder ?: return true
                        recorder = null
                        rec.addPoint(event.x, event.y, event.pressure, event.eventTime)
                        val stroke = rec.finish(createdAt = System.currentTimeMillis())
                        if (stroke != null) {
                            // Start writing immediately on ACTION_UP (never waits for Ink handoff).
                            scope.launch {
                                store.write(stroke)
                            }
                        }
                        return true
                    }

                    MotionEvent.ACTION_CANCEL -> {
                        recorder?.cancel()
                        recorder = null
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }
        surface.setBackgroundColor(0xFFFFFFFF.toInt())
        setContentView(surface)

        scope.launch {
            store.awaitReady()
            deviceId = store.deviceId()
            if (readyFilePath != null) {
                surface.post {
                    val target = File(readyFilePath)
                    val tmp = File(target.parentFile, "${target.name}.tmp")
                    tmp.writeText(Process.myPid().toString())
                    if (!tmp.renameTo(target)) {
                        target.writeText(Process.myPid().toString())
                        tmp.delete()
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_DB_PATH = "db_path"
        const val EXTRA_READY_FILE = "ready_file"
        const val TEST_DATE = "2026-12-10"
    }
}
