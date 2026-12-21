package com.thaicalendar.desk.spike

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.thaicalendar.desk.R
import java.util.Locale
import kotlin.math.roundToInt

/** testTag ของหน้าจอ spike (ใช้ทั้ง Compose UI test และ Maestro ผ่าน resource-id) */
object SpikeTags {
    const val SURFACE = "drawSurface"
    const val DEVICE = "deviceLabel"
    const val RENDER_PATH = "renderPathLabel"
    const val INPUT = "inputLabel"
    const val PRESSURE = "pressureLabel"
    const val TOUCH_SIZE = "touchSizeLabel"
    const val RATE = "rateLabel"
    const val STROKES = "strokeCountLabel"
    const val TOGGLE = "toggleRenderPathButton"
    const val CLEAR = "clearButton"
}

private data class InfoSnapshot(
    val tool: InputTool?,
    val pressure: Float,
    val touchMajorDp: Float,
    val hz: Int,
    val strokes: Int,
)

private const val INFO_REFRESH_MS = 200L

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SpikeScreen(sdkInt: Int = Build.VERSION.SDK_INT) {
    var renderPath by rememberSaveable { mutableStateOf(RenderPath.defaultFor(sdkInt)) }
    val stats = remember { SpikeStats() }
    var clearRequest by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf(InfoSnapshot(null, 0f, 0f, 0, 0)) }

    // อัปเดตแถบข้อมูลด้วย Handler (ไม่ recompose ทุก event และไม่ทำให้ Compose test ไม่ idle)
    DisposableEffect(stats) {
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                info = InfoSnapshot(
                    tool = stats.lastTool,
                    pressure = stats.lastPressure,
                    touchMajorDp = stats.lastTouchMajorDp,
                    hz = stats.rateMeter.rateHz(SystemClock.uptimeMillis()),
                    strokes = stats.strokeCount,
                )
                handler.postDelayed(this, INFO_REFRESH_MS)
            }
        }
        handler.post(tick)
        onDispose { handler.removeCallbacks(tick) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.White)
            .semantics { testTagsAsResourceId = true },
    ) {
        key(renderPath) {
            AndroidView(
                factory = { ctx ->
                    stats.reset()
                    when (renderPath) {
                        RenderPath.INK -> InkSurface(ctx, stats)
                        RenderPath.CANVAS -> CanvasSurface(ctx, stats)
                    }
                },
                update = { view ->
                    // ล้างเฉพาะเมื่อ clearRequest เปลี่ยนจากค่าที่ view นี้จัดการไปแล้ว
                    // (view ใหม่หลังสลับทางเริ่มจากค่าปัจจุบัน จึงไม่ถูกล้างเอง)
                    val handled = view.getTag(R.id.spike_clear_request) as Int?
                    if (handled != null && handled != clearRequest) {
                        when (view) {
                            is InkSurface -> view.clear()
                            is CanvasSurface -> view.clear()
                        }
                    }
                    view.setTag(R.id.spike_clear_request, clearRequest)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(SpikeTags.SURFACE),
            )
        }

        InfoPanel(
            sdkInt = sdkInt,
            renderPath = renderPath,
            info = info,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp),
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BigButton("สลับทางวาด", SpikeTags.TOGGLE) { renderPath = renderPath.toggled() }
            BigButton("ล้างจอ", SpikeTags.CLEAR) {
                clearRequest++
                info = info.copy(strokes = 0)
            }
        }
    }
}

@Composable
private fun InfoPanel(sdkInt: Int, renderPath: RenderPath, info: InfoSnapshot, modifier: Modifier) {
    val textStyle = Modifier.padding(vertical = 2.dp)
    Column(
        modifier
            .background(Color(0xE6F2F2F2), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        InfoText("${Build.MANUFACTURER} ${Build.MODEL} · API $sdkInt", SpikeTags.DEVICE, textStyle)
        InfoText(renderPath.label(sdkInt), SpikeTags.RENDER_PATH, textStyle, bold = true)
        InfoText("input: ${info.tool?.thaiLabel ?: "-"}", SpikeTags.INPUT, textStyle)
        InfoText("แรงกด: ${String.format(Locale.US, "%.2f", info.pressure)}", SpikeTags.PRESSURE, textStyle)
        InfoText("touch: ${info.touchMajorDp.roundToInt()} dp", SpikeTags.TOUCH_SIZE, textStyle)
        InfoText("${info.hz} Hz", SpikeTags.RATE, textStyle)
        InfoText("เส้น: ${info.strokes}", SpikeTags.STROKES, textStyle)
    }
}

@Composable
private fun InfoText(text: String, tag: String, modifier: Modifier, bold: Boolean = false) {
    Text(
        text = text,
        fontSize = 20.sp,
        fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.Bold else null,
        color = Color.Black,
        modifier = modifier.testTag(tag),
    )
}

@Composable
private fun BigButton(text: String, tag: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .heightIn(min = 56.dp)
            .widthIn(min = 56.dp)
            .testTag(tag),
    ) {
        Text(text, fontSize = 20.sp)
    }
}
