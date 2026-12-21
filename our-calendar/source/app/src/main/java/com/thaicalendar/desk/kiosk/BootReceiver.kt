package com.thaicalendar.desk.kiosk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.thaicalendar.desk.MainActivity

/**
 * เปิดแอปอัตโนมัติหลังรีสตาร์ทเครื่อง เมื่อแอปยังไม่ได้ถูกตั้งเป็นหน้าจอหลักของเครื่อง
 * (ถ้าตั้งเป็นหน้าจอหลักอยู่แล้ว ระบบจะเปิดหน้าเดือนเองโดยตรง)
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (AndroidKioskController.isAppDefaultHomeLauncher(context)) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        try {
            context.startActivity(launchIntent)
        } catch (_: Exception) {
            // บน Android รุ่นใหม่ที่จำกัดการเปิด Activity จาก background อาจถูกระบบบล็อกได้
        }
    }
}
