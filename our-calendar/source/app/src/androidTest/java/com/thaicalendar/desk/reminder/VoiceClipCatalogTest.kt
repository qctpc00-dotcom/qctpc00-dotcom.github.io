package com.thaicalendar.desk.reminder

import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream

/**
 * 15b-INT-001: ทุกคีย์ใน [VoiceClipKeys.ALL] แปลงเป็น `R.raw` ได้จริงและไฟล์เป็น WAV PCM mono 24 kHz ที่ไม่ว่าง
 * (ส่วนนี้ JVM เห็นไม่ได้เพราะต้องใช้ `R`) — กันคีย์กับไฟล์หลุดจากกันหลังสร้างคลิปใหม่
 */
@RunWith(AndroidJUnit4::class)
class VoiceClipCatalogTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resources: Resources = context.resources

    @Test
    fun everyKey_mapsToExistingNonEmptyWav() {
        assertEquals(159, VoiceClipKeys.ALL.size)
        val resIds = mutableSetOf<Int>()
        for (key in VoiceClipKeys.ALL) {
            val resId = VoiceClipCatalog.resId(key)
            assertNotNull("ไม่มี R.raw สำหรับคีย์ $key — รัน make_voice_clips.py ใหม่", resId)
            resIds += resId!!
            val bytes = resources.openRawResource(resId).use { it.readBytes() }
            assertTrue("ไฟล์ว่าง: $key", bytes.size > 44)
            val header = String(bytes, 0, 4, Charsets.US_ASCII)
            assertEquals("ไม่ใช่ไฟล์ RIFF: $key", "RIFF", header)
            val wave = String(bytes, 8, 4, Charsets.US_ASCII)
            assertEquals("ไม่ใช่ไฟล์ WAVE: $key", "WAVE", wave)
            val format = readFormat(bytes)
            assertEquals("channels: $key", 1, format.channels)
            assertEquals("bits: $key", 16, format.bitsPerSample)
            assertEquals("rate: $key", 24_000, format.sampleRate)
            // ความยาวเสียงต้องสมเหตุสมผลกับประโยค (0.3–8 วิ; คำเชื่อมสั้นๆ อย่าง "และ" ~0.49 วิ) — กันไฟล์ว่าง/ไฟล์ผิด/คลิปยาวผิดปกติ
            val seconds = (bytes.size - 44) / (format.sampleRate * format.channels * (format.bitsPerSample / 8).toDouble())
            assertTrue("ความยาวผิดปกติ: $key = $seconds วิ", seconds in 0.3..8.0)
        }
        // หนึ่งคีย์ = หนึ่งไฟล์ ไม่มีสองคีย์ชี้ไฟล์เดียวกัน
        assertEquals(VoiceClipKeys.ALL.size, resIds.size)
    }

    @Test
    fun unknownKey_returnsNull() {
        assertNull(VoiceClipCatalog.resId("no_such_clip"))
        assertNull(VoiceClipCatalog.resId(""))
    }

    @Test
    fun resIds_returnsAllInOrder_orNullWhenAnyMissing() {
        val keys = listOf(
            VoiceClipKeys.LEAD_EVE_HOLIDAY,
            VoiceClipKeys.SUBSTITUTE,
            VoiceClipKeys.HOLIDAY_FATHERS_DAY,
        )
        val ids = VoiceClipCatalog.resIds(keys)
        assertNotNull(ids)
        assertEquals(keys.size, ids!!.size)
        assertEquals(keys.map { VoiceClipCatalog.resId(it) }, ids)

        assertNull(VoiceClipCatalog.resIds(keys + "no_such_clip"))
        assertEquals(emptyList<Int>(), VoiceClipCatalog.resIds(emptyList()))
    }

    private class WavFormat(val channels: Int, val bitsPerSample: Int, val sampleRate: Int)

    /** อ่าน `fmt ` chunk ของ WAV (ไม่พึ่ง android.media ที่ต้องเตรียมเครื่องเล่น) */
    private fun readFormat(bytes: ByteArray): WavFormat {
        DataInputStream(bytes.inputStream()).use { input ->
            input.skipBytes(12)
            while (input.available() > 8) {
                val idBytes = ByteArray(4).also { input.readFully(it) }
                val id = String(idBytes, Charsets.US_ASCII)
                val size = Integer.reverseBytes(input.readInt())
                if (id == "fmt ") {
                    val audioFormat = java.lang.Short.reverseBytes(input.readShort()).toInt()
                    val channels = java.lang.Short.reverseBytes(input.readShort()).toInt()
                    val sampleRate = Integer.reverseBytes(input.readInt())
                    input.skipBytes(6) // byteRate (4) + blockAlign (2)
                    val bitsPerSample = java.lang.Short.reverseBytes(input.readShort()).toInt()
                    // 1 = PCM
                    assertEquals("audioFormat: ต้องเป็น PCM", 1, audioFormat)
                    return WavFormat(
                        channels = channels,
                        bitsPerSample = bitsPerSample,
                        sampleRate = sampleRate,
                    )
                }
                input.skipBytes(size + (size and 1))
            }
        }
        throw AssertionError("ไม่พบ fmt chunk")
    }
}
