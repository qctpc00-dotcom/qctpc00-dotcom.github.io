package com.thaicalendar.desk.month

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.spike.RenderPath
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ตรวจการเปิด MainActivity จริง: แสดง MonthScreen แนวนอนเต็มจอ,
 * พลิกเดือนด้วยปุ่มข้างเคียงแล้วเห็นปุ่ม "กลับวันนี้" และพากลับได้
 */
@RunWith(AndroidJUnit4::class)
class MainActivityMonthLaunchTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun setUpClass() {
            // B-02: ใช้ CANVAS ใต้ instrumentation เพื่อกัน Ink front-buffer crash บน API 35 (ทาง Ink จริงทดสอบด้วย Maestro)
            MainActivity.renderPathOverrideForTest = RenderPath.CANVAS
            MainActivity.settingsStoreFactoryForTest = { InMemoryAppSettingsStore.completedWithPin() }
        }

        @JvmStatic
        @AfterClass
        fun tearDownClass() {
            MainActivity.resetTestOverrides()
        }
    }

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainActivity_opensMonthScreenInLandscapeAndNavigates() {
        rule.onNodeWithTag(MonthTags.MONTH_HEADER).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.TOOL_RAIL).assertIsDisplayed()

        val rootBounds = rule.onNodeWithTag(MonthTags.MONTH_GRID).fetchSemanticsNode().boundsInWindow
        assertTrue(
            "MainActivity must run in landscape (width=${rootBounds.width} > height=${rootBounds.height})",
            rootBounds.width > rootBounds.height,
        )

        rule.onNodeWithTag(MonthTags.MONTH_NEXT_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertIsDisplayed()

        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(MonthTags.MONTH_RETURN_TODAY_BTN).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertIsDisplayed()
    }
}
