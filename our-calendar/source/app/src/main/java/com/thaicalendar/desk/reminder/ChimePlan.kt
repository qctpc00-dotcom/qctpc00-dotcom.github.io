package com.thaicalendar.desk.reminder

/**
 * แผนเสียงของการเตือนหนึ่งครั้ง: คลิปที่เล่นตามลำดับ × จำนวนรอบ
 *
 * Story 12 มีคลิปเดียว (เสียงสัญญาณ) · Story 15b เพิ่มโหมดเสียงพูดที่ต่อหลายคลิปเป็นประโยค
 * (วลีนำ + "และวันหยุด" + "ชดเชย" + ชื่อวันหยุด) จึงเว้นสองระดับ: ระหว่างท่อนในรอบเดียว ([segmentGapMs])
 * และระหว่างรอบ ([gapMs])
 *
 * @property clips resource ของคลิปตามลำดับที่ต้องเล่นในรอบหนึ่ง (ต้องมีอย่างน้อย 1)
 * @property rounds จำนวนรอบที่เล่นทั้งชุด
 * @property gapMs ช่วงเว้นระหว่างรอบ
 * @property segmentGapMs ช่วงเว้นระหว่างคลิปในรอบเดียวกัน (0 = ต่อเนื่องทันที)
 */
data class SoundPlan(
    val clips: List<Int>,
    val rounds: Int = 1,
    val gapMs: Long = 2_000L,
    val segmentGapMs: Long = 0L,
) {
    init {
        require(clips.isNotEmpty()) { "clips must not be empty" }
        require(rounds >= 1) { "rounds must be >= 1, got $rounds" }
        require(gapMs >= 0) { "gapMs must be >= 0, got $gapMs" }
        require(segmentGapMs >= 0) { "segmentGapMs must be >= 0, got $segmentGapMs" }
    }
}

/** สิ่งที่ตัวเล่นต้องทำต่อ */
sealed interface SoundAction {
    /** เล่นคลิปที่ [clipIndex] ของรอบที่ [round] (นับจาก 0 ทั้งคู่; รอบนับจาก 1) */
    data class Play(val round: Int, val clipIndex: Int) : SoundAction

    /** รอ [ms] แล้วเรียก [SoundSequencer.onWaitElapsed] */
    data class Wait(val ms: Long) : SoundAction

    data object Done : SoundAction

    /** เหตุการณ์ค้าง/หลังหยุด — ไม่ต้องทำอะไร */
    data object None : SoundAction
}

/**
 * ลำดับ "เล่นคลิป → เว้นท่อน → … → เว้นรอบ → เล่นรอบถัดไป" แบบฟังก์ชันล้วน (ทดสอบบน JVM ได้)
 * [ReminderSoundPlayer] ป้อนเหตุการณ์ (เล่นจบคลิป / ช่วงเว้นครบ) แล้วทำตาม [SoundAction] ที่คืนมา
 * หลัง [stop] ทุกเหตุการณ์คืน [SoundAction.None] จึงไม่มีเสียงเล่นต่อ
 */
class SoundSequencer(private val plan: SoundPlan) {
    private enum class State { IDLE, PLAYING, SEGMENT_GAP, ROUND_GAP, FINISHED }

    private var state = State.IDLE
    private var round = 0
    private var clipIndex = 0

    val isFinished: Boolean get() = state == State.FINISHED

    fun start(): SoundAction {
        if (state != State.IDLE) return SoundAction.None
        round = 1
        clipIndex = 0
        state = State.PLAYING
        return SoundAction.Play(round = round, clipIndex = clipIndex)
    }

    fun onClipComplete(): SoundAction {
        if (state != State.PLAYING) return SoundAction.None
        if (clipIndex + 1 < plan.clips.size) {
            clipIndex++
            if (plan.segmentGapMs == 0L) return SoundAction.Play(round = round, clipIndex = clipIndex)
            state = State.SEGMENT_GAP
            return SoundAction.Wait(plan.segmentGapMs)
        }
        return if (round >= plan.rounds) {
            state = State.FINISHED
            SoundAction.Done
        } else {
            state = State.ROUND_GAP
            SoundAction.Wait(plan.gapMs)
        }
    }

    /** จบช่วงเว้น: ต่อท่อนถัดไป หรือเริ่มรอบถัดไป */
    fun onWaitElapsed(): SoundAction = when (state) {
        State.SEGMENT_GAP -> {
            state = State.PLAYING
            SoundAction.Play(round = round, clipIndex = clipIndex)
        }
        State.ROUND_GAP -> {
            round++
            clipIndex = 0
            state = State.PLAYING
            SoundAction.Play(round = round, clipIndex = clipIndex)
        }
        else -> SoundAction.None
    }

    fun stop() {
        state = State.FINISHED
    }
}

/**
 * แปลง "โหมดเสียงที่ผู้ใช้เลือก + คีย์คลิปของ slot" เป็น [SoundPlan] (ฟังก์ชันล้วน ไม่แตะ `R`)
 *
 * - โหมดเสียงพูดและแปลงคีย์ได้ครบ → เสียงพูดตามลำดับท่อน แล้วเล่นซ้ำทั้งชุดตามรอบ
 * - โหมดเสียงสัญญาณ หรือคลิปหาย/คีย์ไม่รู้จัก → เสียงสัญญาณทั้งการเตือน (Story 13)
 */
object ReminderSoundPlanner {

    /** จำนวนรอบของการเตือน (story 13: 2 รอบ) */
    const val ROUNDS = 2

    /** ช่วงเว้นระหว่างรอบ (story 13) */
    const val GAP_MS = 2_000L

    /** ช่วงเว้นระหว่างท่อนของประโยคเสียงพูด — สั้นพอให้ฟังเป็นประโยคเดียวแต่ไม่ติดกัน */
    const val SEGMENT_GAP_MS = 320L

    /**
     * @param voiceResIds resource ของคลิปเสียงพูดตามลำดับ หรือ `null` = แปลงคีย์ไม่ครบ
     * @param chimeResId resource ของเสียงสัญญาณ (ทางสำรอง)
     */
    fun plan(
        mode: ReminderSoundMode,
        voiceResIds: List<Int>?,
        chimeResId: Int,
        rounds: Int = ROUNDS,
    ): SoundPlan = if (mode == ReminderSoundMode.VOICE && !voiceResIds.isNullOrEmpty()) {
        SoundPlan(clips = voiceResIds, rounds = rounds, gapMs = GAP_MS, segmentGapMs = SEGMENT_GAP_MS)
    } else {
        SoundPlan(clips = listOf(chimeResId), rounds = rounds, gapMs = GAP_MS, segmentGapMs = 0L)
    }
}
