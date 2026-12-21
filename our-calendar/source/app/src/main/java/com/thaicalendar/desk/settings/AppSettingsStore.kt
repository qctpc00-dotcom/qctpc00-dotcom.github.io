package com.thaicalendar.desk.settings

import android.content.Context
import android.content.SharedPreferences
import com.thaicalendar.desk.night.NightModeSettings
import com.thaicalendar.desk.reminder.ReminderHealth
import com.thaicalendar.desk.reminder.ReminderSettings
import com.thaicalendar.desk.reminder.ReminderSoundMode
import com.thaicalendar.desk.reminder.ReminderSlotKey
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import com.thaicalendar.desk.ui.theme.DayNumberDisplayMode
import com.thaicalendar.desk.ui.theme.DayNumberDisplaySettings

/**
 * สถานะการพักหลังจากใส่ PIN/รหัสกู้ผิดครบ 5 ครั้ง (รอด process kill/รีสตาร์ท)
 */
data class PinLockoutState(
    val failedAttempts: Int = 0,
    val lockoutStartEpochMs: Long? = null,
    val lockoutUntilEpochMs: Long? = null,
) {
    val isLockedOut: Boolean
        get() = lockoutStartEpochMs != null && lockoutUntilEpochMs != null

    companion object {
        val NONE = PinLockoutState()
    }
}

/**
 * ที่เก็บการตั้งค่าของแอป (PIN hash, รหัสกู้ hash, lockout, วันจีน, ตั้งครั้งแรก, คำแนะนำครั้งเดียว)
 */
interface AppSettingsStore {
    fun loadPinHash(): String?
    fun savePinHash(hash: String)

    fun loadRecoveryHash(): String?
    fun saveRecoveryHash(hash: String)

    fun loadLockoutState(): PinLockoutState
    fun saveLockoutState(state: PinLockoutState)

    /** บันทึก PIN hash, รหัสกู้ hash และล้างสถานะ lockout ในครั้งเดียว (atomic) */
    fun saveCredentialsAndClearLockout(pinHash: String, recoveryHash: String) {
        savePinHash(pinHash)
        saveRecoveryHash(recoveryHash)
        saveLockoutState(PinLockoutState.NONE)
    }

    fun loadShowChineseCalendar(): Boolean
    fun saveShowChineseCalendar(show: Boolean)

    fun loadThemeStyle(): CalendarThemeStyle
    fun saveThemeStyle(style: CalendarThemeStyle)

    fun isFirstRunCompleted(): Boolean
    fun setFirstRunCompleted(completed: Boolean)

    fun isSettingsHintShown(): Boolean
    fun setSettingsHintShown(shown: Boolean)

    // ---- Story 13: การเตือน (หน้าแก้ค่าอยู่ story 14) ----

    fun loadReminderSettings(): ReminderSettings
    fun saveReminderSettings(settings: ReminderSettings)

    /** ครั้งเตือนล่าสุดที่ยิงแล้ว (หรือข้ามเพราะเลยเวลา) — กันยิงซ้ำ */
    fun loadLastHandledSlot(): ReminderSlotKey?
    fun saveLastHandledSlot(key: ReminderSlotKey?)

    fun loadReminderHealth(): ReminderHealth
    fun saveReminderHealth(health: ReminderHealth)

    // ---- Story 16: โหมดกลางคืน (CAP-8) ----

    fun loadNightModeSettings(): NightModeSettings = NightModeSettings.DEFAULT
    fun saveNightModeSettings(settings: NightModeSettings) {}

    // ---- Story 24: รูปแบบตัวเลขวันที่และขอบขาวรอบเส้นหมึก ----

    fun loadDayNumberDisplaySettings(): DayNumberDisplaySettings = DayNumberDisplaySettings.DEFAULT
    fun saveDayNumberDisplaySettings(settings: DayNumberDisplaySettings) {}

    /** ต้องเข้าหน้าตั้งครั้งแรกถ้ายังไม่จบขั้นตอนหรือยังไม่มี PIN (รวมเครื่องอัปเดตที่มีลายมือเดิม) */
    fun needsFirstRun(): Boolean = !isFirstRunCompleted() || loadPinHash().isNullOrBlank()
}

/**
 * ตัวจริงบน Android: เก็บใน `SharedPreferences("app_settings", MODE_PRIVATE)`
 * ใช้ `commit()` เพื่อให้สถานะ PIN และ lockout รอดการ kill process หรือไฟดับทันที
 */
class SharedPreferencesAppSettingsStore(context: Context) : AppSettingsStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadPinHash(): String? = prefs.getString(KEY_PIN_HASH, null)

    override fun savePinHash(hash: String) {
        prefs.edit().putString(KEY_PIN_HASH, hash).commit()
    }

    override fun loadRecoveryHash(): String? = prefs.getString(KEY_RECOVERY_HASH, null)

    override fun saveRecoveryHash(hash: String) {
        prefs.edit().putString(KEY_RECOVERY_HASH, hash).commit()
    }

    override fun loadLockoutState(): PinLockoutState {
        val failed = prefs.getInt(KEY_FAILED_ATTEMPTS, 0).coerceAtLeast(0)
        val hasStart = prefs.contains(KEY_LOCKOUT_START_MS)
        val hasUntil = prefs.contains(KEY_LOCKOUT_UNTIL_MS)
        return PinLockoutState(
            failedAttempts = failed,
            lockoutStartEpochMs = if (hasStart) prefs.getLong(KEY_LOCKOUT_START_MS, 0L) else null,
            lockoutUntilEpochMs = if (hasUntil) prefs.getLong(KEY_LOCKOUT_UNTIL_MS, 0L) else null,
        )
    }

    override fun saveLockoutState(state: PinLockoutState) {
        val editor = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, state.failedAttempts.coerceAtLeast(0))
        if (state.lockoutStartEpochMs != null && state.lockoutUntilEpochMs != null) {
            editor.putLong(KEY_LOCKOUT_START_MS, state.lockoutStartEpochMs)
            editor.putLong(KEY_LOCKOUT_UNTIL_MS, state.lockoutUntilEpochMs)
        } else {
            editor.remove(KEY_LOCKOUT_START_MS)
            editor.remove(KEY_LOCKOUT_UNTIL_MS)
        }
        editor.commit()
    }

    override fun saveCredentialsAndClearLockout(pinHash: String, recoveryHash: String) {
        prefs.edit()
            .putString(KEY_PIN_HASH, pinHash)
            .putString(KEY_RECOVERY_HASH, recoveryHash)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .remove(KEY_LOCKOUT_START_MS)
            .remove(KEY_LOCKOUT_UNTIL_MS)
            .commit()
    }

    override fun loadShowChineseCalendar(): Boolean =
        prefs.getBoolean(KEY_SHOW_CHINESE_CALENDAR, true)

    override fun saveShowChineseCalendar(show: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_CHINESE_CALENDAR, show).commit()
    }

    override fun loadThemeStyle(): CalendarThemeStyle =
        CalendarThemeStyle.fromStorageKey(prefs.getString(KEY_THEME_STYLE, null))

    override fun saveThemeStyle(style: CalendarThemeStyle) {
        prefs.edit().putString(KEY_THEME_STYLE, style.storageKey).commit()
    }

    override fun isFirstRunCompleted(): Boolean =
        prefs.getBoolean(KEY_FIRST_RUN_COMPLETED, false)

    override fun setFirstRunCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_FIRST_RUN_COMPLETED, completed).commit()
    }

    override fun isSettingsHintShown(): Boolean =
        prefs.getBoolean(KEY_SETTINGS_HINT_SHOWN, false)

    override fun setSettingsHintShown(shown: Boolean) {
        prefs.edit().putBoolean(KEY_SETTINGS_HINT_SHOWN, shown).commit()
    }

    override fun loadReminderSettings(): ReminderSettings = ReminderSettings(
        wanPhraOn = prefs.getBoolean(KEY_REMINDER_WAN_PHRA, true),
        holidayOn = prefs.getBoolean(KEY_REMINDER_HOLIDAY, true),
        stickerOn = prefs.getBoolean(KEY_REMINDER_STICKER, true),
        eveOn = prefs.getBoolean(KEY_REMINDER_EVE_ON, true),
        eveMinuteOfDay = prefs.getInt(KEY_REMINDER_EVE_MINUTE, ReminderSettings.DEFAULT_EVE_MINUTE),
        morningOn = prefs.getBoolean(KEY_REMINDER_MORNING_ON, true),
        morningMinuteOfDay = prefs.getInt(KEY_REMINDER_MORNING_MINUTE, ReminderSettings.DEFAULT_MORNING_MINUTE),
        soundMode = ReminderSoundMode.fromStorageKey(prefs.getString(KEY_REMINDER_SOUND_MODE, null)),
    ).sanitized() // Story 14: ค่าเก่า/เสียนอกช่วง → ปรับเข้าช่วง ไม่ crash

    override fun saveReminderSettings(settings: ReminderSettings) {
        prefs.edit()
            .putBoolean(KEY_REMINDER_WAN_PHRA, settings.wanPhraOn)
            .putBoolean(KEY_REMINDER_HOLIDAY, settings.holidayOn)
            .putBoolean(KEY_REMINDER_STICKER, settings.stickerOn)
            .putBoolean(KEY_REMINDER_EVE_ON, settings.eveOn)
            .putInt(KEY_REMINDER_EVE_MINUTE, settings.eveMinuteOfDay)
            .putBoolean(KEY_REMINDER_MORNING_ON, settings.morningOn)
            .putInt(KEY_REMINDER_MORNING_MINUTE, settings.morningMinuteOfDay)
            .putString(KEY_REMINDER_SOUND_MODE, settings.soundMode.storageKey)
            .commit()
    }

    override fun loadLastHandledSlot(): ReminderSlotKey? =
        ReminderSlotKey.decode(prefs.getString(KEY_REMINDER_LAST_HANDLED, null))

    override fun saveLastHandledSlot(key: ReminderSlotKey?) {
        val editor = prefs.edit()
        if (key == null) editor.remove(KEY_REMINDER_LAST_HANDLED) else editor.putString(KEY_REMINDER_LAST_HANDLED, key.encode())
        editor.commit()
    }

    override fun loadReminderHealth(): ReminderHealth = ReminderHealth(
        cannotSchedule = prefs.getBoolean(KEY_REMINDER_CANNOT_SCHEDULE, false),
        soundFailed = prefs.getBoolean(KEY_REMINDER_SOUND_FAILED, false),
    )

    override fun saveReminderHealth(health: ReminderHealth) {
        prefs.edit()
            .putBoolean(KEY_REMINDER_CANNOT_SCHEDULE, health.cannotSchedule)
            .putBoolean(KEY_REMINDER_SOUND_FAILED, health.soundFailed)
            .commit()
    }

    override fun loadNightModeSettings(): NightModeSettings = NightModeSettings(
        enabled = prefs.getBoolean(KEY_NIGHT_MODE_ENABLED, true),
        startMinuteOfDay = prefs.getInt(KEY_NIGHT_MODE_START_MINUTE, NightModeSettings.DEFAULT_START_MINUTE),
        endMinuteOfDay = prefs.getInt(KEY_NIGHT_MODE_END_MINUTE, NightModeSettings.DEFAULT_END_MINUTE),
    ).sanitized()

    override fun saveNightModeSettings(settings: NightModeSettings) {
        val clean = settings.sanitized()
        prefs.edit()
            .putBoolean(KEY_NIGHT_MODE_ENABLED, clean.enabled)
            .putInt(KEY_NIGHT_MODE_START_MINUTE, clean.startMinuteOfDay)
            .putInt(KEY_NIGHT_MODE_END_MINUTE, clean.endMinuteOfDay)
            .commit()
    }

    override fun loadDayNumberDisplaySettings(): DayNumberDisplaySettings = DayNumberDisplaySettings(
        mode = DayNumberDisplayMode.fromStorageKey(prefs.getString(KEY_DAY_NUMBER_DISPLAY_MODE, null)),
        inkHaloEnabled = prefs.getBoolean(KEY_INK_HALO_ENABLED, false),
    )

    override fun saveDayNumberDisplaySettings(settings: DayNumberDisplaySettings) {
        prefs.edit()
            .putString(KEY_DAY_NUMBER_DISPLAY_MODE, settings.mode.storageKey)
            .putBoolean(KEY_INK_HALO_ENABLED, settings.inkHaloEnabled)
            .commit()
    }

    companion object {
        const val PREFS_NAME = "app_settings"
        private const val KEY_REMINDER_WAN_PHRA = "reminder_wan_phra_on"
        private const val KEY_REMINDER_HOLIDAY = "reminder_holiday_on"
        private const val KEY_REMINDER_STICKER = "reminder_sticker_on"
        private const val KEY_REMINDER_EVE_ON = "reminder_eve_on"
        private const val KEY_REMINDER_EVE_MINUTE = "reminder_eve_minute"
        private const val KEY_REMINDER_MORNING_ON = "reminder_morning_on"
        private const val KEY_REMINDER_MORNING_MINUTE = "reminder_morning_minute"
        private const val KEY_REMINDER_SOUND_MODE = "reminder_sound_mode"
        private const val KEY_REMINDER_LAST_HANDLED = "reminder_last_handled_slot"
        private const val KEY_REMINDER_CANNOT_SCHEDULE = "reminder_health_cannot_schedule"
        private const val KEY_REMINDER_SOUND_FAILED = "reminder_health_sound_failed"
        private const val KEY_NIGHT_MODE_ENABLED = "night_mode_enabled"
        private const val KEY_NIGHT_MODE_START_MINUTE = "night_mode_start_minute"
        private const val KEY_NIGHT_MODE_END_MINUTE = "night_mode_end_minute"
        private const val KEY_DAY_NUMBER_DISPLAY_MODE = "day_number_display_mode"
        private const val KEY_INK_HALO_ENABLED = "ink_halo_enabled"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_RECOVERY_HASH = "recovery_hash"
        private const val KEY_FAILED_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_LOCKOUT_START_MS = "pin_lockout_start_ms"
        private const val KEY_LOCKOUT_UNTIL_MS = "pin_lockout_until_ms"
        private const val KEY_SHOW_CHINESE_CALENDAR = "show_chinese_calendar"
        private const val KEY_THEME_STYLE = "theme_style"
        private const val KEY_FIRST_RUN_COMPLETED = "first_run_completed"
        private const val KEY_SETTINGS_HINT_SHOWN = "settings_hint_shown"
    }
}

/**
 * ตัวในหน่วยความจำสำหรับ unit test, Compose UI test และ preview
 */
class InMemoryAppSettingsStore(
    private var pinHash: String? = null,
    private var recoveryHash: String? = null,
    private var lockoutState: PinLockoutState = PinLockoutState.NONE,
    private var showChineseCalendar: Boolean = true,
    private var themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
    private var firstRunCompleted: Boolean = false,
    private var settingsHintShown: Boolean = false,
    private var reminderSettings: ReminderSettings = ReminderSettings.DEFAULT,
    private var lastHandledSlot: ReminderSlotKey? = null,
    private var reminderHealth: ReminderHealth = ReminderHealth.OK,
    private var nightModeSettings: NightModeSettings = NightModeSettings.DEFAULT,
    private var dayNumberDisplaySettings: DayNumberDisplaySettings = DayNumberDisplaySettings.DEFAULT,
) : AppSettingsStore {
    override fun loadPinHash(): String? = pinHash
    override fun savePinHash(hash: String) { pinHash = hash }

    override fun loadRecoveryHash(): String? = recoveryHash
    override fun saveRecoveryHash(hash: String) { recoveryHash = hash }

    override fun loadLockoutState(): PinLockoutState = lockoutState
    override fun saveLockoutState(state: PinLockoutState) { lockoutState = state }

    override fun loadShowChineseCalendar(): Boolean = showChineseCalendar
    override fun saveShowChineseCalendar(show: Boolean) { showChineseCalendar = show }

    // อ่านผ่าน storageKey เหมือน SharedPreferences: ธีมที่รุ่นนี้ไม่มี → ธีมเริ่มต้น
    override fun loadThemeStyle(): CalendarThemeStyle = CalendarThemeStyle.fromStorageKey(themeStyle.storageKey)
    override fun saveThemeStyle(style: CalendarThemeStyle) { themeStyle = style }

    override fun isFirstRunCompleted(): Boolean = firstRunCompleted
    override fun setFirstRunCompleted(completed: Boolean) { firstRunCompleted = completed }

    override fun isSettingsHintShown(): Boolean = settingsHintShown
    override fun setSettingsHintShown(shown: Boolean) { settingsHintShown = shown }

    override fun loadReminderSettings(): ReminderSettings = reminderSettings.sanitized()
    override fun saveReminderSettings(settings: ReminderSettings) { reminderSettings = settings }

    override fun loadLastHandledSlot(): ReminderSlotKey? = lastHandledSlot
    override fun saveLastHandledSlot(key: ReminderSlotKey?) { lastHandledSlot = key }

    override fun loadReminderHealth(): ReminderHealth = reminderHealth
    override fun saveReminderHealth(health: ReminderHealth) { reminderHealth = health }

    override fun loadNightModeSettings(): NightModeSettings = nightModeSettings.sanitized()
    override fun saveNightModeSettings(settings: NightModeSettings) { nightModeSettings = settings.sanitized() }

    override fun loadDayNumberDisplaySettings(): DayNumberDisplaySettings = dayNumberDisplaySettings
    override fun saveDayNumberDisplaySettings(settings: DayNumberDisplaySettings) {
        dayNumberDisplaySettings = settings
    }

    companion object {
        /** สร้าง store ที่ผ่านหน้าตั้งครั้งแรกแล้ว (สำหรับเทสต์ที่ต้องการเข้าหน้าเดือนทันที) */
        fun completedWithPin(
            pin: String = "1234",
            recoveryCode: String = "12345678",
            showChineseCalendar: Boolean = true,
            themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
            settingsHintShown: Boolean = true,
            hasher: PinHasher = Pbkdf2PinHasher(),
        ): InMemoryAppSettingsStore = InMemoryAppSettingsStore(
            pinHash = hasher.hash(pin),
            recoveryHash = hasher.hash(recoveryCode),
            showChineseCalendar = showChineseCalendar,
            themeStyle = themeStyle,
            firstRunCompleted = true,
            settingsHintShown = settingsHintShown,
        )
    }
}
