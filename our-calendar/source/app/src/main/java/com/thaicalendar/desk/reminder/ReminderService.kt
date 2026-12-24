package com.thaicalendar.desk.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.desk.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate

/**
 * Foreground service (`mediaPlayback`) ของการยิงเตือนหนึ่งครั้ง:
 * 1. ขึ้น foreground + notification พร้อม full-screen intent → MainActivity (กรณีแอปไม่อยู่บนสุด/จอดับ) และปลุกจอ
 * 2. กันยิงซ้ำ (slot ≤ lastHandledSlot) / เลยเวลาเกิน 15 นาที → ข้าม · ไม่เช่นนั้นบันทึก lastHandledSlot **ก่อนเล่น**
 * 3. รอยกปากกา ([ReminderBus.drawingInProgress] = false) ไม่เกิน 60 วิ → ตั้ง [ReminderBus.show] → เล่นเสียง 2 รอบ
 * 4. เสียงจบ/เล่นไม่ได้/ผู้ใช้ปิดการ์ด → อัปเดตความพร้อม → ตั้งครั้งเตือนถัดไป → หยุดตัวเอง
 */
class ReminderService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var player: ReminderSoundPlayer? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var screenWakeLock: PowerManager.WakeLock? = null
    private var finishing = false
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val slot = ReminderIntents.slotFrom(intent)
        val isDebug = ReminderIntents.isDebug(intent)
        // ตัดสินซ้ำ/เลยเวลาและบันทึก handled ทันที (ก่อน full-screen intent เปิด MainActivity → onResume → reschedule
        // ซึ่งจะอ่าน lastHandledSlot) — prefs commit เล็กบน main รับได้
        val skipReason = when {
            slot == null -> "bad-intent"
            isDebug -> null
            else -> checkAndMarkHandled(slot)
        }
        try {
            goForeground(slot)
        } catch (e: Exception) {
            Log.e(TAG, "startForeground failed", e)
        }
        if (skipReason != null) {
            Log.i(TAG, "skip ${slot?.key?.encode()} ($skipReason)")
            val busy = (job?.isActive == true || player != null) && !finishing
            // เตือนที่กำลังทำงานอยู่ไม่ถูกตัด และ startId ของมันยังเป็นตัวที่ใช้หยุด service
            if (!busy) {
                lastStartId = startId
                finishing = false
                finishAndReschedule(soundOk = null, reason = "skip-$skipReason")
            }
            return START_NOT_STICKY
        }
        slot!!
        lastStartId = startId
        // เตือนใหม่มาระหว่างเตือนเดิม: ปิดของเดิม (ไม่ reschedule ซ้อน) แล้วเริ่มใหม่
        ReminderBus.stopSoundHandler = null
        job?.cancel()
        stopPlayer()
        finishing = false
        acquireWakeLocks()
        job = scope.launch { handle(slot, isDebug) }
        return START_NOT_STICKY
    }

    /** @return เหตุผลที่ข้าม ("duplicate"/"late") หรือ `null` = เตือนได้ (บันทึก handled แล้ว) */
    private fun checkAndMarkHandled(slot: ReminderSlot): String? {
        val store = ReminderScheduler.storeFactory(this)
        val now = ReminderScheduler.nowEpochMs()
        val today = Instant.ofEpochMilli(now).atZone(ReminderScheduler.zone()).toLocalDate()
        val handled = NextReminderCalculator.effectiveHandled(store.loadLastHandledSlot(), today)
        if (handled != null && slot.key <= handled) return "duplicate"
        // บันทึกก่อนเล่น: process ตายกลางเสียงก็ไม่ยิงซ้ำ; เลยเวลาก็ถือว่า handled (ไม่เตือนย้อนหลัง)
        store.saveLastHandledSlot(slot.key)
        val late = now - slot.fireAtEpochMs > NextReminderCalculator.LATE_GRACE_MS + LATE_DELIVERY_SLACK_MS
        return if (late) "late" else null
    }

    private suspend fun handle(slot: ReminderSlot, isDebug: Boolean) {
        if (isDebug) ReminderScheduler.clearPendingDebugFire()

        if (ReminderBus.drawingInProgress.value) {
            Log.i(TAG, "waiting for pen up")
            withTimeoutOrNull(MAX_WAIT_FOR_PEN_UP_MS) { ReminderBus.drawingInProgress.first { !it } }
        }

        ReminderBus.show(
            ActiveReminder(
                key = slot.key,
                message = slot.message,
                targetDate = slot.targetDate,
                isWanPhra = slot.isWanPhra,
                stickerBanner = slot.stickerBanner,
                stickerItems = slot.stickerItems,
            ),
        )
        ReminderBus.stopSoundHandler = {
            // ผู้ใช้แตะ/กด Back ปิดการ์ดระหว่างเสียง: หยุดทันที ถือว่าเล่นได้
            stopPlayer()
            finishAndReschedule(soundOk = true, reason = "dismissed")
        }
        // ปฏิทินของเรา: โหมด "ไม่มีเสียง" — แสดงการ์ดเตือนอย่างเดียว ไม่เล่นเสียง
        if (ReminderScheduler.storeFactory(this).loadReminderSettings().soundMode == ReminderSoundMode.SILENT) {
            Log.i(TAG, "show silent ${slot.key.encode()} \"${slot.message}\"")
            ReminderBus.stopSoundHandler = null
            ReminderBus.markSoundFinished()
            finishAndReschedule(soundOk = null, reason = "silent")
            return
        }
        val p = ReminderSoundPlayer(
            context = this,
            onDone = {
                ReminderBus.stopSoundHandler = null
                ReminderBus.markSoundFinished()
                finishAndReschedule(soundOk = true, reason = "after-fire")
            },
            onError = { message ->
                Log.e(TAG, "sound error: $message")
                ReminderBus.stopSoundHandler = null
                ReminderBus.markSoundFinished()
                finishAndReschedule(soundOk = false, reason = "after-fire-error")
            },
        )
        player = p
        // Story 15b: อ่านโหมดเสียงตอนยิงจริง — เปลี่ยนโหมดหลังตั้ง alarm แล้วมีผลครั้งถัดไปทันที
        val mode = ReminderScheduler.storeFactory(this).loadReminderSettings().soundMode
        val plan = ReminderSoundPlanner.plan(
            mode = mode,
            voiceResIds = VoiceClipCatalog.resIds(slot.voiceClips),
            chimeResId = R.raw.reminder_chime,
        )
        soundPlanObserver?.invoke(plan)
        Log.i(TAG, "show + play ${slot.key.encode()} mode=$mode clips=${plan.clips.size} \"${slot.message}\"")
        p.play(plan)
    }

    /** @param soundOk `true` เล่นได้, `false` เล่นไม่ได้, `null` ไม่ได้เล่น (ไม่แตะความพร้อมด้านเสียง) */
    private fun finishAndReschedule(soundOk: Boolean?, reason: String) {
        if (finishing) return
        finishing = true
        val ctx = applicationContext
        val startId = lastStartId
        ReminderScheduler.runInBackground(
            onFinished = {
                scope.launch {
                    // เตือนใหม่เริ่มระหว่างนี้ (startId ใหม่กว่า) → ไม่หยุด service ของมัน
                    if (startId == lastStartId) {
                        releaseWakeLocks()
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
            },
        ) {
            if (soundOk != null) {
                ReminderScheduler.updateHealth(ReminderScheduler.storeFactory(ctx)) { it.copy(soundFailed = !soundOk) }
            }
            ReminderScheduler.rescheduleAll(ctx, reason)
        }
    }

    private fun goForeground(slot: ReminderSlot?) {
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "การเตือนวันพระและวันหยุด", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
        val contentIntent = ReminderIntents.showActivityIntent(this)
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(slot?.message ?: "ปฏิทินเตือน")
            .setContentText(slot?.let { fullThaiDate(it.targetDate) })
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(contentIntent)
            .setFullScreenIntent(contentIntent, true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWakeLocks() {
        val pm = getSystemService(PowerManager::class.java)
        if (cpuWakeLock?.isHeld != true) {
            cpuWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ThaiCalendar:reminder").apply {
                setReferenceCounted(false)
                acquire(CPU_WAKE_LOCK_TIMEOUT_MS)
            }
        }
        // จอดับ → เปิดจอให้เห็นการ์ด (ACQUIRE_CAUSES_WAKEUP ใช้ได้ทั้ง Fire OS/HarmonyOS; หน้าจอเองคงจอไว้ระหว่างการ์ดแสดง)
        if (!pm.isInteractive) {
            screenWakeLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "ThaiCalendar:reminder-screen",
            ).apply {
                setReferenceCounted(false)
                acquire(SCREEN_WAKE_LOCK_TIMEOUT_MS)
            }
        }
    }

    private fun releaseWakeLocks() {
        cpuWakeLock?.takeIf { it.isHeld }?.release()
        cpuWakeLock = null
        screenWakeLock?.takeIf { it.isHeld }?.release()
        screenWakeLock = null
    }

    private fun stopPlayer() {
        player?.stop()
        player = null
    }

    override fun onDestroy() {
        if (ReminderBus.stopSoundHandler != null) ReminderBus.stopSoundHandler = null
        // ถูกทำลายก่อนเสียงจบ (stop() ไม่เรียก onDone) → เริ่มนับปิดการ์ดเอง ไม่ให้การ์ด/คงจอค้างตลอดไป
        if (ReminderBus.active.value != null && ReminderBus.soundFinishedAt.value == null) {
            ReminderBus.markSoundFinished()
        }
        stopPlayer()
        releaseWakeLocks()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val TAG = "ReminderService"
        const val CHANNEL_ID = "reminder_alarm"
        private const val NOTIFICATION_ID = 1303
        const val MAX_WAIT_FOR_PEN_UP_MS = 60_000L

        /**
         * จุดสังเกตสำหรับเทสต์ (Story 15b): แผนเสียงที่ใช้จริงตอนยิง — พิสูจน์ว่าโหมดเสียงอ่านจาก store ตอนยิง
         * และการเปลี่ยนโหมดมีผลครั้งถัดไปทันที · ไม่มีผลกับแอปจริง (ค่าเริ่มต้น `null`)
         */
        @Volatile
        internal var soundPlanObserver: ((SoundPlan) -> Unit)? = null
        private const val LATE_DELIVERY_SLACK_MS = 60_000L
        private const val CPU_WAKE_LOCK_TIMEOUT_MS = 3 * 60_000L
        private const val SCREEN_WAKE_LOCK_TIMEOUT_MS = 15_000L

        /** บรรทัดรองของการ์ด: "วันพุธที่ ๑๖ ธันวาคม" (ไม่มีปี) */
        fun fullThaiDate(date: LocalDate): String =
            "วัน${ThaiText.thaiWeekdayFull(date.dayOfWeek)}ที่ ${ThaiText.toThaiDigits(date.dayOfMonth)} " +
                ThaiText.thaiMonthFull(date.month)
    }
}
