package com.thaicalendar.inkstore

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.thaicalendar.ink.InkFormat
import kotlinx.coroutines.flow.Flow

@Dao
interface InkDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStroke(stroke: StrokeEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvent(event: InkEventEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMetaIfAbsent(meta: InkMetaEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(meta: InkMetaEntity)

    @Query("DELETE FROM ink_meta WHERE key = :key")
    suspend fun deleteMeta(key: String)

    @Query("DELETE FROM strokes")
    suspend fun deleteAllStrokes(): Int

    @Query("DELETE FROM ink_events")
    suspend fun deleteAllEvents(): Int

    @Query("SELECT value FROM ink_meta WHERE key = :key LIMIT 1")
    suspend fun getMeta(key: String): String?

    @Query(
        """
        SELECT s.* FROM strokes s
        WHERE s.date >= :startDate AND s.date <= :endDate
          AND s.v <= :maxVersion
          AND NOT EXISTS (
            SELECT 1 FROM ink_events e
            WHERE e.v <= :maxVersion
              AND e.kind = 1
              AND e.targetId = s.id
              AND NOT EXISTS (
                SELECT 1 FROM ink_events r
                WHERE r.v <= :maxVersion
                  AND r.kind = 2
                  AND r.targetId = e.id
              )
          )
        ORDER BY s.seq ASC
        """,
    )
    fun observeVisibleStrokes(
        startDate: String,
        endDate: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): Flow<List<StrokeEntity>>

    @Query(
        """
        SELECT s.* FROM strokes s
        WHERE s.date >= :startDate AND s.date <= :endDate
          AND s.v <= :maxVersion
          AND NOT EXISTS (
            SELECT 1 FROM ink_events e
            WHERE e.v <= :maxVersion
              AND e.kind = 1
              AND e.targetId = s.id
              AND NOT EXISTS (
                SELECT 1 FROM ink_events r
                WHERE r.v <= :maxVersion
                  AND r.kind = 2
                  AND r.targetId = e.id
              )
          )
        ORDER BY s.seq ASC
        """,
    )
    suspend fun getVisibleStrokes(
        startDate: String,
        endDate: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<StrokeEntity>

    @Query("SELECT * FROM strokes ORDER BY seq ASC")
    suspend fun getAllStrokes(): List<StrokeEntity>

    @Query("SELECT * FROM ink_events ORDER BY seq ASC")
    suspend fun getAllEvents(): List<InkEventEntity>

    @Query(
        """
        SELECT e.* FROM ink_events e
        WHERE e.v <= :maxVersion
          AND e.kind = 1
          AND e.actionId = :actionId
          AND NOT EXISTS (
            SELECT 1 FROM ink_events r
            WHERE r.v <= :maxVersion
              AND r.kind = 2
              AND r.targetId = e.id
          )
        ORDER BY e.seq ASC
        """,
    )
    suspend fun getActiveErasesForAction(
        actionId: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<InkEventEntity>

    @Query(
        """
        SELECT EXISTS(
          SELECT 1 FROM ink_events e
          WHERE e.v <= :maxVersion
            AND e.kind = 1
            AND e.targetId = :targetId
            AND e.actionId = :actionId
            AND e.deviceId = :deviceId
            AND NOT EXISTS (
              SELECT 1 FROM ink_events r
              WHERE r.v <= :maxVersion
                AND r.kind = 2
                AND r.targetId = e.id
            )
        )
        """,
    )
    suspend fun hasActiveEraseForTargetAndActionByDevice(
        targetId: String,
        actionId: String,
        deviceId: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStickerRule(rule: StickerRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStickerEvent(event: StickerEventEntity): Long

    @Query("DELETE FROM sticker_rules")
    suspend fun deleteAllStickerRules(): Int

    @Query("DELETE FROM sticker_events")
    suspend fun deleteAllStickerEvents(): Int

    @Query("SELECT * FROM sticker_rules ORDER BY seq ASC")
    suspend fun getAllStickerRules(): List<StickerRuleEntity>

    @Query("SELECT * FROM sticker_events ORDER BY seq ASC")
    suspend fun getAllStickerEvents(): List<StickerEventEntity>

    @Query(
        """
        SELECT * FROM sticker_rules
        WHERE anchorDate <= :endDate AND v <= :maxVersion
        ORDER BY seq ASC
        """,
    )
    fun observeStickerRulesUpTo(
        endDate: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): Flow<List<StickerRuleEntity>>

    @Query(
        """
        SELECT * FROM sticker_events
        WHERE v <= :maxVersion
        ORDER BY seq ASC
        """,
    )
    fun observeStickerEvents(
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): Flow<List<StickerEventEntity>>

    @Query(
        """
        SELECT * FROM sticker_rules
        WHERE anchorDate <= :endDate AND v <= :maxVersion
        ORDER BY seq ASC
        """,
    )
    suspend fun getStickerRulesUpTo(
        endDate: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<StickerRuleEntity>

    @Query(
        """
        SELECT * FROM sticker_events
        WHERE v <= :maxVersion
        ORDER BY seq ASC
        """,
    )
    suspend fun getStickerEvents(
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<StickerEventEntity>

    @Query("SELECT * FROM sticker_rules WHERE id IN (:ruleIds) ORDER BY seq ASC")
    suspend fun getStickerRulesByIds(ruleIds: List<String>): List<StickerRuleEntity>

    @Query(
        """
        SELECT e.* FROM sticker_events e
        WHERE e.v <= :maxVersion
          AND e.ruleId = :ruleId
          AND e.kind = :kind
          AND NOT EXISTS (
            SELECT 1 FROM sticker_events r
            WHERE r.v <= :maxVersion
              AND r.kind = 3
              AND r.targetId = e.id
          )
        ORDER BY e.seq ASC
        """,
    )
    suspend fun getActiveStickerEventsForRule(
        ruleId: String,
        kind: Int,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<StickerEventEntity>

    @Query(
        """
        SELECT e.* FROM sticker_events e
        WHERE e.v <= :maxVersion
          AND e.kind != 3
          AND e.actionId = :actionId
          AND NOT EXISTS (
            SELECT 1 FROM sticker_events r
            WHERE r.v <= :maxVersion
              AND r.kind = 3
              AND r.targetId = e.id
          )
        ORDER BY e.seq ASC
        """,
    )
    suspend fun getActiveStickerEventsForAction(
        actionId: String,
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<StickerEventEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCustomSticker(entity: CustomStickerEntity): Long

    @Query("UPDATE custom_stickers SET deletedAt = :deletedAt WHERE id = :id AND deletedAt IS NULL")
    suspend fun markCustomStickerDeleted(id: String, deletedAt: Long): Int

    @Query("DELETE FROM custom_stickers")
    suspend fun deleteAllCustomStickers(): Int

    @Query("SELECT * FROM custom_stickers ORDER BY seq ASC")
    suspend fun getAllCustomStickers(): List<CustomStickerEntity>

    @Query("SELECT * FROM custom_stickers WHERE v <= :maxVersion ORDER BY seq ASC")
    fun observeCustomStickers(
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): Flow<List<CustomStickerEntity>>

    @Query("SELECT * FROM custom_stickers WHERE v <= :maxVersion ORDER BY seq ASC")
    suspend fun getCustomStickers(
        maxVersion: Int = InkFormat.CURRENT_VERSION,
    ): List<CustomStickerEntity>
}
