package com.example.collabdraw.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedBoardDao {

    @Query("SELECT * FROM cached_boards ORDER BY serverUpdatedAt DESC")
    fun observeBoards(): Flow<List<CachedBoardEntity>>

    @Query("SELECT * FROM cached_boards WHERE boardId = :boardId LIMIT 1")
    suspend fun getBoard(boardId: String): CachedBoardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(board: CachedBoardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(boards: List<CachedBoardEntity>)

    @Query("UPDATE cached_boards SET lastOpenedAt = :timestamp WHERE boardId = :boardId")
    suspend fun touch(boardId: String, timestamp: Long)

    @Query(
        "UPDATE cached_boards " +
            "SET isDirty = :isDirty, syncState = :syncState " +
            "WHERE boardId = :boardId"
    )
    suspend fun setSyncState(boardId: String, isDirty: Boolean, syncState: String)

    @Query("DELETE FROM cached_boards WHERE boardId = :boardId")
    suspend fun delete(boardId: String)

    @Query("DELETE FROM cached_boards")
    suspend fun clear()
}

@Dao
interface CachedBoardObjectDao {

    @Query(
        "SELECT * FROM cached_board_objects " +
            "WHERE boardId = :boardId AND isDeleted = 0 " +
            "ORDER BY zIndex ASC, objectId ASC"
    )
    fun observeObjects(boardId: String): Flow<List<CachedBoardObjectEntity>>

    @Query(
        "SELECT * FROM cached_board_objects " +
            "WHERE boardId = :boardId AND updatedAt > :updatedAfter " +
            "ORDER BY updatedAt ASC"
    )
    suspend fun getUpdatedAfter(
        boardId: String,
        updatedAfter: Long
    ): List<CachedBoardObjectEntity>

    @Query(
        "SELECT * FROM cached_board_objects " +
            "WHERE boardId = :boardId AND isDeleted = 0 " +
            "ORDER BY zIndex ASC, objectId ASC"
    )
    suspend fun getObjects(boardId: String): List<CachedBoardObjectEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedBoardObjectEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(objects: List<CachedBoardObjectEntity>)

    @Query(
        "DELETE FROM cached_board_objects " +
            "WHERE boardId = :boardId AND objectId = :objectId"
    )
    suspend fun delete(boardId: String, objectId: String)

    @Query("DELETE FROM cached_board_objects WHERE boardId = :boardId")
    suspend fun deleteForBoard(boardId: String)

    @Query(
        "DELETE FROM cached_board_objects " +
            "WHERE boardId = :boardId AND isDeleted = 1 AND updatedAt <= :before"
    )
    suspend fun purgeDeletedBefore(boardId: String, before: Long)

}

@Dao
interface PendingOperationDao {

    @Query(
        "SELECT * FROM pending_operations " +
            "WHERE boardId = :boardId AND state = :state " +
            "ORDER BY createdAt ASC, id ASC"
    )
    suspend fun getForBoard(
        boardId: String,
        state: String
    ): List<PendingOperationEntity>

    @Query(
        "SELECT * FROM pending_operations " +
            "WHERE state = 'pending' " +
            "ORDER BY createdAt ASC, id ASC LIMIT :limit"
    )
    suspend fun nextBatch(limit: Int): List<PendingOperationEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(operation: PendingOperationEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(operations: List<PendingOperationEntity>)

    @Query("SELECT * FROM pending_operations WHERE operationId = :operationId LIMIT 1")
    suspend fun getByOperationId(operationId: String): PendingOperationEntity?

    @Query("SELECT * FROM pending_operations WHERE boardId = :boardId ORDER BY createdAt ASC, id ASC")
    suspend fun getAllForBoard(boardId: String): List<PendingOperationEntity>

    @Query("SELECT COUNT(*) FROM pending_operations WHERE boardId = :boardId")
    suspend fun countForBoard(boardId: String): Int

    @Query("DELETE FROM pending_operations WHERE operationId = :operationId")
    suspend fun deleteByOperationId(operationId: String)

    @Query(
        "DELETE FROM pending_operations " +
            "WHERE boardId = :boardId AND objectId = :objectId AND opType = 'add_object'"
    )
    suspend fun deleteAddForObject(boardId: String, objectId: String)

    @Query("UPDATE pending_operations SET state = 'in_flight' WHERE id IN (:ids)")
    suspend fun markInFlight(ids: List<Long>)

    @Query(
        "UPDATE pending_operations " +
            "SET state = 'pending', " +
            "retryCount = retryCount + 1, " +
            "lastError = :error " +
            "WHERE id = :id"
    )
    suspend fun scheduleRetry(id: Long, error: String?)

    @Query("DELETE FROM pending_operations WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("UPDATE pending_operations SET state = 'pending' WHERE state = 'in_flight'")
    suspend fun resetInFlight()

    @Query(
        "SELECT COUNT(*) FROM pending_operations " +
            "WHERE boardId = :boardId " +
            "AND state IN ('pending', 'in_flight')"
    )
    fun observeUnsyncedCount(boardId: String): Flow<Int>

    @Query("DELETE FROM pending_operations WHERE boardId = :boardId")
    suspend fun clearForBoard(boardId: String)

    @Query("DELETE FROM pending_operations")
    suspend fun clearAll()
}

@Dao
interface LocalBoardDao {

    @Query("SELECT * FROM local_boards ORDER BY updatedAt DESC")
    fun observeBoards(): Flow<List<LocalBoardEntity>>

    @Query("SELECT * FROM local_boards WHERE localId = :localId LIMIT 1")
    suspend fun getBoard(localId: String): LocalBoardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(board: LocalBoardEntity)

    @Query(
        "UPDATE local_boards " +
            "SET syncState = :syncState, " +
            "lastError = :error, " +
            "serverId = :serverId, " +
            "updatedAt = :updatedAt " +
            "WHERE localId = :localId"
    )
    suspend fun updateSyncState(
        localId: String,
        syncState: String,
        error: String?,
        serverId: Long?,
        updatedAt: Long
    )

    @Query("DELETE FROM local_boards WHERE localId = :localId")
    suspend fun delete(localId: String)
}

@Dao
interface SessionDao {

    @Query("SELECT * FROM session WHERE id = 1 LIMIT 1")
    fun observe(): Flow<SessionEntity?>

    @Query("SELECT * FROM session WHERE id = 1 LIMIT 1")
    suspend fun get(): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: SessionEntity)

    @Query("DELETE FROM session")
    suspend fun clear()
}

@Dao
interface AppSettingsDao {

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    fun observe(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun get(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: AppSettingsEntity)
}
