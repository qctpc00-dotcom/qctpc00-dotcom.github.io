package com.thaicalendar.desk.reminder

import com.thaicalendar.ink.StickerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 22-UNIT-001 / Story 23: ตรวจความครบถ้วนของ `VoiceClipKeys` กับ 117 ชนิดสติ๊กเกอร์มาตรฐานและวลีนำนัดหมาย
 */
class VoiceClipKeysTest {

    @Test
    fun allKeys_contains159UniqueEntriesWithTexts() {
        assertEquals(159, VoiceClipKeys.ALL.size)
        assertEquals(159, VoiceClipKeys.ALL.distinct().size)
        VoiceClipKeys.ALL.forEach { key ->
            val text = VoiceClipKeys.TEXT_BY_KEY[key]
            assertTrue("missing text for $key", !text.isNullOrBlank())
        }
        assertEquals(
            VoiceClipKeys.ALL.sumOf { VoiceClipKeys.TEXT_BY_KEY.getValue(it).length },
            VoiceClipKeys.TOTAL_CHARS,
        )
    }

    @Test
    fun stickerById_coversAll117StandardStickerTypes() {
        assertEquals(StickerType.entries.size, VoiceClipKeys.STICKER_BY_ID.size)
        StickerType.entries.forEach { type ->
            val clipKey = VoiceClipKeys.STICKER_BY_ID[type.id]
            assertEquals("sticker_${type.id}", clipKey)
            assertTrue("$clipKey not in ALL", clipKey in VoiceClipKeys.ALL)
            assertEquals(type.labelThai, VoiceClipKeys.TEXT_BY_KEY[clipKey])
        }
    }

    @Test
    fun stickerLeadAndConjunctionKeys_exist() {
        assertEquals("พรุ่งนี้มีนัด", VoiceClipKeys.TEXT_BY_KEY[VoiceClipKeys.LEAD_EVE_STICKER])
        assertEquals("วันนี้มีนัด", VoiceClipKeys.TEXT_BY_KEY[VoiceClipKeys.LEAD_MORNING_STICKER])
        assertEquals("และมีนัด", VoiceClipKeys.TEXT_BY_KEY[VoiceClipKeys.AND_STICKER])
        assertEquals("และ", VoiceClipKeys.TEXT_BY_KEY[VoiceClipKeys.AND_CONJUNCTION])
    }
}
