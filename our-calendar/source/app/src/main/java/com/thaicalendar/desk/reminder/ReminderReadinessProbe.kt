package com.thaicalendar.desk.reminder

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.thaicalendar.desk.R

/**
 * Story 14: สิ่งที่หน้าการเตือน/ตั้งครั้งแรกต้องใช้จากเครื่อง (แยกเป็น interface เพื่อให้ Compose test ใช้ตัวปลอมได้)
 * ทุกเมธอดเรียกบน main thread
 */
interface ReminderDeviceControls {
    /** `Build.MANUFACTURER` สำหรับคำแนะนำต่อยี่ห้อ */
    val manufacturer: String

    /** อ่านค่าความพร้อมจริงจากเครื่อง ณ ตอนนี้ ([soundFailed] มาจาก `ReminderHealth` ที่เก็บไว้) */
    fun readReadinessInput(soundFailed: Boolean): ReadinessInput

    /** ความดังเสียงนาฬิกาปลุก (`STREAM_ALARM`) ของเครื่อง */
    fun alarmVolume(): Int
    fun minAlarmVolume(): Int
    fun maxAlarmVolume(): Int
    fun setAlarmVolume(volume: Int)

    /**
     * ลองฟัง 1 รอบตามโหมดที่เลือก ผ่าน USAGE_ALARM (แตะซ้ำ = เริ่มใหม่ ไม่ซ้อน)
     * โหมดเสียงพูดเล่น "พรุ่งนี้วันพระ" (1 คลิป) · โหมดเสียงสัญญาณเล่นเสียงสัญญาณ
     */
    fun playTestSound(mode: ReminderSoundMode)
    fun stopTestSound()

    /** API 33+ และยังไม่ได้สิทธิ์แจ้งเตือน → ต้องขอสิทธิ์แบบ runtime */
    fun needsNotificationPermissionRequest(): Boolean

    /** เครื่องมีหน้าระบบสำหรับ [fix] ไหม (`resolveActivity`) — ไม่มี → ไม่แสดงปุ่ม แสดงข้อความวิธีทำเอง */
    fun canOpen(fix: ReadinessFix): Boolean

    /** เปิดหน้าระบบของ [fix] (การขอสิทธิ์แจ้งเตือนแบบ runtime ทำที่หน้าจอ ส่วนนี้เปิดหน้าแจ้งเตือนของแอป) */
    fun open(fix: ReadinessFix): Boolean
}

/** ตัวจริง: อ่าน AlarmManager / NotificationManager / AudioManager / KeyguardManager */
class AndroidReminderDeviceControls(context: Context) : ReminderDeviceControls {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val keyguardManager = appContext.getSystemService(KeyguardManager::class.java)
    private var soundPlayer: ReminderSoundPlayer? = null

    override val manufacturer: String get() = Build.MANUFACTURER.orEmpty()

    override fun readReadinessInput(soundFailed: Boolean): ReadinessInput = ReminderReadinessProbe.read(
        sdkInt = Build.VERSION.SDK_INT,
        alarmManager = alarmManager,
        notificationManager = notificationManager,
        audioManager = audioManager,
        keyguardManager = keyguardManager,
        soundFailed = soundFailed,
    )

    override fun alarmVolume(): Int = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)

    override fun minAlarmVolume(): Int = audioManager.getStreamMinVolume(AudioManager.STREAM_ALARM)

    override fun maxAlarmVolume(): Int = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)

    override fun setAlarmVolume(volume: Int) {
        val target = volume.coerceIn(minAlarmVolume(), maxAlarmVolume())
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
        } catch (e: SecurityException) {
            // บางเครื่องห้ามปรับระหว่างห้ามรบกวน — แถบจะอ่านค่าจริงกลับมาเอง
            Log.w(TAG, "setStreamVolume(ALARM) denied", e)
        }
    }

    override fun playTestSound(mode: ReminderSoundMode) {
        val player = soundPlayer ?: ReminderSoundPlayer(
            context = appContext,
            onError = { Log.w(TAG, "test sound error: $it") },
        ).also { soundPlayer = it }
        player.play(
            ReminderSoundPlanner.plan(
                mode = mode,
                voiceResIds = VoiceClipCatalog.resIds(listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA)),
                chimeResId = R.raw.reminder_chime,
                rounds = 1,
            ),
        )
    }

    override fun stopTestSound() {
        soundPlayer?.stop()
    }

    override fun needsNotificationPermissionRequest(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationManager.areNotificationsEnabled()

    override fun canOpen(fix: ReadinessFix): Boolean {
        val intent = intentFor(fix) ?: return false
        return appContext.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
    }

    override fun open(fix: ReadinessFix): Boolean {
        val intent = intentFor(fix)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
        return try {
            appContext.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "no activity for $fix", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "cannot open $fix", e)
            false
        }
    }

    private fun intentFor(fix: ReadinessFix): Intent? {
        val packageUri = Uri.parse("package:${appContext.packageName}")
        return when (fix) {
            ReadinessFix.EXACT_ALARM_SETTINGS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri)
                } else {
                    null
                }
            ReadinessFix.REQUEST_NOTIFICATIONS ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            ReadinessFix.FULL_SCREEN_SETTINGS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri)
                } else {
                    null
                }
            ReadinessFix.SOUND_SETTINGS -> Intent(Settings.ACTION_SOUND_SETTINGS)
            ReadinessFix.SECURITY_SETTINGS -> Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    private companion object {
        const val TAG = "ReminderReadiness"
    }
}

/** อ่านค่าจริงจากบริการระบบ → [ReadinessInput] (ตรรกะ exact alarm เดียวกับ `AndroidAlarmGateway.canScheduleExactAlarms`) */
object ReminderReadinessProbe {

    fun read(
        sdkInt: Int,
        alarmManager: AlarmManager,
        notificationManager: NotificationManager,
        audioManager: AudioManager,
        keyguardManager: KeyguardManager,
        soundFailed: Boolean,
    ): ReadinessInput {
        val canExact = sdkInt < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        val fullScreen = if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            notificationManager.canUseFullScreenIntent()
        } else {
            true
        }
        val dndMode = when (notificationManager.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_NONE -> DndMode.TOTAL_SILENCE
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> DndMode.PRIORITY
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> DndMode.ALARMS_ONLY
            else -> DndMode.OFF
        }
        val policyAllowsAlarms = try {
            // ไม่มี policy → ถือว่าอนุญาตนาฬิกาปลุก (เหมือนอ่านไม่ได้) ไม่กล่าวหาผิด
            val categories = notificationManager.notificationPolicy?.priorityCategories
            categories == null || categories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0
        } catch (_: SecurityException) {
            true // อ่าน policy ไม่ได้ → ไม่กล่าวหาว่าห้ามรบกวนปิดเสียงปลุก
        }
        return ReadinessInput(
            sdkInt = sdkInt,
            canScheduleExactAlarms = canExact,
            notificationsEnabled = ReminderReadinessEvaluator.notificationsUsable(
                appEnabled = notificationManager.areNotificationsEnabled(),
                reminderChannelImportance = notificationManager.getNotificationChannel(ReminderService.CHANNEL_ID)?.importance,
            ),
            canUseFullScreenIntent = fullScreen,
            alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM),
            dndMode = dndMode,
            dndPolicyAllowsAlarms = policyAllowsAlarms,
            soundFailed = soundFailed,
            deviceSecure = keyguardManager.isDeviceSecure,
        )
    }
}
