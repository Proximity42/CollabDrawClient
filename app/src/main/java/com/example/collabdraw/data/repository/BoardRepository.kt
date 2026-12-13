package com.example.collabdraw.data.repository

import androidx.room.withTransaction
import com.example.collabdraw.data.local.AppDatabase
import com.example.collabdraw.data.local.BoardRole
import com.example.collabdraw.data.local.BoardSyncState
import com.example.collabdraw.data.local.CachedBoardDao
import com.example.collabdraw.data.local.CachedBoardEntity
import com.example.collabdraw.data.remote.CollabDrawApi
import com.example.collabdraw.data.remote.dto.BoardDto
import com.example.collabdraw.data.remote.safeApiCall
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class BoardRepository @Inject constructor(
    private val api: CollabDrawApi,
    private val database: AppDatabase,
    private val cachedBoardDao: CachedBoardDao,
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
