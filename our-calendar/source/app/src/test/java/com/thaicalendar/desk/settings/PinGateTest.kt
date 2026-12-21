package com.thaicalendar.desk.settings

import com.thaicalendar.desk.kiosk.FakeKioskController
import com.thaicalendar.desk.kiosk.KioskStatus
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.holidays.HolidayRefreshResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 1.9-UNIT-001: ทดสอบ PinGate state machine ครบทุกแถวใน I/O & Edge-Case Matrix ด้วย FakeAppClock
 */
class PinGateTest {

    private val fastHasher = object : PinHasher {
        override fun hash(secret: String): String = "stub:$secret"
        override fun verify(secret: String, encodedHash: String): Boolean = encodedHash == "stub:$secret"
        private var counter = 0
        override fun generateRecoveryCode(): String {
            counter++
            return (12345670 + counter).toString()
        }
    }

    @Test
    fun correctPin_succeedsAndClearsFailedAttempts() {
        val clock = FakeAppClock(LocalDate.of(2026, 12, 6))
        val store = InMemoryAppSettingsStore()
        val gate = PinGate(store, clock, fastHasher)
        gate.setPinAndGenerateRecovery("2569")

        assertEquals(PinVerifyResult.WrongCode(1, 4), gate.verifyPin("0000"))
        assertEquals(PinVerifyResult.WrongCode(2, 3), gate.verifyPin("1111"))
        assertEquals(PinVerifyResult.Success, gate.verifyPin("2569"))
        assertEquals(0, store.loadLockoutState().failedAttempts)
        assertEquals(0, gate.remainingLockoutSeconds())
    }

    @Test
    fun fiveWrongPins_locksOutFor60Seconds_andSurvivesRestart() {
        val clock = FakeAppClock(LocalDate.of(2026, 12, 6))
        val store = InMemoryAppSettingsStore()
        val gate = PinGate(store, clock, fastHasher)
        gate.setPinAndGenerateRecovery("1234")

        for (attempt in 1..4) {
            val res = gate.verifyPin("9999")
            assertEquals(PinVerifyResult.WrongCode(attempt, 5 - attempt), res)
        }
        // ครั้งที่ 5 → พัก 60 วินาที
        assertEquals(PinVerifyResult.LockedOut(60), gate.verifyPin("9999"))

        // จำลอง kill แอปแล้วเปิดใหม่หลังผ่านไป 25 วินาที (สร้าง PinGate ใหม่บน store เดิม)
        clock.advanceBy(25_000L)
        val restartedGate = PinGate(store, clock, fastHasher)
        assertEquals(35, restartedGate.remainingLockoutSeconds())
        // ใส่ PIN ถูกระหว่างพักก็ยังไม่ผ่าน
        assertEquals(PinVerifyResult.LockedOut(35), restartedGate.verifyPin("1234"))

        // ครบ 60 วินาที → ปลดพักและใส่ถูกได้
        clock.advanceBy(35_000L)
        assertEquals(0, restartedGate.remainingLockoutSeconds())
        assertEquals(PinVerifyResult.Success, restartedGate.verifyPin("1234"))
    }

    @Test
    fun clockRolledBackDuringLockout_resetsTo60SecondsFromNow() {
        val start = LocalDateTime.of(2026, 12, 6, 10, 0, 0)
        val clock = FakeAppClock(initialDateTime = start)
        val store = InMemoryAppSettingsStore()
        val gate = PinGate(store, clock, fastHasher)
        gate.setPinAndGenerateRecovery("1234")

        repeat(5) { gate.verifyPin("0000") }
        assertEquals(60, gate.remainingLockoutSeconds())

        // นาฬิกาเครื่องถอยหลังไป 1 ชั่วโมงระหว่างพัก
        clock.setWallDateTime(start.minusHours(1))
        assertEquals(60, gate.remainingLockoutSeconds())
        assertEquals(PinVerifyResult.LockedOut(60), gate.verifyPin("1234"))

        // ผ่านไป 60 วินาทีจากเวลาใหม่ → ปลดพัก (ไม่ค้างตลอดไป)
        clock.advanceBy(60_000L)
        assertEquals(0, gate.remainingLockoutSeconds())
        assertEquals(PinVerifyResult.Success, gate.verifyPin("1234"))
    }

    @Test
    fun recoveryCode_validResetsPinAndGeneratesNewRecovery_wrongCountsTowardSameLockout() {
        val clock = FakeAppClock(LocalDate.of(2026, 12, 6))
        val store = InMemoryAppSettingsStore()
        val gate = PinGate(store, clock, fastHasher)
        val firstRecovery = gate.setPinAndGenerateRecovery("1234")

        // ผิด PIN 3 ครั้ง + ผิดรหัสกู้ 2 ครั้ง = ครบ 5 ครั้ง → พัก 60 วินาทีเดียวกัน
        repeat(3) { gate.verifyPin("0000") }
        assertEquals(PinVerifyResult.WrongCode(4, 1), gate.verifyRecoveryCode("00000000"))
        assertEquals(PinVerifyResult.LockedOut(60), gate.verifyRecoveryCode("00000000"))

        // พักครบ 60 วิ → ใส่รหัสกู้ถูก (รองรับช่องว่างตรงกลาง)
        clock.advanceBy(60_000L)
        val formatted = Pbkdf2PinHasher.formatRecoveryCode(firstRecovery)
        assertEquals(PinVerifyResult.Success, gate.verifyRecoveryCode(formatted))

        // ตั้ง PIN ใหม่ → ได้รหัสกู้ใหม่, รหัสกู้เก่าและ PIN เก่าใช้ไม่ได้
        val secondRecovery = gate.setPinAndGenerateRecovery("5678")
        assertTrue(firstRecovery != secondRecovery)
        assertEquals(PinVerifyResult.WrongCode(1, 4), gate.verifyPin("1234"))
        assertEquals(PinVerifyResult.WrongCode(2, 3), gate.verifyRecoveryCode(firstRecovery))
        assertEquals(PinVerifyResult.Success, gate.verifyPin("5678"))
        assertEquals(PinVerifyResult.Success, gate.verifyRecoveryCode(secondRecovery))
    }

    @Test
    fun kioskStatusAndHolidayMessages_matchSpec() {
        val controller = FakeKioskController(defaultLauncher = false)
        assertEquals(KioskStatus.NOT_SET, controller.currentStatus())

        controller.defaultLauncher = true
        assertEquals(KioskStatus.DEFAULT_LAUNCHER, controller.currentStatus())

        assertEquals(
            "ยังดึงข้อมูลไม่ได้ ลองใหม่เมื่อต่ออินเทอร์เน็ต",
            formatHolidayRefreshResult(HolidayRefreshResult.Offline("no network")),
        )
        assertEquals(
            "อัปเดตข้อมูลวันหยุดแล้ว",
            formatHolidayRefreshResult(HolidayRefreshResult.Updated(dataVersion = 2, appliedAsActive = true)),
        )
        assertEquals(
            "ข้อมูลวันหยุดเป็นปัจจุบันแล้ว",
            formatHolidayRefreshResult(HolidayRefreshResult.Updated(dataVersion = 1, appliedAsActive = false)),
        )
        assertEquals(
            "ข้อมูลวันหยุดเป็นปัจจุบันแล้ว",
            formatHolidayRefreshResult(HolidayRefreshResult.NotModified),
        )
    }

    @Test
    fun needsFirstRun_trueWhenNoPinOrIncomplete() {
        val empty = InMemoryAppSettingsStore()
        assertTrue(empty.needsFirstRun())

        empty.setFirstRunCompleted(true)
        assertTrue("Still needs first run if PIN hash missing", empty.needsFirstRun())

        empty.savePinHash("stub:1234")
        assertFalse(empty.needsFirstRun())
    }
}
