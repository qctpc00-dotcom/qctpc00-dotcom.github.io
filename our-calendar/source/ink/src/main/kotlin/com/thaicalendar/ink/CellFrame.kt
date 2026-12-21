package com.thaicalendar.ink

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/** Integer coordinate in canonical frame units (u). Origin (0, 0) is top-left of the canonical frame. */
data class UPoint(val x: Int, val y: Int)

/** Floating-point coordinate in cell-local units (dp or px, matching the [CellFrame] construction units). */
data class CellPoint(val x: Double, val y: Double)

/**
 * Canonical coordinate frame for a single calendar day cell or day-sheet.
 *
 * Per `ink-data-format.md`:
 * - Canonical frame width is always 10,000u.
 * - Canonical frame height is `40,000 / rows` (where `rows` is 4, 5, or 6 depending solely on the month,
 *   with weeks starting on Sunday).
 * - Fitted into the actual cell/sheet with a single uniform scale (`min(cellWidth / 10000, cellHeight / frameHeightU)`),
 *   bottom-aligned and horizontally centered so handwriting never distorts across aspect ratios.
 * - Out-of-bounds points (negative or > frame size) are preserved verbatim.
 */
class CellFrame(
    val rows: Int,
    val cellWidth: Double,
    val cellHeight: Double,
) {
    init {
        require(rows in 4..6) { "rows must be 4, 5, or 6, got $rows" }
        require(cellWidth > 0.0 && cellWidth.isFinite()) { "cellWidth must be finite and > 0, got $cellWidth" }
        require(cellHeight > 0.0 && cellHeight.isFinite()) { "cellHeight must be finite and > 0, got $cellHeight" }
    }

    val frameWidthU: Double = FRAME_WIDTH_U.toDouble()
    val frameHeightU: Double = frameHeightU(rows)

    /** Uniform scale converting 1u into cell units (dp or px). */
    val scale: Double = minOf(cellWidth / frameWidthU, cellHeight / frameHeightU)

    init {
        require(scale > 0.0 && scale.isFinite()) {
            "scale must be finite and > 0 (cell dimensions too small: ${cellWidth}x${cellHeight}), got $scale"
        }
    }

    /** Top-left X of the canonical frame inside the cell (horizontally centered). */
    val originX: Double = (cellWidth - frameWidthU * scale) / 2.0

    /** Top-left Y of the canonical frame inside the cell (bottom-aligned). */
    val originY: Double = cellHeight - frameHeightU * scale

    /** Width of the fitted canonical frame in cell units. */
    val fittedFrameWidth: Double = frameWidthU * scale

    /** Height of the fitted canonical frame in cell units. */
    val fittedFrameHeight: Double = frameHeightU * scale

    /** Converts a cell-local coordinate into canonical integer units (u). */
    fun toU(x: Double, y: Double): UPoint {
        require(x.isFinite() && y.isFinite()) { "Coordinates must be finite, got ($x, $y)" }
        return UPoint(
            x = ((x - originX) / scale).roundToInt(),
            y = ((y - originY) / scale).roundToInt(),
        )
    }

    fun toU(x: Float, y: Float): UPoint = toU(x.toDouble(), y.toDouble())

    /** Converts a canonical coordinate (u) back into cell-local units. */
    fun fromU(xU: Int, yU: Int): CellPoint = CellPoint(
        x = xU * scale + originX,
        y = yU * scale + originY,
    )

    fun fromU(point: UPoint): CellPoint = fromU(point.x, point.y)

    /** Converts a physical stroke width (in the same units as [cellWidth]/[cellHeight]) into canonical u. */
    fun widthToU(widthInCellUnits: Double): Int {
        require(widthInCellUnits > 0.0 && widthInCellUnits.isFinite()) {
            "widthInCellUnits must be finite and > 0, got $widthInCellUnits"
        }
        return (widthInCellUnits / scale).roundToInt().coerceAtLeast(1)
    }

    /**
     * Converts a stored [widthU] into display width in cell units, clamping to [minWidth] if specified.
     * For day-sheet display, pass `minWidth = 0.0`.
     */
    fun displayWidth(widthU: Int, minWidth: Double = 0.0): Double {
        require(widthU > 0) { "widthU must be > 0, got $widthU" }
        require(minWidth >= 0.0 && minWidth.isFinite()) { "minWidth must be finite and >= 0, got $minWidth" }
        return maxOf(minWidth, widthU * scale)
    }

    /** Month-view display width in dp (enforces the 1.25dp floor). Use when [CellFrame] is constructed in dp. */
    fun monthViewDisplayWidthDp(widthU: Int): Double =
        displayWidth(widthU, MONTH_VIEW_MIN_STROKE_WIDTH_DP)

    /** Month-view display width in px (enforces the 1.25dp floor). Use when [CellFrame] is constructed in px. */
    fun monthViewDisplayWidthPx(widthU: Int, density: Double): Double {
        require(density > 0.0 && density.isFinite()) { "density must be finite and > 0, got $density" }
        return displayWidth(widthU, MONTH_VIEW_MIN_STROKE_WIDTH_DP * density)
    }

    /** Day-sheet display width (no 1.25dp floor). */
    fun daySheetDisplayWidth(widthU: Int): Double = displayWidth(widthU, 0.0)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CellFrame) return false
        return rows == other.rows &&
            cellWidth == other.cellWidth &&
            cellHeight == other.cellHeight
    }

    override fun hashCode(): Int {
        var result = rows
        result = 31 * result + cellWidth.hashCode()
        result = 31 * result + cellHeight.hashCode()
        return result
    }

    override fun toString(): String =
        "CellFrame(rows=$rows, cellWidth=$cellWidth, cellHeight=$cellHeight)"

    companion object {
        const val FRAME_WIDTH_U: Int = 10_000
        const val FRAME_HEIGHT_NUMERATOR_U: Double = 40_000.0
        const val MONTH_VIEW_MIN_STROKE_WIDTH_DP: Double = 1.25
        private const val MICRONS_PER_INCH: Double = 25_400.0

        /** Number of calendar week rows (4, 5, or 6) in the given Gregorian month, with Sunday as first day of week. */
        fun rowsInMonth(year: Int, month: Int): Int {
            val ym = YearMonth.of(year, month)
            // java.time.DayOfWeek: MONDAY=1 .. SATURDAY=6, SUNDAY=7 -> modulo 7 maps Sunday to 0.
            val firstDayOffset = ym.atDay(1).dayOfWeek.value % 7
            return (firstDayOffset + ym.lengthOfMonth() + 6) / 7
        }

        fun rowsInMonth(date: LocalDate): Int = rowsInMonth(date.year, date.monthValue)

        fun rowsInMonth(dateIso: String): Int = rowsInMonth(LocalDate.parse(dateIso))

        fun frameHeightU(rows: Int): Double {
            require(rows in 4..6) { "rows must be 4, 5, or 6, got $rows" }
            return FRAME_HEIGHT_NUMERATOR_U / rows
        }

        fun forDate(date: LocalDate, cellWidth: Double, cellHeight: Double): CellFrame =
            CellFrame(rows = rowsInMonth(date), cellWidth = cellWidth, cellHeight = cellHeight)

        fun forDate(dateIso: String, cellWidth: Double, cellHeight: Double): CellFrame =
            forDate(LocalDate.parse(dateIso), cellWidth, cellHeight)

        /**
         * Computes the physical width of the canonical frame in micrometers (for `frameWidthUm`).
         * Returns 0 when physical DPI is unknown or invalid.
         */
        fun frameWidthUm(frameWidthPx: Double, xdpi: Double): Int {
            if (!frameWidthPx.isFinite() || !xdpi.isFinite() || frameWidthPx <= 0.0 || xdpi <= 0.0) return 0
            return ((frameWidthPx / xdpi) * MICRONS_PER_INCH).roundToInt().coerceAtLeast(0)
        }
    }
}
