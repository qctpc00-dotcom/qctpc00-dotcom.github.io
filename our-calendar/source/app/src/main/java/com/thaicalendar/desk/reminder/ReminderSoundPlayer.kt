package com.thaicalendar.desk.reminder

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.thaicalendar.desk.R

/**
 * เล่นคลิปเสียงเตือนผ่านช่องเสียงนาฬิกาปลุก (`USAGE_ALARM`) จึงดังแม้ปิดเสียงสื่อ
 * ขอ audio focus แบบชั่วคราวระหว่างเล่นและคืนเมื่อจบ/หยุด
 *
 * Story 12: คลิปเดียว (`R.raw.reminder_chime`) 2 รอบ · Story 15b: หลายคลิปต่อรอบ (เสียงพูด)
 * ตาม [SoundPlan] — สร้าง `MediaPlayer` หนึ่งตัวต่อคลิปและเล่นตาม [SoundSequencer]
 *
 * เรียกทุกเมธอดจาก main thread เท่านั้น (ตรวจด้วย check) · [onDone]/[onError] ถูกเรียกบน main thread
 * [onError] ถูกเรียกหลัง [play] คืนค่าเสมอ (ไม่เรียกซ้อนใน [play])
 * [onError] ส่งข้อความสำหรับ log — story 13 ใช้แสดง notice-bar
 */
class ReminderSoundPlayer(
    context: Context,
    private val onDone: () -> Unit = {},
    private val onError: (String) -> Unit = {},
    /** คลิปของ [play] แบบสั้น (ไม่ระบุแผน) — ค่าเริ่มต้นคือเสียงสัญญาณ */
    private val soundResId: Int = R.raw.reminder_chime,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private var sequencer: SoundSequencer? = null
    private val players = ArrayList<MediaPlayer>()
    private var focusRequest: AudioFocusRequest? = null
    private var waitRunnable: Runnable? = null

    val isPlaying: Boolean get() = sequencer?.isFinished == false

    /** เล่น [soundResId] [rounds] รอบ เว้น [gapMs] ระหว่างรอบ (เสียงสัญญาณ) */
    fun play(rounds: Int = 1, gapMs: Long = DEFAULT_GAP_MS) {
        play(SoundPlan(clips = listOf(soundResId), rounds = rounds, gapMs = gapMs))
    }

    /** เล่นตาม [plan] — ถ้ากำลังเล่นอยู่จะหยุดของเดิมก่อน */
    fun play(plan: SoundPlan) {
        checkMainThread()
        release()
        val seq = SoundSequencer(plan)
        sequencer = seq

        val sessionId = audioManager.generateAudioSessionId()
        val created = ArrayList<MediaPlayer>(plan.clips.size)
        for ((index, resId) in plan.clips.withIndex()) {
            val mp = try {
                MediaPlayer.create(appContext, resId, ALARM_ATTRIBUTES, sessionId)
            } catch (e: RuntimeException) {
                null.also { Log.w(TAG, "create failed clip=$index", e) }
            }
            if (mp == null) {
                created.forEach { it.release() }
                fail(seq, "เปิดไฟล์เสียงคลิปที่ ${index + 1} ไม่ได้")
                return
            }
            mp.setOnCompletionListener { if (seq === sequencer) perform(seq, seq.onClipComplete()) }
            mp.setOnErrorListener { _, what, extra ->
                if (seq === sequencer) fail(seq, "เล่นเสียงไม่ได้ (what=$what extra=$extra)")
                true
            }
            created += mp
        }
        players.addAll(created)
        requestFocus()
        Log.i(TAG, "play clips=${plan.clips.size} rounds=${plan.rounds} gapMs=${plan.gapMs} " +
            "segmentGapMs=${plan.segmentGapMs} usage=USAGE_ALARM(${ALARM_ATTRIBUTES.usage})")
        perform(seq, seq.start())
    }

    /** หยุดทันที ไม่เล่นรอบที่เหลือ ไม่เรียก [onDone] */
    fun stop() {
        checkMainThread()
        if (sequencer?.isFinished == false) Log.i(TAG, "stop")
        release()
    }

    private fun perform(seq: SoundSequencer, action: SoundAction) {
        if (seq !== sequencer) return
        when (action) {
            is SoundAction.Play -> {
                val mp = players.getOrNull(action.clipIndex) ?: return fail(seq, "ตัวเล่นเสียงหาย")
                try {
                    mp.seekTo(0)
                    mp.start()
                    Log.i(TAG, "round ${action.round} clip ${action.clipIndex + 1}/${players.size} start")
                } catch (e: IllegalStateException) {
                    fail(seq, "เล่นเสียงไม่ได้ (${e.javaClass.simpleName})")
                }
            }
            is SoundAction.Wait -> {
                val r = Runnable { perform(seq, seq.onWaitElapsed()) }
                waitRunnable = r
                handler.postDelayed(r, action.ms)
            }
            SoundAction.Done -> {
                Log.i(TAG, "done")
                release()
                onDone()
            }
            SoundAction.None -> Unit
        }
    }

    private fun fail(seq: SoundSequencer, message: String) {
        if (seq !== sequencer) return
        Log.e(TAG, "error: $message")
        release()
        // ส่งผ่าน handler เสมอ: ผู้เรียกที่ตั้งสถานะ "กำลังเล่น" หลัง play() คืนค่าจะไม่ทับสถานะผิดพลาด
        handler.post { onError(message) }
    }

    private fun release() {
        sequencer?.stop()
        sequencer = null
        waitRunnable?.let(handler::removeCallbacks)
        waitRunnable = null
        players.forEach { mp ->
            mp.setOnCompletionListener(null)
            mp.setOnErrorListener(null)
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: IllegalStateException) {
            }
            mp.release()
        }
        players.clear()
        focusRequest?.let(audioManager::abandonAudioFocusRequest)
        focusRequest = null
    }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "ReminderSoundPlayer must be used on the main thread" }
    }

    private fun requestFocus() {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(ALARM_ATTRIBUTES)
            .setOnAudioFocusChangeListener { }
            .build()
        // ได้ focus หรือไม่ก็เล่นต่อ — เสียงเตือนสำคัญกว่าเสียงสื่ออื่น
        val result = audioManager.requestAudioFocus(request)
        Log.i(TAG, "audio focus result=$result")
        focusRequest = request
    }

    companion object {
        /** คงค่าเดิมของ story 12 ไว้ให้ checklist เครื่องจริง (`adb logcat -s ReminderChime`) ใช้ต่อได้ */
        const val TAG = "ReminderChime"
        const val DEFAULT_GAP_MS = 2_000L

        val ALARM_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
