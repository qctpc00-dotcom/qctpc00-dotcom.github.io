package com.thaicalendar.desk.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.month.HolidayDataProvider
import com.thaicalendar.desk.month.MonthTags
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/**
 * ตัวช่วยร่วมของเทสต์การตั้งค่าเฉพาะรุ่น (`androidTest<รุ่น>`)
 */
internal class EditionTestClock(
    private var currentDate: LocalDate = LocalDate.of(2026, 11, 15),
    private var epochMs: Long = LocalDate.of(2026, 11, 15)
        .atTime(9, 0)
        .toInstant(ZoneOffset.UTC)
        .toEpochMilli(),
    private var elapsedMs: Long = 10_000L,
) : AppClock {
    override fun today(): LocalDate = currentDate
    override fun epochMillis(): Long = epochMs
    override fun elapsedRealtimeMillis(): Long = elapsedMs
    override fun millisUntilNextMidnight(): Long = 12 * 3_600_000L

    fun advanceMs(deltaMs: Long) {
        epochMs += deltaMs
        elapsedMs += deltaMs
    }
}

internal object EditionTestSupport {
    val fastHasher: PinHasher = object : PinHasher {
        override fun hash(secret: String): String = "test:$secret"
        override fun verify(secret: String, encodedHash: String): Boolean = encodedHash == "test:$secret"
        private var seq = 0
        override fun generateRecoveryCode(): String {
            seq++
            return (12345670 + seq).toString()
        }
    }

    private class StubHolidayProvider : HolidayDataProvider {
        override fun holidayOn(date: LocalDate): ResolvedHoliday? = null
        override fun yearStatus(beYear: Int): HolidayYearStatus = HolidayYearStatus.COMPLETE
        override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = emptyList()
        override fun refreshIfStale(now: Instant): HolidayRefreshResult = HolidayRefreshResult.NotModified
        override fun refreshNow(now: Instant): HolidayRefreshResult = HolidayRefreshResult.Offline("offline")
    }

    fun createViewModel(clock: AppClock, store: AppSettingsStore): MonthViewModel = MonthViewModel(
        calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(emptyList()).engine,
        holidayProvider = StubHolidayProvider(),
        clock = clock,
        inkRepository = NoOpInkRepository,
        initialShowChineseCalendar = store.loadShowChineseCalendar(),
        initialDisplayedMonth = YearMonth.of(2026, 11),
    )

    fun ComposeTestRule.enterDigits(digits: String) {
        digits.forEach { ch ->
            onNodeWithTag(SettingsTags.pinDigit(ch - '0')).performClick()
        }
        waitForIdle()
    }

    fun ComposeTestRule.waitForTag(tag: String) {
        waitUntil(timeoutMillis = 5_000L) {
            onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
    }

    fun ComposeTestRule.openPinPadByHoldingMonthTitle(clock: EditionTestClock) {
        onNodeWithTag(MonthTags.MONTH_TITLE).performTouchInput { down(center) }
        clock.advanceMs(3_100L)
        waitUntil(timeoutMillis = 3_000L) {
            runCatching {
                onNodeWithTag(SettingsTags.PIN_PAD_ROOT).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        onRoot().performTouchInput { up() }
        waitForIdle()
    }
}
