package com.thaicalendar.desk.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.app.AppRoot
import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.month.MonthScreenContent
import com.thaicalendar.desk.month.MonthTags
import com.thaicalendar.desk.settings.EditionTestSupport.enterDigits
import com.thaicalendar.desk.settings.EditionTestSupport.openPinPadByHoldingMonthTitle
import com.thaicalendar.desk.settings.EditionTestSupport.waitForTag
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * รุ่น `public`: ไม่มีแถว "ธีม", เครื่องที่เคยบันทึกธีมที่รุ่นนี้ไม่มีเปิดเป็นธีมใหม่, หน้าใบอนุญาตไม่มีฟอนต์ serif
 */
@RunWith(AndroidJUnit4::class)
class PublicEditionTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun settings_hasNoThemeRow() {
        val clock = EditionTestClock()
        val store = InMemoryAppSettingsStore.completedWithPin(pin = "1234", hasher = EditionTestSupport.fastHasher)
        val gate = PinGate(store, clock, EditionTestSupport.fastHasher)
        val vm = EditionTestSupport.createViewModel(clock, store)
        rule.setContent {
            AppRoot(
                monthViewModel = vm,
                settingsStore = store,
                pinGate = gate,
                kioskController = FakeKioskController(defaultLauncher = true),
                clock = clock,
                resumeGeneration = 0,
                onRefreshHolidays = { vm.refreshHolidaysNow() },
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
            )
        }
        rule.openPinPadByHoldingMonthTitle(clock)
        rule.enterDigits("1234")
        rule.waitForTag(SettingsTags.SETTINGS_ROOT)
        rule.onNodeWithTag(SettingsTags.SETTINGS_ROW_CHINESE).assertIsDisplayed()
        rule.onAllNodesWithTag(SettingsTags.SETTINGS_ROW_THEME).assertCountEquals(0)
        rule.onAllNodesWithText("ธีม").assertCountEquals(0)
        vm.close()
    }

    @Test
    fun storedRetiredThemePreference_opensModernMonthWithoutCrash_andKeepsRawValue() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences(SharedPreferencesAppSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().putString("theme_style", RETIRED_KEY).commit()
        try {
            val store = SharedPreferencesAppSettingsStore(context)
            val loaded = store.loadThemeStyle()
            assertEquals(CalendarThemeStyle.MODERN, loaded)
            // ไม่ลบค่าเก่าเอง
            assertEquals(RETIRED_KEY, prefs.getString("theme_style", null))

            val state = MonthPresenter.buildMonthState(
                displayedMonth = YearMonth.of(2026, 12),
                today = LocalDate.of(2026, 12, 7),
                showChineseCalendar = true,
                calendarEngine = CalendarEngine(),
                holidayProvider = object : HolidayDataProvider {
                    override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
                    override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
                    override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
                    override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
                },
            )
            // ส่งค่าดิบที่รุ่นนี้ไม่รู้จัก — ต้องเป็นธีมใหม่
            val rawRetired = CalendarThemeStyle(storageKey = RETIRED_KEY, displayThai = "ธีมที่เลิกใช้")
            rule.setContent {
                Box(Modifier.requiredSize(960.dp, 600.dp)) {
                    MonthScreenContent(
                        state = state,
                        themeStyle = rawRetired,
                        onPreviousMonth = {},
                        onNextMonth = {},
                        onReturnToday = {},
                        fullScreenHeightDp = 600.dp,
                        reducedMotionOverride = true,
                        renderPathOverride = RenderPath.CANVAS,
                    )
                }
            }
            rule.onNodeWithTag(MonthTags.MONTH_GRID).assertIsDisplayed()
            rule.onNodeWithTag(MonthTags.MONTH_TITLE).assertIsDisplayed()
            rule.onAllNodesWithTag(MonthTags.MONTH_ENGLISH).assertCountEquals(0)
            rule.onAllNodesWithTag(MonthTags.MONTH_NUMBER).assertCountEquals(0)
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test
    fun licensesScreen_hasNoSerifFont() {
        rule.setContent { LicensesSubScreen() }
        rule.waitUntil(timeoutMillis = 5_000L) {
            rule.onAllNodesWithText("SIL OPEN FONT LICENSE", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(rule.onAllNodesWithText("Kanit", substring = true).fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodesWithText("Serif", substring = true).assertCountEquals(0)
    }

    private companion object {
        /** คีย์ธีมที่ไม่มีในรุ่นนี้ (เช่นติดตั้งทับรุ่นอื่น) */
        const val RETIRED_KEY = "retired-theme"
    }
}
