package com.thaicalendar.desk.month

import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.calendar.ThaiYearTypeEntry
import com.thaicalendar.calendar.ZodiacAnimal
import com.thaicalendar.holidays.HolidayEntry
import com.thaicalendar.holidays.HolidayRefreshResult
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.holidays.HolidayYearStatus
import com.thaicalendar.holidays.ResolvedHoliday
import com.thaicalendar.holidays.UserHolidayOverride
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.inkstore.StoreHealth
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/**
 * พอร์ตอ่านข้อมูลวันหยุดสำหรับ [MonthPresenter] และ [MonthViewModel]
 * ช่วยให้เทสต์จำลองสถานะปี/วันหยุด/การรีเฟรชได้โดยไม่ต้องแตะระบบไฟล์หรือเครือข่าย
 */
interface HolidayDataProvider {
    fun holidayOn(date: LocalDate): ResolvedHoliday?
    fun yearStatus(beYear: Int): HolidayYearStatus
    fun additionalThaiYearTypes(): List<ThaiYearTypeEntry>
    fun refreshIfStale(now: Instant): HolidayRefreshResult
    fun refreshNow(now: Instant): HolidayRefreshResult = refreshIfStale(now)

    // ---- Story 9 improve: หน้าย่อย "วันหยุด" ดู/เพิ่ม/แก้/ปิด (ค่าเริ่มต้นให้ fake ในเทสต์เดิมยัง compile) ----

    /** รายการวันหยุดสำหรับหน้าแก้ไขของปี ค.ศ. [gregorianYear] (รวมวันที่ปิดอยู่) */
    fun holidayEditorYear(gregorianYear: Int): HolidayEditorYear =
        HolidayEditorYear(gregorianYear = gregorianYear, rows = emptyList(), hasBaseData = false)

    /** เพิ่มหรือแก้ชื่อ/ธงของวันหยุดวันที่ [date] (เขียนไฟล์ อาจ throw) */
    fun upsertHolidayOverride(date: LocalDate, name: String, gov: Boolean, bank: Boolean) {
        throw UnsupportedOperationException("แก้วันหยุดไม่ได้ในตัวจำลองนี้")
    }

    /** ปิดวันหยุดข้อมูลกลางของวันที่ [date] (เขียนไฟล์ อาจ throw) */
    fun disableHoliday(date: LocalDate) {
        throw UnsupportedOperationException("แก้วันหยุดไม่ได้ในตัวจำลองนี้")
    }

    /** ลบการแก้ของผู้ใช้ในวันที่ [date] กลับไปใช้ข้อมูลกลาง (เขียนไฟล์ อาจ throw) */
    fun resetHolidayOverride(date: LocalDate) {
        throw UnsupportedOperationException("แก้วันหยุดไม่ได้ในตัวจำลองนี้")
    }
}

/** ตัวเชื่อม [HolidayRepository] จริงเข้ากับ [HolidayDataProvider] */
class HolidayRepositoryDataProvider(
    private val repository: HolidayRepository,
) : HolidayDataProvider {
    override fun holidayOn(date: LocalDate): ResolvedHoliday? = repository.holidayOn(date)
    override fun yearStatus(beYear: Int): HolidayYearStatus = repository.yearStatus(beYear)
    override fun additionalThaiYearTypes(): List<ThaiYearTypeEntry> = repository.additionalThaiYearTypes()
    override fun refreshIfStale(now: Instant): HolidayRefreshResult = repository.refreshIfStale(now = now)
    override fun refreshNow(now: Instant): HolidayRefreshResult = repository.refreshNow(now = now)

    override fun holidayEditorYear(gregorianYear: Int): HolidayEditorYear = HolidayEditorRows.build(
        gregorianYear = gregorianYear,
        effective = repository.holidaysInGregorianYear(gregorianYear),
        overrides = repository.userOverrides(),
        baseHolidayOn = repository::baseHolidayOn,
        yearStatus = repository.yearStatus(gregorianYear + HolidayEditorRows.BE_YEAR_OFFSET),
    )

    override fun upsertHolidayOverride(date: LocalDate, name: String, gov: Boolean, bank: Boolean) {
        // คงธงวันหยุดชดเชยของข้อมูลกลางไว้เมื่อแก้แค่ชื่อ/ธงราชการ-ธนาคาร
        val substitute = repository.baseHolidayOn(date)?.substitute ?: false
        repository.upsertOverride(date = date, name = name, gov = gov, bank = bank, substitute = substitute)
    }

    override fun disableHoliday(date: LocalDate) = repository.disableHoliday(date)

    override fun resetHolidayOverride(date: LocalDate) = repository.resetOverride(date)
}

/** สถานะแถวในหน้าแก้วันหยุด */
enum class HolidayEditorRowStatus {
    /** ข้อมูลกลาง ไม่ได้แก้ */
    BASE,

    /** ข้อมูลกลางที่ผู้ใช้แก้ชื่อ/ธง */
    EDITED,

    /** ข้อมูลกลางที่ผู้ใช้ปิดไว้ */
    DISABLED,

    /** ผู้ใช้เพิ่มเอง (ไม่มีในข้อมูลกลาง) */
    USER_ADDED,
}

/** หนึ่งแถวในหน้าแก้วันหยุด */
data class HolidayEditorRow(
    val date: LocalDate,
    val name: String,
    val gov: Boolean,
    val bank: Boolean,
    val status: HolidayEditorRowStatus,
) {
    /** แตะแล้วปุ่มไหนที่ต้องแสดง */
    val canDisable: Boolean get() = status == HolidayEditorRowStatus.BASE
    val canResetToBase: Boolean get() = status == HolidayEditorRowStatus.EDITED || status == HolidayEditorRowStatus.DISABLED
    val canDelete: Boolean get() = status == HolidayEditorRowStatus.USER_ADDED
}

/** รายการทั้งปีสำหรับหน้าแก้วันหยุด */
data class HolidayEditorYear(
    val gregorianYear: Int,
    val rows: List<HolidayEditorRow>,
    /** มีข้อมูลวันหยุดกลางของปีนี้หรือไม่ (`false` → แสดง "ยังไม่มีข้อมูลวันหยุดของปี …") */
    val hasBaseData: Boolean,
)

/** ผลของการแก้วันหยุดจากหน้าการตั้งค่า */
sealed interface HolidayEditResult {
    data object Success : HolidayEditResult
    data class Invalid(val reason: String) : HolidayEditResult
    data class Failure(val message: String?) : HolidayEditResult
}

/** ตรรกะรวมแถวและตรวจฟอร์ม แยกจาก UI เพื่อทดสอบบน JVM */
object HolidayEditorRows {
    const val BE_YEAR_OFFSET = 543
    const val MAX_NAME_LENGTH = 40

    const val ERROR_NAME_BLANK = "ใส่ชื่อวันหยุดก่อน"
    const val ERROR_NAME_TOO_LONG = "ชื่อยาวได้ไม่เกิน 40 ตัวอักษร"
    const val ERROR_WRITE_FAILED = "แก้วันหยุดไม่สำเร็จ ลองใหม่อีกครั้ง"

    private val WEEKDAY_SHORT = mapOf(
        DayOfWeek.SUNDAY to "อา.",
        DayOfWeek.MONDAY to "จ.",
        DayOfWeek.TUESDAY to "อ.",
        DayOfWeek.WEDNESDAY to "พ.",
        DayOfWeek.THURSDAY to "พฤ.",
        DayOfWeek.FRIDAY to "ศ.",
        DayOfWeek.SATURDAY to "ส.",
    )

    fun build(
        gregorianYear: Int,
        effective: List<ResolvedHoliday>,
        overrides: Map<LocalDate, UserHolidayOverride>,
        baseHolidayOn: (LocalDate) -> HolidayEntry?,
        yearStatus: HolidayYearStatus,
    ): HolidayEditorYear {
        val rows = ArrayList<HolidayEditorRow>()
        for (holiday in effective) {
            if (holiday.date.year != gregorianYear) continue
            val override = overrides[holiday.date]
            val status = when {
                override is UserHolidayOverride.Upsert && baseHolidayOn(holiday.date) != null -> HolidayEditorRowStatus.EDITED
                override is UserHolidayOverride.Upsert -> HolidayEditorRowStatus.USER_ADDED
                else -> HolidayEditorRowStatus.BASE
            }
            rows += HolidayEditorRow(holiday.date, holiday.name, holiday.gov, holiday.bank, status)
        }
        for ((date, override) in overrides) {
            if (date.year != gregorianYear || override !is UserHolidayOverride.Disable) continue
            // วันที่ปิดแต่ไม่มีในข้อมูลกลางแล้ว ไม่มีชื่อให้แสดง จึงไม่ขึ้นในรายการ
            val base = baseHolidayOn(date) ?: continue
            rows += HolidayEditorRow(date, base.name, base.gov, base.bank, HolidayEditorRowStatus.DISABLED)
        }
        rows.sortBy { it.date }
        return HolidayEditorYear(
            gregorianYear = gregorianYear,
            rows = rows,
            hasBaseData = yearStatus != HolidayYearStatus.MISSING,
        )
    }

    /** คืนข้อความบอกใต้ช่อง หรือ `null` ถ้าฟอร์มพร้อมกด "ตกลง" */
    fun validate(name: String): String? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> ERROR_NAME_BLANK
            trimmed.length > MAX_NAME_LENGTH -> ERROR_NAME_TOO_LONG
            else -> null
        }
    }

    /** วันที่แบบไทยสั้น เช่น "ศ. ๕ ธ.ค." */
    fun thaiShortDate(date: LocalDate): String =
        "${WEEKDAY_SHORT.getValue(date.dayOfWeek)} ${ThaiText.toThaiDigits(date.dayOfMonth)} ${ThaiText.thaiMonthShort(date.month)}"

    /** หัวรายการ เช่น "ปี ๒๕๖๙" */
    fun thaiYearTitle(gregorianYear: Int): String = "ปี ${ThaiText.toThaiDigits(gregorianYear + BE_YEAR_OFFSET)}"

    fun missingYearText(gregorianYear: Int): String =
        "ยังไม่มีข้อมูลวันหยุดของปี ${ThaiText.toThaiDigits(gregorianYear + BE_YEAR_OFFSET)}"
}

/**
 * คำสั่งแก้วันหยุดที่หน้าการตั้งค่าใช้ ([MonthViewModel] เป็นตัวจริง: ทำบน IO แล้วอัปเดตหน้าเดือนทันที)
 */
interface HolidayEditor {
    fun holidayEditorToday(): LocalDate
    suspend fun holidayEditorYear(gregorianYear: Int): HolidayEditorYear
    suspend fun upsertHoliday(date: LocalDate, name: String, gov: Boolean, bank: Boolean): HolidayEditResult
    suspend fun disableHoliday(date: LocalDate): HolidayEditResult
    suspend fun resetHoliday(date: LocalDate): HolidayEditResult
}

/**
 * Pure-Kotlin presenter แปลงข้อมูลจาก `:calendar` และ `:holidays` เป็น [MonthUiState]
 * ยึดกฎทุกข้อใน DESIGN.md, EXPERIENCE.md และ Story 4 I/O Matrix
 */
object MonthPresenter {

    private const val BE_YEAR_OFFSET = 543

    /** ข้อความ notice-bar มาตรฐานตาม EXPERIENCE.md (ห้ามใช้คำว่า "บันทึก"/"เซฟ" หรือศัพท์อังกฤษ) */
    const val NOTICE_STORAGE_FULL = "พื้นที่เก็บเต็ม เส้นใหม่จะไม่ถูกเก็บ เรียกคนดูแลเครื่อง"
    const val NOTICE_CORRUPTED = "เก็บลายมือไม่ได้ เส้นใหม่จะไม่ถูกเก็บ เรียกคนดูแลเครื่อง"
    const val NOTICE_RECOVERED_FROM_CORRUPTION =
        "เปิดลายมือเดิมไม่ได้ เริ่มหน้าใหม่ให้เขียนต่อแล้ว ไฟล์เดิมยังเก็บไว้ ให้คนดูแลตรวจ"
    const val NOTICE_CLOCK_ROLLED_BACK = "วันที่ในเครื่องอาจไม่ถูก ให้คนดูแลตั้งวันที่"

    /** Story 13: ตั้งเวลาเตือนไม่ได้ หรือเสียงเตือนล่าสุดเล่นไม่ได้ */
    const val NOTICE_REMINDER_UNAVAILABLE = "ปฏิทินเตือนไม่ได้ เรียกคนดูแลเครื่อง"

    /** เกณฑ์เตือนนาฬิกาเครื่องย้อนหลัง > 1 วัน (A7) */
    const val CLOCK_ROLLBACK_THRESHOLD_MS: Long = 86_400_000L

    private val WEEKDAY_ORDER = listOf(
        DayOfWeek.SUNDAY to "SUN",
        DayOfWeek.MONDAY to "MON",
        DayOfWeek.TUESDAY to "TUE",
        DayOfWeek.WEDNESDAY to "WED",
        DayOfWeek.THURSDAY to "THU",
        DayOfWeek.FRIDAY to "FRI",
        DayOfWeek.SATURDAY to "SAT",
    )

    fun buildMonthState(
        displayedMonth: YearMonth,
        today: LocalDate,
        showChineseCalendar: Boolean,
        calendarEngine: CalendarEngine,
        holidayProvider: HolidayDataProvider,
        navigationDirection: MonthNavigationDirection = MonthNavigationDirection.NONE,
        strokes: List<InkStroke> = emptyList(),
        storeHealth: StoreHealth = StoreHealth.Healthy,
        isClockRolledBack: Boolean = false,
        openedDayDate: LocalDate? = null,
        reminderUnavailable: Boolean = false,
        openedDayPage: Int = 0,
        openedDayPageCount: Int = 1,
        stickersByDate: Map<LocalDate, List<ResolvedSticker>> = emptyMap(),
    ): MonthUiState {
        val beYear = displayedMonth.year + BE_YEAR_OFFSET
        val zodiac = ZodiacAnimal.forGregorianYear(displayedMonth.year)
        val prevMonth = displayedMonth.minusMonths(1)
        val nextMonth = displayedMonth.plusMonths(1)

        val weekdays = WEEKDAY_ORDER.map { (dow, eng) ->
            WeekdayHeaderUiModel(
                dayOfWeek = dow,
                englishShort = eng,
                thaiShort = ThaiText.thaiWeekdayHeader(dow),
                chineseChar = if (showChineseCalendar) ThaiText.chineseWeekday(dow) else null,
                isSunday = dow == DayOfWeek.SUNDAY,
            )
        }

        val strokeCountsByDate = if (strokes.isEmpty()) {
            emptyMap()
        } else {
            strokes.groupingBy { it.date }.eachCount()
        }
        val nonEmptyPagesMap = nonEmptyPagesByDate(strokes)

        val firstDay = displayedMonth.atDay(1)
        val daysInMonth = displayedMonth.lengthOfMonth()
        // ตารางเริ่มวันอาทิตย์ (คอลัมน์ 0 = อาทิตย์, 1 = จันทร์, ..., 6 = เสาร์)
        val leadEmptyCount = firstDay.dayOfWeek.value % 7
        val totalFilled = leadEmptyCount + daysInMonth
        val rowCount = (totalFilled + 6) / 7
        val trailingEmptyCount = rowCount * 7 - totalFilled

        val cells = ArrayList<MonthCellUiModel>(rowCount * 7)
        var emptyIndex = 0
        repeat(leadEmptyCount) {
            cells.add(MonthCellUiModel.Empty(index = emptyIndex++))
        }
        for (dayOfMonth in 1..daysInMonth) {
            val date = displayedMonth.atDay(dayOfMonth)
            val dateIso = date.toString()
            cells.add(
                buildDayCell(
                    date = date,
                    today = today,
                    showChineseCalendar = showChineseCalendar,
                    calendarEngine = calendarEngine,
                    holidayProvider = holidayProvider,
                    strokeCount = strokeCountsByDate[dateIso] ?: 0,
                    pageCount = nonEmptyPagesMap[dateIso]?.size ?: 0,
                    stickers = stickersByDate[date].orEmpty(),
                ),
            )
        }
        repeat(trailingEmptyCount) {
            cells.add(MonthCellUiModel.Empty(index = emptyIndex++))
        }

        val noticeBarText = resolveNoticeBarText(
            storeHealth = storeHealth,
            isClockRolledBack = isClockRolledBack,
            holidayYearStatus = holidayProvider.yearStatus(beYear),
            beYear = beYear,
            reminderUnavailable = reminderUnavailable,
        )

        return MonthUiState(
            displayedMonth = displayedMonth,
            today = today,
            isCurrentMonth = displayedMonth == YearMonth.from(today),
            showChineseCalendar = showChineseCalendar,
            thaiMonthYearTitle = "${ThaiText.thaiMonthFull(displayedMonth.month)} $beYear",
            thaiZodiac = ThaiText.thaiZodiacYear(zodiac),
            chineseZodiac = if (showChineseCalendar) ThaiText.chineseZodiacYear(zodiac) else null,
            chineseSolarMonth = if (showChineseCalendar) ThaiText.chineseSolarMonth(displayedMonth.month) else null,
            monthNumberText = displayedMonth.monthValue.toString(),
            englishMonthYear = "${displayedMonth.month.name} ${displayedMonth.year}",
            prevMonthShort = ThaiText.thaiMonthShort(prevMonth.month),
            nextMonthShort = ThaiText.thaiMonthShort(nextMonth.month),
            prevMonthTalkBack = "เดือนก่อนหน้า ${ThaiText.thaiMonthFull(prevMonth.month)} ${prevMonth.year + BE_YEAR_OFFSET}",
            nextMonthTalkBack = "เดือนถัดไป ${ThaiText.thaiMonthFull(nextMonth.month)} ${nextMonth.year + BE_YEAR_OFFSET}",
            weekdays = weekdays,
            rowCount = rowCount,
            cells = cells,
            noticeBarText = noticeBarText,
            navigationDirection = navigationDirection,
            strokes = strokes,
            openedDayDate = openedDayDate,
            openedDayPage = openedDayPage,
            openedDayPageCount = openedDayPageCount,
        )
    }

    /**
     * ลำดับความสำคัญของ notice-bar:
     * StorageFull > Corrupted > RecoveredFromCorruption > ClockRollback > MissingHoliday > ReminderUnavailable (story 13)
     */
    fun resolveNoticeBarText(
        storeHealth: StoreHealth,
        isClockRolledBack: Boolean,
        holidayYearStatus: HolidayYearStatus,
        beYear: Int,
        reminderUnavailable: Boolean = false,
    ): String? = when {
        storeHealth is StoreHealth.StorageFull -> NOTICE_STORAGE_FULL
        storeHealth is StoreHealth.Corrupted -> NOTICE_CORRUPTED
        storeHealth is StoreHealth.RecoveredFromCorruption -> NOTICE_RECOVERED_FROM_CORRUPTION
        isClockRolledBack -> NOTICE_CLOCK_ROLLED_BACK
        holidayYearStatus == HolidayYearStatus.MISSING -> missingHolidayNotice(beYear)
        reminderUnavailable -> NOTICE_REMINDER_UNAVAILABLE
        else -> null
    }

    fun isClockRolledBack(nowEpochMillis: Long, lastLocalWriteEpochMillis: Long?): Boolean {
        if (lastLocalWriteEpochMillis == null) return false
        return nowEpochMillis < lastLocalWriteEpochMillis - CLOCK_ROLLBACK_THRESHOLD_MS
    }

    fun missingHolidayNotice(beYear: Int): String =
        "ยังไม่มีข้อมูลวันหยุดของปี ${ThaiText.toThaiDigits(beYear)}"

    private fun buildDayCell(
        date: LocalDate,
        today: LocalDate,
        showChineseCalendar: Boolean,
        calendarEngine: CalendarEngine,
        holidayProvider: HolidayDataProvider,
        strokeCount: Int,
        pageCount: Int = 0,
        stickers: List<ResolvedSticker> = emptyList(),
    ): MonthCellUiModel.Day {
        val dayInfo = calendarEngine.dayInfo(date)
        val holiday = holidayProvider.holidayOn(date)
        val isSunday = date.dayOfWeek == DayOfWeek.SUNDAY
        val isSaturday = date.dayOfWeek == DayOfWeek.SATURDAY
        val isHoliday = holiday != null
        val isRedDay = isSunday || isHoliday

        val numberTone = when {
            isRedDay -> DayNumberTone.HOLIDAY_OR_SUNDAY_RED
            isSaturday -> DayNumberTone.SATURDAY_BLUE
            else -> DayNumberTone.WEEKDAY_NAVY
        }

        val isToday = date == today
        val isWanPhra = dayInfo.thaiLunar?.isWanPhra == true

        // วันพระแสดงดอกบัวอย่างเดียว (ซ่อนฤดูลักษณ์); ปิดวันจีนก็ซ่อนฤดูลักษณ์
        val solarTermChinese = if (!isWanPhra && showChineseCalendar) {
            dayInfo.chineseLunar?.solarTerm?.chineseName
        } else {
            null
        }

        val lunarText = dayInfo.thaiLunar?.let { ThaiText.thaiLunarShort(it) }
        val lunarFullText = dayInfo.thaiLunar?.let { ThaiText.thaiLunarFull(it) }
        val chineseLunar = dayInfo.chineseLunar
        val chineseDayText = if (showChineseCalendar && chineseLunar != null) {
            ThaiText.chineseDay(chineseLunar.day)
        } else {
            null
        }
        val chineseFullText = if (showChineseCalendar && chineseLunar != null) {
            ThaiText.chineseFull(chineseLunar)
        } else {
            null
        }
        val isChineseDayBoxed = showChineseCalendar && (chineseLunar?.isChiewItOrCapGo == true)

        // กติกาชื่อล่างช่อง: วันหยุดสีแดง > วันสำคัญทางพุทธ (เช่น วันออกพรรษา หรือในปีที่ขาดข้อมูลวันหยุด) > เทศกาลไทย (ลอยกระทง) > เทศกาลจีน (ซ่อนเมื่อปิดวันจีน)
        val bottomLabelText: String?
        val bottomLabelIsHoliday: Boolean
        val fullHolidayName: String?
        val isFullHolidayRed: Boolean
        when {
            holiday != null -> {
                bottomLabelText = holiday.name.trim()
                bottomLabelIsHoliday = true
                fullHolidayName = holiday.name
                isFullHolidayRed = true
            }
            dayInfo.buddhistObservances.isNotEmpty() -> {
                bottomLabelText = ThaiText.buddhistObservanceName(dayInfo.buddhistObservances.first())
                bottomLabelIsHoliday = false
                fullHolidayName = bottomLabelText
                isFullHolidayRed = false
            }
            dayInfo.thaiFestivals.isNotEmpty() -> {
                bottomLabelText = ThaiText.thaiFestivalName(dayInfo.thaiFestivals.first())
                bottomLabelIsHoliday = false
                fullHolidayName = bottomLabelText
                isFullHolidayRed = false
            }
            showChineseCalendar && dayInfo.chineseFestivals.isNotEmpty() -> {
                bottomLabelText = ThaiText.chineseFestivalName(dayInfo.chineseFestivals.first())
                bottomLabelIsHoliday = false
                fullHolidayName = bottomLabelText
                isFullHolidayRed = false
            }
            else -> {
                bottomLabelText = null
                bottomLabelIsHoliday = false
                fullHolidayName = null
                isFullHolidayRed = false
            }
        }

        val weekdayFullText = ThaiText.thaiWeekdayFull(date.dayOfWeek)
        val monthYearText = "${ThaiText.thaiMonthFull(date.month)} ${date.year + BE_YEAR_OFFSET}"

        val talkBack = buildTalkBackDescription(
            date = date,
            isToday = isToday,
            isWanPhra = isWanPhra,
            lunarText = lunarText,
            holidayLabel = holiday?.name?.trim(),
            festivalLabel = if (holiday == null) bottomLabelText else null,
            strokeCount = strokeCount,
            pageCount = pageCount,
            stickers = stickers,
        )

        return MonthCellUiModel.Day(
            date = date,
            dayNumberText = date.dayOfMonth.toString(),
            numberTone = numberTone,
            isToday = isToday,
            isWanPhra = isWanPhra,
            solarTermChinese = solarTermChinese,
            lunarText = lunarText,
            lunarIsBold = isWanPhra,
            lunarIsRed = isRedDay,
            chineseDayText = chineseDayText,
            isChineseDayBoxed = isChineseDayBoxed,
            chineseDayIsRed = isRedDay,
            bottomLabelText = bottomLabelText,
            bottomLabelIsHoliday = bottomLabelIsHoliday,
            talkBackDescription = talkBack,
            strokeCount = strokeCount,
            pageCount = pageCount,
            stickers = stickers,
            weekdayFullText = weekdayFullText,
            monthYearText = monthYearText,
            lunarFullText = lunarFullText,
            chineseFullText = chineseFullText,
            fullHolidayName = fullHolidayName,
            isFullHolidayRed = isFullHolidayRed,
            luckyNumbers = ThaiLuckyNumbers.forDate(date, dayInfo.thaiLunar),
        )
    }

    private fun buildTalkBackDescription(
        date: LocalDate,
        isToday: Boolean,
        isWanPhra: Boolean,
        lunarText: String?,
        holidayLabel: String?,
        festivalLabel: String?,
        strokeCount: Int,
        pageCount: Int = 0,
        stickers: List<ResolvedSticker> = emptyList(),
    ): String = buildList {
        add("วัน${ThaiText.thaiWeekdayFull(date.dayOfWeek)}ที่ ${date.dayOfMonth} ${ThaiText.thaiMonthFull(date.month)}")
        if (isToday) add("วันนี้")
        if (isWanPhra) add("วันพระ")
        if (lunarText != null) add(lunarText)
        if (holidayLabel != null) {
            add("วันหยุด $holidayLabel")
        } else if (festivalLabel != null) {
            add(festivalLabel)
        }
        if (stickers.isNotEmpty()) {
            add("สติ๊กเกอร์ ${stickers.joinToString(", ") { it.labelThai }}")
        }
        if (strokeCount > 0) {
            add("มีลายมือ $strokeCount เส้น")
        }
        if (pageCount > 1) {
            add("$pageCount แผ่น")
        }
    }.joinToString(" ")
}
