package com.thaicalendar.desk.reminder

import android.media.AudioManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.calendar.CalendarEngine
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.desk.R
import com.thaicalendar.desk.ui.theme.CalendarColors
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.holidays.HolidayRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Debug-only (Story 12): `adb shell am start -a android.intent.action.VIEW -d thaicalendar-debug://reminder-preview`
 * ลองฟังเสียงสัญญาณเตือน 1/2 รอบ และดูข้อความเตือนจริงทุกวันสำคัญปี 2569–2570 ขนาดเท่าการ์ดจริง
 */
class ReminderPreviewActivity : ComponentActivity() {

    private lateinit var player: ReminderSoundPlayer
    private var status by mutableStateOf("พร้อม")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        player = ReminderSoundPlayer(
            context = this,
            onDone = { status = "เล่นจบ" },
            onError = { status = "ผิดพลาด: $it" },
        )
        setContent { PreviewScreen() }
    }

    override fun onStop() {
        super.onStop()
        player.stop()
    }

    @Composable
    private fun PreviewScreen() {
        val audioManager = remember { getSystemService(AudioManager::class.java) }
        var volumeText by remember { mutableStateOf(alarmVolumeText(audioManager)) }
        val rows by produceState<List<PreviewRow>?>(initialValue = null) {
            value = withContext(Dispatchers.Default) { loadRows() }
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(CalendarColors.Paper)
                .padding(24.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ChimeButton("เล่นเสียง 1 รอบ", "play-1") {
                    volumeText = alarmVolumeText(audioManager)
                    status = "กำลังเล่น 1 รอบ"
                    player.play(rounds = 1)
                }
                ChimeButton("เล่นเสียง 2 รอบ", "play-2") {
                    volumeText = alarmVolumeText(audioManager)
                    status = "กำลังเล่น 2 รอบ"
                    player.play(rounds = 2)
                }
                ChimeButton("พูด \"พรุ่งนี้วันพระ\"", "play-voice") {
                    volumeText = alarmVolumeText(audioManager)
                    status = "กำลังเล่นเสียงพูด"
                    player.play(
                        ReminderSoundPlanner.plan(
                            mode = ReminderSoundMode.VOICE,
                            voiceResIds = VoiceClipCatalog.resIds(listOf(VoiceClipKeys.LEAD_EVE_WAN_PHRA)),
                            chimeResId = R.raw.reminder_chime,
                            rounds = 1,
                        ),
                    )
                }
                ChimeButton("หยุด", "stop") {
                    player.stop()
                    status = "หยุดแล้ว"
                }
            }
            Text(
                text = "$volumeText · $status",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 20.sp,
                color = CalendarColors.Navy,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            HorizontalDivider()
            val list = rows
            if (list == null) {
                Text("กำลังโหลด…", fontFamily = CalendarFonts.Sarabun, fontSize = 20.sp)
            } else {
                Text(
                    "ข้อความเตือน ${list.size} วัน (ปี ๒๕๖๙–๒๕๗๐)",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = 18.sp,
                    color = CalendarColors.PrintInk,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                LazyColumn(Modifier.fillMaxWidth().testTag("reminder-list")) {
                    items(list, key = { it.date.toEpochDay() }) { row -> PreviewItem(row) }
                }
            }
        }
    }

    @Composable
    private fun ChimeButton(label: String, tag: String, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = CalendarColors.Navy),
            modifier = Modifier.testTag(tag),
        ) {
            Text(label, fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1, softWrap = false)
        }
    }

    @Composable
    private fun PreviewItem(row: PreviewRow) {
        Column(Modifier.padding(vertical = 12.dp)) {
            // ขนาดเท่า typography.month-title ของ reminder-card (Kanit 40 หนา 700 สีแดง)
            Text(
                row.eveMessage,
                fontFamily = CalendarFonts.Kanit,
                fontWeight = FontWeight.Bold,
                fontSize = 40.sp,
                lineHeight = 44.sp,
                color = CalendarColors.Red,
            )
            Text(
                "${row.fullDate} · เช้าวันนั้น: ${row.morningMessage}",
                fontFamily = CalendarFonts.Sarabun,
                fontSize = 20.sp,
                color = CalendarColors.PrintInk,
            )
        }
    }

    private fun alarmVolumeText(am: AudioManager): String {
        val v = am.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        Log.i(ReminderSoundPlayer.TAG, "alarm volume $v/$max")
        return "เสียงนาฬิกาปลุก $v/$max"
    }

    private fun loadRows(): List<PreviewRow> {
        // ใช้ที่เก็บวันหยุดเดียวกับแอป (รวมชื่อที่คนดูแลแก้) อ่านอย่างเดียว ไม่ดึงจากเน็ต
        val repo = HolidayRepository(storageDir = File(filesDir, "holidays").toPath())
        val engine = CalendarEngine.withAdditionalThaiYearTypes(repo.additionalThaiYearTypes()).engine
        val rows = mutableListOf<PreviewRow>()
        var date = LocalDate.of(2026, 1, 1)
        while (date.year <= 2027) {
            val day = engine.dayInfo(date)
            val holiday = repo.holidayOn(date)
            val eve = ReminderMessageBuilder.build(ReminderTiming.EVE, day, holiday, wanPhraOn = true, holidayOn = true)
            val morning = ReminderMessageBuilder.build(ReminderTiming.MORNING, day, holiday, wanPhraOn = true, holidayOn = true)
            if (eve != null && morning != null) {
                rows += PreviewRow(date, fullThaiDate(date), eve, morning)
            }
            date = date.plusDays(1)
        }
        Log.i(ReminderSoundPlayer.TAG, "preview rows=${rows.size}")
        return rows
    }

    /** วันที่เต็มแบบบรรทัดรองของ reminder-card ("วันพุธที่ ๑๖ ธันวาคม" ไม่มีปี) */
    private fun fullThaiDate(date: LocalDate): String =
        "วัน${ThaiText.thaiWeekdayFull(date.dayOfWeek)}ที่ ${ThaiText.toThaiDigits(date.dayOfMonth)} " +
            ThaiText.thaiMonthFull(date.month)

    private data class PreviewRow(
        val date: LocalDate,
        val fullDate: String,
        val eveMessage: String,
        val morningMessage: String,
    )
}
