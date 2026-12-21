package com.thaicalendar.ink

import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Records raw touch/stylus samples during a gesture (from `ACTION_DOWN`, historical/current `ACTION_MOVE`,
 * and `ACTION_UP`), quantizes coordinates into canonical u via [CellFrame], discards post-rounding
 * duplicate `(x, y, t)` points, guarantees monotonic non-decreasing `t`, and produces an immutable
 * [InkStroke] on [finish].
 *
 * Returns `null` from [finish] if 0 points were recorded ("0 จุด: ไม่รับ").
 */
class StrokeRecorder(
    private val date: String,
    private val cellFrame: CellFrame,
    private val tool: InkTool,
    private val color: Int,
    private val widthU: Int,
    private val frameWidthUm: Int = 0,
    private val author: String? = null,
    private val deviceId: String,
    private val page: Int = 0,
) {
    init {
        require(ISO_DATE_REGEX.matches(date)) { "date must be YYYY-MM-DD, got '$date'" }
        LocalDate.parse(date)
        require(page in 0 until InkFormat.MAX_PAGES_PER_DAY) {
            "page must be in 0 until ${InkFormat.MAX_PAGES_PER_DAY}, got $page"
        }
        require(widthU > 0) { "widthU must be > 0, got $widthU" }
        require(frameWidthUm >= 0) { "frameWidthUm must be >= 0, got $frameWidthUm" }
        require(deviceId.isNotBlank()) { "deviceId must not be blank" }
    }
    constructor(
        date: String,
        cellFrame: CellFrame,
        tool: InkTool,
        color: Int,
        widthInCellUnits: Double,
        frameWidthUm: Int = 0,
        author: String? = null,
        deviceId: String,
        page: Int = 0,
    ) : this(
        date = date,
        cellFrame = cellFrame,
        tool = tool,
        color = color,
        widthU = cellFrame.widthToU(widthInCellUnits),
        frameWidthUm = frameWidthUm,
        author = author,
        deviceId = deviceId,
        page = page,
    )

    private val points = ArrayList<StrokePoint>(64)
    private var startTimeMs: Long = 0L
    private var lastT: Int = 0
    private var finished: Boolean = false

    val pointCount: Int get() = points.size

    /**
     * Adds a single sample in cell-local coordinates (same units as [cellFrame]).
     *
     * @param x X coordinate in cell-local units
     * @param y Y coordinate in cell-local units
     * @param pressure Raw pressure (clamped to `0f..1f` and quantized to `0..1000`)
     * @param eventTimeMs Monotonic event timestamp in milliseconds (e.g. `MotionEvent.getEventTime()`)
     * @return `true` if the point was kept, `false` if discarded as a post-rounding `(x, y, t)` duplicate.
     */
    fun addPoint(x: Double, y: Double, pressure: Float, eventTimeMs: Long): Boolean {
        check(!finished) { "StrokeRecorder has already been finished" }
        val u = cellFrame.toU(x, y)
        val p = if (pressure.isFinite()) {
            (pressure.coerceIn(0f, 1f) * InkFormat.MAX_PRESSURE).roundToInt()
        } else {
            0
        }

        val t: Int
        if (points.isEmpty()) {
            startTimeMs = eventTimeMs
            t = 0
        } else {
            val rawDelta = (eventTimeMs - startTimeMs).coerceAtLeast(0L)
            val clampedDelta = rawDelta.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            t = maxOf(lastT, clampedDelta)
            val prev = points[points.size - 1]
            if (prev.x == u.x && prev.y == u.y && prev.t == t) {
                return false
            }
        }

        points.add(StrokePoint(x = u.x, y = u.y, p = p, t = t))
        lastT = t
        return true
    }

    fun addPoint(x: Float, y: Float, pressure: Float, eventTimeMs: Long): Boolean =
        addPoint(x.toDouble(), y.toDouble(), pressure, eventTimeMs)

    /**
     * Finalizes the stroke and returns an immutable [InkStroke], or `null` if no points were recorded.
     */
    fun finish(
        createdAt: Long,
        id: String = UUID.randomUUID().toString().lowercase(),
    ): InkStroke? {
        check(!finished) { "StrokeRecorder has already been finished" }
        finished = true
        if (points.isEmpty()) return null
        return InkStroke(
            id = id.lowercase(),
            v = InkFormat.CURRENT_VERSION,
            date = date,
            page = page,
            tool = tool.code,
            color = color,
            widthU = widthU,
            frameWidthUm = frameWidthUm,
            points = points.toList(),
            author = author,
            deviceId = deviceId,
            createdAt = createdAt,
        )
    }

    /** Discards all recorded points (e.g. on palm rejection or `ACTION_CANCEL`). */
    fun cancel() {
        points.clear()
        startTimeMs = 0L
        lastT = 0
        finished = true
    }

    private companion object {
        val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
    }
}
