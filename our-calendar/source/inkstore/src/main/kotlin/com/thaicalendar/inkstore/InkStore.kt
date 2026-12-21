package com.thaicalendar.inkstore

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transactor
import androidx.room3.deferredTransaction
import androidx.room3.immediateTransaction
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.thaicalendar.ink.CustomSticker
import com.thaicalendar.ink.InkEvent
import com.thaicalendar.ink.InkFormat
import com.thaicalendar.ink.InkStroke
import com.thaicalendar.ink.InkTool
import com.thaicalendar.ink.PointsCodec
import com.thaicalendar.ink.RawCustomSticker
import com.thaicalendar.ink.RawStickerRule
import com.thaicalendar.ink.RawStroke
import com.thaicalendar.ink.ResolvedSticker
import com.thaicalendar.ink.StickerEvent
import com.thaicalendar.ink.StickerRecurrence
import com.thaicalendar.ink.StickerRule
import com.thaicalendar.ink.StickerType
import com.thaicalendar.ink.StickerVisibility
import com.thaicalendar.ink.StrokePoint
import com.thaicalendar.ink.customStickerTypeId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.Closeable
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Observable health state of [InkStore]. */
sealed interface StoreHealth {
    data object Healthy : StoreHealth
    data object StorageFull : StoreHealth
    data class Corrupted(val reason: String? = null) : StoreHealth
    data class RecoveredFromCorruption(val backupFileName: String) : StoreHealth
}

/** Result of a write/erase/undo/merge operation. Never throws on SQLite storage/corruption errors. */
sealed interface WriteResult<out T> {
    data class Success<T>(val value: T) : WriteResult<T>
    data object StorageFull : WriteResult<Nothing>
    data class Failure(val errorCode: Int?, val message: String?) : WriteResult<Nothing>
}

/** Represents a completed local gesture that can be passed to [InkStore.undo]. */
sealed interface InkAction {
    val actionId: String

    data class Write(
        val strokeId: String,
        override val actionId: String = strokeId,
    ) : InkAction

    data class Erase(
        override val actionId: String,
        val erasedStrokeIds: List<String>,
    ) : InkAction
}

/** Input for [InkStore.write] when letting [InkStore] stamp `id`, `deviceId`, and `createdAt`. */
data class StrokeDraft(
    val date: String,
    val tool: InkTool,
    val color: Int,
    val widthU: Int,
    val frameWidthUm: Int = 0,
    val points: List<StrokePoint>,
    val author: String? = null,
    val id: String? = null,
    val page: Int = 0,
)

/** Input for [InkStore.addSticker] when letting [InkStore] stamp `id`, `deviceId`, and `createdAt`. */
data class StickerDraft(
    val type: StickerType,
    val anchorDate: String,
    val recurrence: StickerRecurrence = StickerRecurrence.NONE,
    val remind: Boolean = true,
    val author: String? = null,
    val id: String? = null,
)

/** Input for [InkStore.addCustomSticker] when letting [InkStore] stamp `id`, `deviceId`, and `createdAt`. */
data class CustomStickerDraft(
    val label: String,
    val iconKey: String,
    val colorKey: String,
    val author: String? = null,
    val id: String? = null,
)

/** Full portable snapshot/batch (includes erased strokes, all events, stickers, custom stickers, and future-version rows). */
data class InkBatch(
    val strokes: List<InkStroke>,
    val events: List<InkEvent>,
    val unknownVersionStrokes: List<RawStroke> = emptyList(),
    val stickerRules: List<StickerRule> = emptyList(),
    val stickerEvents: List<StickerEvent> = emptyList(),
    val unknownVersionStickerRules: List<RawStickerRule> = emptyList(),
    val customStickers: List<CustomSticker> = emptyList(),
    val unknownVersionCustomStickers: List<RawCustomSticker> = emptyList(),
) {
    val hasStickerPayload: Boolean
        get() = stickerRules.isNotEmpty() ||
            unknownVersionStickerRules.isNotEmpty() ||
            stickerEvents.isNotEmpty()

    val hasCustomStickerPayload: Boolean
        get() = customStickers.isNotEmpty() ||
            unknownVersionCustomStickers.isNotEmpty()
}

data class MergeResult(
    val insertedStrokes: Int,
    val insertedEvents: Int,
    val insertedStickerRules: Int = 0,
    val insertedStickerEvents: Int = 0,
    val insertedCustomStickers: Int = 0,
)

/**
 * Append-only durable Room 3 store for ThaiCalendar ink strokes and events.
 *
 * Durability guarantees:
 * - Uses `BundledSQLiteDriver` + `JournalMode.TRUNCATE` (Room 3 configures `synchronous=FULL` on all connections).
 * - Never calls `fallbackToDestructiveMigration*` or `allowDataLossOnRecovery`; never deletes database files.
 * - Serializes all writes strictly in FIFO call order via a sequential actor in a non-cancellable scope,
 *   so closing or rotating a screen never cancels an in-flight stroke write and writes never reorder.
 * - On failure, returns [WriteResult.StorageFull] or [WriteResult.Failure] without retrying, updates [health],
 *   and runs a periodic small write probe (default every 60s) to self-recover [health] once writable again.
 * - If the database file is corrupt at open (SQLite code 11 or 26), renames it (and `-journal`) to
 *   `<name>.corrupt-<timestamp>`, creates a fresh database, and keeps [StoreHealth.RecoveredFromCorruption]
 *   across app restarts until [acknowledgeRecovery] is called.
 */
class InkStore(
    context: Context,
    private val dbFile: File = context.applicationContext.getDatabasePath(DEFAULT_DB_NAME),
    private val clock: () -> Long = System::currentTimeMillis,
    private val probeIntervalMs: Long = DEFAULT_PROBE_INTERVAL_MS,
    /** Dispatcher that decodes DB rows into [InkStroke] for [strokes]; keeps decoding off the collector's thread (Main). */
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : Closeable {

    private sealed interface DbState {
        data object Opening : DbState
        data class Ready(val db: InkDatabase) : DbState
        data object Unavailable : DbState
    }

    private val appContext: Context = context.applicationContext
    private val writeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "InkStore-Writer").apply { isDaemon = true }
    }
    private val writeDispatcher = writeExecutor.asCoroutineDispatcher()
    private val storeScope = CoroutineScope(SupervisorJob() + writeDispatcher)
    private val probeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val writeQueue = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val _health = MutableStateFlow<StoreHealth>(StoreHealth.Healthy)
    val health: StateFlow<StoreHealth> = _health.asStateFlow()

    private val _dbState = MutableStateFlow<DbState>(DbState.Opening)

    private val closed = AtomicBoolean(false)
    private val probeJob = AtomicReference<Job?>(null)

    private var openAttempted: Boolean = false
    private var cachedDeviceId: String? = null
    private var unacknowledgedRecoveryFile: String? = null

    private val actorJob: Job = storeScope.launch {
        try {
            for (task in writeQueue) {
                task()
            }
        } finally {
            val state = _dbState.value
            _dbState.value = DbState.Unavailable
            if (state is DbState.Ready) {
                runCatching { state.db.close() }
            }
        }
    }

    init {
        enqueue { ensureOpenOnActor() }
    }

    private fun <T> enqueue(block: suspend () -> T): Deferred<T> {
        val deferred = CompletableDeferred<T>()
        val sent = writeQueue.trySend {
            try {
                deferred.complete(block())
            } catch (t: Throwable) {
                deferred.completeExceptionally(t)
            }
        }
        if (!sent.isSuccess) {
            deferred.completeExceptionally(IllegalStateException("InkStore is closed"))
        }
        return deferred
    }

    private fun currentDbOrNull(): InkDatabase? = (_dbState.value as? DbState.Ready)?.db

    /** Ensures initial database open (and corruption check/recovery if needed) has completed. */
    suspend fun awaitReady() {
        enqueue { ensureOpenOnActor() }.await()
    }

    /** Returns this device's persistent UUID v4 (generated once on init, never changed by [merge]). */
    suspend fun deviceId(): String = enqueue {
        ensureOpenOnActor()
        cachedDeviceId ?: throw IllegalStateException("InkStore database is not available (${_health.value})")
    }.await()

    /**
     * Returns the `createdAt` timestamp of the row most recently written locally by this device
     * (by local write order, NOT `MAX(createdAt)`), or `null` if this device has never written.
     */
    suspend fun lastLocalWrite(): Long? = enqueue {
        val db = ensureOpenOnActor() ?: return@enqueue null
        try {
            db.inkDao().getMeta(META_LAST_LOCAL_WRITE)?.toLongOrNull()
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            handleRuntimeError(e)
            null
        }
    }.await()

    /**
     * Persists a single [StrokeDraft] in one transaction using this device's [deviceId] and injected [clock].
     * Enqueued synchronously in FIFO order; cancelling the caller's coroutine will NOT cancel the write.
     */
    suspend fun write(draft: StrokeDraft): WriteResult<InkAction.Write> {
        require(draft.points.isNotEmpty()) { "Cannot write stroke with 0 points" }
        val strokeId = (draft.id ?: newUuid()).lowercase()
        // Validate stroke fields and encode points eagerly before entering DB try/catch.
        val validatedPreview = InkStroke(
            id = strokeId,
            v = InkFormat.CURRENT_VERSION,
            date = draft.date,
            page = draft.page,
            tool = draft.tool.code,
            color = draft.color,
            widthU = draft.widthU,
            frameWidthUm = draft.frameWidthUm,
            points = draft.points,
            author = draft.author,
            deviceId = "pending",
            createdAt = 0L,
        )
        val blob = PointsCodec.encode(validatedPreview.points)

        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            val stroke = validatedPreview.copy(
                deviceId = devId,
                createdAt = clock(),
            )
            writeStrokeOnActor(db, stroke, blob)
        }
        return deferred.await()
    }

    /**
     * Persists an already-constructed [InkStroke] in one transaction.
     * Duplicate `id` inserts 0 rows without throwing.
     * Enqueued synchronously in FIFO order; cancelling the caller's coroutine will NOT cancel the write.
     */
    suspend fun write(stroke: InkStroke): WriteResult<InkAction.Write> {
        require(stroke.v == InkFormat.CURRENT_VERSION) {
            "write(InkStroke) only accepts v${InkFormat.CURRENT_VERSION} strokes, got v${stroke.v}"
        }
        require(stroke.points.isNotEmpty()) { "Cannot write stroke with 0 points" }
        val blob = PointsCodec.encode(stroke.points)
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            writeStrokeOnActor(db, stroke, blob)
        }
        return deferred.await()
    }

    private suspend fun writeStrokeOnActor(
        db: InkDatabase,
        stroke: InkStroke,
        blob: ByteArray,
    ): WriteResult<InkAction.Write> {
        val entity = StrokeEntity(
            id = stroke.id,
            v = stroke.v,
            date = stroke.date,
            page = stroke.page,
            tool = stroke.tool,
            color = stroke.color,
            widthU = stroke.widthU,
            frameWidthUm = stroke.frameWidthUm,
            points = blob,
            author = stroke.author,
            deviceId = stroke.deviceId,
            createdAt = stroke.createdAt,
        )
        return try {
            val inserted = db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val rowId = db.inkDao().insertStroke(entity)
                    if (rowId != -1L && stroke.deviceId == cachedDeviceId) {
                        db.inkDao().upsertMeta(
                            InkMetaEntity(META_LAST_LOCAL_WRITE, stroke.createdAt.toString()),
                        )
                    }
                    rowId != -1L
                }
            }
            if (inserted) {
                markWriteSucceeded()
            }
            WriteResult.Success(InkAction.Write(strokeId = stroke.id))
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            handleRuntimeError(e)
        }
    }

    /**
     * Records erase events for all [strokeIds] in a single transaction sharing one `actionId`.
     */
    suspend fun erase(
        strokeIds: Collection<String>,
        author: String? = null,
        actionId: String = newUuid(),
    ): WriteResult<InkAction.Erase> {
        require(actionId.isNotBlank()) { "actionId must not be blank" }
        for (id in strokeIds) {
            require(id.isNotBlank()) { "strokeIds must not contain blank entries" }
        }
        val uniqueIds = strokeIds.distinct()
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            if (uniqueIds.isEmpty()) {
                return@enqueue WriteResult.Success(InkAction.Erase(actionId = actionId, erasedStrokeIds = emptyList()))
            }
            val now = clock()
            try {
                val inserted = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        var count = 0
                        for (strokeId in uniqueIds) {
                            val rowId = dao.insertEvent(
                                InkEventEntity(
                                    id = newUuid(),
                                    v = InkFormat.CURRENT_VERSION,
                                    kind = InkEvent.KIND_ERASE,
                                    targetId = strokeId,
                                    actionId = actionId,
                                    author = author,
                                    deviceId = devId,
                                    createdAt = now,
                                ),
                            )
                            if (rowId != -1L) count++
                        }
                        if (count > 0) {
                            dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                        }
                        count
                    }
                }
                if (inserted > 0) {
                    markWriteSucceeded()
                }
                WriteResult.Success(InkAction.Erase(actionId = actionId, erasedStrokeIds = uniqueIds))
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /**
     * Undoes a prior [InkAction] in a single transaction:
     * - Undoing [InkAction.Write] appends an `erase` targeting `action.strokeId` with `actionId = action.actionId`
     *   (no-op if already erased for that write action by this device).
     * - Undoing [InkAction.Erase] appends a `restore` for every still-active `erase` of `action.actionId`
     *   (no-op if already restored).
     *
     * @return number of events added (`0` when repeated).
     */
    suspend fun undo(
        action: InkAction,
        author: String? = null,
    ): WriteResult<Int> {
        when (action) {
            is InkAction.Write -> {
                require(action.strokeId.isNotBlank()) { "action.strokeId must not be blank" }
                require(action.actionId.isNotBlank()) { "action.actionId must not be blank" }
            }
            is InkAction.Erase -> {
                require(action.actionId.isNotBlank()) { "action.actionId must not be blank" }
            }
        }
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            val now = clock()
            val undoActionId = newUuid()
            try {
                val added = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        when (action) {
                            is InkAction.Write -> {
                                val alreadyUndone = dao.hasActiveEraseForTargetAndActionByDevice(
                                    targetId = action.strokeId,
                                    actionId = action.actionId,
                                    deviceId = devId,
                                ) != 0
                                if (alreadyUndone) {
                                    0
                                } else {
                                    val rowId = dao.insertEvent(
                                        InkEventEntity(
                                            id = newUuid(),
                                            v = InkFormat.CURRENT_VERSION,
                                            kind = InkEvent.KIND_ERASE,
                                            targetId = action.strokeId,
                                            actionId = action.actionId,
                                            author = author,
                                            deviceId = devId,
                                            createdAt = now,
                                        ),
                                    )
                                    if (rowId != -1L) {
                                        dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                                        1
                                    } else {
                                        0
                                    }
                                }
                            }

                            is InkAction.Erase -> {
                                val activeErases = dao.getActiveErasesForAction(action.actionId)
                                if (activeErases.isEmpty()) {
                                    0
                                } else {
                                    var count = 0
                                    for (eraseRow in activeErases) {
                                        val rowId = dao.insertEvent(
                                            InkEventEntity(
                                                id = newUuid(),
                                                v = InkFormat.CURRENT_VERSION,
                                                kind = InkEvent.KIND_RESTORE,
                                                targetId = eraseRow.id,
                                                actionId = undoActionId,
                                                author = author,
                                                deviceId = devId,
                                                createdAt = now,
                                            ),
                                        )
                                        if (rowId != -1L) count++
                                    }
                                    if (count > 0) {
                                        dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                                    }
                                    count
                                }
                            }
                        }
                    }
                }
                if (added > 0) {
                    markWriteSucceeded()
                }
                WriteResult.Success(added)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /** Observes visible strokes in `[startDate, endDate]` (inclusive), ordered by local `seq`. */
    fun strokes(startDate: LocalDate, endDate: LocalDate): Flow<List<InkStroke>> =
        strokes(startDate.toString(), endDate.toString())

    /**
     * Observes visible strokes in `[startDateIso, endDateIso]` (`YYYY-MM-DD`, inclusive), ordered by `seq`.
     * Waits until initial open completes so callers never receive a transient empty list while opening.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun strokes(startDateIso: String, endDateIso: String): Flow<List<InkStroke>> =
        _dbState
            .filter { it !is DbState.Opening }
            .flatMapLatest<DbState, List<InkStroke>> { state ->
                when (state) {
                    is DbState.Ready -> state.db.inkDao()
                        .observeVisibleStrokes(startDateIso, endDateIso)
                        .map { rows -> rows.map { it.toDomainStroke() } }
                    DbState.Unavailable -> flowOf(emptyList())
                    DbState.Opening -> emptyFlow()
                }
            }
            .flowOn(decodeDispatcher)

    /** One-shot read of visible strokes in `[startDateIso, endDateIso]` (`YYYY-MM-DD`, inclusive). */
    suspend fun getVisibleStrokes(startDateIso: String, endDateIso: String): List<InkStroke> {
        val db = enqueue { ensureOpenOnActor() }.await() ?: return emptyList()
        return try {
            db.inkDao().getVisibleStrokes(startDateIso, endDateIso).map { it.toDomainStroke() }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            if (!closed.get()) {
                runCatching { enqueue { handleRuntimeError(e) }.await() }
            }
            emptyList()
        }
    }

    /**
     * Persists a new [StickerDraft] in one transaction using this device's [deviceId] and [clock].
     * Duplicate `id` inserts 0 rows without throwing.
     */
    suspend fun addSticker(draft: StickerDraft): WriteResult<StickerRule> {
        val ruleId = (draft.id ?: newUuid()).lowercase()
        val validatedPreview = StickerRule(
            id = ruleId,
            type = draft.type,
            anchorDate = draft.anchorDate,
            recurrence = draft.recurrence,
            remind = draft.remind,
            author = draft.author,
            deviceId = "pending",
            createdAt = 0L,
        )
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            val rule = validatedPreview.copy(
                deviceId = devId,
                createdAt = clock(),
            )
            writeStickerRuleOnActor(db, rule)
        }
        return deferred.await()
    }

    /** Persists a new [CustomStickerDraft] in one transaction (`INSERT OR IGNORE`). */
    suspend fun addCustomSticker(draft: CustomStickerDraft): WriteResult<CustomSticker> {
        val customId = (draft.id ?: newUuid()).lowercase()
        val trimmedLabel = draft.label.trim()
        val validatedPreview = CustomSticker(
            id = customId,
            v = InkFormat.CURRENT_VERSION,
            label = trimmedLabel,
            iconKey = draft.iconKey.trim(),
            colorKey = draft.colorKey.trim(),
            deletedAt = null,
            author = draft.author,
            deviceId = "pending",
            createdAt = 0L,
        )
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            val custom = validatedPreview.copy(
                deviceId = devId,
                createdAt = clock(),
            )
            writeCustomStickerOnActor(db, custom)
        }
        return deferred.await()
    }

    private suspend fun writeCustomStickerOnActor(
        db: InkDatabase,
        custom: CustomSticker,
    ): WriteResult<CustomSticker> {
        val entity = custom.toEntity()
        return try {
            val inserted = db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val rowId = db.inkDao().insertCustomSticker(entity)
                    if (rowId != -1L && custom.deviceId == cachedDeviceId) {
                        db.inkDao().upsertMeta(
                            InkMetaEntity(META_LAST_LOCAL_WRITE, custom.createdAt.toString()),
                        )
                    }
                    rowId != -1L
                }
            }
            if (inserted) {
                markWriteSucceeded()
            }
            WriteResult.Success(custom)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            handleRuntimeError(e)
        }
    }

    /** Soft-deletes a custom sticker definition without removing existing placement rules. */
    suspend fun deleteCustomSticker(id: String): WriteResult<Boolean> {
        require(id.isNotBlank()) { "custom sticker id must not be blank" }
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val now = clock()
            try {
                val updated = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        val rows = dao.markCustomStickerDeleted(id, now)
                        if (rows > 0) {
                            dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                        }
                        rows > 0
                    }
                }
                if (updated) {
                    markWriteSucceeded()
                }
                WriteResult.Success(updated)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /** Observes ALL v1 custom stickers (including soft-deleted definitions for historical placements). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCustomStickers(): Flow<List<CustomSticker>> =
        _dbState
            .filter { it !is DbState.Opening }
            .flatMapLatest<DbState, List<CustomSticker>> { state ->
                when (state) {
                    is DbState.Ready -> state.db.inkDao()
                        .observeCustomStickers()
                        .map { rows -> rows.map { it.toDomainCustomSticker() } }
                        .distinctUntilChanged()
                    DbState.Unavailable -> flowOf(emptyList())
                    DbState.Opening -> emptyFlow()
                }
            }
            .flowOn(decodeDispatcher)

    /** Observes only non-deleted custom stickers for the picker library tab. */
    fun observeLibraryCustomStickers(): Flow<List<CustomSticker>> =
        observeCustomStickers().map { list -> list.filter { it.deletedAt == null } }

    /** Places a custom sticker on [anchorDate] using `"custom:<customStickerId>"` as `stickerType`. */
    suspend fun addCustomStickerPlacement(
        customStickerId: String,
        anchorDate: String,
        recurrence: StickerRecurrence = StickerRecurrence.NONE,
        remind: Boolean = true,
        author: String? = null,
        id: String? = null,
    ): WriteResult<StickerRule> {
        val ruleId = (id ?: newUuid()).lowercase()
        val validatedPreview = StickerRule(
            id = ruleId,
            v = InkFormat.CURRENT_VERSION,
            stickerType = customStickerTypeId(customStickerId.lowercase()),
            anchorDate = anchorDate,
            recurrence = recurrence.code,
            remind = if (remind) 1 else 0,
            author = author,
            deviceId = "pending",
            createdAt = 0L,
        )
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            val rule = validatedPreview.copy(
                deviceId = devId,
                createdAt = clock(),
            )
            writeStickerRuleOnActor(db, rule)
        }
        return deferred.await()
    }

    /** Observes frequently used built-in sticker types across active rules. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeFrequentStickerTypes(limit: Int = 6): Flow<List<StickerType>> =
        _dbState
            .filter { it !is DbState.Opening }
            .flatMapLatest<DbState, List<StickerType>> { state ->
                when (state) {
                    is DbState.Ready -> {
                        val db = state.db
                        val dao = db.inkDao()
                        combine(
                            dao.observeStickerRulesUpTo("9999-12-31"),
                            dao.observeStickerEvents(),
                        ) { _, _ -> Unit }
                            .conflate()
                            .map {
                                db.useReaderConnection { transactor ->
                                    transactor.deferredTransaction {
                                        val rules = dao.getStickerRulesUpTo("9999-12-31").map { it.toDomainStickerRule() }
                                        val events = dao.getStickerEvents().map { it.toDomainStickerEvent() }
                                        StickerVisibility.frequentStickerTypes(rules, events, limit = limit)
                                    }
                                }
                            }
                            .distinctUntilChanged()
                    }
                    DbState.Unavailable -> flowOf(StickerType.entries.take(limit))
                    DbState.Opening -> emptyFlow()
                }
            }
            .flowOn(decodeDispatcher)

    /**
     * Persists an already-constructed v1 [StickerRule] in one transaction (`INSERT OR IGNORE`). */
    suspend fun addSticker(rule: StickerRule): WriteResult<StickerRule> {
        require(rule.v == InkFormat.CURRENT_VERSION) {
            "addSticker(StickerRule) only accepts v${InkFormat.CURRENT_VERSION} rules, got v${rule.v}"
        }
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            writeStickerRuleOnActor(db, rule)
        }
        return deferred.await()
    }

    private suspend fun writeStickerRuleOnActor(
        db: InkDatabase,
        rule: StickerRule,
    ): WriteResult<StickerRule> {
        val entity = rule.toEntity()
        return try {
            val inserted = db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val rowId = db.inkDao().insertStickerRule(entity)
                    if (rowId != -1L && rule.deviceId == cachedDeviceId) {
                        db.inkDao().upsertMeta(
                            InkMetaEntity(META_LAST_LOCAL_WRITE, rule.createdAt.toString()),
                        )
                    }
                    rowId != -1L
                }
            }
            if (inserted) {
                markWriteSucceeded()
            }
            WriteResult.Success(rule)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            handleRuntimeError(e)
        }
    }

    /**
     * Appends `skip_date` (`kind = 1`) events for [ruleIds] on [dateIso] (`YYYY-MM-DD`) in one transaction.
     * Skips inserting a duplicate event if an active `skip_date` on [dateIso] already exists for that rule.
     */
    suspend fun skipStickerDate(
        ruleIds: Collection<String>,
        dateIso: String,
        actionId: String = newUuid(),
        author: String? = null,
    ): WriteResult<Int> {
        validateStickerEventArgs(ruleIds, actionId, dateIso, "dateIso")
        val uniqueIds = ruleIds.distinct()
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            if (uniqueIds.isEmpty()) return@enqueue WriteResult.Success(0)
            val now = clock()
            try {
                val inserted = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        var count = 0
                        for (ruleId in uniqueIds) {
                            val alreadySkipped = dao.getActiveStickerEventsForRule(
                                ruleId = ruleId,
                                kind = StickerEvent.KIND_SKIP_DATE,
                            ).any { it.effectiveDate == dateIso }
                            if (alreadySkipped) continue
                            val rowId = dao.insertStickerEvent(
                                StickerEventEntity(
                                    id = newUuid(),
                                    v = InkFormat.CURRENT_VERSION,
                                    ruleId = ruleId,
                                    kind = StickerEvent.KIND_SKIP_DATE,
                                    targetId = ruleId,
                                    effectiveDate = dateIso,
                                    actionId = actionId,
                                    author = author,
                                    deviceId = devId,
                                    createdAt = now,
                                ),
                            )
                            if (rowId != -1L) count++
                        }
                        if (count > 0) {
                            dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                        }
                        count
                    }
                }
                if (inserted > 0) {
                    markWriteSucceeded()
                }
                WriteResult.Success(inserted)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /**
     * Appends `stop_from` (`kind = 2`) events for [ruleIds] starting at [fromDateIso] (`YYYY-MM-DD`) in one transaction.
     * Skips inserting a duplicate event if an active `stop_from` on [fromDateIso] already exists for that rule.
     */
    suspend fun stopStickerFromDate(
        ruleIds: Collection<String>,
        fromDateIso: String,
        actionId: String = newUuid(),
        author: String? = null,
    ): WriteResult<Int> {
        validateStickerEventArgs(ruleIds, actionId, fromDateIso, "fromDateIso")
        val uniqueIds = ruleIds.distinct()
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            if (uniqueIds.isEmpty()) return@enqueue WriteResult.Success(0)
            val now = clock()
            try {
                val inserted = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        var count = 0
                        for (ruleId in uniqueIds) {
                            val alreadyStoppedAtDate = dao.getActiveStickerEventsForRule(
                                ruleId = ruleId,
                                kind = StickerEvent.KIND_STOP_FROM,
                            ).any { it.effectiveDate == fromDateIso }
                            if (alreadyStoppedAtDate) continue
                            val rowId = dao.insertStickerEvent(
                                StickerEventEntity(
                                    id = newUuid(),
                                    v = InkFormat.CURRENT_VERSION,
                                    ruleId = ruleId,
                                    kind = StickerEvent.KIND_STOP_FROM,
                                    targetId = ruleId,
                                    effectiveDate = fromDateIso,
                                    actionId = actionId,
                                    author = author,
                                    deviceId = devId,
                                    createdAt = now,
                                ),
                            )
                            if (rowId != -1L) count++
                        }
                        if (count > 0) {
                            dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                        }
                        count
                    }
                }
                if (inserted > 0) {
                    markWriteSucceeded()
                }
                WriteResult.Success(inserted)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /**
     * Updates per-sticker reminder state without using `createdAt`:
     * - For a rule with `remind == 1`: disabling appends `remind_off` if none is active; re-enabling appends `restore`
     *   for every active `remind_off` of that rule.
     * - For a rule with `remind == 0`: enabling appends `remind_on` if none is active; disabling appends `restore`
     *   for every active `remind_on` of that rule.
     *
     * Calling again with the current effective state inserts `0` rows.
     */
    suspend fun setStickerRemind(
        ruleIds: Collection<String>,
        enabled: Boolean,
        actionId: String = newUuid(),
        author: String? = null,
    ): WriteResult<Int> {
        require(actionId.isNotBlank()) { "actionId must not be blank" }
        for (id in ruleIds) {
            require(id.isNotBlank()) { "ruleIds must not contain blank entries" }
        }
        val uniqueIds = ruleIds.distinct()
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            if (uniqueIds.isEmpty()) return@enqueue WriteResult.Success(0)
            val now = clock()
            try {
                val inserted = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        val rules = uniqueIds.chunked(500).flatMap { chunk ->
                            dao.getStickerRulesByIds(chunk)
                        }
                        var count = 0
                        for (ruleRow in rules) {
                            if (ruleRow.v > InkFormat.CURRENT_VERSION) continue
                            if (ruleRow.remind == 1) {
                                val activeOffs = dao.getActiveStickerEventsForRule(
                                    ruleId = ruleRow.id,
                                    kind = StickerEvent.KIND_REMIND_OFF,
                                )
                                if (!enabled) {
                                    if (activeOffs.isEmpty()) {
                                        val rowId = dao.insertStickerEvent(
                                            StickerEventEntity(
                                                id = newUuid(),
                                                v = InkFormat.CURRENT_VERSION,
                                                ruleId = ruleRow.id,
                                                kind = StickerEvent.KIND_REMIND_OFF,
                                                targetId = ruleRow.id,
                                                effectiveDate = null,
                                                actionId = actionId,
                                                author = author,
                                                deviceId = devId,
                                                createdAt = now,
                                            ),
                                        )
                                        if (rowId != -1L) count++
                                    }
                                } else {
                                    for (offRow in activeOffs) {
                                        val rowId = dao.insertStickerEvent(
                                            StickerEventEntity(
                                                id = newUuid(),
                                                v = InkFormat.CURRENT_VERSION,
                                                ruleId = ruleRow.id,
                                                kind = StickerEvent.KIND_RESTORE,
                                                targetId = offRow.id,
                                                effectiveDate = null,
                                                actionId = actionId,
                                                author = author,
                                                deviceId = devId,
                                                createdAt = now,
                                            ),
                                        )
                                        if (rowId != -1L) count++
                                    }
                                }
                            } else {
                                val activeOns = dao.getActiveStickerEventsForRule(
                                    ruleId = ruleRow.id,
                                    kind = StickerEvent.KIND_REMIND_ON,
                                )
                                if (enabled) {
                                    if (activeOns.isEmpty()) {
                                        val rowId = dao.insertStickerEvent(
                                            StickerEventEntity(
                                                id = newUuid(),
                                                v = InkFormat.CURRENT_VERSION,
                                                ruleId = ruleRow.id,
                                                kind = StickerEvent.KIND_REMIND_ON,
                                                targetId = ruleRow.id,
                                                effectiveDate = null,
                                                actionId = actionId,
                                                author = author,
                                                deviceId = devId,
                                                createdAt = now,
                                            ),
                                        )
                                        if (rowId != -1L) count++
                                    }
                                } else {
                                    for (onRow in activeOns) {
                                        val rowId = dao.insertStickerEvent(
                                            StickerEventEntity(
                                                id = newUuid(),
                                                v = InkFormat.CURRENT_VERSION,
                                                ruleId = ruleRow.id,
                                                kind = StickerEvent.KIND_RESTORE,
                                                targetId = onRow.id,
                                                effectiveDate = null,
                                                actionId = actionId,
                                                author = author,
                                                deviceId = devId,
                                                createdAt = now,
                                            ),
                                        )
                                        if (rowId != -1L) count++
                                    }
                                }
                            }
                        }
                        if (count > 0) {
                            dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                        }
                        count
                    }
                }
                if (inserted > 0) {
                    markWriteSucceeded()
                }
                WriteResult.Success(inserted)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /**
     * Undoes all still-active non-restore sticker events sharing [actionId] by appending a `restore`
     * (`kind = 3`) event for each one in a single transaction. Idempotent (`0` rows when repeated).
     */
    suspend fun undoStickerAction(
        actionId: String,
        author: String? = null,
    ): WriteResult<Int> {
        require(actionId.isNotBlank()) { "actionId must not be blank" }
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            val devId = cachedDeviceId
                ?: return@enqueue WriteResult.Failure(null, "deviceId unavailable")
            val now = clock()
            val undoActionId = newUuid()
            try {
                val added = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        val activeEvents = dao.getActiveStickerEventsForAction(actionId)
                        if (activeEvents.isEmpty()) {
                            0
                        } else {
                            var count = 0
                            for (ev in activeEvents) {
                                val rowId = dao.insertStickerEvent(
                                    StickerEventEntity(
                                        id = newUuid(),
                                        v = InkFormat.CURRENT_VERSION,
                                        ruleId = ev.ruleId,
                                        kind = StickerEvent.KIND_RESTORE,
                                        targetId = ev.id,
                                        effectiveDate = null,
                                        actionId = undoActionId,
                                        author = author,
                                        deviceId = devId,
                                        createdAt = now,
                                    ),
                                )
                                if (rowId != -1L) count++
                            }
                            if (count > 0) {
                                dao.upsertMeta(InkMetaEntity(META_LAST_LOCAL_WRITE, now.toString()))
                            }
                            count
                        }
                    }
                }
                if (added > 0) {
                    markWriteSucceeded()
                }
                WriteResult.Success(added)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /**
     * Observes resolved stickers in `[startDate, endDate]` (inclusive), reading rules and events
     * within a single reader transaction on every invalidation so combined updates never tear.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun stickers(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Flow<Map<LocalDate, List<ResolvedSticker>>> {
        if (endDate.isBefore(startDate)) return flowOf(emptyMap())
        val endDateIso = endDate.toString()
        return _dbState
            .filter { it !is DbState.Opening }
            .flatMapLatest<DbState, Map<LocalDate, List<ResolvedSticker>>> { state ->
                when (state) {
                    is DbState.Ready -> {
                        val db = state.db
                        val dao = db.inkDao()
                        combine(
                            dao.observeStickerRulesUpTo(endDateIso),
                            dao.observeStickerEvents(),
                            dao.observeCustomStickers(),
                        ) { _, _, _ -> Unit }
                            .conflate()
                            .map {
                                db.useReaderConnection { transactor ->
                                    transactor.deferredTransaction {
                                        val rules = dao.getStickerRulesUpTo(endDateIso).map { it.toDomainStickerRule() }
                                        val events = dao.getStickerEvents().map { it.toDomainStickerEvent() }
                                        val customMap = dao.getCustomStickers()
                                            .map { it.toDomainCustomSticker() }
                                            .associateBy { it.id }
                                        StickerVisibility.resolveForDateRange(
                                            rules = rules,
                                            events = events,
                                            startDate = startDate,
                                            endDate = endDate,
                                            customStickers = customMap,
                                        )
                                    }
                                }
                            }
                            .distinctUntilChanged()
                    }
                    DbState.Unavailable -> flowOf(emptyMap())
                    DbState.Opening -> emptyFlow()
                }
            }
            .flowOn(decodeDispatcher)
    }

    /** One-shot read of resolved stickers in `[startDate, endDate]` (inclusive). */
    suspend fun getStickers(
        startDate: LocalDate,
        endDate: LocalDate,
    ): Map<LocalDate, List<ResolvedSticker>> {
        if (endDate.isBefore(startDate)) return emptyMap()
        val db = enqueue { ensureOpenOnActor() }.await() ?: return emptyMap()
        val endDateIso = endDate.toString()
        return try {
            db.useReaderConnection { transactor ->
                transactor.deferredTransaction {
                    val dao = db.inkDao()
                    val rules = dao.getStickerRulesUpTo(endDateIso).map { it.toDomainStickerRule() }
                    val events = dao.getStickerEvents().map { it.toDomainStickerEvent() }
                    val customMap = dao.getCustomStickers()
                        .map { it.toDomainCustomSticker() }
                        .associateBy { it.id }
                    StickerVisibility.resolveForDateRange(
                        rules = rules,
                        events = events,
                        startDate = startDate,
                        endDate = endDate,
                        customStickers = customMap,
                    )
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            if (!closed.get()) {
                runCatching { enqueue { handleRuntimeError(e) }.await() }
            }
            emptyMap()
        }
    }

    /**
     * Returns IDs of all v1 sticker rules that remain active on at least one date, without
     * reading or decoding the `strokes` table.
     */
    suspend fun activeStickerRuleIds(): Set<String> {
        val db = enqueue { ensureOpenOnActor() }.await() ?: return emptySet()
        return try {
            db.useReaderConnection { transactor ->
                transactor.deferredTransaction {
                    val dao = db.inkDao()
                    val rules = dao.getAllStickerRules()
                        .asSequence()
                        .filter { it.v <= InkFormat.CURRENT_VERSION }
                        .map { it.toDomainStickerRule() }
                        .toList()
                    val events = dao.getStickerEvents().map { it.toDomainStickerEvent() }
                    StickerVisibility.activeRules(rules, events).mapTo(HashSet()) { it.id }
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            if (!closed.get()) {
                runCatching { enqueue { handleRuntimeError(e) }.await() }
            }
            emptySet()
        }
    }

    private fun validateStickerEventArgs(
        ruleIds: Collection<String>,
        actionId: String,
        dateIso: String,
        dateFieldName: String,
    ) {
        require(actionId.isNotBlank()) { "actionId must not be blank" }
        for (id in ruleIds) {
            require(id.isNotBlank()) { "ruleIds must not contain blank entries" }
        }
        require(ISO_DATE_PARAM_REGEX.matches(dateIso)) { "$dateFieldName must be YYYY-MM-DD, got '$dateIso'" }
        try {
            LocalDate.parse(dateIso)
        } catch (e: java.time.format.DateTimeParseException) {
            throw IllegalArgumentException("Invalid calendar date for $dateFieldName: '$dateIso'", e)
        }
    }

    /**
     * Merges a batch of strokes and events in ONE transaction (`INSERT OR IGNORE`).
     * Does not modify this device's `deviceId` or `lastLocalWrite`.
     */
    suspend fun merge(batch: InkBatch): WriteResult<MergeResult> {
        // Validate and encode all inputs BEFORE entering DB try/catch so invalid payloads fail fast
        // without poisoning StoreHealth.
        val strokeEntities = ArrayList<StrokeEntity>(batch.strokes.size + batch.unknownVersionStrokes.size)
        for (s in batch.strokes) {
            require(s.v == InkFormat.CURRENT_VERSION) {
                "batch.strokes only accepts v${InkFormat.CURRENT_VERSION} strokes, got v${s.v} (id=${s.id})"
            }
            require(s.points.isNotEmpty()) { "Stroke ${s.id} must have at least 1 point" }
            strokeEntities.add(
                StrokeEntity(
                    id = s.id,
                    v = s.v,
                    date = s.date,
                    page = s.page,
                    tool = s.tool,
                    color = s.color,
                    widthU = s.widthU,
                    frameWidthUm = s.frameWidthUm,
                    points = PointsCodec.encode(s.points),
                    author = s.author,
                    deviceId = s.deviceId,
                    createdAt = s.createdAt,
                ),
            )
        }
        for (raw in batch.unknownVersionStrokes) {
            require(raw.v > InkFormat.CURRENT_VERSION) {
                "batch.unknownVersionStrokes only accepts v > ${InkFormat.CURRENT_VERSION}, got v${raw.v} (id=${raw.id})"
            }
            strokeEntities.add(
                StrokeEntity(
                    id = raw.id,
                    v = raw.v,
                    date = raw.date,
                    page = raw.page,
                    tool = raw.tool,
                    color = raw.color,
                    widthU = raw.widthU,
                    frameWidthUm = raw.frameWidthUm,
                    points = raw.pointsBlob,
                    author = raw.author,
                    deviceId = raw.deviceId,
                    createdAt = raw.createdAt,
                ),
            )
        }
        val eventEntities = batch.events.map { e ->
            InkEventEntity(
                id = e.id,
                v = e.v,
                kind = e.kind,
                targetId = e.targetId,
                actionId = e.actionId,
                author = e.author,
                deviceId = e.deviceId,
                createdAt = e.createdAt,
            )
        }
        val stickerRuleEntities = ArrayList<StickerRuleEntity>(
            batch.stickerRules.size + batch.unknownVersionStickerRules.size,
        )
        for (r in batch.stickerRules) {
            require(r.v == InkFormat.CURRENT_VERSION) {
                "batch.stickerRules only accepts v${InkFormat.CURRENT_VERSION} rules, got v${r.v} (id=${r.id})"
            }
            stickerRuleEntities.add(r.toEntity())
        }
        for (raw in batch.unknownVersionStickerRules) {
            require(raw.v > InkFormat.CURRENT_VERSION) {
                "batch.unknownVersionStickerRules only accepts v > ${InkFormat.CURRENT_VERSION}, got v${raw.v} (id=${raw.id})"
            }
            stickerRuleEntities.add(raw.toEntity())
        }
        val stickerEventEntities = batch.stickerEvents.map { it.toEntity() }
        val customStickerEntities = ArrayList<CustomStickerEntity>(
            batch.customStickers.size + batch.unknownVersionCustomStickers.size,
        )
        for (c in batch.customStickers) {
            require(c.v == InkFormat.CURRENT_VERSION) {
                "batch.customStickers only accepts v${InkFormat.CURRENT_VERSION} custom stickers, got v${c.v} (id=${c.id})"
            }
            customStickerEntities.add(c.toEntity())
        }
        for (raw in batch.unknownVersionCustomStickers) {
            require(raw.v > InkFormat.CURRENT_VERSION) {
                "batch.unknownVersionCustomStickers only accepts v > ${InkFormat.CURRENT_VERSION}, got v${raw.v} (id=${raw.id})"
            }
            customStickerEntities.add(raw.toEntity())
        }

        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            try {
                val result = db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        var insertedStrokes = 0
                        for (entity in strokeEntities) {
                            if (dao.insertStroke(entity) != -1L) insertedStrokes++
                        }
                        var insertedEvents = 0
                        for (entity in eventEntities) {
                            if (dao.insertEvent(entity) != -1L) insertedEvents++
                        }
                        var insertedStickerRules = 0
                        for (entity in stickerRuleEntities) {
                            if (dao.insertStickerRule(entity) != -1L) insertedStickerRules++
                        }
                        var insertedStickerEvents = 0
                        for (entity in stickerEventEntities) {
                            if (dao.insertStickerEvent(entity) != -1L) insertedStickerEvents++
                        }
                        var insertedCustomStickers = 0
                        for (entity in customStickerEntities) {
                            if (dao.insertCustomSticker(entity) != -1L) {
                                insertedCustomStickers++
                            } else if (entity.deletedAt != null) {
                                dao.markCustomStickerDeleted(entity.id, entity.deletedAt)
                            }
                        }
                        MergeResult(
                            insertedStrokes = insertedStrokes,
                            insertedEvents = insertedEvents,
                            insertedStickerRules = insertedStickerRules,
                            insertedStickerEvents = insertedStickerEvents,
                            insertedCustomStickers = insertedCustomStickers,
                        )
                    }
                }
                if (result.insertedStrokes > 0 ||
                    result.insertedEvents > 0 ||
                    result.insertedStickerRules > 0 ||
                    result.insertedStickerEvents > 0 ||
                    result.insertedCustomStickers > 0
                ) {
                    markWriteSucceeded()
                }
                WriteResult.Success(result)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /**
     * Reads a consistent snapshot of ALL strokes (including erased ones and future-version rows)
     * and ALL events for backup/export or sync.
     * Throws [IllegalStateException] if the database is unavailable.
     */
    suspend fun snapshot(): InkBatch = enqueue<InkBatch> {
        val db = ensureOpenOnActor()
            ?: throw IllegalStateException("InkStore database is not available (${_health.value})")
        try {
            db.useReaderConnection { transactor ->
                transactor.deferredTransaction {
                    val dao = db.inkDao()
                    val strokeRows = dao.getAllStrokes()
                    val eventRows = dao.getAllEvents()
                    val stickerRuleRows = dao.getAllStickerRules()
                    val stickerEventRows = dao.getAllStickerEvents()
                    val customStickerRows = dao.getAllCustomStickers()

                    val v1Strokes = ArrayList<InkStroke>(strokeRows.size)
                    val unknownStrokes = ArrayList<RawStroke>()
                    for (row in strokeRows) {
                        if (row.v <= InkFormat.CURRENT_VERSION) {
                            v1Strokes.add(row.toDomainStroke())
                        } else {
                            unknownStrokes.add(row.toRawStroke())
                        }
                    }
                    val events = eventRows.map { it.toDomainEvent() }

                    val v1StickerRules = ArrayList<StickerRule>(stickerRuleRows.size)
                    val unknownStickerRules = ArrayList<RawStickerRule>()
                    for (row in stickerRuleRows) {
                        if (row.v <= InkFormat.CURRENT_VERSION) {
                            v1StickerRules.add(row.toDomainStickerRule())
                        } else {
                            unknownStickerRules.add(row.toRawStickerRule())
                        }
                    }
                    val stickerEvents = stickerEventRows.map { it.toDomainStickerEvent() }

                    val v1CustomStickers = ArrayList<CustomSticker>(customStickerRows.size)
                    val unknownCustomStickers = ArrayList<RawCustomSticker>()
                    for (row in customStickerRows) {
                        if (row.v <= InkFormat.CURRENT_VERSION) {
                            v1CustomStickers.add(row.toDomainCustomSticker())
                        } else {
                            unknownCustomStickers.add(row.toRawCustomSticker())
                        }
                    }

                    InkBatch(
                        strokes = v1Strokes,
                        events = events,
                        unknownVersionStrokes = unknownStrokes,
                        stickerRules = v1StickerRules,
                        stickerEvents = stickerEvents,
                        unknownVersionStickerRules = unknownStickerRules,
                        customStickers = v1CustomStickers,
                        unknownVersionCustomStickers = unknownCustomStickers,
                    )
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            handleRuntimeError(e)
            throw e
        }
    }.await()

    /**
     * Clears the persisted [StoreHealth.RecoveredFromCorruption] state once the caregiver/user has been notified
     * (called by Story 10).
     */
    suspend fun acknowledgeRecovery() {
        enqueue {
            val db = ensureOpenOnActor()
            if (db != null) {
                try {
                    db.inkDao().deleteMeta(META_RECOVERY_CORRUPT_FILE)
                    unacknowledgedRecoveryFile = null
                    if (_health.value is StoreHealth.RecoveredFromCorruption) {
                        _health.value = StoreHealth.Healthy
                    }
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    handleRuntimeError(e)
                }
            }
        }.await()
    }

    /**
     * Deletes ALL strokes, ALL ink events, ALL sticker rules, ALL sticker events, and
     * `last_local_write_at` in ONE transaction, preserving `deviceId` and any unacknowledged
     * `recovery_corrupt_file` marker.
     */
    suspend fun clearAll(): WriteResult<Unit> {
        val deferred = enqueue {
            val db = ensureOpenOnActor()
                ?: return@enqueue unavailableResult()
            try {
                db.useWriterConnection { transactor ->
                    transactor.immediateTransaction {
                        val dao = db.inkDao()
                        dao.deleteAllEvents()
                        dao.deleteAllStrokes()
                        dao.deleteAllStickerEvents()
                        dao.deleteAllStickerRules()
                        dao.deleteAllCustomStickers()
                        dao.deleteMeta(META_LAST_LOCAL_WRITE)
                    }
                }
                markWriteSucceeded()
                WriteResult.Success(Unit)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                handleRuntimeError(e)
            }
        }
        return deferred.await()
    }

    /** Internal helper for instrumentation tests to verify PRAGMAs or set `max_page_count` on the real writer connection. */
    internal suspend fun <R> useWriterConnectionInternal(block: suspend (Transactor) -> R): R {
        return enqueue {
            val db = ensureOpenOnActor()
                ?: throw IllegalStateException("Database unavailable: ${_health.value}")
            db.useWriterConnection(block)
        }.await()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        stopProbe()
        probeScope.cancel()
        writeQueue.close()
        try {
            val latch = CountDownLatch(1)
            actorJob.invokeOnCompletion { latch.countDown() }
            latch.await(10, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            storeScope.cancel()
            writeExecutor.shutdown()
        }
    }

    private suspend fun ensureOpenOnActor(): InkDatabase? {
        if (closed.get()) return null
        val existing = currentDbOrNull()
        if (existing != null) return existing
        if (!openAttempted) {
            return tryOpenDatabase(allowCorruptionRecovery = true, stopProbeOnSuccess = true)
        }
        val healthNow = _health.value
        if (_dbState.value is DbState.Unavailable &&
            (healthNow is StoreHealth.StorageFull || healthNow is StoreHealth.Corrupted)
        ) {
            return tryOpenDatabase(allowCorruptionRecovery = false, stopProbeOnSuccess = true)
        }
        return null
    }

    private suspend fun tryOpenDatabase(
        allowCorruptionRecovery: Boolean,
        stopProbeOnSuccess: Boolean = true,
        updateHealthOnSuccess: Boolean = true,
    ): InkDatabase? {
        openAttempted = true
        dbFile.parentFile?.mkdirs()
        val candidate = buildDatabase()
        return try {
            verifyAndInitialize(candidate, updateHealth = updateHealthOnSuccess)
            _dbState.value = DbState.Ready(candidate)
            if (stopProbeOnSuccess) {
                stopProbe()
            }
            candidate
        } catch (e: Throwable) {
            if (e is CancellationException) {
                runCatching { candidate.close() }
                throw e
            }
            runCatching { candidate.close() }
            val code = extractSqliteErrorCode(e)
            val isCorruptAtOpen = allowCorruptionRecovery && (
                code == SQLITE_CORRUPT ||
                    code == SQLITE_NOTADB ||
                    e is QuickCheckCorruptException
                )
            if (isCorruptAtOpen) {
                recoverCorruptDatabaseOnOpen()
            } else {
                _dbState.value = DbState.Unavailable
                if (code == SQLITE_FULL) {
                    _health.value = StoreHealth.StorageFull
                } else {
                    _health.value = StoreHealth.Corrupted(e.message)
                }
                scheduleProbe()
                null
            }
        }
    }

    private suspend fun verifyAndInitialize(db: InkDatabase, updateHealth: Boolean = true) {
        // Opening via writer connection triggers Room schema verification, journal_mode=TRUNCATE, synchronous=FULL.
        // Avoid opening a write transaction when deviceId already exists so existing strokes remain readable even if disk is full.
        db.useWriterConnection { transactor ->
            val quickCheckResult = transactor.usePrepared("PRAGMA quick_check(1)") { stmt ->
                if (stmt.step()) stmt.getText(0) else ""
            }
            if (!quickCheckResult.equals("ok", ignoreCase = true)) {
                throw QuickCheckCorruptException("PRAGMA quick_check(1) returned: $quickCheckResult")
            }
        }
        val dao = db.inkDao()
        val existingDeviceId = dao.getMeta(META_DEVICE_ID)
        if (existingDeviceId == null) {
            db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    dao.insertMetaIfAbsent(InkMetaEntity(META_DEVICE_ID, newUuid()))
                }
            }
        }
        cachedDeviceId = existingDeviceId ?: dao.getMeta(META_DEVICE_ID)
        unacknowledgedRecoveryFile = dao.getMeta(META_RECOVERY_CORRUPT_FILE)
        if (updateHealth) {
            _health.value = restoredHealth()
        }
    }

    private suspend fun recoverCorruptDatabaseOnOpen(): InkDatabase? {
        var freshDb: InkDatabase? = null
        return try {
            val backupName = renameCorruptFiles(dbFile, clock())
            val db = buildDatabase()
            freshDb = db
            db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val dao = db.inkDao()
                    dao.insertMetaIfAbsent(InkMetaEntity(META_DEVICE_ID, newUuid()))
                    dao.upsertMeta(InkMetaEntity(META_RECOVERY_CORRUPT_FILE, backupName))
                }
            }
            val dao = db.inkDao()
            cachedDeviceId = dao.getMeta(META_DEVICE_ID)
            unacknowledgedRecoveryFile = backupName
            _dbState.value = DbState.Ready(db)
            _health.value = StoreHealth.RecoveredFromCorruption(backupName)
            stopProbe()
            db
        } catch (e: Throwable) {
            if (e is CancellationException) {
                runCatching { freshDb?.close() }
                throw e
            }
            runCatching { freshDb?.close() }
            _dbState.value = DbState.Unavailable
            val code = extractSqliteErrorCode(e)
            _health.value = if (code == SQLITE_FULL) StoreHealth.StorageFull else StoreHealth.Corrupted(e.message)
            scheduleProbe()
            null
        }
    }

    private fun buildDatabase(): InkDatabase {
        return Room.databaseBuilder<InkDatabase>(
            context = appContext,
            name = dbFile.absolutePath,
        )
            .addMigrations(
                InkDatabase.MIGRATION_1_2,
                InkDatabase.MIGRATION_2_3,
                InkDatabase.MIGRATION_3_4,
            )
            .setDriver(BundledSQLiteDriver())
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }

    private fun restoredHealth(): StoreHealth {
        val pendingRecovery = unacknowledgedRecoveryFile
        return if (pendingRecovery != null) {
            StoreHealth.RecoveredFromCorruption(pendingRecovery)
        } else {
            StoreHealth.Healthy
        }
    }

    private fun markWriteSucceeded() {
        val target = restoredHealth()
        if (_health.value != target) {
            _health.value = target
        }
        stopProbe()
    }

    private fun handleRuntimeError(e: Throwable): WriteResult<Nothing> {
        val code = extractSqliteErrorCode(e)
        return if (code == SQLITE_FULL) {
            _health.value = StoreHealth.StorageFull
            scheduleProbe()
            WriteResult.StorageFull
        } else {
            _health.value = StoreHealth.Corrupted(e.message)
            scheduleProbe()
            WriteResult.Failure(errorCode = code, message = e.message)
        }
    }

    private fun unavailableResult(): WriteResult<Nothing> = when (val h = _health.value) {
        is StoreHealth.StorageFull -> WriteResult.StorageFull
        is StoreHealth.Corrupted -> WriteResult.Failure(null, h.reason)
        else -> WriteResult.Failure(null, "Database unavailable")
    }

    private fun scheduleProbe() {
        if (closed.get() || probeIntervalMs <= 0L) return
        val existing = probeJob.get()
        if (existing?.isActive == true) return
        lateinit var candidate: Job
        candidate = probeScope.launch(start = CoroutineStart.LAZY) {
            try {
                while (isActive && !closed.get()) {
                    delay(probeIntervalMs)
                    val recovered = try {
                        enqueue { runHealthProbeOnActor() }.await()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        // Store closed while waiting for probe
                        true
                    }
                    if (recovered) break
                }
            } finally {
                probeJob.compareAndSet(candidate, null)
            }
        }
        if (probeJob.compareAndSet(existing, candidate)) {
            candidate.start()
        } else {
            candidate.cancel()
        }
    }

    private fun stopProbe() {
        probeJob.getAndSet(null)?.cancel()
    }

    private suspend fun runHealthProbeOnActor(): Boolean {
        if (closed.get()) return true
        val currentHealth = _health.value
        if (currentHealth !is StoreHealth.StorageFull && currentHealth !is StoreHealth.Corrupted) {
            return true
        }
        val db = currentDbOrNull()
            ?: tryOpenDatabase(
                allowCorruptionRecovery = false,
                stopProbeOnSuccess = false,
                updateHealthOnSuccess = false,
            )
            ?: return false

        return try {
            val probeStamp = clock().toString()
            db.useWriterConnection { transactor ->
                transactor.immediateTransaction {
                    val dao = db.inkDao()
                    // Write >1 page then shrink back within one transaction so SQLITE_FULL is faithfully probed
                    // while leaving zero bloat on disk once space is available.
                    dao.upsertMeta(InkMetaEntity(META_HEALTH_PROBE, PROBE_PADDING + probeStamp))
                    dao.upsertMeta(InkMetaEntity(META_HEALTH_PROBE, probeStamp))
                }
            }
            _health.value = restoredHealth()
            true
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            val code = extractSqliteErrorCode(e)
            _health.value = if (code == SQLITE_FULL) {
                StoreHealth.StorageFull
            } else {
                StoreHealth.Corrupted(e.message)
            }
            false
        }
    }

    private class QuickCheckCorruptException(message: String) : RuntimeException(message)

    companion object {
        const val DEFAULT_DB_NAME: String = "ink.db"
        const val DEFAULT_PROBE_INTERVAL_MS: Long = 60_000L

        internal const val META_DEVICE_ID: String = "deviceId"
        internal const val META_LAST_LOCAL_WRITE: String = "last_local_write_at"
        internal const val META_RECOVERY_CORRUPT_FILE: String = "recovery_corrupt_file"
        internal const val META_HEALTH_PROBE: String = "health_probe"

        private const val SQLITE_CORRUPT = 11
        private const val SQLITE_FULL = 13
        private const val SQLITE_NOTADB = 26

        // 16KB (~4 SQLite pages) ensures the probe only reports Healthy when enough space exists
        // for a real stroke commit; overwritten back to a tiny timestamp within the same transaction.
        private val PROBE_PADDING = "p".repeat(16_384) + ":"
        private val ERROR_CODE_REGEX = Regex("""Error code:\s*(\d+)""")
        private val ISO_DATE_PARAM_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
        private val CORRUPT_TS_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
            .withZone(ZoneOffset.UTC)

        private fun newUuid(): String = UUID.randomUUID().toString().lowercase()

        internal fun extractSqliteErrorCode(throwable: Throwable): Int? {
            var cur: Throwable? = throwable
            while (cur != null) {
                if (cur is SQLiteException) {
                    val match = cur.message?.let { ERROR_CODE_REGEX.find(it) }
                    val raw = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (raw != null) return raw and 0xFF
                }
                cur = cur.cause
            }
            return null
        }

        internal fun renameCorruptFiles(dbFile: File, nowMs: Long): String {
            val parent = dbFile.parentFile ?: File(".")
            val baseTimestamp = CORRUPT_TS_FORMATTER.format(Instant.ofEpochMilli(nowMs))
            var suffix = baseTimestamp
            var attempt = 0
            while (File(parent, "${dbFile.name}.corrupt-$suffix").exists()) {
                attempt++
                suffix = "$baseTimestamp-$attempt"
            }
            val backupBaseName = "${dbFile.name}.corrupt-$suffix"
            val targetDb = File(parent, backupBaseName)
            if (dbFile.exists()) {
                check(dbFile.renameTo(targetDb)) {
                    "Failed to rename corrupt database ${dbFile.absolutePath} to ${targetDb.absolutePath}"
                }
            }
            for (companionSuffix in listOf("-journal", "-wal", "-shm")) {
                val companion = File(parent, "${dbFile.name}$companionSuffix")
                if (companion.exists()) {
                    val targetCompanion = File(parent, "$backupBaseName$companionSuffix")
                    check(companion.renameTo(targetCompanion)) {
                        "Failed to rename companion file ${companion.absolutePath} to ${targetCompanion.absolutePath}"
                    }
                }
            }
            return backupBaseName
        }
    }
}

private fun StrokeEntity.toDomainStroke(): InkStroke = InkStroke(
    id = id,
    v = v,
    date = date,
    page = page,
    tool = tool,
    color = color,
    widthU = widthU,
    frameWidthUm = frameWidthUm,
    points = PointsCodec.decode(points),
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun StrokeEntity.toRawStroke(): RawStroke = RawStroke(
    id = id,
    v = v,
    date = date,
    page = page,
    tool = tool,
    color = color,
    widthU = widthU,
    frameWidthUm = frameWidthUm,
    pointsBlob = points.copyOf(),
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun InkEventEntity.toDomainEvent(): InkEvent = InkEvent(
    id = id,
    v = v,
    kind = kind,
    targetId = targetId,
    actionId = actionId,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun StickerRule.toEntity(): StickerRuleEntity = StickerRuleEntity(
    id = id,
    v = v,
    stickerType = stickerType,
    anchorDate = anchorDate,
    recurrence = recurrence,
    remind = remind,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
)

private fun RawStickerRule.toEntity(): StickerRuleEntity = StickerRuleEntity(
    id = id,
    v = v,
    stickerType = stickerType,
    anchorDate = anchorDate,
    recurrence = recurrence,
    remind = remind,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
)

private fun StickerEvent.toEntity(): StickerEventEntity = StickerEventEntity(
    id = id,
    v = v,
    ruleId = ruleId,
    kind = kind,
    targetId = targetId,
    effectiveDate = effectiveDate,
    actionId = actionId,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
)

private fun StickerRuleEntity.toDomainStickerRule(): StickerRule = StickerRule(
    id = id,
    v = v,
    stickerType = stickerType,
    anchorDate = anchorDate,
    recurrence = recurrence,
    remind = remind,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun StickerRuleEntity.toRawStickerRule(): RawStickerRule = RawStickerRule(
    id = id,
    v = v,
    stickerType = stickerType,
    anchorDate = anchorDate,
    recurrence = recurrence,
    remind = remind,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun StickerEventEntity.toDomainStickerEvent(): StickerEvent = StickerEvent(
    id = id,
    v = v,
    ruleId = ruleId,
    kind = kind,
    targetId = targetId,
    effectiveDate = effectiveDate,
    actionId = actionId,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun CustomSticker.toEntity(): CustomStickerEntity = CustomStickerEntity(
    id = id,
    v = v,
    label = label,
    iconKey = iconKey,
    colorKey = colorKey,
    deletedAt = deletedAt,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
)

private fun RawCustomSticker.toEntity(): CustomStickerEntity = CustomStickerEntity(
    id = id,
    v = v,
    label = label,
    iconKey = iconKey,
    colorKey = colorKey,
    deletedAt = deletedAt,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
)

private fun CustomStickerEntity.toDomainCustomSticker(): CustomSticker = CustomSticker(
    id = id,
    v = v,
    label = label,
    iconKey = iconKey,
    colorKey = colorKey,
    deletedAt = deletedAt,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)

private fun CustomStickerEntity.toRawCustomSticker(): RawCustomSticker = RawCustomSticker(
    id = id,
    v = v,
    label = label,
    iconKey = iconKey,
    colorKey = colorKey,
    deletedAt = deletedAt,
    author = author,
    deviceId = deviceId,
    createdAt = createdAt,
    seq = seq,
)
