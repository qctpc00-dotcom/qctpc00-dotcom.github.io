package com.thaicalendar.desk.reminder

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * รับการยิงเตือนจาก `AlarmManager` (ไม่ export — มีแต่ PendingIntent ของแอปเองที่ส่งมาได้)
 * แล้วเริ่ม [ReminderService] (alarm clock ได้รับยกเว้นข้อจำกัดเริ่ม foreground service จาก background)
 */
class ReminderFireReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ReminderIntents.ACTION_FIRE) return
        Log.i(ReminderScheduler.TAG, "fire received")
        val serviceIntent = Intent(context, ReminderService::class.java).putExtras(intent)
        try {
            context.startForegroundService(serviceIntent)
        } catch (e: Exception) {
            // เริ่ม service ไม่ได้ = เตือนไม่ได้ครั้งนี้ → notice-bar แล้วตั้งครั้งถัดไป
            Log.e(ReminderScheduler.TAG, "start ReminderService failed", e)
            val pending = goAsync()
            val slot = ReminderIntents.slotFrom(intent)
            val isDebug = ReminderIntents.isDebug(intent)
            ReminderScheduler.runInBackground(onFinished = { pending.finish() }) {
                val store = ReminderScheduler.storeFactory(context)
                if (slot != null && !isDebug) store.saveLastHandledSlot(slot.key)
                ReminderScheduler.updateHealth(store) { it.copy(soundFailed = true) }
                ReminderScheduler.rescheduleAll(context, "fire-start-failed")
            }
        }
    }
}

/**
 * รับเหตุการณ์ระบบเท่านั้น (export เพราะระบบเป็นผู้ส่ง): บูต, เปลี่ยนเวลา/เขตเวลา, อัปเดตแอป, ได้สิทธิ์ exact alarm
 * → ตั้งเวลาเตือนใหม่บน thread พื้นหลังด้วย `goAsync`
 * ไม่รองรับ direct boot (ข้อตัดสินผู้ใช้ 2026-12-10): เครื่องที่ตั้งรหัสล็อกจะเตือนหลังปลดล็อกครั้งแรก
 */
class ReminderSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SYSTEM_ACTIONS) return
        val pending = goAsync()
        ReminderScheduler.requestReschedule(context, "system:$action", onFinished = { pending.finish() })
    }

    companion object {
        val SYSTEM_ACTIONS: Set<String> = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}
