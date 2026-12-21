package com.thaicalendar.desk.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ธีมหน้าเดือนของปฏิทิน (EXPERIENCE.md A19, DESIGN.md)
 *
 * เป็นคลาส (ไม่ใช่ enum) เพื่อให้ source set ของรุ่น (`edition`) เพิ่มธีมเองได้โดย `main` รู้จักแค่ [MODERN]:
 * - รุ่น `public` มีแค่ [MODERN]
 * - รุ่น `home` เพิ่มธีมของตัวเอง (ดู `edition/EditionThemes.kt` ของรุ่นนั้น)
 *
 * เทียบเท่ากันตาม [storageKey] เท่านั้น
 */
class CalendarThemeStyle(
    val storageKey: String,
    val displayThai: String,
) {
    override fun equals(other: Any?): Boolean =
        other is CalendarThemeStyle && other.storageKey == storageKey

    override fun hashCode(): Int = storageKey.hashCode()

    override fun toString(): String = storageKey

    companion object {
        /** แบบใหม่ (แนว ค รอบ 4) — ค่าเริ่มต้น มีทุกรุ่น */
        val MODERN: CalendarThemeStyle = CalendarThemeStyle(storageKey = "modern", displayThai = "แบบใหม่")

        val DEFAULT: CalendarThemeStyle = MODERN

        /**
         * ธีมทั้งหมดของรุ่นที่ build อยู่ ([MODERN] ก่อนเสมอ) — เป็น getter เพื่อไม่อ่าน `EditionThemes` ตอน init companion
         */
        val entries: List<CalendarThemeStyle>
            get() = CalendarThemes.all.map { it.style }

        /** ค่าที่ว่าง แปลก หรือเป็นธีมที่รุ่นนี้ไม่มี → [DEFAULT] (ไม่ลบค่าเก่าใน prefs) */
        fun fromStorageKey(key: String?): CalendarThemeStyle =
            entries.firstOrNull { it.storageKey == key } ?: DEFAULT
    }
}

/**
 * ชุดสีของแต่ละธีมตาม DESIGN.md (ธีมสว่างเท่านั้น ไม่ตามโหมดมืดของระบบ)
 */
data class CalendarColorPalette(
    val paper: Color,
    val paperEmpty: Color,
    val emptyBorder: Color,
    val navy: Color,
    val navyPressed: Color,
    val saturday: Color,
    val red: Color,
    val redPressed: Color,
    val gridLine: Color,
    val stripLine: Color,
    val daySheetStripLine: Color,
    val daySheetRuleLine: Color,
    val lotusFill: Color,
    val selected: Color,
    val printInk: Color,
    val penBlue: Color,
    val penRed: Color,
    val penBlack: Color,
    val eraserPink: Color,
) {
    companion object {
        /** ชุดสีธีมใหม่ (ค่าเริ่มต้นของทุกรุ่น) — ปฏิทินของเรา: โทนเขียวอมฟ้า + ส้มแดง เข้ากับไอคอน */
        val Modern = CalendarColorPalette(
            paper = Color(0xFFFFFFFF),
            paperEmpty = Color(0xFFEEF5F4),
            emptyBorder = Color(0xFFDAEAE7),
            navy = Color(0xFF0B5E59),
            navyPressed = Color(0xFF074541),
            saturday = Color(0xFF1F7FA6),
            red = Color(0xFFD23C1C),
            redPressed = Color(0xFFA82D13),
            gridLine = Color(0xFF9CC5C0),
            stripLine = Color(0xFFCDE3E0),
            daySheetStripLine = Color(0xFF9CC5C0),
            daySheetRuleLine = Color(0xFFCDE3E0),
            lotusFill = Color(0xFFFBD3C4),
            selected = Color(0xFFFFEFC2),
            printInk = Color(0xFF14302D),
            penBlue = Color(0xFF1546B0),
            penRed = Color(0xFFC81E28),
            penBlack = Color(0xFF1A1A1A),
            eraserPink = Color(0xFFF0A19C),
        )

        fun forTheme(themeStyle: CalendarThemeStyle): CalendarColorPalette =
            CalendarThemes.variantFor(themeStyle).palette
    }
}

/**
 * ค่าสีอ้างอิงระดับคงที่ (ใช้ธีมใหม่เป็นค่าเริ่มต้น; Composable ควรอ่านจาก [LocalCalendarColors] เพื่อให้สลับธีมทันที)
 */
object CalendarColors {
    val Paper = CalendarColorPalette.Modern.paper
    val PaperEmpty = CalendarColorPalette.Modern.paperEmpty
    val EmptyBorder = CalendarColorPalette.Modern.emptyBorder
    val Navy = CalendarColorPalette.Modern.navy
    val NavyPressed = CalendarColorPalette.Modern.navyPressed
    val Saturday = CalendarColorPalette.Modern.saturday
    val Red = CalendarColorPalette.Modern.red
    val RedPressed = CalendarColorPalette.Modern.redPressed
    val GridLine = CalendarColorPalette.Modern.gridLine
    val StripLine = CalendarColorPalette.Modern.stripLine
    val DaySheetStripLine = CalendarColorPalette.Modern.daySheetStripLine
    val DaySheetRuleLine = CalendarColorPalette.Modern.daySheetRuleLine
    val LotusFill = CalendarColorPalette.Modern.lotusFill
    val Selected = CalendarColorPalette.Modern.selected
    val PrintInk = CalendarColorPalette.Modern.printInk
    val PenBlue = CalendarColorPalette.Modern.penBlue
    val PenRed = CalendarColorPalette.Modern.penRed
    val PenBlack = CalendarColorPalette.Modern.penBlack
    val EraserPink = CalendarColorPalette.Modern.eraserPink
}

/**
 * ขนาดจอตามข้อตกลง A4 ใน DESIGN.md: เส้นแบ่งอยู่ที่ความสูงเต็มจอ 640dp
 */
enum class CalendarSizeClass {
    /** สูง < 640dp (เช่น Kindle Fire HD 8 ประมาณ 960×600dp) */
    COMPACT,

    /** สูง ≥ 640dp (เช่น Huawei MatePad Mini ประมาณ 1078×674dp ขึ้นไป) */
    REGULAR;

    companion object {
        val BREAKPOINT_HEIGHT_DP: Dp = 640.dp

        fun fromFullHeightDp(heightDp: Dp): CalendarSizeClass =
            if (heightDp < BREAKPOINT_HEIGHT_DP) COMPACT else REGULAR
    }
}

/**
 * สัดส่วนและขนาดตัวหนังสือหน่วย dp (ไม่ขยายตาม system font scale) ตามตาราง Layout & Spacing ใน DESIGN.md
 */
data class CalendarMetrics(
    val sizeClass: CalendarSizeClass,
    val themeStyle: CalendarThemeStyle,
    val headerHeight: Dp,
    val weekdayHeight: Dp,
    val weekdayBarHeight: Dp,
    val cellGap: Dp,
    val cardCorner: Dp,
    val cardBorderWidth: Dp,
    val navButtonWidth: Dp,
    val navButtonHeight: Dp,
    val navButtonCorner: Dp,
    val phraPillCorner: Dp,
    val phraPillTextSize: Dp,
    val railWidth: Dp,
    val toolButtonSize: Dp,
    val toolIconSize: Dp,
    val toolLabelSize: Dp,
    val headerTargetMinWidth: Dp,
    val frameStroke: Dp,
    val frameCorner: Dp,
    val weekdayCorner: Dp,
    val buttonCorner: Dp,
    val dayNumber4Or5Rows: Dp,
    val dayNumber6Rows: Dp,
    val lunarSize: Dp,
    val chineseDaySize: Dp,
    val solarTermSize: Dp,
    val holidayLabelSize: Dp,
    val monthTitleSize: Dp,
    val zodiacSubtitleSize: Dp,
    val chineseSolarMonthSize: Dp,
    val monthNumberSize: Dp,
    val monthNumberWidth: Dp,
    val monthNumberSingleDigitWidth: Dp,
    val monthEnglishSize: Dp,
    val monthNeighborSize: Dp,
    val monthNeighborArrowSize: Dp,
    val weekdayThaiSize: Dp,
    val weekdayEnglishSize: Dp,
    val weekdayChineseSize: Dp,
    val lotusWidth: Dp,
    val sideColumnWidth: Dp,
    val todayBorderWidth: Dp,
    val todayBadgeTextSize: Dp,
    val returnTodayButtonHeight: Dp,
    val returnTodayTextSize: Dp,
    val noticeBarHeight: Dp,
    val noticeBarTextSize: Dp,
    val swipeFlipThreshold: Dp,
    val daySheetNumberSize: Dp,
    val daySheetLeftColumnWidth: Dp,
    val daySheetInfoTextSize: Dp,
    val daySheetChineseTextSize: Dp,
    val daySheetPadCorner: Dp,
    val helpButtonSize: Dp,
    val helpButtonTarget: Dp,
    val helpButtonGap: Dp,
    val helpButtonTextSize: Dp,
    val helpCardWidth: Dp,
    val helpCardRowHeight: Dp,
    val helpTitleSize: Dp,
    val helpLineSize: Dp,
    val helpDetailSize: Dp,
    val helpFooterSize: Dp,
    val helpIconSize: Dp,
) {
    fun dayNumberSize(rowCount: Int): Dp =
        if (rowCount >= 6) dayNumber6Rows else dayNumber4Or5Rows

    companion object {
        val ModernCompact = CalendarMetrics(
            sizeClass = CalendarSizeClass.COMPACT,
            themeStyle = CalendarThemeStyle.MODERN,
            headerHeight = 64.dp,
            weekdayHeight = 32.dp,
            weekdayBarHeight = 8.dp,
            cellGap = 4.dp,
            cardCorner = 6.dp,
            cardBorderWidth = 1.5.dp,
            navButtonWidth = 96.dp,
            navButtonHeight = 48.dp,
            navButtonCorner = 10.dp,
            phraPillCorner = 8.dp,
            phraPillTextSize = 14.dp,
            railWidth = 88.dp,
            toolButtonSize = 72.dp,
            toolIconSize = 36.dp,
            toolLabelSize = 14.dp,
            headerTargetMinWidth = 120.dp,
            frameStroke = 5.dp,
            frameCorner = 14.dp,
            weekdayCorner = 6.dp,
            buttonCorner = 12.dp,
            dayNumber4Or5Rows = 52.dp,
            dayNumber6Rows = 44.dp,
            lunarSize = 14.dp,
            chineseDaySize = 14.dp,
            solarTermSize = 14.dp,
            holidayLabelSize = 14.dp,
            monthTitleSize = 40.dp,
            zodiacSubtitleSize = 15.dp,
            chineseSolarMonthSize = 14.dp,
            monthNumberSize = 78.dp,
            monthNumberWidth = 92.dp,
            monthNumberSingleDigitWidth = 64.dp,
            monthEnglishSize = 25.dp,
            monthNeighborSize = 19.dp,
            monthNeighborArrowSize = 34.dp,
            weekdayThaiSize = 17.dp,
            weekdayEnglishSize = 14.dp,
            weekdayChineseSize = 14.dp,
            lotusWidth = 24.dp,
            sideColumnWidth = 26.dp,
            todayBorderWidth = 4.dp,
            todayBadgeTextSize = 14.dp,
            returnTodayButtonHeight = 48.dp,
            returnTodayTextSize = 18.dp,
            noticeBarHeight = 32.dp,
            noticeBarTextSize = 16.dp,
            swipeFlipThreshold = 64.dp,
            daySheetNumberSize = 120.dp,
            daySheetLeftColumnWidth = 210.dp,
            daySheetInfoTextSize = 20.dp,
            daySheetChineseTextSize = 20.dp,
            daySheetPadCorner = 6.dp,
            helpButtonSize = 36.dp,
            helpButtonTarget = 48.dp,
            helpButtonGap = 16.dp,
            helpButtonTextSize = 22.dp,
            helpCardWidth = 600.dp,
            helpCardRowHeight = 62.dp,
            helpTitleSize = 24.dp,
            helpLineSize = 20.dp,
            helpDetailSize = 17.dp,
            helpFooterSize = 16.dp,
            helpIconSize = 44.dp,
        )

        val ModernRegular = CalendarMetrics(
            sizeClass = CalendarSizeClass.REGULAR,
            themeStyle = CalendarThemeStyle.MODERN,
            headerHeight = 72.dp,
            weekdayHeight = 32.dp,
            weekdayBarHeight = 8.dp,
            cellGap = 4.dp,
            cardCorner = 6.dp,
            cardBorderWidth = 1.5.dp,
            navButtonWidth = 96.dp,
            navButtonHeight = 48.dp,
            navButtonCorner = 10.dp,
            phraPillCorner = 8.dp,
            phraPillTextSize = 16.dp,
            railWidth = 104.dp,
            toolButtonSize = 84.dp,
            toolIconSize = 36.dp,
            toolLabelSize = 16.dp,
            headerTargetMinWidth = 120.dp,
            frameStroke = 5.dp,
            frameCorner = 14.dp,
            weekdayCorner = 6.dp,
            buttonCorner = 12.dp,
            dayNumber4Or5Rows = 58.dp,
            dayNumber6Rows = 50.dp,
            lunarSize = 16.dp,
            chineseDaySize = 15.dp,
            solarTermSize = 15.dp,
            holidayLabelSize = 16.dp,
            monthTitleSize = 44.dp,
            zodiacSubtitleSize = 15.dp,
            chineseSolarMonthSize = 14.dp,
            monthNumberSize = 92.dp,
            monthNumberWidth = 108.dp,
            monthNumberSingleDigitWidth = 68.dp,
            monthEnglishSize = 30.dp,
            monthNeighborSize = 19.dp,
            monthNeighborArrowSize = 38.dp,
            weekdayThaiSize = 19.dp,
            weekdayEnglishSize = 15.dp,
            weekdayChineseSize = 16.dp,
            lotusWidth = 26.dp,
            sideColumnWidth = 30.dp,
            todayBorderWidth = 4.dp,
            todayBadgeTextSize = 16.dp,
            returnTodayButtonHeight = 48.dp,
            returnTodayTextSize = 20.dp,
            noticeBarHeight = 32.dp,
            noticeBarTextSize = 18.dp,
            swipeFlipThreshold = 64.dp,
            daySheetNumberSize = 136.dp,
            daySheetLeftColumnWidth = 240.dp,
            daySheetInfoTextSize = 22.dp,
            daySheetChineseTextSize = 22.dp,
            daySheetPadCorner = 6.dp,
            helpButtonSize = 40.dp,
            helpButtonTarget = 56.dp,
            helpButtonGap = 16.dp,
            helpButtonTextSize = 24.dp,
            helpCardWidth = 680.dp,
            helpCardRowHeight = 72.dp,
            helpTitleSize = 28.dp,
            helpLineSize = 23.dp,
            helpDetailSize = 19.dp,
            helpFooterSize = 18.dp,
            helpIconSize = 44.dp,
        )

        /** ค่าเริ่มต้น (ธีมใหม่) สำหรับ compact / regular */
        val Compact: CalendarMetrics = ModernCompact
        val Regular: CalendarMetrics = ModernRegular

        fun forSizeClass(
            sizeClass: CalendarSizeClass,
            themeStyle: CalendarThemeStyle = CalendarThemeStyle.DEFAULT,
        ): CalendarMetrics = CalendarThemes.variantFor(themeStyle).metrics(sizeClass)

        /** metrics ธีมใหม่ตามขนาดจอ */
        fun modernFor(sizeClass: CalendarSizeClass): CalendarMetrics = when (sizeClass) {
            CalendarSizeClass.COMPACT -> ModernCompact
            CalendarSizeClass.REGULAR -> ModernRegular
        }
    }
}
