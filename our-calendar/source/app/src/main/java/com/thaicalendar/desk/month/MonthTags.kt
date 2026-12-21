package com.thaicalendar.desk.month

import com.thaicalendar.desk.ink.PenBrushSize
import com.thaicalendar.desk.ink.PenColor
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import java.time.LocalDate

/**
 * ค่า `Modifier.testTag` มาตรฐานจาก ThaiCalendar-handoff.md
 * ใช้ร่วมกันทั้ง Compose UI tests และ Maestro (ผ่าน `testTagsAsResourceId = true`)
 */
object MonthTags {
    // แถบหัวเดือน
    const val MONTH_HEADER = "month_header"
    const val MONTH_TITLE = "month_title"
    const val MONTH_PREV_BTN = "month_prev_btn"
    const val MONTH_NEXT_BTN = "month_next_btn"
    const val MONTH_RETURN_TODAY_BTN = "month_return_today_btn"
    const val MONTH_ENGLISH = "month_english"
    const val MONTH_NUMBER = "month_number"
    const val HELP_BUTTON = "help_button"
    const val HELP_CARD = "help_card"

    // ตารางเดือน
    const val MONTH_GRID = "month_grid"
    const val MONTH_COMMITTED_INK = "month_committed_ink"
    const val MONTH_INK_OVERLAY = "month_ink_overlay"
    const val WEEKDAY_ROW = "weekday_row"
    fun dayCell(date: LocalDate): String = "day_cell_$date"
    fun dayNumber(date: LocalDate): String = "day_number_$date"
    fun dayLabel(date: LocalDate): String = "day_label_$date"
    fun dayLotus(date: LocalDate): String = "day_lotus_$date"
    fun dayPhraPill(date: LocalDate): String = "day_phra_pill_$date"
    fun dayTodayBadge(date: LocalDate): String = "day_today_badge_$date"
    fun dayPageBadge(date: LocalDate): String = "day_page_badge_$date"
    fun dayStickerSlot(date: LocalDate): String = "day_sticker_slot_$date"
    fun dayStickerChip(date: LocalDate, type: StickerType): String = dayStickerChip(date, type.id)
    fun dayStickerChip(date: LocalDate, stickerTypeId: String): String =
        "day_sticker_chip_${date}_$stickerTypeId"
    fun dayStickerOverflow(date: LocalDate): String = "day_sticker_overflow_$date"
    fun emptyCell(index: Int): String = "empty_cell_$index"

    // แถบแจ้งเตือน
    const val NOTICE_BAR = "notice_bar"

    // หน้าต่างเลือกปีและเดือนโดยตรง
    const val MONTH_YEAR_PICKER_DIALOG = "month_year_picker_dialog"
    const val PICKER_YEAR_PREV_BTN = "picker_year_prev_btn"
    const val PICKER_YEAR_NEXT_BTN = "picker_year_next_btn"
    const val PICKER_YEAR_TOGGLE_BTN = "picker_year_toggle_btn"
    const val PICKER_RETURN_TODAY_BTN = "picker_return_today_btn"
    const val PICKER_CLOSE_BTN = "picker_close_btn"
    fun pickerMonth(monthValue: Int): String = "picker_month_$monthValue"
    fun pickerYear(gregorianYear: Int): String = "picker_year_$gregorianYear"

    // แถบเครื่องมือด้านขวา
    const val TOOL_RAIL = "tool_rail"
    const val TOOL_PEN_BLUE = "tool_pen_blue"
    const val TOOL_PEN_RED = "tool_pen_red"
    const val TOOL_PEN_BLACK = "tool_pen_black"
    const val TOOL_ERASER = "tool_eraser"
    const val TOOL_UNDO = "tool_undo"
    const val TOOL_REDO = "tool_redo"
    const val BRUSH_SIZE_POPOVER = "brush_size_popover"
    fun brushSizeOption(size: PenBrushSize): String = "brush_size_${size.prefValue}"
    fun penSizeBadge(color: PenColor): String = "pen_size_badge_${color.prefValue}"

    // หน้าขยายช่องวัน (day-sheet)
    const val DAY_SHEET_ROOT = "day_sheet_root"
    const val DAY_SHEET_COLLAPSE_BTN = "day_sheet_collapse_btn"
    const val DAY_SHEET_PAD = "day_sheet_pad"
    const val DAY_SHEET_HOLIDAY_LABEL = "day_sheet_holiday_label"
    const val DAY_SHEET_INK_OVERLAY = "day_sheet_ink_overlay"

    // แถบสลับแผ่นใน day-sheet (Story 17)
    const val DAY_SHEET_PAGE_BAR = "day_sheet_page_bar"
    const val DAY_SHEET_PREV_PAGE = "day_sheet_prev_page"
    const val DAY_SHEET_NEXT_PAGE = "day_sheet_next_page"
    const val DAY_SHEET_ADD_PAGE = "day_sheet_add_page"
    fun daySheetPagePill(pageIndex: Int): String = "day_sheet_page_pill_$pageIndex"
    const val DAY_SHEET_PAGE_WATERMARK = "day_sheet_page_watermark"
    const val DAY_SHEET_PAGE_MAX_HINT = "day_sheet_page_max_hint"

    // สติ๊กเกอร์สำเร็จรูปใน day-sheet (Story 20–21, CAP-12)
    const val DAY_SHEET_ADD_STICKER_BTN = "day_sheet_add_sticker_btn"
    const val DAY_SHEET_STICKER_LIST = "day_sheet_sticker_list"
    fun daySheetStickerChip(type: StickerType): String = daySheetStickerChip(type.id)
    fun daySheetStickerChip(stickerTypeId: String): String = "day_sheet_sticker_chip_$stickerTypeId"
    fun daySheetStickerBell(type: StickerType): String = daySheetStickerBell(type.id)
    fun daySheetStickerBell(stickerTypeId: String): String = "day_sheet_sticker_bell_$stickerTypeId"
    const val STICKER_PICKER_PANEL = "sticker_picker_panel"
    const val STICKER_PANEL_BACK_BTN = "sticker_panel_back_btn"
    fun stickerCategoryTab(categoryId: String): String = "sticker_category_tab_$categoryId"
    fun stickerRecurrenceOption(recurrence: StickerRecurrence): String =
        "sticker_recurrence_${recurrence.name.lowercase()}"
    const val STICKER_PICKER_REMIND_TOGGLE = "sticker_picker_remind_toggle"
    fun stickerTypeButton(type: StickerType): String = stickerTypeButton(type.id)
    fun stickerTypeButton(stickerTypeId: String): String = "sticker_type_btn_$stickerTypeId"
    const val STICKER_CREATE_OPEN_BTN = "sticker_create_open_btn"
    const val STICKER_CREATE_PANEL = "sticker_create_panel"
    const val STICKER_CREATE_LABEL_INPUT = "sticker_create_label_input"
    const val STICKER_CREATE_LABEL_COUNT = "sticker_create_label_count"
    const val STICKER_CREATE_SAVE_BTN = "sticker_create_save_btn"
    const val STICKER_CREATE_CANCEL_BTN = "sticker_create_cancel_btn"
    fun stickerCreateIcon(iconKey: String): String = "sticker_create_icon_$iconKey"
    fun stickerCreateColor(colorKey: String): String = "sticker_create_color_$colorKey"
    const val STICKER_MANAGE_PANEL = "sticker_manage_panel"
    const val STICKER_MANAGE_REMIND_TOGGLE = "sticker_manage_remind_toggle"
    const val STICKER_DELETE_SINGLE_BTN = "sticker_delete_single_btn"
    const val STICKER_SKIP_TODAY_BTN = "sticker_skip_today_btn"
    const val STICKER_STOP_SERIES_BTN = "sticker_stop_series_btn"
    const val STICKER_DELETE_CUSTOM_DEF_BTN = "sticker_delete_custom_def_btn"
}
