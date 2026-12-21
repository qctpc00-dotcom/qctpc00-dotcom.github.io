package com.thaicalendar.desk.settings

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * แฮชและตรวจ PIN 4 หลัก และรหัสกู้ 8 หลักด้วย PBKDF2WithHmacSHA256
 * - salt สุ่ม 16 ไบต์ต่อค่า, 10,000 รอบ, คีย์ 256 บิต
 * - เปรียบเทียบแบบ constant-time และไม่ log ค่า PIN/รหัสกู้
 */
interface PinHasher {
    fun hash(secret: String): String
    fun verify(secret: String, encodedHash: String): Boolean
    fun generateRecoveryCode(): String
}

class Pbkdf2PinHasher(
    private val random: SecureRandom = SecureRandom(),
) : PinHasher {

    override fun hash(secret: String): String {
        val salt = ByteArray(SALT_BYTES)
        random.nextBytes(salt)
        val derived = derive(secret.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val encoder = Base64.getEncoder()
        return "$ALGORITHM_PREFIX:$ITERATIONS:${encoder.encodeToString(salt)}:${encoder.encodeToString(derived)}"
    }

    override fun verify(secret: String, encodedHash: String): Boolean {
        val parts = encodedHash.split(':')
        if (parts.size != 4) return false
        if (parts[0] != ALGORITHM_PREFIX) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations <= 0) return false
        val decoder = Base64.getDecoder()
        val salt = try {
            decoder.decode(parts[2])
        } catch (_: IllegalArgumentException) {
            return false
        }
        val expected = try {
            decoder.decode(parts[3])
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (salt.isEmpty() || expected.isEmpty()) return false
        val actual = derive(secret.toCharArray(), salt, iterations, expected.size * 8)
        return MessageDigest.isEqual(expected, actual)
    }

    override fun generateRecoveryCode(): String {
        val sb = StringBuilder(RECOVERY_CODE_LENGTH)
        repeat(RECOVERY_CODE_LENGTH) {
            sb.append(random.nextInt(10))
        }
        return sb.toString()
    }

    private fun derive(chars: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(chars, salt, iterations, keyBits)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    companion object {
        const val ALGORITHM_PREFIX = "pbkdf2_sha256"
        const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        const val SALT_BYTES = 16
        const val ITERATIONS = 10_000
        const val KEY_LENGTH_BITS = 256
        const val PIN_LENGTH = 4
        const val RECOVERY_CODE_LENGTH = 8

        fun isValidPin(pin: String): Boolean =
            pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }

        fun normalizeRecoveryCode(raw: String): String =
            raw.filter { it in '0'..'9' }

        fun isValidRecoveryCode(raw: String): Boolean =
            normalizeRecoveryCode(raw).length == RECOVERY_CODE_LENGTH

        /** แสดงรหัสกู้ 8 หลักเป็น `1234 5678` */
        fun formatRecoveryCode(code: String): String {
            val digits = normalizeRecoveryCode(code)
            return if (digits.length == RECOVERY_CODE_LENGTH) {
                "${digits.substring(0, 4)} ${digits.substring(4, 8)}"
            } else {
                digits
            }
        }
    }
}
