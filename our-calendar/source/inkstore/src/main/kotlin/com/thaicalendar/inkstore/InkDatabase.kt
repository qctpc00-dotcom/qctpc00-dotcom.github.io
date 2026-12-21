package com.thaicalendar.inkstore

import androidx.room3.ColumnInfo
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Entity(
    tableName = "strokes",
    indices = [
        Index(value = ["id"], unique = true),
        Index(value = ["date"]),
    ],
)
data class StrokeEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0L,
    val id: String,
    val v: Int,
    val date: String,
    @ColumnInfo(defaultValue = "0") val page: Int = 0,
    val tool: Int,
    val color: Int,
    val widthU: Int,
    val frameWidthUm: Int,
    val points: ByteArray,
    val author: String?,
    val deviceId: String,
    val createdAt: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StrokeEntity) return false
        return seq == other.seq &&
            id == other.id &&
            v == other.v &&
            date == other.date &&
            page == other.page &&
            tool == other.tool &&
            color == other.color &&
            widthU == other.widthU &&
            frameWidthUm == other.frameWidthUm &&
            points.contentEquals(other.points) &&
            author == other.author &&
            deviceId == other.deviceId &&
            createdAt == other.createdAt
    }

    override fun hashCode(): Int {
        var result = seq.hashCode()
        result = 31 * result + id.hashCode()
        result = 31 * result + v
        result = 31 * result + date.hashCode()
        result = 31 * result + page
        result = 31 * result + tool
        result = 31 * result + color
        result = 31 * result + widthU
        result = 31 * result + frameWidthUm
        result = 31 * result + points.contentHashCode()
        result = 31 * result + (author?.hashCode() ?: 0)
        result = 31 * result + deviceId.hashCode()
        result = 31 * result + createdAt.hashCode()
        return result
    }
}

@Entity(
    tableName = "ink_events",
    indices = [
        Index(value = ["id"], unique = true),
        Index(value = ["targetId"]),
        Index(value = ["actionId"]),
    ],
)
data class InkEventEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0L,
    val id: String,
    val v: Int,
    val kind: Int,
    val targetId: String,
    val actionId: String,
    val author: String?,
    val deviceId: String,
    val createdAt: Long,
)

@Entity(tableName = "ink_meta")
data class InkMetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(
    tableName = "sticker_rules",
    indices = [
        Index(value = ["id"], unique = true),
        Index(value = ["anchorDate"]),
    ],
)
data class StickerRuleEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0L,
    val id: String,
    val v: Int,
    val stickerType: String,
    val anchorDate: String,
    val recurrence: Int,
    val remind: Int,
    val author: String?,
    val deviceId: String,
    val createdAt: Long,
)

@Entity(
    tableName = "sticker_events",
    indices = [
        Index(value = ["id"], unique = true),
        Index(value = ["ruleId"]),
        Index(value = ["targetId"]),
        Index(value = ["actionId"]),
    ],
)
data class StickerEventEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0L,
    val id: String,
    val v: Int,
    val ruleId: String,
    val kind: Int,
    val targetId: String,
    val effectiveDate: String?,
    val actionId: String,
    val author: String?,
    val deviceId: String,
    val createdAt: Long,
)

@Entity(
    tableName = "custom_stickers",
    indices = [
        Index(value = ["id"], unique = true),
    ],
)
data class CustomStickerEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0L,
    val id: String,
    val v: Int,
    val label: String,
    val iconKey: String,
    val colorKey: String,
    val deletedAt: Long?,
    val author: String?,
    val deviceId: String,
    val createdAt: Long,
)

@Database(
    entities = [
        StrokeEntity::class,
        InkEventEntity::class,
        InkMetaEntity::class,
        StickerRuleEntity::class,
        StickerEventEntity::class,
        CustomStickerEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class InkDatabase : RoomDatabase() {
    abstract fun inkDao(): InkDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL("ALTER TABLE strokes ADD COLUMN page INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sticker_rules` (`seq` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `id` TEXT NOT NULL, `v` INTEGER NOT NULL, `stickerType` TEXT NOT NULL, `anchorDate` TEXT NOT NULL, `recurrence` INTEGER NOT NULL, `remind` INTEGER NOT NULL, `author` TEXT, `deviceId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_sticker_rules_id` ON `sticker_rules` (`id`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sticker_rules_anchorDate` ON `sticker_rules` (`anchorDate`)",
                )
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sticker_events` (`seq` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `id` TEXT NOT NULL, `v` INTEGER NOT NULL, `ruleId` TEXT NOT NULL, `kind` INTEGER NOT NULL, `targetId` TEXT NOT NULL, `effectiveDate` TEXT, `actionId` TEXT NOT NULL, `author` TEXT, `deviceId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_sticker_events_id` ON `sticker_events` (`id`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sticker_events_ruleId` ON `sticker_events` (`ruleId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sticker_events_targetId` ON `sticker_events` (`targetId`)",
                )
                connection.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_sticker_events_actionId` ON `sticker_events` (`actionId`)",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `custom_stickers` (`seq` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `id` TEXT NOT NULL, `v` INTEGER NOT NULL, `label` TEXT NOT NULL, `iconKey` TEXT NOT NULL, `colorKey` TEXT NOT NULL, `deletedAt` INTEGER, `author` TEXT, `deviceId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                )
                connection.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_custom_stickers_id` ON `custom_stickers` (`id`)",
                )
            }
        }
    }
}
