package com.thaicalendar.desk.update

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * เช็กรุ่นใหม่จากหน้าดาวน์โหลด (GitHub Pages) วันละครั้งตอนเปิดแอป — แอปไม่ได้อยู่บน Play Store จึงไม่อัปเดตเอง
 * ถ้ามีรุ่นใหม่กว่า [latest] จะมีค่า (แสดงแถบ "มีรุ่นใหม่" ในเมนู ☰)
 */
object UpdateChecker {
    const val PAGE_URL = "https://qctpc00-dotcom.github.io/our-calendar/"
    private const val VERSION_URL = PAGE_URL + "version.json"
    private const val PREFS = "update_checker"

    val latest = mutableStateOf<String?>(null)

    fun checkInBackground(context: Context) {
        val app = context.applicationContext
        val current = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: return
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // ใช้ผลที่เคยเช็กไว้ก่อน (ถ้ายังใหม่กว่าเครื่อง)
        prefs.getString("latest", null)?.takeIf { isNewer(it, current) }?.let { latest.value = it }
        val last = prefs.getLong("checkedAt", 0L)
        if (System.currentTimeMillis() - last < 6 * 60 * 60 * 1000L) return
        thread(name = "update-check", isDaemon = true) {
            runCatching {
                val conn = (URL(VERSION_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    useCaches = false
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val remote = JSONObject(text).optString("version", "")
                prefs.edit().putLong("checkedAt", System.currentTimeMillis()).putString("latest", remote).apply()
                latest.value = remote.takeIf { it.isNotBlank() && isNewer(it, current) }
            }
        }
    }

    /** เทียบเลขรุ่นแบบ 1.8.1 */
    fun isNewer(remote: String, current: String): Boolean {
        val r = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val c = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, c.size)) {
            val a = r.getOrElse(i) { 0 }
            val b = c.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
}
