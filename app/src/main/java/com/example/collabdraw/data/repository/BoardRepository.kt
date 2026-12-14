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
import com.example.collabdraw.data.remote.dto.CreateBoardRequest
import com.example.collabdraw.data.remote.safeApiCall
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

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
            .filter { it.kind == "stroke" }
            .mapNotNull { objectEntity ->
                runCatching {
                    json.decodeFromString(
                        StrokePayload.serializer(),
                        objectEntity.payloadJson
                    ).toStroke(objectEntity.objectId)
                }.getOrNull()
            }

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

    suspend fun clearBoard(boardId: String): Result<Unit> =
        safeApiCall {
            cachedBoardObjectDao.deleteForBoard(boardId)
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
