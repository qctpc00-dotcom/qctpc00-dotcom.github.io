package com.thaicalendar.desk.ui.theme

import com.thaicalendar.desk.settings.InMemoryAppSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayNumberDisplaySettingsTest {

    @Test
    fun defaultSettings_areNormalWithoutHalo() {
        val defaults = DayNumberDisplaySettings.DEFAULT
        assertEquals(DayNumberDisplayMode.NORMAL, defaults.mode)
        assertFalse(defaults.inkHaloEnabled)
        assertEquals("ปกติ", defaults.mainRowSummary())
    }

    @Test
    fun mainRowSummary_includesHaloSuffixWhenEnabled() {
        val settings = DayNumberDisplaySettings(
            mode = DayNumberDisplayMode.AUTO_FADE_WITH_INK,
            inkHaloEnabled = true,
        )
        assertEquals("จางอัตโนมัติ · ขอบขาวเส้นหมึก", settings.mainRowSummary())
    }

    @Test
    fun fromStorageKey_roundTripsAllModesAndFallsBackToNormal() {
        for (mode in DayNumberDisplayMode.entries) {
            assertEquals(mode, DayNumberDisplayMode.fromStorageKey(mode.storageKey))
        }
        assertEquals(DayNumberDisplayMode.NORMAL, DayNumberDisplayMode.fromStorageKey(null))
        assertEquals(DayNumberDisplayMode.NORMAL, DayNumberDisplayMode.fromStorageKey(""))
        assertEquals(DayNumberDisplayMode.NORMAL, DayNumberDisplayMode.fromStorageKey("unknown_mode"))
    }

    @Test
    fun resolveDayNumberRenderSpec_allModesWithoutInk() {
        assertEquals(
            DayNumberRenderSpec(alpha = 1.0f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.NORMAL, hasInk = false),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.45f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.FADED, hasInk = false),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.25f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.FAINT, hasInk = false),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.90f, isHidden = false, isTopLeftSmall = true),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.TOP_LEFT_SMALL, hasInk = false),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 1.0f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.AUTO_FADE_WITH_INK, hasInk = false),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 1.0f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.HIDE_WITH_INK, hasInk = false),
        )
    }

    @Test
    fun resolveDayNumberRenderSpec_allModesWithInk() {
        assertEquals(
            DayNumberRenderSpec(alpha = 1.0f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.NORMAL, hasInk = true),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.45f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.FADED, hasInk = true),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.25f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.FAINT, hasInk = true),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.90f, isHidden = false, isTopLeftSmall = true),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.TOP_LEFT_SMALL, hasInk = true),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 0.35f, isHidden = false, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.AUTO_FADE_WITH_INK, hasInk = true),
        )
        assertEquals(
            DayNumberRenderSpec(alpha = 1.0f, isHidden = true, isTopLeftSmall = false),
            resolveDayNumberRenderSpec(DayNumberDisplayMode.HIDE_WITH_INK, hasInk = true),
        )
    }

    @Test
    fun inMemoryStore_savesAndLoadsDayNumberDisplaySettings() {
        val store = InMemoryAppSettingsStore()
        assertEquals(DayNumberDisplaySettings.DEFAULT, store.loadDayNumberDisplaySettings())

        val updated = DayNumberDisplaySettings(
            mode = DayNumberDisplayMode.HIDE_WITH_INK,
            inkHaloEnabled = true,
        )
        store.saveDayNumberDisplaySettings(updated)

        val loaded = store.loadDayNumberDisplaySettings()
        assertEquals(DayNumberDisplayMode.HIDE_WITH_INK, loaded.mode)
        assertTrue(loaded.inkHaloEnabled)
    }
}
