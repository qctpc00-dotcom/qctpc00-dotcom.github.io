package com.thaicalendar.inkstore.backup

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import com.google.gson.stream.MalformedJsonException
import com.thaicalendar.ink.CUSTOM_STICKER_MAX_LABEL_LENGTH
import com.thaicalendar.ink.CustomSticker
import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.RawCustomSticker
import com.thaicalendar.ink.RawStickerRule
import com.thaicalendar.ink.RawStroke
import com.thaicalendar.ink.StickerEvent
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.ink.isValidStickerTypeForV1
import com.thaicalendar.inkstore.InkBatch
import java.io.EOFException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Base64

class BackupFormatException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Streaming JSON codec for ThaiCalendar ink backup files (`formatVersion = 1`).
 *
 * Uses Gson [JsonWriter] / [JsonReader] so large backups (10,000+ strokes) are written and
 * parsed without holding the full JSON string in memory.
 */
object BackupCodec {
    const val CURRENT_FORMAT_VERSION: Int = 1

    private val UUID_LOWERCASE_REGEX =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun write(
        batch: InkBatch,
        output: OutputStream,
        exportedAt: Long = System.currentTimeMillis(),
    ) {
        val writer = JsonWriter(OutputStreamWriter(output, Charsets.UTF_8))
        writer.beginObject()
        writer.name("formatVersion").value(CURRENT_FORMAT_VERSION)
        writer.name("exportedAt").value(exportedAt)

        writer.name("strokes")
        writer.beginArray()
        for (stroke in batch.strokes) {
            writeV1Stroke(writer, stroke)
        }
        for (raw in batch.unknownVersionStrokes) {
            writeRawStroke(writer, raw)
        }
        writer.endArray()

        writer.name("events")
        writer.beginArray()
        for (event in batch.events) {
            writeEvent(writer, event)
        }
        writer.endArray()

        if (batch.hasStickerPayload) {
            writer.name("stickerRules")
            writer.beginArray()
            for (rule in batch.stickerRules) {
                writeStickerRule(writer, rule)
            }
            for (raw in batch.unknownVersionStickerRules) {
                writeRawStickerRule(writer, raw)
            }
            writer.endArray()

            writer.name("stickerEvents")
            writer.beginArray()
            for (event in batch.stickerEvents) {
                writeStickerEvent(writer, event)
            }
            writer.endArray()
        }

        if (batch.hasCustomStickerPayload) {
            writer.name("customStickers")
            writer.beginArray()
            for (custom in batch.customStickers) {
                writeCustomSticker(writer, custom)
            }
            for (raw in batch.unknownVersionCustomStickers) {
                writeRawCustomSticker(writer, raw)
            }
            writer.endArray()
        }

        writer.endObject()
        writer.flush()
    }

    fun read(input: InputStream): InkBatch {
        val reader = JsonReader(InputStreamReader(input, Charsets.UTF_8)).apply {
            isLenient = false
        }
        return try {
            readInternal(reader)
        } catch (e: BackupFormatException) {
            throw e
        } catch (e: MalformedJsonException) {
            throw BackupFormatException("Malformed JSON in backup file", e)
        } catch (e: EOFException) {
            throw BackupFormatException("Unexpected end of backup file", e)
        } catch (e: IllegalStateException) {
            throw BackupFormatException("Invalid JSON structure in backup file", e)
        } catch (e: NumberFormatException) {
            throw BackupFormatException("Invalid numeric value in backup file", e)
        } catch (e: IllegalArgumentException) {
            throw BackupFormatException("Contract violation in backup file: ${e.message}", e)
        } catch (e: DateTimeParseException) {
            throw BackupFormatException("Invalid ISO date in backup file: ${e.message}", e)
        }
    }

    private fun readInternal(reader: JsonReader): InkBatch {
        var formatVersion: Int? = null
        var exportedAt: Long? = null
        var seenStrokes = false
        var seenEvents = false
        var seenStickerRules = false
        var seenStickerEvents = false
        var seenCustomStickers = false
        val strokes = ArrayList<InkStroke>()
        val unknownStrokes = ArrayList<RawStroke>()
        val events = ArrayList<InkEvent>()
        val stickerRules = ArrayList<StickerRule>()
        val unknownStickerRules = ArrayList<RawStickerRule>()
        val stickerEvents = ArrayList<StickerEvent>()
        val customStickers = ArrayList<CustomSticker>()
        val unknownCustomStickers = ArrayList<RawCustomSticker>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "formatVersion" -> {
                    if (formatVersion != null) throw BackupFormatException("Duplicate formatVersion")
                    val ver = reader.nextInt()
                    if (ver != CURRENT_FORMAT_VERSION) {
                        throw BackupFormatException("Unsupported formatVersion: $ver")
                    }
                    formatVersion = ver
                }

                "exportedAt" -> {
                    if (exportedAt != null) throw BackupFormatException("Duplicate exportedAt")
                    val ts = reader.nextLong()
                    if (ts < 0L) throw BackupFormatException("exportedAt must be >= 0")
                    exportedAt = ts
                }

                "strokes" -> {
                    if (seenStrokes) throw BackupFormatException("Duplicate strokes array")
                    seenStrokes = true
                    reader.beginArray()
                    while (reader.hasNext()) {
                        readStroke(reader, strokes, unknownStrokes)
                    }
                    reader.endArray()
                }

                "events" -> {
                    if (seenEvents) throw BackupFormatException("Duplicate events array")
                    seenEvents = true
                    reader.beginArray()
                    while (reader.hasNext()) {
                        events.add(readEvent(reader))
                    }
                    reader.endArray()
                }

                "stickerRules" -> {
                    if (seenStickerRules) throw BackupFormatException("Duplicate stickerRules array")
                    seenStickerRules = true
                    reader.beginArray()
                    while (reader.hasNext()) {
                        readStickerRule(reader, stickerRules, unknownStickerRules)
                    }
                    reader.endArray()
                }

                "stickerEvents" -> {
                    if (seenStickerEvents) throw BackupFormatException("Duplicate stickerEvents array")
                    seenStickerEvents = true
                    reader.beginArray()
                    while (reader.hasNext()) {
                        stickerEvents.add(readStickerEvent(reader))
                    }
                    reader.endArray()
                }

                "customStickers" -> {
                    if (seenCustomStickers) throw BackupFormatException("Duplicate customStickers array")
                    seenCustomStickers = true
                    reader.beginArray()
                    while (reader.hasNext()) {
                        readCustomSticker(reader, customStickers, unknownCustomStickers)
                    }
                    reader.endArray()
                }

                else -> throw BackupFormatException("Unexpected root field: $name")
            }
        }
        reader.endObject()

        if (reader.peek() != JsonToken.END_DOCUMENT) {
            throw BackupFormatException("Trailing content after backup JSON")
        }
        if (formatVersion == null) throw BackupFormatException("Missing formatVersion")
        if (exportedAt == null) throw BackupFormatException("Missing exportedAt")
        if (!seenStrokes) throw BackupFormatException("Missing strokes array")
        if (!seenEvents) throw BackupFormatException("Missing events array")

        return InkBatch(
            strokes = strokes,
            events = events,
            unknownVersionStrokes = unknownStrokes,
            stickerRules = stickerRules,
            stickerEvents = stickerEvents,
            unknownVersionStickerRules = unknownStickerRules,
            customStickers = customStickers,
            unknownVersionCustomStickers = unknownCustomStickers,
        )
    }

    private fun writeV1Stroke(writer: JsonWriter, stroke: InkStroke) {
        writer.beginObject()
        writer.name("id").value(stroke.id)
        writer.name("v").value(stroke.v)
        writer.name("date").value(stroke.date)
        writer.name("page").value(stroke.page)
        writer.name("tool").value(stroke.tool)
        writer.name("color").value(stroke.color)
        writer.name("widthU").value(stroke.widthU)
        writer.name("frameWidthUm").value(stroke.frameWidthUm)
        writer.name("points")
        writer.beginArray()
        for (pt in stroke.points) {
            writer.beginArray()
            writer.value(pt.x)
            writer.value(pt.y)
            writer.value(pt.p)
            writer.value(pt.t)
            writer.endArray()
        }
        writer.endArray()
        writeNullableString(writer, "author", stroke.author)
        writer.name("deviceId").value(stroke.deviceId)
        writer.name("createdAt").value(stroke.createdAt)
        writer.endObject()
    }

    private fun writeRawStroke(writer: JsonWriter, raw: RawStroke) {
        writer.beginObject()
        writer.name("id").value(raw.id)
        writer.name("v").value(raw.v)
        writer.name("date").value(raw.date)
        writer.name("page").value(raw.page)
        writer.name("tool").value(raw.tool)
        writer.name("color").value(raw.color)
        writer.name("widthU").value(raw.widthU)
        writer.name("frameWidthUm").value(raw.frameWidthUm)
        writer.name("pointsBlob").value(Base64.getEncoder().encodeToString(raw.pointsBlob))
        writeNullableString(writer, "author", raw.author)
        writer.name("deviceId").value(raw.deviceId)
        writer.name("createdAt").value(raw.createdAt)
        writer.endObject()
    }

    private fun writeEvent(writer: JsonWriter, event: InkEvent) {
        writer.beginObject()
        writer.name("id").value(event.id)
        writer.name("v").value(event.v)
        writer.name("kind").value(event.kind)
        writer.name("targetId").value(event.targetId)
        writer.name("actionId").value(event.actionId)
        writeNullableString(writer, "author", event.author)
        writer.name("deviceId").value(event.deviceId)
        writer.name("createdAt").value(event.createdAt)
        writer.endObject()
    }

    private fun writeStickerRule(writer: JsonWriter, rule: StickerRule) {
        writer.beginObject()
        writer.name("id").value(rule.id)
        writer.name("v").value(rule.v)
        writer.name("stickerType").value(rule.stickerType)
        writer.name("anchorDate").value(rule.anchorDate)
        writer.name("recurrence").value(rule.recurrence)
        writer.name("remind").value(rule.remind)
        writeNullableString(writer, "author", rule.author)
        writer.name("deviceId").value(rule.deviceId)
        writer.name("createdAt").value(rule.createdAt)
        writer.endObject()
    }

    private fun writeRawStickerRule(writer: JsonWriter, raw: RawStickerRule) {
        writer.beginObject()
        writer.name("id").value(raw.id)
        writer.name("v").value(raw.v)
        writer.name("stickerType").value(raw.stickerType)
        writer.name("anchorDate").value(raw.anchorDate)
        writer.name("recurrence").value(raw.recurrence)
        writer.name("remind").value(raw.remind)
        writeNullableString(writer, "author", raw.author)
        writer.name("deviceId").value(raw.deviceId)
        writer.name("createdAt").value(raw.createdAt)
        writer.endObject()
    }

    private fun writeStickerEvent(writer: JsonWriter, event: StickerEvent) {
        writer.beginObject()
        writer.name("id").value(event.id)
        writer.name("v").value(event.v)
        writer.name("ruleId").value(event.ruleId)
        writer.name("kind").value(event.kind)
        writer.name("targetId").value(event.targetId)
        writeNullableString(writer, "effectiveDate", event.effectiveDate)
        writer.name("actionId").value(event.actionId)
        writeNullableString(writer, "author", event.author)
        writer.name("deviceId").value(event.deviceId)
        writer.name("createdAt").value(event.createdAt)
        writer.endObject()
    }

    private fun writeCustomSticker(writer: JsonWriter, custom: CustomSticker) {
        writer.beginObject()
        writer.name("id").value(custom.id)
        writer.name("v").value(custom.v)
        writer.name("label").value(custom.label)
        writer.name("iconKey").value(custom.iconKey)
        writer.name("colorKey").value(custom.colorKey)
        writer.name("deletedAt")
        if (custom.deletedAt == null) {
            writer.nullValue()
        } else {
            writer.value(custom.deletedAt)
        }
        writeNullableString(writer, "author", custom.author)
        writer.name("deviceId").value(custom.deviceId)
        writer.name("createdAt").value(custom.createdAt)
        writer.endObject()
    }

    private fun writeRawCustomSticker(writer: JsonWriter, raw: RawCustomSticker) {
        writer.beginObject()
        writer.name("id").value(raw.id)
        writer.name("v").value(raw.v)
        writer.name("label").value(raw.label)
        writer.name("iconKey").value(raw.iconKey)
        writer.name("colorKey").value(raw.colorKey)
        writer.name("deletedAt")
        if (raw.deletedAt == null) {
            writer.nullValue()
        } else {
            writer.value(raw.deletedAt)
        }
        writeNullableString(writer, "author", raw.author)
        writer.name("deviceId").value(raw.deviceId)
        writer.name("createdAt").value(raw.createdAt)
        writer.endObject()
    }

    private fun writeNullableString(writer: JsonWriter, name: String, value: String?) {
        writer.name(name)
        if (value == null) {
            writer.nullValue()
        } else {
            writer.value(value)
        }
    }

    private fun readStroke(
        reader: JsonReader,
        v1Out: MutableList<InkStroke>,
        rawOut: MutableList<RawStroke>,
    ) {
        var id: String? = null
        var v: Int? = null
        var date: String? = null
        var page: Int? = null
        var tool: Int? = null
        var color: Int? = null
        var widthU: Int? = null
        var frameWidthUm: Int? = null
        var points: List<StrokePoint>? = null
        var pointsBlob: ByteArray? = null
        var author: String? = null
        var seenAuthor = false
        var deviceId: String? = null
        var createdAt: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "id" -> {
                    if (id != null) throw BackupFormatException("Duplicate stroke.id")
                    id = readUuid(reader, "stroke.id")
                }
                "v" -> {
                    if (v != null) throw BackupFormatException("Duplicate stroke.v")
                    v = reader.nextInt()
                }
                "date" -> {
                    if (date != null) throw BackupFormatException("Duplicate stroke.date")
                    date = readIsoDate(reader)
                }
                "page" -> {
                    if (page != null) throw BackupFormatException("Duplicate stroke.page")
                    if (reader.peek() != JsonToken.NUMBER) {
                        throw BackupFormatException("stroke.page must be an integer")
                    }
                    page = reader.nextInt()
                }
                "tool" -> {
                    if (tool != null) throw BackupFormatException("Duplicate stroke.tool")
                    tool = reader.nextInt()
                }
                "color" -> {
                    if (color != null) throw BackupFormatException("Duplicate stroke.color")
                    color = reader.nextInt()
                }
                "widthU" -> {
                    if (widthU != null) throw BackupFormatException("Duplicate stroke.widthU")
                    widthU = reader.nextInt()
                }
                "frameWidthUm" -> {
                    if (frameWidthUm != null) throw BackupFormatException("Duplicate stroke.frameWidthUm")
                    frameWidthUm = reader.nextInt()
                }
                "points" -> {
                    if (points != null) throw BackupFormatException("Duplicate stroke.points")
                    points = readPoints(reader)
                }
                "pointsBlob" -> {
                    if (pointsBlob != null) throw BackupFormatException("Duplicate stroke.pointsBlob")
                    val encoded = reader.nextString()
                    if (encoded.isEmpty()) throw BackupFormatException("stroke.pointsBlob must not be empty")
                    val decoded = try {
                        Base64.getDecoder().decode(encoded)
                    } catch (e: IllegalArgumentException) {
                        throw BackupFormatException("Invalid base64 in stroke.pointsBlob", e)
                    }
                    if (decoded.isEmpty()) throw BackupFormatException("Decoded stroke.pointsBlob is empty")
                    pointsBlob = decoded
                }
                "author" -> {
                    if (seenAuthor) throw BackupFormatException("Duplicate stroke.author")
                    seenAuthor = true
                    author = readNullableString(reader)
                }
                "deviceId" -> {
                    if (deviceId != null) throw BackupFormatException("Duplicate stroke.deviceId")
                    deviceId = readUuid(reader, "stroke.deviceId")
                }
                "createdAt" -> {
                    if (createdAt != null) throw BackupFormatException("Duplicate stroke.createdAt")
                    createdAt = reader.nextLong()
                }
                else -> throw BackupFormatException("Unexpected stroke field: $name")
            }
        }
        reader.endObject()

        val reqId = id ?: throw BackupFormatException("Missing stroke.id")
        val reqV = v ?: throw BackupFormatException("Missing stroke.v")
        val reqDate = date ?: throw BackupFormatException("Missing stroke.date")
        val reqPage = page ?: 0
        val reqTool = tool ?: throw BackupFormatException("Missing stroke.tool")
        val reqColor = color ?: throw BackupFormatException("Missing stroke.color")
        val reqWidthU = widthU ?: throw BackupFormatException("Missing stroke.widthU")
        val reqFrameWidthUm = frameWidthUm ?: throw BackupFormatException("Missing stroke.frameWidthUm")
        val reqDeviceId = deviceId ?: throw BackupFormatException("Missing stroke.deviceId")
        val reqCreatedAt = createdAt ?: throw BackupFormatException("Missing stroke.createdAt")

        if (reqV < 1) throw BackupFormatException("stroke.v must be >= 1, got $reqV")
        if (reqPage < 0) throw BackupFormatException("stroke.page must be >= 0, got $reqPage")
        if (reqWidthU <= 0) throw BackupFormatException("stroke.widthU must be > 0, got $reqWidthU")
        if (reqFrameWidthUm < 0) throw BackupFormatException("stroke.frameWidthUm must be >= 0, got $reqFrameWidthUm")
        if (reqCreatedAt < 0L) throw BackupFormatException("stroke.createdAt must be >= 0, got $reqCreatedAt")

        if (reqV == InkFormat.CURRENT_VERSION) {
            if (pointsBlob != null) {
                throw BackupFormatException("v1 stroke must use points, not pointsBlob")
            }
            val reqPoints = points ?: throw BackupFormatException("Missing stroke.points for v1 stroke")
            if (InkTool.fromCode(reqTool) == null) {
                throw BackupFormatException("Unknown v1 stroke.tool: $reqTool")
            }
            if (reqPage >= InkFormat.MAX_PAGES_PER_DAY) {
                throw BackupFormatException(
                    "v1 stroke.page must be in 0 until ${InkFormat.MAX_PAGES_PER_DAY}, got $reqPage",
                )
            }
            v1Out.add(
                InkStroke(
                    id = reqId,
                    v = reqV,
                    date = reqDate,
                    page = reqPage,
                    tool = reqTool,
                    color = reqColor,
                    widthU = reqWidthU,
                    frameWidthUm = reqFrameWidthUm,
                    points = reqPoints,
                    author = author,
                    deviceId = reqDeviceId,
                    createdAt = reqCreatedAt,
                ),
            )
        } else {
            if (points != null) {
                throw BackupFormatException("v>1 stroke must use pointsBlob, not points")
            }
            val reqBlob = pointsBlob ?: throw BackupFormatException("Missing stroke.pointsBlob for v$reqV stroke")
            rawOut.add(
                RawStroke(
                    id = reqId,
                    v = reqV,
                    date = reqDate,
                    page = reqPage,
                    tool = reqTool,
                    color = reqColor,
                    widthU = reqWidthU,
                    frameWidthUm = reqFrameWidthUm,
                    pointsBlob = reqBlob,
                    author = author,
                    deviceId = reqDeviceId,
                    createdAt = reqCreatedAt,
                ),
            )
        }
    }

    private fun readPoints(reader: JsonReader): List<StrokePoint> {
        val result = ArrayList<StrokePoint>()
        var prevT = 0
        reader.beginArray()
        while (reader.hasNext()) {
            reader.beginArray()
            val x = reader.nextInt()
            val y = reader.nextInt()
            val p = reader.nextInt()
            val t = reader.nextInt()
            if (reader.hasNext()) {
                throw BackupFormatException("Point tuple must have exactly 4 elements")
            }
            reader.endArray()
            if (p !in InkFormat.MIN_PRESSURE..InkFormat.MAX_PRESSURE) {
                throw BackupFormatException("Point pressure out of range 0..1000: $p")
            }
            if (t < 0) {
                throw BackupFormatException("Point t must be >= 0: $t")
            }
            if (result.isNotEmpty() && t < prevT) {
                throw BackupFormatException("Point timestamps must be non-decreasing: $t < $prevT")
            }
            prevT = t
            result.add(StrokePoint(x = x, y = y, p = p, t = t))
        }
        reader.endArray()
        if (result.isEmpty()) {
            throw BackupFormatException("stroke.points must contain at least 1 point")
        }
        return result
    }

    private fun readEvent(reader: JsonReader): InkEvent {
        var id: String? = null
        var v: Int? = null
        var kind: Int? = null
        var targetId: String? = null
        var actionId: String? = null
        var author: String? = null
        var seenAuthor = false
        var deviceId: String? = null
        var createdAt: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "id" -> {
                    if (id != null) throw BackupFormatException("Duplicate event.id")
                    id = readUuid(reader, "event.id")
                }
                "v" -> {
                    if (v != null) throw BackupFormatException("Duplicate event.v")
                    v = reader.nextInt()
                }
                "kind" -> {
                    if (kind != null) throw BackupFormatException("Duplicate event.kind")
                    kind = reader.nextInt()
                }
                "targetId" -> {
                    if (targetId != null) throw BackupFormatException("Duplicate event.targetId")
                    targetId = readUuid(reader, "event.targetId")
                }
                "actionId" -> {
                    if (actionId != null) throw BackupFormatException("Duplicate event.actionId")
                    actionId = readUuid(reader, "event.actionId")
                }
                "author" -> {
                    if (seenAuthor) throw BackupFormatException("Duplicate event.author")
                    seenAuthor = true
                    author = readNullableString(reader)
                }
                "deviceId" -> {
                    if (deviceId != null) throw BackupFormatException("Duplicate event.deviceId")
                    deviceId = readUuid(reader, "event.deviceId")
                }
                "createdAt" -> {
                    if (createdAt != null) throw BackupFormatException("Duplicate event.createdAt")
                    createdAt = reader.nextLong()
                }
                else -> throw BackupFormatException("Unexpected event field: $name")
            }
        }
        reader.endObject()

        val reqId = id ?: throw BackupFormatException("Missing event.id")
        val reqV = v ?: throw BackupFormatException("Missing event.v")
        val reqKind = kind ?: throw BackupFormatException("Missing event.kind")
        val reqTargetId = targetId ?: throw BackupFormatException("Missing event.targetId")
        val reqActionId = actionId ?: throw BackupFormatException("Missing event.actionId")
        val reqDeviceId = deviceId ?: throw BackupFormatException("Missing event.deviceId")
        val reqCreatedAt = createdAt ?: throw BackupFormatException("Missing event.createdAt")

        if (reqV < 1) throw BackupFormatException("event.v must be >= 1, got $reqV")
        if (reqCreatedAt < 0L) throw BackupFormatException("event.createdAt must be >= 0, got $reqCreatedAt")
        if (reqV == InkFormat.CURRENT_VERSION &&
            reqKind != InkEvent.KIND_ERASE &&
            reqKind != InkEvent.KIND_RESTORE
        ) {
            throw BackupFormatException("Unknown v1 event.kind: $reqKind")
        }

        return InkEvent(
            id = reqId,
            v = reqV,
            kind = reqKind,
            targetId = reqTargetId,
            actionId = reqActionId,
            author = author,
            deviceId = reqDeviceId,
            createdAt = reqCreatedAt,
        )
    }

    private fun readUuid(reader: JsonReader, field: String): String {
        if (reader.peek() != JsonToken.STRING) {
            throw BackupFormatException("$field must be a string")
        }
        val raw = reader.nextString()
        if (!UUID_LOWERCASE_REGEX.matches(raw)) {
            throw BackupFormatException("Invalid UUID in $field: '$raw'")
        }
        return raw
    }

    private fun readIsoDate(reader: JsonReader): String {
        if (reader.peek() != JsonToken.STRING) {
            throw BackupFormatException("ISO date must be a string")
        }
        val raw = reader.nextString()
        if (!ISO_DATE_REGEX.matches(raw)) {
            throw BackupFormatException("Invalid date format (expected YYYY-MM-DD): '$raw'")
        }
        LocalDate.parse(raw)
        return raw
    }

    private fun readNullableString(reader: JsonReader): String? {
        return if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            null
        } else {
            if (reader.peek() != JsonToken.STRING) {
                throw BackupFormatException("Expected string or null")
            }
            reader.nextString()
        }
    }

    private fun readStrictInt(reader: JsonReader, field: String): Int {
        if (reader.peek() != JsonToken.NUMBER) {
            throw BackupFormatException("$field must be an integer")
        }
        return reader.nextInt()
    }

    private fun readStrictLong(reader: JsonReader, field: String): Long {
        if (reader.peek() != JsonToken.NUMBER) {
            throw BackupFormatException("$field must be an integer")
        }
        return reader.nextLong()
    }

    private fun readStrictString(reader: JsonReader, field: String): String {
        if (reader.peek() != JsonToken.STRING) {
            throw BackupFormatException("$field must be a string")
        }
        return reader.nextString()
    }

    private fun readStickerRule(
        reader: JsonReader,
        v1Out: MutableList<StickerRule>,
        rawOut: MutableList<RawStickerRule>,
    ) {
        var id: String? = null
        var v: Int? = null
        var stickerType: String? = null
        var anchorDate: String? = null
        var recurrence: Int? = null
        var remind: Int? = null
        var author: String? = null
        var seenAuthor = false
        var deviceId: String? = null
        var createdAt: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "id" -> {
                    if (id != null) throw BackupFormatException("Duplicate stickerRule.id")
                    id = readUuid(reader, "stickerRule.id")
                }
                "v" -> {
                    if (v != null) throw BackupFormatException("Duplicate stickerRule.v")
                    v = readStrictInt(reader, "stickerRule.v")
                }
                "stickerType" -> {
                    if (stickerType != null) throw BackupFormatException("Duplicate stickerRule.stickerType")
                    stickerType = readStrictString(reader, "stickerRule.stickerType")
                }
                "anchorDate" -> {
                    if (anchorDate != null) throw BackupFormatException("Duplicate stickerRule.anchorDate")
                    anchorDate = readIsoDate(reader)
                }
                "recurrence" -> {
                    if (recurrence != null) throw BackupFormatException("Duplicate stickerRule.recurrence")
                    recurrence = readStrictInt(reader, "stickerRule.recurrence")
                }
                "remind" -> {
                    if (remind != null) throw BackupFormatException("Duplicate stickerRule.remind")
                    remind = readStrictInt(reader, "stickerRule.remind")
                }
                "author" -> {
                    if (seenAuthor) throw BackupFormatException("Duplicate stickerRule.author")
                    seenAuthor = true
                    author = readNullableString(reader)
                }
                "deviceId" -> {
                    if (deviceId != null) throw BackupFormatException("Duplicate stickerRule.deviceId")
                    deviceId = readUuid(reader, "stickerRule.deviceId")
                }
                "createdAt" -> {
                    if (createdAt != null) throw BackupFormatException("Duplicate stickerRule.createdAt")
                    createdAt = readStrictLong(reader, "stickerRule.createdAt")
                }
                else -> throw BackupFormatException("Unexpected stickerRule field: $name")
            }
        }
        reader.endObject()

        val reqId = id ?: throw BackupFormatException("Missing stickerRule.id")
        val reqV = v ?: throw BackupFormatException("Missing stickerRule.v")
        val reqStickerType = stickerType ?: throw BackupFormatException("Missing stickerRule.stickerType")
        val reqAnchorDate = anchorDate ?: throw BackupFormatException("Missing stickerRule.anchorDate")
        val reqRecurrence = recurrence ?: throw BackupFormatException("Missing stickerRule.recurrence")
        val reqRemind = remind ?: throw BackupFormatException("Missing stickerRule.remind")
        val reqDeviceId = deviceId ?: throw BackupFormatException("Missing stickerRule.deviceId")
        val reqCreatedAt = createdAt ?: throw BackupFormatException("Missing stickerRule.createdAt")

        if (reqV < 1) throw BackupFormatException("stickerRule.v must be >= 1, got $reqV")
        if (reqStickerType.isBlank()) throw BackupFormatException("stickerRule.stickerType must not be blank")
        if (reqRemind !in 0..1) throw BackupFormatException("stickerRule.remind must be 0 or 1, got $reqRemind")
        if (reqCreatedAt < 0L) throw BackupFormatException("stickerRule.createdAt must be >= 0, got $reqCreatedAt")

        if (reqV == InkFormat.CURRENT_VERSION) {
            if (!isValidStickerTypeForV1(reqStickerType)) {
                throw BackupFormatException("Unknown v1 stickerRule.stickerType: '$reqStickerType'")
            }
            if (StickerRecurrence.fromCode(reqRecurrence) == null) {
                throw BackupFormatException("Invalid v1 stickerRule.recurrence: $reqRecurrence")
            }
            v1Out.add(
                StickerRule(
                    id = reqId,
                    v = reqV,
                    stickerType = reqStickerType,
                    anchorDate = reqAnchorDate,
                    recurrence = reqRecurrence,
                    remind = reqRemind,
                    author = author,
                    deviceId = reqDeviceId,
                    createdAt = reqCreatedAt,
                ),
            )
        } else {
            rawOut.add(
                RawStickerRule(
                    id = reqId,
                    v = reqV,
                    stickerType = reqStickerType,
                    anchorDate = reqAnchorDate,
                    recurrence = reqRecurrence,
                    remind = reqRemind,
                    author = author,
                    deviceId = reqDeviceId,
                    createdAt = reqCreatedAt,
                ),
            )
        }
    }

    private fun readStickerEvent(reader: JsonReader): StickerEvent {
        var id: String? = null
        var v: Int? = null
        var ruleId: String? = null
        var kind: Int? = null
        var targetId: String? = null
        var effectiveDate: String? = null
        var seenEffectiveDate = false
        var actionId: String? = null
        var author: String? = null
        var seenAuthor = false
        var deviceId: String? = null
        var createdAt: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "id" -> {
                    if (id != null) throw BackupFormatException("Duplicate stickerEvent.id")
                    id = readUuid(reader, "stickerEvent.id")
                }
                "v" -> {
                    if (v != null) throw BackupFormatException("Duplicate stickerEvent.v")
                    v = readStrictInt(reader, "stickerEvent.v")
                }
                "ruleId" -> {
                    if (ruleId != null) throw BackupFormatException("Duplicate stickerEvent.ruleId")
                    ruleId = readUuid(reader, "stickerEvent.ruleId")
                }
                "kind" -> {
                    if (kind != null) throw BackupFormatException("Duplicate stickerEvent.kind")
                    kind = readStrictInt(reader, "stickerEvent.kind")
                }
                "targetId" -> {
                    if (targetId != null) throw BackupFormatException("Duplicate stickerEvent.targetId")
                    targetId = readUuid(reader, "stickerEvent.targetId")
                }
                "effectiveDate" -> {
                    if (seenEffectiveDate) throw BackupFormatException("Duplicate stickerEvent.effectiveDate")
                    seenEffectiveDate = true
                    effectiveDate = if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                        null
                    } else {
                        readIsoDate(reader)
                    }
                }
                "actionId" -> {
                    if (actionId != null) throw BackupFormatException("Duplicate stickerEvent.actionId")
                    actionId = readUuid(reader, "stickerEvent.actionId")
                }
                "author" -> {
                    if (seenAuthor) throw BackupFormatException("Duplicate stickerEvent.author")
                    seenAuthor = true
                    author = readNullableString(reader)
                }
                "deviceId" -> {
                    if (deviceId != null) throw BackupFormatException("Duplicate stickerEvent.deviceId")
                    deviceId = readUuid(reader, "stickerEvent.deviceId")
                }
                "createdAt" -> {
                    if (createdAt != null) throw BackupFormatException("Duplicate stickerEvent.createdAt")
                    createdAt = readStrictLong(reader, "stickerEvent.createdAt")
                }
                else -> throw BackupFormatException("Unexpected stickerEvent field: $name")
            }
        }
        reader.endObject()

        val reqId = id ?: throw BackupFormatException("Missing stickerEvent.id")
        val reqV = v ?: throw BackupFormatException("Missing stickerEvent.v")
        val reqRuleId = ruleId ?: throw BackupFormatException("Missing stickerEvent.ruleId")
        val reqKind = kind ?: throw BackupFormatException("Missing stickerEvent.kind")
        val reqTargetId = targetId ?: throw BackupFormatException("Missing stickerEvent.targetId")
        val reqActionId = actionId ?: throw BackupFormatException("Missing stickerEvent.actionId")
        val reqDeviceId = deviceId ?: throw BackupFormatException("Missing stickerEvent.deviceId")
        val reqCreatedAt = createdAt ?: throw BackupFormatException("Missing stickerEvent.createdAt")

        if (reqV < 1) throw BackupFormatException("stickerEvent.v must be >= 1, got $reqV")
        if (reqCreatedAt < 0L) throw BackupFormatException("stickerEvent.createdAt must be >= 0, got $reqCreatedAt")

        if (reqV == InkFormat.CURRENT_VERSION) {
            if (reqKind !in StickerEvent.KIND_SKIP_DATE..StickerEvent.KIND_REMIND_ON) {
                throw BackupFormatException("Unknown v1 stickerEvent.kind: $reqKind")
            }
            when (reqKind) {
                StickerEvent.KIND_SKIP_DATE, StickerEvent.KIND_STOP_FROM -> {
                    if (effectiveDate == null) {
                        throw BackupFormatException("Missing stickerEvent.effectiveDate for kind=$reqKind")
                    }
                    if (reqTargetId != reqRuleId) {
                        throw BackupFormatException("stickerEvent.targetId must equal ruleId for kind=$reqKind")
                    }
                }
                StickerEvent.KIND_RESTORE -> {
                    if (effectiveDate != null) {
                        throw BackupFormatException("stickerEvent.effectiveDate must be null for kind=3")
                    }
                }
                StickerEvent.KIND_REMIND_OFF, StickerEvent.KIND_REMIND_ON -> {
                    if (effectiveDate != null) {
                        throw BackupFormatException("stickerEvent.effectiveDate must be null for kind=$reqKind")
                    }
                    if (reqTargetId != reqRuleId) {
                        throw BackupFormatException("stickerEvent.targetId must equal ruleId for kind=$reqKind")
                    }
                }
            }
        }

        return StickerEvent(
            id = reqId,
            v = reqV,
            ruleId = reqRuleId,
            kind = reqKind,
            targetId = reqTargetId,
            effectiveDate = effectiveDate,
            actionId = reqActionId,
            author = author,
            deviceId = reqDeviceId,
            createdAt = reqCreatedAt,
        )
    }

    private fun readCustomSticker(
        reader: JsonReader,
        v1Out: MutableList<CustomSticker>,
        rawOut: MutableList<RawCustomSticker>,
    ) {
        var id: String? = null
        var v: Int? = null
        var label: String? = null
        var iconKey: String? = null
        var colorKey: String? = null
        var deletedAt: Long? = null
        var seenDeletedAt = false
        var author: String? = null
        var seenAuthor = false
        var deviceId: String? = null
        var createdAt: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (val name = reader.nextName()) {
                "id" -> {
                    if (id != null) throw BackupFormatException("Duplicate customSticker.id")
                    id = readUuid(reader, "customSticker.id")
                }
                "v" -> {
                    if (v != null) throw BackupFormatException("Duplicate customSticker.v")
                    v = readStrictInt(reader, "customSticker.v")
                }
                "label" -> {
                    if (label != null) throw BackupFormatException("Duplicate customSticker.label")
                    label = readStrictString(reader, "customSticker.label")
                }
                "iconKey" -> {
                    if (iconKey != null) throw BackupFormatException("Duplicate customSticker.iconKey")
                    iconKey = readStrictString(reader, "customSticker.iconKey")
                }
                "colorKey" -> {
                    if (colorKey != null) throw BackupFormatException("Duplicate customSticker.colorKey")
                    colorKey = readStrictString(reader, "customSticker.colorKey")
                }
                "deletedAt" -> {
                    if (seenDeletedAt) throw BackupFormatException("Duplicate customSticker.deletedAt")
                    seenDeletedAt = true
                    deletedAt = if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                        null
                    } else {
                        readStrictLong(reader, "customSticker.deletedAt")
                    }
                }
                "author" -> {
                    if (seenAuthor) throw BackupFormatException("Duplicate customSticker.author")
                    seenAuthor = true
                    author = readNullableString(reader)
                }
                "deviceId" -> {
                    if (deviceId != null) throw BackupFormatException("Duplicate customSticker.deviceId")
                    deviceId = readUuid(reader, "customSticker.deviceId")
                }
                "createdAt" -> {
                    if (createdAt != null) throw BackupFormatException("Duplicate customSticker.createdAt")
                    createdAt = readStrictLong(reader, "customSticker.createdAt")
                }
                else -> throw BackupFormatException("Unexpected customSticker field: $name")
            }
        }
        reader.endObject()

        val reqId = id ?: throw BackupFormatException("Missing customSticker.id")
        val reqV = v ?: throw BackupFormatException("Missing customSticker.v")
        val reqLabel = label ?: throw BackupFormatException("Missing customSticker.label")
        val reqIconKey = iconKey ?: throw BackupFormatException("Missing customSticker.iconKey")
        val reqColorKey = colorKey ?: throw BackupFormatException("Missing customSticker.colorKey")
        val reqDeviceId = deviceId ?: throw BackupFormatException("Missing customSticker.deviceId")
        val reqCreatedAt = createdAt ?: throw BackupFormatException("Missing customSticker.createdAt")

        if (reqV < 1) throw BackupFormatException("customSticker.v must be >= 1, got $reqV")
        val trimmedLabel = reqLabel.trim()
        if (trimmedLabel.isEmpty()) throw BackupFormatException("customSticker.label must not be blank")
        if (reqIconKey.isBlank()) throw BackupFormatException("customSticker.iconKey must not be blank")
        if (reqColorKey.isBlank()) throw BackupFormatException("customSticker.colorKey must not be blank")
        if (deletedAt != null && deletedAt < 0L) {
            throw BackupFormatException("customSticker.deletedAt must be >= 0, got $deletedAt")
        }
        if (reqCreatedAt < 0L) {
            throw BackupFormatException("customSticker.createdAt must be >= 0, got $reqCreatedAt")
        }

        if (reqV == InkFormat.CURRENT_VERSION) {
            if (trimmedLabel.length > CUSTOM_STICKER_MAX_LABEL_LENGTH) {
                throw BackupFormatException(
                    "customSticker.label must be <= $CUSTOM_STICKER_MAX_LABEL_LENGTH characters, got ${trimmedLabel.length}",
                )
            }
            v1Out.add(
                CustomSticker(
                    id = reqId,
                    v = reqV,
                    label = trimmedLabel,
                    iconKey = reqIconKey,
                    colorKey = reqColorKey,
                    deletedAt = deletedAt,
                    author = author,
                    deviceId = reqDeviceId,
                    createdAt = reqCreatedAt,
                ),
            )
        } else {
            rawOut.add(
                RawCustomSticker(
                    id = reqId,
                    v = reqV,
                    label = trimmedLabel,
                    iconKey = reqIconKey,
                    colorKey = reqColorKey,
                    deletedAt = deletedAt,
                    author = author,
                    deviceId = reqDeviceId,
                    createdAt = reqCreatedAt,
                ),
            )
        }
    }
}
