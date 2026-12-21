package com.thaicalendar.desk.reminder

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** เตือนที่กำลังแสดงบน reminder-card */
data class ActiveReminder(
    val key: ReminderSlotKey,
    val message: String,
    val targetDate: LocalDate,
    val isWanPhra: Boolean,
    val stickerBanner: String? = null,
    val stickerItems: List<ReminderStickerItem> = emptyList(),
)

/**
 * สถานะการเตือนระดับ process ที่ [ReminderService] กับหน้าจอ (AppRoot/MainActivity) ใช้ร่วมกัน
 * - [active]: การ์ดที่ต้องแสดง (`null` = ไม่มี) ตั้งหลังรอยกปากกาแล้วเท่านั้น
 * - [drawingInProgress]: มีเส้นกำลังเขียน (หน้าเดือน/day-sheet) — service รอจนเป็น `false` ก่อนแสดงการ์ด+เล่นเสียง
 * - [soundFinishedAt]: เวลาที่เสียงจบ (`SystemClock.elapsedRealtime`) → การ์ดอยู่ต่อ [autoCloseAfterSoundMs] แล้วปิดเอง
 * - [reminderUnavailable]: notice-bar "ปฏิทินเตือนไม่ได้ เรียกคนดูแลเครื่อง"
 *
 * เรียก [show]/[markSoundFinished]/[dismiss] จาก main thread
 */
object ReminderBus {

    const val DEFAULT_AUTO_CLOSE_AFTER_SOUND_MS: Long = 5 * 60_000L

    private val _active = MutableStateFlow<ActiveReminder?>(null)
    val active: StateFlow<ActiveReminder?> = _active.asStateFlow()

    private val _drawingInProgress = MutableStateFlow(false)
    val drawingInProgress: StateFlow<Boolean> = _drawingInProgress.asStateFlow()

    private val _soundFinishedAt = MutableStateFlow<Long?>(null)
    val soundFinishedAt: StateFlow<Long?> = _soundFinishedAt.asStateFlow()

    private val _reminderUnavailable = MutableStateFlow(false)
    val reminderUnavailable: StateFlow<Boolean> = _reminderUnavailable.asStateFlow()

    /** ระยะการ์ดอยู่ต่อหลังเสียงจบ (เทสต์ปรับให้สั้นได้) */
    @Volatile
    var autoCloseAfterSoundMs: Long = DEFAULT_AUTO_CLOSE_AFTER_SOUND_MS

    /** service ตั้งไว้ระหว่างเล่นเสียง: [dismiss] เรียกเพื่อหยุดเสียงทันที */
    @Volatile
    internal var stopSoundHandler: (() -> Unit)? = null

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val autoClose = Runnable { dismiss() }

    fun show(reminder: ActiveReminder) {
        mainHandler.removeCallbacks(autoClose)
        _soundFinishedAt.value = null
        _active.value = reminder
    }

    /** เสียงจบ (หรือเล่นไม่ได้) — เริ่มนับเวลาปิดการ์ดเอง */
    fun markSoundFinished() {
        if (_active.value == null) return
        _soundFinishedAt.value = SystemClock.elapsedRealtime()
        mainHandler.removeCallbacks(autoClose)
        mainHandler.postDelayed(autoClose, autoCloseAfterSoundMs)
    }

    /** ปิดการ์ดและหยุดเสียง (แตะการ์ด, Back, ครบเวลาหลังเสียงจบ) */
    fun dismiss() {
        mainHandler.removeCallbacks(autoClose)
        val stop = stopSoundHandler
        stopSoundHandler = null
        _active.value = null
        _soundFinishedAt.value = null
        stop?.invoke()
    }

    fun setDrawingInProgress(inProgress: Boolean) {
        _drawingInProgress.value = inProgress
    }

    fun setReminderUnavailable(unavailable: Boolean) {
        _reminderUnavailable.value = unavailable
    }

    /** ล้างสถานะสำหรับเทสต์ */
    internal fun resetForTest() {
        mainHandler.removeCallbacks(autoClose)
        stopSoundHandler = null
        _active.value = null
        _soundFinishedAt.value = null
        _drawingInProgress.value = false
        _reminderUnavailable.value = false
        autoCloseAfterSoundMs = DEFAULT_AUTO_CLOSE_AFTER_SOUND_MS
    }
}
