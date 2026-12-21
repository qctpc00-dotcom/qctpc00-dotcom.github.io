package com.thaicalendar.desk.reminder

/** ตัวปลอมของ [ReminderDeviceControls] สำหรับ Compose test (Story 14) — ไม่แตะเสียง/หน้าระบบจริง */
class FakeReminderDeviceControls(
    var input: ReadinessInput = READY_INPUT,
    override val manufacturer: String = "HUAWEI",
    var volume: Int = 5,
    private val minVolume: Int = 0,
    private val maxVolume: Int = 7,
    var openable: Set<ReadinessFix> = ReadinessFix.entries.toSet(),
) : ReminderDeviceControls {
    var playCount = 0
        private set
    var stopCount = 0
        private set
    /** โหมดที่ถูกสั่งเล่นในปุ่ม "ลองฟัง" ตามลำดับ (Story 15b) */
    val playedModes = mutableListOf<ReminderSoundMode>()
    val opened = mutableListOf<ReadinessFix>()

    override fun readReadinessInput(soundFailed: Boolean): ReadinessInput =
        input.copy(alarmVolume = volume, soundFailed = soundFailed || input.soundFailed)

    override fun alarmVolume(): Int = volume
    override fun minAlarmVolume(): Int = minVolume
    override fun maxAlarmVolume(): Int = maxVolume
    override fun setAlarmVolume(volume: Int) {
        this.volume = volume.coerceIn(minVolume, maxVolume)
    }

    override fun playTestSound(mode: ReminderSoundMode) {
        playCount++
        playedModes += mode
    }

    override fun stopTestSound() {
        stopCount++
    }

    override fun needsNotificationPermissionRequest(): Boolean = false
    override fun canOpen(fix: ReadinessFix): Boolean = fix in openable
    override fun open(fix: ReadinessFix): Boolean {
        opened += fix
        return fix in openable
    }

    companion object {
        val READY_INPUT = ReadinessInput(
            sdkInt = 34,
            canScheduleExactAlarms = true,
            notificationsEnabled = true,
            canUseFullScreenIntent = true,
            alarmVolume = 5,
            dndMode = DndMode.OFF,
            dndPolicyAllowsAlarms = true,
            soundFailed = false,
            deviceSecure = false,
        )
    }
}
