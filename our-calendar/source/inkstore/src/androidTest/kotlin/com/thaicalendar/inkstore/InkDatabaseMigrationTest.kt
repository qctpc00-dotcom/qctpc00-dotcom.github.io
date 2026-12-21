package com.thaicalendar.inkstore

import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StrokePoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class InkDatabaseMigrationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var testDir: File

    @Before
    fun setUp() {
        testDir = File(context.cacheDir, "migration-test-${UUID.randomUUID()}")
        testDir.mkdirs()
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    @Test
    fun migrateVersion1To3PreservesStrokesAndSupportsStickers() = runBlocking {
        val dbFile = File(testDir, "migration-v1-to-v3.db")
        val helper = MigrationTestHelper(
            instrumentation = instrumentation,
            file = dbFile,
            driver = BundledSQLiteDriver(),
            databaseClass = InkDatabase::class,
        )

        val connection = helper.createDatabase(version = 1)
        connection.use { conn ->
            conn.prepare(
                """
                INSERT INTO strokes (id, v, date, tool, color, widthU, frameWidthUm, points, author, deviceId, createdAt)
                VALUES ('mig-s1', 1, '2026-12-10', 2, -16777216, 120, 35000, X'010000D00F00', NULL, 'dev-mig', 1796860800000)
                """,
            ).use { it.step() }
        }

        // Open the schema-1 database with the real v3 InkStore (runs 1 -> 2 -> 3)
        val store = InkStore(context = context, dbFile = dbFile)
        try {
            store.awaitReady()
            assertEquals(StoreHealth.Healthy, store.health.value)
            val strokes = store.strokes("2026-12-01", "2026-12-31").first()
            assertEquals(1, strokes.size)
            assertEquals("mig-s1", strokes[0].id)
            assertEquals(0, strokes[0].page)
            assertEquals(1, strokes[0].points.size)
            assertEquals(1000, strokes[0].points[0].p)
            assertTrue(store.deviceId().isNotBlank())

            val writeRes = store.write(
                StrokeDraft(
                    id = "mig-s2",
                    date = "2026-12-10",
                    page = 2,
                    tool = InkTool.STYLUS,
                    color = -16777216,
                    widthU = 120,
                    points = listOf(StrokePoint(500, 500, 500, 0)),
                ),
            )
            assertTrue(writeRes is WriteResult.Success)

            val stickerRes = store.addSticker(
                StickerDraft(
                    id = "mig-st1",
                    type = StickerType.ELECTRIC_BILL,
                    anchorDate = "2026-12-05",
                    recurrence = StickerRecurrence.MONTHLY,
                ),
            )
            assertTrue(stickerRes is WriteResult.Success)
        } finally {
            store.close()
        }

        // Reopen to prove migrated v3 schema & sticker rows survive close/reopen
        val reopened = InkStore(context = context, dbFile = dbFile)
        try {
            val afterStrokes = reopened.strokes("2026-12-01", "2026-12-31").first()
            assertEquals(listOf("mig-s1" to 0, "mig-s2" to 2), afterStrokes.map { it.id to it.page })

            val stickers = reopened.stickers(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2027, 1, 31),
            ).first()
            assertEquals(
                listOf(LocalDate.of(2026, 12, 5), LocalDate.of(2027, 1, 5)),
                stickers.keys.toList(),
            )
        } finally {
            reopened.close()
        }
    }

    @Test
    fun migrateVersion2To3PreservesMultiPageStrokesEventsAndSupportsStickers() = runBlocking {
        val dbFile = File(testDir, "migration-v2-to-v3.db")
        val helper = MigrationTestHelper(
            instrumentation = instrumentation,
            file = dbFile,
            driver = BundledSQLiteDriver(),
            databaseClass = InkDatabase::class,
        )

        helper.createDatabase(version = 2).use { conn ->
            conn.prepare(
                """
                INSERT INTO strokes (id, v, date, page, tool, color, widthU, frameWidthUm, points, author, deviceId, createdAt)
                VALUES
                  ('v2-keep-p3', 1, '2026-12-15', 3, 2, -16777216, 120, 35000, X'010000D00F00', NULL, 'dev-v2', 1796860800000),
                  ('v2-erased-p0', 1, '2026-12-15', 0, 2, -16777216, 120, 35000, X'010000D00F00', NULL, 'dev-v2', 1796860801000)
                """,
            ).use { it.step() }
            conn.prepare(
                """
                INSERT INTO ink_events (id, v, kind, targetId, actionId, author, deviceId, createdAt)
                VALUES ('v2-ev1', 1, 1, 'v2-erased-p0', 'v2-act1', NULL, 'dev-v2', 1796860802000)
                """,
            ).use { it.step() }
        }

        // Validate schema migration 2 -> 3 explicitly via MigrationTestHelper
        helper.runMigrationsAndValidate(
            version = 3,
            migrations = listOf(InkDatabase.MIGRATION_2_3),
        ).close()

        val store = InkStore(context = context, dbFile = dbFile)
        try {
            store.awaitReady()
            assertEquals(StoreHealth.Healthy, store.health.value)

            val visible = store.strokes("2026-12-01", "2026-12-31").first()
            assertEquals(listOf("v2-keep-p3" to 3), visible.map { it.id to it.page })

            val addRes = store.addSticker(
                StickerDraft(
                    id = "v3-doc",
                    type = StickerType.DOCTOR,
                    anchorDate = "2027-01-31",
                    recurrence = StickerRecurrence.MONTHLY,
                ),
            )
            assertTrue(addRes is WriteResult.Success)
            assertEquals(
                WriteResult.Success(1),
                store.skipStickerDate(listOf("v3-doc"), "2027-02-28", actionId = "skip-feb"),
            )
        } finally {
            store.close()
        }

        val reopened = InkStore(context = context, dbFile = dbFile)
        try {
            val map = reopened.getStickers(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30))
            assertEquals(
                listOf(
                    LocalDate.of(2027, 1, 31),
                    LocalDate.of(2027, 3, 31),
                    LocalDate.of(2027, 4, 30),
                ),
                map.keys.toList(),
            )
            assertEquals(
                listOf("v2-keep-p3" to 3),
                reopened.getVisibleStrokes("2026-12-01", "2026-12-31").map { it.id to it.page },
            )
        } finally {
            reopened.close()
        }
    }

    @Test
    fun migrateVersion3To4PreservesAllTablesAndSupportsCustomStickers() = runBlocking {
        val dbFile = File(testDir, "migration-v3-to-v4.db")
        val helper = MigrationTestHelper(
            instrumentation = instrumentation,
            file = dbFile,
            driver = BundledSQLiteDriver(),
            databaseClass = InkDatabase::class,
        )

        helper.createDatabase(version = 3).use { conn ->
            conn.prepare(
                """
                INSERT INTO strokes (id, v, date, page, tool, color, widthU, frameWidthUm, points, author, deviceId, createdAt)
                VALUES ('v3-s1', 1, '2026-12-18', 0, 2, -16777216, 120, 35000, X'010000D00F00', NULL, 'dev-v3', 1796860800000)
                """,
            ).use { it.step() }
            conn.prepare(
                """
                INSERT INTO sticker_rules (id, v, stickerType, anchorDate, recurrence, remind, author, deviceId, createdAt)
                VALUES ('v3-r1', 1, 'doctor', '2026-12-20', 0, 1, NULL, 'dev-v3', 1796860801000)
                """,
            ).use { it.step() }
        }

        // Validate explicit 3 -> 4 migration against exported 4.json schema
        helper.runMigrationsAndValidate(
            version = 4,
            migrations = listOf(InkDatabase.MIGRATION_3_4),
        ).close()

        val customId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"
        val store = InkStore(context = context, dbFile = dbFile)
        try {
            store.awaitReady()
            assertEquals(StoreHealth.Healthy, store.health.value)

            val strokes = store.getVisibleStrokes("2026-12-01", "2026-12-31")
            assertEquals(listOf("v3-s1"), strokes.map { it.id })

            val addCustom = store.addCustomSticker(
                CustomStickerDraft(
                    id = customId,
                    label = "นัดกายภาพ",
                    iconKey = "heart",
                    colorKey = "pink",
                ),
            )
            assertTrue(addCustom is WriteResult.Success)
            val placeCustom = store.addCustomStickerPlacement(
                customStickerId = customId,
                anchorDate = "2026-12-20",
                recurrence = StickerRecurrence.NONE,
                remind = true,
            )
            assertTrue(placeCustom is WriteResult.Success)

            // Soft-delete must hide from library while keeping historical placement rendered
            assertEquals(WriteResult.Success(true), store.deleteCustomSticker(customId))
            assertTrue(store.observeLibraryCustomStickers().first().isEmpty())

            val resolved = store.getStickers(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20))
            val dayList = resolved[LocalDate.of(2026, 12, 20)].orEmpty()
            assertEquals(listOf("doctor", "custom:$customId"), dayList.map { it.stickerTypeId })
            assertEquals("นัดกายภาพ", dayList[1].labelThai)

            assertEquals(WriteResult.Success(Unit), store.clearAll())
            assertTrue(store.snapshot().customStickers.isEmpty())
        } finally {
            store.close()
        }
    }
}
