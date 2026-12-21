package com.thaicalendar.desk.ui.theme

import androidx.compose.ui.graphics.Color
import com.thaicalendar.ink.StickerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class StickerPaletteTest {

    @Test
    fun allEightPaletteOptionsMeetWcagContrastRatio7To1() {
        assertEquals(8, StickerPalette.options.size)
        for (option in StickerPalette.options) {
            val ratio = wcagContrastRatio(option.colors.foreground, option.colors.background)
            assertTrue(
                "Palette '${option.key}' contrast ratio $ratio must be >= 7.0",
                ratio >= 7.0,
            )
        }
    }

    @Test
    fun all117StickerTypesHavePaletteMappingAndIconKeysAreUnique() {
        assertEquals(117, StickerType.entries.size)
        for (type in StickerType.entries) {
            val colors = StickerVisuals.colorsFor(type)
            val ratio = wcagContrastRatio(colors.foreground, colors.background)
            assertTrue("StickerType '${type.id}' contrast ratio $ratio must be >= 7.0", ratio >= 7.0)
        }
        assertTrue(CustomStickerIconRegistry.selectableKeys.size >= 20)
        assertEquals(
            CustomStickerIconRegistry.selectableKeys.size,
            CustomStickerIconRegistry.selectableKeys.distinct().size,
        )
        assertEquals(StickerPalette.Slate, StickerVisuals.colorsForColorKey("unknown_color"))
    }

    private fun wcagContrastRatio(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(c: Color): Double {
        fun channel(v: Float): Double {
            val d = v.toDouble()
            return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    }
}
