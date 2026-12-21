package com.thaicalendar.desk.month

import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import com.thaicalendar.desk.settings.editionNoticeText
import com.thaicalendar.desk.ui.theme.CalendarColorPalette
import com.thaicalendar.desk.ui.theme.CalendarMetrics
import com.thaicalendar.desk.ui.theme.CalendarSizeClass
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.CalendarThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

/**
 * รุ่น `public`: มีแค่ธีมใหม่; เครื่องที่เคยบันทึกธีมที่รุ่นนี้ไม่มีไว้ (เช่นติดตั้งทับรุ่นอื่น) เปิดเป็นธีมใหม่โดยไม่ crash
 */
class PublicEditionThemeTest {

    @Test
    fun entries_isModernOnly() {
        assertEquals(listOf(CalendarThemeStyle.MODERN), CalendarThemeStyle.entries)
        assertEquals(listOf(ModernCalendarTheme), CalendarThemes.all)
    }

    @Test
    fun storedRetiredOrOddValues_fallBackToModern() {
        for (key in listOf(RETIRED_KEY, RETIRED_KEY.uppercase(), "xyz", "", null)) {
            assertEquals("key=$key", CalendarThemeStyle.MODERN, CalendarThemeStyle.fromStorageKey(key))
        }
        val unknown = CalendarThemeStyle(storageKey = RETIRED_KEY, displayThai = "ธีมที่เลิกใช้")
        assertSame(ModernCalendarTheme, CalendarThemes.variantFor(unknown))
        assertSame(CalendarColorPalette.Modern, CalendarColorPalette.forTheme(unknown))
        assertSame(CalendarMetrics.ModernCompact, CalendarMetrics.forSizeClass(CalendarSizeClass.COMPACT, unknown))
        // เรขาคณิตใช้ของธีมใหม่ ไม่ throw
        assertEquals(
            writingStripTopRatio(CalendarMetrics.ModernCompact, 5, true, 200f, 2f, CalendarThemeStyle.MODERN),
            writingStripTopRatio(CalendarMetrics.ModernCompact, 5, true, 200f, 2f, unknown),
            0.0001f,
        )

        // store เก็บค่าเดิมไว้ (ไม่ลบเอง) แต่อ่านออกมาเป็นธีมใหม่
        val store = InMemoryAppSettingsStore()
        store.saveThemeStyle(unknown)
        assertEquals(CalendarThemeStyle.MODERN, store.loadThemeStyle())
    }

    @Test
    fun publicNotice_hasNoSerifFont_andNoSerifFontFilesInSourceSets() {
        assertFalse(editionNoticeText("public").contains("Serif"))
        for (dir in listOf("src/main/res/font", "src/public/res/font")) {
            val serifFiles = File(dir).listFiles().orEmpty().map { it.name }.filter { it.contains("serif", ignoreCase = true) }
            assertEquals("serif fonts in $dir", emptyList<String>(), serifFiles)
        }
    }

    private companion object {
        /** คีย์ธีมที่ไม่มีในรุ่นนี้ — การ fallback ให้ผลเหมือนกันทุกคีย์ที่รุ่นไม่รู้จัก */
        const val RETIRED_KEY = "retired-theme"
    }
}
