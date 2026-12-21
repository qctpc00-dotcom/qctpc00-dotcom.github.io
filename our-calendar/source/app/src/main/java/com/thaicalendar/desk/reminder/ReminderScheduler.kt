package com.thaicalendar.desk.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.WorkerThread
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.settings.AppSettingsStore
import com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.inkstore.InkStore
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** ช่องทางไปยัง `AlarmManager` (แยกเป็น interface เพื่อทดสอบ) — มี alarm ของการเตือนค้างในระบบได้ครั้งละ 1 ตัว */
interface AlarmGateway {
    fun canScheduleExactAlarms(): Boolean

    /** ตั้ง (หรือแทนที่) alarm ตัวเดียวของการเตือน; ไม่มีสิทธิ์ → โยน [SecurityException] */
    fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean = false)

    fun cancel()
}

/** ตัวจริง: `setAlarmClock` (story 11 พิสูจน์แล้ว) requestCode คงที่ ตั้งซ้ำได้ไม่ซ้อน */
class AndroidAlarmGateway(context: Context) : AlarmGateway {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    override fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    override fun setAlarmClock(triggerAtEpochMs: Long, slot: ReminderSlot, isDebug: Boolean) {
        val fire = PendingIntent.getBroadcast(
            appContext,
            ReminderIntents.REQUEST_CODE_FIRE,
            ReminderIntents.fireIntent(appContext, slot, isDebug),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val info = AlarmManager.AlarmClockInfo(triggerAtEpochMs, ReminderIntents.showActivityIntent(appContext))
        alarmManager.setAlarmClock(info, fire)
    }

    override fun cancel() {
        val existing = PendingIntent.getBroadcast(
            appContext,
            ReminderIntents.REQUEST_CODE_FIRE,
            ReminderIntents.fireIntentBase(appContext),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(existing)
        existing.cancel()
    }
}

/**
 * ตั้งเวลาเตือนครั้งถัดไป: อ่านค่าการเตือน → [NextReminderCalculator] → `setAlarmClock` หรือยกเลิก
 * เรียกใหม่ทุกเหตุการณ์ที่เวลา/ข้อมูลเปลี่ยน (บูต, เปลี่ยนเวลา/เขตเวลา, อัปเดตแอป, สิทธิ์เปลี่ยน, เปิดแอป,
 * หลังยิงเตือน, วันหยุดเปลี่ยน) — ตั้งใหม่ซ้ำได้เสมอเพราะมี alarm ตัวเดียว
 */
object ReminderScheduler {

    const val TAG = "ReminderScheduler"
    private const val DEBUG_FIRE_STALE_MS = 60_000L

    // ---- จุดฉีดสำหรับเทสต์ ----
    @Volatile
    internal var gatewayFactory: (Context) -> AlarmGateway = { AndroidAlarmGateway(it) }

    @Volatile
    internal var storeFactory: (Context) -> AppSettingsStore = { SharedPreferencesAppSettingsStore(it) }

    @Volatile
    internal var nowEpochMs: () -> Long = { System.currentTimeMillis() }

    @Volatile
    internal var zone: () -> ZoneId = { ZoneId.systemDefault() }

    @Volatile
    internal var dayLookupFactory: (Context) -> ReminderDayLookup = { androidDayLookup(it) }

    @Volatile
    internal var stickerLookupFactory: (Context) -> (LocalDate) -> List<ResolvedSticker> = { androidStickerLookup(it) }

    internal fun resetForTest() {
        pendingDebugFireAtEpochMs = null
        gatewayFactory = { AndroidAlarmGateway(it) }
        storeFactory = { SharedPreferencesAppSettingsStore(it) }
        nowEpochMs = { System.currentTimeMillis() }
        zone = { ZoneId.systemDefault() }
        dayLookupFactory = { androidDayLookup(it) }
        stickerLookupFactory = { androidStickerLookup(it) }
    }

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "reminder-scheduler").apply { isDaemon = true }
    }
    private val lock = Any()

    /** เวลายิงของเตือน debug ที่ค้างอยู่ (ในหน่วยความจำ) — ระหว่างนี้การตั้งใหม่ปกติไม่ทับ alarm ตัวเดียวของมัน */
    @Volatile
    private var pendingDebugFireAtEpochMs: Long? = null

    /** service เรียกเมื่อเตือน debug ยิงแล้ว */
    fun clearPendingDebugFire() {
        pendingDebugFireAtEpochMs = null
    }

    /** ตั้งใหม่บน thread พื้นหลัง (เรียงคิว) แล้วเรียก [onFinished] บน thread นั้น */
    fun requestReschedule(context: Context, reason: String, onFinished: (() -> Unit)? = null) {
        val appContext = context.applicationContext
        runInBackground(onFinished) { rescheduleAll(appContext, reason) }
    }

    /** งานของการเตือนบน thread พื้นหลังเดียว (เรียงคิว ไม่ชนกัน) */
    fun runInBackground(onFinished: (() -> Unit)? = null, task: () -> Unit) {
        executor.execute {
            try {
                task()
            } catch (e: Exception) {
                Log.e(TAG, "background task failed", e)
            } finally {
                onFinished?.invoke()
            }
        }
    }

    /**
     * คำนวณและตั้ง alarm ครั้งถัดไป (ทำงานแบบ synchronous — ห้ามเรียกบน main thread ในแอปจริง)
     * @return ครั้งเตือนที่ตั้ง หรือ `null` ถ้าไม่มีอะไรต้องเตือน/ตั้งไม่ได้
     */
    @WorkerThread
    fun rescheduleAll(context: Context, reason: String): ReminderSlot? = synchronized(lock) {
        val store = storeFactory(context)
        val gateway = gatewayFactory(context)
        val settings = store.loadReminderSettings()
        val now = nowEpochMs()
        val zoneId = zone()

        pendingDebugFireAtEpochMs?.let { debugAt ->
            if (debugAt > now - DEBUG_FIRE_STALE_MS) {
                Log.i(TAG, "reason=$reason keep pending debug fire")
                return null
            }
            pendingDebugFireAtEpochMs = null
        }

        if (!settings.isAnythingEnabled) {
            gateway.cancel()
            // ไม่มีอะไรต้องเตือน → ไม่มีเหตุให้แสดง "เตือนไม่ได้" (รวมเสียงล้มครั้งก่อน)
            updateHealth(store) { ReminderHealth.OK }
            Log.i(TAG, "reason=$reason disabled → cancel")
            return null
        }

        val stored = store.loadLastHandledSlot()
        val today = Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate()
        val handled = NextReminderCalculator.effectiveHandled(stored, today)
        val plan = NextReminderCalculator.plan(
            nowEpochMs = now,
            settings = settings,
            dayLookup = dayLookupFactory(context),
            lastHandledSlot = stored,
            zone = zoneId,
            stickerLookup = stickerLookupFactory(context),
        )
        plan.missedUpTo?.let { missed ->
            if (handled == null || missed > handled) {
                store.saveLastHandledSlot(missed)
                Log.i(TAG, "reason=$reason missed ${missed.encode()} → handled (no late reminder)")
            }
        }

        val slot = plan.slot
        if (slot == null) {
            gateway.cancel()
            // ไม่มีอะไรต้องเตือน → ไม่มีเหตุให้แสดง "เตือนไม่ได้" (รวมเสียงล้มครั้งก่อน)
            updateHealth(store) { ReminderHealth.OK }
            Log.i(TAG, "reason=$reason no slot → cancel")
            return null
        }

        if (!gateway.canScheduleExactAlarms()) {
            gateway.cancel()
            updateHealth(store) { it.copy(cannotSchedule = true) }
            Log.w(TAG, "reason=$reason cannot schedule exact alarms")
            return null
        }
        val triggerAt = maxOf(slot.fireAtEpochMs, now)
        try {
            gateway.setAlarmClock(triggerAt, slot)
        } catch (e: SecurityException) {
            updateHealth(store) { it.copy(cannotSchedule = true) }
            Log.w(TAG, "reason=$reason setAlarmClock denied", e)
            return null
        }
        updateHealth(store) { it.copy(cannotSchedule = false) }
        Log.i(TAG, "reason=$reason scheduled ${slot.key.encode()} at ${Instant.ofEpochMilli(triggerAt)} \"${slot.message}\"")
        return slot
    }

    /**
     * Debug/ทดสอบ: ตั้ง alarm จริงให้ยิงใน [inSeconds] วินาที ด้วยข้อความวันพระถัดไป (ไม่ดู/ไม่บันทึก lastHandledSlot)
     * หลังยิง service จะตั้งครั้งเตือนจริงถัดไปใหม่เอง
     */
    @WorkerThread
    fun scheduleDebugFire(context: Context, inSeconds: Long): ReminderSlot? = synchronized(lock) {
        val now = nowEpochMs()
        val zoneId = zone()
        val lookup = dayLookupFactory(context)
        val settings = ReminderSettings(holidayOn = false)
        val next = NextReminderCalculator.next(now, settings, lookup, null, zoneId)
            ?: ReminderSlot(now, LocalDate.now(zoneId), ReminderTiming.EVE, "พรุ่งนี้วันพระ", isWanPhra = true)
        val slot = next.copy(fireAtEpochMs = now + inSeconds.coerceAtLeast(0) * 1000)
        val gateway = gatewayFactory(context)
        if (!gateway.canScheduleExactAlarms()) {
            Log.w(TAG, "debug fire: cannot schedule exact alarms")
            return null
        }
        gateway.setAlarmClock(slot.fireAtEpochMs, slot, isDebug = true)
        pendingDebugFireAtEpochMs = slot.fireAtEpochMs
        Log.i(TAG, "debug fire scheduled in ${inSeconds}s \"${slot.message}\"")
        return slot
    }

    /** อัปเดตความพร้อม (เก็บถาวร + แจ้งหน้าจอ) */
    fun updateHealth(store: AppSettingsStore, transform: (ReminderHealth) -> ReminderHealth) {
        synchronized(lock) {
            val next = transform(store.loadReminderHealth())
            store.saveReminderHealth(next)
            ReminderBus.setReminderUnavailable(next.isUnavailable)
        }
    }

    /** ข้อมูลวันจริงของแอป: เอนจินปฏิทินแบบเดียวกับหน้าเดือน + วันหยุด (อ่านอย่างเดียว ไม่ดึงจากเน็ต) */
    private fun androidDayLookup(context: Context): ReminderDayLookup {
        val repo = HolidayRepository(storageDir = File(context.filesDir, "holidays").toPath())
        val engine = CalendarEngine.withAdditionalThaiYearTypes(repo.additionalThaiYearTypes()).engine
        return { date -> engine.dayInfo(date) to repo.holidayOn(date) }
    }

    /** อ่านสติ๊กเกอร์ช่วง `[today - 1, today + MAX_LOOKAHEAD_DAYS]` จาก Room ครั้งเดียวต่อการ rescheduleAll */
    private fun androidStickerLookup(context: Context): (LocalDate) -> List<ResolvedSticker> {
        var cached: Map<LocalDate, List<ResolvedSticker>>? = null
        return { date ->
            val map = cached ?: run {
                val start = date.minusDays(1)
                val end = start.plusDays(NextReminderCalculator.MAX_LOOKAHEAD_DAYS + 2)
                runBlocking {
                    InkStore(context = context.applicationContext).use { store ->
                        store.getStickers(start, end)
                    }
                }.also { cached = it }
            }
            map[date].orEmpty()
        }
    }
}

/** intent/extras ของการยิงเตือน */
object ReminderIntents {
    const val ACTION_FIRE = "com.thaicalendar.desk.reminder.FIRE"
    const val REQUEST_CODE_FIRE = 1301
    private const val REQUEST_CODE_SHOW = 1302

    const val EXTRA_TARGET_DATE = "reminder.targetDate"
    const val EXTRA_TIMING = "reminder.timing"
    const val EXTRA_MESSAGE = "reminder.message"
    const val EXTRA_IS_WAN_PHRA = "reminder.isWanPhra"
    /** Story 15b: คีย์คลิปเสียงพูด ([VoiceClipKeys]) ตามลำดับที่ต้องพูด */
    const val EXTRA_VOICE_CLIPS = "reminder.voiceClips"
    /** Story 22: แถบป้ายสติ๊กเกอร์กรณีตรงวันพระ/วันหยุด และรายการสติ๊กเกอร์บนการ์ด */
    const val EXTRA_STICKER_BANNER = "reminder.stickerBanner"
    const val EXTRA_STICKER_ITEMS = "reminder.stickerItems"
    const val EXTRA_FIRE_AT = "reminder.fireAt"
    const val EXTRA_DEBUG = "reminder.debug"

    fun fireIntentBase(context: Context): Intent =
        Intent(context, ReminderFireReceiver::class.java).setAction(ACTION_FIRE)

    fun fireIntent(context: Context, slot: ReminderSlot, isDebug: Boolean): Intent =
        fireIntentBase(context).also { putSlot(it, slot, isDebug) }

    fun putSlot(intent: Intent, slot: ReminderSlot, isDebug: Boolean) {
        intent.putExtra(EXTRA_TARGET_DATE, slot.targetDate.toString())
            .putExtra(EXTRA_TIMING, slot.timing.name)
            .putExtra(EXTRA_MESSAGE, slot.message)
            .putExtra(EXTRA_IS_WAN_PHRA, slot.isWanPhra)
            .putExtra(EXTRA_VOICE_CLIPS, ArrayList(slot.voiceClips))
            .putExtra(EXTRA_FIRE_AT, slot.fireAtEpochMs)
            .putExtra(EXTRA_DEBUG, isDebug)
        if (slot.stickerBanner != null) {
            intent.putExtra(EXTRA_STICKER_BANNER, slot.stickerBanner)
        } else {
            intent.removeExtra(EXTRA_STICKER_BANNER)
        }
        val encodedStickers = encodeStickerItems(slot.stickerItems)
        if (encodedStickers != null) {
            intent.putExtra(EXTRA_STICKER_ITEMS, encodedStickers)
        } else {
            intent.removeExtra(EXTRA_STICKER_ITEMS)
        }
    }

    /** ถอด slot จาก intent; ข้อมูลไม่ครบ → `null` */
    fun slotFrom(intent: Intent?): ReminderSlot? {
        intent ?: return null
        return try {
            ReminderSlot(
                fireAtEpochMs = intent.getLongExtra(EXTRA_FIRE_AT, 0L),
                targetDate = LocalDate.parse(intent.getStringExtra(EXTRA_TARGET_DATE) ?: return null),
                timing = ReminderTiming.valueOf(intent.getStringExtra(EXTRA_TIMING) ?: return null),
                message = intent.getStringExtra(EXTRA_MESSAGE)?.takeIf { it.isNotBlank() } ?: return null,
                isWanPhra = intent.getBooleanExtra(EXTRA_IS_WAN_PHRA, false),
                // คีย์ที่หายไป (alarm จากแอปเวอร์ชันก่อน) = ไม่มีคลิป → service เล่นเสียงสัญญาณแทน
                voiceClips = intent.getStringArrayListExtra(EXTRA_VOICE_CLIPS)?.filterNotNull() ?: emptyList(),
                stickerBanner = intent.getStringExtra(EXTRA_STICKER_BANNER)?.takeIf { it.isNotBlank() },
                stickerItems = decodeStickerItems(intent.getStringExtra(EXTRA_STICKER_ITEMS)),
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeStickerItems(items: List<ReminderStickerItem>): String? {
        if (items.isEmpty()) return null
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.stickerTypeId)
                    put("label", item.labelThai)
                    if (item.iconKey != null) put("icon", item.iconKey)
                    if (item.colorKey != null) put("color", item.colorKey)
                },
            )
        }
        return arr.toString()
    }

    private fun decodeStickerItems(raw: String?): List<ReminderStickerItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val label = obj.optString("label").takeIf { it.isNotBlank() } ?: continue
                    val icon = obj.optString("icon").takeIf { it.isNotBlank() }
                    val color = obj.optString("color").takeIf { it.isNotBlank() }
                    add(ReminderStickerItem(stickerTypeId = id, labelThai = label, iconKey = icon, colorKey = color))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun isDebug(intent: Intent?): Boolean = intent?.getBooleanExtra(EXTRA_DEBUG, false) == true

    /** หน้าที่เปิดเมื่อแตะไอคอนนาฬิกาปลุก/การแจ้งเตือน และ full-screen intent */
    fun showActivityIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_CODE_SHOW,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
