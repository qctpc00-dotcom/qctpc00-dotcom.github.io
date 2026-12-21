package com.thaicalendar.ink

import java.time.LocalDate

object InkFormat {
    const val CURRENT_VERSION: Int = 1
    const val MIN_PRESSURE: Int = 0
    const val MAX_PRESSURE: Int = 1_000
    const val MAX_PAGES_PER_DAY: Int = 10
}

enum class InkTool(val code: Int) {
    FINGER(1),
    STYLUS(2),
    ;

    companion object {
        fun fromCode(code: Int): InkTool? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Single point in a stroke:
 * - [x], [y]: integer coordinates in canonical frame units (u); may lie outside the frame.
 * - [p]: pressure in `0..1000`.
 * - [t]: monotonic milliseconds elapsed since the first point of the stroke (`>= 0`).
 */
data class StrokePoint(
    val x: Int,
    val y: Int,
    val p: Int,
    val t: Int,
) {
    init {
        require(p in InkFormat.MIN_PRESSURE..InkFormat.MAX_PRESSURE) {
            "pressure p must be in ${InkFormat.MIN_PRESSURE}..${InkFormat.MAX_PRESSURE}, got $p"
        }
        require(t >= 0) { "time offset t must be >= 0, got $t" }
    }
}

/**
 * Immutable append-only ink stroke (format v1).
 */
data class InkStroke(
    val id: String,
    val v: Int = InkFormat.CURRENT_VERSION,
    val date: String,
    val page: Int = 0,
    val tool: Int,
    val color: Int,
    val widthU: Int,
    val frameWidthUm: Int = 0,
    val points: List<StrokePoint>,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "stroke id must not be blank" }
        require(v >= 1) { "stroke version v must be >= 1, got $v" }
        require(ISO_DATE_REGEX.matches(date)) { "date must be YYYY-MM-DD, got '$date'" }
        // Validate calendar validity of YYYY-MM-DD (e.g. reject 2026-02-30)
        LocalDate.parse(date)
        require(page >= 0) { "page must be >= 0, got $page" }
        require(widthU > 0) { "widthU must be > 0, got $widthU" }
        require(frameWidthUm >= 0) { "frameWidthUm must be >= 0, got $frameWidthUm" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
        if (v == InkFormat.CURRENT_VERSION) {
            require(page in 0 until InkFormat.MAX_PAGES_PER_DAY) {
                "v1 page must be in 0 until ${InkFormat.MAX_PAGES_PER_DAY}, got $page"
            }
            require(InkTool.fromCode(tool) != null) { "unknown v1 tool code: $tool" }
            require(points.isNotEmpty()) { "stroke must contain at least 1 point" }
            for (i in 1 until points.size) {
                require(points[i].t >= points[i - 1].t) {
                    "point timestamps must be non-decreasing: index $i (${points[i].t} < ${points[i - 1].t})"
                }
            }
        }
    }

    val inkTool: InkTool? get() = InkTool.fromCode(tool)

    companion object {
        private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    }
}

/**
 * Preserves strokes whose row version [v] is newer than [InkFormat.CURRENT_VERSION]
 * without attempting to decode unknown binary point payloads.
 */
data class RawStroke(
    val id: String,
    val v: Int,
    val date: String,
    val page: Int = 0,
    val tool: Int,
    val color: Int,
    val widthU: Int,
    val frameWidthUm: Int,
    val pointsBlob: ByteArray,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "stroke id must not be blank" }
        require(v > InkFormat.CURRENT_VERSION) {
            "RawStroke is only for future versions (v > ${InkFormat.CURRENT_VERSION}), got $v"
        }
        require(page >= 0) { "page must be >= 0, got $page" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RawStroke) return false
        return id == other.id &&
            v == other.v &&
            date == other.date &&
            page == other.page &&
            tool == other.tool &&
            color == other.color &&
            widthU == other.widthU &&
            frameWidthUm == other.frameWidthUm &&
            pointsBlob.contentEquals(other.pointsBlob) &&
            author == other.author &&
            deviceId == other.deviceId &&
            createdAt == other.createdAt &&
            seq == other.seq
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + v
        result = 31 * result + date.hashCode()
        result = 31 * result + page
        result = 31 * result + tool
        result = 31 * result + color
        result = 31 * result + widthU
        result = 31 * result + frameWidthUm
        result = 31 * result + pointsBlob.contentHashCode()
        result = 31 * result + (author?.hashCode() ?: 0)
        result = 31 * result + deviceId.hashCode()
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + seq.hashCode()
        return result
    }
}

/**
 * Append-only erase/restore event in `ink_events`.
 * - [KIND_ERASE] (1): [targetId] points to a stroke `id`.
 * - [KIND_RESTORE] (2): [targetId] points to an erase event `id`.
 */
data class InkEvent(
    val id: String,
    val v: Int = InkFormat.CURRENT_VERSION,
    val kind: Int,
    val targetId: String,
    val actionId: String,
    val author: String? = null,
    val deviceId: String,
    val createdAt: Long,
    val seq: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "event id must not be blank" }
        require(v >= 1) { "event version v must be >= 1, got $v" }
        require(targetId.isNotBlank()) { "targetId must not be blank" }
        require(actionId.isNotBlank()) { "actionId must not be blank" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
        if (v == InkFormat.CURRENT_VERSION) {
            require(kind == KIND_ERASE || kind == KIND_RESTORE) { "unknown v1 event kind: $kind" }
        }
    }

    companion object {
        const val KIND_ERASE: Int = 1
        const val KIND_RESTORE: Int = 2
    }
}
