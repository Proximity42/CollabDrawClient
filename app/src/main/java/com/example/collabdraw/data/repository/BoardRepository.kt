package com.example.collabdraw.data.repository

import androidx.room.withTransaction
import com.example.collabdraw.data.local.AppDatabase
import com.example.collabdraw.data.local.BoardRole
import com.example.collabdraw.data.local.BoardSyncState
import com.example.collabdraw.data.local.CachedBoardDao
import com.example.collabdraw.data.local.CachedBoardEntity
import com.example.collabdraw.data.local.CachedBoardObjectDao
import com.example.collabdraw.data.local.CachedBoardObjectEntity
import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.model.StrokePayload
import com.example.collabdraw.data.model.toPayload
import com.example.collabdraw.data.model.toStroke
import com.example.collabdraw.data.remote.CollabDrawApi
import com.example.collabdraw.data.remote.dto.BoardDto
import com.example.collabdraw.data.remote.dto.BoardObjectDto
import com.example.collabdraw.data.remote.dto.CreateBoardRequest
import com.example.collabdraw.data.remote.safeApiCall
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

data class BoardSyncResult(
    val strokes: List<Stroke>,
    val unsynced: List<Stroke>
)

@Singleton
class BoardRepository @Inject constructor(
    private val api: CollabDrawApi,
    private val database: AppDatabase,
    private val cachedBoardDao: CachedBoardDao,
    private val cachedBoardObjectDao: CachedBoardObjectDao,
    private val json: Json,
    private val sessionRepository: SessionRepository
) {
    fun observeBoards(): Flow<List<CachedBoardEntity>> =
        cachedBoardDao.observeBoards()

    suspend fun refreshBoards(): Result<Unit> =
        safeApiCall {
            sessionRepository.restore()

            check(!sessionRepository.token().isNullOrBlank()) {
                "Нет активной сессии"
            }

            val response = api.getBoards()
            val boards = response.data.map { it.toEntity() }

            database.withTransaction {
                cachedBoardDao.clear()
                cachedBoardDao.upsertAll(boards)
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

    suspend fun getStrokes(boardId: String): List<Stroke> =
        cachedBoardObjectDao.getObjects(boardId)
            .mapNotNull { it.toStroke() }

    suspend fun saveStroke(
        boardId: String,
        stroke: Stroke,
        zIndex: Int
    ): Result<Unit> =
        safeApiCall {
            val payload =
                json.encodeToString(
                    StrokePayload.serializer(),
                    stroke.toPayload()
                )

            cachedBoardObjectDao.upsert(
                CachedBoardObjectEntity(
                    boardId = boardId,
                    objectId = stroke.id,
                    kind = "stroke",
                    payloadJson = payload,
                    zIndex = zIndex,
                    version = 1,
                    isDeleted = false,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    suspend fun saveServerStroke(
        boardId: String,
        objectDto: BoardObjectDto
    ): Result<Unit> =
        safeApiCall {
            val now = System.currentTimeMillis()
            val entity = objectDto.toObjectEntity(boardId, now)
                ?: error("Неподдерживаемый объект доски")

            cachedBoardObjectDao.upsert(entity)
        }

    /**
     * Синхронизирует локальный кэш с состоянием, полученным при join.
     *
     * Сервер является источником истины для уже синхронизированных объектов.
     * Локальные объекты с serverUpdatedAt = null считаются несинхронизированными
     * и остаются в кэше — их нужно отправить после подключения.
     */
    suspend fun syncFromServer(
        boardId: String,
        objects: List<BoardObjectDto>
    ): BoardSyncResult =
        database.withTransaction {
            val now = System.currentTimeMillis()
            val serverObjects =
                objects
                    .filter { it.kind == "stroke" && it.payload != null }
                    .associateBy { it.objectId }

            val localObjects = cachedBoardObjectDao.getObjects(boardId)

            localObjects.forEach { local ->
                val missingOnServer =
                    local.kind == "stroke" &&
                        local.serverUpdatedAt != null &&
                        !serverObjects.containsKey(local.objectId)

                if (missingOnServer) {
                    cachedBoardObjectDao.delete(boardId, local.objectId)
                }
            }

            val serverEntities =
                serverObjects.values.mapNotNull {
                    it.toObjectEntity(boardId, now)
                }

            if (serverEntities.isNotEmpty()) {
                cachedBoardObjectDao.upsertAll(serverEntities)
            }

            val unsyncedObjects =
                localObjects
                    .filter {
                        it.kind == "stroke" &&
                            it.serverUpdatedAt == null &&
                            !serverObjects.containsKey(it.objectId)
                    }
                    .mapNotNull { it.toStroke() }

            val serverStrokes =
                serverObjects.values.mapNotNull { it.toStroke() }

            BoardSyncResult(
                strokes = (serverStrokes + unsyncedObjects)
                    .sortedWith(compareBy({ it.zIndex }, { it.id })),
                unsynced = unsyncedObjects
            )
        }

    suspend fun clearBoard(boardId: String): Result<Unit> =
        safeApiCall {
            cachedBoardObjectDao.deleteForBoard(boardId)
        }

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
