package com.thaicalendar.desk.time

import android.os.SystemClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * แหล่งเวลาแบบฉีดได้ (B-01) สำหรับทั้งเวลาตามปฏิทิน (wall clock) และเวลาแบบเดินหน้าต่อเนื่อง (monotonic)
 * เพื่อให้เทสต์ timer (30 วิ / 2 นาที / 10 นาที / เที่ยงคืน / PIN lockout) ทำงานแบบ deterministic
 * โดยไม่ต้องใช้ Thread.sleep หรือพึ่งนาฬิกาจริงของเครื่อง
 */
interface AppClock {
    /** วันที่ปัจจุบันตามเขตเวลาของเครื่อง */
    fun today(): LocalDate

    /** เวลาปัจจุบันในรูป epoch milliseconds (UTC) */
    fun epochMillis(): Long

    /** เวลาปัจจุบันในรูป [Instant] (UTC) */
    fun instant(): Instant = Instant.ofEpochMilli(epochMillis())

    /** เวลาแบบ monotonic (มิลลิวินาที) ที่ไม่ย้อนหลังแม้ผู้ใช้ปรับนาฬิกาเครื่อง */
    fun elapsedRealtimeMillis(): Long

    /** เขตเวลาสำหรับแปลงเวลาท้องถิ่น (เทสต์ฉีดค่าคงที่ได้) */
    fun zoneId(): ZoneId = ZoneId.systemDefault()

    /** มิลลิวินาทีจนถึงเที่ยงคืนถัดไปตามเขตเวลาปัจจุบัน (อย่างน้อย 1 ms) */
    fun millisUntilNextMidnight(): Long
}

/**
 * ตัวใช้งานจริงบน Android อ่านจากนาฬิกาของระบบและ [SystemClock.elapsedRealtime]
 */
class SystemAppClock(
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
) : AppClock {
    override fun today(): LocalDate = LocalDate.now(zoneIdProvider())

    override fun epochMillis(): Long = System.currentTimeMillis()

    override fun elapsedRealtimeMillis(): Long = SystemClock.elapsedRealtime()

    override fun zoneId(): ZoneId = zoneIdProvider()

    override fun millisUntilNextMidnight(): Long {
        val zone = zoneIdProvider()
        val now = ZonedDateTime.ofInstant(instant(), zone)
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay(zone)
        return (nextMidnight.toInstant().toEpochMilli() - now.toInstant().toEpochMilli())
            .coerceAtLeast(1L)
    }
}
