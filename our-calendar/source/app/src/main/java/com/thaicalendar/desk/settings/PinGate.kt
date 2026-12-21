package com.thaicalendar.desk.settings

import com.thaicalendar.desk.time.AppClock

/**
 * ผลตรวจ PIN หรือรหัสกู้
 */
sealed interface PinVerifyResult {
    data object Success : PinVerifyResult

    data class WrongCode(
        val failedAttempts: Int,
        val remainingAttempts: Int,
    ) : PinVerifyResult

    data class LockedOut(
        val remainingSeconds: Int,
    ) : PinVerifyResult
}

/**
 * State machine ตรวจ PIN 4 หลัก และรหัสกู้ 8 หลัก (pure Kotlin ทดสอบได้ด้วย FakeAppClock — 1.9-UNIT-001)
 *
 * - ผิด 1–4 ครั้ง: คืน [PinVerifyResult.WrongCode]
 * - ผิดครั้งที่ 5: พัก 60 วินาที (เก็บลง [AppSettingsStore] รอด process kill/รีสตาร์ท)
 * - นาฬิกาเครื่องถอยหลังระหว่างพัก (`now < lockStart`): รีเซ็ตพักใหม่ 60 วินาทีนับจาก now (ไม่ปลดทันที ไม่ค้างตลอด)
 * - การใส่รหัสกู้ผิดนับรวมกับ lockout เดียวกัน
 * - ไม่มีการล้างข้อมูลไม่ว่ากรณีใด
 */
class PinGate(
    private val store: AppSettingsStore,
    private val clock: AppClock,
    private val hasher: PinHasher = Pbkdf2PinHasher(),
) {
    /**
     * คืนจำนวนวินาทีที่ยังต้องพักอยู่ (0 = ไม่ได้พัก)
     * หากหมดเวลาพักแล้วจะล้างสถานะพักและจำนวนครั้งผิดลง store
     * หากนาฬิกาถอยหลังระหว่างพัก จะเริ่มพักใหม่ 60 วินาทีนับจากเวลาปัจจุบัน
     */
    fun remainingLockoutSeconds(): Int {
        val state = store.loadLockoutState()
        val start = state.lockoutStartEpochMs
        val until = state.lockoutUntilEpochMs
        if (start == null || until == null) return 0

        val now = clock.epochMillis()
        if (now < start) {
            val resetState = PinLockoutState(
                failedAttempts = MAX_FAILED_ATTEMPTS,
                lockoutStartEpochMs = now,
                lockoutUntilEpochMs = now + LOCKOUT_DURATION_MS,
            )
            store.saveLockoutState(resetState)
            return LOCKOUT_DURATION_SECONDS
        }
        if (now >= until) {
            store.saveLockoutState(PinLockoutState.NONE)
            return 0
        }
        val remainingMs = until - now
        return ((remainingMs + 999L) / 1000L).toInt().coerceIn(1, LOCKOUT_DURATION_SECONDS)
    }

    fun verifyPin(pin: String): PinVerifyResult {
        val remaining = remainingLockoutSeconds()
        if (remaining > 0) return PinVerifyResult.LockedOut(remaining)

        val storedHash = store.loadPinHash()
        val matched = storedHash != null && Pbkdf2PinHasher.isValidPin(pin) && hasher.verify(pin, storedHash)
        return handleMatchResult(matched)
    }

    fun verifyRecoveryCode(rawCode: String): PinVerifyResult {
        val remaining = remainingLockoutSeconds()
        if (remaining > 0) return PinVerifyResult.LockedOut(remaining)

        val normalized = Pbkdf2PinHasher.normalizeRecoveryCode(rawCode)
        val storedHash = store.loadRecoveryHash()
        val matched = storedHash != null &&
            Pbkdf2PinHasher.isValidRecoveryCode(normalized) &&
            hasher.verify(normalized, storedHash)
        return handleMatchResult(matched)
    }

    /**
     * ตั้ง PIN ใหม่พร้อมสร้างรหัสกู้ 8 หลักใหม่ เก็บเป็น hash ทั้งคู่ ล้าง lockout แล้วคืนรหัสกู้ 8 หลัก (แสดงครั้งเดียว)
     */
    fun setPinAndGenerateRecovery(newPin: String): String {
        require(Pbkdf2PinHasher.isValidPin(newPin)) { "PIN must be exactly 4 digits" }
        val recoveryCode = hasher.generateRecoveryCode()
        store.saveCredentialsAndClearLockout(
            pinHash = hasher.hash(newPin),
            recoveryHash = hasher.hash(recoveryCode),
        )
        return recoveryCode
    }

    private fun handleMatchResult(matched: Boolean): PinVerifyResult {
        if (matched) {
            store.saveLockoutState(PinLockoutState.NONE)
            return PinVerifyResult.Success
        }
        val current = store.loadLockoutState()
        val newFailed = current.failedAttempts + 1
        return if (newFailed >= MAX_FAILED_ATTEMPTS) {
            val now = clock.epochMillis()
            store.saveLockoutState(
                PinLockoutState(
                    failedAttempts = MAX_FAILED_ATTEMPTS,
                    lockoutStartEpochMs = now,
                    lockoutUntilEpochMs = now + LOCKOUT_DURATION_MS,
                ),
            )
            PinVerifyResult.LockedOut(LOCKOUT_DURATION_SECONDS)
        } else {
            store.saveLockoutState(
                PinLockoutState(
                    failedAttempts = newFailed,
                    lockoutStartEpochMs = null,
                    lockoutUntilEpochMs = null,
                ),
            )
            PinVerifyResult.WrongCode(
                failedAttempts = newFailed,
                remainingAttempts = MAX_FAILED_ATTEMPTS - newFailed,
            )
        }
    }

    companion object {
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_SECONDS = 60
        const val LOCKOUT_DURATION_MS = LOCKOUT_DURATION_SECONDS * 1_000L
    }
}
