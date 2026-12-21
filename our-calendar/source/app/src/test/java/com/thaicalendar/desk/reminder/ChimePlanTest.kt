package com.thaicalendar.desk.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 12-UNIT-002 + 15b-UNIT-001: ลำดับการเล่นเสียง (ฟังก์ชันล้วน ไม่แตะ MediaPlayer)
 * — เสียงสัญญาณคลิปเดียว × 2 รอบ และเสียงพูดหลายคลิปต่อประโยค × 2 รอบ
 */
class ChimePlanTest {

    @Test
    fun twoRounds_gap2s_playsWaitsPlaysThenDone() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(CHIME), rounds = 2, gapMs = 2_000))
        assertEquals(SoundAction.Play(round = 1, clipIndex = 0), seq.start())
        assertEquals(SoundAction.Wait(2_000), seq.onClipComplete())
        assertEquals(SoundAction.Play(round = 2, clipIndex = 0), seq.onWaitElapsed())
        assertEquals(SoundAction.Done, seq.onClipComplete())
        assertTrue(seq.isFinished)
    }

    @Test
    fun oneRound_doneAfterFirstRound_noWait() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(CHIME), rounds = 1, gapMs = 2_000))
        assertEquals(SoundAction.Play(round = 1, clipIndex = 0), seq.start())
        assertEquals(SoundAction.Done, seq.onClipComplete())
    }

    @Test
    fun threeClipsInOneRound_playEachInOrder_withSegmentGap() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(1, 2, 3), rounds = 2, gapMs = 2_000, segmentGapMs = 320))
        assertEquals(SoundAction.Play(round = 1, clipIndex = 0), seq.start())
        assertEquals(SoundAction.Wait(320), seq.onClipComplete())
        assertEquals(SoundAction.Play(round = 1, clipIndex = 1), seq.onWaitElapsed())
        assertEquals(SoundAction.Wait(320), seq.onClipComplete())
        assertEquals(SoundAction.Play(round = 1, clipIndex = 2), seq.onWaitElapsed())
        // จบท่อนสุดท้ายของรอบ → เว้นระหว่างรอบ (ไม่ใช่ segment gap)
        assertEquals(SoundAction.Wait(2_000), seq.onClipComplete())
        assertEquals(SoundAction.Play(round = 2, clipIndex = 0), seq.onWaitElapsed())
        assertEquals(SoundAction.Wait(320), seq.onClipComplete())
        assertEquals(SoundAction.Play(round = 2, clipIndex = 1), seq.onWaitElapsed())
        assertEquals(SoundAction.Wait(320), seq.onClipComplete())
        assertEquals(SoundAction.Play(round = 2, clipIndex = 2), seq.onWaitElapsed())
        assertEquals(SoundAction.Done, seq.onClipComplete())
        assertTrue(seq.isFinished)
    }

    @Test
    fun zeroSegmentGap_playsNextClipImmediately() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(1, 2), rounds = 1, gapMs = 2_000, segmentGapMs = 0))
        assertEquals(SoundAction.Play(round = 1, clipIndex = 0), seq.start())
        assertEquals(SoundAction.Play(round = 1, clipIndex = 1), seq.onClipComplete())
        assertEquals(SoundAction.Done, seq.onClipComplete())
    }

    @Test
    fun stopMidRound_doesNotPlayAgain() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(CHIME), rounds = 2, gapMs = 2_000))
        seq.start()
        seq.stop()
        assertEquals(SoundAction.None, seq.onClipComplete())
        assertEquals(SoundAction.None, seq.onWaitElapsed())
        assertTrue(seq.isFinished)
    }

    @Test
    fun stopDuringGap_doesNotPlaySecondRound() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(CHIME), rounds = 2, gapMs = 2_000))
        seq.start()
        seq.onClipComplete()
        seq.stop()
        assertEquals(SoundAction.None, seq.onWaitElapsed())
    }

    @Test
    fun stopDuringSegmentGap_doesNotPlayNextClip() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(1, 2), rounds = 1, gapMs = 2_000, segmentGapMs = 320))
        seq.start()
        seq.onClipComplete() // Wait(320) ระหว่างท่อน
        seq.stop()
        assertEquals(SoundAction.None, seq.onWaitElapsed())
    }

    @Test
    fun staleEvents_areIgnored() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(CHIME), rounds = 2, gapMs = 2_000))
        assertEquals(SoundAction.None, seq.onClipComplete()) // ยังไม่ start
        seq.start()
        assertEquals(SoundAction.None, seq.onWaitElapsed()) // ไม่ได้อยู่ในช่วงเว้น
        assertEquals(SoundAction.None, seq.start()) // start ซ้ำไม่เริ่มใหม่
        assertEquals(SoundAction.Wait(2_000), seq.onClipComplete())
    }

    @Test
    fun plan_rejectsInvalidValues() {
        assertThrows { SoundPlan(clips = emptyList()) }
        assertThrows { SoundPlan(clips = listOf(CHIME), rounds = 0) }
        assertThrows { SoundPlan(clips = listOf(CHIME), rounds = 1, gapMs = -1) }
        assertThrows { SoundPlan(clips = listOf(CHIME), rounds = 1, segmentGapMs = -1) }
    }

    // ---- 15b-UNIT-002: ตัวเลือกเสียง → แผนการเล่น ----

    @Test
    fun planner_voiceMode_usesAllClipsThenRepeatsRounds() {
        val plan = ReminderSoundPlanner.plan(ReminderSoundMode.VOICE, voiceResIds = listOf(11, 12, 13), chimeResId = 9)
        assertEquals(listOf(11, 12, 13), plan.clips)
        // ตัวเลขจริงของ story 13/15b: 2 รอบ ห่าง 2 วิ, ระหว่างท่อนห่าง 320 ms — ต้องไม่ปนเสียงสัญญาณ
        assertEquals(2, plan.rounds)
        assertEquals(2_000L, plan.gapMs)
        assertEquals(320L, plan.segmentGapMs)
        assertFalse("โหมดเสียงพูดต้องไม่มีเสียงสัญญาณปน", 9 in plan.clips)
    }

    @Test
    fun planner_voiceModeWithoutClips_fallsBackToChime() {
        listOf<List<Int>?>(null, emptyList()).forEach { ids ->
            val plan = ReminderSoundPlanner.plan(ReminderSoundMode.VOICE, voiceResIds = ids, chimeResId = 9)
            assertEquals("ids=$ids", listOf(9), plan.clips)
            assertEquals(0L, plan.segmentGapMs)
        }
    }

    @Test
    fun planner_chimeMode_ignoresVoiceClips() {
        val plan = ReminderSoundPlanner.plan(ReminderSoundMode.CHIME, voiceResIds = listOf(11, 12), chimeResId = 9)
        assertEquals(listOf(9), plan.clips)
        assertEquals(2, plan.rounds)
        assertEquals(2_000L, plan.gapMs)
        assertEquals(0L, plan.segmentGapMs)
    }

    @Test
    fun planner_singleRoundForTryListen() {
        val plan = ReminderSoundPlanner.plan(
            ReminderSoundMode.VOICE,
            voiceResIds = listOf(11),
            chimeResId = 9,
            rounds = 1,
        )
        assertEquals(1, plan.rounds)
        assertEquals(listOf(11), plan.clips)
    }

    @Test
    fun notFinished_untilDone() {
        val seq = SoundSequencer(SoundPlan(clips = listOf(1, 2), rounds = 1, segmentGapMs = 320))
        seq.start()
        assertFalse(seq.isFinished)
        seq.onClipComplete()
        assertFalse(seq.isFinished)
        seq.onWaitElapsed()
        seq.onClipComplete()
        assertTrue(seq.isFinished)
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("expected IllegalArgumentException")
    }

    private companion object {
        const val CHIME = 7
    }
}
