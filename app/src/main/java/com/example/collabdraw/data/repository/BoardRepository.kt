package com.example.collabdraw.data.repository

import androidx.room.withTransaction
import com.example.collabdraw.data.local.AppDatabase
import com.example.collabdraw.data.local.BoardRole
import com.example.collabdraw.data.local.BoardSyncState
import com.example.collabdraw.data.local.CachedBoardDao
import com.example.collabdraw.data.local.CachedBoardEntity
import com.example.collabdraw.data.local.CachedBoardObjectDao
import com.example.collabdraw.data.local.CachedBoardObjectEntity
import com.example.collabdraw.data.local.OperationType
import com.example.collabdraw.data.local.PendingOperationDao
import com.example.collabdraw.data.local.PendingOperationEntity
import com.example.collabdraw.data.local.PendingOperationState
import com.example.collabdraw.data.model.PendingStrokePayload
import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.model.StrokePayload
import com.example.collabdraw.data.model.toPayload
import com.example.collabdraw.data.model.toStroke
import com.example.collabdraw.data.remote.CollabDrawApi
import com.example.collabdraw.data.remote.dto.BoardDto
import com.example.collabdraw.data.remote.dto.BoardMemberDto
import com.example.collabdraw.data.remote.dto.BoardObjectDto
import com.example.collabdraw.data.remote.dto.CreateBoardRequest
import com.example.collabdraw.data.remote.dto.CreateInviteResponse
import com.example.collabdraw.data.remote.dto.JoinBoardRequest
import com.example.collabdraw.data.remote.dto.UpdateBoardRequest
import com.example.collabdraw.data.remote.dto.UpdateMemberRoleRequest
import com.example.collabdraw.data.remote.safeApiCall
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

data class OfflineSyncPlan(
    val strokes: List<Stroke>,
    val operations: List<PendingOperationEntity>
)

@Singleton
class BoardRepository @Inject constructor(
    private val api: CollabDrawApi,
    private val database: AppDatabase,
    private val cachedBoardDao: CachedBoardDao,
    private val cachedBoardObjectDao: CachedBoardObjectDao,
    private val pendingOperationDao: PendingOperationDao,
    private val json: Json,
    private val sessionRepository: SessionRepository
) {
    fun observeBoards(): Flow<List<CachedBoardEntity>> =
        cachedBoardDao.observeBoards()

    fun observePendingCount(boardId: String): Flow<Int> =
        pendingOperationDao.observeUnsyncedCount(boardId)

    suspend fun refreshBoards(): Result<Unit> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            val response = api.getBoards()
            val boards = response.data.map { it.toEntity() }

            database.withTransaction {
                val boardsWithDirtyState =
                    boards.map { board ->
                        val pendingCount = pendingOperationDao.countForBoard(board.boardId)

                        board.copy(
                            isDirty = pendingCount > 0,
                            syncState =
                                if (pendingCount > 0) {
                                    BoardSyncState.PENDING
                                } else {
                                    BoardSyncState.SYNCED
                                }
                        )
                    }

                cachedBoardDao.clear()
                cachedBoardDao.upsertAll(boardsWithDirtyState)
            }
        }

    suspend fun createBoard(
        title: String,
        description: String?,
        visibility: String
    ): Result<CachedBoardEntity> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            val response =
                api.createBoard(
                    CreateBoardRequest(
                        title = title.trim(),
                        description = description?.trim()?.takeIf { it.isNotEmpty() },
                        visibility = visibility
                    )
                )

            val board = response.data.toEntity()
            cachedBoardDao.upsert(board)
            board
        }

    suspend fun getBoard(boardId: String): CachedBoardEntity? =
        cachedBoardDao.getBoard(boardId)

    suspend fun createInvite(boardId: String): Result<CreateInviteResponse> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            val response = api.createInvite(boardId)
            val board = cachedBoardDao.getBoard(boardId)

            if (board != null) {
                cachedBoardDao.upsert(
                    board.copy(inviteCode = response.inviteCode)
                )
            }

            response
        }

    suspend fun joinBoard(inviteInput: String): Result<CachedBoardEntity> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            val inviteCode = extractInviteCode(inviteInput)
            check(inviteCode.isNotBlank()) { "Введите код приглашения" }

            val response = api.joinBoard(JoinBoardRequest(inviteCode))
            val board = response.data.toEntity()
            cachedBoardDao.upsert(board)
            board
        }

    fun extractInviteCode(input: String): String {
        val withoutQuery = input.trim().substringBefore("?").substringBefore("#")

        return withoutQuery
            .trimEnd('/')
            .substringAfterLast('/')
            .trim()
    }

    suspend fun updateBoard(
        boardId: String,
        title: String,
        description: String?
    ): Result<CachedBoardEntity> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            val response =
                api.updateBoard(
                    boardId,
                    UpdateBoardRequest(
                        title = title.trim(),
                        description = description?.trim() ?: ""
                    )
                )

            val board = response.data.toEntity()
            cachedBoardDao.upsert(board)
            board
        }

    suspend fun deleteBoard(boardId: String): Result<Unit> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            api.deleteBoard(boardId)

            database.withTransaction {
                pendingOperationDao.clearForBoard(boardId)
                cachedBoardObjectDao.deleteForBoard(boardId)
                cachedBoardDao.delete(boardId)
            }
        }

    suspend fun getMembers(boardId: String): Result<List<BoardMemberDto>> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            api.getBoardMembers(boardId).data
        }

    suspend fun updateMemberRole(
        boardId: String,
        userId: Long,
        role: String
    ): Result<BoardMemberDto> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            api.updateMemberRole(
                boardId,
                userId,
                UpdateMemberRoleRequest(role)
            ).data
        }

    suspend fun updateCachedBoardMetadata(
        boardId: String,
        title: String,
        description: String?
    ) {
        val board = cachedBoardDao.getBoard(boardId) ?: return

        cachedBoardDao.upsert(
            board.copy(
                title = title,
                description = description
            )
        )
    }

    suspend fun updateCachedBoardRole(
        boardId: String,
        role: String
    ) {
        val board = cachedBoardDao.getBoard(boardId) ?: return
        cachedBoardDao.upsert(board.copy(role = role))
    }

    suspend fun getStrokes(boardId: String): List<Stroke> =
        cachedBoardObjectDao.getObjects(boardId)
            .mapNotNull { it.toStroke() }

    suspend fun enqueueStroke(
        boardId: String,
        stroke: Stroke
    ): Result<PendingOperationEntity> =
        safeApiCall {
            val now = System.currentTimeMillis()
            val operation = newAddOperation(boardId, stroke, now)

            database.withTransaction {
                cachedBoardObjectDao.upsert(stroke.toLocalEntity(boardId, now))
                pendingOperationDao.insert(operation)
                updateBoardDirtyState(boardId)
            }

            operation
        }

    suspend fun enqueueClear(boardId: String): Result<PendingOperationEntity> =
        safeApiCall {
            val now = System.currentTimeMillis()

            val operation =
                PendingOperationEntity(
                    operationId = UUID.randomUUID().toString(),
                    boardId = boardId,
                    objectId = null,
                    opType = OperationType.CLEAR_BOARD,
                    payloadJson = "{}",
                    createdAt = now,
                    state = PendingOperationState.PENDING
                )

            database.withTransaction {
                cachedBoardObjectDao.deleteForBoard(boardId)
                pendingOperationDao.clearForBoard(boardId)
                pendingOperationDao.insert(operation)
                updateBoardDirtyState(boardId)
            }

            operation
        }

    suspend fun saveServerStroke(
        boardId: String,
        objectDto: BoardObjectDto
    ): Result<Unit> =
        safeApiCall {
            val now = System.currentTimeMillis()
            val entity =
                objectDto.toObjectEntity(boardId, now)
                    ?: error("Неподдерживаемый объект доски")

            database.withTransaction {
                cachedBoardObjectDao.upsert(entity)
                pendingOperationDao.deleteAddForObject(boardId, objectDto.objectId)
                updateBoardDirtyState(boardId)
            }
        }

    suspend fun acknowledgeOperation(operationId: String): Result<Unit> =
        safeApiCall {
            database.withTransaction {
                val operation =
                    pendingOperationDao.getByOperationId(operationId)
                        ?: return@withTransaction

                if (operation.opType == OperationType.ADD_OBJECT) {
                    operation.objectId?.let { objectId ->
                        val entity =
                            cachedBoardObjectDao.getObjects(operation.boardId)
                                .firstOrNull { it.objectId == objectId }

                        if (entity != null) {
                            val now = System.currentTimeMillis()
                            cachedBoardObjectDao.upsert(
                                entity.copy(
                                    serverUpdatedAt = now,
                                    updatedAt = now
                                )
                            )
                        }
                    }
                }

                pendingOperationDao.deleteByOperationId(operationId)
                updateBoardDirtyState(operation.boardId)
            }
        }

    suspend fun markOperationFailed(
        operationId: String,
        message: String
    ) {
        val operation = pendingOperationDao.getByOperationId(operationId) ?: return
        pendingOperationDao.scheduleRetry(operation.id, message)
    }

    suspend fun clearLocalObjects(boardId: String): Result<Unit> =
        safeApiCall {
            cachedBoardObjectDao.deleteForBoard(boardId)
        }

    suspend fun discardLocalChanges(boardId: String): Result<Unit> =
        safeApiCall {
            database.withTransaction {
                pendingOperationDao.clearForBoard(boardId)
                cachedBoardObjectDao.deleteForBoard(boardId)
                updateBoardDirtyState(boardId)
            }
        }

    suspend fun replaceWithServerState(
        boardId: String,
        serverObjects: List<BoardObjectDto>
    ): Result<List<Stroke>> =
        safeApiCall {
            database.withTransaction {
                val now = System.currentTimeMillis()
                val serverEntities =
                    serverObjects.mapNotNull { objectDto ->
                        objectDto.toObjectEntity(boardId, now)
                    }
                val serverStrokes =
                    serverObjects.mapNotNull { it.toStroke() }

                pendingOperationDao.clearForBoard(boardId)
                cachedBoardObjectDao.deleteForBoard(boardId)

                if (serverEntities.isNotEmpty()) {
                    cachedBoardObjectDao.upsertAll(serverEntities)
                }

                updateBoardDirtyState(boardId)

                serverStrokes.sortedWith(
                    compareBy({ it.zIndex }, { it.id })
                )
            }
        }

    suspend fun hasPendingOperation(operationId: String): Boolean =
        pendingOperationDao.getByOperationId(operationId) != null

    /**
     * Готовит план синхронизации после join/sync.
     *
     * - серверные объекты имеют приоритет для уже синхронизированных данных;
     * - pending-операции отправляются после применения серверного состояния;
     * - pending clear применяется, только если на сервере нет объектов
     *   новее этого clear (сравнение по updated_at / createdAt);
     * - локальные несинхронизированные объекты без pending-операции
     *   мигрируются в очередь автоматически.
     */
    suspend fun reconcileForSync(
        boardId: String,
        serverObjects: List<BoardObjectDto>
    ): OfflineSyncPlan =
        database.withTransaction {
            val now = System.currentTimeMillis()
            pendingOperationDao.resetInFlight()

            var pending =
                pendingOperationDao.getAllForBoard(boardId)
                    .sortedWith(compareBy({ it.createdAt }, { it.id }))

            val serverObjectsById =
                serverObjects
                    .filter { it.kind == "stroke" && it.payload != null }
                    .associateBy { it.objectId }

            val localObjects = cachedBoardObjectDao.getObjects(boardId)
            val pendingAddIds =
                pending
                    .filter { it.opType == OperationType.ADD_OBJECT }
                    .mapNotNull { it.objectId }
                    .toSet()

            val legacyOperations =
                localObjects
                    .filter {
                        it.kind == "stroke" &&
                            it.serverUpdatedAt == null &&
                            it.objectId !in pendingAddIds
                    }
                    .mapNotNull { entity ->
                        val stroke = entity.toStroke() ?: return@mapNotNull null
                        newAddOperation(boardId, stroke, now)
                    }

            if (legacyOperations.isNotEmpty()) {
                pendingOperationDao.insertAll(legacyOperations)
                pending =
                    (pending + legacyOperations)
                        .sortedWith(compareBy({ it.createdAt }, { it.id }))
            }

            val pendingClear =
                pending
                    .filter { it.opType == OperationType.CLEAR_BOARD }
                    .maxByOrNull { it.createdAt }

            val serverMaxUpdatedAt =
                serverObjectsById.values
                    .mapNotNull { it.updatedAt.toEpochMillis() }
                    .maxOrNull()

            val staleClear =
                pendingClear != null &&
                    serverMaxUpdatedAt != null &&
                    serverMaxUpdatedAt > pendingClear.createdAt

            if (staleClear) {
                val clear = requireNotNull(pendingClear)
                pendingOperationDao.deleteByOperationId(clear.operationId)
                pending = pending.filterNot { it.operationId == clear.operationId }
            }

            val clearKept = pendingClear != null && !staleClear

            if (!clearKept) {
                val pendingAdds =
                    pending.filter {
                        it.opType == OperationType.ADD_OBJECT && it.objectId != null
                    }

                val droppedOperations =
                    pendingAdds.filter { serverObjectsById.containsKey(it.objectId) }

                droppedOperations.forEach {
                    pendingOperationDao.deleteByOperationId(it.operationId)
                }

                val droppedIds = droppedOperations.map { it.operationId }.toSet()
                pending = pending.filterNot { it.operationId in droppedIds }
            }

            val remainingAdds =
                pending.filter {
                    it.opType == OperationType.ADD_OBJECT && it.objectId != null
                }

            val pendingStrokes = remainingAdds.mapNotNull { it.toQueuedStroke() }
            val pendingEntities =
                remainingAdds.mapNotNull { operation ->
                    operation.toQueuedStroke()?.toLocalEntity(boardId, now)
                }

            val serverStrokes =
                if (clearKept) {
                    emptyList()
                } else {
                    serverObjectsById.values.mapNotNull { it.toStroke() }
                }

            val serverEntities =
                if (clearKept) {
                    emptyList()
                } else {
                    serverObjectsById.values.mapNotNull {
                        it.toObjectEntity(boardId, now)
                    }
                }

            val desiredEntities =
                (serverEntities + pendingEntities).distinctBy { it.objectId }
            val desiredStrokes =
                (serverStrokes + pendingStrokes).distinctBy { it.id }

            cachedBoardObjectDao.deleteForBoard(boardId)

            if (desiredEntities.isNotEmpty()) {
                cachedBoardObjectDao.upsertAll(desiredEntities)
            }

            val hasPending = pending.isNotEmpty()
            cachedBoardDao.setSyncState(
                boardId,
                hasPending,
                if (hasPending) BoardSyncState.PENDING else BoardSyncState.SYNCED
            )

            OfflineSyncPlan(
                strokes =
                    desiredStrokes.sortedWith(
                        compareBy({ it.zIndex }, { it.id })
                    ),
                operations = pending
            )
        }

    fun strokeForOperation(operation: PendingOperationEntity): Stroke? =
        operation.toQueuedStroke()

    private suspend fun updateBoardDirtyState(boardId: String) {
        val pendingCount = pendingOperationDao.countForBoard(boardId)

        cachedBoardDao.setSyncState(
            boardId,
            pendingCount > 0,
            if (pendingCount > 0) BoardSyncState.PENDING else BoardSyncState.SYNCED
        )
    }

    private fun newAddOperation(
        boardId: String,
        stroke: Stroke,
        now: Long
    ): PendingOperationEntity =
        PendingOperationEntity(
            operationId = UUID.randomUUID().toString(),
            boardId = boardId,
            objectId = stroke.id,
            opType = OperationType.ADD_OBJECT,
            payloadJson =
                json.encodeToString(
                    PendingStrokePayload.serializer(),
                    PendingStrokePayload(
                        zIndex = stroke.zIndex,
                        stroke = stroke.toPayload()
                    )
                ),
            createdAt = now,
            state = PendingOperationState.PENDING
        )

    private fun PendingOperationEntity.toQueuedStroke(): Stroke? {
        if (opType != OperationType.ADD_OBJECT) return null

        val objectId = objectId ?: return null
        val payload =
            runCatching {
                json.decodeFromString(
                    PendingStrokePayload.serializer(),
                    payloadJson
                )
            }.getOrNull() ?: return null

        return payload.stroke.toStroke(objectId, payload.zIndex)
    }

    private fun Stroke.toLocalEntity(
        boardId: String,
        now: Long
    ): CachedBoardObjectEntity =
        CachedBoardObjectEntity(
            boardId = boardId,
            objectId = id,
            kind = "stroke",
            payloadJson =
                json.encodeToString(
                    StrokePayload.serializer(),
                    toPayload()
                ),
            zIndex = zIndex,
            version = 1,
            isDeleted = false,
            updatedAt = now,
            serverUpdatedAt = null
        )

    private fun CachedBoardObjectEntity.toStroke(): Stroke? {
        if (kind != "stroke") return null

        return runCatching {
            json.decodeFromString(
                StrokePayload.serializer(),
                payloadJson
            ).toStroke(objectId, zIndex)
        }.getOrNull()
    }

    private fun BoardObjectDto.toObjectEntity(
        boardId: String,
        now: Long
    ): CachedBoardObjectEntity? {
        val payload = payload ?: return null
        if (kind != "stroke") return null

        return CachedBoardObjectEntity(
            boardId = boardId,
            objectId = objectId,
            kind = kind,
            payloadJson =
                json.encodeToString(
                    StrokePayload.serializer(),
                    payload
                ),
            zIndex = zIndex,
            version = version.toLong(),
            isDeleted = false,
            updatedAt = now,
            serverUpdatedAt = now
        )
    }

    private fun BoardDto.toEntity(): CachedBoardEntity {
        val now = System.currentTimeMillis()

        return CachedBoardEntity(
            boardId = id.toString(),
            serverId = id,
            title = title,
            description = description,
            ownerId = ownerId,
            ownerName = owner?.displayName,
            role = role ?: BoardRole.VIEWER,
            visibility = visibility,
            inviteCode = inviteCode,
            previewPath = null,
            createdAt = insertedAt.toEpochMillis() ?: now,
            serverUpdatedAt = updatedAt.toEpochMillis() ?: now,
            lastOpenedAt = 0L,
            cachedAt = now,
            serverVersion = version.toLong(),
            lastOperationId = 0L,
            isDirty = false,
            syncState = BoardSyncState.SYNCED
        )
    }

    private fun String?.toEpochMillis(): Long? =
        this?.let {
            runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
        }
}
