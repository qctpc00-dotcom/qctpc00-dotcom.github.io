package com.thaicalendar.desk.month

import androidx.compose.ui.unit.dp
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests สำหรับข้อความการ์ดวิธีใช้และโทเค็นขนาดตาม DESIGN.md / EXPERIENCE.md (A17)
 */
class HelpCardTest {

    @Test
    fun helpCardCopy_matchesExperienceSpecVerbatim() {
        assertEquals("วิธีใช้", HELP_CARD_TITLE)
        assertEquals("แตะที่ไหนก็ได้เพื่อปิด", HELP_CARD_FOOTER)
        assertEquals(5, HELP_CARD_LINES.size)

        val expected = listOf(
            "เขียนบนช่องวันได้เลย" to "ใช้นิ้วหรือปากกา ไม่ต้องกดปุ่มก่อน",
            "ยางลบ · ย้อนกลับ · ทำซ้ำ" to "อยู่ที่แถบขวามือ แก้ทีละขั้น",
            "แตะเลขวันที่" to "ช่องขยายใหญ่ เขียนง่ายขึ้น",
            "แตะชื่อเดือน" to "เลือกเดือนหรือปีที่อยากดู",
            "แตะค้างชื่อเดือน 3 วินาที" to "เข้าการตั้งค่า (ต้องใส่ PIN)",
        )
        assertEquals(expected, HELP_CARD_LINES.map { it.title to it.detail })
    }

    @Test
    fun calendarMetrics_helpTokensMatchDesignLayoutTable() {
        val compact = CalendarMetrics.Compact
        assertEquals(36.dp, compact.helpButtonSize)
        assertEquals(48.dp, compact.helpButtonTarget)
        assertEquals(16.dp, compact.helpButtonGap)
        assertEquals(600.dp, compact.helpCardWidth)
        assertEquals(62.dp, compact.helpCardRowHeight)
        assertEquals(24.dp, compact.helpTitleSize)
        assertEquals(20.dp, compact.helpLineSize)
        assertEquals(17.dp, compact.helpDetailSize)
        assertEquals(44.dp, compact.helpIconSize)

        val regular = CalendarMetrics.Regular
        assertEquals(40.dp, regular.helpButtonSize)
        assertEquals(56.dp, regular.helpButtonTarget)
        assertEquals(16.dp, regular.helpButtonGap)
        assertEquals(680.dp, regular.helpCardWidth)
        assertEquals(72.dp, regular.helpCardRowHeight)
        assertEquals(28.dp, regular.helpTitleSize)
        assertEquals(23.dp, regular.helpLineSize)
        assertEquals(19.dp, regular.helpDetailSize)
        assertEquals(44.dp, regular.helpIconSize)
    }

    @Test
    fun autoDismissTimeout_matchesTwoMinuteRule() {
        assertEquals(120_000L, MonthViewModel.AUTO_RETURN_TIMEOUT_MS)
    }
}
