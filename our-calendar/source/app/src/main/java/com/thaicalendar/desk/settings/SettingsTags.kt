package com.thaicalendar.desk.settings

import com.thaicalendar.desk.reminder.ReadinessIssue
import com.thaicalendar.desk.ui.theme.CalendarThemeStyle
import java.time.LocalDate

/**
 * ค่า `Modifier.testTag` สำหรับ Story 9 (ตั้งครั้งแรก, แตะค้างชื่อเดือน, pin-pad, การตั้งค่า)
 */
object SettingsTags {
    // วงแหวนและคำแนะนำแตะค้างชื่อเดือน
    const val SETTINGS_HOLD_RING = "settings_hold_ring"
    const val SETTINGS_HOLD_HINT = "settings_hold_hint"
    const val SETTINGS_ONCE_HINT = "settings_once_hint"

    // ตั้งครั้งแรก (First Run)
    const val FIRST_RUN_ROOT = "first_run_root"
    const val FIRST_RUN_DATE_OK_BTN = "first_run_date_ok_btn"
    const val FIRST_RUN_DATE_SETTINGS_BTN = "first_run_date_settings_btn"
    const val FIRST_RUN_RECOVERY_CODE = "first_run_recovery_code"
    const val FIRST_RUN_RECOVERY_DONE_BTN = "first_run_recovery_done_btn"
    const val FIRST_RUN_SET_HOME_BTN = "first_run_set_home_btn"
    const val FIRST_RUN_FALLBACK_NOTICE = "first_run_fallback_notice"
    const val FIRST_RUN_FINISH_BTN = "first_run_finish_btn"
    const val FIRST_RUN_NEXT_BTN = "first_run_next_btn"
    const val FIRST_RUN_TRY_CHIME_ROOT = "first_run_try_chime_root"

    // แป้น PIN (pin-pad)
    const val PIN_PAD_ROOT = "pin_pad_root"
    const val PIN_PAD_DOTS = "pin_pad_dots"
    const val PIN_PAD_MESSAGE = "pin_pad_message"
    const val PIN_PAD_LOCKOUT_TEXT = "pin_pad_lockout_text"
    const val PIN_PAD_FORGOT_BTN = "pin_pad_forgot_btn"
    const val PIN_PAD_BACK_BTN = "pin_pad_back_btn"
    const val PIN_PAD_DELETE_BTN = "pin_pad_delete_btn"
    fun pinDigit(digit: Int): String = "pin_digit_$digit"

    // หน้าการตั้งค่า
    const val SETTINGS_ROOT = "settings_root"
    const val SETTINGS_BACK_BTN = "settings_back_btn"
    const val SETTINGS_ROW_CHINESE = "settings_row_chinese"
    const val SETTINGS_SWITCH_CHINESE = "settings_switch_chinese"
    const val SETTINGS_ROW_THEME = "settings_row_theme"
    const val SETTINGS_THEME_DIALOG = "settings_theme_dialog"

    /** ตัวเลือกธีมในกล่องเลือกธีม เช่น `settings_theme_option_modern` */
    fun themeOption(style: CalendarThemeStyle): String = "settings_theme_option_${style.storageKey}"
    const val SETTINGS_ROW_HOLIDAYS = "settings_row_holidays"
    const val SETTINGS_ROW_REMINDERS = "settings_row_reminders"
    const val SETTINGS_ROW_NIGHT_MODE = "settings_row_night_mode"
    const val SETTINGS_ROW_DAY_NUMBER_DISPLAY = "settings_row_day_number_display"
    const val SETTINGS_ROW_BACKUP = "settings_row_backup"
    const val SETTINGS_ROW_KIOSK = "settings_row_kiosk"
    const val SETTINGS_ROW_CHANGE_PIN = "settings_row_change_pin"
    const val SETTINGS_ROW_LICENSES = "settings_row_licenses"

    // หน้าย่อยใบอนุญาตโอเพนซอร์ส
    const val LICENSES_ROOT = "licenses_root"
    const val LICENSES_ERROR = "licenses_error"

    // หน้าย่อยวันหยุด
    const val HOLIDAYS_REFRESH_BTN = "holidays_refresh_btn"
    const val HOLIDAYS_STATUS_TEXT = "holidays_status_text"
    const val HOLIDAYS_PREV_YEAR = "holidays_prev_year"
    const val HOLIDAYS_NEXT_YEAR = "holidays_next_year"
    const val HOLIDAYS_YEAR_TITLE = "holidays_year_title"
    const val HOLIDAYS_EMPTY_TEXT = "holidays_empty_text"
    const val HOLIDAYS_ADD_BTN = "holidays_add_btn"
    fun holidayRow(date: LocalDate): String = "holiday_row_$date"
    fun holidayRowBadge(date: LocalDate): String = "holiday_row_badge_$date"

    // ปฏิทินเลือกวัน (เพิ่มวันหยุด)
    const val DATE_PICKER = "holiday_date_picker"
    const val DATE_PICKER_PREV = "holiday_date_picker_prev"
    const val DATE_PICKER_NEXT = "holiday_date_picker_next"
    const val DATE_PICKER_TITLE = "holiday_date_picker_title"
    const val DATE_PICKER_TODAY = "holiday_date_picker_today"
    const val DATE_PICKER_CANCEL = "holiday_date_picker_cancel"
    fun datePickerDay(date: LocalDate): String = "holiday_date_picker_day_$date"

    // ฟอร์มเพิ่ม/แก้วันหยุด
    const val HOLIDAY_FORM = "holiday_form"
    const val HOLIDAY_FORM_DATE = "holiday_form_date"
    const val HOLIDAY_FORM_NAME = "holiday_form_name"
    const val HOLIDAY_FORM_HINT = "holiday_form_hint"
    const val HOLIDAY_FORM_ERROR = "holiday_form_error"
    const val HOLIDAY_FORM_OK = "holiday_form_ok"
    const val HOLIDAY_FORM_CANCEL = "holiday_form_cancel"
    const val HOLIDAY_FORM_DISABLE = "holiday_form_disable"
    const val HOLIDAY_FORM_RESET = "holiday_form_reset"
    const val HOLIDAY_FORM_DELETE = "holiday_form_delete"
    const val HOLIDAY_CONFIRM_DIALOG = "holiday_confirm_dialog"
    const val HOLIDAY_CONFIRM_OK = "holiday_confirm_ok"
    const val HOLIDAY_CONFIRM_CANCEL = "holiday_confirm_cancel"

    // หน้าย่อยหน้าจอหลักของเครื่อง
    const val KIOSK_STATUS_TEXT = "kiosk_status_text"
    const val KIOSK_SET_HOME_BTN = "kiosk_set_home_btn"
    const val KIOSK_FALLBACK_NOTICE = "kiosk_fallback_notice"
    const val KIOSK_EXIT_MODE_BTN = "kiosk_exit_mode_btn"

    // หน้าย่อยเปลี่ยน PIN
    const val CHANGE_PIN_RECOVERY_CODE = "change_pin_recovery_code"
    const val CHANGE_PIN_DONE_BTN = "change_pin_done_btn"

    // หน้าย่อยสำรองข้อมูล
    const val BACKUP_ROOT = "backup_root"
    const val BACKUP_RECOVERY_NOTICE = "backup_recovery_notice"
    const val BACKUP_ACK_RECOVERY_BTN = "backup_ack_recovery_btn"
    const val BACKUP_EXPORT_BTN = "backup_export_btn"
    const val BACKUP_IMPORT_BTN = "backup_import_btn"
    const val BACKUP_PROGRESS = "backup_progress"
    const val BACKUP_STATUS_TEXT = "backup_status_text"
    const val BACKUP_IMPORT_DIALOG = "backup_import_dialog"
    const val BACKUP_IMPORT_CONFIRM_BTN = "backup_import_confirm_btn"
    const val BACKUP_IMPORT_CANCEL_BTN = "backup_import_cancel_btn"
    const val BACKUP_RESET_BTN = "backup_reset_btn"
    const val BACKUP_RESET_DIALOG = "backup_reset_dialog"
    const val BACKUP_RESET_PROCEED_PIN_BTN = "backup_reset_proceed_pin_btn"
    const val BACKUP_RESET_CANCEL_BTN = "backup_reset_cancel_btn"
    const val BACKUP_RESET_PIN_CANCEL_BTN = "backup_reset_pin_cancel_btn"

    // หน้าย่อยการเตือน (Story 14)
    const val REMINDERS_ROOT = "reminders_root"
    const val REMINDER_ROW_WAN_PHRA = "reminder_row_wan_phra"
    const val REMINDER_SWITCH_WAN_PHRA = "reminder_switch_wan_phra"
    const val REMINDER_ROW_HOLIDAY = "reminder_row_holiday"
    const val REMINDER_SWITCH_HOLIDAY = "reminder_switch_holiday"
    const val REMINDER_ROW_STICKER = "reminder_row_sticker"
    const val REMINDER_SWITCH_STICKER = "reminder_switch_sticker"
    const val REMINDER_ROW_EVE = "reminder_row_eve"
    const val REMINDER_SWITCH_EVE = "reminder_switch_eve"
    const val REMINDER_TIME_EVE = "reminder_time_eve"
    const val REMINDER_ROW_MORNING = "reminder_row_morning"
    const val REMINDER_SWITCH_MORNING = "reminder_switch_morning"
    const val REMINDER_TIME_MORNING = "reminder_time_morning"
    const val REMINDER_VOLUME_SLIDER = "reminder_volume_slider"
    const val REMINDER_VOLUME_WARNING = "reminder_volume_warning"
    const val REMINDER_TRY_CHIME_BTN = "reminder_try_chime_btn"
    const val REMINDER_ROW_SOUND = "reminder_row_sound"
    const val REMINDER_SOUND_VALUE = "reminder_sound_value"
    const val REMINDER_SOUND_DIALOG = "reminder_sound_dialog"
    const val REMINDER_SOUND_OPTION_VOICE = "reminder_sound_option_voice"
    const val REMINDER_SOUND_OPTION_CHIME = "reminder_sound_option_chime"
    const val REMINDER_READINESS_ROW = "reminder_readiness_row"
    const val REMINDER_READINESS_TEXT = "reminder_readiness_text"

    // ตัวเลือกเวลาเตือน
    const val REMINDER_TIME_PICKER = "reminder_time_picker"
    const val REMINDER_TIME_PICKER_VALUE = "reminder_time_picker_value"
    const val REMINDER_TIME_PICKER_OK = "reminder_time_picker_ok"
    const val REMINDER_TIME_PICKER_CANCEL = "reminder_time_picker_cancel"
    fun reminderTimeHour(hour: Int): String = "reminder_time_hour_$hour"
    fun reminderTimeMinute(minute: Int): String = "reminder_time_minute_$minute"

    // หน้าย่อยคำแนะนำความพร้อมเตือน
    const val READINESS_ROOT = "readiness_root"
    const val READINESS_SUMMARY = "readiness_summary"
    const val READINESS_ADVICE = "readiness_advice"
    fun readinessItem(issue: ReadinessIssue): String = "readiness_item_${issue.name.lowercase()}"
    fun readinessFixButton(issue: ReadinessIssue): String = "readiness_fix_${issue.name.lowercase()}"
    fun readinessManualHint(issue: ReadinessIssue): String = "readiness_manual_${issue.name.lowercase()}"

    // หน้าย่อยโหมดกลางคืน (Story 16)
    const val NIGHT_MODE_ROOT = "night_mode_root"
    const val NIGHT_MODE_ROW_ENABLED = "night_mode_row_enabled"
    const val NIGHT_MODE_SWITCH_ENABLED = "night_mode_switch_enabled"
    const val NIGHT_MODE_ROW_START = "night_mode_row_start"
    const val NIGHT_MODE_TIME_START = "night_mode_time_start"
    const val NIGHT_MODE_ROW_END = "night_mode_row_end"
    const val NIGHT_MODE_TIME_END = "night_mode_time_end"
    const val NIGHT_MODE_SAME_TIME_HINT = "night_mode_same_time_hint"
    const val NIGHT_TIME_PICKER = "night_time_picker"
    const val NIGHT_TIME_PICKER_VALUE = "night_time_picker_value"
    const val NIGHT_TIME_PICKER_OK = "night_time_picker_ok"
    const val NIGHT_TIME_PICKER_CANCEL = "night_time_picker_cancel"
    fun nightTimeHour(hour: Int): String = "night_time_hour_$hour"
    fun nightTimeMinute(minute: Int): String = "night_time_minute_$minute"

    // หน้าย่อยตัวเลขวันที่และเส้นหมึก (Story 24)
    const val DAY_NUMBER_DISPLAY_SCREEN = "day_number_display_screen"
    const val DAY_NUMBER_DISPLAY_PREVIEW_EMPTY = "day_number_display_preview_empty"
    const val DAY_NUMBER_DISPLAY_PREVIEW_INK = "day_number_display_preview_ink"
    fun dayNumberDisplayMode(storageKey: String): String = "day_number_display_mode_$storageKey"
    const val ROW_INK_HALO = "row_ink_halo"
    const val SWITCH_INK_HALO = "switch_ink_halo"
}
