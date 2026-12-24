package com.thaicalendar.desk.month

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.R
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * เตือนจากโน้ต: ตั้งเวลาให้แจ้งเตือน (notification) ในวันของโน้ต — เก็บใน SharedPreferences
 * key = วันที่ ISO, value = นาทีนับจากเที่ยงคืน
 */
object NoteReminders {
    private const val PREFS = "note_reminders"
    const val ACTION_FIRE = "com.thaicalendar.desk.NOTE_REMINDER"
    const val EXTRA_DATE = "date"
    private const val CHANNEL_SOUND = "note_reminders"
    private const val CHANNEL_SILENT = "note_reminders_silent"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** นาทีนับจากเที่ยงคืนที่ตั้งเตือนไว้ของวันนี้ หรือ null */
    fun minuteOf(context: Context, date: LocalDate): Int? =
        prefs(context).getInt(date.toString(), -1).takeIf { it >= 0 }

    fun set(context: Context, date: LocalDate, minuteOfDay: Int) {
        prefs(context).edit().putInt(date.toString(), minuteOfDay).apply()
        schedule(context, date, minuteOfDay)
    }

    fun clear(context: Context, date: LocalDate) {
        prefs(context).edit().remove(date.toString()).apply()
        alarmManager(context)?.cancel(pendingIntent(context, date))
    }

    /** ตั้ง alarm ใหม่ทั้งหมด (หลังเปิดเครื่อง/เปิดแอป) — ลบรายการที่ผ่านไปแล้ว */
    fun rescheduleAll(context: Context) {
        val now = LocalDateTime.now()
        val editor = prefs(context).edit()
        prefs(context).all.forEach { (key, value) ->
            val date = runCatching { LocalDate.parse(key) }.getOrNull()
            val minute = value as? Int
            if (date == null || minute == null) {
                editor.remove(key)
            } else if (date.atStartOfDay().plusMinutes(minute.toLong()).isBefore(now)) {
                editor.remove(key)
            } else {
                schedule(context, date, minute)
            }
        }
        editor.apply()
    }

    fun formatTime(minuteOfDay: Int): String = "%02d:%02d น.".format(minuteOfDay / 60, minuteOfDay % 60)

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun pendingIntent(context: Context, date: LocalDate): PendingIntent = PendingIntent.getBroadcast(
        context,
        (date.toEpochDay() % Int.MAX_VALUE).toInt(),
        Intent(context, NoteReminderReceiver::class.java)
            .setAction(ACTION_FIRE)
            .putExtra(EXTRA_DATE, date.toString()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun schedule(context: Context, date: LocalDate, minuteOfDay: Int) {
        val am = alarmManager(context) ?: return
        val at = date.atStartOfDay(ZoneId.systemDefault()).plusMinutes(minuteOfDay.toLong()).toInstant().toEpochMilli()
        if (at <= System.currentTimeMillis()) return
        val pi = pendingIntent(context, date)
        val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        runCatching {
            if (exactOk) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    internal fun showNotification(context: Context, date: LocalDate) {
        val minute = minuteOf(context, date)
        prefs(context).edit().remove(date.toString()).apply()
        if (!canNotify(context)) return
        TextNotes.init(context)
        val text = TextNotes.get(date) ?: return
        val silent = runCatching {
            SharedPreferencesAppSettingsStore(context).loadReminderSettings().soundMode == ReminderSoundMode.SILENT
        }.getOrDefault(false)
        val nm = context.getSystemService(NotificationManager::class.java)
        val channelId = if (silent) CHANNEL_SILENT else CHANNEL_SOUND
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SOUND, "เตือนจากโน้ต", NotificationManager.IMPORTANCE_HIGH),
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SILENT, "เตือนจากโน้ต (ไม่มีเสียง)", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { setSound(null, null); enableVibration(false) },
            )
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = "โน้ตวันนี้" + (minute?.let { " · " + formatTime(it) } ?: "")
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (silent) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setSilent(silent)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(date.toEpochDay().toInt(), notification) }
    }
}

class NoteReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            NoteReminders.ACTION_FIRE -> {
                val date = intent.getStringExtra(NoteReminders.EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                if (date != null) NoteReminders.showNotification(context, date)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> NoteReminders.rescheduleAll(context)
        }
    }
}
