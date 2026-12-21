package com.thaicalendar.desk.debug

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.ink.MonthInkDefaults
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.ink.CellFrame
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkBatch
import com.thaicalendar.inkstore.InkStore
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin

/**
 * Debug-only deep link (`thaicalendar-debug://seed-strokes?count=3000&month=2026-12`)
 * สำหรับสร้างลายมือจำลองทดสอบประสิทธิภาพ 3,000 เส้นบนเครื่องจริง (1.6-DEV-001) โดยไม่หลุดเข้า release build
 */
class DebugStrokeSeederActivity : ComponentActivity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusText by mutableStateOf("กำลังเตรียมข้อมูลลายมือทดสอบ…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uri = intent?.data
        val count = (uri?.getQueryParameter("count")?.toIntOrNull() ?: DEFAULT_COUNT)
            .coerceIn(1, MAX_COUNT)
        val month = uri?.getQueryParameter("month")
            ?.let { raw -> runCatching { YearMonth.parse(raw) }.getOrNull() }
            ?: YearMonth.now()
        val launchMain = uri?.getQueryParameter("launchMain")?.toBooleanStrictOrNull() ?: true

        setContent {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CalendarColors.Paper)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = statusText,
                    fontSize = 22.sp,
                    color = CalendarColors.PrintInk,
                )
            }
        }

        scope.launch {
            statusText = "กำลังสร้างลายมือทดสอบ $count เส้น สำหรับเดือน $month…"
            val outcome = withContext(Dispatchers.IO) {
                seedStrokes(month = month, count = count)
            }
            statusText = outcome
            if (launchMain) {
                startActivity(
                    Intent(this@DebugStrokeSeederActivity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    },
                )
                finish()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun seedStrokes(month: YearMonth, count: Int): String {
        val store = InkStore(context = applicationContext)
        return try {
            val deviceId = runCatching {
                store.awaitReady()
                store.deviceId()
            }.getOrElse {
                return "เตรียมฐานข้อมูลไม่สำเร็จ ไม่สามารถสร้างลายมือทดสอบได้"
            }
            val nowMs = System.currentTimeMillis()
            val daysInMonth = month.lengthOfMonth()
            val rows = CellFrame.rowsInMonth(month.year, month.monthValue)
            val frameHeightU = CellFrame.frameHeightU(rows).toInt()
            val stripTopU = (frameHeightU * 0.62).toInt()
            val stripHeightU = (frameHeightU * 0.30).toInt().coerceAtLeast(400)

            val strokes = ArrayList<InkStroke>(count)
            for (i in 0 until count) {
                val day = (i % daysInMonth) + 1
                val dateIso = month.atDay(day).toString()
                val isStylus = (i % 3 == 0)
                val tool = if (isStylus) InkTool.STYLUS else InkTool.FINGER
                val lane = (i / daysInMonth) % 4
                val yBase = stripTopU + (stripHeightU * (lane + 1)) / 5
                val startX = 700 + ((i * 317) % 3500)
                val spanX = 2800 + ((i * 173) % 2400)
                val amplitude = 160 + ((i * 53) % 240)
                val pointCount = 12
                val points = ArrayList<StrokePoint>(pointCount)
                for (pIdx in 0 until pointCount) {
                    val frac = pIdx.toDouble() / (pointCount - 1)
                    val x = (startX + spanX * frac).toInt()
                    val y = (yBase + sin(frac * 2.0 * PI) * amplitude).toInt()
                    val pressure = if (isStylus) {
                        (350 + (550 * sin(frac * PI)).toInt()).coerceIn(0, InkFormat.MAX_PRESSURE)
                    } else {
                        InkFormat.MAX_PRESSURE
                    }
                    points.add(StrokePoint(x = x, y = y, p = pressure, t = pIdx * 10))
                }
                strokes.add(
                    InkStroke(
                        id = UUID.randomUUID().toString().lowercase(),
                        v = InkFormat.CURRENT_VERSION,
                        date = dateIso,
                        tool = tool.code,
                        color = MonthInkDefaults.PEN_BLUE_ARGB,
                        widthU = if (isStylus) 220 else 180,
                        frameWidthUm = 0,
                        points = points,
                        author = null,
                        deviceId = deviceId,
                        createdAt = nowMs - (count - i) * 10L,
                    ),
                )
            }

            when (val res = store.merge(InkBatch(strokes = strokes, events = emptyList()))) {
                is WriteResult.Success -> "สร้างลายมือทดสอบเสร็จแล้ว ${res.value.insertedStrokes} เส้น ($month)"
                WriteResult.StorageFull -> "พื้นที่เก็บเต็ม สร้างลายมือทดสอบไม่ได้"
                is WriteResult.Failure -> "สร้างลายมือทดสอบไม่สำเร็จ (${res.errorCode ?: "-"})"
            }
        } finally {
            store.close()
        }
    }

    companion object {
        private const val DEFAULT_COUNT = 3000
        private const val MAX_COUNT = 10_000
    }
}
