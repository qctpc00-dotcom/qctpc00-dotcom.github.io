package com.thaicalendar.inkstore

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.Process
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Instrumentation-only service running in `android:process=":writer"`.
 * Opens [InkStore], writes a deterministic multi-point stroke, signals completion once
 * [WriteResult.Success] returns, and intentionally stays open without closing the DB
 * so the test process can send `SIGKILL` immediately.
 */
class WriterService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) return START_NOT_STICKY
        val dbPath = intent.getStringExtra(EXTRA_DB_PATH) ?: return START_NOT_STICKY
        val strokeId = intent.getStringExtra(EXTRA_STROKE_ID) ?: return START_NOT_STICKY
        val round = intent.getIntExtra(EXTRA_ROUND, 0)
        val pidFilePath = intent.getStringExtra(EXTRA_PID_FILE) ?: return START_NOT_STICKY
        val doneFilePath = intent.getStringExtra(EXTRA_DONE_FILE) ?: return START_NOT_STICKY

        writeAtomically(File(pidFilePath), Process.myPid().toString())

        serviceScope.launch {
            val store = InkStore(
                context = applicationContext,
                dbFile = File(dbPath),
            )
            val points = buildRoundPoints(round)
            val result = store.write(
                StrokeDraft(
                    id = strokeId,
                    date = "2026-12-10",
                    tool = InkTool.STYLUS,
                    color = 0xFF112233.toInt(),
                    widthU = 120 + round,
                    frameWidthUm = 35_000,
                    points = points,
                ),
            )
            val payload = when (result) {
                is WriteResult.Success -> "OK:${Process.myPid()}"
                is WriteResult.StorageFull -> "FULL"
                is WriteResult.Failure -> "FAIL:${result.errorCode}:${result.message}"
            }
            writeAtomically(File(doneFilePath), payload)
        }
        return START_NOT_STICKY
    }

    private fun writeAtomically(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }

    companion object {
        const val EXTRA_DB_PATH = "db_path"
        const val EXTRA_STROKE_ID = "stroke_id"
        const val EXTRA_ROUND = "round"
        const val EXTRA_PID_FILE = "pid_file"
        const val EXTRA_DONE_FILE = "done_file"

        fun buildRoundPoints(round: Int): List<StrokePoint> =
            List(25) { idx ->
                StrokePoint(
                    x = 500 + round * 100 + idx * 37,
                    y = 1000 + round * 50 + idx * 23,
                    p = (200 + idx * 30).coerceAtMost(1000),
                    t = idx * 8,
                )
            }
    }
}
