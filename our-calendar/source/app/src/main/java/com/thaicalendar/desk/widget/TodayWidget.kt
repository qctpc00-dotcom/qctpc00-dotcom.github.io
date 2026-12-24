package com.thaicalendar.desk.widget

import android.app.AlarmManager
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
import com.thaicalendar.desk.month.MonthCellUiModel
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore
import com.thaicalendar.holidays.HolidayRepository
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * วิดเจ็ต "วันนี้" บนหน้าจอหลัก: วันที่ ข้างขึ้น-แรม วันจีน วันหยุด/วันพระ และเลขมงคล
 * อัปเดตเองทุกเที่ยงคืน (AlarmManager) + ทุก 30 นาทีตามระบบ + เมื่อเปลี่ยนเวลา/โซนเวลา แตะเพื่อเปิดแอป
 */
class TodayWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context)
    }

    override fun onEnabled(context: Context) {
        updateAll(context)
    }

    override fun onDisabled(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(midnightIntent(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_MIDNIGHT,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            -> updateAll(context)
        }
    }

    companion object {
        const val ACTION_MIDNIGHT = "com.thaicalendar.desk.widget.MIDNIGHT"

        /**
         * ขอให้ตัวเรียกแอป (launcher) วางวิดเจ็ตบนหน้าจอหลักให้ — ระบบจะเด้งถามยืนยัน
         * คืน false ถ้าตัวเรียกแอปนี้ไม่รองรับ (ต้องไปเพิ่มจากรายการวิดเจ็ตเอง)
         */
        fun requestPin(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            if (!manager.isRequestPinAppWidgetSupported) return false
            return runCatching {
                manager.requestPinAppWidget(ComponentName(context, TodayWidget::class.java), null, null)
            }.getOrDefault(false)
        }

        /** อัปเดตวิดเจ็ตทุกตัว (เรียกจากแอปได้ เช่น ตอนเขียนโน้ตหรือแก้วันหยุด) */
        fun updateAll(context: Context) {
            runCatching { UpcomingWidget.updateAll(context) }
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            val views = runCatching { buildViews(context) }.getOrElse { fallbackViews(context) }
            manager.updateAppWidget(ids, views)
            scheduleMidnight(context)
        }

        private fun buildViews(context: Context): RemoteViews {
            val today = LocalDate.now()
            com.thaicalendar.desk.month.TextNotes.init(context)
            val repo = HolidayRepository(storageDir = File(context.filesDir, "holidays").toPath())
            val engine = CalendarEngine.withAdditionalThaiYearTypes(repo.additionalThaiYearTypes()).engine
            val showChinese = runCatching {
                SharedPreferencesAppSettingsStore(context).loadShowChineseCalendar()
            }.getOrDefault(true)
            val state = MonthPresenter.buildMonthState(
                displayedMonth = YearMonth.from(today),
                today = today,
                showChineseCalendar = showChinese,
                calendarEngine = engine,
                holidayProvider = HolidayRepositoryDataProvider(repo),
            )
            val cell = state.cells.filterIsInstance<MonthCellUiModel.Day>().first { it.date == today }

            val v = RemoteViews(context.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.widget_day, cell.dayNumberText)
            v.setTextViewText(R.id.widget_weekday, "${cell.weekdayFullText} · ${cell.monthYearText}")
            val lunar = listOfNotNull(cell.lunarFullText, cell.chineseFullText).joinToString(" · ")
            setOptional(v, R.id.widget_lunar, lunar.ifBlank { null })
            val special = listOfNotNull(
                cell.fullHolidayName?.trim(),
                if (cell.isWanPhra && cell.fullHolidayName == null) "วันพระ" else null,
                cell.stickers.firstOrNull()?.labelThai,
                com.thaicalendar.desk.month.TextNotes.get(today)?.let { "✎ " + it.lineSequence().first() },
            ).joinToString(" · ")
            setOptional(v, R.id.widget_special, special.ifBlank { null })
            val lucky = cell.luckyNumbers
            if (lucky != null) {
                v.setViewVisibility(R.id.widget_lucky_box, View.VISIBLE)
                v.setTextViewText(R.id.widget_lucky_two, lucky.twoDigit)
                v.setTextViewText(R.id.widget_lucky_three, lucky.threeDigit)
            } else {
                v.setViewVisibility(R.id.widget_lucky_box, View.GONE)
            }
            v.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
            return v
        }

        private fun fallbackViews(context: Context): RemoteViews {
            val today = LocalDate.now()
            val v = RemoteViews(context.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.widget_day, today.dayOfMonth.toString())
            v.setTextViewText(R.id.widget_weekday, "แตะเพื่อเปิดปฏิทิน")
            v.setViewVisibility(R.id.widget_lunar, View.GONE)
            v.setViewVisibility(R.id.widget_special, View.GONE)
            v.setViewVisibility(R.id.widget_lucky_box, View.GONE)
            v.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context))
            return v
        }

        private fun setOptional(v: RemoteViews, id: Int, text: String?) {
            if (text == null) {
                v.setViewVisibility(id, View.GONE)
            } else {
                v.setViewVisibility(id, View.VISIBLE)
                v.setTextViewText(id, text)
            }
        }

        private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun midnightIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, TodayWidget::class.java).setAction(ACTION_MIDNIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun scheduleMidnight(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val next = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli() + 5_000L
            // ไม่ต้องตรงวินาที: setAndAllowWhileIdle ไม่ต้องขอสิทธิ์ตั้งปลุกแบบแม่นยำ
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, midnightIntent(context))
        }
    }
}
