package com.thaicalendar.inkstore

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.RawStickerRule
import com.thaicalendar.ink.RawStroke
import com.thaicalendar.ink.StickerEvent
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

@RunWith(AndroidJUnit4::class)
class InkStoreTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var testDir: File
    private val openStores = ArrayList<InkStore>()

    @Before
    fun setUp() {
        testDir = File(context.cacheDir, "inkstore-test-${UUID.randomUUID()}")
        testDir.mkdirs()
    }

    @After
    fun tearDown() {
        for (s in openStores) {
            runCatching { s.close() }
        }
        openStores.clear()
        testDir.deleteRecursively()
    }

    private fun openStore(
        name: String = "ink.db",
        clock: () -> Long = System::currentTimeMillis,
        probeIntervalMs: Long = InkStore.DEFAULT_PROBE_INTERVAL_MS,
    ): InkStore {
        val store = InkStore(
            context = context,
            dbFile = File(testDir, name),
            clock = clock,
            probeIntervalMs = probeIntervalMs,
        )
        openStores.add(store)
        return store
    }

    private fun samplePoints(count: Int = 5, seed: Int = 0): List<StrokePoint> =
        List(count) { i ->
            StrokePoint(x = 100 + seed * 10 + i * 20, y = 200 + i * 15, p = 500, t = i * 10)
        }

    private fun draft(
        id: String? = null,
        date: String = "2026-12-10",
        points: List<StrokePoint> = samplePoints(),
    ) = StrokeDraft(
        id = id,
        date = date,
        tool = InkTool.STYLUS,
        color = 0xFF000000.toInt(),
        widthU = 120,
        frameWidthUm = 35_000,
        points = points,
    )

    @Test
    fun writerConnectionUsesTruncateAndFullSync() = runBlocking {
        val store = openStore("pragma.db")
        val res = store.write(draft())
        assertTrue(res is WriteResult.Success)

        val (journalMode, synchronous) = store.useWriterConnectionInternal { conn ->
            val j = conn.usePrepared("PRAGMA journal_mode") { it.step(); it.getText(0) }
            val s = conn.usePrepared("PRAGMA synchronous") { it.step(); it.getText(0) }
            j to s
        }
        assertEquals("truncate", journalMode.lowercase())
        assertEquals("2", synchronous)
    }

    @Test
    fun singlePointTapStoredAndZeroPointsRejected() = runBlocking {
        val store = openStore("single-tap.db")
        val singlePoint = listOf(StrokePoint(x = 813, y = 7347, p = 600, t = 0))
        val res = store.write(draft(id = "tap-1", points = singlePoint))
        assertTrue(res is WriteResult.Success)

        val loaded = store.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(1, loaded.size)
        assertEquals(singlePoint, loaded[0].points)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                store.write(draft(points = emptyList()))
            }
        }
        Unit
    }

    @Test
    fun duplicateWriteAndMergeInsertZeroWithoutThrowing() = runBlocking {
        val store = openStore("dup.db")
        val stroke = InkStroke(
            id = "dup-stroke-1",
            date = "2026-12-10",
            tool = InkTool.FINGER.code,
            color = 0xFF000000.toInt(),
            widthU = 245,
            frameWidthUm = 30_000,
            points = samplePoints(3),
            deviceId = store.deviceId(),
            createdAt = 1_796_860_800_000L,
        )
        assertTrue(store.write(stroke) is WriteResult.Success)
        assertTrue(store.write(stroke) is WriteResult.Success)

        val snap = store.snapshot()
        assertEquals(1, snap.strokes.size)

        val secondMerge = store.merge(snap)
        assertEquals(WriteResult.Success(MergeResult(insertedStrokes = 0, insertedEvents = 0)), secondMerge)
    }

    @Test
    fun writeEraseAndDoubleUndoRestoresThreeStrokesThenRemovesWrittenStroke() = runBlocking {
        val store = openStore("undo.db")
        assertTrue(store.write(draft(id = "s1")) is WriteResult.Success)
        assertTrue(store.write(draft(id = "s2")) is WriteResult.Success)
        assertTrue(store.write(draft(id = "s3")) is WriteResult.Success)

        val writeAction = (store.write(draft(id = "s4")) as WriteResult.Success).value
        val eraseAction = (store.erase(listOf("s1", "s2", "s3")) as WriteResult.Success).value

        assertEquals(listOf("s4"), store.strokes("2026-12-01", "2026-12-31").first().map { it.id })

        // First undo: all 3 erased strokes return together in one gesture
        val undo1 = store.undo(eraseAction)
        assertEquals(WriteResult.Success(3), undo1)
        assertEquals(
            listOf("s1", "s2", "s3", "s4"),
            store.strokes("2026-12-01", "2026-12-31").first().map { it.id },
        )

        // Second undo: written stroke s4 disappears
        val undo2 = store.undo(writeAction)
        assertEquals(WriteResult.Success(1), undo2)
        assertEquals(
            listOf("s1", "s2", "s3"),
            store.strokes("2026-12-01", "2026-12-31").first().map { it.id },
        )

        // Repeating undo has no effect
        assertEquals(WriteResult.Success(0), store.undo(eraseAction))
        assertEquals(WriteResult.Success(0), store.undo(writeAction))
        assertEquals(
            listOf("s1", "s2", "s3"),
            store.strokes("2026-12-01", "2026-12-31").first().map { it.id },
        )
    }

    @Test
    fun twoStoresMergingInAllPermutationsYieldIdenticalVisibleStrokes() = runBlocking {
        val s1 = InkStroke(
            id = "s1",
            date = "2026-12-10",
            tool = InkTool.STYLUS.code,
            color = 0xFF000000.toInt(),
            widthU = 100,
            points = samplePoints(4, seed = 1),
            deviceId = "dev-a",
            createdAt = 1000L,
        )
        val s2 = InkStroke(
            id = "s2",
            date = "2026-12-11",
            tool = InkTool.FINGER.code,
            color = 0xFF0000FF.toInt(),
            widthU = 200,
            points = samplePoints(4, seed = 2),
            deviceId = "dev-b",
            createdAt = 2000L,
        )
        val eA = InkEvent("eA", 1, InkEvent.KIND_ERASE, targetId = "s1", actionId = "actA", deviceId = "dev-a", createdAt = 3000L)
        val eB = InkEvent("eB", 1, InkEvent.KIND_ERASE, targetId = "s1", actionId = "actB", deviceId = "dev-b", createdAt = 3500L)
        val rA = InkEvent("rA", 1, InkEvent.KIND_RESTORE, targetId = "eA", actionId = "undoA", deviceId = "dev-a", createdAt = 4000L)

        // Chunked batches representing out-of-order sync arrivals
        val chunks = listOf(
            InkBatch(strokes = listOf(s1), events = emptyList()),
            InkBatch(strokes = listOf(s2), events = listOf(eA)),
            InkBatch(strokes = emptyList(), events = listOf(eB, rA)),
        )

        val expectedIds = setOf("s2") // s1 stays hidden because eB is not restored!
        val allPerms = listOf(
            listOf(0, 1, 2),
            listOf(0, 2, 1),
            listOf(1, 0, 2),
            listOf(1, 2, 0),
            listOf(2, 0, 1),
            listOf(2, 1, 0),
        )

        var baselineVisible: Map<String, List<StrokePoint>>? = null
        for ((idx, perm) in allPerms.withIndex()) {
            val storeA = openStore("perm-a-$idx.db")
            val storeB = openStore("perm-b-$idx.db")
            for (c in perm) {
                assertTrue(storeA.merge(chunks[c]) is WriteResult.Success)
            }
            for (c in perm.reversed()) {
                assertTrue(storeB.merge(chunks[c]) is WriteResult.Success)
            }
            val visA = storeA.strokes("2026-12-01", "2026-12-31").first().associate { it.id to it.points }
            val visB = storeB.strokes("2026-12-01", "2026-12-31").first().associate { it.id to it.points }
            assertEquals(expectedIds, visA.keys)
            assertEquals(visA, visB)
            if (baselineVisible == null) baselineVisible = visA else assertEquals(baselineVisible, visA)
        }
    }

    @Test
    fun snapshotMergedIntoEmptyStorePreservesAllPointsAndTargetDeviceId() = runBlocking {
        val storeA = openStore("snap-a.db")
        val storeB = openStore("snap-b.db")
        val devA = storeA.deviceId()
        val devB = storeB.deviceId()
        assertNotEquals(devA, devB)

        assertTrue(storeA.write(draft(id = "keep-1", points = samplePoints(12, seed = 3))) is WriteResult.Success)
        assertTrue(storeA.write(draft(id = "erased-1", points = samplePoints(6, seed = 4))) is WriteResult.Success)
        assertTrue(storeA.erase(listOf("erased-1")) is WriteResult.Success)

        val snapA = storeA.snapshot()
        assertEquals(2, snapA.strokes.size) // includes erased stroke
        assertEquals(1, snapA.events.size)

        val mergeRes = storeB.merge(snapA)
        assertEquals(WriteResult.Success(MergeResult(insertedStrokes = 2, insertedEvents = 1)), mergeRes)

        val visA = storeA.strokes("2026-12-01", "2026-12-31").first()
        val visB = storeB.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(1, visB.size)
        assertEquals(visA[0].id, visB[0].id)
        assertEquals(visA[0].points, visB[0].points)
        assertEquals(visA[0].widthU, visB[0].widthU)
        assertEquals(visA[0].deviceId, visB[0].deviceId)
        assertEquals(devB, storeB.deviceId()) // target deviceId unchanged
    }

    @Test
    fun importingOldSnapshotAfterEraseDoesNotResurrectErasedStroke() = runBlocking {
        val store = openStore("old-backup.db")
        assertTrue(store.write(draft(id = "s1")) is WriteResult.Success)
        val oldSnapshot = store.snapshot()

        assertTrue(store.erase(listOf("s1")) is WriteResult.Success)
        assertTrue(store.strokes("2026-12-01", "2026-12-31").first().isEmpty())

        val mergeRes = store.merge(oldSnapshot)
        assertEquals(WriteResult.Success(MergeResult(insertedStrokes = 0, insertedEvents = 0)), mergeRes)
        assertTrue(store.strokes("2026-12-01", "2026-12-31").first().isEmpty())
    }

    @Test
    fun futureVersionStrokePreservedInSnapshotAndHiddenFromVisibleQuery() = runBlocking {
        val store = openStore("future-v2.db")
        val rawV2 = RawStroke(
            id = "future-1",
            v = 2,
            date = "2026-12-10",
            tool = 99,
            color = 0xFF123456.toInt(),
            widthU = 100,
            frameWidthUm = 0,
            pointsBlob = byteArrayOf(2, 9, 8, 7),
            deviceId = "dev-future",
            createdAt = 5000L,
        )
        assertEquals(
            WriteResult.Success(MergeResult(insertedStrokes = 1, insertedEvents = 0)),
            store.merge(InkBatch(emptyList(), emptyList(), unknownVersionStrokes = listOf(rawV2))),
        )
        assertTrue(store.strokes("2026-12-01", "2026-12-31").first().isEmpty())

        val snap = store.snapshot()
        assertEquals(1, snap.unknownVersionStrokes.size)
        assertEquals("future-1", snap.unknownVersionStrokes[0].id)
        assertArrayEquals(byteArrayOf(2, 9, 8, 7), snap.unknownVersionStrokes[0].pointsBlob)
    }

    @Test
    fun clockRollbackPreservesSeqOrderAndLastLocalWriteIsMostRecentLocalNotMax() = runBlocking {
        val fakeNow = AtomicLong(1_796_860_800_000L) // 2026-12-10
        val store = openStore("clock-back.db", clock = { fakeNow.get() })
        assertNull(store.lastLocalWrite())

        assertTrue(store.write(draft(id = "s-2026")) is WriteResult.Success)
        assertEquals(1_796_860_800_000L, store.lastLocalWrite())

        // Jump clock back to 1970 (2513 BE)
        val year1970Ms = 86_400_000L
        fakeNow.set(year1970Ms)
        assertTrue(store.write(draft(id = "s-1970")) is WriteResult.Success)

        val visible = store.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(listOf("s-2026", "s-1970"), visible.map { it.id })
        assertTrue(visible[0].seq < visible[1].seq)
        assertEquals(year1970Ms, store.lastLocalWrite())

        // Merging a newer stroke from another device must NOT alter lastLocalWrite
        val remote = InkStroke(
            id = "s-remote-2030",
            date = "2026-12-10",
            tool = InkTool.STYLUS.code,
            color = 0xFF000000.toInt(),
            widthU = 100,
            points = samplePoints(2),
            deviceId = "remote-device",
            createdAt = 1_900_000_000_000L,
        )
        assertTrue(store.merge(InkBatch(listOf(remote), emptyList())) is WriteResult.Success)
        assertEquals(year1970Ms, store.lastLocalWrite())
    }

    @Test
    fun storageFullReturnsStorageFullKeepsPriorRowsAndRecoversOnWrite() = runBlocking {
        val store = openStore("full.db", probeIntervalMs = 60_000L)
        assertTrue(store.write(draft(id = "before-full", points = samplePoints(10))) is WriteResult.Success)

        store.useWriterConnectionInternal { conn ->
            val pages = conn.usePrepared("PRAGMA page_count") { it.step(); it.getText(0).toInt() }
            conn.usePrepared("PRAGMA max_page_count = ${pages + 1}") { it.step() }
        }

        // Write large strokes until SQLite reports code 13 (SQLITE_FULL)
        var hitFull = false
        var committedBeforeFull = 1
        val bigPoints = List(600) { i -> StrokePoint(i * 17, i * 13, 500, i * 5) }
        for (i in 0 until 100) {
            when (val res = store.write(draft(id = "fill-$i", points = bigPoints))) {
                is WriteResult.Success -> committedBeforeFull++
                is WriteResult.StorageFull -> {
                    hitFull = true
                    break
                }
                is WriteResult.Failure -> throw AssertionError("Expected StorageFull, got $res")
            }
        }
        assertTrue("Should have hit SQLITE_FULL", hitFull)
        assertEquals(StoreHealth.StorageFull, store.health.value)

        // All previously committed strokes remain intact
        val existing = store.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(committedBeforeFull, existing.size)
        assertEquals("before-full", existing.first().id)

        // Reclaim space -> write succeeds and health returns to Healthy
        store.useWriterConnectionInternal { conn ->
            conn.usePrepared("PRAGMA max_page_count = 100000") { it.step() }
        }
        assertTrue(store.write(draft(id = "after-space-back")) is WriteResult.Success)
        assertEquals(StoreHealth.Healthy, store.health.value)
        assertEquals(committedBeforeFull + 1, store.strokes("2026-12-01", "2026-12-31").first().size)
    }

    @Test
    fun storageFullAutoRecoversViaPeriodicProbe() = runBlocking {
        val store = openStore("full-probe.db", probeIntervalMs = 150L)
        assertTrue(store.write(draft(id = "s0")) is WriteResult.Success)

        store.useWriterConnectionInternal { conn ->
            val pages = conn.usePrepared("PRAGMA page_count") { it.step(); it.getText(0).toInt() }
            conn.usePrepared("PRAGMA max_page_count = ${pages + 1}") { it.step() }
        }

        val bigPoints = List(600) { i -> StrokePoint(i * 19, i * 11, 500, i * 5) }
        var hitFull = false
        for (i in 0 until 100) {
            if (store.write(draft(id = "p-$i", points = bigPoints)) is WriteResult.StorageFull) {
                hitFull = true
                break
            }
        }
        assertTrue(hitFull)
        assertEquals(StoreHealth.StorageFull, store.health.value)

        // Restore space WITHOUT calling write() — probe should NOT falsely clear while still capped
        delay(500L) // > 3 probe intervals at 150ms
        assertEquals(StoreHealth.StorageFull, store.health.value)

        // No-op duplicate write while StorageFull must NOT clear StorageFull
        assertTrue(store.write(draft(id = "s0")) is WriteResult.Success)
        assertEquals(StoreHealth.StorageFull, store.health.value)

        // Now restore space WITHOUT calling write() — probe should recover health automatically
        store.useWriterConnectionInternal { conn ->
            conn.usePrepared("PRAGMA max_page_count = 100000") { it.step() }
        }

        val deadline = System.currentTimeMillis() + 5_000L
        while (store.health.value != StoreHealth.Healthy && System.currentTimeMillis() < deadline) {
            delay(50L)
        }
        assertEquals(StoreHealth.Healthy, store.health.value)
    }

    @Test
    fun runtimeReadOnlyErrorReturnsFailureDoesNotMoveFileAndRecovers() = runBlocking {
        val dbFile = File(testDir, "readonly-runtime.db")
        val store = openStore("readonly-runtime.db", probeIntervalMs = 60_000L)
        assertTrue(store.write(draft(id = "ok-1")) is WriteResult.Success)

        // Simulate runtime SQLITE_READONLY (code 8)
        store.useWriterConnectionInternal { conn ->
            conn.usePrepared("PRAGMA query_only = ON") { it.step() }
        }

        val res = store.write(draft(id = "fail-ro"))
        assertTrue("Expected Failure, got $res", res is WriteResult.Failure)
        assertEquals(8, (res as WriteResult.Failure).errorCode)
        assertTrue(store.health.value is StoreHealth.Corrupted)
        // Must NOT move or rename file during runtime error
        assertTrue(dbFile.exists())
        val corruptFiles = testDir.listFiles { _, name -> name.contains(".corrupt-") } ?: emptyArray()
        assertEquals(0, corruptFiles.size)

        // Restore writability -> succeeds and health returns to Healthy
        store.useWriterConnectionInternal { conn ->
            conn.usePrepared("PRAGMA query_only = OFF") { it.step() }
        }
        assertTrue(store.write(draft(id = "ok-2")) is WriteResult.Success)
        assertEquals(StoreHealth.Healthy, store.health.value)
    }

    @Test
    fun corruptFileAtOpenIsRenamedWithJournalFreshDbWorksAndPersistsHealthUntilAcknowledged() = runBlocking {
        val dbFile = File(testDir, "corrupt-open.db")
        val journalFile = File(testDir, "corrupt-open.db-journal")
        val junkDbBytes = ByteArray(4096) { ((it * 31) and 0xFF).toByte() }
        val junkJournalBytes = ByteArray(512) { ((it * 17) and 0xFF).toByte() }
        dbFile.writeBytes(junkDbBytes)
        journalFile.writeBytes(junkJournalBytes)

        val fixedClock = 1_796_860_800_123L
        val store1 = openStore("corrupt-open.db", clock = { fixedClock })
        store1.awaitReady()

        val h1 = store1.health.value
        assertTrue("Expected RecoveredFromCorruption, got $h1", h1 is StoreHealth.RecoveredFromCorruption)
        val backupName = (h1 as StoreHealth.RecoveredFromCorruption).backupFileName
        assertTrue(backupName.startsWith("corrupt-open.db.corrupt-"))

        val backupDb = File(testDir, backupName)
        val backupJournal = File(testDir, "$backupName-journal")
        assertTrue(backupDb.exists())
        assertTrue(backupJournal.exists())
        assertArrayEquals(junkDbBytes, backupDb.readBytes())
        assertArrayEquals(junkJournalBytes, backupJournal.readBytes())

        // Fresh DB is writable, and writing does NOT clear RecoveredFromCorruption
        assertTrue(store1.write(draft(id = "fresh-1")) is WriteResult.Success)
        assertEquals(StoreHealth.RecoveredFromCorruption(backupName), store1.health.value)
        store1.close()

        // Reopen: RecoveredFromCorruption persists across app restart
        val store2 = openStore("corrupt-open.db")
        store2.awaitReady()
        assertEquals(StoreHealth.RecoveredFromCorruption(backupName), store2.health.value)
        assertEquals(listOf("fresh-1"), store2.strokes("2026-12-01", "2026-12-31").first().map { it.id })

        // Acknowledge clears recovery notice and persists across next restart
        store2.acknowledgeRecovery()
        assertEquals(StoreHealth.Healthy, store2.health.value)
        store2.close()

        val store3 = openStore("corrupt-open.db")
        store3.awaitReady()
        assertEquals(StoreHealth.Healthy, store3.health.value)
    }

    @Test
    fun newerDatabaseVersionReportsCorruptedWithoutModifyingFile() = runBlocking {
        val dbFile = File(testDir, "newer-ver.db")
        val seedStore = openStore("newer-ver.db")
        assertTrue(seedStore.write(draft(id = "v1-row")) is WriteResult.Success)
        seedStore.close()

        // Bump SQLite user_version to 99 to simulate a DB created by a newer app
        val conn = BundledSQLiteDriver().open(dbFile.absolutePath)
        try {
            conn.prepare("PRAGMA user_version = 99").use { it.step() }
        } finally {
            conn.close()
        }
        val bytesBefore = dbFile.readBytes()

        val olderAppStore = openStore("newer-ver.db")
        olderAppStore.awaitReady()

        assertTrue("Expected Corrupted, got ${olderAppStore.health.value}", olderAppStore.health.value is StoreHealth.Corrupted)
        assertTrue(olderAppStore.write(draft(id = "should-fail")) is WriteResult.Failure)
        // Flow emits empty list when DbState.Unavailable, and snapshot() throws IllegalStateException
        assertTrue(olderAppStore.strokes("2026-12-01", "2026-12-31").first().isEmpty())
        assertThrows(IllegalStateException::class.java) {
            runBlocking { olderAppStore.snapshot() }
        }
        olderAppStore.close()

        // File must be completely unchanged and not renamed
        assertTrue(dbFile.exists())
        assertArrayEquals(bytesBefore, dbFile.readBytes())
        val corruptFiles = testDir.listFiles { _, name -> name.contains(".corrupt-") } ?: emptyArray()
        assertEquals(0, corruptFiles.size)
    }

    @Test
    fun cancellingCallerCoroutineDoesNotCancelInFlightWritesAndPreservesFifoOrder() = runBlocking {
        val store = openStore("fifo-noncancel.db")
        store.awaitReady()

        val count = 15
        val callerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        for (i in 0 until count) {
            // CoroutineStart.UNDISPATCHED executes synchronously up to the first suspension point
            // (after InkStore.write() has already enqueued on the FIFO channel).
            callerScope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    store.write(draft(id = "fifo-$i"))
                } catch (_: CancellationException) {
                    // Caller cancelled (e.g. screen closed/rotated)
                }
            }
        }
        // Cancel immediately with zero sleep — all 15 writes are already enqueued in strict FIFO order
        callerScope.cancel()

        // Wait for all enqueued writes to drain via a subsequent write barrier
        assertTrue(store.write(draft(id = "fifo-barrier")) is WriteResult.Success)

        val visible = store.strokes("2026-12-01", "2026-12-31").first()
        val expectedIds = (0 until count).map { "fifo-$it" } + "fifo-barrier"
        assertEquals(expectedIds, visible.map { it.id })
    }

    @Test
    fun liveStrokesFlowReEmitsAcrossWriteEraseUndoAndMerge() = runBlocking {
        val store = openStore("live-flow.db")
        store.awaitReady()

        val emissions = Channel<List<String>>(Channel.UNLIMITED)
        val collector = launch(Dispatchers.Default) {
            store.strokes("2026-12-01", "2026-12-31").collect { list ->
                emissions.send(list.map { it.id })
            }
        }
        try {
            suspend fun awaitIds(expected: List<String>) {
                withTimeout(5_000L) {
                    while (true) {
                        val next = emissions.receive()
                        if (next == expected) return@withTimeout
                    }
                }
            }

            awaitIds(emptyList())

            assertTrue(store.write(draft(id = "f1")) is WriteResult.Success)
            awaitIds(listOf("f1"))

            val eraseAction = (store.erase(listOf("f1")) as WriteResult.Success).value
            awaitIds(emptyList())

            assertEquals(WriteResult.Success(1), store.undo(eraseAction))
            awaitIds(listOf("f1"))

            val remote = InkStroke(
                id = "f2-merged",
                date = "2026-12-15",
                tool = InkTool.FINGER.code,
                color = 0xFF000000.toInt(),
                widthU = 120,
                points = samplePoints(2),
                deviceId = "remote-dev",
                createdAt = 5000L,
            )
            assertTrue(store.merge(InkBatch(listOf(remote), emptyList())) is WriteResult.Success)
            awaitIds(listOf("f1", "f2-merged"))
        } finally {
            collector.cancel()
        }
    }

    @Test
    fun dateRangeFilteringMatchesExactInclusiveBoundaries() = runBlocking {
        val store = openStore("date-bounds.db")
        assertTrue(store.write(draft(id = "d-nov30", date = "2026-11-30")) is WriteResult.Success)
        assertTrue(store.write(draft(id = "d-dec01", date = "2026-12-01")) is WriteResult.Success)
        assertTrue(store.write(draft(id = "d-dec31", date = "2026-12-31")) is WriteResult.Success)
        assertTrue(store.write(draft(id = "d-jan01", date = "2027-01-01")) is WriteResult.Success)

        val expectedDec = listOf("d-dec01", "d-dec31")
        assertEquals(expectedDec, store.strokes("2026-12-01", "2026-12-31").first().map { it.id })
        assertEquals(expectedDec, store.getVisibleStrokes("2026-12-01", "2026-12-31").map { it.id })
        assertEquals(listOf("d-nov30"), store.getVisibleStrokes("2026-11-30", "2026-11-30").map { it.id })
        assertEquals(listOf("d-jan01"), store.getVisibleStrokes("2027-01-01", "2027-01-01").map { it.id })
    }

    @Test
    fun nonHeaderPageCorruptionDetectedByQuickCheckTriggersRecovery() = runBlocking {
        val dbFile = File(testDir, "midpage-corrupt.db")
        val seed = openStore("midpage-corrupt.db")
        // Write enough strokes so the DB spans multiple 4KB pages
        val bigPoints = List(300) { i -> StrokePoint(i * 17, i * 13, 500, i * 5) }
        for (i in 0 until 25) {
            assertTrue(seed.write(draft(id = "pg-$i", points = bigPoints)) is WriteResult.Success)
        }
        seed.close()
        assertTrue("Expected multi-page DB (> 12KB), got ${dbFile.length()}", dbFile.length() > 12_288L)

        // Keep page 1 (SQLite header, first 4096 bytes) completely intact, corrupt later data pages
        RandomAccessFile(dbFile, "rw").use { raf ->
            raf.seek(4096L)
            val corruptPayload = ByteArray((dbFile.length() - 4096L).toInt()) { 0x5A.toByte() }
            raf.write(corruptPayload)
        }
        val corruptBytes = dbFile.readBytes()

        val recovered = openStore("midpage-corrupt.db", clock = { 1_796_860_900_000L })
        recovered.awaitReady()
        val h = recovered.health.value
        assertTrue("Expected RecoveredFromCorruption via quick_check, got $h", h is StoreHealth.RecoveredFromCorruption)
        val backupFile = File(testDir, (h as StoreHealth.RecoveredFromCorruption).backupFileName)
        assertTrue(backupFile.exists())
        assertArrayEquals(corruptBytes, backupFile.readBytes())
        assertTrue(recovered.write(draft(id = "after-midpage-recovery")) is WriteResult.Success)
    }

    @Test
    fun undoWriteActionIsScopedToWriteActionAcrossEraserAndRemoteErases() = runBlocking {
        val store = openStore("undo-write-scoped.db")

        // Case A: undo(writeAction) after an eraser-tool erase was undone (restored)
        val wA = (store.write(draft(id = "s-a")) as WriteResult.Success).value
        val eA = (store.erase(listOf("s-a")) as WriteResult.Success).value
        assertEquals(WriteResult.Success(1), store.undo(eA))
        assertEquals(listOf("s-a"), store.getVisibleStrokes("2026-12-01", "2026-12-31").map { it.id })
        assertEquals(WriteResult.Success(1), store.undo(wA))
        assertTrue(store.getVisibleStrokes("2026-12-01", "2026-12-31").isEmpty())

        // Case B: undo(writeAction) while a separate eraser-tool erase is active, then eraser-tool erase is undone
        val wB = (store.write(draft(id = "s-b")) as WriteResult.Success).value
        val eB = (store.erase(listOf("s-b")) as WriteResult.Success).value
        // Undoing write while eraser erase is still active MUST record its own erase (not no-op!)
        assertEquals(WriteResult.Success(1), store.undo(wB))
        // Repeated undo(wB) is a no-op
        assertEquals(WriteResult.Success(0), store.undo(wB))
        // Undoing the eraser-tool erase later must NOT resurrect s-b
        assertEquals(WriteResult.Success(1), store.undo(eB))
        assertTrue(store.getVisibleStrokes("2026-12-01", "2026-12-31").isEmpty())

        // Case C: undo(writeAction) alongside a merged remote-device erase
        val wC = (store.write(draft(id = "s-c")) as WriteResult.Success).value
        val remoteErase = InkEvent("rem-ec", 1, InkEvent.KIND_ERASE, targetId = "s-c", actionId = "rem-act", deviceId = "remote-dev", createdAt = 2000L)
        assertTrue(store.merge(InkBatch(emptyList(), listOf(remoteErase))) is WriteResult.Success)
        assertEquals(WriteResult.Success(1), store.undo(wC))
        // Remote device restores its erase -> s-c stays hidden because local undo(wC) is active
        val remoteRestore = InkEvent("rem-rc", 1, InkEvent.KIND_RESTORE, targetId = "rem-ec", actionId = "rem-undo", deviceId = "remote-dev", createdAt = 3000L)
        assertTrue(store.merge(InkBatch(emptyList(), listOf(remoteRestore))) is WriteResult.Success)
        assertTrue(store.getVisibleStrokes("2026-12-01", "2026-12-31").isEmpty())
    }

    @Test
    fun futureVersionEventsIgnoredForVisibilityAndUndoAndPreservedInSnapshot() = runBlocking {
        val store = openStore("future-events.db")
        assertTrue(store.write(draft(id = "s1")) is WriteResult.Success)
        assertTrue(store.write(draft(id = "s2")) is WriteResult.Success)
        val eraseS2 = (store.erase(listOf("s2")) as WriteResult.Success).value
        val v1EraseId = store.snapshot().events.single().id

        val v2EraseS1 = InkEvent("ev2-erase", v = 2, kind = InkEvent.KIND_ERASE, targetId = "s1", actionId = "act-v2", deviceId = "dev-future", createdAt = 5000L)
        val v2RestoreS2 = InkEvent("ev2-restore", v = 2, kind = InkEvent.KIND_RESTORE, targetId = v1EraseId, actionId = "act-v2-r", deviceId = "dev-future", createdAt = 5100L)
        val v2Unknown = InkEvent("ev2-unk", v = 2, kind = 99, targetId = "s1", actionId = "act-v2-u", deviceId = "dev-future", createdAt = 5200L)

        assertEquals(
            WriteResult.Success(MergeResult(insertedStrokes = 0, insertedEvents = 3)),
            store.merge(InkBatch(emptyList(), listOf(v2EraseS1, v2RestoreS2, v2Unknown))),
        )

        // s1 stays visible, s2 stays hidden
        assertEquals(listOf("s1"), store.strokes("2026-12-01", "2026-12-31").first().map { it.id })
        // Undoing the v2 erase action adds 0 events; undoing v1 eraseS2 still restores s2
        assertEquals(WriteResult.Success(0), store.undo(InkAction.Erase(actionId = "act-v2", erasedStrokeIds = listOf("s1"))))
        assertEquals(WriteResult.Success(1), store.undo(eraseS2))
        assertEquals(listOf("s1", "s2"), store.getVisibleStrokes("2026-12-01", "2026-12-31").map { it.id })

        // All v2 events are preserved in snapshot()
        val snapEventIds = store.snapshot().events.map { it.id }.toSet()
        assertTrue(snapEventIds.containsAll(listOf("ev2-erase", "ev2-restore", "ev2-unk")))
    }

    @Test
    fun writeStrokeWithForeignDeviceIdDoesNotOverwriteLastLocalWrite() = runBlocking {
        val fakeNow = AtomicLong(1_700_000_000_000L)
        val store = openStore("foreign-write.db", clock = { fakeNow.get() })
        assertTrue(store.write(draft(id = "local-1")) is WriteResult.Success)
        assertEquals(1_700_000_000_000L, store.lastLocalWrite())

        val foreign = InkStroke(
            id = "foreign-1",
            date = "2026-12-10",
            tool = InkTool.STYLUS.code,
            color = 0xFF000000.toInt(),
            widthU = 120,
            points = samplePoints(2),
            deviceId = "some-other-device",
            createdAt = 1_999_999_999_999L,
        )
        assertTrue(store.write(foreign) is WriteResult.Success)
        assertEquals(1_700_000_000_000L, store.lastLocalWrite())
    }

    @Test
    fun clearAllDeletesStrokesEventsAndLastLocalWritePreservesDeviceIdAndAllowsReimport() = runBlocking {
        val fakeNow = AtomicLong(1_750_000_000_000L)
        val store = openStore("clear-all.db", clock = { fakeNow.get() })
        val devId = store.deviceId()

        assertTrue(store.write(draft(id = "keep-1", points = samplePoints(5, seed = 1))) is WriteResult.Success)
        assertTrue(store.write(draft(id = "erased-1", points = samplePoints(5, seed = 2))) is WriteResult.Success)
        assertTrue(store.erase(listOf("erased-1")) is WriteResult.Success)
        assertEquals(1_750_000_000_000L, store.lastLocalWrite())

        val backupBeforeReset = store.snapshot()
        assertEquals(2, backupBeforeReset.strokes.size)
        assertEquals(1, backupBeforeReset.events.size)

        assertEquals(WriteResult.Success(Unit), store.clearAll())

        assertTrue(store.strokes("2026-12-01", "2026-12-31").first().isEmpty())
        val afterClear = store.snapshot()
        assertTrue(afterClear.strokes.isEmpty())
        assertTrue(afterClear.events.isEmpty())
        assertTrue(afterClear.unknownVersionStrokes.isEmpty())
        assertNull(store.lastLocalWrite())
        assertEquals(devId, store.deviceId())

        // นำเข้าไฟล์สำรองที่เคยส่งออกไว้ก่อนล้าง ลายมือที่แสดงต้องกลับมาครบ
        val mergeRes = store.merge(backupBeforeReset)
        assertEquals(WriteResult.Success(MergeResult(insertedStrokes = 2, insertedEvents = 1)), mergeRes)
        assertEquals(listOf("keep-1"), store.strokes("2026-12-01", "2026-12-31").first().map { it.id })
    }

    @Test
    fun writeAndEraseMultiplePagesPreservesPageIndexAndIsolation() = runBlocking {
        val store = openStore("multipage.db")
        assertTrue(store.write(draft(id = "p0").copy(page = 0)) is WriteResult.Success)
        assertTrue(store.write(draft(id = "p1").copy(page = 1)) is WriteResult.Success)
        assertTrue(store.write(draft(id = "p9").copy(page = 9)) is WriteResult.Success)

        val all = store.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(listOf("p0" to 0, "p1" to 1, "p9" to 9), all.map { it.id to it.page })

        assertTrue(store.erase(listOf("p1")) is WriteResult.Success)
        val afterErase = store.strokes("2026-12-01", "2026-12-31").first()
        assertEquals(listOf("p0" to 0, "p9" to 9), afterErase.map { it.id to it.page })
    }

    @Test
    fun stickerLifecycleSkipStopRemindUndoAndPersistenceAcrossReopen() = runBlocking {
        val dbName = "stickers-lifecycle.db"
        val store = openStore(dbName)

        val bill = (store.addSticker(
            StickerDraft(
                id = "st-bill",
                type = StickerType.ELECTRIC_BILL,
                anchorDate = "2027-01-05",
                recurrence = StickerRecurrence.MONTHLY,
                remind = true,
            ),
        ) as WriteResult.Success).value

        val eom = (store.addSticker(
            StickerDraft(
                id = "st-eom",
                type = StickerType.WATER_BILL,
                anchorDate = "2027-01-31",
                recurrence = StickerRecurrence.MONTHLY,
                remind = false,
            ),
        ) as WriteResult.Success).value

        // Skip Feb 5 (and verify duplicate skip inserts 0 rows)
        assertEquals(
            WriteResult.Success(1),
            store.skipStickerDate(listOf(bill.id), "2027-02-05", actionId = "act-skip-feb"),
        )
        assertEquals(
            WriteResult.Success(0),
            store.skipStickerDate(listOf(bill.id), "2027-02-05", actionId = "act-skip-feb-dup"),
        )

        // Stop from Apr 5 (and verify duplicate stop on same date inserts 0 rows)
        assertEquals(
            WriteResult.Success(1),
            store.stopStickerFromDate(listOf(bill.id), "2027-04-05", actionId = "act-stop-apr"),
        )
        assertEquals(
            WriteResult.Success(0),
            store.stopStickerFromDate(listOf(bill.id), "2027-04-05", actionId = "act-stop-apr-dup"),
        )

        val beforeUndo = store.stickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 5, 31)).first()
        val billDatesBeforeUndo = beforeUndo.filterValues { list ->
            list.any { it.type == StickerType.ELECTRIC_BILL }
        }.keys.toList()
        assertEquals(
            listOf(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 3, 5)),
            billDatesBeforeUndo,
        )

        // Undo stop_from -> Apr & May return; repeating undo inserts 0 rows
        assertEquals(WriteResult.Success(1), store.undoStickerAction("act-stop-apr"))
        assertEquals(WriteResult.Success(0), store.undoStickerAction("act-stop-apr"))

        // Toggle remind on default=true rule: true -> false (1 row) -> false again (0 rows) -> true (1 restore) -> true again (0 rows)
        assertEquals(WriteResult.Success(1), store.setStickerRemind(listOf(bill.id), enabled = false))
        assertEquals(WriteResult.Success(0), store.setStickerRemind(listOf(bill.id), enabled = false))
        assertFalse(
            store.getStickers(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 5))
                .getValue(LocalDate.of(2027, 1, 5)).single().isRemindEnabled,
        )
        assertEquals(WriteResult.Success(1), store.setStickerRemind(listOf(bill.id), enabled = true))
        assertEquals(WriteResult.Success(0), store.setStickerRemind(listOf(bill.id), enabled = true))
        assertTrue(
            store.getStickers(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 5))
                .getValue(LocalDate.of(2027, 1, 5)).single().isRemindEnabled,
        )

        // Toggle remind on default=false rule: false -> false (0) -> true (1) -> true (0) -> false (1 restore)
        assertEquals(WriteResult.Success(0), store.setStickerRemind(listOf(eom.id), enabled = false))
        assertEquals(WriteResult.Success(1), store.setStickerRemind(listOf(eom.id), enabled = true))
        assertEquals(WriteResult.Success(0), store.setStickerRemind(listOf(eom.id), enabled = true))
        assertTrue(
            store.getStickers(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 2, 28))
                .getValue(LocalDate.of(2027, 2, 28)).single().isRemindEnabled,
        )
        assertEquals(WriteResult.Success(1), store.setStickerRemind(listOf(eom.id), enabled = false))
        assertFalse(
            store.getStickers(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 2, 28))
                .getValue(LocalDate.of(2027, 2, 28)).single().isRemindEnabled,
        )

        store.close()
        openStores.remove(store)

        val reopened = openStore(dbName)
        val afterReopen = reopened.stickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30)).first()
        val billDates = afterReopen.filterValues { list ->
            list.any { it.type == StickerType.ELECTRIC_BILL }
        }.keys.toList()
        assertEquals(
            listOf(
                LocalDate.of(2027, 1, 5),
                LocalDate.of(2027, 3, 5),
                LocalDate.of(2027, 4, 5),
            ),
            billDates,
        )
        val eomDates = afterReopen.filterValues { list ->
            list.any { it.type == StickerType.WATER_BILL }
        }.keys.toList()
        assertEquals(
            listOf(
                LocalDate.of(2027, 1, 31),
                LocalDate.of(2027, 2, 28),
                LocalDate.of(2027, 3, 31),
                LocalDate.of(2027, 4, 30),
            ),
            eomDates,
        )
    }

    @Test
    fun oldBackupMergeDoesNotResurrectStoppedStickerfutureVersionsPreservedAndClearAllWipesStickers() = runBlocking {
        val store = openStore("stickers-merge-clear.db")
        val devId = store.deviceId()

        assertTrue(store.write(draft(id = "s-keep")) is WriteResult.Success)
        val rule = (store.addSticker(
            StickerDraft(
                id = "r-alms",
                type = StickerType.ALMS,
                anchorDate = "2027-01-10",
                recurrence = StickerRecurrence.MONTHLY,
            ),
        ) as WriteResult.Success).value

        // Old backup snapshot taken before user deleted the sticker series
        val oldSnapshot = store.snapshot()
        assertEquals(1, oldSnapshot.stickerRules.size)
        assertEquals(0, oldSnapshot.stickerEvents.size)

        // User stops the series from anchorDate -> completely hidden
        assertEquals(
            WriteResult.Success(1),
            store.stopStickerFromDate(listOf(rule.id), "2027-01-10", actionId = "act-stop-all"),
        )
        assertTrue(store.getStickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)).isEmpty())

        // Importing the old backup must NOT resurrect r-alms
        val reimportOld = store.merge(oldSnapshot)
        assertEquals(
            WriteResult.Success(
                MergeResult(
                    insertedStrokes = 0,
                    insertedEvents = 0,
                    insertedStickerRules = 0,
                    insertedStickerEvents = 0,
                ),
            ),
            reimportOld,
        )
        assertTrue(store.getStickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)).isEmpty())

        // Future v2 sticker rule & event are preserved in snapshot() and hidden from queries
        val rawV2 = RawStickerRule(
            id = "raw-st-v2",
            v = 2,
            stickerType = "future_sticker_v2",
            anchorDate = "2027-01-15",
            recurrence = 9,
            remind = 1,
            deviceId = "dev-future",
            createdAt = 5000L,
        )
        val eventV2 = StickerEvent(
            id = "ev-st-v2",
            v = 2,
            ruleId = rule.id,
            kind = 99,
            targetId = rule.id,
            effectiveDate = null,
            actionId = "act-v2",
            deviceId = "dev-future",
            createdAt = 5100L,
        )
        val activeMed = (store.addSticker(
            StickerDraft(
                id = "r-med",
                type = StickerType.MEDICINE,
                anchorDate = "2027-01-20",
                recurrence = StickerRecurrence.NONE,
            ),
        ) as WriteResult.Success).value
        assertEquals(
            WriteResult.Success(
                MergeResult(
                    insertedStrokes = 0,
                    insertedEvents = 0,
                    insertedStickerRules = 1,
                    insertedStickerEvents = 1,
                ),
            ),
            store.merge(
                InkBatch(
                    strokes = emptyList(),
                    events = emptyList(),
                    unknownVersionStickerRules = listOf(rawV2),
                    stickerEvents = listOf(eventV2),
                ),
            ),
        )

        val fullSnap = store.snapshot()
        assertEquals(listOf(rawV2.copy(seq = fullSnap.unknownVersionStickerRules.single().seq)), fullSnap.unknownVersionStickerRules)
        assertTrue(fullSnap.stickerEvents.any { it.id == "ev-st-v2" })
        assertEquals(
            setOf(LocalDate.of(2027, 1, 20)),
            store.getStickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31)).keys,
        )

        // clearAll wipes strokes + ink_events + sticker_rules + sticker_events + lastLocalWrite in one tx
        assertEquals(WriteResult.Success(Unit), store.clearAll())
        val clearedSnap = store.snapshot()
        assertTrue(clearedSnap.strokes.isEmpty())
        assertTrue(clearedSnap.events.isEmpty())
        assertTrue(clearedSnap.stickerRules.isEmpty())
        assertTrue(clearedSnap.stickerEvents.isEmpty())
        assertTrue(clearedSnap.unknownVersionStickerRules.isEmpty())
        assertFalse(clearedSnap.hasStickerPayload)
        assertNull(store.lastLocalWrite())
        assertEquals(devId, store.deviceId())

        // Re-importing fullSnap restores active stroke & activeMed while keeping stopped r-alms hidden
        assertTrue(store.merge(fullSnap) is WriteResult.Success)
        assertEquals(listOf("s-keep"), store.getVisibleStrokes("2026-12-01", "2026-12-31").map { it.id })
        val restoredStickers = store.getStickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31))
        assertEquals(setOf(LocalDate.of(2027, 1, 20)), restoredStickers.keys)
        assertEquals(listOf(activeMed.id), restoredStickers.getValue(LocalDate.of(2027, 1, 20)).single().backingRuleIds)
    }
}
