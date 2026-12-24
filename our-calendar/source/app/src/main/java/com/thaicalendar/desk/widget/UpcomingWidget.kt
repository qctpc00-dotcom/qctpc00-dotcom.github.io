package com.thaicalendar.desk.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.desk.MainActivity
import com.thaicalendar.desk.R
import com.thaicalendar.desk.month.HolidayRepositoryDataProvider
import com.thaicalendar.desk.month.LotteryDates
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.month.TextNotes
import com.thaicalendar.holidays.HolidayRepository
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * วิดเจ็ต "วันสำคัญที่กำลังจะถึง": วันหยุด วันพระ วันหวยออก และวันที่มีโน้ต 4 รายการถัดไป (ภายใน 60 วัน)
 * อัปเดตพร้อมวิดเจ็ต "วันนี้" (เที่ยงคืน / ออกจากแอป / ทุก 30 นาที)
 */
class UpcomingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context)
    }

    companion object {
        private val ROW_IDS = intArrayOf(R.id.up_row1, R.id.up_row2, R.id.up_row3, R.id.up_row4)
        private val DATE_IDS = intArrayOf(R.id.up_date1, R.id.up_date2, R.id.up_date3, R.id.up_date4)
        private val TEXT_IDS = intArrayOf(R.id.up_text1, R.id.up_text2, R.id.up_text3, R.id.up_text4)
        private val MONTHS = listOf("ม.ค.", "ก.พ.", "มี.ค.", "เม.ย.", "พ.ค.", "มิ.ย.", "ก.ค.", "ส.ค.", "ก.ย.", "ต.ค.", "พ.ย.", "ธ.ค.")
        private val WEEKDAYS = listOf("จ.", "อ.", "พ.", "พฤ.", "ศ.", "ส.", "อา.")

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, UpcomingWidget::class.java))
            if (ids.isEmpty()) return
            val views = runCatching { build(context) }.getOrElse { empty(context, "แตะเพื่อเปิดปฏิทิน") }
            manager.updateAppWidget(ids, views)
        }

        private fun build(context: Context): RemoteViews {
            TextNotes.init(context)
            val today = LocalDate.now()
            val repo = HolidayRepository(storageDir = File(context.filesDir, "holidays").toPath())
            val engine = CalendarEngine.withAdditionalThaiYearTypes(repo.additionalThaiYearTypes()).engine
            val provider = HolidayRepositoryDataProvider(repo)
            val items = ArrayList<Pair<LocalDate, String>>()
            var month = YearMonth.from(today)
            repeat(3) {
                val state = MonthPresenter.buildMonthState(
                    displayedMonth = month,
                    today = today,
                    showChineseCalendar = false,
                    calendarEngine = engine,
                    holidayProvider = provider,
                )
                state.cells.filterIsInstance<MonthCellUiModel.Day>()
                    .filter { !it.date.isBefore(today) && !it.date.isAfter(today.plusDays(60)) }
                    .forEach { cell ->
                        val parts = listOfNotNull(
                            cell.fullHolidayName?.trim(),
                            if (cell.isWanPhra) "วันพระ" else null,
                            if (LotteryDates.isDrawDay(cell.date)) "หวยออก" else null,
                            TextNotes.get(cell.date)?.let { "✎ " + it.lineSequence().first() },
                        )
                        if (parts.isNotEmpty()) items += cell.date to parts.joinToString(" · ")
                    }
                month = month.plusMonths(1)
            }
            val v = RemoteViews(context.packageName, R.layout.widget_upcoming)
            val shown = items.distinctBy { it.first }.sortedBy { it.first }.take(4)
            ROW_IDS.forEachIndexed { i, rowId ->
                val item = shown.getOrNull(i)
                if (item == null) {
                    v.setViewVisibility(rowId, View.GONE)
                } else {
                    val (d, text) = item
                    val dayLabel = when (d) {
                        today -> "วันนี้"
                        today.plusDays(1) -> "พรุ่งนี้"
                        else -> "${WEEKDAYS[d.dayOfWeek.value - 1]} ${d.dayOfMonth} ${MONTHS[d.monthValue - 1]}"
                    }
                    v.setViewVisibility(rowId, View.VISIBLE)
                    v.setTextViewText(DATE_IDS[i], dayLabel)
                    v.setTextViewText(TEXT_IDS[i], text)
                }
            }
            v.setViewVisibility(R.id.up_empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
            v.setOnClickPendingIntent(R.id.up_root, openApp(context))
            return v
        }

        private fun empty(context: Context, message: String): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_upcoming)
            ROW_IDS.forEach { v.setViewVisibility(it, View.GONE) }
            v.setViewVisibility(R.id.up_empty, View.VISIBLE)
            v.setTextViewText(R.id.up_empty, message)
            v.setOnClickPendingIntent(R.id.up_root, openApp(context))
            return v
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            2,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
