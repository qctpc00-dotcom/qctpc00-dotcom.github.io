package com.thaicalendar.desk.month

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.desk.ink.CommittedStrokeBitmapCache
import com.thaicalendar.desk.ink.MonthGridLayout
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.settings.DayNumberDisplaySettingsSubScreen
import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.settings.SettingsFlow
import com.thaicalendar.desk.settings.SettingsSubScreen
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.desk.ui.theme.CalendarTheme
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.CalendarThemes
import com.thaicalendar.desk.ui.theme.DayNumberDisplayMode
import com.thaicalendar.desk.ui.theme.DayNumberDisplaySettings
import com.thaicalendar.desk.ui.theme.LocalDayNumberDisplaySettings
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class MonthDayNumberDisplayTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleDayCell(
        date: LocalDate = LocalDate.of(2026, 12, 15),
        isToday: Boolean = false,
        strokeCount: Int = 0,
        bottomLabelText: String? = null,
    ): MonthCellUiModel.Day = MonthCellUiModel.Day(
        date = date,
        dayNumberText = date.dayOfMonth.toString(),
        numberTone = if (isToday) DayNumberTone.HOLIDAY_OR_SUNDAY_RED else DayNumberTone.WEEKDAY_NAVY,
        isToday = isToday,
        lunarText = "ขึ้น 6 ค่ำ",
        lunarIsRed = false,
        lunarIsBold = false,
        isWanPhra = false,
        chineseDayText = null,
        isChineseDayBoxed = false,
        chineseDayIsRed = false,
        solarTermChinese = null,
        bottomLabelText = bottomLabelText,
        bottomLabelIsHoliday = bottomLabelText != null,
        strokeCount = strokeCount,
        talkBackDescription = "วันอังคารที่ ${date.dayOfMonth} ธันวาคม พ.ศ. 2569",
    )

    @Test
    fun sharedPreferencesStore_roundTripsModeAndHalo() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = context.getSharedPreferences(
            SharedPreferencesAppSettingsStore.PREFS_NAME,
            android.content.Context.MODE_PRIVATE,
        )
        prefs.edit().remove("day_number_display_mode").remove("ink_halo_enabled").commit()

        val store = SharedPreferencesAppSettingsStore(context)
        assertEquals(DayNumberDisplaySettings.DEFAULT, store.loadDayNumberDisplaySettings())

        val saved = DayNumberDisplaySettings(
            mode = DayNumberDisplayMode.TOP_LEFT_SMALL,
            inkHaloEnabled = true,
        )
        store.saveDayNumberDisplaySettings(saved)

        val reloaded = SharedPreferencesAppSettingsStore(context).loadDayNumberDisplaySettings()
        assertEquals(DayNumberDisplayMode.TOP_LEFT_SMALL, reloaded.mode)
        assertTrue(reloaded.inkHaloEnabled)

        // ล้างค่ากลับเป็น default
        store.saveDayNumberDisplaySettings(DayNumberDisplaySettings.DEFAULT)
        assertFalse(store.loadDayNumberDisplaySettings().inkHaloEnabled)
    }

    @Test
    fun settingsSubScreen_showsPreviewCardsSixModesAndHaloSwitch() {
        var current = DayNumberDisplaySettings.DEFAULT
        rule.setContent {
            var state by remember { mutableStateOf(DayNumberDisplaySettings.DEFAULT) }
            CalendarTheme(themeStyle = CalendarThemeStyle.DEFAULT, lockFontScale = false) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    DayNumberDisplaySettingsSubScreen(
                        settings = state,
                        onUpdateSettings = {
                            state = it
                            current = it
                        },
                    )
                }
            }
        }

        rule.onNodeWithTag(SettingsTags.DAY_NUMBER_DISPLAY_SCREEN).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.DAY_NUMBER_DISPLAY_PREVIEW_EMPTY).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.DAY_NUMBER_DISPLAY_PREVIEW_INK).assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.dayNumberDisplayMode(DayNumberDisplayMode.NORMAL.storageKey)).assertIsSelected()
        rule.onNodeWithTag(SettingsTags.SWITCH_INK_HALO).assertIsOff()

        for (mode in DayNumberDisplayMode.entries) {
            rule.onNodeWithTag(SettingsTags.dayNumberDisplayMode(mode.storageKey))
                .performScrollTo()
                .performClick()
            assertEquals(mode, current.mode)
        }

        rule.onNodeWithTag(SettingsTags.SWITCH_INK_HALO).performScrollTo().performClick()
        assertTrue(current.inkHaloEnabled)
        rule.onNodeWithTag(SettingsTags.SWITCH_INK_HALO).assertIsOn()
    }

    @Test
    fun modernDayCell_hideWithInk_hidesNumberOnlyWhenHasInkAndKeepsTalkBack() {
        val emptyDate = LocalDate.of(2026, 12, 14)
        val inkDate = LocalDate.of(2026, 12, 15)

        rule.setContent {
            CalendarTheme(themeStyle = CalendarThemeStyle.DEFAULT, lockFontScale = false) {
                CompositionLocalProvider(
                    LocalDayNumberDisplaySettings provides DayNumberDisplaySettings(
                        mode = DayNumberDisplayMode.HIDE_WITH_INK,
                    ),
                ) {
                    androidx.compose.foundation.layout.Row {
                        Box(Modifier.requiredSize(160.dp, 120.dp)) {
                            ModernDayCell(
                                cell = sampleDayCell(date = emptyDate, strokeCount = 0),
                                rowCount = 5,
                            )
                        }
                        Box(Modifier.requiredSize(160.dp, 120.dp)) {
                            ModernDayCell(
                                cell = sampleDayCell(date = inkDate, strokeCount = 2),
                                rowCount = 5,
                            )
                        }
                    }
                }
            }
        }

        rule.onNodeWithTag(MonthTags.dayNumber(emptyDate), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.dayNumber(inkDate), useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.dayCell(inkDate))
            .assertContentDescriptionContains("15 ธันวาคม", substring = true)
    }

    @Test
    fun modernDayCell_hideWithInk_updatesImmediatelyOnStrokeCountTransitionAndKeepsBadges() {
        val date = LocalDate.of(2026, 12, 15)
        var strokeCount by mutableStateOf(0)

        rule.setContent {
            CalendarTheme(themeStyle = CalendarThemeStyle.DEFAULT, lockFontScale = false) {
                CompositionLocalProvider(
                    LocalDayNumberDisplaySettings provides DayNumberDisplaySettings(
                        mode = DayNumberDisplayMode.HIDE_WITH_INK,
                    ),
                ) {
                    Box(Modifier.requiredSize(160.dp, 120.dp)) {
                        ModernDayCell(
                            cell = sampleDayCell(
                                date = date,
                                isToday = true,
                                strokeCount = strokeCount,
                                bottomLabelText = "วันสำคัญ",
                            ),
                            rowCount = 5,
                        )
                    }
                }
            }
        }

        rule.onNodeWithTag(MonthTags.dayNumber(date), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.dayTodayBadge(date), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.dayLabel(date), useUnmergedTree = true).assertIsDisplayed()

        rule.runOnIdle { strokeCount = 1 }
        rule.onNodeWithTag(MonthTags.dayNumber(date), useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag(MonthTags.dayTodayBadge(date), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(MonthTags.dayLabel(date), useUnmergedTree = true).assertIsDisplayed()

        rule.runOnIdle { strokeCount = 0 }
        rule.onNodeWithTag(MonthTags.dayNumber(date), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun committedStrokeBitmapCache_separatesEntriesByHaloColor() = runBlocking {
        val month = YearMonth.of(2026, 12)
        val cellDate = LocalDate.of(2026, 12, 15)
        val cells = List(35) { idx ->
            if (idx == 0) sampleDayCell(date = cellDate, strokeCount = 20) else MonthCellUiModel.Empty(idx)
        }
        val layout = MonthGridLayout(
            widthPx = 700f,
            heightPx = 500f,
            rowCount = 5,
            cells = cells,
            density = 1f,
            metrics = CalendarMetrics.Regular,
            cellGapPx = 4f,
        )
        val strokes = List(20) { i ->
            InkStroke(
                id = "s$i",
                date = cellDate.toString(),
                tool = InkTool.FINGER.code,
                color = 0xFF1C4E9E.toInt(),
                widthU = 16,
                createdAt = 1000L + i,
                deviceId = "test-dev",
                points = listOf(StrokePoint(100, 100, 0, 0), StrokePoint(500, 500, 0, 10)),
            )
        }
        val cache = CommittedStrokeBitmapCache(renderDispatcher = Dispatchers.Unconfined)
        val haloColor = 0xFFFFFFFF.toInt()

        assertTrue(cache.prepare(month, layout, 700, 500, strokes, haloColorArgb = null))
        val plainResolved = cache.resolve(month, layout, 700, 500, strokes, haloColorArgb = null)
        val haloMissBeforePrepare = cache.resolve(month, layout, 700, 500, strokes, haloColorArgb = haloColor)
        assertNull(haloMissBeforePrepare.baseBitmap)

        assertTrue(cache.prepare(month, layout, 700, 500, strokes, haloColorArgb = haloColor))
        val haloResolved = cache.resolve(month, layout, 700, 500, strokes, haloColorArgb = haloColor)
        val plainStillCached = cache.resolve(month, layout, 700, 500, strokes, haloColorArgb = null)
        assertNotSame(plainResolved.baseBitmap, haloResolved.baseBitmap)
        assertSame(plainResolved.baseBitmap, plainStillCached.baseBitmap)
    }

    @Test
    fun modernDayCell_topLeftSmall_todayNumberDoesNotOverlapTodayBadge() {
        val today = LocalDate.of(2026, 12, 15)

        rule.setContent {
            CalendarTheme(themeStyle = CalendarThemeStyle.DEFAULT, lockFontScale = false) {
                CompositionLocalProvider(
                    LocalDayNumberDisplaySettings provides DayNumberDisplaySettings(
                        mode = DayNumberDisplayMode.TOP_LEFT_SMALL,
                    ),
                ) {
                    Box(Modifier.requiredSize(160.dp, 120.dp)) {
                        ModernDayCell(
                            cell = sampleDayCell(
                                date = today,
                                isToday = true,
                                strokeCount = 0,
                                bottomLabelText = "วันสำคัญทดสอบ",
                            ),
                            rowCount = 5,
                        )
                    }
                }
            }
        }

        val badgeBounds = rule.onNodeWithTag(MonthTags.dayTodayBadge(today), useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val numberBounds = rule.onNodeWithTag(MonthTags.dayNumber(today), useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected top-left small number (${numberBounds.left}) to sit to the right of today badge (${badgeBounds.right})",
            numberBounds.left >= badgeBounds.right,
        )
    }

    @Test
    fun settingsMainList_showsDayNumberDisplayRow() {
        val store = InMemoryAppSettingsStore.completedWithPin()
        val pinGate = com.thaicalendar.desk.settings.PinGate(
            store = store,
            hasher = com.thaicalendar.desk.settings.Pbkdf2PinHasher(),
            clock = object : com.thaicalendar.desk.time.AppClock {
                override fun today(): LocalDate = LocalDate.of(2026, 12, 15)
                override fun epochMillis(): Long = 1_700_000_000_000L
                override fun elapsedRealtimeMillis(): Long = 1_000L
                override fun millisUntilNextMidnight(): Long = 3_600_000L
            },
        )
        var navigatedTo: SettingsSubScreen? = null
        rule.setContent {
            SettingsFlow(
                subScreen = SettingsSubScreen.MAIN,
                showChineseCalendar = true,
                kioskStatus = FakeKioskController().currentStatus(),
                isDefaultLauncher = true,
                resumeGeneration = 0,
                pinGate = pinGate,
                kioskController = FakeKioskController(),
                inkRepository = NoOpInkRepository,
                backupService = com.thaicalendar.desk.backup.BackupService(
                    inkRepository = NoOpInkRepository,
                    storage = object : com.thaicalendar.desk.backup.BackupDocumentStorage {
                        override val cacheDir: File
                            get() = ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir
                        override fun openOutputStream(uri: android.net.Uri): java.io.OutputStream? = null
                        override fun openInputStream(uri: android.net.Uri): java.io.InputStream? = null
                        override fun deleteDocument(uri: android.net.Uri): Boolean = false
                        override fun queryDisplayName(uri: android.net.Uri): String? = null
                    },
                    clock = object : com.thaicalendar.desk.time.AppClock {
                        override fun today(): LocalDate = LocalDate.of(2026, 12, 15)
                        override fun epochMillis(): Long = 1_700_000_000_000L
                        override fun elapsedRealtimeMillis(): Long = 1_000L
                        override fun millisUntilNextMidnight(): Long = 3_600_000L
                    },
                ),
                onNavigateSubScreen = { navigatedTo = it },
                onExitToMonth = {},
                onToggleShowChineseCalendar = {},
                onRefreshHolidays = { HolidayRefreshResult.Offline("test") },
                dayNumberDisplaySettings = DayNumberDisplaySettings(
                    mode = DayNumberDisplayMode.AUTO_FADE_WITH_INK,
                    inkHaloEnabled = true,
                ),
            )
        }

        rule.onNodeWithText("จางอัตโนมัติ · ขอบขาวเส้นหมึก").assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_DAY_NUMBER_DISPLAY)
            .performScrollTo()
            .performClick()
        assertEquals(SettingsSubScreen.DAY_NUMBER_DISPLAY, navigatedTo)
    }
}
