package com.thaicalendar.desk.month

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thaicalendar.desk.ui.theme.CalendarFonts
import com.thaicalendar.desk.ui.theme.LocalCalendarColors
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * โน้ตตัวพิมพ์ประจำวัน (แทนการเขียนลายมือ) — เก็บเป็น JSON ไฟล์เดียวในเครื่อง `files/text-notes.json`
 * อ่านจาก UI ได้ตรงๆ (state map ของ Compose จึงอัปเดตหน้าจอเองเมื่อแก้)
 */
object TextNotes {
    private val notes = mutableStateMapOf<String, String>()
    private var file: File? = null

    @Synchronized
    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "text-notes.json")
        file = f
        runCatching {
            if (f.exists()) {
                val json = JSONObject(f.readText())
                json.keys().forEach { key -> notes[key] = json.getString(key) }
            }
        }
    }

    /** ข้อมูลโน้ตทั้งหมดเป็น JSON (สำหรับสำรอง) */
    fun exportJson(context: Context): String {
        init(context)
        val json = JSONObject()
        json.put("app", "ourcalendar-notes")
        json.put("version", 1)
        val obj = JSONObject()
        notes.toSortedMap().forEach { (k, v) -> obj.put(k, v) }
        json.put("notes", obj)
        return json.toString(2)
    }

    /** กู้คืนจาก JSON — รวมกับโน้ตที่มีอยู่ (วันที่ซ้ำ ใช้ของในไฟล์) คืนจำนวนวันที่กู้ได้ หรือ -1 ถ้าไฟล์ไม่ถูกต้อง */
    fun importJson(context: Context, text: String): Int {
        init(context)
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return -1
        val obj = root.optJSONObject("notes") ?: root
        var count = 0
        obj.keys().forEach { key ->
            val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@forEach
            val value = obj.optString(key, "")
            if (value.isNotBlank()) {
                set(context, date, value)
                count++
            }
        }
        return count
    }

    /** ค้นหาโน้ตที่มีคำนี้ (ไม่สนตัวพิมพ์เล็กใหญ่) เรียงวันล่าสุดก่อน */
    fun search(query: String): List<Pair<LocalDate, String>> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return notes.mapNotNull { (k, v) ->
            val d = runCatching { LocalDate.parse(k) }.getOrNull() ?: return@mapNotNull null
            if (v.contains(q, ignoreCase = true)) d to v else null
        }.sortedByDescending { it.first }
    }

    fun get(date: LocalDate): String? = notes[date.toString()]?.takeIf { it.isNotBlank() }

    @Synchronized
    fun set(context: Context, date: LocalDate, text: String) {
        init(context)
        val key = date.toString()
        if (text.isBlank()) notes.remove(key) else notes[key] = text
        val f = file ?: return
        runCatching {
            val json = JSONObject()
            notes.forEach { (k, v) -> json.put(k, v) }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(json.toString())
            tmp.renameTo(f)
        }
    }
}

/**
 * ช่องโน้ตของวัน: พิมพ์ด้วยแป้นพิมพ์ หรือกด "พูด" ให้แปลงเสียงเป็นข้อความ (ภาษาไทย) ต่อท้าย — บันทึกอัตโนมัติ
 */
@Composable
internal fun DayTextNoteEditor(date: LocalDate, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalCalendarColors.current
    // หน้าปฏิทินถูกย่อทั้งหน้าบนมือถือ — ขยายตัวหนังสือในช่องโน้ตกลับให้ได้ขนาดจริงอ่านง่าย
    val k = (context.resources.displayMetrics.density / androidx.compose.ui.platform.LocalDensity.current.density)
        .coerceIn(1f, 1.8f)
    var text by remember(date) { mutableStateOf(TextNotes.get(date) ?: "") }
    var hint by remember(date) { mutableStateOf<String?>(null) }
    var remindMinute by remember(date) { mutableStateOf(NoteReminders.minuteOf(context, date)) }

    fun pickReminderTime() {
        val now = java.time.LocalTime.now()
        val initial = remindMinute ?: ((now.hour + 1).coerceAtMost(23) * 60)
        android.app.TimePickerDialog(
            context,
            { _, h, m ->
                val minute = h * 60 + m
                val at = date.atStartOfDay().plusMinutes(minute.toLong())
                if (at.isBefore(java.time.LocalDateTime.now())) {
                    hint = "เวลานี้ผ่านไปแล้ว เลือกเวลาใหม่"
                } else {
                    NoteReminders.set(context, date, minute)
                    remindMinute = minute
                    hint = if (text.isBlank()) "ตั้งเตือนแล้ว — พิมพ์โน้ตด้วย การแจ้งเตือนจะแสดงข้อความโน้ต" else null
                }
            },
            initial / 60,
            initial % 60,
            true,
        ).show()
    }

    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pickReminderTime() else hint = "ต้องอนุญาตการแจ้งเตือนก่อน จึงจะเตือนจากโน้ตได้"
    }

    fun update(newText: String) {
        text = newText
        TextNotes.set(context, date, newText)
    }

    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                update(if (text.isBlank()) spoken else text.trimEnd() + "\n" + spoken)
                hint = null
            }
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.paper)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "โน้ตของวันนี้",
            fontFamily = CalendarFonts.Sarabun,
            fontWeight = FontWeight.Bold,
            fontSize = (22 * k).sp,
            color = colors.navy,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF4F8F7))
                .border(1.dp, colors.stripLine, RoundedCornerShape(12.dp))
                .padding(12.dp),
        ) {
            if (text.isEmpty()) {
                Text(
                    text = "แตะเพื่อพิมพ์ หรือกด \"พูด\" ด้านล่าง",
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = (24 * k).sp,
                    color = Color(0xFF8AA5A1),
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { update(it) },
                textStyle = TextStyle(
                    fontFamily = CalendarFonts.Sarabun,
                    fontSize = (26 * k).sp,
                    lineHeight = (36 * k).sp,
                    color = colors.printInk,
                ),
                cursorBrush = SolidColor(colors.navy),
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "โน้ตของวันที่ ${date.dayOfMonth}" },
            )
        }
        // เตือนจากโน้ต
        val isPastDay = date.isBefore(java.time.LocalDate.now())
        if (!isPastDay) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFFFF3CF))
                        .clickable {
                            if (android.os.Build.VERSION.SDK_INT >= 33 && !NoteReminders.canNotify(context)) {
                                notifyPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                pickReminderTime()
                            }
                        }
                        .semantics {
                            contentDescription = remindMinute?.let { "เตือนเวลา " + NoteReminders.formatTime(it) + " แตะเพื่อเปลี่ยน" } ?: "ตั้งเวลาเตือนจากโน้ต"
                            role = Role.Button
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = remindMinute?.let { "⏰ เตือน " + NoteReminders.formatTime(it) } ?: "⏰ ตั้งเวลาเตือน",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = (20 * k).sp,
                        color = Color(0xFF7A5600),
                    )
                }
                if (remindMinute != null) {
                    Text(
                        text = "ยกเลิก",
                        fontFamily = CalendarFonts.Sarabun,
                        fontWeight = FontWeight.Bold,
                        fontSize = (18 * k).sp,
                        color = colors.red,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                NoteReminders.clear(context, date)
                                remindMinute = null
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height((64 * k).dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(colors.navy)
                    .clickable {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "th-TH")
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "พูดโน้ตของวันนี้")
                        try {
                            speechLauncher.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            hint = "เครื่องนี้ไม่มีระบบแปลงเสียงเป็นข้อความ: ใช้ปุ่มไมค์บนแป้นพิมพ์แทนได้"
                        }
                    }
                    .semantics {
                        contentDescription = "พูดเพื่อพิมพ์โน้ต"
                        role = Role.Button
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("🎤  พูด", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = (24 * k).sp, color = colors.paper)
            }
            if (text.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .height((64 * k).dp)
                        .clip(RoundedCornerShape(32.dp))
                        .border(2.dp, colors.red, RoundedCornerShape(32.dp))
                        .clickable { update("") }
                        .semantics {
                            contentDescription = "ล้างโน้ต"
                            role = Role.Button
                        }
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("ล้าง", fontFamily = CalendarFonts.Sarabun, fontWeight = FontWeight.Bold, fontSize = (22 * k).sp, color = colors.red)
                }
            }
        }
        hint?.let {
            Text(it, fontFamily = CalendarFonts.Sarabun, fontSize = (18 * k).sp, color = colors.red)
        }
    }
}
