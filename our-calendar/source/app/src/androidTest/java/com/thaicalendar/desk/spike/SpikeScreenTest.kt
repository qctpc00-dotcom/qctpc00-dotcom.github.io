package com.thaicalendar.desk.spike

import android.app.UiAutomation
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpikeScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<SpikeActivity>()

    private val sdk = Build.VERSION.SDK_INT

    @Test
    fun showsDefaultRenderPathLabelForThisApi() {
        rule.onNodeWithTag(SpikeTags.RENDER_PATH)
            .assertTextEquals(RenderPath.defaultFor(sdk).label(sdk))
    }

    @Test
    fun infoBarShowsDeviceApiInputPressureAndHz() {
        rule.onNodeWithTag(SpikeTags.DEVICE).assertIsDisplayed()
        rule.onNode(hasTestTag(SpikeTags.DEVICE) and hasText("API $sdk", substring = true))
            .assertIsDisplayed()
        rule.onNode(hasTestTag(SpikeTags.DEVICE) and hasText(Build.MODEL, substring = true))
            .assertIsDisplayed()
        rule.onNodeWithTag(SpikeTags.INPUT).assertIsDisplayed()
        rule.onNodeWithTag(SpikeTags.PRESSURE).assertIsDisplayed()
        rule.onNodeWithTag(SpikeTags.RATE).assertIsDisplayed()
        rule.onNodeWithTag(SpikeTags.TOUCH_SIZE).assertIsDisplayed()
    }

    @Test
    fun canvasSwipeShowsNonZeroHz() {
        selectPath(RenderPath.CANVAS)
        injectSwipe(0.2f, 0.6f, 0.8f, 0.65f, durationMs = 400)
        val hz = Regex("""^[1-9]\d* Hz$""")
        rule.waitUntil(timeoutMillis = 2_000) { textOf(SpikeTags.RATE).matches(hz) }
    }

    @Test
    fun canvasStylusSwipeDrawsAndShowsPen() {
        selectPath(RenderPath.CANVAS)
        injectSwipe(0.2f, 0.6f, 0.8f, 0.65f, durationMs = 300, toolType = MotionEvent.TOOL_TYPE_STYLUS)
        waitForStrokeCount("เส้น: 1")
        rule.waitUntil(timeoutMillis = 2_000) { textOf(SpikeTags.INPUT) == "input: ปากกา" }
    }

    @Test
    fun canvasFingerRightAfterPenIsRejected() {
        selectPath(RenderPath.CANVAS)
        injectSwipe(0.2f, 0.6f, 0.8f, 0.65f, durationMs = 300, toolType = MotionEvent.TOOL_TYPE_STYLUS)
        // นิ้วลงทันที (< 500ms หลังยกปากกา) → ต้องไม่วาด
        injectSwipe(0.2f, 0.8f, 0.7f, 0.85f, durationMs = 150)
        waitForStrokeCount("เส้น: 1")
        Thread.sleep(700)
        waitForStrokeCount("เส้น: 1")
    }

    @Test
    fun canvasPalmSizedTouchIsRejected() {
        selectPath(RenderPath.CANVAS)
        val density = rule.activity.resources.displayMetrics.density
        val palmDp = PalmRejectionFilter.DEFAULT_PALM_THRESHOLD_DP + 20f
        val palmPx = palmDp * density
        injectSwipe(0.2f, 0.6f, 0.8f, 0.65f, durationMs = 300, touchMajorPx = palmPx)
        rule.waitUntil(timeoutMillis = 2_000) {
            textOf(SpikeTags.TOUCH_SIZE) == "touch: ${palmDp.toInt()} dp"
        }
        Thread.sleep(500)
        waitForStrokeCount("เส้น: 0")
    }

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode()
            .config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString()

    @Test
    fun toggleChangesLabelAndBack() {
        val start = RenderPath.defaultFor(sdk)
        rule.onNodeWithTag(SpikeTags.TOGGLE).performClick()
        rule.onNodeWithTag(SpikeTags.RENDER_PATH).assertTextEquals(start.toggled().label(sdk))
        rule.onNodeWithTag(SpikeTags.TOGGLE).performClick()
        rule.onNodeWithTag(SpikeTags.RENDER_PATH).assertTextEquals(start.label(sdk))
    }

    @Test
    fun canvasDrawAndClear() {
        selectPath(RenderPath.CANVAS)
        drawAndExpectStrokes()
        rule.onNodeWithTag(SpikeTags.CLEAR).performClick()
        waitForStrokeCount("เส้น: 0")
        rule.onNodeWithTag(SpikeTags.INPUT).assertTextEquals("input: นิ้ว")
    }

    @Test
    fun inkDrawAndClear() {
        assumeNoFrontBufferInTestProcess()
        selectPath(RenderPath.INK)
        drawAndExpectStrokes()
        rule.onNodeWithTag(SpikeTags.CLEAR).performClick()
        waitForStrokeCount("เส้น: 0")
    }

    /** สลับไป-กลับหลายรอบ (ทุก view ถูกสร้าง/ทำลาย) แล้วยังวาดต่อได้ */
    @Test
    fun switchPathsRepeatedlyThenDraw() {
        repeat(4) { rule.onNodeWithTag(SpikeTags.TOGGLE).performClick() }
        rule.onNodeWithTag(SpikeTags.RENDER_PATH).assertTextEquals(RenderPath.defaultFor(sdk).label(sdk))
        selectPath(RenderPath.CANVAS)
        drawAndExpectStrokes()
    }

    @Test
    fun canvasDrawsInLandscapeAndPortrait() {
        selectPath(RenderPath.CANVAS)
        drawAfterRotations()
    }

    @Test
    fun inkDrawsInLandscapeAndPortrait() {
        assumeNoFrontBufferInTestProcess()
        selectPath(RenderPath.INK)
        drawAfterRotations()
    }

    /**
     * ทาง Ink + front-buffer (API 29+) วาดใน process ของ instrumentation ไม่เสถียร:
     * RenderThread SIGSEGV ใน libhwui / เส้นไม่ handoff เป็นพักๆ — เกิดเฉพาะตอนรันใต้ Espresso/Compose test
     * (ซึ่งปั๊ม main looper เอง) ทั้ง SwiftShader และ GPU host
     * แอปที่รันเองบน emulator เดียวกัน (adb input, Maestro) ไม่เคย crash → ทาง Ink บน API 29+
     * ทดสอบด้วย .maestro/spike-smoke.yaml และบนเครื่องจริงแทน
     */
    private fun assumeNoFrontBufferInTestProcess() {
        assumeTrue(
            "Ink front-buffer drawing is covered by Maestro on API 29+ (unstable inside instrumentation)",
            sdk < RenderPath.FRONT_BUFFER_MIN_SDK,
        )
    }

    private fun selectPath(path: RenderPath) {
        if (RenderPath.defaultFor(sdk) != path) {
            rule.onNodeWithTag(SpikeTags.TOGGLE).performClick()
        }
        rule.onNodeWithTag(SpikeTags.RENDER_PATH).assertTextEquals(path.label(sdk))
    }

    /**
     * หมุนจอแบบระบบ (เหมือนผู้ใช้หมุนแท็บเล็ต) แล้ววาดต่อ
     * ใช้ UiAutomation.setRotation ไม่ใช่ activity.requestedOrientation — แอปไม่เคยบังคับทิศทางเอง
     * และ requestedOrientation ทำให้ทาง Ink front-buffer บน emulator ไม่ handoff เส้น/RenderThread crash
     */
    private fun drawAfterRotations() {
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        try {
            // เริ่มจาก rotation 0 เสมอ: emulator อาจค้างทิศที่ Maestro หมุนไว้รอบก่อน (user_rotation ถูกเก็บถาวร)
            ui.setRotation(UiAutomation.ROTATION_FREEZE_0)
            Thread.sleep(3_000)
            rule.waitForIdle()
            val startsLandscape = surfaceIsLandscape()
            for ((rotation, wantLandscape) in listOf(
                UiAutomation.ROTATION_FREEZE_90 to !startsLandscape,
                UiAutomation.ROTATION_FREEZE_0 to startsLandscape,
            )) {
                ui.setRotation(rotation)
                // รอจนพื้นที่วาดเปลี่ยนรูปทรงตามการหมุนจริง ก่อนลากเส้น
                rule.waitUntil(timeoutMillis = 10_000) { surfaceIsLandscape() == wantLandscape }
                rule.waitForIdle()
                Thread.sleep(3_000) // emulator หมุนจอช้า: ระหว่างหมุน ระบบยกเลิก touch (ACTION_CANCEL) → รอให้จบก่อน
                rule.onNodeWithTag(SpikeTags.CLEAR).performClick()
                waitForStrokeCount("เส้น: 0")
                drawAndExpectStrokes()
            }
        } finally {
            ui.setRotation(UiAutomation.ROTATION_UNFREEZE)
        }
    }

    private fun surfaceIsLandscape(): Boolean {
        val size = rule.onNodeWithTag(SpikeTags.SURFACE).fetchSemanticsNode().size
        return size.width > size.height
    }

    private fun drawAndExpectStrokes() {
        injectSwipe(0.2f, 0.6f, 0.8f, 0.65f, durationMs = 400)
        injectSwipe(0.3f, 0.75f, 0.6f, 0.7f, durationMs = 300)
        waitForStrokeCount("เส้น: 2")
    }

    /**
     * ลากนิ้วผ่าน input pipeline จริงของระบบ (เหมือน adb/Maestro) เว้นช่วง ~8ms ต่อ event
     * ไม่ใช้ performTouchInput ของ Compose: มันส่ง event ทั้งเส้นรวดเดียวเข้า view โดยตรง
     * ซึ่งทาง Ink front-buffer บน emulator รับไม่ได้ (RenderThread crash / เส้นไม่ handoff) — ไม่ใช่พฤติกรรมของนิ้ว/ปากกาจริง
     * พิกัดเป็นสัดส่วนของพื้นที่วาด
     */
    private fun injectSwipe(
        fx0: Float,
        fy0: Float,
        fx1: Float,
        fy1: Float,
        durationMs: Long,
        toolType: Int = MotionEvent.TOOL_TYPE_FINGER,
        touchMajorPx: Float = 10f,
    ) {
        rule.waitForIdle()
        val bounds = rule.onNodeWithTag(SpikeTags.SURFACE).fetchSemanticsNode().boundsInWindow
        val loc = IntArray(2)
        rule.runOnUiThread { rule.activity.window.decorView.getLocationOnScreen(loc) }
        fun x(f: Float) = loc[0] + bounds.left + bounds.width * f
        fun y(f: Float) = loc[1] + bounds.top + bounds.height * f
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val down = SystemClock.uptimeMillis()
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType })
        val source = if (toolType == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN
        fun send(action: Int, t: Long, px: Float, py: Float) {
            val coords = arrayOf(MotionEvent.PointerCoords().apply {
                x = px; y = py; pressure = 1f; size = 0.05f; touchMajor = touchMajorPx; touchMinor = touchMajorPx
            })
            val ev = MotionEvent.obtain(
                down, t, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, source, 0,
            )
            ui.injectInputEvent(ev, true)
            ev.recycle()
        }
        send(MotionEvent.ACTION_DOWN, down, x(fx0), y(fy0))
        val steps = (durationMs / 8).toInt().coerceAtLeast(2)
        for (i in 1..steps) {
            Thread.sleep(8)
            val f = i.toFloat() / steps
            send(MotionEvent.ACTION_MOVE, SystemClock.uptimeMillis(), x(fx0 + (fx1 - fx0) * f), y(fy0 + (fy1 - fy0) * f))
        }
        send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis(), x(fx1), y(fy1))
    }

    private fun waitForStrokeCount(text: String) {
        try {
            rule.waitUntil(timeoutMillis = 5_000) {
                rule.onAllNodes(hasTestTag(SpikeTags.STROKES) and hasText(text))
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: ComposeTimeoutException) {
            val actual = rule.onNodeWithTag(SpikeTags.STROKES).fetchSemanticsNode()
                .config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString()
            val path = rule.onNodeWithTag(SpikeTags.RENDER_PATH).fetchSemanticsNode()
                .config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString()
            throw AssertionError("expected '$text' but was '$actual' on '$path'", e)
        }
    }
}
