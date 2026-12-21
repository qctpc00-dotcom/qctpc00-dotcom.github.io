package com.thaicalendar.desk.ink

import com.thaicalendar.ink.CustomSticker
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StickerVisibility
import com.thaicalendar.ink.customStickerTypeId
import com.thaicalendar.inkstore.CustomStickerDraft
import com.thaicalendar.inkstore.InkAction
import com.thaicalendar.inkstore.InkBatch
import com.thaicalendar.inkstore.InkStore
import com.thaicalendar.inkstore.MergeResult
import com.thaicalendar.inkstore.StickerDraft
import com.thaicalendar.inkstore.StoreHealth
import com.thaicalendar.inkstore.StrokeDraft
import com.thaicalendar.inkstore.WriteResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import java.io.Closeable
import java.time.LocalDate
import java.util.UUID

/**
 * พอร์ตเข้าถึงที่เก็บลายมือและสติ๊กเกอร์สำหรับ `:app` (B-02)
 * แยกออกจาก [InkStore] เพื่อให้ Compose UI tests และ Unit tests ฉีด fault
 * (`DiskFull`, `Corrupted`, `RecoveredFromCorruption`, delayed load, `lastLocalWrite`) ได้โดยไม่แตะ DB จริง
 */
interface InkRepository : Closeable {
    val health: StateFlow<StoreHealth>

    fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>>

    suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write>

    /** Story 7: ลบทุกเส้นใน [strokeIds] ด้วย `actionId` เดียว (เพิ่ม `ink_events` อย่างเดียว ไม่แก้/ลบแถว) */
    suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase>

    /** Story 7: ย้อน [action] (Write → erase, Erase → restore ทุก erase ของ `actionId`) คืนจำนวนเหตุการณ์ที่เพิ่ม */
    suspend fun undo(action: InkAction): WriteResult<Int>

    suspend fun lastLocalWrite(): Long?

    /** Story 19: สังเกตการณ์สติ๊กเกอร์ที่มีผลในช่วงวันที่ `[startDate, endDate]` */
    fun stickers(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Flow<Map<LocalDate, List<ResolvedSticker>>> = flowOf(emptyMap())

    /** Story 19: อ่านสติ๊กเกอร์ที่มีผลในช่วงวันที่ `[startDate, endDate]` ครั้งเดียว */
    suspend fun getStickers(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Map<LocalDate, List<ResolvedSticker>> = emptyMap()

    /** Story 21: สังเกตการณ์ Custom Sticker ที่ยังไม่ถูกลบสำหรับคลังเลือก */
    fun observeLibraryCustomStickers(): Flow<List<CustomSticker>> = flowOf(emptyList())

    /** Story 21: สังเกตการณ์สติ๊กเกอร์ที่ใช้บ่อยสุด */
    fun observeFrequentStickerTypes(limit: Int = 6): Flow<List<StickerType>> =
        flowOf(StickerType.entries.take(limit))

    /** Story 21: สร้าง Custom Sticker ใหม่ลงคลัง */
    suspend fun addCustomSticker(draft: CustomStickerDraft): WriteResult<CustomSticker> =
        WriteResult.Success(
            CustomSticker(
                id = (draft.id ?: UUID.randomUUID().toString()).lowercase(),
                v = InkFormat.CURRENT_VERSION,
                label = draft.label.trim(),
                iconKey = draft.iconKey.trim(),
                colorKey = draft.colorKey.trim(),
                deletedAt = null,
                author = draft.author,
                deviceId = "00000000-0000-4000-8000-000000000000",
                createdAt = 0L,
            ),
        )

    /** Story 21: ลบ Custom Sticker ออกจากคลัง (soft-delete) */
    suspend fun deleteCustomSticker(id: String): WriteResult<Boolean> = WriteResult.Success(false)

    /** Story 21: แปะ Custom Sticker ลงวันที่ [anchorDate] */
    suspend fun addCustomStickerPlacement(
        customStickerId: String,
        anchorDate: String,
        recurrence: StickerRecurrence = StickerRecurrence.NONE,
        remind: Boolean = true,
        author: String? = null,
        id: String? = null,
    ): WriteResult<StickerRule> =
        WriteResult.Success(
            StickerRule(
                id = (id ?: UUID.randomUUID().toString()).lowercase(),
                v = InkFormat.CURRENT_VERSION,
                stickerType = customStickerTypeId(customStickerId.lowercase()),
                anchorDate = anchorDate,
                recurrence = recurrence.code,
                remind = if (remind) 1 else 0,
                author = author,
                deviceId = "00000000-0000-4000-8000-000000000000",
                createdAt = 0L,
            ),
        )

    /** Story 19: แปะสติ๊กเกอร์ใหม่แบบเพิ่มอย่างเดียว */
    suspend fun addSticker(draft: StickerDraft): WriteResult<StickerRule> =
        WriteResult.Success(
            StickerRule(
                id = (draft.id ?: UUID.randomUUID().toString()).lowercase(),
                type = draft.type,
                anchorDate = draft.anchorDate,
                recurrence = draft.recurrence,
                remind = draft.remind,
                author = draft.author,
                deviceId = "00000000-0000-4000-8000-000000000000",
                createdAt = 0L,
            ),
        )

    /** Story 19: ซ่อนสติ๊กเกอร์เฉพาะวันที่ [dateIso] (`skip_date`) */
    suspend fun skipStickerDate(
        ruleIds: List<String>,
        dateIso: String,
        actionId: String = UUID.randomUUID().toString().lowercase(),
        author: String? = null,
    ): WriteResult<Int> = WriteResult.Success(0)

    /** Story 19: หยุดวนซ้ำสติ๊กเกอร์ตั้งแต่วันที่ [fromDateIso] เป็นต้นไป (`stop_from`) */
    suspend fun stopStickerFromDate(
        ruleIds: List<String>,
        fromDateIso: String,
        actionId: String = UUID.randomUUID().toString().lowercase(),
        author: String? = null,
    ): WriteResult<Int> = WriteResult.Success(0)

    /** Story 19: สลับสถานะเตือนรายดวง (`remind_off` / `remind_on` / `restore`) */
    suspend fun setStickerRemind(
        ruleIds: List<String>,
        enabled: Boolean,
        actionId: String = UUID.randomUUID().toString().lowercase(),
        author: String? = null,
    ): WriteResult<Int> = WriteResult.Success(0)

    /** Story 19: ย้อนคำสั่งแก้ไขสติ๊กเกอร์ตาม [actionId] (`restore`) */
    suspend fun undoStickerAction(
        actionId: String,
        author: String? = null,
    ): WriteResult<Int> = WriteResult.Success(0)

    /** Story 19: คืนชุด `id` ของกฎสติ๊กเกอร์ที่ยังมีผลแสดงบนปฏิทินอย่างน้อยหนึ่งวัน */
    suspend fun activeStickerRuleIds(): Set<String> {
        val snap = snapshot()
        return StickerVisibility.activeRules(snap.stickerRules, snap.stickerEvents)
            .mapTo(HashSet()) { it.id }
    }

    suspend fun snapshot(): InkBatch = InkBatch(emptyList(), emptyList())

    suspend fun merge(batch: InkBatch): WriteResult<MergeResult> =
        WriteResult.Success(MergeResult(insertedStrokes = 0, insertedEvents = 0))

    suspend fun acknowledgeRecovery() {}

    suspend fun clearAll(): WriteResult<Unit> = WriteResult.Success(Unit)

    override fun close() {}
}

/** ตัวเชื่อม [InkStore] จริงเข้ากับ [InkRepository] */
class InkStoreRepository(
    private val store: InkStore,
) : InkRepository {
    override val health: StateFlow<StoreHealth> = store.health

    override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> =
        store.strokes(startDate, endDate)

    override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> =
        store.write(draft)

    override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
        store.erase(strokeIds, actionId = actionId)

    override suspend fun undo(action: InkAction): WriteResult<Int> =
        store.undo(action)

    override suspend fun lastLocalWrite(): Long? =
        store.lastLocalWrite()

    override fun stickers(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Flow<Map<LocalDate, List<ResolvedSticker>>> =
        store.stickers(startDate, endDate)

    override suspend fun getStickers(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Map<LocalDate, List<ResolvedSticker>> =
        store.getStickers(startDate, endDate)

    override fun observeLibraryCustomStickers(): Flow<List<CustomSticker>> =
        store.observeLibraryCustomStickers()

    override fun observeFrequentStickerTypes(limit: Int): Flow<List<StickerType>> =
        store.observeFrequentStickerTypes(limit)

    override suspend fun addCustomSticker(draft: CustomStickerDraft): WriteResult<CustomSticker> =
        store.addCustomSticker(draft)

    override suspend fun deleteCustomSticker(id: String): WriteResult<Boolean> =
        store.deleteCustomSticker(id)

    override suspend fun addCustomStickerPlacement(
        customStickerId: String,
        anchorDate: String,
        recurrence: StickerRecurrence,
        remind: Boolean,
        author: String?,
        id: String?,
    ): WriteResult<StickerRule> =
        store.addCustomStickerPlacement(
            customStickerId = customStickerId,
            anchorDate = anchorDate,
            recurrence = recurrence,
            remind = remind,
            author = author,
            id = id,
        )

    override suspend fun addSticker(draft: StickerDraft): WriteResult<StickerRule> =
        store.addSticker(draft)

    override suspend fun skipStickerDate(
        ruleIds: List<String>,
        dateIso: String,
        actionId: String,
        author: String?,
    ): WriteResult<Int> =
        store.skipStickerDate(ruleIds, dateIso = dateIso, actionId = actionId, author = author)

    override suspend fun stopStickerFromDate(
        ruleIds: List<String>,
        fromDateIso: String,
        actionId: String,
        author: String?,
    ): WriteResult<Int> =
        store.stopStickerFromDate(ruleIds, fromDateIso = fromDateIso, actionId = actionId, author = author)

    override suspend fun setStickerRemind(
        ruleIds: List<String>,
        enabled: Boolean,
        actionId: String,
        author: String?,
    ): WriteResult<Int> =
        store.setStickerRemind(ruleIds, enabled = enabled, actionId = actionId, author = author)

    override suspend fun undoStickerAction(
        actionId: String,
        author: String?,
    ): WriteResult<Int> =
        store.undoStickerAction(actionId = actionId, author = author)

    override suspend fun activeStickerRuleIds(): Set<String> =
        store.activeStickerRuleIds()

    override suspend fun snapshot(): InkBatch =
        store.snapshot()

    override suspend fun merge(batch: InkBatch): WriteResult<MergeResult> =
        store.merge(batch)

    override suspend fun acknowledgeRecovery() {
        store.acknowledgeRecovery()
    }

    override suspend fun clearAll(): WriteResult<Unit> =
        store.clearAll()

    override fun close() {
        store.close()
    }
}

/** พอร์ตว่างสำหรับ preview / unit test ของ Story 4 ที่ไม่เกี่ยวกับลายมือ */
object NoOpInkRepository : InkRepository {
    private val _health = MutableStateFlow<StoreHealth>(StoreHealth.Healthy)
    override val health: StateFlow<StoreHealth> = _health.asStateFlow()

    override fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> =
        flowOf(emptyList())

    override suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> =
        WriteResult.Success(InkAction.Write(strokeId = (draft.id ?: UUID.randomUUID().toString()).lowercase()))

    override suspend fun erase(strokeIds: List<String>, actionId: String): WriteResult<InkAction.Erase> =
        WriteResult.Success(InkAction.Erase(actionId = actionId, erasedStrokeIds = strokeIds.distinct()))

    override suspend fun undo(action: InkAction): WriteResult<Int> = WriteResult.Success(0)

    override suspend fun lastLocalWrite(): Long? = null
}
