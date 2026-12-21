package com.thaicalendar.desk.reminder

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import com.thaicalendar.desk.MainActivity

/**
 * Debug-only (Story 13): `adb shell am start -a android.intent.action.VIEW -d "thaicalendar-debug://reminder-fire?in=5"`
 * ตั้ง alarm จริงผ่าน [ReminderScheduler] ให้ยิงใน `in` วินาที (ค่าเริ่ม 5, สูงสุด 1 ชั่วโมง) ด้วยข้อความวันพระถัดไป
 * แล้วเปิดหน้าเดือนและปิดตัวเอง — ใช้กับ Maestro `reminder-card-smoke.yaml` และตรวจด้วย adb
 * (เตือนแบบ debug ไม่บันทึก lastHandledSlot หลังยิงจะตั้งครั้งเตือนจริงถัดไปใหม่เอง)
 */
class ReminderFireDebugActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val seconds = intent?.data?.getQueryParameter("in")?.toLongOrNull()?.coerceIn(0L, MAX_SECONDS) ?: DEFAULT_SECONDS
        val main = Handler(Looper.getMainLooper())
        ReminderScheduler.runInBackground(
            onFinished = {
                main.post {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    )
                    finish()
                }
            },
        ) {
            val slot = ReminderScheduler.scheduleDebugFire(applicationContext, seconds)
            Log.i(ReminderScheduler.TAG, "debug reminder-fire in=${seconds}s slot=${slot?.message}")
        }
    }

    companion object {
        private const val DEFAULT_SECONDS = 5L
        private const val MAX_SECONDS = 3_600L
    }
}
