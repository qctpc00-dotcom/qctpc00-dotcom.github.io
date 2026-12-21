package com.thaicalendar.desk.reminder

/**
 * Story 14: ความพร้อมของเครื่องสำหรับการเตือน (แถว "ความพร้อม" + หน้าคำแนะนำ)
 * ฟังก์ชันล้วน: [ReminderReadinessProbe] อ่านค่าจริงจากเครื่อง → [ReadinessInput] → [ReminderReadinessEvaluator.evaluate]
 * จึงทดสอบทุกกรณี API/ยี่ห้อบน JVM ได้โดยไม่ต้องมีเครื่อง
 */

/** โหมดห้ามรบกวนของเครื่อง (แปลงจาก `NotificationManager.getCurrentInterruptionFilter`) */
enum class DndMode {
    /** ปิดห้ามรบกวน (INTERRUPTION_FILTER_ALL / ไม่ทราบ) */
    OFF,

    /** เฉพาะสำคัญ — ปลุกดังได้ถ้า policy มี PRIORITY_CATEGORY_ALARMS */
    PRIORITY,

    /** เฉพาะนาฬิกาปลุก — ปลุกดังได้ */
    ALARMS_ONLY,

    /** เงียบทั้งหมด — ปลุกไม่ดัง */
    TOTAL_SILENCE,
}

/** ค่าที่อ่านจากเครื่อง ณ ขณะเปิดหน้า */
data class ReadinessInput(
    val sdkInt: Int,
    val canScheduleExactAlarms: Boolean,
    val notificationsEnabled: Boolean,
    val canUseFullScreenIntent: Boolean,
    val alarmVolume: Int,
    val dndMode: DndMode,
    val dndPolicyAllowsAlarms: Boolean,
    val soundFailed: Boolean,
    val deviceSecure: Boolean,
)

/** วิธีแก้ที่แอปพาไปได้ (หน้าระบบ หรือขอสิทธิ์) */
enum class ReadinessFix(val buttonThai: String) {
    EXACT_ALARM_SETTINGS("เปิดหน้าอนุญาตตั้งเวลาเตือน"),
    REQUEST_NOTIFICATIONS("อนุญาตการแจ้งเตือน"),
    FULL_SCREEN_SETTINGS("เปิดหน้าอนุญาตแสดงเต็มจอ"),
    SOUND_SETTINGS("เปิดหน้าตั้งค่าเสียง"),
    SECURITY_SETTINGS("เปิดหน้าตั้งค่าล็อกหน้าจอ"),
}

/** รายการตรวจ — เรียงตามลำดับความสำคัญ (ข้อแรกที่เจอแสดงในแถวความพร้อม) */
enum class ReadinessIssue(
    val isBlocking: Boolean,
    val causeThai: String,
    /** ข้อความเมื่อข้อนี้ผ่าน (หน้าคำแนะนำแสดงทุกข้อ) */
    val okThai: String,
    val howToFixThai: String,
    val fix: ReadinessFix?,
) {
    EXACT_ALARM_DENIED(
        isBlocking = true,
        causeThai = "เครื่องไม่อนุญาตให้ตั้งเวลาเตือน",
        okThai = "ตั้งเวลาเตือนได้",
        howToFixThai = "เปิด \"อนุญาตให้ตั้งนาฬิกาปลุกและการช่วยเตือน\" ของแอปปฏิทิน",
        fix = ReadinessFix.EXACT_ALARM_SETTINGS,
    ),
    NOTIFICATIONS_DENIED(
        isBlocking = true,
        causeThai = "ยังไม่อนุญาตการแจ้งเตือน",
        okThai = "อนุญาตการแจ้งเตือนแล้ว",
        howToFixThai = "อนุญาตให้แอปปฏิทินแจ้งเตือน การ์ดเตือนจึงขึ้นได้ตอนจอดับ",
        fix = ReadinessFix.REQUEST_NOTIFICATIONS,
    ),
    FULL_SCREEN_DENIED(
        isBlocking = true,
        causeThai = "ไม่อนุญาตให้แสดงการเตือนเต็มจอ",
        okThai = "แสดงการเตือนเต็มจอได้",
        howToFixThai = "เปิด \"อนุญาตการแจ้งเตือนแบบเต็มหน้าจอ\" ของแอปปฏิทิน",
        fix = ReadinessFix.FULL_SCREEN_SETTINGS,
    ),
    ALARM_VOLUME_ZERO(
        isBlocking = true,
        causeThai = "ปิดเสียงอยู่ จะไม่ได้ยินการเตือน",
        okThai = "เสียงนาฬิกาปลุกเปิดอยู่",
        howToFixThai = "เลื่อนแถบ \"ความดัง\" ในหน้าการเตือนขึ้น (เป็นเสียงนาฬิกาปลุกของเครื่อง)",
        fix = ReadinessFix.SOUND_SETTINGS,
    ),
    DND_BLOCKS_ALARMS(
        isBlocking = true,
        causeThai = "ห้ามรบกวนเปิดอยู่",
        okThai = "ห้ามรบกวนไม่ปิดเสียงปลุก",
        howToFixThai = "ปิดห้ามรบกวน หรือตั้งให้ห้ามรบกวนยังอนุญาตนาฬิกาปลุก",
        fix = ReadinessFix.SOUND_SETTINGS,
    ),
    SOUND_FAILED(
        isBlocking = true,
        causeThai = "เสียงเตือนครั้งล่าสุดเล่นไม่ได้",
        okThai = "เสียงเตือนเล่นได้",
        howToFixThai = "กด \"ลองฟัง\" ในหน้าการเตือน ถ้าได้ยินเสียง ข้อนี้จะหายเองหลังเตือนครั้งถัดไป",
        fix = null,
    ),
    DEVICE_LOCK_SECURE(
        isBlocking = false,
        causeThai = "เครื่องตั้งรหัสล็อกหน้าจอ",
        okThai = "ไม่ได้ตั้งรหัสล็อกหน้าจอ",
        howToFixThai = "รีบูตแล้วจะไม่เตือนจนกว่าจะปลดล็อก แนะนำไม่ตั้งรหัสล็อกเครื่อง",
        fix = ReadinessFix.SECURITY_SETTINGS,
    ),
}

/** ผลตรวจ: [blocking] ทำให้เป็น ✘ · [advisory] เป็นคำแนะนำ ยัง ✔ ได้ */
data class ReminderReadiness(
    val blocking: List<ReadinessIssue>,
    val advisory: List<ReadinessIssue>,
) {
    val isReady: Boolean get() = blocking.isEmpty()
    val firstBlocking: ReadinessIssue? get() = blocking.firstOrNull()

    companion object {
        val READY = ReminderReadiness(emptyList(), emptyList())
    }
}

enum class DeviceBrand {
    HUAWEI,
    AMAZON,
    OTHER,
    ;

    companion object {
        fun fromManufacturer(manufacturer: String?): DeviceBrand {
            val m = manufacturer.orEmpty().trim().lowercase()
            return when {
                m.startsWith("huawei") || m.startsWith("honor") -> HUAWEI
                m.startsWith("amazon") -> AMAZON
                else -> OTHER
            }
        }
    }
}

object ReminderReadinessEvaluator {

    fun evaluate(input: ReadinessInput): ReminderReadiness {
        val blocking = buildList {
            if (!input.canScheduleExactAlarms) add(ReadinessIssue.EXACT_ALARM_DENIED)
            if (!input.notificationsEnabled) add(ReadinessIssue.NOTIFICATIONS_DENIED)
            if (input.sdkInt >= API_FULL_SCREEN_PERMISSION && !input.canUseFullScreenIntent) {
                add(ReadinessIssue.FULL_SCREEN_DENIED)
            }
            if (input.alarmVolume <= 0) add(ReadinessIssue.ALARM_VOLUME_ZERO)
            if (dndBlocksAlarms(input.dndMode, input.dndPolicyAllowsAlarms)) add(ReadinessIssue.DND_BLOCKS_ALARMS)
            if (input.soundFailed) add(ReadinessIssue.SOUND_FAILED)
        }
        val advisory = buildList {
            if (input.deviceSecure) add(ReadinessIssue.DEVICE_LOCK_SECURE)
        }
        return ReminderReadiness(blocking, advisory)
    }

    /** ข้อที่ตรวจบนเครื่องนี้ (แจ้งเตือนตรวจทุก API, เต็มจอเฉพาะ API 34+, ล็อกหน้าจอแสดงเมื่อตั้งรหัสไว้) */
    fun applicableChecks(input: ReadinessInput): List<ReadinessIssue> = ReadinessIssue.entries.filter { issue ->
        when (issue) {
            ReadinessIssue.FULL_SCREEN_DENIED -> input.sdkInt >= API_FULL_SCREEN_PERMISSION
            ReadinessIssue.DEVICE_LOCK_SECURE -> input.deviceSecure
            else -> true
        }
    }

    /**
     * แจ้งเตือนใช้ได้ไหม (story 15a): เปิดทั้งแอป และหมวดการ์ดเตือนไม่ถูกปิด (importance NONE)
     * หมวดยังไม่ถูกสร้าง ([reminderChannelImportance] = null) = ถือว่าเปิด
     */
    fun notificationsUsable(appEnabled: Boolean, reminderChannelImportance: Int?): Boolean =
        appEnabled && reminderChannelImportance != IMPORTANCE_NONE

    /** ห้ามรบกวนปิดเสียงปลุก: เงียบทั้งหมด หรือ (เฉพาะสำคัญ และ policy ไม่มีนาฬิกาปลุก) */
    fun dndBlocksAlarms(mode: DndMode, policyAllowsAlarms: Boolean): Boolean = when (mode) {
        DndMode.TOTAL_SILENCE -> true
        DndMode.PRIORITY -> !policyAllowsAlarms
        DndMode.OFF, DndMode.ALARMS_ONLY -> false
    }

    /** คำแนะนำต่อยี่ห้อเครื่อง (ตาม `Build.MANUFACTURER`) — ข้อความเท่านั้น ไม่ขอสิทธิ์อะไรอัตโนมัติ */
    fun adviceFor(manufacturer: String?): List<String> = when (DeviceBrand.fromManufacturer(manufacturer)) {
        DeviceBrand.HUAWEI -> listOf(
            "การตั้งค่า → แบตเตอรี่ → การจัดการแอปเปิดใช้งาน → ปฏิทิน: ปิด \"จัดการโดยอัตโนมัติ\" แล้วเลือก \"จัดการด้วยตนเอง\" เปิดให้ครบทั้งสามข้อ",
            "เสียงนาฬิกาปลุก: การตั้งค่า → เสียงและการสั่น → ปรับ \"นาฬิกาปลุก\" ให้ได้ยินชัด (หรือใช้แถบ \"ความดัง\" ในหน้าการเตือน)",
            "ห้ามรบกวน: การตั้งค่า → เสียงและการสั่น → ห้ามรบกวน → ปิด หรืออนุญาตนาฬิกาปลุก",
        )
        DeviceBrand.AMAZON -> listOf(
            "เสียงนาฬิกาปลุกปรับที่ การตั้งค่า → เสียงและการแจ้งเตือน → \"เสียงนาฬิกาปลุก\" ไม่ใช่ปุ่มข้างเครื่อง (ปุ่มข้างเครื่องปรับแค่เสียงสื่อ) หรือใช้แถบ \"ความดัง\" ในหน้าการเตือน",
            "ห้ามรบกวน: การตั้งค่า → เสียงและการแจ้งเตือน → ห้ามรบกวน → ปิด หรืออนุญาตนาฬิกาปลุก",
        )
        DeviceBrand.OTHER -> listOf(
            "ปรับ \"เสียงนาฬิกาปลุก\" ในการตั้งค่าเสียงของเครื่องให้ได้ยินชัด (หรือใช้แถบ \"ความดัง\" ในหน้าการเตือน)",
            "ถ้าเครื่องมีการประหยัดแบตเตอรี่สำหรับแอป ให้ยกเว้นแอปปฏิทิน เพื่อให้เตือนตรงเวลา",
            "ห้ามรบกวน: ปิด หรือตั้งให้อนุญาตนาฬิกาปลุก",
        )
    }

    /** = `NotificationManager.IMPORTANCE_NONE` (เก็บเป็นค่าคงที่เพื่อให้ทดสอบบน JVM ได้) */
    internal const val IMPORTANCE_NONE = 0
    internal const val API_FULL_SCREEN_PERMISSION = 34
}
