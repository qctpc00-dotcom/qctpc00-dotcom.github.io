package com.thaicalendar.holidays

import com.thaicalendar.calendar.ThaiLunarDataStatus
import com.thaicalendar.calendar.ThaiLunarYearType
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.calendar.ThaiYearTypeTable
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** ข้อผิดพลาดเมื่อไฟล์ JSON ผิดรูปแบบ, schemaVersion ไม่รองรับ, หรือไม่ผ่านการตรวจสอบข้อมูล */
class HolidayJsonException(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

/**
 * ตัวแปลงและตรวจสอบ JSON (schemaVersion = 1) ด้วย [Json.parseToJsonElement]
 * ตรวจความถูกต้องเข้มงวดทุกฟิลด์ก่อนอนุญาตให้นำไปใช้งานหรือบันทึกลงแคช
 */
object HolidayJsonCodec {
    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    private val BE_YEAR_REGEX = Regex("""^\d{4}$""")
    private const val MIN_BE_YEAR = 2400
    private const val MAX_BE_YEAR = 3000

    fun decodeCatalog(rawJson: String): HolidayCatalog {
        if (rawJson.indexOf('\uFFFD') >= 0) {
            throw HolidayJsonException("Catalog JSON contains replacement character U+FFFD (invalid UTF-8)")
        }
        val root = parseRootObject(rawJson, "catalog")
        val schemaVersion = root.requireStrictInt("schemaVersion")
        if (schemaVersion != HolidayCatalog.CURRENT_SCHEMA_VERSION) {
            throw HolidayJsonException(
                "Unsupported schemaVersion: $schemaVersion (expected ${HolidayCatalog.CURRENT_SCHEMA_VERSION})",
            )
        }
        val dataVersion = root.requireStrictLong("dataVersion")
        if (dataVersion <= 0L) {
            throw HolidayJsonException("dataVersion must be positive, got $dataVersion")
        }
        val updatedAt = parseStrictIsoDate(root.requireStrictString("updatedAt"), "updatedAt")

        val yearsObj = root.requireObject("years")
        val years = LinkedHashMap<Int, HolidayYearCoverage>(yearsObj.size)
        for ((yearKey, yearVal) in yearsObj) {
            if (!BE_YEAR_REGEX.matches(yearKey)) {
                throw HolidayJsonException("Invalid BE year key in 'years': '$yearKey'")
            }
            val beYear = yearKey.toInt()
            if (beYear !in MIN_BE_YEAR..MAX_BE_YEAR) {
                throw HolidayJsonException("BE year out of valid range ($MIN_BE_YEAR..$MAX_BE_YEAR): $beYear")
            }
            val obj = yearVal as? JsonObject
                ?: throw HolidayJsonException("years['$yearKey'] must be a JSON object")
            val statusStr = obj.requireStrictString("status", context = "years['$yearKey']")
            val status = when (statusStr) {
                "complete" -> HolidayYearStatus.COMPLETE
                "partial" -> HolidayYearStatus.PARTIAL
                "missing" -> HolidayYearStatus.MISSING
                else -> throw HolidayJsonException(
                    "Invalid year status '$statusStr' in years['$yearKey'] (expected 'complete', 'partial', or 'missing')",
                )
            }
            val note = obj.optionalStrictString("note", context = "years['$yearKey']")
            years[beYear] = HolidayYearCoverage(beYear = beYear, status = status, note = note)
        }

        val holidaysArr = root.requireArray("holidays")
        val seenDates = HashSet<LocalDate>(holidaysArr.size)
        val holidays = ArrayList<HolidayEntry>(holidaysArr.size)
        val holidayCountByBeYear = HashMap<Int, Int>()
        for ((index, element) in holidaysArr.withIndex()) {
            val ctx = "holidays[$index]"
            val obj = element as? JsonObject
                ?: throw HolidayJsonException("$ctx must be a JSON object")
            val date = parseStrictIsoDate(obj.requireStrictString("date", context = ctx), "$ctx.date")
            if (!seenDates.add(date)) {
                throw HolidayJsonException("Duplicate holiday date: $date")
            }
            val name = obj.requireStrictString("name", context = ctx).trim()
            if (name.isEmpty()) {
                throw HolidayJsonException("$ctx.name must not be blank")
            }
            val gov = obj.requireStrictBoolean("gov", context = ctx)
            val bank = obj.requireStrictBoolean("bank", context = ctx)
            if (!gov && !bank) {
                throw HolidayJsonException("$ctx must have at least one of gov=true or bank=true (date=$date)")
            }
            val substitute = obj.optionalStrictBoolean("substitute", context = ctx) ?: false

            val holidayBeYear = date.year + 543
            val yearCoverage = years[holidayBeYear]
            if (yearCoverage == null || yearCoverage.status == HolidayYearStatus.MISSING) {
                throw HolidayJsonException(
                    "$ctx date $date (BE $holidayBeYear) is not declared as complete/partial in 'years'",
                )
            }
            holidayCountByBeYear[holidayBeYear] = (holidayCountByBeYear[holidayBeYear] ?: 0) + 1
            holidays.add(
                HolidayEntry(
                    date = date,
                    name = name,
                    gov = gov,
                    bank = bank,
                    substitute = substitute,
                ),
            )
        }

        for ((beYear, coverage) in years) {
            if (coverage.status != HolidayYearStatus.MISSING && (holidayCountByBeYear[beYear] ?: 0) == 0) {
                throw HolidayJsonException(
                    "years['$beYear'] is declared as ${coverage.status} but contains 0 holidays",
                )
            }
        }

        val lunarElement = root["thaiLunarYearTypes"]
        val thaiLunarYearTypes = if (lunarElement == null || lunarElement is JsonNull) {
            emptyList()
        } else {
            val lunarArr = lunarElement as? JsonArray
                ?: throw HolidayJsonException("'thaiLunarYearTypes' must be a JSON array")
            val seenBeYears = HashSet<Int>(lunarArr.size)
            val entries = ArrayList<ThaiYearTypeEntry>(lunarArr.size)
            for ((index, element) in lunarArr.withIndex()) {
                val ctx = "thaiLunarYearTypes[$index]"
                val obj = element as? JsonObject
                    ?: throw HolidayJsonException("$ctx must be a JSON object")
                val beYear = obj.requireStrictInt("beYear", context = ctx)
                if (beYear < ThaiYearTypeTable.FIRST_BE_YEAR || beYear > MAX_BE_YEAR) {
                    throw HolidayJsonException(
                        "$ctx.beYear out of valid range (${ThaiYearTypeTable.FIRST_BE_YEAR}..$MAX_BE_YEAR): $beYear",
                    )
                }
                if (!seenBeYears.add(beYear)) {
                    throw HolidayJsonException("Duplicate beYear in thaiLunarYearTypes: $beYear")
                }
                val typeStr = obj.requireStrictString("type", context = ctx)
                val type = when (typeStr) {
                    "NORMAL" -> ThaiLunarYearType.NORMAL
                    "ATHIKAWAN" -> ThaiLunarYearType.ATHIKAWAN
                    "ATHIKAMAT" -> ThaiLunarYearType.ATHIKAMAT
                    else -> throw HolidayJsonException(
                        "Invalid $ctx.type '$typeStr' (expected NORMAL, ATHIKAWAN, or ATHIKAMAT)",
                    )
                }
                val statusStr = obj.requireStrictString("status", context = ctx)
                val status = when (statusStr) {
                    "ANNOUNCED" -> ThaiLunarDataStatus.ANNOUNCED
                    "PROJECTED" -> ThaiLunarDataStatus.PROJECTED
                    else -> throw HolidayJsonException(
                        "Invalid $ctx.status '$statusStr' (expected ANNOUNCED or PROJECTED)",
                    )
                }
                entries.add(ThaiYearTypeEntry(beYear = beYear, type = type, status = status))
            }
            entries
        }

        return HolidayCatalog(
            schemaVersion = schemaVersion,
            dataVersion = dataVersion,
            updatedAt = updatedAt,
            years = years.toMap(),
            holidays = holidays.sortedBy { it.date },
            thaiLunarYearTypes = thaiLunarYearTypes.sortedBy { it.beYear },
        )
    }

    fun encodeCatalog(catalog: HolidayCatalog): String {
        val obj = buildJsonObject {
            put("schemaVersion", catalog.schemaVersion)
            put("dataVersion", catalog.dataVersion)
            put("updatedAt", catalog.updatedAt.toString())
            put(
                "years",
                buildJsonObject {
                    for ((beYear, coverage) in catalog.years.toSortedMap()) {
                        put(
                            beYear.toString(),
                            buildJsonObject {
                                put(
                                    "status",
                                    when (coverage.status) {
                                        HolidayYearStatus.COMPLETE -> "complete"
                                        HolidayYearStatus.PARTIAL -> "partial"
                                        HolidayYearStatus.MISSING -> "missing"
                                    },
                                )
                                if (coverage.note != null) {
                                    put("note", coverage.note)
                                }
                            },
                        )
                    }
                },
            )
            put(
                "holidays",
                buildJsonArray {
                    for (entry in catalog.holidays.sortedBy { it.date }) {
                        add(
                            buildJsonObject {
                                put("date", entry.date.toString())
                                put("name", entry.name)
                                put("gov", entry.gov)
                                put("bank", entry.bank)
                                put("substitute", entry.substitute)
                            },
                        )
                    }
                },
            )
            put(
                "thaiLunarYearTypes",
                buildJsonArray {
                    for (entry in catalog.thaiLunarYearTypes.sortedBy { it.beYear }) {
                        add(
                            buildJsonObject {
                                put("beYear", entry.beYear)
                                put("type", entry.type.name)
                                put("status", entry.status.name)
                            },
                        )
                    }
                },
            )
        }
        return prettyJson.encodeToString(JsonElement.serializer(), obj) + "\n"
    }

    fun decodeUserOverrides(rawJson: String): Map<LocalDate, UserHolidayOverride> {
        if (rawJson.indexOf('\uFFFD') >= 0) {
            throw HolidayJsonException("user-overrides JSON contains replacement character U+FFFD (invalid UTF-8)")
        }
        val root = parseRootObject(rawJson, "user-overrides")
        val schemaVersion = root.requireStrictInt("schemaVersion")
        if (schemaVersion != HolidayCatalog.CURRENT_SCHEMA_VERSION) {
            throw HolidayJsonException(
                "Unsupported user-overrides schemaVersion: $schemaVersion (expected ${HolidayCatalog.CURRENT_SCHEMA_VERSION})",
            )
        }
        val arr = root.requireArray("overrides")
        val result = LinkedHashMap<LocalDate, UserHolidayOverride>(arr.size)
        for ((index, element) in arr.withIndex()) {
            val ctx = "overrides[$index]"
            val obj = element as? JsonObject
                ?: throw HolidayJsonException("$ctx must be a JSON object")
            val date = parseStrictIsoDate(obj.requireStrictString("date", context = ctx), "$ctx.date")
            if (result.containsKey(date)) {
                throw HolidayJsonException("Duplicate override date: $date")
            }
            val action = obj.requireStrictString("action", context = ctx)
            val override = when (action) {
                "disable" -> UserHolidayOverride.Disable(date)
                "upsert" -> {
                    val name = obj.requireStrictString("name", context = ctx).trim()
                    if (name.isEmpty()) {
                        throw HolidayJsonException("$ctx.name must not be blank")
                    }
                    val gov = obj.requireStrictBoolean("gov", context = ctx)
                    val bank = obj.requireStrictBoolean("bank", context = ctx)
                    if (!gov && !bank) {
                        throw HolidayJsonException("$ctx must have gov=true or bank=true (date=$date)")
                    }
                    val substitute = obj.optionalStrictBoolean("substitute", context = ctx) ?: false
                    UserHolidayOverride.Upsert(
                        date = date,
                        name = name,
                        gov = gov,
                        bank = bank,
                        substitute = substitute,
                    )
                }
                else -> throw HolidayJsonException("Invalid $ctx.action '$action' (expected 'upsert' or 'disable')")
            }
            result[date] = override
        }
        return result
    }

    fun encodeUserOverrides(overrides: Map<LocalDate, UserHolidayOverride>): String {
        val obj = buildJsonObject {
            put("schemaVersion", HolidayCatalog.CURRENT_SCHEMA_VERSION)
            put(
                "overrides",
                buildJsonArray {
                    for (override in overrides.values.sortedBy { it.date }) {
                        add(
                            buildJsonObject {
                                put("date", override.date.toString())
                                when (override) {
                                    is UserHolidayOverride.Disable -> {
                                        put("action", "disable")
                                    }
                                    is UserHolidayOverride.Upsert -> {
                                        put("action", "upsert")
                                        put("name", override.name)
                                        put("gov", override.gov)
                                        put("bank", override.bank)
                                        put("substitute", override.substitute)
                                    }
                                }
                            },
                        )
                    }
                },
            )
        }
        return prettyJson.encodeToString(JsonElement.serializer(), obj) + "\n"
    }

    fun decodeSyncMetadata(rawJson: String): HolidaySyncMetadata {
        val root = parseRootObject(rawJson, "sync-metadata")
        val schemaVersion = root.requireStrictInt("schemaVersion")
        if (schemaVersion != HolidayCatalog.CURRENT_SCHEMA_VERSION) {
            throw HolidayJsonException("Unsupported sync-metadata schemaVersion: $schemaVersion")
        }
        val etag = root.optionalStrictString("etag")
        if (etag != null && hasControlChars(etag)) {
            throw HolidayJsonException("etag must not contain CR/LF or control characters")
        }
        val lastChecked = root.optionalStrictLong("lastCheckedEpochMs")
        if (lastChecked != null && lastChecked < 0L) {
            throw HolidayJsonException("lastCheckedEpochMs must be non-negative")
        }
        val lastUpdated = root.optionalStrictLong("lastUpdatedEpochMs")
        if (lastUpdated != null && lastUpdated < 0L) {
            throw HolidayJsonException("lastUpdatedEpochMs must be non-negative")
        }
        return HolidaySyncMetadata(
            etag = etag,
            lastCheckedEpochMs = lastChecked,
            lastUpdatedEpochMs = lastUpdated,
        )
    }

    fun encodeSyncMetadata(metadata: HolidaySyncMetadata): String {
        val obj = buildJsonObject {
            put("schemaVersion", HolidayCatalog.CURRENT_SCHEMA_VERSION)
            if (metadata.etag != null) {
                put("etag", metadata.etag)
            }
            if (metadata.lastCheckedEpochMs != null) {
                put("lastCheckedEpochMs", metadata.lastCheckedEpochMs)
            }
            if (metadata.lastUpdatedEpochMs != null) {
                put("lastUpdatedEpochMs", metadata.lastUpdatedEpochMs)
            }
        }
        return prettyJson.encodeToString(JsonElement.serializer(), obj) + "\n"
    }

    private fun parseRootObject(rawJson: String, label: String): JsonObject {
        val normalized = if (rawJson.startsWith('\uFEFF')) rawJson.substring(1) else rawJson
        val element = try {
            Json.parseToJsonElement(normalized)
        } catch (e: SerializationException) {
            throw HolidayJsonException("Malformed JSON in $label: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw HolidayJsonException("Malformed JSON in $label: ${e.message}", e)
        }
        return element as? JsonObject
            ?: throw HolidayJsonException("Root element of $label must be a JSON object")
    }

    private fun hasControlChars(value: String): Boolean =
        value.any { it.code < 0x20 || it.code == 0x7F }

    private fun parseStrictIsoDate(value: String, field: String): LocalDate {
        if (!ISO_DATE_REGEX.matches(value)) {
            throw HolidayJsonException("Invalid date format for $field: '$value' (expected YYYY-MM-DD)")
        }
        return try {
            LocalDate.parse(value)
        } catch (e: DateTimeParseException) {
            throw HolidayJsonException("Invalid calendar date for $field: '$value'", e)
        }
    }

    private fun JsonObject.requireObject(key: String, context: String = "root"): JsonObject {
        val value = this[key] ?: throw HolidayJsonException("Missing required field '$key' in $context")
        return value as? JsonObject
            ?: throw HolidayJsonException("Field '$key' in $context must be a JSON object")
    }

    private fun JsonObject.requireArray(key: String, context: String = "root"): JsonArray {
        val value = this[key] ?: throw HolidayJsonException("Missing required field '$key' in $context")
        return value as? JsonArray
            ?: throw HolidayJsonException("Field '$key' in $context must be a JSON array")
    }

    private fun JsonObject.requireStrictString(key: String, context: String = "root"): String {
        val value = this[key] ?: throw HolidayJsonException("Missing required field '$key' in $context")
        val primitive = value as? JsonPrimitive
            ?: throw HolidayJsonException("Field '$key' in $context must be a string")
        if (!primitive.isString) {
            throw HolidayJsonException("Field '$key' in $context must be a JSON string")
        }
        val content = primitive.content
        if (content.indexOf('\uFFFD') >= 0) {
            throw HolidayJsonException("Field '$key' in $context contains replacement character U+FFFD")
        }
        return content
    }

    private fun JsonObject.optionalStrictString(key: String, context: String = "root"): String? {
        val value = this[key] ?: return null
        if (value is JsonNull) return null
        val primitive = value as? JsonPrimitive
            ?: throw HolidayJsonException("Field '$key' in $context must be a string or null")
        if (!primitive.isString) {
            throw HolidayJsonException("Field '$key' in $context must be a JSON string")
        }
        val content = primitive.content
        if (content.indexOf('\uFFFD') >= 0) {
            throw HolidayJsonException("Field '$key' in $context contains replacement character U+FFFD")
        }
        return content
    }

    private fun JsonObject.requireStrictBoolean(key: String, context: String = "root"): Boolean {
        val value = this[key] ?: throw HolidayJsonException("Missing required field '$key' in $context")
        val primitive = value as? JsonPrimitive
            ?: throw HolidayJsonException("Field '$key' in $context must be a boolean")
        if (primitive.isString) {
            throw HolidayJsonException("Field '$key' in $context must be a JSON boolean, not string")
        }
        return when (primitive.content) {
            "true" -> true
            "false" -> false
            else -> throw HolidayJsonException("Field '$key' in $context must be a JSON boolean")
        }
    }

    private fun JsonObject.optionalStrictBoolean(key: String, context: String = "root"): Boolean? {
        val value = this[key] ?: return null
        if (value is JsonNull) return null
        return requireStrictBoolean(key, context)
    }

    private fun JsonObject.requireStrictInt(key: String, context: String = "root"): Int {
        val longVal = requireStrictLong(key, context)
        if (longVal < Int.MIN_VALUE || longVal > Int.MAX_VALUE) {
            throw HolidayJsonException("Field '$key' in $context out of Int range: $longVal")
        }
        return longVal.toInt()
    }

    private fun JsonObject.requireStrictLong(key: String, context: String = "root"): Long {
        val value = this[key] ?: throw HolidayJsonException("Missing required field '$key' in $context")
        val primitive = value as? JsonPrimitive
            ?: throw HolidayJsonException("Field '$key' in $context must be an integer")
        if (primitive.isString || !INTEGER_REGEX.matches(primitive.content)) {
            throw HolidayJsonException("Field '$key' in $context must be a JSON integer, got '${primitive.content}'")
        }
        return primitive.content.toLongOrNull()
            ?: throw HolidayJsonException("Field '$key' in $context out of Long range: '${primitive.content}'")
    }

    private fun JsonObject.optionalStrictLong(key: String, context: String = "root"): Long? {
        val value = this[key] ?: return null
        if (value is JsonNull) return null
        return requireStrictLong(key, context)
    }

    private val INTEGER_REGEX = Regex("""^-?\d+$""")
}
