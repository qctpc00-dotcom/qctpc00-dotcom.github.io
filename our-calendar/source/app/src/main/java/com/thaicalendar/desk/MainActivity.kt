package com.thaicalendar.desk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.thaicalendar.desk.app.AppRoot
import com.thaicalendar.desk.backup.AndroidBackupDocumentStorage
import com.thaicalendar.desk.backup.BackupService
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.InkStoreRepository
import com.thaicalendar.desk.ink.SharedPreferencesToolPreferences
import com.thaicalendar.desk.ink.ToolPreferences
import com.thaicalendar.desk.kiosk.AndroidKioskController
import com.thaicalendar.desk.kiosk.KioskController
import com.thaicalendar.desk.month.MonthViewModel
import com.thaicalendar.desk.night.applyWindowNightDim
import com.thaicalendar.desk.reminder.ReminderBus
import com.thaicalendar.desk.reminder.ReminderScheduler
import com.thaicalendar.desk.settings.AppSettingsStore
import com.thaicalendar.desk.settings.PinGate
import com.thaicalendar.desk.settings.SharedPreferencesAppSettingsStore
import com.thaicalendar.desk.spike.RenderPath
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.time.SystemAppClock
import com.thaicalendar.holidays.HolidayRepository
import com.thaicalendar.inkstore.InkStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var inkRepository: InkRepository
    private lateinit var monthViewModel: MonthViewModel
    private lateinit var settingsStore: AppSettingsStore
    private lateinit var kioskController: KioskController
    private var fullHeightDp by mutableStateOf(0.dp)
    private var resumeGeneration by mutableIntStateOf(0)
    private var dateTimeReceiverRegistered = false

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        resumeGeneration++
    }

    private val dateTimeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (::monthViewModel.isInitialized) {
                monthViewModel.syncWithClock()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // วาดเต็มจอรวมบริเวณรอยบาก (API 28+)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        hideSystemBars()
        com.thaicalendar.desk.month.TextNotes.init(applicationContext)
        com.thaicalendar.desk.month.UiPrefs.init(applicationContext)
        runCatching { com.thaicalendar.desk.month.NoteReminders.rescheduleAll(applicationContext) }
        runCatching { com.thaicalendar.desk.update.UpdateChecker.checkInBackground(applicationContext) }

        val holidaysDir = File(filesDir, "holidays").toPath()
        val holidayRepository = HolidayRepository(storageDir = holidaysDir)
        val appClock: AppClock = clockOverrideForTest ?: SystemAppClock()
        settingsStore = settingsStoreFactoryForTest?.invoke(applicationContext)
            ?: SharedPreferencesAppSettingsStore(applicationContext)
        val pinGate = PinGate(store = settingsStore, clock = appClock)
        kioskController = kioskControllerFactoryForTest?.invoke(this)
            ?: AndroidKioskController(
                activity = this,
                onRequestRoleIntent = { intent -> roleLauncher.launch(intent) },
            )
        inkRepository = inkRepositoryFactoryForTest?.invoke(applicationContext, appClock)
            ?: InkStoreRepository(
                InkStore(
                    context = applicationContext,
                    clock = appClock::epochMillis,
                ),
            )
        val backupService = BackupService(
            inkRepository = inkRepository,
            storage = AndroidBackupDocumentStorage(applicationContext),
            clock = appClock,
        )
        monthViewModel = MonthViewModel(
            holidayRepository = holidayRepository,
            clock = appClock,
            inkRepository = inkRepository,
            initialShowChineseCalendar = settingsStore.loadShowChineseCalendar(),
            computeDispatcher = Dispatchers.Default,
            toolPreferences = toolPreferencesFactoryForTest?.invoke(applicationContext)
                ?: SharedPreferencesToolPreferences(applicationContext),
        )

        // Story 13: ความพร้อมเตือนที่เก็บไว้ (notice-bar) + ตั้งเวลาเตือนใหม่เมื่อวันหยุด/สติ๊กเกอร์เปลี่ยน + การ์ดเปิดจอ/ทับหน้าล็อก
        ReminderBus.setReminderUnavailable(settingsStore.loadReminderHealth().isUnavailable)
        monthViewModel.onHolidayDataChanged = { requestReminderReschedule("holidays-changed") }
        monthViewModel.onStickerDataChanged = { requestReminderReschedule("stickers-changed") }
        lifecycleScope.launch {
            ReminderBus.active.collectLatest { active ->
                applyReminderWindowFlags(active != null)
                if (active != null) {
                    // เปิดจอแค่ตอนการ์ดขึ้น — ถ้าคงไว้ ทุก relayout จะเปิดจอกลับ ผู้ใช้กดดับจอไม่ได้ (พบบน Huawei)
                    delay(TURN_SCREEN_ON_WINDOW_MS)
                    setTurnScreenOn(false)
                }
            }
        }

        fullHeightDp = measureFullScreenHeightDp()
        setContent {
            AppRoot(
                monthViewModel = monthViewModel,
                settingsStore = settingsStore,
                pinGate = pinGate,
                kioskController = kioskController,
                clock = appClock,
                resumeGeneration = resumeGeneration,
                onRefreshHolidays = { monthViewModel.refreshHolidaysNow() },
                inkRepository = inkRepository,
                backupService = backupService,
                fullScreenHeightDp = fullHeightDp,
                renderPathOverride = renderPathOverrideForTest,
                onRequestReminderReschedule = ::requestReminderReschedule,
                onNightDimChanged = ::applyNightScreenBrightness,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        if (!dateTimeReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(
                this,
                dateTimeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            dateTimeReceiverRegistered = true
        }
    }

    override fun onResume() {
        super.onResume()
        resumeGeneration++
        if (::monthViewModel.isInitialized) {
            monthViewModel.syncWithClock()
        }
        requestReminderReschedule("resume")
    }

    /**
     * Story 13: ตั้งเวลาเตือนใหม่บน thread พื้นหลัง
     * ระหว่าง instrumented test ที่ฉีด store ปลอม ([settingsStoreFactoryForTest]) ไม่ตั้ง alarm จริง
     * (กันการ์ดเด้งกลางเทสต์ช่วง 07:00/18:00) เว้นแต่ฉีด [reminderRescheduleOverrideForTest]
     */
    private fun requestReminderReschedule(reason: String) {
        val override = reminderRescheduleOverrideForTest
        when {
            override != null -> override(reason)
            settingsStoreFactoryForTest != null -> Unit
            else -> ReminderScheduler.requestReschedule(applicationContext, reason)
        }
    }

    /** การ์ดเตือนแสดงอยู่: ขึ้นทับหน้าล็อก (ไม่มีรหัส) เปิดจอ (ชั่วครู่ ดู [TURN_SCREEN_ON_WINDOW_MS]) และคงจอไว้จนการ์ดปิด */
    private fun applyReminderWindowFlags(showing: Boolean) {
        setShowWhenLocked(showing)
        setTurnScreenOn(showing)
        if (showing) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Story 16 (CAP-8): หรี่ความสว่างเฉพาะหน้าต่างแอป (~5%) ขณะอยู่ night-screen และคืนค่าเดิมของเครื่องทันทีเมื่อออก */
    private fun applyNightScreenBrightness(dimmed: Boolean) {
        applyWindowNightDim(window, dimmed)
    }

    override fun onStop() {
        // วิดเจ็ต "วันนี้" แสดงสติ๊กเกอร์/วันหยุดล่าสุดหลังออกจากแอป
        runCatching { com.thaicalendar.desk.widget.TodayWidget.updateAll(applicationContext) }
        if (dateTimeReceiverRegistered) {
            unregisterReceiver(dateTimeReceiver)
            dateTimeReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        fullHeightDp = measureFullScreenHeightDp()
        hideSystemBars()
    }

    override fun onDestroy() {
        if (::monthViewModel.isInitialized) {
            monthViewModel.close()
        }
        if (::inkRepository.isInitialized) {
            inkRepository.close()
        }
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    /**
     * วัดความสูงเต็มจอแนวนอน (ด้านสั้นสุด ไม่หักแถบระบบ) เพื่อแยก compact (< 640dp) กับ regular (≥ 640dp)
     */
    private fun measureFullScreenHeightDp(): Dp {
        val density = resources.displayMetrics.density.takeIf { it > 0f } ?: 1f
        val (widthPx, heightPx) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val realMetrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(realMetrics)
            realMetrics.widthPixels to realMetrics.heightPixels
        }
        val landscapeHeightPx = minOf(widthPx, heightPx)
        return (landscapeHeightPx / density).dp
    }

    /** immersive: ซ่อน status/navigation bar ปัดขอบจอเพื่อเรียกชั่วคราว */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        /** Testability hooks (B-02): ใช้เฉพาะใน Compose UI / instrumented tests เพื่อฉีด RenderPath, InkRepository, AppClock หรือ ToolPreferences */
        @Volatile
        internal var renderPathOverrideForTest: RenderPath? = null

        @Volatile
        internal var inkRepositoryFactoryForTest: ((Context, AppClock) -> InkRepository)? = null

        @Volatile
        internal var clockOverrideForTest: AppClock? = null

        @Volatile
        internal var toolPreferencesFactoryForTest: ((Context) -> ToolPreferences)? = null

        @Volatile
        internal var settingsStoreFactoryForTest: ((Context) -> AppSettingsStore)? = null

        @Volatile
        internal var kioskControllerFactoryForTest: ((MainActivity) -> KioskController)? = null

        /** ช่วงที่ตั้ง turnScreenOn ไว้หลังการ์ดขึ้น (พอให้ full-screen intent/หน้าต่างเปิดจอ) แล้วคืนค่า ให้กดดับจอได้ */
        private const val TURN_SCREEN_ON_WINDOW_MS = 5_000L

        @Volatile
        internal var reminderRescheduleOverrideForTest: ((String) -> Unit)? = null

        internal fun resetTestOverrides() {
            renderPathOverrideForTest = null
            inkRepositoryFactoryForTest = null
            clockOverrideForTest = null
            toolPreferencesFactoryForTest = null
            settingsStoreFactoryForTest = null
            kioskControllerFactoryForTest = null
            reminderRescheduleOverrideForTest = null
        }
    }
}
