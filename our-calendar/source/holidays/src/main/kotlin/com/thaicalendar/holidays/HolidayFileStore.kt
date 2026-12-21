package com.thaicalendar.holidays

import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.util.UUID

internal sealed interface CachedRemoteReadResult {
    data object Missing : CachedRemoteReadResult
    data class Loaded(val catalog: HolidayCatalog) : CachedRemoteReadResult
    data class Corrupt(val error: String) : CachedRemoteReadResult
}

internal data class UserOverridesReadResult(
    val overrides: Map<LocalDate, UserHolidayOverride>,
    val recoveredFromCorrupt: Boolean,
    val backupPath: Path? = null,
    val error: String? = null,
)

/**
 * จัดเก็บไฟล์แคชวันหยุด เมตาการซิงก์ และรายการแก้ไขของผู้ใช้แบบ atomic:
 * เขียนไฟล์ชั่วคราวในโฟลเดอร์เดียวกัน -> `fd.sync()` -> ย้ายทับปลายทางแบบ atomic
 *
 * ใช้ `Files.readAllBytes` + `CharsetDecoder` แทน `Files.readString` เพื่อรองรับ Android API 28+
 * - ไฟล์แคชเสีย: รายงานสถานะเพื่อถอยกลับชุดฝังในแอปโดยไม่ crash
 * - ไฟล์แก้ของผู้ใช้เสีย (JSON/UTF-8 เสีย): เปลี่ยนชื่อเก็บเป็น `user-overrides.json.corrupt-<timestamp>`
 *   (ไม่ลบทิ้ง) แล้วเริ่มว่างพร้อมสถานะเตือน; ส่วน IOException ทั่วไปจะส่งต่อไม่ถือว่าไฟล์เสีย
 */
internal class HolidayFileStore(
    val storageDir: Path,
) {
    val cachedRemotePath: Path = storageDir.resolve(CACHED_REMOTE_FILENAME)
    val syncMetadataPath: Path = storageDir.resolve(SYNC_METADATA_FILENAME)
    val userOverridesPath: Path = storageDir.resolve(USER_OVERRIDES_FILENAME)

    fun readCachedRemote(): CachedRemoteReadResult {
        if (!Files.exists(cachedRemotePath)) {
            return CachedRemoteReadResult.Missing
        }
        return try {
            val raw = readUtf8Strict(cachedRemotePath)
            CachedRemoteReadResult.Loaded(HolidayJsonCodec.decodeCatalog(raw))
        } catch (e: HolidayJsonException) {
            CachedRemoteReadResult.Corrupt(e.message ?: "Invalid cached holiday JSON")
        } catch (e: CharacterCodingException) {
            CachedRemoteReadResult.Corrupt(e.message ?: "Invalid UTF-8 in cached holiday JSON")
        } catch (e: IOException) {
            CachedRemoteReadResult.Corrupt(e.message ?: "Failed to read cached holiday JSON")
        }
    }

    /** ตรวจความถูกต้องของ JSON ทั้งหมดก่อนเขียนลงไฟล์แคชแบบ atomic */
    fun writeCachedRemote(rawJson: String): HolidayCatalog {
        val validated = HolidayJsonCodec.decodeCatalog(rawJson)
        writeAtomically(cachedRemotePath, rawJson)
        return validated
    }

    fun readSyncMetadata(): HolidaySyncMetadata {
        if (!Files.exists(syncMetadataPath)) {
            return HolidaySyncMetadata()
        }
        return try {
            val raw = readUtf8Strict(syncMetadataPath)
            HolidayJsonCodec.decodeSyncMetadata(raw)
        } catch (_: HolidayJsonException) {
            HolidaySyncMetadata()
        } catch (_: CharacterCodingException) {
            HolidaySyncMetadata()
        } catch (_: IOException) {
            HolidaySyncMetadata()
        }
    }

    fun writeSyncMetadata(metadata: HolidaySyncMetadata) {
        val encoded = HolidayJsonCodec.encodeSyncMetadata(metadata)
        writeAtomically(syncMetadataPath, encoded)
    }

    fun readUserOverrides(corruptTimestampEpochMs: Long): UserOverridesReadResult {
        if (!Files.exists(userOverridesPath)) {
            return UserOverridesReadResult(
                overrides = emptyMap(),
                recoveredFromCorrupt = false,
            )
        }
        return try {
            val raw = readUtf8Strict(userOverridesPath)
            val parsed = HolidayJsonCodec.decodeUserOverrides(raw)
            UserOverridesReadResult(
                overrides = parsed,
                recoveredFromCorrupt = false,
            )
        } catch (e: HolidayJsonException) {
            quarantineCorruptOverrides(corruptTimestampEpochMs, e.message ?: "Invalid user overrides JSON")
        } catch (e: CharacterCodingException) {
            quarantineCorruptOverrides(corruptTimestampEpochMs, e.message ?: "Invalid UTF-8 in user overrides JSON")
        }
    }

    fun writeUserOverrides(overrides: Map<LocalDate, UserHolidayOverride>) {
        val encoded = HolidayJsonCodec.encodeUserOverrides(overrides)
        writeAtomically(userOverridesPath, encoded)
    }

    private fun readUtf8Strict(path: Path): String {
        val bytes = Files.readAllBytes(path)
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }

    private fun quarantineCorruptOverrides(timestampEpochMs: Long, errorMessage: String): UserOverridesReadResult {
        val backupPath = nextCorruptBackupPath(timestampEpochMs)
        try {
            moveAtomically(userOverridesPath, backupPath)
        } catch (_: IOException) {
            // Fall back to copy + delete; if backup still fails, propagate IOException so callers never overwrite the file
            Files.copy(userOverridesPath, backupPath, StandardCopyOption.REPLACE_EXISTING)
            Files.deleteIfExists(userOverridesPath)
        }
        return UserOverridesReadResult(
            overrides = emptyMap(),
            recoveredFromCorrupt = true,
            backupPath = backupPath,
            error = errorMessage,
        )
    }

    private fun nextCorruptBackupPath(timestampEpochMs: Long): Path {
        val baseName = "$USER_OVERRIDES_FILENAME.corrupt-$timestampEpochMs"
        var candidate = storageDir.resolve(baseName)
        var suffix = 1
        while (Files.exists(candidate)) {
            candidate = storageDir.resolve("$baseName-$suffix")
            suffix++
        }
        return candidate
    }

    private fun writeAtomically(target: Path, content: String) {
        Files.createDirectories(storageDir)
        val tempFile = storageDir.resolve("${target.fileName}.tmp.${UUID.randomUUID()}")
        try {
            FileOutputStream(tempFile.toFile()).use { fos ->
                fos.write(content.toByteArray(StandardCharsets.UTF_8))
                fos.flush()
                fos.fd.sync()
            }
            moveAtomically(tempFile, target)
        } catch (e: Throwable) {
            runCatching { Files.deleteIfExists(tempFile) }
            throw e
        }
    }

    private fun moveAtomically(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val CACHED_REMOTE_FILENAME: String = "cached-remote.json"
        const val SYNC_METADATA_FILENAME: String = "sync-metadata.json"
        const val USER_OVERRIDES_FILENAME: String = "user-overrides.json"
    }
}
