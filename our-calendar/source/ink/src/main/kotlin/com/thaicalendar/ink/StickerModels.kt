package com.thaicalendar.ink

import java.time.LocalDate

const val CUSTOM_STICKER_PREFIX: String = "custom:"
const val CUSTOM_STICKER_MAX_LABEL_LENGTH: Int = 20

val UUID_LOWERCASE_REGEX: Regex =
    Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

fun customStickerTypeId(customId: String): String = "$CUSTOM_STICKER_PREFIX$customId"

/**
 * Returns the lowercase UUID portion if [stickerType] is `"custom:<lowercase-uuid>"`,
 * otherwise `null`.
 */
fun extractCustomStickerId(stickerType: String): String? {
    if (!stickerType.startsWith(CUSTOM_STICKER_PREFIX)) return null
    val rawId = stickerType.removePrefix(CUSTOM_STICKER_PREFIX)
    return if (UUID_LOWERCASE_REGEX.matches(rawId)) rawId else null
}

fun isValidStickerTypeForV1(stickerType: String): Boolean =
    StickerType.fromId(stickerType) != null || extractCustomStickerId(stickerType) != null

/**
 * Categories for built-in sticker templates (117 total across 9 categories).
 */
enum class StickerCategory(
    val id: String,
    val labelThai: String,
) {
    HEALTH("health", "สุขภาพ & ยา"),
    BILLS("bills", "บิล & การเงิน"),
    HOME_CAR("home_car", "บ้าน & รถ"),
    MERIT_FAMILY("merit_family", "ทำบุญ & ครอบครัว"),
    OTHER("other", "อื่นๆ & สัตว์เลี้ยง"),
    SHOPPING_FOOD("shopping_food", "ช้อปปิ้ง & อาหาร"),
    WORK_OFFICE("work_office", "งาน & ประชุม"),
    SPORTS_FITNESS("sports_fitness", "กีฬา & ออกกำลัง"),
    HOBBY_LEARNING("hobby_learning", "เรียนเสริม & งานอดิเรก"),
}

/**
 * Standard built-in sticker types for v1 (117 total).
 * The original 36 types remain at ordinal 0..35 to preserve canonical ordering compatibility
 * with existing Room data, `sticker_rules`, and Backup JSON.
 */
enum class StickerType(
    val id: String,
    val labelThai: String,
    val shortLabelThai: String,
    val category: StickerCategory,
) {
    // Original 6 types (ordinal 0..5)
    DOCTOR("doctor", "หาหมอ", "หาหมอ", StickerCategory.HEALTH),
    MEDICINE("medicine", "กินยา", "กินยา", StickerCategory.HEALTH),
    ALMS("alms", "ใส่บาตร", "ใส่บาตร", StickerCategory.MERIT_FAMILY),
    ELECTRIC_BILL("electric_bill", "จ่ายค่าไฟ", "ค่าไฟ", StickerCategory.BILLS),
    WATER_BILL("water_bill", "จ่ายค่าน้ำ", "ค่าน้ำ", StickerCategory.BILLS),
    GENERAL_BILL("general_bill", "จ่ายบิล", "จ่ายบิล", StickerCategory.BILLS),

    // Health & Medicine (+7 -> 9 total)
    BLOOD_TEST("blood_test", "เจาะเลือด", "เจาะเลือด", StickerCategory.HEALTH),
    VACCINE("vaccine", "ฉีดวัคซีน", "วัคซีน", StickerCategory.HEALTH),
    DENTIST("dentist", "ทำฟัน", "ทำฟัน", StickerCategory.HEALTH),
    PHYSIO("physio", "กายภาพ", "กายภาพ", StickerCategory.HEALTH),
    PICKUP_MEDICINE("pickup_medicine", "รับยา", "รับยา", StickerCategory.HEALTH),
    HEALTH_CHECK("health_check", "ตรวจสุขภาพ", "ตรวจ", StickerCategory.HEALTH),
    EXERCISE("exercise", "ออกกำลังกาย", "ออกกำลัง", StickerCategory.HEALTH),

    // Bills & Finance (+7 -> 10 total)
    INTERNET_BILL("internet_bill", "ค่าเน็ต", "ค่าเน็ต", StickerCategory.BILLS),
    GAS_BILL("gas_bill", "ค่าแก๊ส", "ค่าแก๊ส", StickerCategory.BILLS),
    RENT_FEE("rent_fee", "ค่าเช่า", "ค่าเช่า", StickerCategory.BILLS),
    CREDIT_BILL("credit_bill", "ค่าบัตร", "ค่าบัตร", StickerCategory.BILLS),
    INSURANCE_TAX("insurance_tax", "ต่อประกัน", "ประกัน", StickerCategory.BILLS),
    INCOME("income", "เงินออก", "เงินออก", StickerCategory.BILLS),
    TRANSFER_SAVE("transfer_save", "โอนเงิน", "โอนเงิน", StickerCategory.BILLS),

    // Home & Car (+6 -> 6 total)
    TRASH("trash", "ทิ้งขยะ", "ทิ้งขยะ", StickerCategory.HOME_CAR),
    HOME_REPAIR("home_repair", "ล้างแอร์", "ล้างแอร์", StickerCategory.HOME_CAR),
    WATER_PLANTS("water_plants", "รดน้ำต้นไม้", "รดน้ำ", StickerCategory.HOME_CAR),
    LAUNDRY("laundry", "ซักผ้า", "ซักผ้า", StickerCategory.HOME_CAR),
    REFUEL("refuel", "เติมน้ำมัน", "น้ำมัน", StickerCategory.HOME_CAR),
    CAR_SERVICE("car_service", "เช็ครถ", "เช็ครถ", StickerCategory.HOME_CAR),

    // Merit & Family (+7 -> 8 total)
    BIRTHDAY("birthday", "วันเกิด", "วันเกิด", StickerCategory.MERIT_FAMILY),
    MERIT("merit", "ทำบุญ", "ทำบุญ", StickerCategory.MERIT_FAMILY),
    PRAY("pray", "ไหว้พระ", "ไหว้พระ", StickerCategory.MERIT_FAMILY),
    FAMILY_VISIT("family_visit", "ลูกหลานมา", "ลูกหลาน", StickerCategory.MERIT_FAMILY),
    ANNIVERSARY("anniversary", "ครบรอบ", "ครบรอบ", StickerCategory.MERIT_FAMILY),
    TRAVEL("travel", "เดินทาง", "เดินทาง", StickerCategory.MERIT_FAMILY),
    MEETING("meeting", "นัดหมาย", "นัดหมาย", StickerCategory.MERIT_FAMILY),

    // Other & Pets (+3 -> 3 total)
    PARCEL("parcel", "รับพัสดุ", "พัสดุ", StickerCategory.OTHER),
    PET("pet", "สัตว์เลี้ยง", "สัตว์", StickerCategory.OTHER),
    IMPORTANT("important", "สำคัญ", "สำคัญ", StickerCategory.OTHER),

    // --- Story 23 additions (ordinal 36..116, +81 -> 117 total) ---

    // Shopping & Food (+6 -> 6 total)
    GROCERY_MARKET("grocery_market", "จ่ายตลาด", "จ่ายตลาด", StickerCategory.SHOPPING_FOOD),
    FLEA_MARKET("flea_market", "ตลาดนัด", "ตลาดนัด", StickerCategory.SHOPPING_FOOD),
    BUY_SUPPLIES("buy_supplies", "ซื้อของใช้", "ซื้อของ", StickerCategory.SHOPPING_FOOD),
    COOK_MEAL("cook_meal", "ทำกับข้าว", "ทำกับข้าว", StickerCategory.SHOPPING_FOOD),
    EAT_OUT("eat_out", "กินข้าวนอกบ้าน", "กินนอกบ้าน", StickerCategory.SHOPPING_FOOD),
    ORDER_WATER("order_water", "สั่งน้ำดื่ม", "สั่งน้ำ", StickerCategory.SHOPPING_FOOD),

    // Health & Medicine (+8 -> 17 total)
    EYE_EXAM("eye_exam", "ตรวจตา", "ตรวจตา", StickerCategory.HEALTH),
    BLOOD_SUGAR("blood_sugar", "ตรวจน้ำตาล", "น้ำตาล", StickerCategory.HEALTH),
    BLOOD_PRESSURE("blood_pressure", "วัดความดัน", "ความดัน", StickerCategory.HEALTH),
    FASTING("fasting", "งดอาหาร", "งดอาหาร", StickerCategory.HEALTH),
    THAI_MASSAGE("thai_massage", "นวดแผนไทย", "นวด", StickerCategory.HEALTH),
    WOUND_CARE("wound_care", "ทำแผล", "ทำแผล", StickerCategory.HEALTH),
    BUY_MEDICINE("buy_medicine", "ซื้อยา", "ซื้อยา", StickerCategory.HEALTH),
    HAIRCUT("haircut", "ตัดผม", "ตัดผม", StickerCategory.HEALTH),

    // Bills & Finance (+8 -> 18 total)
    PHONE_BILL("phone_bill", "ค่ามือถือ", "ค่ามือถือ", StickerCategory.BILLS),
    COMMON_FEE("common_fee", "ค่าส่วนกลาง", "ส่วนกลาง", StickerCategory.BILLS),
    INSTALLMENT("installment", "ค่าผ่อน", "ค่าผ่อน", StickerCategory.BILLS),
    PAY_TAX("pay_tax", "จ่ายภาษี", "จ่ายภาษี", StickerCategory.BILLS),
    VEHICLE_REG("vehicle_reg", "ต่อทะเบียน", "ต่อทะเบียน", StickerCategory.BILLS),
    ELDERLY_ALLOWANCE("elderly_allowance", "เงินผู้สูงอายุ", "เบี้ยผู้สูงอายุ", StickerCategory.BILLS),
    PENSION("pension", "เงินบำนาญ", "เงินบำนาญ", StickerCategory.BILLS),
    GO_BANK("go_bank", "ไปธนาคาร", "ธนาคาร", StickerCategory.BILLS),

    // Home & Car (+8 -> 14 total)
    CLEAN_HOME("clean_home", "ทำความสะอาด", "ทำความสะอาด", StickerCategory.HOME_CAR),
    CHANGE_BEDDING("change_bedding", "เปลี่ยนผ้าปู", "เปลี่ยนผ้าปู", StickerCategory.HOME_CAR),
    CHANGE_FILTER("change_filter", "เปลี่ยนไส้กรอง", "ไส้กรอง", StickerCategory.HOME_CAR),
    GARDENING("gardening", "ทำสวน", "ทำสวน", StickerCategory.HOME_CAR),
    PEST_CONTROL("pest_control", "ฉีดปลวก", "ฉีดปลวก", StickerCategory.HOME_CAR),
    TECHNICIAN_REPAIR("technician_repair", "ช่างมาซ่อม", "ช่างมาซ่อม", StickerCategory.HOME_CAR),
    CAR_WASH("car_wash", "ล้างรถ", "ล้างรถ", StickerCategory.HOME_CAR),
    REPLACE_GAS_TANK("replace_gas_tank", "เปลี่ยนถังแก๊ส", "ถังแก๊ส", StickerCategory.HOME_CAR),

    // Merit & Family (+11 -> 19 total)
    GO_TEMPLE("go_temple", "ไปวัด", "ไปวัด", StickerCategory.MERIT_FAMILY),
    CANDLE_PROCESSION("candle_procession", "เวียนเทียน", "เวียนเทียน", StickerCategory.MERIT_FAMILY),
    VISIT_RELATIVES("visit_relatives", "เยี่ยมญาติ", "เยี่ยมญาติ", StickerCategory.MERIT_FAMILY),
    ORDINATION("ordination", "งานบวช", "งานบวช", StickerCategory.MERIT_FAMILY),
    WEDDING("wedding", "งานแต่ง", "งานแต่ง", StickerCategory.MERIT_FAMILY),
    FUNERAL("funeral", "งานศพ", "งานศพ", StickerCategory.MERIT_FAMILY),
    PARTY_BANQUET("party_banquet", "งานเลี้ยง", "งานเลี้ยง", StickerCategory.MERIT_FAMILY),
    FAMILY_DINNER("family_dinner", "กินข้าวครอบครัว", "กินข้าวบ้าน", StickerCategory.MERIT_FAMILY),
    GRANDCHILD_PICKUP("grandchild_pickup", "รับส่งหลาน", "รับส่งหลาน", StickerCategory.MERIT_FAMILY),
    VISIT_PATIENT("visit_patient", "เยี่ยมคนป่วย", "เยี่ยมป่วย", StickerCategory.MERIT_FAMILY),
    AIRPORT("airport", "ไปสนามบิน", "สนามบิน", StickerCategory.MERIT_FAMILY),

    // Work & Office (+11 -> 11 total)
    WORK("work", "ทำงาน", "ทำงาน", StickerCategory.WORK_OFFICE),
    WFH("wfh", "ทำงานที่บ้าน", "WFH", StickerCategory.WORK_OFFICE),
    WORK_MEETING("work_meeting", "ประชุม", "ประชุม", StickerCategory.WORK_OFFICE),
    CLIENT_VISIT("client_visit", "นัดลูกค้า", "นัดลูกค้า", StickerCategory.WORK_OFFICE),
    TRAINING("training", "อบรม", "อบรม", StickerCategory.WORK_OFFICE),
    SITE_VISIT("site_visit", "ดูงาน", "ดูงาน", StickerCategory.WORK_OFFICE),
    SUBMIT_WORK("submit_work", "ส่งงาน", "ส่งงาน", StickerCategory.WORK_OFFICE),
    EXAM("exam", "สอบ", "สอบ", StickerCategory.WORK_OFFICE),
    DUTY_SHIFT("duty_shift", "เข้าเวร", "เข้าเวร", StickerCategory.WORK_OFFICE),
    OVERTIME("overtime", "ทำโอที", "โอที", StickerCategory.WORK_OFFICE),
    DAY_OFF("day_off", "ลางาน", "ลางาน", StickerCategory.WORK_OFFICE),

    // Sports & Fitness (+11 -> 11 total)
    RUNNING("running", "วิ่ง", "วิ่ง", StickerCategory.SPORTS_FITNESS),
    SWIMMING("swimming", "ว่ายน้ำ", "ว่ายน้ำ", StickerCategory.SPORTS_FITNESS),
    FOOTBALL("football", "เตะบอล", "เตะบอล", StickerCategory.SPORTS_FITNESS),
    BADMINTON("badminton", "ตีแบด", "ตีแบด", StickerCategory.SPORTS_FITNESS),
    CYCLING("cycling", "ปั่นจักรยาน", "จักรยาน", StickerCategory.SPORTS_FITNESS),
    WALKING("walking", "เดินออกกำลัง", "เดินออกกำลัง", StickerCategory.SPORTS_FITNESS),
    YOGA("yoga", "โยคะ", "โยคะ", StickerCategory.SPORTS_FITNESS),
    FITNESS("fitness", "ฟิตเนส", "ฟิตเนส", StickerCategory.SPORTS_FITNESS),
    GOLF("golf", "ตีกอล์ฟ", "ตีกอล์ฟ", StickerCategory.SPORTS_FITNESS),
    TAI_CHI("tai_chi", "รำไทเก๊ก", "ไทเก๊ก", StickerCategory.SPORTS_FITNESS),
    SPORTS_MATCH("sports_match", "แข่งกีฬา", "แข่งกีฬา", StickerCategory.SPORTS_FITNESS),

    // Hobby & Learning (+12 -> 12 total)
    SINGING_CLASS("singing_class", "เรียนร้องเพลง", "ร้องเพลง", StickerCategory.HOBBY_LEARNING),
    MUSIC_CLASS("music_class", "เรียนดนตรี", "ดนตรี", StickerCategory.HOBBY_LEARNING),
    TUTORING("tutoring", "เรียนพิเศษ", "เรียนพิเศษ", StickerCategory.HOBBY_LEARNING),
    LANGUAGE_CLASS("language_class", "เรียนภาษา", "เรียนภาษา", StickerCategory.HOBBY_LEARNING),
    ART_CLASS("art_class", "เรียนศิลปะ", "ศิลปะ", StickerCategory.HOBBY_LEARNING),
    COOKING_CLASS("cooking_class", "เรียนทำอาหาร", "ทำอาหาร", StickerCategory.HOBBY_LEARNING),
    DANCE_CLASS("dance_class", "เรียนเต้น", "เรียนเต้น", StickerCategory.HOBBY_LEARNING),
    MOVIE_CONCERT("movie_concert", "ดูหนัง", "ดูหนัง", StickerCategory.HOBBY_LEARNING),
    READING("reading", "อ่านหนังสือ", "อ่านหนังสือ", StickerCategory.HOBBY_LEARNING),
    PHOTOGRAPHY("photography", "ถ่ายรูป", "ถ่ายรูป", StickerCategory.HOBBY_LEARNING),
    VOLUNTEER("volunteer", "กิจกรรมอาสา", "อาสา", StickerCategory.HOBBY_LEARNING),
    CLUB("club", "ชมรม", "ชมรม", StickerCategory.HOBBY_LEARNING),

    // Other & Pets (+6 -> 9 total)
    PET_VET("pet_vet", "พาสัตว์หาหมอ", "สัตว์หาหมอ", StickerCategory.OTHER),
    PET_GROOM("pet_groom", "อาบน้ำสัตว์", "อาบน้ำสัตว์", StickerCategory.OTHER),
    PET_FOOD("pet_food", "ซื้ออาหารสัตว์", "อาหารสัตว์", StickerCategory.OTHER),
    SEND_PARCEL("send_parcel", "ส่งพัสดุ", "ส่งพัสดุ", StickerCategory.OTHER),
    RENEW_ID("renew_id", "ต่อบัตร", "ต่อบัตร", StickerCategory.OTHER),
    UTILITY_OUTAGE("utility_outage", "งดน้ำงดไฟ", "งดน้ำงดไฟ", StickerCategory.OTHER),
    ;

    companion object {
        private val byIdMap: Map<String, StickerType> = entries.associateBy { it.id }
        private val byCategoryMap: Map<StickerCategory, List<StickerType>> = entries.groupBy { it.category }

        fun fromId(id: String): StickerType? = byIdMap[id]

        fun byCategory(category: StickerCategory): List<StickerType> = byCategoryMap[category].orEmpty()
    }
}

/**
 * Recurrence mode for a [StickerRule] in v1.
 */
enum class StickerRecurrence(val code: Int) {
    NONE(0),
    MONTHLY(1),
    YEARLY(2),
    ;

    companion object {
        fun fromCode(code: Int): StickerRecurrence? = entries.firstOrNull { it.code == code }
    }
}

/**
 * User-defined custom sticker definition (`custom_stickers`, Room v4).
 *
 * Soft-deleted definitions keep `deletedAt != null` so historical placements continue
 * rendering their label, icon, and colors on previously stamped dates.
 */
data class CustomSticker(
    val id: String,
    val v: Int = InkFormat.CURRENT_VERSION,
    val label: String,
    val iconKey: String,
    val colorKey: String,
    val deletedAt: Long? = null,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    init {
        require(UUID_LOWERCASE_REGEX.matches(id)) { "custom sticker id must be a lowercase UUID, got '$id'" }
        require(v >= 1) { "custom sticker version v must be >= 1, got $v" }
        val trimmed = label.trim()
        require(trimmed.isNotEmpty()) { "custom sticker label must not be blank" }
        if (v == InkFormat.CURRENT_VERSION) {
            require(trimmed.length <= CUSTOM_STICKER_MAX_LABEL_LENGTH) {
                "custom sticker label must be <= $CUSTOM_STICKER_MAX_LABEL_LENGTH characters, got ${trimmed.length}"
            }
        }
        require(iconKey.isNotBlank()) { "custom sticker iconKey must not be blank" }
        require(colorKey.isNotBlank()) { "custom sticker colorKey must not be blank" }
        require(deletedAt == null || deletedAt >= 0L) { "custom sticker deletedAt must be >= 0, got $deletedAt" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
    }

    val isDeleted: Boolean get() = deletedAt != null
    val stickerTypeId: String get() = customStickerTypeId(id)
}

/**
 * Preserves custom sticker definitions whose row version [v] is newer than [InkFormat.CURRENT_VERSION]
 * so future-version rows survive local storage and backup export without data loss.
 */
data class RawCustomSticker(
    val id: String,
    val v: Int,
    val label: String,
    val iconKey: String,
    val colorKey: String,
    val deletedAt: Long? = null,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "custom sticker id must not be blank" }
        require(v > InkFormat.CURRENT_VERSION) {
            "RawCustomSticker is only for future versions (v > ${InkFormat.CURRENT_VERSION}), got $v"
        }
        require(label.isNotBlank()) { "custom sticker label must not be blank" }
        require(iconKey.isNotBlank()) { "custom sticker iconKey must not be blank" }
        require(colorKey.isNotBlank()) { "custom sticker colorKey must not be blank" }
        require(deletedAt == null || deletedAt >= 0L) { "custom sticker deletedAt must be >= 0, got $deletedAt" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
    }
}

/**
 * Immutable append-only sticker placement rule (`sticker_rules`).
 */
data class StickerRule(
    val id: String,
    val v: Int = InkFormat.CURRENT_VERSION,
    val stickerType: String,
    val anchorDate: String,
    val recurrence: Int,
    val remind: Int,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    val parsedAnchorDate: LocalDate

    init {
        require(id.isNotBlank()) { "sticker rule id must not be blank" }
        require(v >= 1) { "sticker rule version v must be >= 1, got $v" }
        require(stickerType.isNotBlank()) { "stickerType must not be blank" }
        parsedAnchorDate = parseValidIsoDate(anchorDate, "anchorDate")
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
        if (v == InkFormat.CURRENT_VERSION) {
            require(isValidStickerTypeForV1(stickerType)) { "unknown v1 stickerType: '$stickerType'" }
            require(StickerRecurrence.fromCode(recurrence) != null) { "unknown v1 recurrence code: $recurrence" }
            require(remind == 0 || remind == 1) { "v1 remind must be 0 or 1, got $remind" }
        }
    }

    constructor(
        id: String,
        type: StickerType,
        anchorDate: String,
        recurrence: StickerRecurrence = StickerRecurrence.NONE,
        remind: Boolean = true,
        author: String? = null,
        deviceId: String,
        createdAt: Long,
        seq: Long = 0L,
    ) : this(
        id = id,
        v = InkFormat.CURRENT_VERSION,
        stickerType = type.id,
        anchorDate = anchorDate,
        recurrence = recurrence.code,
        remind = if (remind) 1 else 0,
        author = author,
        deviceId = deviceId,
        createdAt = createdAt,
        seq = seq,
    )

    val type: StickerType? get() = StickerType.fromId(stickerType)
    val customStickerId: String? get() = extractCustomStickerId(stickerType)
    val recurrenceType: StickerRecurrence? get() = StickerRecurrence.fromCode(recurrence)
    val defaultRemindEnabled: Boolean get() = remind == 1

    companion object {
        internal val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

        internal fun parseValidIsoDate(value: String, fieldName: String): LocalDate {
            require(ISO_DATE_REGEX.matches(value)) { "$fieldName must be YYYY-MM-DD, got '$value'" }
            return try {
                LocalDate.parse(value)
            } catch (e: java.time.format.DateTimeParseException) {
                throw IllegalArgumentException("Invalid calendar date for $fieldName: '$value'", e)
            }
        }
    }
}

/**
 * Preserves sticker rules whose row version [v] is newer than [InkFormat.CURRENT_VERSION]
 * so future-version rows survive local storage and backup export without data loss.
 */
data class RawStickerRule(
    val id: String,
    val v: Int,
    val stickerType: String,
    val anchorDate: String,
    val recurrence: Int,
    val remind: Int,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "sticker rule id must not be blank" }
        require(v > InkFormat.CURRENT_VERSION) {
            "RawStickerRule is only for future versions (v > ${InkFormat.CURRENT_VERSION}), got $v"
        }
        require(stickerType.isNotBlank()) { "stickerType must not be blank" }
        StickerRule.parseValidIsoDate(anchorDate, "anchorDate")
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
    }
}

/**
 * Append-only sticker modification event (`sticker_events`).
 *
 * - [KIND_SKIP_DATE] (1): hides [ruleId] on [effectiveDate] only (`targetId == ruleId`).
 * - [KIND_STOP_FROM] (2): stops displaying [ruleId] from [effectiveDate] inclusive (`targetId == ruleId`).
 * - [KIND_RESTORE] (3): cancels a prior event whose `id == targetId` (`effectiveDate == null`).
 * - [KIND_REMIND_OFF] (4): disables reminder for [ruleId] (`targetId == ruleId`, `effectiveDate == null`).
 * - [KIND_REMIND_ON] (5): enables reminder for [ruleId] (`targetId == ruleId`, `effectiveDate == null`).
 */
data class StickerEvent(
    val id: String,
    val v: Int = InkFormat.CURRENT_VERSION,
    val ruleId: String,
    val kind: Int,
    val targetId: String = ruleId,
    val effectiveDate: String? = null,
    val actionId: String,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    val parsedEffectiveDate: LocalDate?

    init {
        require(id.isNotBlank()) { "sticker event id must not be blank" }
        require(v >= 1) { "sticker event version v must be >= 1, got $v" }
        require(ruleId.isNotBlank()) { "ruleId must not be blank" }
        require(targetId.isNotBlank()) { "targetId must not be blank" }
        require(actionId.isNotBlank()) { "actionId must not be blank" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
        parsedEffectiveDate = if (effectiveDate != null) {
            StickerRule.parseValidIsoDate(effectiveDate, "effectiveDate")
        } else {
            null
        }
        if (v == InkFormat.CURRENT_VERSION) {
            require(kind in KIND_SKIP_DATE..KIND_REMIND_ON) {
                "unknown v1 sticker event kind: $kind"
            }
            when (kind) {
                KIND_SKIP_DATE, KIND_STOP_FROM -> {
                    require(effectiveDate != null) { "effectiveDate is required for kind=$kind" }
                    require(targetId == ruleId) { "targetId must equal ruleId for kind=$kind" }
                }
                KIND_RESTORE -> {
                    require(effectiveDate == null) { "effectiveDate must be null for kind=KIND_RESTORE" }
                }
                KIND_REMIND_OFF, KIND_REMIND_ON -> {
                    require(effectiveDate == null) { "effectiveDate must be null for kind=$kind" }
                    require(targetId == ruleId) { "targetId must equal ruleId for kind=$kind" }
                }
            }
        }
    }

    companion object {
        const val KIND_SKIP_DATE: Int = 1
        const val KIND_STOP_FROM: Int = 2
        const val KIND_RESTORE: Int = 3
        const val KIND_REMIND_OFF: Int = 4
        const val KIND_REMIND_ON: Int = 5
    }
}

/**
 * Deduplicated sticker displayed on a specific calendar date (at most 1 per [stickerTypeId],
 * ordered by built-in [StickerType.ordinal] first, then custom [stickerTypeId] ascending).
 */
data class ResolvedSticker(
    val stickerTypeId: String,
    val type: StickerType?,
    val labelThai: String,
    val shortLabelThai: String,
    val iconKey: String?,
    val colorKey: String?,
    val recurrence: StickerRecurrence,
    val isRemindEnabled: Boolean,
    val anchorDate: LocalDate,
    val backingRuleIds: List<String>,
) {
    constructor(
        type: StickerType,
        recurrence: StickerRecurrence,
        isRemindEnabled: Boolean,
        anchorDate: LocalDate,
        backingRuleIds: List<String>,
    ) : this(
        stickerTypeId = type.id,
        type = type,
        labelThai = type.labelThai,
        shortLabelThai = type.shortLabelThai,
        iconKey = null,
        colorKey = null,
        recurrence = recurrence,
        isRemindEnabled = isRemindEnabled,
        anchorDate = anchorDate,
        backingRuleIds = backingRuleIds,
    )

    val isCustom: Boolean get() = type == null
    val customStickerId: String? get() = extractCustomStickerId(stickerTypeId)
}
