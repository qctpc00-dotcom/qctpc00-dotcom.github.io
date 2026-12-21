package com.thaicalendar.desk.backup

import android.content.Context
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thaicalendar.desk.ink.InkRepository
import com.thaicalendar.desk.ink.InkStoreRepository
import com.thaicalendar.desk.month.MonthPresenter
import com.thaicalendar.desk.settings.BackupSubScreen
import com.thaicalendar.desk.settings.SettingsTags
import com.thaicalendar.desk.time.AppClock
import com.thaicalendar.desk.ui.theme.CalendarTheme
import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.InkBatch
import com.thaicalendar.inkstore.InkStore
import com.thaicalendar.inkstore.MergeResult
import com.thaicalendar.inkstore.StickerDraft
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import com.thaicalendar.inkstore.backup.BackupCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val createdDirs = mutableListOf<File>()
    private val openedStores = mutableListOf<InkStore>()

    @After
    fun tearDown() {
        openedStores.forEach { runCatching { it.close() } }
        createdDirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun openTestStore(name: String): InkStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbDir = File(context.cacheDir, "backup-int-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(dbDir)
        return InkStore(
            context = context,
            dbFile = File(dbDir, name),
            clock = { 1_765_000_000_000L },
        ).also { openedStores.add(it) }
    }

    private fun fileStorage(cacheDir: File, failWriteAfterBytes: Int? = null): BackupDocumentStorage {
        return object : BackupDocumentStorage {
            override val cacheDir: File = cacheDir

            override fun openOutputStream(uri: Uri): OutputStream? {
                val file = File(requireNotNull(uri.path))
                val base = FileOutputStream(file)
                if (failWriteAfterBytes == null) return base
                return object : OutputStream() {
                    private var written = 0
                    override fun write(b: Int) {
                        if (written >= failWriteAfterBytes) throw IOException("Simulated disk full")
                        base.write(b)
                        written++
                    }

                    override fun write(b: ByteArray, off: Int, len: Int) {
                        if (written + len > failWriteAfterBytes) {
                            base.close()
                            throw IOException("Simulated disk full")
                        }
                        base.write(b, off, len)
                        written += len
                    }

                    override fun close() = base.close()
                }
            }

            override fun openInputStream(uri: Uri): InputStream? {
                val file = File(requireNotNull(uri.path))
                return if (file.exists()) FileInputStream(file) else null
            }

            override fun deleteDocument(uri: Uri): Boolean {
                val file = File(requireNotNull(uri.path))
                return !file.exists() || file.delete()
            }

            override fun queryDisplayName(uri: Uri): String? = File(requireNotNull(uri.path)).name
        }
    }

    private fun fixedClock() = object : AppClock {
        override fun today(): LocalDate = LocalDate.of(2026, 12, 6)
        override fun epochMillis(): Long = 1_765_000_000_000L
        override fun elapsedRealtimeMillis(): Long = 10_000L
        override fun millisUntilNextMidnight(): Long = 3_600_000L
    }

    /** 1.10-INT-001: 10,000 เส้น export + import บน InkStore จริงโดยไม่ OOM และ idempotent */
    @Test
    fun exportAndImport10000StrokesWithoutOom() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-cache-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val storeA = openTestStore("store-a.db")
        val storeB = openTestStore("store-b.db")
        val repoA = InkStoreRepository(storeA)
        val repoB = InkStoreRepository(storeB)

        val devA = storeA.deviceId()
        val strokes = ArrayList<InkStroke>(10_000)
        val events = ArrayList<InkEvent>(100)
        val basePoints = listOf(
            StrokePoint(100, 200, 450, 0),
            StrokePoint(250, 320, 500, 12),
            StrokePoint(400, 440, 550, 24),
            StrokePoint(550, 560, 480, 36),
        )
        for (i in 0 until 10_000) {
            val id = UUID.randomUUID().toString().lowercase()
            val day = (i % 28) + 1
            strokes.add(
                InkStroke(
                    id = id,
                    v = 1,
                    date = "2026-12-%02d".format(day),
                    tool = InkTool.STYLUS.code,
                    color = 0xFF0D2B52.toInt(),
                    widthU = 180,
                    frameWidthUm = 24_000,
                    points = basePoints,
                    deviceId = devA,
                    createdAt = 1_765_000_000_000L + i,
                ),
            )
            if (i < 100) {
                events.add(
                    InkEvent(
                        id = UUID.randomUUID().toString().lowercase(),
                        v = 1,
                        kind = InkEvent.KIND_ERASE,
                        targetId = id,
                        actionId = UUID.randomUUID().toString().lowercase(),
                        deviceId = devA,
                        createdAt = 1_765_000_100_000L + i,
                    ),
                )
            }
        }
        assertTrue(storeA.merge(InkBatch(strokes = strokes, events = events)) is WriteResult.Success)

        val backupFile = File(cacheDir, "backup-10k.json")
        val serviceA = BackupService(repoA, fileStorage(cacheDir), fixedClock())
        val exportRes = serviceA.exportToUri(Uri.fromFile(backupFile))
        assertEquals(ExportResult.Success(visibleStrokeCount = 9_900, fileName = "backup-10k.json"), exportRes)
        assertTrue(backupFile.exists() && backupFile.length() > 0L)

        val serviceB = BackupService(repoB, fileStorage(cacheDir), fixedClock())
        val preview = serviceB.readPreview(Uri.fromFile(backupFile))
        assertTrue(preview is ImportPreviewResult.Ready)
        preview as ImportPreviewResult.Ready
        // Story 10b: นับเฉพาะเส้นที่ยังแสดงอยู่ ให้ตรงกับตัวเลขตอนส่งออก (ไฟล์ยังมีครบ 10,000 เส้น)
        assertEquals(9_900, preview.strokeCount)
        assertEquals(10_000, preview.batch.strokes.size)

        val import1 = serviceB.importBatch(preview.batch)
        assertEquals(ImportResult.Success(insertedStrokes = 9_900), import1)

        val visibleB = storeB.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(9_900, visibleB.size)

        // Idempotent re-import
        val import2 = serviceB.importBatch(preview.batch)
        assertEquals(ImportResult.Success(insertedStrokes = 0), import2)
    }

    @Test
    fun exportFailureDeletesTargetAndTempFile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-fail-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)
        val tempSubDir = File(cacheDir, "tmp").apply { mkdirs() }

        val store = openTestStore("fail-export.db")
        store.write(
            StrokeDraft(
                date = "2026-12-05",
                tool = InkTool.FINGER,
                color = 0xFF0D2B52.toInt(),
                widthU = 180,
                points = listOf(StrokePoint(100, 200, 500, 0)),
            ),
        )
        val targetFile = File(cacheDir, "should-be-deleted.json")
        val service = BackupService(
            inkRepository = InkStoreRepository(store),
            storage = fileStorage(tempSubDir, failWriteAfterBytes = 10),
            clock = fixedClock(),
        )
        val res = service.exportToUri(Uri.fromFile(targetFile))
        assertEquals(ExportResult.Failure, res)
        assertFalse(targetFile.exists())
        assertTrue(tempSubDir.listFiles()?.isEmpty() == true)
    }

    @Test
    fun importCorruptFileLeavesDatabaseUnchanged() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-corrupt-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val store = openTestStore("corrupt-import.db")
        store.write(
            StrokeDraft(
                date = "2026-12-05",
                tool = InkTool.FINGER,
                color = 0xFF0D2B52.toInt(),
                widthU = 180,
                points = listOf(StrokePoint(100, 200, 500, 0)),
            ),
        )
        val badFile = File(cacheDir, "corrupt.json").apply {
            writeText("""{"formatVersion":1,"exportedAt":1,"strokes":[{"id":"bad""")
        }
        val service = BackupService(InkStoreRepository(store), fileStorage(cacheDir), fixedClock())
        val preview = service.readPreview(Uri.fromFile(badFile))
        assertEquals(ImportPreviewResult.InvalidFile, preview)

        val snap = store.snapshot()
        assertEquals(1, snap.strokes.size)
        assertEquals(0, snap.events.size)
    }

    @Test
    fun importingOldBackupAfterEraseDoesNotResurrectErasedStroke() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-erase-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val store = openTestStore("erase-resurrect.db")
        val writeRes = store.write(
            StrokeDraft(
                date = "2026-12-05",
                tool = InkTool.FINGER,
                color = 0xFF0D2B52.toInt(),
                widthU = 180,
                points = listOf(StrokePoint(100, 200, 500, 0)),
            ),
        ) as WriteResult.Success

        val backupFile = File(cacheDir, "old.json")
        val service = BackupService(InkStoreRepository(store), fileStorage(cacheDir), fixedClock())
        assertTrue(service.exportToUri(Uri.fromFile(backupFile)) is ExportResult.Success)

        assertTrue(store.erase(listOf(writeRes.value.strokeId)) is WriteResult.Success)
        assertTrue(store.strokes("2026-12-01", "2026-12-31").first().isEmpty())

        val preview = service.readPreview(Uri.fromFile(backupFile)) as ImportPreviewResult.Ready
        val importRes = service.importBatch(preview.batch)
        assertEquals(ImportResult.Success(insertedStrokes = 0), importRes)
        assertTrue(store.strokes("2026-12-01", "2026-12-31").first().isEmpty())
    }

    @Test
    fun backupSubScreen_recoveredFromCorruption_acknowledgeClearsNotice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-ui-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val healthFlow = MutableStateFlow<StoreHealth>(StoreHealth.RecoveredFromCorruption("ink.db.corrupt-1"))
        val fakeRepo = object : InkRepository {
            override val health: StateFlow<StoreHealth> = healthFlow.asStateFlow()
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flowOf(emptyList())
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
            override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
            override suspend fun lastLocalWrite(): Long? = null
            override suspend fun acknowledgeRecovery() {
                healthFlow.value = StoreHealth.Healthy
            }
        }
        val service = BackupService(fakeRepo, fileStorage(cacheDir), fixedClock())

        composeRule.setContent {
            CalendarTheme(lockFontScale = false) {
                BackupSubScreen(
                    inkRepository = fakeRepo,
                    backupService = service,
                )
            }
        }

        composeRule.onNodeWithTag(SettingsTags.BACKUP_RECOVERY_NOTICE).assertIsDisplayed()
        composeRule.onNodeWithText(MonthPresenter.NOTICE_RECOVERED_FROM_CORRUPTION).assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsTags.BACKUP_ACK_RECOVERY_BTN).performClick()

        composeRule.waitUntil(3_000) { healthFlow.value is StoreHealth.Healthy }
        composeRule.onNodeWithTag(SettingsTags.BACKUP_RECOVERY_NOTICE).assertDoesNotExist()
    }

    private fun testRegistryOwner(onLaunch: () -> Uri?): ActivityResultRegistryOwner {
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                @Suppress("UNCHECKED_CAST")
                dispatchResult(requestCode, onLaunch() as O)
            }
        }
        return object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
    }

    @Test
    fun backupSubScreen_importPreviewDialog_showsDetailsAndCancelDismisses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-ui-dialog-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val devId = UUID.randomUUID().toString().lowercase()
        val sampleFile = File(cacheDir, "sample-2.json")
        val batch = InkBatch(
            strokes = listOf(
                InkStroke(
                    id = UUID.randomUUID().toString().lowercase(),
                    v = 1,
                    date = "2026-12-05",
                    tool = InkTool.FINGER.code,
                    color = 0xFF0D2B52.toInt(),
                    widthU = 180,
                    points = listOf(StrokePoint(10, 20, 500, 0)),
                    deviceId = devId,
                    createdAt = 1_765_000_000_000L,
                ),
                InkStroke(
                    id = UUID.randomUUID().toString().lowercase(),
                    v = 1,
                    date = "2026-12-10",
                    tool = InkTool.STYLUS.code,
                    color = 0xFF0D2B52.toInt(),
                    widthU = 180,
                    points = listOf(StrokePoint(30, 40, 500, 0)),
                    deviceId = devId,
                    createdAt = 1_765_000_001_000L,
                ),
            ),
            events = emptyList(),
        )
        FileOutputStream(sampleFile).use { BackupCodec.write(batch, it, exportedAt = 1_765_000_002_000L) }

        var mergeCalled = false
        val fakeRepo = object : InkRepository {
            override val health: StateFlow<StoreHealth> = MutableStateFlow(StoreHealth.Healthy)
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flowOf(emptyList())
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
            override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
            override suspend fun lastLocalWrite(): Long? = null
            override suspend fun merge(batch: InkBatch): WriteResult<MergeResult> {
                mergeCalled = true
                return WriteResult.Success(MergeResult(2, 0))
            }
        }
        val service = BackupService(fakeRepo, fileStorage(cacheDir), fixedClock())
        val owner = testRegistryOwner { Uri.fromFile(sampleFile) }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                CalendarTheme(lockFontScale = false) {
                    BackupSubScreen(inkRepository = fakeRepo, backupService = service)
                }
            }
        }

        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_DIALOG).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText("ช่วงเดือน: ธันวาคม 2569").assertIsDisplayed()
        composeRule.onNodeWithText("จำนวนลายมือในไฟล์: 2 เส้น").assertIsDisplayed()

        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_CANCEL_BTN).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_DIALOG).assertDoesNotExist()
        assertFalse(mergeCalled)
    }

    @Test
    fun backupSubScreen_emptyInvalidAndFailurePathsShowExpectedMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-ui-paths-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val emptyFile = File(cacheDir, "empty.json")
        FileOutputStream(emptyFile).use {
            BackupCodec.write(InkBatch(emptyList(), emptyList()), it, exportedAt = 100L)
        }
        val corruptFile = File(cacheDir, "corrupt.json").apply { writeText("{bad") }
        val validFile = File(cacheDir, "valid.json")
        val validBatch = InkBatch(
            strokes = listOf(
                InkStroke(
                    id = UUID.randomUUID().toString().lowercase(),
                    v = 1,
                    date = "2026-12-05",
                    tool = InkTool.FINGER.code,
                    color = 0xFF0D2B52.toInt(),
                    widthU = 180,
                    points = listOf(StrokePoint(10, 20, 500, 0)),
                    deviceId = UUID.randomUUID().toString().lowercase(),
                    createdAt = 1_765_000_000_000L,
                ),
            ),
            events = emptyList(),
        )
        FileOutputStream(validFile).use { BackupCodec.write(validBatch, it, exportedAt = 100L) }
        val failExportFile = File(cacheDir, "fail-export.json")

        var nextUri: Uri? = Uri.fromFile(emptyFile)
        val fakeRepo = object : InkRepository {
            override val health: StateFlow<StoreHealth> = MutableStateFlow(StoreHealth.Healthy)
            override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> = flowOf(emptyList())
            override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> = error("unused")
            override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> = error("unused")
            override suspend fun undo(action: InkAction): WriteResult<Int> = error("unused")
            override suspend fun lastLocalWrite(): Long? = null
            override suspend fun snapshot(): InkBatch = validBatch
            override suspend fun merge(batch: InkBatch): WriteResult<MergeResult> = WriteResult.StorageFull
        }
        val service = BackupService(
            inkRepository = fakeRepo,
            storage = fileStorage(cacheDir, failWriteAfterBytes = 5),
            clock = fixedClock(),
        )
        val owner = testRegistryOwner { nextUri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                CalendarTheme(lockFontScale = false) {
                    BackupSubScreen(inkRepository = fakeRepo, backupService = service)
                }
            }
        }

        // 1. Empty file
        nextUri = Uri.fromFile(emptyFile)
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("ไฟล์นี้ไม่มีลายมือ").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_DIALOG).assertDoesNotExist()

        // 2. Corrupt file
        nextUri = Uri.fromFile(corruptFile)
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("เปิดไฟล์นี้ไม่ได้ ข้อมูลในเครื่องไม่เปลี่ยน").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // 3. Export failure
        nextUri = Uri.fromFile(failExportFile)
        composeRule.onNodeWithTag(SettingsTags.BACKUP_EXPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("ส่งออกไม่สำเร็จ เลือกที่เก็บใหม่").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // 4. Import failure (StorageFull)
        nextUri = Uri.fromFile(validFile)
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_CONFIRM_BTN).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_CONFIRM_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("นำเข้าไม่สำเร็จ ข้อมูลในเครื่องไม่เปลี่ยน").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
    }

    @Test
    fun multiPageBackup_roundTripsPagesAndImportsLegacyBackupAsPageZero() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-mp-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val storeA = openTestStore("mp-src.db")
        val storeB = openTestStore("mp-dst.db")
        val repoA = InkStoreRepository(storeA)
        val repoB = InkStoreRepository(storeB)

        val pts = listOf(StrokePoint(100, 200, 500, 0))
        assertTrue(storeA.write(StrokeDraft(date = "2026-12-16", page = 0, tool = InkTool.STYLUS, color = 0xFF1546B0.toInt(), widthU = 180, points = pts)) is WriteResult.Success)
        assertTrue(storeA.write(StrokeDraft(date = "2026-12-16", page = 2, tool = InkTool.STYLUS, color = 0xFF1546B0.toInt(), widthU = 180, points = pts)) is WriteResult.Success)
        assertTrue(storeA.write(StrokeDraft(date = "2026-12-16", page = 9, tool = InkTool.STYLUS, color = 0xFF1546B0.toInt(), widthU = 180, points = pts)) is WriteResult.Success)

        val backupFile = File(cacheDir, "mp-backup.json")
        val serviceA = BackupService(repoA, fileStorage(cacheDir), fixedClock())
        assertEquals(ExportResult.Success(visibleStrokeCount = 3, fileName = "mp-backup.json"), serviceA.exportToUri(Uri.fromFile(backupFile)))

        val serviceB = BackupService(repoB, fileStorage(cacheDir), fixedClock())
        val preview = serviceB.readPreview(Uri.fromFile(backupFile)) as ImportPreviewResult.Ready
        assertEquals(ImportResult.Success(insertedStrokes = 3), serviceB.importBatch(preview.batch))
        val restored = storeB.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(listOf(0, 2, 9), restored.map { it.page }.sorted())

        // Legacy JSON without "page" field imports as page = 0
        val legacyFile = File(cacheDir, "legacy.json")
        val legacyId = UUID.randomUUID().toString().lowercase()
        val devId = UUID.randomUUID().toString().lowercase()
        legacyFile.writeText(
            """{"formatVersion":1,"exportedAt":1765000000000,"strokes":[{"id":"$legacyId","v":1,"date":"2026-12-17","tool":2,"color":-15914158,"widthU":180,"frameWidthUm":24000,"points":[[100,200,500,0]],"author":null,"deviceId":"$devId","createdAt":1765000000000}],"events":[]}""",
        )
        val legacyPreview = serviceB.readPreview(Uri.fromFile(legacyFile)) as ImportPreviewResult.Ready
        assertEquals(0, legacyPreview.batch.strokes.single().page)
        assertEquals(ImportResult.Success(insertedStrokes = 1), serviceB.importBatch(legacyPreview.batch))
    }

    @Test
    fun stickerBackup_uiSuffixExportImportReimportAndOldBackupDoesNotResurrectStoppedSticker() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cacheDir = File(context.cacheDir, "backup-stickers-${UUID.randomUUID()}").apply { mkdirs() }
        createdDirs.add(cacheDir)

        val storeA = openTestStore("sticker-src.db")
        val storeB = openTestStore("sticker-dst.db")
        val repoA = InkStoreRepository(storeA)
        val repoB = InkStoreRepository(storeB)

        assertTrue(
            storeA.write(
                StrokeDraft(
                    date = "2027-01-05",
                    tool = InkTool.STYLUS,
                    color = 0xFF1546B0.toInt(),
                    widthU = 180,
                    points = listOf(StrokePoint(120, 220, 500, 0)),
                ),
            ) is WriteResult.Success,
        )
        val billRule = (storeA.addSticker(
            StickerDraft(
                type = StickerType.ELECTRIC_BILL,
                anchorDate = "2027-01-05",
                recurrence = StickerRecurrence.MONTHLY,
            ),
        ) as WriteResult.Success).value
        assertTrue(
            storeA.addSticker(
                StickerDraft(
                    type = StickerType.DOCTOR,
                    anchorDate = "2027-01-18",
                    recurrence = StickerRecurrence.NONE,
                ),
            ) is WriteResult.Success,
        )

        // Old backup exported while billRule was active
        val oldBackupFile = File(cacheDir, "old-before-stop.json")
        val serviceA = BackupService(repoA, fileStorage(cacheDir), fixedClock())
        assertEquals(
            ExportResult.Success(visibleStrokeCount = 1, fileName = "old-before-stop.json", stickerCount = 2),
            serviceA.exportToUri(Uri.fromFile(oldBackupFile)),
        )

        // Add one more sticker and stop a fourth one to verify UI counts only active stickers (3 active)
        assertTrue(
            storeA.addSticker(
                StickerDraft(
                    type = StickerType.MEDICINE,
                    anchorDate = "2027-01-20",
                    recurrence = StickerRecurrence.NONE,
                ),
            ) is WriteResult.Success,
        )
        val stoppedAlms = (storeA.addSticker(
            StickerDraft(
                type = StickerType.ALMS,
                anchorDate = "2027-01-01",
                recurrence = StickerRecurrence.MONTHLY,
            ),
        ) as WriteResult.Success).value
        assertEquals(WriteResult.Success(1), storeA.stopStickerFromDate(listOf(stoppedAlms.id), "2027-01-01"))

        val latestBackupFile = File(cacheDir, "with-stickers.json")
        val serviceB = BackupService(repoB, fileStorage(cacheDir), fixedClock())

        var activeRepo by mutableStateOf<InkRepository>(repoA)
        var activeService by mutableStateOf(serviceA)
        var nextUri: Uri? = Uri.fromFile(latestBackupFile)
        val owner = testRegistryOwner { nextUri }

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                CalendarTheme(lockFontScale = false) {
                    BackupSubScreen(inkRepository = activeRepo, backupService = activeService)
                }
            }
        }

        // 1. Export on storeA shows " · สติ๊กเกอร์ 3 รายการ"
        composeRule.onNodeWithTag(SettingsTags.BACKUP_EXPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("ส่งออกลายมือ 1 เส้นแล้ว · สติ๊กเกอร์ 3 รายการ", substring = true)
                    .assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // 2. Import onto storeB via UI: dialog & status both show " · สติ๊กเกอร์ 3 รายการ"
        composeRule.runOnIdle {
            activeRepo = repoB
            activeService = serviceB
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_DIALOG).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithText("จำนวนลายมือในไฟล์: 1 เส้น · สติ๊กเกอร์ 3 รายการ").assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_CONFIRM_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("เพิ่มลายมือ 1 เส้น ของเดิมยังอยู่ครบ · สติ๊กเกอร์ 3 รายการ")
                    .assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // 3. Re-import same file via UI: 0 new stickers -> omits sticker suffix
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_CONFIRM_BTN).assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag(SettingsTags.BACKUP_IMPORT_CONFIRM_BTN).performClick()
        composeRule.waitUntil(3_000) {
            runCatching {
                composeRule.onNodeWithText("เพิ่มลายมือ 0 เส้น ของเดิมยังอยู่ครบ").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // 4. Stop billRule on storeB from anchorDate, then import oldBackupFile -> must NOT resurrect billRule!
        assertEquals(WriteResult.Success(1), storeB.stopStickerFromDate(listOf(billRule.id), "2027-01-05"))
        val oldPreview = serviceB.readPreview(Uri.fromFile(oldBackupFile)) as ImportPreviewResult.Ready
        assertEquals(ImportResult.Success(insertedStrokes = 0, insertedStickers = 0), serviceB.importBatch(oldPreview.batch))

        val janStickers = storeB.getStickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31))
        assertFalse(janStickers.values.flatten().any { it.type == StickerType.ELECTRIC_BILL })
        assertTrue(janStickers.values.flatten().any { it.type == StickerType.DOCTOR })
        assertTrue(janStickers.values.flatten().any { it.type == StickerType.MEDICINE })
    }
}
