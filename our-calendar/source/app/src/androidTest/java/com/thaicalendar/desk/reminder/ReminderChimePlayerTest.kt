package com.thaicalendar.desk.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 12-INT-001 + 15b-INT-002: ตัวเล่นเสียงจริงบน Emulator — เล่นจบเรียก onDone ครั้งเดียว,
 * ไฟล์เสียงหายเรียก onError แล้วหยุด, stop() ไม่เรียก onDone, เล่น playlist หลายคลิปจบครบ
 */
@RunWith(AndroidJUnit4::class)
class ReminderChimePlayerTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    @Test
    fun play2Rounds_callsOnDoneOnce_andStopsPlaying() {
        val done = AtomicInteger()
        val errors = AtomicInteger()
        val latch = CountDownLatch(1)
        lateinit var player: ReminderSoundPlayer
        onMain {
            player = ReminderSoundPlayer(
                context,
                onDone = { done.incrementAndGet(); latch.countDown() },
                onError = { errors.incrementAndGet(); latch.countDown() },
            )
            player.play(rounds = 2, gapMs = 0)
            assertTrue(player.isPlaying)
        }
        assertTrue("chime did not finish", latch.await(15, TimeUnit.SECONDS))
        Thread.sleep(300)
        assertEquals(1, done.get())
        assertEquals(0, errors.get())
        onMain { assertFalse(player.isPlaying) }
    }

    @Test
    fun playVoicePlaylist_threeClipsOneRound_callsOnDoneOnce() {
        val done = AtomicInteger()
        val errors = AtomicInteger()
        val latch = CountDownLatch(1)
        lateinit var player: ReminderSoundPlayer
        onMain {
            player = ReminderSoundPlayer(
                context,
                onDone = { done.incrementAndGet(); latch.countDown() },
                onError = { errors.incrementAndGet(); latch.countDown() },
            )
            // ประโยคเดียวกับ "พรุ่งนี้วันหยุด ชดเชยวันพ่อแห่งชาติ" — ไม่มีเสียงสัญญาณนำ
            val ids = VoiceClipCatalog.resIds(
                listOf(
                    VoiceClipKeys.LEAD_EVE_HOLIDAY,
                    VoiceClipKeys.SUBSTITUTE,
                    VoiceClipKeys.HOLIDAY_FATHERS_DAY,
                ),
            )!!
            player.play(SoundPlan(clips = ids, rounds = 1, gapMs = 0, segmentGapMs = 0))
        }
        assertTrue("playlist did not finish", latch.await(30, TimeUnit.SECONDS))
        Thread.sleep(300)
        assertEquals(1, done.get())
        assertEquals(0, errors.get())
        onMain { assertFalse(player.isPlaying) }
    }

    @Test
    fun missingSound_callsOnErrorAfterPlayReturns_andIsNotPlaying() {
        val errors = AtomicInteger()
        val done = AtomicInteger()
        val latch = CountDownLatch(1)
        lateinit var player: ReminderSoundPlayer
        onMain {
            player = ReminderSoundPlayer(
                context,
                onDone = { done.incrementAndGet() },
                onError = { errors.incrementAndGet(); latch.countDown() },
                soundResId = 0, // ไม่มี resource นี้
            )
            player.play()
            assertEquals("onError must not fire inside play()", 0, errors.get())
            assertFalse(player.isPlaying)
        }
        assertTrue("onError not called", latch.await(5, TimeUnit.SECONDS))
        assertEquals(1, errors.get())
        assertEquals(0, done.get())
    }

    @Test
    fun missingClipInPlaylist_callsOnError_once() {
        val errors = AtomicInteger()
        val done = AtomicInteger()
        val latch = CountDownLatch(1)
        lateinit var player: ReminderSoundPlayer
        onMain {
            player = ReminderSoundPlayer(
                context,
                onDone = { done.incrementAndGet() },
                onError = { errors.incrementAndGet(); latch.countDown() },
            )
            val ids = VoiceClipCatalog.resIds(listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA))!!
            player.play(SoundPlan(clips = ids + 0, rounds = 1, gapMs = 0))
        }
        assertTrue("onError not called", latch.await(5, TimeUnit.SECONDS))
        assertEquals(1, errors.get())
        assertEquals(0, done.get())
    }

    @Test
    fun stopMidRound_neverCallsOnDone() {
        val done = AtomicInteger()
        lateinit var player: ReminderSoundPlayer
        onMain {
            player = ReminderSoundPlayer(context, onDone = { done.incrementAndGet() })
            player.play(rounds = 2, gapMs = 0)
        }
        Thread.sleep(500)
        onMain {
            player.stop()
            assertFalse(player.isPlaying)
        }
        Thread.sleep(6_000) // นานกว่า 2 รอบ
        assertEquals(0, done.get())
    }
}
