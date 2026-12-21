package com.thaicalendar.desk.ink

import com.thaicalendar.desk.spike.InputTool
import java.time.LocalDate
import kotlin.math.hypot

/**
 * Pure-Kotlin state machine แยกท่าทางในช่องวันบนหน้าเดือน (EXPERIENCE.md, R-002, A8):
 * - ลากเกิน `8dp` → เขียน/ลบทันที และจะไม่กลายเป็นการขยายอีกแม้หยุดนิ่งกลางเส้น
 * - แตะสั้นในช่อง (ยกก่อน `600ms`, ขยับ ≤ `8dp`, นอกพื้นที่เลขวันที่) → จุดหมึก
 * - แตะสั้นบนเลขวันที่ (`≥ 72×48dp` กึ่งกลางที่ตัวเลข จำกัดในกรอบช่อง, ยกก่อน `600ms`, ขยับ ≤ `8dp`) → เปิด `day-sheet` ไม่เกิดจุดหมึก
 *   (ขณะเลือกยางลบ แตะสั้นบนเลขวันที่เปิด `day-sheet` ได้พร้อมยางลบเดิม; ลาก > `8dp` ลบตามปกติ; แตะค้างกลางช่องไม่เปิดเมื่อเป็นยางลบ)
 * - แตะค้างในช่อง (ปากกา/นิ้ว นิ่งภายใน `8dp` ครบ `600ms`) → ยกเลิกจุดหมึกชั่วคราว (ไม่บันทึก) แล้วเปิด `day-sheet`
 * - กันขยายโดยไม่ตั้งใจ (A8): ภายใน `1,000ms` (`elapsedRealtimeMillis`) หลังยกปากกา/นิ้วจากเส้นก่อนในช่องเดียวกัน
 *   การแตะเลขวันที่และการแตะค้างถือเป็นการเขียน (ไม่เปิด `day-sheet`)
 */
class CellGestureDisambiguator(
    val touchSlopDp: Float = DEFAULT_TOUCH_SLOP_DP,
    val longPressTimeoutMs: Long = DEFAULT_LONG_PRESS_TIMEOUT_MS,
    val accidentalZoomGuardMs: Long = DEFAULT_ACCIDENTAL_ZOOM_GUARD_MS,
) {
    sealed interface DownDecision {
        /** เริ่มเขียนทันที; ถ้า [armLongPress] == true ให้ตั้ง timer [longPressTimeoutMs] */
        data class ImmediateWrite(val armLongPress: Boolean) : DownDecision

        /** แตะลงบนเลขวันที่ (โหมดปากกา): หน่วงการเริ่มเส้นไว้จนกว่าจะลากเกิน slop เพื่อไม่ให้เกิดจุดหมึกเมื่อแตะสั้น */
        data class DeferPenOnDayNumber(val armLongPress: Boolean) : DownDecision

        /** แตะลงบนเลขวันที่ (โหมดยางลบ): หน่วงการเริ่มลบไว้จนกว่าจะลากเกิน slop เพื่อไม่ให้ลบเส้นใต้เลขตอนแตะเปิด day-sheet */
        data object DeferEraserOnDayNumber : DownDecision

        /** เริ่มลบทันที (นอกเลขวันที่ หรืออยู่ในช่วงกันขยาย 1 วิ) */
        data object ImmediateErase : DownDecision
    }

    sealed interface MoveDecision {
        data object NotTracking : MoveDecision

        /** ยังนิ่งในกรอบ slop ของการหน่วงปากกา/ยางลบ (ยังไม่ต้องวาดหรือลบ) */
        data object StillPendingDeferred : MoveDecision

        /** ยังนิ่งในกรอบ slop ของการเขียนปกติ (วาดต่อได้และคง timer 600ms ไว้) */
        data object ContinueDrawStillPendingLongPress : MoveDecision

        /** ลากเกิน slop จากการหน่วงบนเลขวันที่ (ปากกา): ให้เริ่มเส้นจากจุด DOWN แรกพร้อมทุกจุดที่เก็บไว้ */
        data class CommitDeferredPen(
            val placement: DayCellPlacement,
            val tool: InputTool,
            val bufferedSamples: List<TouchSample>,
        ) : MoveDecision

        /** ลากเกิน slop จากการหน่วงบนเลขวันที่ (ยางลบ): ให้เริ่มลบจากจุด DOWN แรกผ่านทุกจุด */
        data class CommitDeferredEraser(
            val tool: InputTool,
            val downX: Float,
            val downY: Float,
            val samples: List<TouchSample>,
        ) : MoveDecision

        /** ลากเกิน slop ระหว่างเขียนปกติ: ยกเลิก timer 600ms แล้วเขียนต่อ (จะไม่เปิด day-sheet อีก) */
        data object CancelLongPressAndContinueDraw : MoveDecision
    }

    sealed interface UpDecision {
        data object NotTracking : UpDecision
        data class Canceled(val wasDeferred: Boolean) : UpDecision
        data class OpenDaySheet(val date: LocalDate, val cancelLiveStroke: Boolean) : UpDecision
        data object FinishNormalStroke : UpDecision
        data class CommitDeferredPenAndFinish(
            val placement: DayCellPlacement,
            val tool: InputTool,
            val bufferedSamples: List<TouchSample>,
        ) : UpDecision

        data class CommitDeferredEraserAndFinish(
            val tool: InputTool,
            val downX: Float,
            val downY: Float,
            val upX: Float,
            val upY: Float,
        ) : UpDecision
    }

    sealed interface TimeoutDecision {
        data object Ignored : TimeoutDecision
        data class OpenDaySheet(val date: LocalDate, val cancelLiveStroke: Boolean) : TimeoutDecision
    }

    private sealed class PendingState(
        val pointerId: Int,
        val placement: DayCellPlacement,
        val tool: InputTool,
        val downX: Float,
        val downY: Float,
    ) {
        class PenOnDayNumber(
            pointerId: Int,
            placement: DayCellPlacement,
            tool: InputTool,
            downX: Float,
            downY: Float,
            firstSample: TouchSample,
        ) : PendingState(pointerId, placement, tool, downX, downY) {
            val bufferedSamples: ArrayList<TouchSample> = ArrayList<TouchSample>(8).apply { add(firstSample) }
        }

        class PenInCell(
            pointerId: Int,
            placement: DayCellPlacement,
            tool: InputTool,
            downX: Float,
            downY: Float,
        ) : PendingState(pointerId, placement, tool, downX, downY)

        class EraserOnDayNumber(
            pointerId: Int,
            placement: DayCellPlacement,
            tool: InputTool,
            downX: Float,
            downY: Float,
        ) : PendingState(pointerId, placement, tool, downX, downY)
    }

    private var pending: PendingState? = null
    private var lastStrokeDateIso: String? = null
    private var lastStrokeEndElapsedMs: Long = Long.MIN_VALUE

    val pendingPointerId: Int?
        get() = pending?.pointerId

    val isDeferredPending: Boolean
        get() = pending is PendingState.PenOnDayNumber || pending is PendingState.EraserOnDayNumber

    val pendingTool: InputTool?
        get() = pending?.tool

    val isPendingDeferredEraser: Boolean
        get() = pending is PendingState.EraserOnDayNumber

    /** ตรวจว่าช่อง [dateIso] ยังอยู่ในช่วงกันขยายโดยไม่ตั้งใจ 1 วินาที (A8) หรือไม่ */
    fun isWithinAccidentalZoomGuard(dateIso: String, nowElapsedMs: Long): Boolean {
        if (lastStrokeDateIso != dateIso) return false
        val elapsed = nowElapsedMs - lastStrokeEndElapsedMs
        return elapsed in 0L until accidentalZoomGuardMs
    }

    /** บันทึกเวลายกปากกา/นิ้วหลังจบเส้นในช่อง [dateIso] (เฉพาะเส้นที่บันทึกจริง ไม่รวมเส้นที่ถูกยกเลิก) */
    fun recordStrokeFinished(dateIso: String, nowElapsedMs: Long) {
        lastStrokeDateIso = dateIso
        lastStrokeEndElapsedMs = nowElapsedMs
    }

    fun onPointerDown(
        pointerId: Int,
        tool: InputTool,
        erasing: Boolean,
        placement: DayCellPlacement?,
        x: Float,
        y: Float,
        pressure: Float,
        eventTimeMs: Long,
        nowElapsedMs: Long,
        isInsideDayNumber: Boolean,
    ): DownDecision {
        pending = null
        if (placement == null) {
            return if (erasing) DownDecision.ImmediateErase else DownDecision.ImmediateWrite(armLongPress = false)
        }
        val guarded = isWithinAccidentalZoomGuard(placement.dateIso, nowElapsedMs)
        if (erasing) {
            if (isInsideDayNumber && !guarded) {
                pending = PendingState.EraserOnDayNumber(
                    pointerId = pointerId,
                    placement = placement,
                    tool = tool,
                    downX = x,
                    downY = y,
                )
                return DownDecision.DeferEraserOnDayNumber
            }
            return DownDecision.ImmediateErase
        }

        if (guarded) {
            // A8: ภายใน 1 วินาทีหลังยกปากกาในช่องเดิม → เขียนทันที ไม่เปิด day-sheet
            return DownDecision.ImmediateWrite(armLongPress = false)
        }

        if (isInsideDayNumber) {
            pending = PendingState.PenOnDayNumber(
                pointerId = pointerId,
                placement = placement,
                tool = tool,
                downX = x,
                downY = y,
                firstSample = TouchSample(x = x, y = y, pressure = pressure, eventTimeMs = eventTimeMs),
            )
            return DownDecision.DeferPenOnDayNumber(armLongPress = true)
        }

        pending = PendingState.PenInCell(
            pointerId = pointerId,
            placement = placement,
            tool = tool,
            downX = x,
            downY = y,
        )
        return DownDecision.ImmediateWrite(armLongPress = true)
    }

    fun onPointerMove(
        pointerId: Int,
        samples: List<TouchSample>,
        density: Float,
    ): MoveDecision {
        val state = pending ?: return MoveDecision.NotTracking
        if (state.pointerId != pointerId) return MoveDecision.NotTracking

        val slopPx = touchSlopDp * density
        var exceededSlop = false
        for (sample in samples) {
            if (!sample.x.isFinite() || !sample.y.isFinite()) continue
            if (hypot(sample.x - state.downX, sample.y - state.downY) > slopPx) {
                exceededSlop = true
                break
            }
        }

        return when (state) {
            is PendingState.PenOnDayNumber -> {
                for (sample in samples) {
                    if (sample.x.isFinite() && sample.y.isFinite()) {
                        state.bufferedSamples.add(sample)
                    }
                }
                if (exceededSlop) {
                    pending = null
                    MoveDecision.CommitDeferredPen(
                        placement = state.placement,
                        tool = state.tool,
                        bufferedSamples = state.bufferedSamples.toList(),
                    )
                } else {
                    MoveDecision.StillPendingDeferred
                }
            }
            is PendingState.EraserOnDayNumber -> {
                if (exceededSlop) {
                    pending = null
                    MoveDecision.CommitDeferredEraser(
                        tool = state.tool,
                        downX = state.downX,
                        downY = state.downY,
                        samples = samples,
                    )
                } else {
                    MoveDecision.StillPendingDeferred
                }
            }
            is PendingState.PenInCell -> {
                if (exceededSlop) {
                    pending = null
                    MoveDecision.CancelLongPressAndContinueDraw
                } else {
                    MoveDecision.ContinueDrawStillPendingLongPress
                }
            }
        }
    }

    fun onPointerUp(
        pointerId: Int,
        x: Float,
        y: Float,
        pressure: Float,
        eventTimeMs: Long,
        isCanceledFlag: Boolean,
        density: Float,
    ): UpDecision {
        val state = pending ?: return UpDecision.NotTracking
        if (state.pointerId != pointerId) return UpDecision.NotTracking
        pending = null

        val wasDeferred = state is PendingState.PenOnDayNumber || state is PendingState.EraserOnDayNumber
        if (isCanceledFlag) {
            return UpDecision.Canceled(wasDeferred = wasDeferred)
        }

        val slopPx = touchSlopDp * density
        val exceededSlop = x.isFinite() && y.isFinite() &&
            hypot(x - state.downX, y - state.downY) > slopPx

        return when (state) {
            is PendingState.PenOnDayNumber -> {
                if (exceededSlop) {
                    state.bufferedSamples.add(TouchSample(x = x, y = y, pressure = pressure, eventTimeMs = eventTimeMs))
                    UpDecision.CommitDeferredPenAndFinish(
                        placement = state.placement,
                        tool = state.tool,
                        bufferedSamples = state.bufferedSamples.toList(),
                    )
                } else {
                    UpDecision.OpenDaySheet(date = state.placement.date, cancelLiveStroke = false)
                }
            }
            is PendingState.EraserOnDayNumber -> {
                if (exceededSlop) {
                    UpDecision.CommitDeferredEraserAndFinish(
                        tool = state.tool,
                        downX = state.downX,
                        downY = state.downY,
                        upX = x,
                        upY = y,
                    )
                } else {
                    UpDecision.OpenDaySheet(date = state.placement.date, cancelLiveStroke = false)
                }
            }
            is PendingState.PenInCell -> UpDecision.FinishNormalStroke
        }
    }

    /** เรียกเมื่อ timer `600ms` ครบกำหนดขณะยังนิ่งในกรอบ `8dp` */
    fun onLongPressTimeout(pointerId: Int): TimeoutDecision {
        val state = pending ?: return TimeoutDecision.Ignored
        if (state.pointerId != pointerId) return TimeoutDecision.Ignored
        return when (state) {
            is PendingState.PenOnDayNumber -> {
                pending = null
                TimeoutDecision.OpenDaySheet(date = state.placement.date, cancelLiveStroke = false)
            }
            is PendingState.PenInCell -> {
                pending = null
                TimeoutDecision.OpenDaySheet(date = state.placement.date, cancelLiveStroke = true)
            }
            is PendingState.EraserOnDayNumber -> TimeoutDecision.Ignored
        }
    }

    fun cancel() {
        pending = null
    }

    companion object {
        const val DEFAULT_TOUCH_SLOP_DP: Float = 8f
        const val DEFAULT_LONG_PRESS_TIMEOUT_MS: Long = 600L
        const val DEFAULT_ACCIDENTAL_ZOOM_GUARD_MS: Long = 1_000L
    }
}
