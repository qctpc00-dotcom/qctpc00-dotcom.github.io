package com.thaicalendar.desk.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.thaicalendar.calendar.ThaiText
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.StickerVisibility
import com.thaicalendar.inkstore.InkBatch
import com.thaicalendar.inkstore.WriteResult
import com.thaicalendar.inkstore.backup.BackupCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface ExportResult {
    data class Success(
        val visibleStrokeCount: Int,
        val fileName: String,
        val stickerCount: Int = 0,
    ) : ExportResult
    data object Failure : ExportResult
}

sealed interface ImportPreviewResult {
    data class Ready(
        val batch: InkBatch,
        /** จำนวนเส้นที่ยังแสดงอยู่ตามเหตุการณ์ในไฟล์ ([BackupService.countVisibleStrokes]) */
        val strokeCount: Int,
        val dateRangeThai: String,
        val fileName: String,
        /** จำนวนสติ๊กเกอร์ที่ยังมีผลแสดงตามเหตุการณ์ในไฟล์ ([BackupService.countActiveStickers]) */
        val stickerCount: Int = 0,
    ) : ImportPreviewResult

    data object Empty : ImportPreviewResult
    data object InvalidFile : ImportPreviewResult
}

sealed interface ImportResult {
    /**
     * @property insertedStrokes จำนวนเส้นที่ก่อนนำเข้าไม่แสดง แต่หลังนำเข้าแสดงบนเครื่องนี้
     * (ไม่นับเส้นที่ลบแล้วในไฟล์ และนำเข้าซ้ำได้ 0) — ตรงกับลายมือที่ผู้ใช้เห็นเพิ่ม
     * @property insertedStickers จำนวนสติ๊กเกอร์ที่ก่อนนำเข้าไม่มีผล แต่หลังนำเข้ามีผลแสดงบนเครื่องนี้
     */
    data class Success(
        val insertedStrokes: Int,
        val insertedStickers: Int = 0,
    ) : ImportResult
    data object Failure : ImportResult
}

sealed interface ResetPreviewResult {
    data class Ready(
        val visibleStrokeCount: Int,
        val stickerCount: Int = 0,
    ) : ResetPreviewResult
    data object Empty : ResetPreviewResult
    data object Failure : ResetPreviewResult
}

sealed interface ResetResult {
    data object Success : ResetResult
    data object Failure : ResetResult
}

interface BackupDocumentStorage {
    val cacheDir: File
    fun openOutputStream(uri: Uri): OutputStream?
    fun openInputStream(uri: Uri): InputStream?
    fun deleteDocument(uri: Uri): Boolean
    fun queryDisplayName(uri: Uri): String?
}

class AndroidBackupDocumentStorage(
    private val context: Context,
) : BackupDocumentStorage {
    override val cacheDir: File get() = context.cacheDir

    override fun openOutputStream(uri: Uri): OutputStream? =
        runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: context.contentResolver.openOutputStream(uri)

    override fun openInputStream(uri: Uri): InputStream? =
        context.contentResolver.openInputStream(uri)

    override fun deleteDocument(uri: Uri): Boolean =
        try {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        } catch (_: Throwable) {
            false
        }

    override fun queryDisplayName(uri: Uri): String? =
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        } catch (_: Throwable) {
            null
        }
}

class BackupService(
    private val inkRepository: InkRepository,
    private val storage: BackupDocumentStorage,
    private val clock: AppClock,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val zoneIdProvider: () -> ZoneId = { ZoneId.systemDefault() },
) {
    fun defaultExportFileName(): String {
        val localDateTime = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(clock.epochMillis()),
            zoneIdProvider(),
        )
        return "thaicalendar-backup-${FILE_NAME_FORMATTER.format(localDateTime)}.json"
    }

    suspend fun exportToUri(targetUri: Uri): ExportResult = exportToDocument(
        fallbackName = if (targetUri.scheme == "content") null else targetUri.lastPathSegment,
        openOut = { storage.openOutputStream(targetUri) },
        queryName = { storage.queryDisplayName(targetUri) },
        deleteDoc = { storage.deleteDocument(targetUri) },
    )

    internal suspend fun exportToDocument(
        fallbackName: String?,
        openOut: () -> OutputStream?,
        queryName: () -> String?,
        deleteDoc: () -> Unit,
    ): ExportResult = withContext(ioDispatcher) {
        var tempFile: File? = null
        try {
            val batch = inkRepository.snapshot()
            val visibleCount = countVisibleStrokes(batch)
            val stickerCount = countActiveStickers(batch)
            storage.cacheDir.mkdirs()
            tempFile = File.createTempFile("thaicalendar-backup-", ".json", storage.cacheDir)
            BufferedOutputStream(FileOutputStream(tempFile)).use { out ->
                BackupCodec.write(batch, out, exportedAt = clock.epochMillis())
            }
            val targetOut = openOut()
                ?: throw IOException("Unable to open target document for writing")
            targetOut.use { out ->
                BufferedInputStream(FileInputStream(tempFile)).use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
            val displayName = queryName()
                ?.takeIf { it.isNotBlank() }
                ?: fallbackName
                ?: defaultExportFileName()
            ExportResult.Success(
                visibleStrokeCount = visibleCount,
                fileName = displayName,
                stickerCount = stickerCount,
            )
        } catch (e: Throwable) {
            runCatching { deleteDoc() }
            if (e is CancellationException) throw e
            ExportResult.Failure
        } finally {
            tempFile?.delete()
        }
    }

    suspend fun readPreview(sourceUri: Uri): ImportPreviewResult = readPreviewFromStream(
        fallbackName = if (sourceUri.scheme == "content") null else sourceUri.lastPathSegment,
        openIn = { storage.openInputStream(sourceUri) },
        queryName = { storage.queryDisplayName(sourceUri) },
    )

    internal suspend fun readPreviewFromStream(
        fallbackName: String?,
        openIn: () -> InputStream?,
        queryName: () -> String?,
    ): ImportPreviewResult = withContext(ioDispatcher) {
        try {
            val input = openIn() ?: return@withContext ImportPreviewResult.InvalidFile
            val batch = BufferedInputStream(input).use { stream ->
                BackupCodec.read(stream)
            }
            val totalStrokes = batch.strokes.size + batch.unknownVersionStrokes.size
            if (totalStrokes == 0 && batch.events.isEmpty() && !batch.hasStickerPayload) {
                return@withContext ImportPreviewResult.Empty
            }
            val dateRangeThai = formatThaiMonthRange(batch)
            val fileName = queryName()
                ?.takeIf { it.isNotBlank() }
                ?: fallbackName
                ?: ""
            ImportPreviewResult.Ready(
                batch = batch,
                // นับเฉพาะเส้นที่ยังแสดงอยู่ตามเหตุการณ์ในไฟล์ ให้ตรงกับ "ส่งออกลายมือ N เส้นแล้ว"
                strokeCount = countVisibleStrokes(batch),
                dateRangeThai = dateRangeThai,
                fileName = fileName,
                stickerCount = countActiveStickers(batch),
            )
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            ImportPreviewResult.InvalidFile
        }
    }

    /**
     * นำเข้า [batch] ด้วย `merge()` ธุรกรรมเดียว
     *
     * `ImportResult.Success.insertedStrokes` = จำนวนเส้นที่ **ก่อนนำเข้าไม่แสดง แต่หลังนำเข้าแสดง**
     * บนเครื่องนี้ ในช่วงวันที่ของเส้นในไฟล์ (ไม่ใช่จำนวนแถวที่ insert ซึ่งรวมเส้นที่ลบแล้ว)
     * จึงตรงกับลายมือที่ผู้ใช้เห็นเพิ่มขึ้นจริง นำเข้าซ้ำได้ 0 และไม่ติดลบ
     */
    suspend fun importBatch(batch: InkBatch): ImportResult = withContext(ioDispatcher) {
        val range = strokeDateRange(batch)
        val visibleBefore = range?.let { readVisibleIdsOrNull(it) }
        val checkStickers = batch.hasStickerPayload
        val activeStickersBefore = if (checkStickers) readActiveStickerIdsOrNull() else null
        when (val res = inkRepository.merge(batch)) {
            is WriteResult.Success -> {
                val newlyVisible = when {
                    range == null -> 0
                    else -> {
                        val visibleAfter = readVisibleIdsOrNull(range)
                        if (visibleBefore == null || visibleAfter == null) {
                            // อ่านเส้นไม่ได้ (ไม่น่าเกิด) — merge สำเร็จแล้ว จึงยังรายงานสำเร็จ
                            // ด้วยจำนวนเส้นที่แสดงตามไฟล์ (ไม่ใช้ค่าดิบจาก merge ที่รวมเส้นที่ลบ)
                            countVisibleStrokes(batch)
                        } else {
                            visibleAfter.count { it !in visibleBefore }
                        }
                    }
                }
                val newlyActiveStickers = when {
                    !checkStickers -> 0
                    else -> {
                        val activeStickersAfter = readActiveStickerIdsOrNull()
                        if (activeStickersBefore == null || activeStickersAfter == null) {
                            countActiveStickers(batch)
                        } else {
                            activeStickersAfter.count { it !in activeStickersBefore }
                        }
                    }
                }
                inkRepository.acknowledgeRecovery()
                ImportResult.Success(
                    insertedStrokes = newlyVisible,
                    insertedStickers = newlyActiveStickers,
                )
            }
            WriteResult.StorageFull,
            is WriteResult.Failure,
            -> ImportResult.Failure
        }
    }

    suspend fun prepareResetPreview(): ResetPreviewResult = withContext(ioDispatcher) {
        try {
            val batch = inkRepository.snapshot()
            val totalStrokes = batch.strokes.size + batch.unknownVersionStrokes.size
            if (totalStrokes == 0 && batch.events.isEmpty() && !batch.hasStickerPayload) {
                ResetPreviewResult.Empty
            } else {
                ResetPreviewResult.Ready(
                    visibleStrokeCount = countVisibleStrokes(batch),
                    stickerCount = countActiveStickers(batch),
                )
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            ResetPreviewResult.Failure
        }
    }

    suspend fun resetAllInk(): ResetResult = withContext(ioDispatcher) {
        try {
            when (inkRepository.clearAll()) {
                is WriteResult.Success -> ResetResult.Success
                WriteResult.StorageFull,
                is WriteResult.Failure,
                -> ResetResult.Failure
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            ResetResult.Failure
        }
    }

    private suspend fun readVisibleIdsOrNull(range: Pair<LocalDate, LocalDate>): Set<String>? =
        try {
            inkRepository.strokes(range.first, range.second).first().mapTo(HashSet()) { it.id }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }

    private suspend fun readActiveStickerIdsOrNull(): Set<String>? =
        try {
            inkRepository.activeStickerRuleIds()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }

    companion object {
        private const val BE_YEAR_OFFSET = 543
        private val FILE_NAME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.US)

        fun countVisibleStrokes(batch: InkBatch): Int {
            val restoredEraseIds = HashSet<String>()
            for (event in batch.events) {
                if (event.v == InkFormat.CURRENT_VERSION && event.kind == InkEvent.KIND_RESTORE) {
                    restoredEraseIds.add(event.targetId)
                }
            }
            val erasedStrokeIds = HashSet<String>()
            for (event in batch.events) {
                if (event.v == InkFormat.CURRENT_VERSION &&
                    event.kind == InkEvent.KIND_ERASE &&
                    event.id !in restoredEraseIds
                ) {
                    erasedStrokeIds.add(event.targetId)
                }
            }
            return batch.strokes.count { it.v == InkFormat.CURRENT_VERSION && it.id !in erasedStrokeIds }
        }

        fun countActiveStickers(batch: InkBatch): Int =
            StickerVisibility.activeRules(batch.stickerRules, batch.stickerEvents).size

        /** ช่วงวันที่ต่ำสุด/สูงสุดของ `batch.strokes` (null ถ้าไม่มีเส้น) */
        internal fun strokeDateRange(batch: InkBatch): Pair<LocalDate, LocalDate>? {
            var min: LocalDate? = null
            var max: LocalDate? = null
            for (s in batch.strokes) {
                val d = LocalDate.parse(s.date)
                if (min == null || d < min) min = d
                if (max == null || d > max) max = d
            }
            return if (min != null && max != null) min to max else null
        }

        fun formatThaiMonthRange(batch: InkBatch): String {
            var minYm: YearMonth? = null
            var maxYm: YearMonth? = null
            val allDates = sequence {
                for (s in batch.strokes) yield(s.date)
                for (r in batch.unknownVersionStrokes) yield(r.date)
                for (st in batch.stickerRules) yield(st.anchorDate)
                for (rawSt in batch.unknownVersionStickerRules) yield(rawSt.anchorDate)
            }
            for (dateStr in allDates) {
                val ym = YearMonth.from(LocalDate.parse(dateStr))
                if (minYm == null || ym < minYm) minYm = ym
                if (maxYm == null || ym > maxYm) maxYm = ym
            }
            if (minYm == null || maxYm == null) return ""
            val startText = "${ThaiText.thaiMonthFull(minYm.month)} ${minYm.year + BE_YEAR_OFFSET}"
            if (minYm == maxYm) return startText
            val endText = "${ThaiText.thaiMonthFull(maxYm.month)} ${maxYm.year + BE_YEAR_OFFSET}"
            return "$startText – $endText"
        }

        fun formatStrokeCount(count: Int): String =
            NumberFormat.getIntegerInstance(Locale.US).format(count)
    }
}
