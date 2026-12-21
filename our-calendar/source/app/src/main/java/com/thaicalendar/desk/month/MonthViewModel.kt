package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.ink.InMemoryToolPreferences
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.NoOpInkRepository
import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.desk.ink.ToolMode
import com.thaicalendar.desk.ink.ToolPreferences
import com.thaicalendar.desk.ink.ToolState
import com.thaicalendar.desk.ink.UndoHistory
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.ink.CustomSticker
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.inkstore.CustomStickerDraft
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.StickerDraft
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.util.EnumMap
import java.util.UUID

/**
 * ตัวคุมสถานะหน้าเดือน:
 * - พลิกเดือน, ปุ่ม "กลับวันนี้", คืนเดือนอัตโนมัติเมื่อไม่แตะ 2 นาที (A9)
 * - ย้าย today-mark / พลิกเดือนตอนเที่ยงคืน (รอจนยกปากกาผ่าน [setDrawingInProgress])
 * - ดึงอัปเดตวันหยุดแบบเงียบผ่าน [HolidayDataProvider.refreshIfStale]
 * - โหลดลายมือของเดือนแบบ async ไม่บล็อกการเขียน, เขียนเส้นทันทีที่ `ACTION_UP` พร้อม optimistic pending + rollback เมื่อเขียนล้มเหลว,
 *   และจัดลำดับ `notice-bar` 5 ขั้น (A15 / A7 / ปีขาดข้อมูลวันหยุด)
 * - Story 7: เครื่องมือ ([toolState] แยกจาก [uiState]) ปากกา 3 สี (จำสีผ่าน [ToolPreferences]) ยางลบ (คืนเป็นปากกา 30 วิ A9)
 *   และย้อนกลับหลายขั้น (A10: เฉพาะเดือนที่เห็น หมดอายุ 10 นาทีด้วย `elapsedRealtimeMillis`) ผ่าน `InkRepository.erase/undo`
 *   แสดงผลแบบ optimistic (ซ่อน/คืนเส้นทันที) และ rollback + `notice-bar` เมื่อเก็บไม่สำเร็จโดยไม่เสียขั้นย้อนกลับ
 * - Story 7 improve: ทำซ้ำ ([redo]) ขั้นที่เพิ่งย้อน ขอบเขตเดียวกับย้อนกลับ ล้างเมื่อเขียน/ลบใหม่หรือหมดอายุ
 */
class MonthViewModel(
    calendarEngine: CalendarEngine,
    private val holidayProvider: HolidayDataProvider,
    private val clock: AppClock,
    private val inkRepository: InkRepository = NoOpInkRepository,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    initialShowChineseCalendar: Boolean = true,
    initialDisplayedMonth: YearMonth? = null,
    /** ใช้เทียบ/รวมรายการเส้นจาก DB นอก main thread (ค่าเริ่มต้นตาม [ioDispatcher] เพื่อให้เทสต์ฉีด dispatcher เดียวได้) */
    private val computeDispatcher: CoroutineDispatcher = ioDispatcher,
    private val toolPreferences: ToolPreferences = InMemoryToolPreferences(),
) : AutoCloseable, HolidayEditor {

    constructor(
        holidayRepository: HolidayRepository,
        clock: AppClock,
        inkRepository: InkRepository = NoOpInkRepository,
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        initialShowChineseCalendar: Boolean = true,
        initialDisplayedMonth: YearMonth? = null,
        computeDispatcher: CoroutineDispatcher = ioDispatcher,
        toolPreferences: ToolPreferences = InMemoryToolPreferences(),
    ) : this(
        calendarEngine = CalendarEngine.withAdditionalThaiYearTypes(
            holidayRepository.additionalThaiYearTypes(),
        ).engine,
        holidayProvider = HolidayRepositoryDataProvider(holidayRepository),
        clock = clock,
        inkRepository = inkRepository,
        mainDispatcher = mainDispatcher,
        ioDispatcher = ioDispatcher,
        initialShowChineseCalendar = initialShowChineseCalendar,
        initialDisplayedMonth = initialDisplayedMonth,
        computeDispatcher = computeDispatcher,
        toolPreferences = toolPreferences,
    )

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private var calendarEngine: CalendarEngine = calendarEngine
    private var currentToday: LocalDate = clock.today()
    private var displayedMonth: YearMonth = initialDisplayedMonth ?: YearMonth.from(currentToday)
    private var showChineseCalendar: Boolean = initialShowChineseCalendar
    private var lastDirection: MonthNavigationDirection = MonthNavigationDirection.NONE

    private var isDrawingInProgressFlag: Boolean = false
    private var reminderUnavailable: Boolean = false

    /**
     * Story 13: เรียกบน main เมื่อข้อมูลวันหยุดเปลี่ยน (ดึงใหม่สำเร็จแบบเงียบ/จากหน้าการตั้งค่า หรือแก้วันหยุด)
     * เพื่อให้ตัวตั้งเวลาเตือนคำนวณครั้งเตือนถัดไปใหม่
     */
    var onHolidayDataChanged: (() -> Unit)? = null

    /** Story 20/21: เรียกบน main เมื่อข้อมูลสติ๊กเกอร์เปลี่ยน เพื่อตั้งเวลาเตือนครั้งถัดไปใหม่ */
    var onStickerDataChanged: (() -> Unit)? = null
    private var pendingMidnightRollover: Boolean = false
    private var pendingAutoReturn: Boolean = false

    private var dbStrokesForDisplayedMonth: List<InkStroke> = emptyList()
    private var dbStickersForDisplayedMonth: Map<LocalDate, List<ResolvedSticker>> = emptyMap()
    private var dbCustomStickers: List<CustomSticker> = emptyList()
    private var dbFrequentStickerTypes: List<StickerType> = MonthUiState.DEFAULT_FREQUENT_STICKER_TYPES
    private val stickerMutationMutex = Mutex()
    private var stickerMutationGeneration: Long = 0L
    private val pendingStrokes: LinkedHashMap<String, InkStroke> = LinkedHashMap()
    private val inFlightWriteIds: HashSet<String> = HashSet()
    private var currentStoreHealth: StoreHealth = inkRepository.health.value
    private var transientWriteFailureHealth: StoreHealth? = null
    private var lastLocalWriteMs: Long? = null

    private var autoReturnJob: Job? = null
    private var midnightJob: Job? = null
    private var refreshJob: Job? = null
    private var strokeLoadJob: Job? = null
    private var stickerLoadJob: Job? = null
    private var customStickerLoadJob: Job? = null
    private var frequentStickerLoadJob: Job? = null
    private var healthJob: Job? = null
    private var lastLocalWriteJob: Job? = null

    // ---- Story 8: day-sheet (ขยายช่องวัน) ----
    private var openedDayDate: LocalDate? = null
    private var openedDayPage: Int = 0
    private var openedDayPageCount: Int = 1
    private var daySheetAutoCollapseJob: Job? = null
    private var daySheetLastInteractElapsedMs: Long = 0L
    private var pendingDaySheetAutoCollapse: Boolean = false

    // ---- Story 7: เครื่องมือและย้อนกลับ ----
    private var toolMode: ToolMode = ToolMode.PEN
    private var penColor: PenColor = try {
        toolPreferences.loadPenColor()
    } catch (_: Throwable) {
        PenColor.DEFAULT
    }
    private val penBrushSizes: MutableMap<PenColor, PenBrushSize> = EnumMap<PenColor, PenBrushSize>(PenColor::class.java).apply {
        for (color in PenColor.entries) {
            put(
                color,
                try {
                    toolPreferences.loadPenBrushSize(color)
                } catch (_: Throwable) {
                    PenBrushSize.DEFAULT
                },
            )
        }
    }
    private var isBrushSizePopoverOpen: Boolean = false
    private val undoHistory = UndoHistory()

    /** เส้นที่ซ่อนแบบ optimistic (ลบ/ย้อนการเขียน) จนกว่า DB ส่งรายการที่ไม่มีเส้นนั้น */
    private class HiddenEntry(var inFlight: Boolean, var seenPresent: Boolean)

    /** เส้นที่คืนแบบ optimistic (ย้อนการลบ) จนกว่า DB ส่งรายการที่มีเส้นนั้น */
    private class RestoredEntry(val stroke: InkStroke, var inFlight: Boolean, var seenAbsent: Boolean)

    private val hiddenStrokes: HashMap<String, HiddenEntry> = HashMap()
    private val restoredStrokes: LinkedHashMap<String, RestoredEntry> = LinkedHashMap()
    private var eraserTimerJob: Job? = null
    private var eraserLastUseElapsedMs: Long = 0L
    private var pendingEraserRevert: Boolean = false
    private var undoExpiryJob: Job? = null

    private val _toolState = MutableStateFlow(
        ToolState(
            mode = ToolMode.PEN,
            penColor = penColor,
            penBrushSizes = penBrushSizes.toMap(),
            isBrushSizePopoverOpen = false,
            canUndo = false,
        ),
    )
    val toolState: StateFlow<ToolState> = _toolState.asStateFlow()

    private val _isDrawingInProgress = MutableStateFlow(false)
    val isDrawingInProgress: StateFlow<Boolean> = _isDrawingInProgress.asStateFlow()

    private val _uiState = MutableStateFlow(buildState())
    val uiState: StateFlow<MonthUiState> = _uiState.asStateFlow()

    init {
        if (displayedMonth != YearMonth.from(currentToday)) {
            restartAutoReturnTimer()
        }
        startMidnightWatcher()
        launchSilentHolidayRefresh()
        observeStoreHealth()
        refreshLastLocalWrite()
        observeDisplayedMonthStrokes()
        observeDisplayedMonthStickers()
        observeCustomStickers()
        observeFrequentStickerTypes()
    }

    fun currentEpochMillis(): Long = clock.epochMillis()

    fun goToNextMonth() {
        navigateTo(displayedMonth.plusMonths(1), MonthNavigationDirection.NEXT)
    }

    fun goToPreviousMonth() {
        navigateTo(displayedMonth.minusMonths(1), MonthNavigationDirection.PREVIOUS)
    }

    fun goToMonth(target: YearMonth) {
        if (target == displayedMonth) {
            onUserInteraction()
            return
        }
        val dir = if (target.isAfter(displayedMonth)) {
            MonthNavigationDirection.NEXT
        } else {
            MonthNavigationDirection.PREVIOUS
        }
        navigateTo(target, dir)
    }

    fun returnToToday() {
        val todayMonth = YearMonth.from(currentToday)
        if (displayedMonth == todayMonth) {
            cancelAutoReturnTimer()
            return
        }
        val dir = if (todayMonth.isAfter(displayedMonth)) {
            MonthNavigationDirection.NEXT
        } else {
            MonthNavigationDirection.PREVIOUS
        }
        navigateTo(todayMonth, dir)
    }

    fun setShowChineseCalendar(show: Boolean) {
        if (showChineseCalendar == show) return
        showChineseCalendar = show
        lastDirection = MonthNavigationDirection.NONE
        rebuildState()
    }

    /** Story 9: ดึงข้อมูลวันหยุดใหม่ทันทีจากหน้าการตั้งค่า → วันหยุด และอัปเดตหน้าเดือนหากได้ชุดใหม่ */
    suspend fun refreshHolidaysNow(): HolidayRefreshResult {
        val result = withContext(ioDispatcher) {
            holidayProvider.refreshNow(clock.instant())
        }
        if (result is HolidayRefreshResult.Updated && result.appliedAsActive) {
            val refreshedEngine = withContext(ioDispatcher) {
                CalendarEngine.withAdditionalThaiYearTypes(
                    holidayProvider.additionalThaiYearTypes(),
                ).engine
            }
            withContext(mainDispatcher) {
                calendarEngine = refreshedEngine
                lastDirection = MonthNavigationDirection.NONE
                rebuildState()
                onHolidayDataChanged?.invoke()
            }
        }
        return result
    }

    // ---- Story 9 improve: แก้วันหยุดจากหน้าการตั้งค่า → วันหยุด ----

    override fun holidayEditorToday(): LocalDate = currentToday

    override suspend fun holidayEditorYear(gregorianYear: Int): HolidayEditorYear = withContext(ioDispatcher) {
        holidayProvider.holidayEditorYear(gregorianYear)
    }

    override suspend fun upsertHoliday(date: LocalDate, name: String, gov: Boolean, bank: Boolean): HolidayEditResult {
        HolidayEditorRows.validate(name)?.let { return HolidayEditResult.Invalid(it) }
        val trimmed = name.trim()
        return applyHolidayEdit { holidayProvider.upsertHolidayOverride(date, trimmed, gov, bank) }
    }

    override suspend fun disableHoliday(date: LocalDate): HolidayEditResult =
        applyHolidayEdit { holidayProvider.disableHoliday(date) }

    override suspend fun resetHoliday(date: LocalDate): HolidayEditResult =
        applyHolidayEdit { holidayProvider.resetHolidayOverride(date) }

    /** เขียน override บน IO แล้ว rebuild หน้าเดือนบน main; ล้มเหลว → คืน [HolidayEditResult.Failure] ไม่ crash */
    private suspend fun applyHolidayEdit(write: () -> Unit): HolidayEditResult {
        val failure = withContext(ioDispatcher) {
            try {
                write()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                HolidayEditResult.Failure(e.message)
            }
        }
        if (failure != null) return failure
        // เขียนไฟล์สำเร็จแล้ว ต้องอัปเดตหน้าเดือนแม้ผู้เรียก (ฟอร์ม) ถูกยกเลิกระหว่างนั้น
        withContext(NonCancellable + mainDispatcher) {
            lastDirection = MonthNavigationDirection.NONE
            rebuildState()
            onHolidayDataChanged?.invoke()
        }
        return HolidayEditResult.Success
    }

    /** Story 13: เตือนไม่ได้ (ตั้งเวลาไม่ได้หรือเสียงเตือนล่าสุดเล่นไม่ได้) → notice-bar ลำดับท้ายสุด */
    fun setReminderUnavailable(unavailable: Boolean) {
        if (reminderUnavailable == unavailable) return
        reminderUnavailable = unavailable
        lastDirection = MonthNavigationDirection.NONE
        rebuildState()
    }

    /** เรียกเมื่อผู้ใช้แตะหรือโต้ตอบกับหน้าจอ เพื่อรีเซ็ตตัวนับคืนเดือน/ย่อ day-sheet 2 นาที */
    fun onUserInteraction() {
        if (openedDayDate != null) {
            restartDaySheetAutoCollapseTimer()
        } else if (displayedMonth != YearMonth.from(currentToday)) {
            restartAutoReturnTimer()
        }
    }

    /** Story 8/17: เปิด `day-sheet` สำหรับวันที่ [date] ในเดือนที่แสดงอยู่ (เริ่มที่แผ่น [initialPage]) */
    fun openDaySheet(date: LocalDate, initialPage: Int = 0) {
        if (YearMonth.from(date) != displayedMonth) return
        val safePage = initialPage.coerceIn(0, InkFormat.MAX_PAGES_PER_DAY - 1)
        val nonEmptyPages = nonEmptyPagesByDate(mergedStrokesForDisplayedMonth())[date.toString()].orEmpty()
        val targetCount = initialDaySheetPageCount(nonEmptyPages, safePage)
        if (openedDayDate == date) {
            openedDayPage = safePage
            openedDayPageCount = maxOf(openedDayPageCount, targetCount)
            restartDaySheetAutoCollapseTimer()
            rebuildState()
            refreshToolState()
            return
        }
        openedDayDate = date
        openedDayPage = safePage
        openedDayPageCount = targetCount
        lastDirection = MonthNavigationDirection.NONE
        cancelAutoReturnTimer()
        restartDaySheetAutoCollapseTimer()
        rebuildState()
        refreshToolState()
    }

    /** Story 17: สลับไปแผ่นที่ [page] (0-based) ใน `day-sheet` */
    fun selectDaySheetPage(page: Int) {
        if (openedDayDate == null || isDrawingInProgressFlag) return
        if (page !in 0 until openedDayPageCount) return
        onUserInteraction()
        if (openedDayPage == page) return
        openedDayPage = page
        rebuildState()
        refreshToolState()
    }

    fun goToPreviousDaySheetPage() {
        if (openedDayPage > 0) {
            selectDaySheetPage(openedDayPage - 1)
        }
    }

    fun goToNextDaySheetPage() {
        if (openedDayPage + 1 < openedDayPageCount) {
            selectDaySheetPage(openedDayPage + 1)
        }
    }

    /** Story 17: เพิ่มแผ่นใหม่ในหน่วยความจำ (+1 สูงสุด 10 แผ่น) แล้วย้ายไปแผ่นใหม่ทันที */
    fun addDaySheetPage() {
        if (openedDayDate == null || isDrawingInProgressFlag) return
        if (openedDayPageCount >= InkFormat.MAX_PAGES_PER_DAY) return
        onUserInteraction()
        openedDayPageCount += 1
        openedDayPage = openedDayPageCount - 1
        rebuildState()
        refreshToolState()
    }

    /** Story 8: ย่อ `day-sheet` กลับหน้าเดือน (ถ้าอยู่เดือนอื่น เริ่มนับ 2 นาทีกลับเดือนปัจจุบันต่อ) */
    fun closeDaySheet() {
        if (openedDayDate == null) return
        openedDayDate = null
        openedDayPage = 0
        openedDayPageCount = 1
        lastDirection = MonthNavigationDirection.NONE
        cancelDaySheetAutoCollapseTimer()
        if (displayedMonth != YearMonth.from(currentToday)) {
            restartAutoReturnTimer()
        }
        rebuildState()
        refreshToolState()
    }

    /** Story 20: แปะสติ๊กเกอร์ใหม่ลงดิสก์ทันทีแบบเพิ่มอย่างเดียว */
    fun addSticker(
        date: LocalDate,
        type: StickerType,
        recurrence: StickerRecurrence = StickerRecurrence.NONE,
        remind: Boolean = true,
    ) {
        onUserInteraction()
        val draft = StickerDraft(
            type = type,
            anchorDate = date.toString(),
            recurrence = recurrence,
            remind = remind,
        )
        runStickerMutation { inkRepository.addSticker(draft) }
    }

    /** Story 21: สร้าง Custom Sticker ใหม่ลงคลัง */
    fun createCustomSticker(
        label: String,
        iconKey: String,
        colorKey: String,
    ) {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return
        onUserInteraction()
        val draft = CustomStickerDraft(
            label = trimmed,
            iconKey = iconKey,
            colorKey = colorKey,
        )
        runStickerMutation { inkRepository.addCustomSticker(draft) }
    }

    /** Story 21: แปะ Custom Sticker ลงวันที่ [date] */
    fun addCustomStickerPlacement(
        customStickerId: String,
        date: LocalDate,
        recurrence: StickerRecurrence = StickerRecurrence.NONE,
        remind: Boolean = true,
    ) {
        onUserInteraction()
        runStickerMutation {
            inkRepository.addCustomStickerPlacement(
                customStickerId = customStickerId,
                anchorDate = date.toString(),
                recurrence = recurrence,
                remind = remind,
            )
        }
    }

    /** Story 21: ลบ Custom Sticker ออกจากคลังเลือก (soft-delete ไม่กระทบวันที่เคยแปะไว้) */
    fun deleteCustomSticker(customStickerId: String) {
        onUserInteraction()
        runStickerMutation { inkRepository.deleteCustomSticker(customStickerId) }
    }

    /** Story 20: ซ่อนสติ๊กเกอร์เฉพาะวันที่ [date] (`skip_date`) */
    fun skipStickerDate(ruleIds: List<String>, date: LocalDate) {
        if (ruleIds.isEmpty()) return
        onUserInteraction()
        runStickerMutation {
            inkRepository.skipStickerDate(ruleIds = ruleIds, dateIso = date.toString())
        }
    }

    /** Story 20: หยุดวนซ้ำสติ๊กเกอร์ตั้งแต่วันที่ [fromDate] เป็นต้นไป (`stop_from`) */
    fun stopStickerFromDate(ruleIds: List<String>, fromDate: LocalDate) {
        if (ruleIds.isEmpty()) return
        onUserInteraction()
        runStickerMutation {
            inkRepository.stopStickerFromDate(ruleIds = ruleIds, fromDateIso = fromDate.toString())
        }
    }

    /** Story 20: สลับเปิด/ปิดการเตือนรายดวงของสติ๊กเกอร์ (`remind_off` / `remind_on`) */
    fun setStickerRemind(ruleIds: List<String>, enabled: Boolean) {
        if (ruleIds.isEmpty()) return
        onUserInteraction()
        runStickerMutation {
            inkRepository.setStickerRemind(ruleIds = ruleIds, enabled = enabled)
        }
    }

    private fun runStickerMutation(block: suspend () -> WriteResult<*>) {
        scope.launch {
            stickerMutationMutex.withLock {
                val targetMonth = displayedMonth
                val targetGeneration = stickerMutationGeneration
                val result = try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    WriteResult.Failure(null, e.message)
                }
                when (result) {
                    is WriteResult.Success -> {
                        transientWriteFailureHealth = null
                        lastLocalWriteMs = maxOfNullable(lastLocalWriteMs, clock.epochMillis())
                        val refreshed = try {
                            inkRepository.getStickers(targetMonth.atDay(1), targetMonth.atEndOfMonth())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                        if (refreshed != null &&
                            displayedMonth == targetMonth &&
                            stickerMutationGeneration == targetGeneration
                        ) {
                            dbStickersForDisplayedMonth = refreshed
                        }
                        rebuildState()
                        onStickerDataChanged?.invoke()
                    }
                    WriteResult.StorageFull, is WriteResult.Failure -> {
                        transientWriteFailureHealth = failureHealth(result)
                        rebuildState()
                    }
                }
            }
        }
    }

    /**
     * ระหว่างที่ปากกา/นิ้วกำลังลากเส้นอยู่ (`true`):
     * ล็อก `tool-rail` และชะลอการย้าย today-mark / พลิกเดือนตอนเที่ยงคืน / คืนเดือนหรือย่อ day-sheet 2 นาทีจนกว่าจะยกปากกา (`false`)
     */
    fun setDrawingInProgress(inProgress: Boolean) {
        if (isDrawingInProgressFlag == inProgress) return
        isDrawingInProgressFlag = inProgress
        _isDrawingInProgress.value = inProgress
        if (!inProgress) {
            if (toolMode == ToolMode.ERASER) {
                if (pendingEraserRevert) {
                    // ครบ 30 วิระหว่างลากยางลบ → รอจนยกนิ้วแล้วคืนเป็นปากกา (A9)
                    revertToPen()
                } else {
                    // ยกยางลบ = เริ่มนับ 30 วิใหม่
                    restartEraserTimer()
                }
            }
            val shouldAutoCollapseDaySheet = pendingDaySheetAutoCollapse
            pendingDaySheetAutoCollapse = false
            if (shouldAutoCollapseDaySheet && openedDayDate != null) {
                closeDaySheet()
            } else if (openedDayDate != null) {
                restartDaySheetAutoCollapseTimer()
            }
            val shouldAutoReturn = pendingAutoReturn
            pendingAutoReturn = false
            val latestToday = clock.today()
            if (pendingMidnightRollover || latestToday != currentToday) {
                applyMidnightRollover(latestToday)
                if (shouldAutoReturn) {
                    returnToToday()
                }
            } else if (shouldAutoReturn) {
                returnToToday()
            } else if (openedDayDate == null && displayedMonth != YearMonth.from(currentToday)) {
                restartAutoReturnTimer()
            }
        }
    }

    /**
     * เรียกทันทีที่ `ACTION_UP` (R-001):
     * - แสดงเส้นแบบ optimistic ใน `pendingStrokes` ทันทีเพื่อไม่ให้เส้นกระพริบหาย
     * - ส่ง `inkRepository.write(draft)` ทันทีโดยไม่รอ `onStrokesFinished`
     * - หากล้มเหลว (`StorageFull`/`Failure`) ลบเส้นออกจากจอทันทีและแสดง `notice-bar`
     */
    fun commitStroke(draft: StrokeDraft, previewStroke: InkStroke) {
        onUserInteraction()
        pendingStrokes[previewStroke.id] = previewStroke
        inFlightWriteIds += previewStroke.id
        monthOf(previewStroke.date)?.let { month ->
            undoHistory.push(
                UndoHistory.Entry(InkAction.Write(strokeId = previewStroke.id), month, listOf(previewStroke)),
                clock.elapsedRealtimeMillis(),
            )
        }
        rebuildState()
        refreshToolState()
        scheduleUndoExpiry()

        scope.launch {
            val result = try {
                inkRepository.write(draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                WriteResult.Failure(null, e.message)
            }
            inFlightWriteIds.remove(previewStroke.id)
            when (result) {
                is WriteResult.Success -> {
                    transientWriteFailureHealth = null
                    val startIso = displayedMonth.atDay(1).toString()
                    val endIso = displayedMonth.atEndOfMonth().toString()
                    val outsideDisplayedMonth = previewStroke.date !in startIso..endIso
                    if (outsideDisplayedMonth ||
                        previewStroke.id in hiddenStrokes ||
                        dbStrokesForDisplayedMonth.any { it.id == previewStroke.id }
                    ) {
                        pendingStrokes.remove(previewStroke.id)
                    }
                    lastLocalWriteMs = maxOfNullable(lastLocalWriteMs, clock.epochMillis())
                    rebuildState()
                }
                WriteResult.StorageFull -> {
                    pendingStrokes.remove(previewStroke.id)
                    // ย้อน/ทำซ้ำระหว่างที่การเขียนยังไม่กลับ → ล้าง overlay ไม่ให้เหลือเส้นผีที่ไม่มีใน DB
                    restoredStrokes.remove(previewStroke.id)
                    hiddenStrokes.remove(previewStroke.id)
                    undoHistory.removeWrite(previewStroke.id)
                    transientWriteFailureHealth = StoreHealth.StorageFull
                    rebuildState()
                    refreshToolState()
                }
                is WriteResult.Failure -> {
                    pendingStrokes.remove(previewStroke.id)
                    // ย้อน/ทำซ้ำระหว่างที่การเขียนยังไม่กลับ → ล้าง overlay ไม่ให้เหลือเส้นผีที่ไม่มีใน DB
                    restoredStrokes.remove(previewStroke.id)
                    hiddenStrokes.remove(previewStroke.id)
                    undoHistory.removeWrite(previewStroke.id)
                    transientWriteFailureHealth = StoreHealth.Corrupted(result.message)
                    rebuildState()
                    refreshToolState()
                }
            }
        }
    }

    /**
     * แตะปุ่มปากกาสี [color] 1 ครั้ง:
     * - ถ้าเป็นสีอื่น หรือยังไม่ได้เลือกปากกาสีนี้ (`NONE` / `ERASER`) = เลือกสีนี้เพื่อเขียน (มีกรอบแดง) ด้วยขนาดที่จำไว้
     * - ถ้ากำลังเลือกสีนี้อยู่แล้ว = ปลดการเลือก (`ToolMode.NONE`, กรอบแดงหาย, เขียน/ลบไม่ได้เพื่อแตะวันที่หรืออ่านได้โดยไม่เผลอเขียน)
     */
    fun selectPen(color: PenColor) {
        onUserInteraction()
        cancelEraserTimer()
        isBrushSizePopoverOpen = false
        if (toolMode == ToolMode.PEN && penColor == color) {
            toolMode = ToolMode.NONE
        } else {
            toolMode = ToolMode.PEN
            if (color != penColor) {
                penColor = color
                try {
                    toolPreferences.savePenColor(color)
                } catch (_: Throwable) {
                    // จำสีไม่ได้ไม่ขวางการเขียน
                }
            }
        }
        refreshToolState()
    }

    /** กดค้างที่ปุ่มปากกาสี [color] เพื่อเลือกสีนั้นและเปิดแผงลอย 5 ขนาด */
    fun openBrushSizePopover(color: PenColor) {
        onUserInteraction()
        cancelEraserTimer()
        toolMode = ToolMode.PEN
        if (color != penColor) {
            penColor = color
            try {
                toolPreferences.savePenColor(color)
            } catch (_: Throwable) {
                // จำสีไม่ได้ไม่ขวางการเขียน
            }
        }
        isBrushSizePopoverOpen = true
        refreshToolState()
    }

    /** เลือกขนาดหัวปากกา [size] ให้สีที่เลือกอยู่ จำแยกตามสีและปิดแผงทันที */
    fun selectPenBrushSize(size: PenBrushSize) {
        onUserInteraction()
        penBrushSizes[penColor] = size
        isBrushSizePopoverOpen = false
        try {
            toolPreferences.savePenBrushSize(penColor, size)
        } catch (_: Throwable) {
            // จำขนาดไม่ได้ไม่ขวางการเขียน
        }
        refreshToolState()
    }

    /** หุบแผงเลือกขนาดหัวปากกา (เช่น เมื่อเริ่มเขียน แตะนอกแผง หรือกด Back) */
    fun dismissBrushSizePopover() {
        if (!isBrushSizePopoverOpen) return
        isBrushSizePopoverOpen = false
        refreshToolState()
    }

    /** เลือกยางลบ (ไม่ถูกจำ; ไม่ใช้ 30 วิ กลับเป็นปากกาสีล่าสุด A9) */
    fun selectEraser() {
        onUserInteraction()
        toolMode = ToolMode.ERASER
        isBrushSizePopoverOpen = false
        restartEraserTimer()
        refreshToolState()
    }

    /**
     * เรียกเมื่อยกยางลบ: ลบทุกเส้นใน [strokeIds] ด้วย `actionId` เดียว (เส้นหายจากจอทันที)
     * ว่าง → ไม่เรียก `erase` และไม่เพิ่มขั้นย้อนกลับ; ล้มเหลว → คืนภาพเดิม + `notice-bar` และเอาขั้นนั้นออก
     */
    fun eraseStrokes(strokeIds: List<String>) {
        onUserInteraction()
        if (strokeIds.isEmpty()) return
        val wanted = strokeIds.toHashSet()
        val targets = mergedStrokesForDisplayedMonth().filter { it.id in wanted }
        if (targets.isEmpty()) return
        val ids = targets.map { it.id }
        val action = InkAction.Erase(actionId = UUID.randomUUID().toString().lowercase(), erasedStrokeIds = ids)
        val dbIds = dbIdSet()
        for (stroke in targets) {
            restoredStrokes.remove(stroke.id)
            hiddenStrokes[stroke.id] = HiddenEntry(inFlight = true, seenPresent = stroke.id in dbIds)
        }
        undoHistory.push(UndoHistory.Entry(action, displayedMonth, targets), clock.elapsedRealtimeMillis())
        rebuildState()
        refreshToolState()
        scheduleUndoExpiry()

        scope.launch {
            val result = try {
                inkRepository.erase(ids, actionId = action.actionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                WriteResult.Failure(null, e.message)
            }
            when (result) {
                is WriteResult.Success -> {
                    transientWriteFailureHealth = null
                    lastLocalWriteMs = maxOfNullable(lastLocalWriteMs, clock.epochMillis())
                    confirmHidden(ids)
                }
                WriteResult.StorageFull, is WriteResult.Failure -> {
                    for (id in ids) hiddenStrokes.remove(id)
                    undoHistory.removeErase(action.actionId)
                    transientWriteFailureHealth = failureHealth(result)
                }
            }
            rebuildState()
            refreshToolState()
        }
    }

    /**
     * ย้อนการเขียนหรือการลบล่าสุดของเดือนที่เห็นอยู่หนึ่งขั้น (ไม่มีอะไรให้ย้อน/หมดอายุ → ไม่เกิดอะไร)
     * ล้มเหลว → คืนภาพเดิม + `notice-bar` และคืนขั้นกลับเข้าประวัติ
     */
    fun undo() {
        isBrushSizePopoverOpen = false
        val now = clock.elapsedRealtimeMillis()
        val openedDate = openedDayDate
        val canUndoNow = if (openedDate != null) {
            undoHistory.hasUndoableForDatePage(openedDate.toString(), openedDayPage, now)
        } else {
            undoHistory.hasUndoable(displayedMonth, now)
        }
        if (!canUndoNow) {
            refreshToolState()
            return
        }
        onUserInteraction()
        val entry = if (openedDate != null) {
            undoHistory.popLatestForDatePage(openedDate.toString(), openedDayPage, now)
        } else {
            undoHistory.popLatestFor(displayedMonth, now)
        } ?: return
        // ขั้นที่ย้อนแล้วทำซ้ำได้ทันที (optimistic) — ล้มเหลวจะถอนออกจากกองทำซ้ำ
        undoHistory.pushRedo(entry, now)
        val action = entry.action
        val dbIds = dbIdSet()
        val previousHidden = HashMap<String, HiddenEntry>()
        when (action) {
            is InkAction.Write -> {
                restoredStrokes.remove(action.strokeId)
                hiddenStrokes[action.strokeId] = HiddenEntry(inFlight = true, seenPresent = action.strokeId in dbIds)
            }
            is InkAction.Erase -> {
                for (stroke in entry.strokes) {
                    hiddenStrokes.remove(stroke.id)?.let { previousHidden[stroke.id] = it }
                    restoredStrokes[stroke.id] = RestoredEntry(stroke, inFlight = true, seenAbsent = stroke.id !in dbIds)
                }
            }
        }
        rebuildState()
        refreshToolState()
        scheduleUndoExpiry()

        scope.launch {
            val result = try {
                inkRepository.undo(action)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                WriteResult.Failure(null, e.message)
            }
            when (result) {
                is WriteResult.Success -> {
                    transientWriteFailureHealth = null
                    lastLocalWriteMs = maxOfNullable(lastLocalWriteMs, clock.epochMillis())
                    when (action) {
                        is InkAction.Write -> {
                            if (action.strokeId !in inFlightWriteIds) pendingStrokes.remove(action.strokeId)
                            confirmHidden(listOf(action.strokeId))
                        }
                        is InkAction.Erase -> confirmRestored(entry.strokes.map { it.id })
                    }
                }
                WriteResult.StorageFull, is WriteResult.Failure -> {
                    when (action) {
                        is InkAction.Write -> hiddenStrokes.remove(action.strokeId)
                        is InkAction.Erase -> {
                            for (stroke in entry.strokes) restoredStrokes.remove(stroke.id)
                            hiddenStrokes.putAll(previousHidden)
                        }
                    }
                    undoHistory.removeRedoEntry(entry)
                    undoHistory.reinsert(entry, clock.elapsedRealtimeMillis())
                    transientWriteFailureHealth = failureHealth(result)
                }
            }
            rebuildState()
            refreshToolState()
        }
    }

    /**
     * ทำซ้ำขั้นที่เพิ่งย้อนล่าสุดของขอบเขตที่เห็น (เดือน / วันใน `day-sheet`) หนึ่งขั้น แล้วคืนขั้นนั้นเข้าประวัติย้อนกลับ
     * - ทำซ้ำการเขียน → `undo(Erase(actionId = write.actionId))` คืนเหตุการณ์ลบที่การย้อนสร้างไว้
     * - ทำซ้ำการลบ → `erase(ids เดิม, actionId ใหม่)` แล้วใส่ขั้นใหม่ (action ใหม่) เข้ากองย้อนกลับ
     * แสดงผลแบบ optimistic; ล้มเหลว → คืนภาพเดิม + `notice-bar` และคืนขั้นกลับเข้ากองทำซ้ำ
     */
    fun redo() {
        isBrushSizePopoverOpen = false
        val now = clock.elapsedRealtimeMillis()
        val openedDate = openedDayDate
        val canRedoNow = if (openedDate != null) {
            undoHistory.hasRedoableForDatePage(openedDate.toString(), openedDayPage, now)
        } else {
            undoHistory.hasRedoable(displayedMonth, now)
        }
        if (!canRedoNow) {
            refreshToolState()
            return
        }
        onUserInteraction()
        val entry = if (openedDate != null) {
            undoHistory.popRedoForDatePage(openedDate.toString(), openedDayPage, now)
        } else {
            undoHistory.popRedoFor(displayedMonth, now)
        } ?: return
        val dbIds = dbIdSet()
        val previousHidden = HashMap<String, HiddenEntry>()
        val previousRestored = HashMap<String, RestoredEntry>()
        val undoEntry: UndoHistory.Entry
        val repoCall: suspend () -> WriteResult<*>
        when (val action = entry.action) {
            is InkAction.Write -> {
                val stroke = entry.strokes.firstOrNull { it.id == action.strokeId }
                hiddenStrokes.remove(action.strokeId)?.let { previousHidden[action.strokeId] = it }
                if (stroke != null) {
                    restoredStrokes.remove(stroke.id)?.let { previousRestored[stroke.id] = it }
                    restoredStrokes[stroke.id] = RestoredEntry(stroke, inFlight = true, seenAbsent = stroke.id !in dbIds)
                }
                undoEntry = entry
                val restoreAction = InkAction.Erase(actionId = action.actionId, erasedStrokeIds = listOf(action.strokeId))
                repoCall = { inkRepository.undo(restoreAction) }
            }
            is InkAction.Erase -> {
                val ids = entry.strokes.map { it.id }.ifEmpty { action.erasedStrokeIds }
                for (id in ids) {
                    restoredStrokes.remove(id)?.let { previousRestored[id] = it }
                    hiddenStrokes.remove(id)?.let { previousHidden[id] = it }
                    hiddenStrokes[id] = HiddenEntry(inFlight = true, seenPresent = id in dbIds)
                }
                val newAction = InkAction.Erase(actionId = UUID.randomUUID().toString().lowercase(), erasedStrokeIds = ids)
                undoEntry = UndoHistory.Entry(newAction, entry.month, entry.strokes, entry.dates)
                repoCall = { inkRepository.erase(ids, actionId = newAction.actionId) }
            }
        }
        // ขั้นที่ทำซ้ำแล้วย้อนได้อีกทันที (ไม่ล้างกองทำซ้ำ)
        undoHistory.pushFromRedo(undoEntry, now)
        rebuildState()
        refreshToolState()
        scheduleUndoExpiry()

        scope.launch {
            val result = try {
                repoCall()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                WriteResult.Failure(null, e.message)
            }
            when (result) {
                is WriteResult.Success -> {
                    transientWriteFailureHealth = null
                    lastLocalWriteMs = maxOfNullable(lastLocalWriteMs, clock.epochMillis())
                    when (val action = entry.action) {
                        is InkAction.Write -> confirmRestored(listOf(action.strokeId))
                        is InkAction.Erase -> confirmHidden((undoEntry.action as InkAction.Erase).erasedStrokeIds)
                    }
                }
                WriteResult.StorageFull, is WriteResult.Failure -> {
                    when (val action = entry.action) {
                        is InkAction.Write -> {
                            restoredStrokes.remove(action.strokeId)
                        }
                        is InkAction.Erase -> {
                            for (id in (undoEntry.action as InkAction.Erase).erasedStrokeIds) hiddenStrokes.remove(id)
                        }
                    }
                    hiddenStrokes.putAll(previousHidden)
                    restoredStrokes.putAll(previousRestored)
                    undoHistory.removeUndoEntry(undoEntry)
                    undoHistory.reinsertRedo(entry, clock.elapsedRealtimeMillis())
                    transientWriteFailureHealth = failureHealth(result)
                }
            }
            rebuildState()
            refreshToolState()
        }
    }

    private fun confirmHidden(ids: List<String>) {
        val dbIds = dbIdSet()
        for (id in ids) {
            val entry = hiddenStrokes[id] ?: continue
            entry.inFlight = false
            if (id !in inFlightWriteIds) pendingStrokes.remove(id)
            if (entry.seenPresent && id !in dbIds) hiddenStrokes.remove(id)
        }
    }

    private fun confirmRestored(ids: List<String>) {
        val dbIds = dbIdSet()
        for (id in ids) {
            val entry = restoredStrokes[id] ?: continue
            entry.inFlight = false
            if (entry.seenAbsent && id in dbIds) restoredStrokes.remove(id)
        }
    }

    private fun failureHealth(result: WriteResult<*>): StoreHealth = when (result) {
        WriteResult.StorageFull -> StoreHealth.StorageFull
        is WriteResult.Failure -> StoreHealth.Corrupted(result.message)
        is WriteResult.Success -> currentStoreHealth
    }

    private fun dbIdSet(): HashSet<String> =
        dbStrokesForDisplayedMonth.mapTo(HashSet(dbStrokesForDisplayedMonth.size * 2)) { it.id }

    private fun monthOf(dateIso: String): YearMonth? = try {
        YearMonth.from(LocalDate.parse(dateIso))
    } catch (_: Exception) {
        null
    }

    private fun refreshToolState() {
        val now = clock.elapsedRealtimeMillis()
        val openedDate = openedDayDate
        val canUndo = if (openedDate != null) {
            undoHistory.hasUndoableForDatePage(openedDate.toString(), openedDayPage, now)
        } else {
            undoHistory.hasUndoable(displayedMonth, now)
        }
        val canRedo = if (openedDate != null) {
            undoHistory.hasRedoableForDatePage(openedDate.toString(), openedDayPage, now)
        } else {
            undoHistory.hasRedoable(displayedMonth, now)
        }
        val next = ToolState(
            mode = toolMode,
            penColor = penColor,
            penBrushSizes = penBrushSizes.toMap(),
            isBrushSizePopoverOpen = isBrushSizePopoverOpen,
            canUndo = canUndo,
            canRedo = canRedo,
        )
        if (_toolState.value != next) _toolState.value = next
    }

    /** ตั้งเวลาให้ปุ่มย้อนกลับจางเมื่อประวัติหมดอายุ (ตัดสินด้วย `elapsedRealtimeMillis` เสมอ) */
    private fun scheduleUndoExpiry() {
        undoExpiryJob?.cancel()
        val remaining = undoHistory.millisUntilExpiry(clock.elapsedRealtimeMillis()) ?: return
        undoExpiryJob = scope.launch {
            var waitMs = remaining
            while (isActive) {
                delay(waitMs.coerceAtLeast(1L))
                val now = clock.elapsedRealtimeMillis()
                if (undoHistory.isExpired(now)) {
                    undoHistory.clear()
                    refreshToolState()
                    break
                }
                waitMs = undoHistory.millisUntilExpiry(now) ?: break
            }
        }
    }

    private fun restartEraserTimer() {
        eraserTimerJob?.cancel()
        pendingEraserRevert = false
        eraserLastUseElapsedMs = clock.elapsedRealtimeMillis()
        eraserTimerJob = scope.launch {
            delay(ERASER_IDLE_TIMEOUT_MS)
            onEraserIdleTimeout()
        }
    }

    private fun cancelEraserTimer() {
        eraserTimerJob?.cancel()
        eraserTimerJob = null
        pendingEraserRevert = false
    }

    private fun onEraserIdleTimeout() {
        if (toolMode != ToolMode.ERASER) return
        if (isDrawingInProgressFlag) {
            pendingEraserRevert = true
        } else {
            revertToPen()
        }
    }

    private fun revertToPen() {
        cancelEraserTimer()
        toolMode = ToolMode.PEN
        refreshToolState()
    }

    private fun pruneConfirmedToolOverlays() {
        hiddenStrokes.entries.removeAll { !it.value.inFlight }
        restoredStrokes.entries.removeAll { !it.value.inFlight }
    }

    /**
     * ซิงก์กับนาฬิการะบบ (เมื่อ Activity กลับมาทำงาน หรือระบบแจ้งเวลา/วันที่/เขตเวลาเปลี่ยน):
     * รีสตาร์ทตัวนับเที่ยงคืน อัปเดตวันปัจจุบัน (หรือรอจนยกปากกา) อัปเดต A7 clock rollback และเช็กรีเฟรชวันหยุดแบบเงียบ
     */
    fun syncWithClock() {
        startMidnightWatcher()
        refreshLastLocalWrite()
        // เครื่องหลับ/กลับมาทำงาน: ตัวจับเวลาแบบ delay อาจไม่เดิน จึงตรวจด้วยเวลา monotonic อีกครั้ง
        if (toolMode == ToolMode.ERASER &&
            clock.elapsedRealtimeMillis() - eraserLastUseElapsedMs >= ERASER_IDLE_TIMEOUT_MS
        ) {
            onEraserIdleTimeout()
        }
        if (openedDayDate != null) {
            val elapsed = clock.elapsedRealtimeMillis() - daySheetLastInteractElapsedMs
            if (elapsed >= AUTO_RETURN_TIMEOUT_MS) {
                if (isDrawingInProgressFlag) {
                    pendingDaySheetAutoCollapse = true
                } else {
                    closeDaySheet()
                }
            } else if (elapsed in 1L until AUTO_RETURN_TIMEOUT_MS) {
                scheduleDaySheetAutoCollapseAfter(AUTO_RETURN_TIMEOUT_MS - elapsed)
            }
        }
        refreshToolState()
        scheduleUndoExpiry()
        val latestToday = clock.today()
        if (latestToday != currentToday) {
            if (isDrawingInProgressFlag) {
                pendingMidnightRollover = true
            } else {
                applyMidnightRollover(latestToday)
            }
        } else {
            rebuildState()
        }
        launchSilentHolidayRefresh()
    }

    /**
     * เรียกหลังคนดูแลกด "ล้างลายมือทั้งหมด" ใน การตั้งค่า → สำรองข้อมูล สำเร็จ:
     * ล้างประวัติย้อนกลับ/ทำซ้ำทั้งหมด ล้าง overlay ชั่วคราวและ `lastLocalWriteMs`
     * และอัปเดตหน้าเดือนให้ว่างทันที
     */
    fun onAllInkCleared() {
        undoExpiryJob?.cancel()
        undoExpiryJob = null
        lastLocalWriteJob?.cancel()
        lastLocalWriteJob = null
        undoHistory.clear()
        pendingStrokes.clear()
        hiddenStrokes.clear()
        restoredStrokes.clear()
        dbStrokesForDisplayedMonth = emptyList()
        dbStickersForDisplayedMonth = emptyMap()
        stickerMutationGeneration++
        lastLocalWriteMs = null
        transientWriteFailureHealth = null
        openedDayPage = 0
        openedDayPageCount = 1
        lastDirection = MonthNavigationDirection.NONE
        rebuildState()
        refreshToolState()
    }

    override fun close() {
        scope.cancel()
    }

    private fun navigateTo(target: YearMonth, direction: MonthNavigationDirection) {
        val monthChanged = target != displayedMonth
        if (openedDayDate != null) {
            openedDayDate = null
            openedDayPage = 0
            openedDayPageCount = 1
            cancelDaySheetAutoCollapseTimer()
        }
        displayedMonth = target
        lastDirection = direction
        pendingAutoReturn = false
        if (monthChanged) {
            dbStrokesForDisplayedMonth = emptyList()
            dbStickersForDisplayedMonth = emptyMap()
            stickerMutationGeneration++
            pruneConfirmedPendingOutside(target)
            pruneConfirmedToolOverlays()
        }
        if (displayedMonth == YearMonth.from(currentToday)) {
            cancelAutoReturnTimer()
        } else {
            restartAutoReturnTimer()
        }
        rebuildState()
        refreshToolState()
        if (monthChanged) {
            observeDisplayedMonthStrokes()
            observeDisplayedMonthStickers()
        }
    }

    private fun observeStoreHealth() {
        healthJob?.cancel()
        healthJob = scope.launch {
            inkRepository.health.collect { health ->
                val changed = currentStoreHealth != health || transientWriteFailureHealth != null
                currentStoreHealth = health
                transientWriteFailureHealth = null
                if (changed) {
                    rebuildState()
                }
            }
        }
    }

    private fun refreshLastLocalWrite() {
        lastLocalWriteJob?.cancel()
        lastLocalWriteJob = scope.launch(ioDispatcher) {
            val fetched = try {
                inkRepository.lastLocalWrite()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (fetched != null) {
                withContext(mainDispatcher) {
                    val merged = maxOfNullable(lastLocalWriteMs, fetched)
                    if (merged != lastLocalWriteMs) {
                        lastLocalWriteMs = merged
                        rebuildState()
                    }
                }
            }
        }
    }

    private fun observeDisplayedMonthStrokes() {
        strokeLoadJob?.cancel()
        val targetMonth = displayedMonth
        val start = targetMonth.atDay(1)
        val end = targetMonth.atEndOfMonth()
        strokeLoadJob = scope.launch {
            inkRepository.strokes(start, end)
                .distinctStrokeLists()
                .flowOn(computeDispatcher)
                .catch { e ->
                    if (e is CancellationException) throw e
                    transientWriteFailureHealth = StoreHealth.Corrupted(e.message)
                    rebuildState()
                }
                .collect { loaded ->
                    if (displayedMonth == targetMonth) {
                        var pendingRemoved = false
                        if (pendingStrokes.isNotEmpty() && loaded.isNotEmpty()) {
                            for (stroke in loaded) {
                                if (stroke.id !in inFlightWriteIds && pendingStrokes.remove(stroke.id) != null) {
                                    pendingRemoved = true
                                }
                            }
                        }
                        if (hiddenStrokes.isNotEmpty() || restoredStrokes.isNotEmpty()) {
                            reconcileToolOverlays(loaded)
                        }
                        // `loaded` ผ่าน distinct check (ขนาด + ลำดับ id) นอก main แล้ว จึงเทียบแค่ instance ที่นี่
                        if (loaded !== dbStrokesForDisplayedMonth || pendingRemoved) {
                            dbStrokesForDisplayedMonth = loaded
                            rebuildState()
                        }
                    }
                }
        }
    }

    private fun observeDisplayedMonthStickers() {
        stickerLoadJob?.cancel()
        val targetMonth = displayedMonth
        val start = targetMonth.atDay(1)
        val end = targetMonth.atEndOfMonth()
        stickerLoadJob = scope.launch {
            inkRepository.stickers(start, end)
                .flowOn(computeDispatcher)
                .catch { e ->
                    if (e is CancellationException) throw e
                    transientWriteFailureHealth = StoreHealth.Corrupted(e.message)
                    rebuildState()
                }
                .collect { loaded ->
                    if (displayedMonth == targetMonth && loaded != dbStickersForDisplayedMonth) {
                        dbStickersForDisplayedMonth = loaded
                        rebuildState()
                    }
                }
        }
    }

    private fun observeCustomStickers() {
        customStickerLoadJob?.cancel()
        customStickerLoadJob = scope.launch {
            inkRepository.observeLibraryCustomStickers()
                .flowOn(computeDispatcher)
                .catch { e ->
                    if (e is CancellationException) throw e
                }
                .collect { loaded ->
                    if (loaded != dbCustomStickers) {
                        dbCustomStickers = loaded
                        rebuildState()
                    }
                }
        }
    }

    private fun observeFrequentStickerTypes() {
        frequentStickerLoadJob?.cancel()
        frequentStickerLoadJob = scope.launch {
            inkRepository.observeFrequentStickerTypes()
                .flowOn(computeDispatcher)
                .catch { e ->
                    if (e is CancellationException) throw e
                }
                .collect { loaded ->
                    if (loaded.isNotEmpty() && loaded != dbFrequentStickerTypes) {
                        dbFrequentStickerTypes = loaded
                        rebuildState()
                    }
                }
        }
    }

    /** ล้างเส้นซ่อน/คืนแบบ optimistic เมื่อ DB ตามทันแล้ว (กันกระพริบจากรายการที่ค้างก่อนการลบ/คืน) */
    private fun reconcileToolOverlays(loaded: List<InkStroke>) {
        val ids = loaded.mapTo(HashSet(loaded.size * 2)) { it.id }
        val hiddenIt = hiddenStrokes.entries.iterator()
        while (hiddenIt.hasNext()) {
            val (id, entry) = hiddenIt.next()
            if (id in ids) {
                entry.seenPresent = true
            } else if (!entry.inFlight && entry.seenPresent) {
                hiddenIt.remove()
            }
        }
        val restoredIt = restoredStrokes.entries.iterator()
        while (restoredIt.hasNext()) {
            val (id, entry) = restoredIt.next()
            if (id !in ids) {
                entry.seenAbsent = true
            } else if (!entry.inFlight && entry.seenAbsent) {
                restoredIt.remove()
            }
        }
    }

    private fun pruneConfirmedPendingOutside(targetMonth: YearMonth) {
        if (pendingStrokes.isEmpty()) return
        val startIso = targetMonth.atDay(1).toString()
        val endIso = targetMonth.atEndOfMonth().toString()
        val it = pendingStrokes.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key !in inFlightWriteIds && entry.value.date !in startIso..endIso) {
                it.remove()
            }
        }
    }

    private fun mergedStrokesForDisplayedMonth(): List<InkStroke> {
        if (pendingStrokes.isEmpty() && hiddenStrokes.isEmpty() && restoredStrokes.isEmpty()) {
            return dbStrokesForDisplayedMonth
        }
        val startIso = displayedMonth.atDay(1).toString()
        val endIso = displayedMonth.atEndOfMonth().toString()
        val dbIds = if (dbStrokesForDisplayedMonth.isEmpty()) {
            emptySet()
        } else {
            dbStrokesForDisplayedMonth.mapTo(HashSet(dbStrokesForDisplayedMonth.size)) { it.id }
        }
        val extra = ArrayList<InkStroke>()
        for (stroke in pendingStrokes.values) {
            if (stroke.date in startIso..endIso && stroke.id !in dbIds && stroke.id !in hiddenStrokes) {
                extra.add(stroke)
            }
        }
        // เส้นที่ถูกคืนลอยบนสุดชั่วคราว จนกว่า DB ส่งรายการที่มีเส้นนั้น (ลำดับจริงกลับมาเมื่อโหลดใหม่)
        for (entry in restoredStrokes.values) {
            val stroke = entry.stroke
            if (stroke.date in startIso..endIso && stroke.id !in dbIds && stroke.id !in hiddenStrokes &&
                extra.none { it.id == stroke.id }
            ) {
                extra.add(stroke)
            }
        }
        val anyHiddenInDb = hiddenStrokes.isNotEmpty() && hiddenStrokes.keys.any { it in dbIds }
        if (extra.isEmpty() && !anyHiddenInDb) return dbStrokesForDisplayedMonth
        val out = ArrayList<InkStroke>(dbStrokesForDisplayedMonth.size + extra.size)
        if (anyHiddenInDb) {
            for (stroke in dbStrokesForDisplayedMonth) if (stroke.id !in hiddenStrokes) out.add(stroke)
        } else {
            out.addAll(dbStrokesForDisplayedMonth)
        }
        out.addAll(extra)
        return out
    }

    private fun effectiveStoreHealth(): StoreHealth {
        val repoHealth = currentStoreHealth
        val transient = transientWriteFailureHealth
        return when {
            repoHealth is StoreHealth.StorageFull -> repoHealth
            transient is StoreHealth.StorageFull -> transient
            repoHealth is StoreHealth.Corrupted -> repoHealth
            transient is StoreHealth.Corrupted -> transient
            else -> repoHealth
        }
    }

    private fun restartAutoReturnTimer() {
        autoReturnJob?.cancel()
        pendingAutoReturn = false
        autoReturnJob = scope.launch {
            delay(AUTO_RETURN_TIMEOUT_MS)
            if (displayedMonth != YearMonth.from(currentToday)) {
                if (isDrawingInProgressFlag) {
                    pendingAutoReturn = true
                } else {
                    returnToToday()
                }
            }
        }
    }

    private fun cancelAutoReturnTimer() {
        autoReturnJob?.cancel()
        autoReturnJob = null
        pendingAutoReturn = false
    }

    private fun restartDaySheetAutoCollapseTimer() {
        daySheetLastInteractElapsedMs = clock.elapsedRealtimeMillis()
        scheduleDaySheetAutoCollapseAfter(AUTO_RETURN_TIMEOUT_MS)
    }

    private fun scheduleDaySheetAutoCollapseAfter(delayMs: Long) {
        daySheetAutoCollapseJob?.cancel()
        pendingDaySheetAutoCollapse = false
        daySheetAutoCollapseJob = scope.launch {
            delay(delayMs.coerceAtLeast(1L))
            if (openedDayDate != null) {
                if (isDrawingInProgressFlag) {
                    pendingDaySheetAutoCollapse = true
                } else {
                    closeDaySheet()
                }
            }
        }
    }

    private fun cancelDaySheetAutoCollapseTimer() {
        daySheetAutoCollapseJob?.cancel()
        daySheetAutoCollapseJob = null
        pendingDaySheetAutoCollapse = false
    }

    private fun startMidnightWatcher() {
        midnightJob?.cancel()
        midnightJob = scope.launch {
            while (isActive) {
                val waitMs = clock.millisUntilNextMidnight().coerceAtLeast(1L)
                delay(waitMs)
                val latestToday = clock.today()
                if (latestToday != currentToday) {
                    if (isDrawingInProgressFlag) {
                        pendingMidnightRollover = true
                    } else {
                        applyMidnightRollover(latestToday)
                    }
                } else {
                    // กัน loop ถี่กรณีนาฬิกาตื่นก่อนเที่ยงคืนเล็กน้อย
                    delay(MIDNIGHT_RETRY_GUARD_MS)
                }
            }
        }
    }

    private fun applyMidnightRollover(newToday: LocalDate) {
        val oldToday = currentToday
        val oldTodayMonth = YearMonth.from(oldToday)
        val newTodayMonth = YearMonth.from(newToday)
        val previousMonth = displayedMonth
        val wasViewingCurrentMonth = displayedMonth == oldTodayMonth

        currentToday = newToday
        pendingMidnightRollover = false

        when {
            wasViewingCurrentMonth && newTodayMonth != displayedMonth -> {
                displayedMonth = newTodayMonth
                lastDirection = if (newTodayMonth.isAfter(oldTodayMonth)) {
                    MonthNavigationDirection.NEXT
                } else {
                    MonthNavigationDirection.PREVIOUS
                }
                cancelAutoReturnTimer()
            }
            displayedMonth == newTodayMonth -> {
                lastDirection = MonthNavigationDirection.NONE
                cancelAutoReturnTimer()
            }
            else -> {
                lastDirection = MonthNavigationDirection.NONE
                if (openedDayDate == null && autoReturnJob?.isActive != true) {
                    restartAutoReturnTimer()
                }
            }
        }
        val monthChanged = displayedMonth != previousMonth
        if (monthChanged) {
            if (openedDayDate != null) {
                openedDayDate = null
                openedDayPage = 0
                openedDayPageCount = 1
                cancelDaySheetAutoCollapseTimer()
            }
            dbStrokesForDisplayedMonth = emptyList()
            dbStickersForDisplayedMonth = emptyMap()
            stickerMutationGeneration++
            pruneConfirmedPendingOutside(displayedMonth)
            pruneConfirmedToolOverlays()
        }
        rebuildState()
        refreshToolState()
        if (monthChanged) {
            observeDisplayedMonthStrokes()
            observeDisplayedMonthStickers()
        }
        launchSilentHolidayRefresh()
    }

    private fun launchSilentHolidayRefresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch(ioDispatcher) {
            val result = try {
                holidayProvider.refreshIfStale(clock.instant())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // ออฟไลน์หรือดึงไม่สำเร็จ: เงียบสนิท ห้ามแสดง error ใน UI
                return@launch
            }
            if (result is HolidayRefreshResult.Updated && result.appliedAsActive) {
                val refreshedEngine = CalendarEngine.withAdditionalThaiYearTypes(
                    holidayProvider.additionalThaiYearTypes(),
                ).engine
                withContext(mainDispatcher) {
                    calendarEngine = refreshedEngine
                    lastDirection = MonthNavigationDirection.NONE
                    rebuildState()
                    onHolidayDataChanged?.invoke()
                }
            }
        }
    }

    private fun rebuildState() {
        _uiState.value = buildState()
    }

    private fun buildState(): MonthUiState = MonthPresenter.buildMonthState(
        displayedMonth = displayedMonth,
        today = currentToday,
        showChineseCalendar = showChineseCalendar,
        calendarEngine = calendarEngine,
        holidayProvider = holidayProvider,
        navigationDirection = lastDirection,
        strokes = mergedStrokesForDisplayedMonth(),
        storeHealth = effectiveStoreHealth(),
        isClockRolledBack = MonthPresenter.isClockRolledBack(clock.epochMillis(), lastLocalWriteMs),
        openedDayDate = openedDayDate,
        reminderUnavailable = reminderUnavailable,
        openedDayPage = openedDayPage,
        openedDayPageCount = openedDayPageCount,
        stickersByDate = dbStickersForDisplayedMonth,
    ).copy(
        customStickers = dbCustomStickers,
        frequentStickerTypes = dbFrequentStickerTypes,
    )

    private fun maxOfNullable(a: Long?, b: Long?): Long? = when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }

    companion object {
        /**
         * ตัด emission ที่ชุดเส้นเหมือนเดิม (ขนาด + ลำดับ id เท่ากัน) และนำ [InkStroke] instance เดิมกลับมาใช้ตาม id
         * (เส้นเป็น append-only: id เดียวกัน = เนื้อหาเดียวกัน) เพื่อให้การเทียบ `MonthUiState`/คีย์ Compose บน main
         * จบที่ identity ไม่ต้อง deep-equals จุดทั้งหมดของ 3,000 เส้น — ต้องรันก่อน `flowOn(computeDispatcher)`
         */
        internal fun Flow<List<InkStroke>>.distinctStrokeLists(): Flow<List<InkStroke>> = flow {
            var previous: List<InkStroke>? = null
            collect { loaded ->
                val prev = previous
                if (prev != null && hasSameIdSequence(prev, loaded)) return@collect
                val interned = internById(prev, loaded)
                previous = interned
                emit(interned)
            }
        }

        internal fun hasSameIdSequence(a: List<InkStroke>, b: List<InkStroke>): Boolean {
            if (a === b) return true
            if (a.size != b.size) return false
            for (i in a.indices) {
                if (a[i].id != b[i].id) return false
            }
            return true
        }

        internal fun internById(previous: List<InkStroke>?, loaded: List<InkStroke>): List<InkStroke> {
            if (previous.isNullOrEmpty() || loaded.isEmpty()) return loaded
            val byId = HashMap<String, InkStroke>(previous.size * 2)
            for (stroke in previous) byId[stroke.id] = stroke
            var reused = 0
            val out = ArrayList<InkStroke>(loaded.size)
            for (stroke in loaded) {
                val old = byId[stroke.id]
                if (old != null) {
                    out.add(old)
                    reused++
                } else {
                    out.add(stroke)
                }
            }
            return if (reused == 0) loaded else out
        }

        /** 2 นาที ตามข้อตกลง A9 ใน EXPERIENCE.md */
        const val AUTO_RETURN_TIMEOUT_MS: Long = 120_000L

        /** ยางลบไม่ใช้ 30 วินาที กลับเป็นปากกาสีล่าสุด (A9) */
        const val ERASER_IDLE_TIMEOUT_MS: Long = 30_000L
        private const val MIDNIGHT_RETRY_GUARD_MS: Long = 50L
    }
}
