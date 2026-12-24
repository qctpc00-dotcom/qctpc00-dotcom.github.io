package com.thaicalendar.desk.screens

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.month.MonthScreenContent
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.holidays.HolidayLabelFormatter
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidaySource
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * ภาพหน้าจอสำหรับตรวจเลย์เอาต์ (ไม่ใช่ golden test): บันทึก PNG ไว้ที่ app/build/screens/
 * รันด้วย ./gradlew :app:testPublicDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {

    @get:Rule
    val rule = createComposeRule()

    private val bundledCatalog = HolidayRepository.loadBundledCatalog()
    private val engine = CalendarEngine.withAdditionalThaiYearTypes(bundledCatalog.thaiLunarYearTypes).engine

    private val provider = object : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? {
            val entry = bundledCatalog.holidaysByDate[date] ?: return null
            return ResolvedHoliday(
                date = entry.date,
                name = entry.name,
                displayLabel = HolidayLabelFormatter.format(entry),
                gov = entry.gov,
                bank = entry.bank,
                substitute = entry.substitute,
                source = HolidaySource.BUNDLED,
            )
        }

        override fun yearStatus(beYear: Int): HolidayYearStatus = bundledCatalog.yearStatus(beYear)
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = bundledCatalog.thaiLunarYearTypes
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.SkippedFresh(0L)
    }

    private fun shoot(
        name: String,
        shortSideDp: Int,
        openDay: Boolean = false,
        viewMode: Boolean = false,
        events: Boolean = false,
        dark: Boolean = false,
    ) {
        com.thaicalendar.desk.month.UiPrefs.dark.value = dark
        com.thaicalendar.desk.month.TextNotes.set(
            androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            LocalDate.of(2026, 12, 21),
            "นัดหมอฟัน 10 โมง\nโอนค่าไฟ",
        )
        val state = MonthPresenter.buildMonthState(
            displayedMonth = YearMonth.of(2026, 12),
            today = LocalDate.of(2026, 12, 21),
            showChineseCalendar = true,
            calendarEngine = engine,
            holidayProvider = provider,
            openedDayDate = if (openDay) LocalDate.of(2026, 12, 21) else null,
        )
        rule.setContent {
            MonthScreenContent(
                state = state,
                onPreviousMonth = {},
                onNextMonth = {},
                onReturnToday = {},
                fullScreenHeightDp = shortSideDp.dp,
                reducedMotionOverride = true,
                renderPathOverride = RenderPath.CANVAS,
                isMultiPageCyclePaused = true,
                initialRailCollapsed = viewMode,
                initialShowEvents = events,
            )
        }
        rule.waitForIdle()
        val node = if (events) rule.onNode(isDialog()) else rule.onAllNodes(isRoot()).onLast()
        val bitmap = node.captureToImage().asAndroidBitmap()
        val dir = File(System.getProperty("user.dir"), "build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    @Config(sdk = [29], qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun phoneLandscape() = shoot("phone-landscape", 412)

    @Test
    @Config(sdk = [29], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phonePortrait() = shoot("phone-portrait", 412)

    @Test
    @Config(sdk = [29], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phonePortraitDaySheet() = shoot("phone-portrait-daysheet", 412, openDay = true)

    @Test
    @Config(sdk = [29], qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun phoneLandscapeDaySheet() = shoot("phone-landscape-daysheet", 412, openDay = true)

    @Test
    @Config(sdk = [29], qualifiers = "w960dp-h600dp-land-mdpi")
    fun tabletLandscape() = shoot("tablet-landscape", 600)

    @Test
    @Config(sdk = [29], qualifiers = "w600dp-h960dp-port-mdpi")
    fun tabletPortrait() = shoot("tablet-portrait", 600)

    @Test
    @Config(sdk = [29], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phonePortraitViewMode() = shoot("phone-portrait-viewmode", 412, viewMode = true)

    @Test
    @Config(sdk = [29], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phonePortraitEvents() = shoot("phone-portrait-events", 412, events = true)

    @Test
    @Config(sdk = [29], qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun phoneLandscapeViewMode() = shoot("phone-landscape-viewmode", 412, viewMode = true)

    @Test
    @Config(sdk = [29], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phonePortraitDark() = shoot("phone-portrait-dark", 412, dark = true)

    @Test
    @Config(sdk = [29], qualifiers = "w915dp-h412dp-land-xxhdpi")
    fun phoneLandscapeDark() = shoot("phone-landscape-dark", 412, dark = true)

    @Test
    @Config(sdk = [29], qualifiers = "w412dp-h915dp-port-xxhdpi")
    fun phonePortraitEventsDark() = shoot("phone-portrait-events-dark", 412, events = true, dark = true)
}
