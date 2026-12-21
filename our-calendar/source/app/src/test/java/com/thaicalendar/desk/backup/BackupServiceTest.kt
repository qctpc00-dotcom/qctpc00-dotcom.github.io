package com.thaicalendar.desk.backup

import android.net.Uri
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.time.FakeAppClock
import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.RawStroke
import com.thaicalendar.ink.StickerEvent
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.InkBatch
import com.thaicalendar.inkstore.MergeResult
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import com.thaicalendar.inkstore.backup.BackupCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class BackupServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val devId = "11111111-1111-4111-8111-111111111111"
    private val s1Id = "22222222-2222-4222-8222-222222222222"
    private val s2Id = "33333333-3333-4333-8333-333333333333"
    private val e1Id = "44444444-4444-4444-8444-444444444444"
    private val a1Id = "55555555-5555-4555-8555-555555555555"

    private class FakeBackupRepo(
        var batchToSnapshot: InkBatch = InkBatch(emptyList(), emptyList()),
        var mergeResult: WriteResult<MergeResult> = WriteResult.Success(MergeResult(0, 0)),
        initialHealth: StoreHealth = StoreHealth.Healthy,
    ) : InkRepository {
        private val _health = MutableStateFlow(initialHealth)
        override val health: StateFlow<StoreHealth> = _health.asStateFlow()
        var acknowledgeCount = 0
        var clearAllCount = 0
        var clearAllResult: WriteResult<Unit> = WriteResult.Success(Unit)
        var snapshotThrows: Boolean = false

        /** เส้นที่แสดงบนเครื่องก่อน merge สำเร็จ */
        var visibleBeforeMerge: List<InkStroke> = emptyList()

        /** เส้นที่แสดงบนเครื่องหลัง merge สำเร็จ */
        var visibleAfterMerge: List<InkStroke> = emptyList()

        /** รหัสกฎสติ๊กเกอร์ที่มีผลก่อน/หลัง merge สำเร็จ (null = คำนวณจาก batchToSnapshot) */
        var activeStickersBeforeMerge: Set<String>? = null
        var activeStickersAfterMerge: Set<String>? = null
        private var merged = false
        val strokeQueries = mutableListOf<Pair<LocalDate, LocalDate>>()

        /** จำลองการอ่านเส้นล้มเหลวหลัง merge สำเร็จ */
        var failStrokesAfterMerge = false

        override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> {
            strokeQueries += startDate to endDate
            if (merged && failStrokesAfterMerge) {
                return kotlinx.coroutines.flow.flow { throw IOException("read failed") }
            }
            val source = if (merged) visibleAfterMerge else visibleBeforeMerge
            return flowOf(source.filter { LocalDate.parse(it.date) in startDate..endDate })
        }
        override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
        override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
        override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
        override suspend fun lastLocalWrite(): Long? = null
        override suspend fun activeStickerRuleIds(): Set<String> {
            val overrideSet = if (merged) activeStickersAfterMerge else activeStickersBeforeMerge
            return overrideSet ?: super.activeStickerRuleIds()
        }
        override suspend fun snapshot(): InkBatch {
            if (snapshotThrows) throw IllegalStateException("db unavailable")
            return batchToSnapshot
        }
        override suspend fun clearAll(): WriteResult<Unit> {
            clearAllCount++
            return clearAllResult
        }
        override suspend fun merge(batch: InkBatch): WriteResult<MergeResult> {
            if (mergeResult is WriteResult.Success) merged = true
            return mergeResult
        }

        fun resetMerge() {
            merged = false
            strokeQueries.clear()
        }
        override suspend fun acknowledgeRecovery() {
            acknowledgeCount++
            _health.value = StoreHealth.Healthy
        }
    }

    private fun testStorage(cacheDir: File) = object : BackupDocumentStorage {
        override val cacheDir: File = cacheDir
        override fun openOutputStream(uri: Uri): OutputStream? = null
        override fun openInputStream(uri: Uri): InputStream? = null
        override fun deleteDocument(uri: Uri): Boolean = false
        override fun queryDisplayName(uri: Uri): String? = null
    }

    private fun sampleStroke(id: String, date: String) = InkStroke(
        id = id,
        v = 1,
        date = date,
        tool = InkTool.STYLUS.code,
        color = 0xFF0D2B52.toInt(),
        widthU = 180,
        frameWidthUm = 24000,
        points = listOf(StrokePoint(100, 200, 500, 0)),
        deviceId = devId,
        createdAt = 1_700_000_000_000L,
    )

    @Test
    fun defaultExportFileNameUsesLocalTimeInChristianEra() {
        val zone = ZoneId.of("Asia/Bangkok")
        val clock = FakeAppClock(initialDateTime = LocalDateTime.of(2026, 12, 6, 14, 5), zoneId = zone)
        val service = BackupService(
            inkRepository = FakeBackupRepo(),
            storage = testStorage(tempFolder.newFolder("cache")),
            clock = clock,
            ioDispatcher = Dispatchers.Unconfined,
            zoneIdProvider = { zone },
        )
        assertEquals("thaicalendar-backup-20261206-1405.json", service.defaultExportFileName())
    }

    @Test
    fun exportCountsVisibleStrokesOnlyWhileWritingAllStrokesAndEvents() = runTest {
        val cache = tempFolder.newFolder("cache")
        val batch = InkBatch(
            strokes = listOf(
                sampleStroke(s1Id, "2026-12-01"),
                sampleStroke(s2Id, "2026-12-10"),
            ),
            events = listOf(
                InkEvent(
                    id = e1Id,
                    v = 1,
                    kind = InkEvent.KIND_ERASE,
                    targetId = s2Id,
                    actionId = a1Id,
                    deviceId = devId,
                    createdAt = 1_700_000_001_000L,
                ),
            ),
        )
        val repo = FakeBackupRepo(batchToSnapshot = batch)
        val clock = FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0))
        val service = BackupService(repo, testStorage(cache), clock, Dispatchers.Unconfined)

        val outBytes = ByteArrayOutputStream()
        val res = service.exportToDocument(
            fallbackName = "fallback.json",
            openOut = { outBytes },
            queryName = { "my-backup.json" },
            deleteDoc = {},
        )

        assertEquals(ExportResult.Success(visibleStrokeCount = 1, fileName = "my-backup.json"), res)
        val parsed = BackupCodec.read(ByteArrayInputStream(outBytes.toByteArray()))
        assertEquals(2, parsed.strokes.size)
        assertEquals(1, parsed.events.size)
        // Temp files cleaned up
        assertTrue(cache.listFiles()?.isEmpty() == true)
    }

    @Test
    fun exportFailureDeletesTargetDocumentAndTempFile() = runTest {
        val cache = tempFolder.newFolder("cache")
        val repo = FakeBackupRepo(batchToSnapshot = InkBatch(listOf(sampleStroke(s1Id, "2026-12-01")), emptyList()))
        val clock = FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0))
        val service = BackupService(repo, testStorage(cache), clock, Dispatchers.Unconfined)

        var deleted = false
        val failingOut = object : OutputStream() {
            override fun write(b: Int) {
                throw IOException("disk full")
            }
        }
        val res = service.exportToDocument(
            fallbackName = "fail.json",
            openOut = { failingOut },
            queryName = { null },
            deleteDoc = { deleted = true },
        )

        assertEquals(ExportResult.Failure, res)
        assertTrue(deleted)
        assertTrue(cache.listFiles()?.isEmpty() == true)
    }

    @Test
    fun readPreviewFormatsThaiMonthRangeAndHandlesEmptyAndInvalidFiles() = runTest {
        val cache = tempFolder.newFolder("cache")
        val service = BackupService(FakeBackupRepo(), testStorage(cache), FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0)), Dispatchers.Unconfined)

        // 1. Multi-month file
        val batch = InkBatch(
            strokes = listOf(
                sampleStroke(s1Id, "2026-01-15"),
                sampleStroke(s2Id, "2026-12-20"),
            ),
            events = emptyList(),
        )
        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 100L)
        val ready = service.readPreviewFromStream(
            fallbackName = "b.json",
            openIn = { ByteArrayInputStream(out.toByteArray()) },
            queryName = { "b.json" },
        )
        assertTrue(ready is ImportPreviewResult.Ready)
        ready as ImportPreviewResult.Ready
        assertEquals(2, ready.strokeCount)
        assertEquals("มกราคม 2569 – ธันวาคม 2569", ready.dateRangeThai)

        // 2. Empty file (0 strokes)
        val emptyOut = ByteArrayOutputStream()
        BackupCodec.write(InkBatch(emptyList(), emptyList()), emptyOut, exportedAt = 100L)
        val empty = service.readPreviewFromStream(
            fallbackName = "empty.json",
            openIn = { ByteArrayInputStream(emptyOut.toByteArray()) },
            queryName = { "empty.json" },
        )
        assertEquals(ImportPreviewResult.Empty, empty)

        // 3. Corrupt file
        val invalid = service.readPreviewFromStream(
            fallbackName = "bad.json",
            openIn = { ByteArrayInputStream("{broken".toByteArray()) },
            queryName = { "bad.json" },
        )
        assertEquals(ImportPreviewResult.InvalidFile, invalid)
    }

    @Test
    fun importBatchAcknowledgesRecoveryOnSuccessAndReportsFailureOnWriteError() = runTest {
        val cache = tempFolder.newFolder("cache")
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 5, insertedEvents = 1)),
            initialHealth = StoreHealth.RecoveredFromCorruption("corrupt.db"),
        )
        val service = BackupService(repo, testStorage(cache), FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0)), Dispatchers.Unconfined)

        val ok = service.importBatch(InkBatch(emptyList(), emptyList()))
        // ไม่มีเส้นในไฟล์ → 0 และไม่ query (ไม่ใช้ค่า insertedStrokes ดิบจาก merge)
        assertEquals(ImportResult.Success(insertedStrokes = 0), ok)
        assertTrue(repo.strokeQueries.isEmpty())
        assertEquals(1, repo.acknowledgeCount)
        assertEquals(StoreHealth.Healthy, repo.health.value)

        val fileBatch = InkBatch(listOf(sampleStroke(s1Id, "2026-12-01")), emptyList())

        repo.resetMerge()
        repo.mergeResult = WriteResult.Failure(null, "db error")
        val fail = service.importBatch(fileBatch)
        assertEquals(ImportResult.Failure, fail)
        // อ่านแค่ "ก่อน" ครั้งเดียว ไม่อ่านค่า "หลัง"
        assertEquals(1, repo.strokeQueries.size)

        repo.resetMerge()
        repo.mergeResult = WriteResult.StorageFull
        val full = service.importBatch(fileBatch)
        assertEquals(ImportResult.Failure, full)
        assertEquals(1, repo.strokeQueries.size)
        assertEquals(1, repo.acknowledgeCount)
    }

    // ---- Story 10b: นับเฉพาะเส้นที่ยังแสดงอยู่ ----

    private fun uuid(n: Int): String = "%08x-0000-4000-8000-%012x".format(n, n)

    private fun eraseEvent(n: Int, targetId: String) = InkEvent(
        id = uuid(10_000 + n),
        v = 1,
        kind = InkEvent.KIND_ERASE,
        targetId = targetId,
        actionId = a1Id,
        deviceId = devId,
        createdAt = 100L + n,
    )

    /** ไฟล์ 6 เส้น ลบไป 3 (เส้นที่ 3..5) */
    private fun sixStrokesThreeErased(): InkBatch {
        val strokes = (0 until 6).map { sampleStroke(uuid(it + 1), "2026-12-%02d".format(it + 1)) }
        val events = (3 until 6).map { eraseEvent(it, strokes[it].id) }
        return InkBatch(strokes, events)
    }

    private fun serviceFor(repo: FakeBackupRepo) = BackupService(
        repo,
        testStorage(tempFolder.newFolder()),
        FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0)),
        Dispatchers.Unconfined,
    )

    @Test
    fun previewCountsOnlyVisibleStrokesMatchingExportCount() = runTest {
        val batch = sixStrokesThreeErased().copy(
            unknownVersionStrokes = listOf(
                RawStroke(
                    id = uuid(99),
                    v = 2,
                    date = "2026-12-20",
                    tool = 99,
                    color = 0,
                    widthU = 100,
                    frameWidthUm = 0,
                    pointsBlob = byteArrayOf(2, 1, 2),
                    deviceId = devId,
                    createdAt = 100L,
                ),
            ),
        )
        val repo = FakeBackupRepo(batchToSnapshot = batch)
        val service = serviceFor(repo)

        val exportOut = ByteArrayOutputStream()
        val exported = service.exportToDocument(
            fallbackName = null,
            openOut = { exportOut },
            queryName = { "x.json" },
            deleteDoc = {},
        )
        assertEquals(ExportResult.Success(visibleStrokeCount = 3, fileName = "x.json"), exported)

        val preview = service.readPreviewFromStream(
            fallbackName = null,
            openIn = { ByteArrayInputStream(exportOut.toByteArray()) },
            queryName = { "x.json" },
        )
        preview as ImportPreviewResult.Ready
        assertEquals(3, preview.strokeCount)
        // ไฟล์ยังมีครบทุกเส้นและเหตุการณ์
        assertEquals(6, preview.batch.strokes.size)
        assertEquals(1, preview.batch.unknownVersionStrokes.size)
        assertEquals(3, preview.batch.events.size)
    }

    @Test
    fun previewOfFileWithOnlyErasedStrokesShowsZeroAndIsStillReady() = runTest {
        val s = sampleStroke(s1Id, "2026-12-01")
        val batch = InkBatch(listOf(s), listOf(eraseEvent(1, s1Id)))
        val out = ByteArrayOutputStream()
        BackupCodec.write(batch, out, exportedAt = 100L)
        val preview = serviceFor(FakeBackupRepo()).readPreviewFromStream(
            fallbackName = null,
            openIn = { ByteArrayInputStream(out.toByteArray()) },
            queryName = { "x.json" },
        )
        preview as ImportPreviewResult.Ready
        assertEquals(0, preview.strokeCount)
    }

    @Test
    fun importIntoEmptyDeviceCountsOnlyNewlyVisibleStrokes() = runTest {
        val batch = sixStrokesThreeErased()
        val visible = batch.strokes.take(3)
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 6, insertedEvents = 3)),
        ).apply {
            visibleBeforeMerge = emptyList()
            visibleAfterMerge = visible
        }
        val res = serviceFor(repo).importBatch(batch)
        assertEquals(ImportResult.Success(insertedStrokes = 3), res)
        // query ช่วงวันที่ของเส้นในไฟล์ ก่อนและหลัง
        val expectedRange = LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 6)
        assertEquals(listOf(expectedRange, expectedRange), repo.strokeQueries)
    }

    @Test
    fun reimportSameFileReportsZero() = runTest {
        val batch = sixStrokesThreeErased()
        val visible = batch.strokes.take(3)
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 0, insertedEvents = 0)),
        ).apply {
            visibleBeforeMerge = visible
            visibleAfterMerge = visible
        }
        assertEquals(ImportResult.Success(insertedStrokes = 0), serviceFor(repo).importBatch(batch))
    }

    @Test
    fun importWhenDeviceAlreadyHasSomeVisibleStrokesCountsOnlyTheRest() = runTest {
        val batch = sixStrokesThreeErased()
        val visible = batch.strokes.take(3)
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 5, insertedEvents = 3)),
        ).apply {
            visibleBeforeMerge = visible.take(1)
            visibleAfterMerge = visible
        }
        assertEquals(ImportResult.Success(insertedStrokes = 2), serviceFor(repo).importBatch(batch))
    }

    @Test
    fun importThatErasesDeviceVisibleStrokeDoesNotCountItAndNeverGoesNegative() = runTest {
        val deviceX = sampleStroke(uuid(500), "2026-12-02")
        val deviceY = sampleStroke(uuid(501), "2026-12-03")
        val fileNew = sampleStroke(uuid(502), "2026-12-04")
        // ไฟล์มีเส้น X (ลบแล้ว), Y (ลบแล้ว) และเส้นใหม่ 1 เส้น
        val batch = InkBatch(
            strokes = listOf(deviceX, deviceY, fileNew),
            events = listOf(eraseEvent(1, deviceX.id), eraseEvent(2, deviceY.id)),
        )
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 1, insertedEvents = 2)),
        ).apply {
            visibleBeforeMerge = listOf(deviceX, deviceY)
            visibleAfterMerge = listOf(fileNew)
        }
        assertEquals(ImportResult.Success(insertedStrokes = 1), serviceFor(repo).importBatch(batch))

        // มีแต่การลบ ไม่มีเส้นใหม่ → 0 ไม่ติดลบ
        val eraseOnly = InkBatch(
            strokes = listOf(deviceX, deviceY),
            events = listOf(eraseEvent(1, deviceX.id), eraseEvent(2, deviceY.id)),
        )
        val repo2 = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 0, insertedEvents = 2)),
        ).apply {
            visibleBeforeMerge = listOf(deviceX, deviceY)
            visibleAfterMerge = emptyList()
        }
        assertEquals(ImportResult.Success(insertedStrokes = 0), serviceFor(repo2).importBatch(eraseOnly))
    }

    @Test
    fun importWhenVisibleReadFailsAfterMergeFallsBackToVisibleCountFromFile() = runTest {
        val batch = sixStrokesThreeErased()
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 6, insertedEvents = 3)),
        ).apply { failStrokesAfterMerge = true }
        val res = serviceFor(repo).importBatch(batch)
        assertEquals(ImportResult.Success(insertedStrokes = BackupService.countVisibleStrokes(batch)), res)
        assertEquals(ImportResult.Success(insertedStrokes = 3), res)
        assertEquals(1, repo.acknowledgeCount)
    }

    @Test
    fun importOfUnknownVersionOnlyStrokesCountsZeroWithoutQuerying() = runTest {
        val batch = InkBatch(
            strokes = emptyList(),
            events = emptyList(),
            unknownVersionStrokes = listOf(
                RawStroke(
                    id = uuid(7),
                    v = 2,
                    date = "2026-12-20",
                    tool = 99,
                    color = 0,
                    widthU = 100,
                    frameWidthUm = 0,
                    pointsBlob = byteArrayOf(2, 1, 2),
                    deviceId = devId,
                    createdAt = 100L,
                ),
            ),
        )
        val repo = FakeBackupRepo(
            mergeResult = WriteResult.Success(MergeResult(insertedStrokes = 1, insertedEvents = 0)),
        )
        assertEquals(ImportResult.Success(insertedStrokes = 0), serviceFor(repo).importBatch(batch))
        assertTrue(repo.strokeQueries.isEmpty())
    }

    @Test
    fun countVisibleStrokesHandlesRestoreEvents() {
        val restoreEventId = "66666666-6666-4666-8666-666666666666"
        val batch = InkBatch(
            strokes = listOf(
                sampleStroke(s1Id, "2026-12-01"),
                sampleStroke(s2Id, "2026-12-02"),
            ),
            events = listOf(
                InkEvent(
                    id = e1Id,
                    v = 1,
                    kind = InkEvent.KIND_ERASE,
                    targetId = s1Id,
                    actionId = a1Id,
                    deviceId = devId,
                    createdAt = 100L,
                ),
                InkEvent(
                    id = restoreEventId,
                    v = 1,
                    kind = InkEvent.KIND_RESTORE,
                    targetId = e1Id,
                    actionId = a1Id,
                    deviceId = devId,
                    createdAt = 200L,
                ),
            ),
        )
        assertEquals(2, BackupService.countVisibleStrokes(batch))
    }

    @Test
    fun formatThaiMonthRangeHandlesSingleMonthAndUnknownVersionStrokes() {
        val singleMonth = InkBatch(
            strokes = listOf(sampleStroke(s1Id, "2026-12-05")),
            events = emptyList(),
        )
        assertEquals("ธันวาคม 2569", BackupService.formatThaiMonthRange(singleMonth))

        val withUnknown = InkBatch(
            strokes = emptyList(),
            events = emptyList(),
            unknownVersionStrokes = listOf(
                RawStroke(
                    id = s1Id,
                    v = 2,
                    date = "2027-02-10",
                    tool = 99,
                    color = 0,
                    widthU = 100,
                    frameWidthUm = 0,
                    pointsBlob = byteArrayOf(2, 1, 2),
                    deviceId = devId,
                    createdAt = 100L,
                ),
            ),
        )
        assertEquals("กุมภาพันธ์ 2570", BackupService.formatThaiMonthRange(withUnknown))
    }

    @Test
    fun readPreviewAcceptsEventOnlyBackupAsReady() = runTest {
        val cache = tempFolder.newFolder("cache")
        val service = BackupService(FakeBackupRepo(), testStorage(cache), FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0)), Dispatchers.Unconfined)
        val eventOnly = InkBatch(
            strokes = emptyList(),
            events = listOf(
                InkEvent(
                    id = e1Id,
                    v = 1,
                    kind = InkEvent.KIND_ERASE,
                    targetId = s1Id,
                    actionId = a1Id,
                    deviceId = devId,
                    createdAt = 100L,
                ),
            ),
        )
        val out = ByteArrayOutputStream()
        BackupCodec.write(eventOnly, out, exportedAt = 100L)
        val res = service.readPreviewFromStream(
            fallbackName = "events.json",
            openIn = { ByteArrayInputStream(out.toByteArray()) },
            queryName = { "events.json" },
        )
        assertTrue(res is ImportPreviewResult.Ready)
        res as ImportPreviewResult.Ready
        assertEquals(0, res.strokeCount)
        assertEquals("", res.dateRangeThai)
    }

    @Test
    fun prepareResetPreview_emptyReadyErasedOnlyAndFailure() = runTest {
        val cache = tempFolder.newFolder("cache-reset-preview")
        val repo = FakeBackupRepo()
        val service = BackupService(repo, testStorage(cache), FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0)), Dispatchers.Unconfined)

        // 1. เครื่องว่างสนิท -> Empty
        assertEquals(ResetPreviewResult.Empty, service.prepareResetPreview())

        // 2. มี 2 เส้น ลบ 1 เส้น -> Ready(1)
        val s1 = sampleStroke(s1Id, "2026-12-10")
        val s2 = sampleStroke(s2Id, "2026-12-11")
        val eraseS2 = InkEvent(e1Id, v = 1, kind = InkEvent.KIND_ERASE, targetId = s2Id, actionId = a1Id, deviceId = devId, createdAt = 200L)
        repo.batchToSnapshot = InkBatch(listOf(s1, s2), listOf(eraseS2))
        assertEquals(ResetPreviewResult.Ready(visibleStrokeCount = 1), service.prepareResetPreview())

        // 3. เส้นที่แสดง = 0 แต่ยังมีแถวเก่าใน DB -> Ready(0) เพื่อให้ล้างข้อมูลค้างได้
        repo.batchToSnapshot = InkBatch(listOf(s2), listOf(eraseS2))
        assertEquals(ResetPreviewResult.Ready(visibleStrokeCount = 0), service.prepareResetPreview())

        // 4. snapshot ล้มเหลว -> Failure
        repo.snapshotThrows = true
        assertEquals(ResetPreviewResult.Failure, service.prepareResetPreview())
    }

    @Test
    fun resetAllInk_successAndFailure() = runTest {
        val cache = tempFolder.newFolder("cache-reset-exec")
        val repo = FakeBackupRepo()
        val service = BackupService(repo, testStorage(cache), FakeAppClock(LocalDateTime.of(2026, 12, 6, 9, 0)), Dispatchers.Unconfined)

        assertEquals(ResetResult.Success, service.resetAllInk())
        assertEquals(1, repo.clearAllCount)

        repo.clearAllResult = WriteResult.StorageFull
        assertEquals(ResetResult.Failure, service.resetAllInk())
        assertEquals(2, repo.clearAllCount)

        repo.clearAllResult = WriteResult.Failure(11, "io")
        assertEquals(ResetResult.Failure, service.resetAllInk())
        assertEquals(3, repo.clearAllCount)
    }

    @Test
    fun stickerOnlyBackup_exportPreviewImportReimportAndResetPreview() = runTest {
        val rActive1 = StickerRule(
            id = uuid(201),
            type = StickerType.ELECTRIC_BILL,
            anchorDate = "2027-01-05",
            recurrence = StickerRecurrence.MONTHLY,
            remind = true,
            deviceId = devId,
            createdAt = 100L,
        )
        val rActive2 = StickerRule(
            id = uuid(202),
            type = StickerType.DOCTOR,
            anchorDate = "2027-03-18",
            recurrence = StickerRecurrence.NONE,
            remind = true,
            deviceId = devId,
            createdAt = 200L,
        )
        val rStopped = StickerRule(
            id = uuid(203),
            type = StickerType.ALMS,
            anchorDate = "2027-02-01",
            recurrence = StickerRecurrence.MONTHLY,
            remind = true,
            deviceId = devId,
            createdAt = 300L,
        )
        val stopR3 = StickerEvent(
            id = uuid(301),
            ruleId = rStopped.id,
            kind = StickerEvent.KIND_STOP_FROM,
            effectiveDate = "2027-02-01",
            actionId = a1Id,
            deviceId = devId,
            createdAt = 400L,
        )
        val batch = InkBatch(
            strokes = emptyList(),
            events = emptyList(),
            stickerRules = listOf(rActive1, rActive2, rStopped),
            stickerEvents = listOf(stopR3),
        )

        val repo = FakeBackupRepo(batchToSnapshot = batch)
        val service = serviceFor(repo)

        // Export counts only active stickers (2 of 3)
        val out = ByteArrayOutputStream()
        val exportRes = service.exportToDocument(
            fallbackName = null,
            openOut = { out },
            queryName = { "stickers-only.json" },
            deleteDoc = {},
        )
        assertEquals(
            ExportResult.Success(visibleStrokeCount = 0, fileName = "stickers-only.json", stickerCount = 2),
            exportRes,
        )

        // Preview of sticker-only file is Ready (not Empty) and formats month range from sticker anchorDate
        val preview = service.readPreviewFromStream(
            fallbackName = null,
            openIn = { ByteArrayInputStream(out.toByteArray()) },
            queryName = { "stickers-only.json" },
        )
        assertTrue(preview is ImportPreviewResult.Ready)
        preview as ImportPreviewResult.Ready
        assertEquals(0, preview.strokeCount)
        assertEquals(2, preview.stickerCount)
        assertEquals("มกราคม 2570 – มีนาคม 2570", preview.dateRangeThai)

        // Reset preview on sticker-only device is Ready(visibleStrokeCount = 0, stickerCount = 2)
        assertEquals(
            ResetPreviewResult.Ready(visibleStrokeCount = 0, stickerCount = 2),
            service.prepareResetPreview(),
        )

        // Import into empty device reports insertedStickers = 2
        val importRepo = FakeBackupRepo(
            mergeResult = WriteResult.Success(
                MergeResult(
                    insertedStrokes = 0,
                    insertedEvents = 0,
                    insertedStickerRules = 3,
                    insertedStickerEvents = 1,
                ),
            ),
        ).apply {
            activeStickersBeforeMerge = emptySet()
            activeStickersAfterMerge = setOf(rActive1.id, rActive2.id)
        }
        assertEquals(
            ImportResult.Success(insertedStrokes = 0, insertedStickers = 2),
            serviceFor(importRepo).importBatch(preview.batch),
        )

        // Re-import or importing old file when rStopped is already stopped on device reports 0
        importRepo.resetMerge()
        importRepo.activeStickersBeforeMerge = setOf(rActive1.id, rActive2.id)
        importRepo.activeStickersAfterMerge = setOf(rActive1.id, rActive2.id)
        val oldFileWithR3Only = InkBatch(
            strokes = emptyList(),
            events = emptyList(),
            stickerRules = listOf(rStopped),
        )
        assertEquals(
            ImportResult.Success(insertedStrokes = 0, insertedStickers = 0),
            serviceFor(importRepo).importBatch(oldFileWithR3Only),
        )
    }
}
