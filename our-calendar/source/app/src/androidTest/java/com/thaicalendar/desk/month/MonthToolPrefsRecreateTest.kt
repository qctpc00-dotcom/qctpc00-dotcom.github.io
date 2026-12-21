package com.thaicalendar.desk.month

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.SharedPreferencesToolPreferences
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.spike.RenderPath
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 1.7-INT-001 (จำสี): เลือกสีแดงแล้ว recreate `MainActivity` → ปุ่มแดงยังเลือกอยู่ด้วย `SharedPreferences` จริง; ยางลบไม่ถูกจำ
 * (ฉีด `NoOpInkRepository` จึงไม่แตะ DB ลายมือ)
 */
@RunWith(AndroidJUnit4::class)
class MonthToolPrefsRecreateTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun penColorPersistsAcrossActivityRecreate_withRealSharedPreferences() {
        context.getSharedPreferences(SharedPreferencesToolPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        MainActivity.renderPathOverrideForTest = RenderPath.CANVAS
        MainActivity.inkRepositoryFactoryForTest = { _, _ -> NoOpInkRepository }
        MainActivity.settingsStoreFactoryForTest = { InMemoryAppSettingsStore.completedWithPin() }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_PEN_BLUE).assertIsSelected()
                compose.onNodeWithTag(MonthTags.TOOL_PEN_RED).performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsSelected()
                // กดค้างแดงเพื่อเปิดแผง -> เลือก EXTRA_LARGE
                compose.onNodeWithTag(MonthTags.TOOL_PEN_RED).performSemanticsAction(SemanticsActions.OnLongClick)
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.brushSizeOption(PenBrushSize.EXTRA_LARGE)).performClick()
                compose.waitForIdle()
                // แตะดำแล้วกดค้างดำเพื่อเปิดแผง -> เลือก EXTRA_SMALL แล้วกลับไปแดง
                compose.onNodeWithTag(MonthTags.TOOL_PEN_BLACK).performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_PEN_BLACK).performSemanticsAction(SemanticsActions.OnLongClick)
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.brushSizeOption(PenBrushSize.EXTRA_SMALL)).performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_PEN_RED).performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_ERASER).performClick()
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_ERASER).assertIsSelected()

                scenario.recreate()
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.TOOL_PEN_RED).assertIsSelected()
                compose.onNodeWithTag(MonthTags.TOOL_ERASER).assertIsNotSelected()
                // กดค้างเปิดแผงสีแดง: ต้องจำ EXTRA_LARGE
                compose.onNodeWithTag(MonthTags.TOOL_PEN_RED).performSemanticsAction(SemanticsActions.OnLongClick)
                compose.waitForIdle()
                compose.onNodeWithTag(MonthTags.brushSizeOption(PenBrushSize.EXTRA_LARGE)).assertIsSelected()
            }
            val prefs = SharedPreferencesToolPreferences(context)
            assertEquals(PenColor.RED, prefs.loadPenColor())
            assertEquals(PenBrushSize.EXTRA_LARGE, prefs.loadPenBrushSize(PenColor.RED))
            assertEquals(PenBrushSize.EXTRA_SMALL, prefs.loadPenBrushSize(PenColor.BLACK))
            assertEquals(PenBrushSize.NORMAL, prefs.loadPenBrushSize(PenColor.BLUE))
        } finally {
            MainActivity.resetTestOverrides()
            context.getSharedPreferences(SharedPreferencesToolPreferences.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}
