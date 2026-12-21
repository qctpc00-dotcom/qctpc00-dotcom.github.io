package com.thaicalendar.inkstore

import androidx.sqlite.SQLiteException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InkStoreHelpersTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sqliteEx(msg: String?): SQLiteException = object : SQLiteException() {
        override val message: String? = msg
    }

    @Test
    fun extractSqliteErrorCodeHandlesBaseExtendedNestedAndNonSqlite() {
        assertEquals(8, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 8, message: readonly")))
        assertEquals(10, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 10, message: disk I/O error")))
        assertEquals(11, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 11, message: database disk image is malformed")))
        assertEquals(13, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 13, message: database or disk is full")))
        assertEquals(14, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 14, message: unable to open database file")))
        assertEquals(26, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 26, message: file is not a database")))

        // Extended SQLite error codes masked with 0xFF:
        // 266 = SQLITE_IOERR_READ (10 | (1 << 8)) -> 10
        assertEquals(10, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 266, message: ioerr read")))
        // 525 = 13 | (2 << 8) -> 13
        assertEquals(13, InkStore.extractSqliteErrorCode(sqliteEx("Error code: 525, message: full extended")))

        // Nested cause wrapping SQLiteException
        val wrapped = RuntimeException("outer", IllegalStateException("mid", sqliteEx("Error code: 13, message: full")))
        assertEquals(13, InkStore.extractSqliteErrorCode(wrapped))

        // Non-SQLite exception or SQLiteException without Error code pattern
        assertNull(InkStore.extractSqliteErrorCode(IllegalStateException("Error code: 13")))
        assertNull(InkStore.extractSqliteErrorCode(sqliteEx("no numeric error code here")))
        assertNull(InkStore.extractSqliteErrorCode(sqliteEx(null)))
    }

    @Test
    fun renameCorruptFilesPreservesBytesCompanionsAndAvoidsTimestampCollisions() {
        val dir = tempFolder.newFolder("corrupt-rename")
        val fixedTs = 1_796_860_800_123L // 2026-12-10T00:00:00.123Z

        val db1 = File(dir, "ink.db")
        val journal1 = File(dir, "ink.db-journal")
        val bytes1 = byteArrayOf(1, 2, 3, 4)
        val journalBytes1 = byteArrayOf(5, 6, 7)
        db1.writeBytes(bytes1)
        journal1.writeBytes(journalBytes1)

        val name1 = InkStore.renameCorruptFiles(db1, fixedTs)
        assertEquals("ink.db.corrupt-20261210-000000-123", name1)
        assertFalse(db1.exists())
        assertFalse(journal1.exists())
        assertArrayEquals(bytes1, File(dir, name1).readBytes())
        assertArrayEquals(journalBytes1, File(dir, "$name1-journal").readBytes())

        // Second rename at the exact same millisecond gets -1 suffix without overwriting first backup
        val bytes2 = byteArrayOf(9, 8, 7, 6)
        val walBytes2 = byteArrayOf(11, 12)
        db1.writeBytes(bytes2)
        File(dir, "ink.db-wal").writeBytes(walBytes2)

        val name2 = InkStore.renameCorruptFiles(db1, fixedTs)
        assertEquals("ink.db.corrupt-20261210-000000-123-1", name2)
        assertArrayEquals(bytes1, File(dir, name1).readBytes())
        assertArrayEquals(bytes2, File(dir, name2).readBytes())
        assertArrayEquals(walBytes2, File(dir, "$name2-wal").readBytes())

        // Third rename at the exact same millisecond gets -2 suffix
        db1.writeBytes(byteArrayOf(42))
        val name3 = InkStore.renameCorruptFiles(db1, fixedTs)
        assertEquals("ink.db.corrupt-20261210-000000-123-2", name3)
        assertArrayEquals(byteArrayOf(42), File(dir, name3).readBytes())
    }
}
