package com.example.collabdraw.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cached_boards",
    indices = [
        Index(value = ["serverId"], unique = true),
        Index(value = ["serverUpdatedAt"]),
        Index(value = ["lastOpenedAt"])
    ]
)
data class CachedBoardEntity(
    @PrimaryKey val boardId: String,
    val serverId: Long,
    val title: String,
    val description: String?,
    val ownerId: Long,
    val ownerName: String?,
    val role: String,
    val visibility: String,
    val inviteCode: String?,
    val previewPath: String?,
    val createdAt: Long,
    val serverUpdatedAt: Long,
    val lastOpenedAt: Long,
    val cachedAt: Long,
    val serverVersion: Long,
    val lastOperationId: Long,
    val isDirty: Boolean,
    val syncState: String
)

@Entity(
    tableName = "cached_board_objects",
    primaryKeys = ["boardId", "objectId"],
    indices = [
        Index(value = ["boardId"]),
        Index(value = ["boardId", "updatedAt"])
    ]
)
data class CachedBoardObjectEntity(
    val boardId: String,
    val objectId: String,
    val kind: String,
    val payloadJson: String,
    val zIndex: Int = 0,
    val version: Long = 1,
    val isDeleted: Boolean = false,
    val updatedAt: Long,
    val serverUpdatedAt: Long? = null
)

@Entity(
    tableName = "pending_operations",
    indices = [
        Index(value = ["boardId"]),
        Index(value = ["state", "createdAt"]),
        Index(value = ["operationId"], unique = true)
    ]
)
data class PendingOperationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val operationId: String,
    val boardId: String,
    val objectId: String?,
    val opType: String,
    val payloadJson: String,
    val createdAt: Long,
    val state: String,
    val retryCount: Int = 0,
    val lastError: String? = null
)

@Entity(
    tableName = "local_boards",
    indices = [
        Index(value = ["updatedAt"]),
        Index(value = ["syncState"])
    ]
)
data class LocalBoardEntity(
    @PrimaryKey val localId: String,
    val title: String,
    val description: String?,
    val visibility: String,
    val ownerId: Long,
    val previewPath: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val syncState: String,
    val lastError: String? = null,
    val serverId: Long? = null
)

@Entity(tableName = "session")
data class SessionEntity(
    @PrimaryKey val id: Int = 1,
    val userId: Long? = null,
    val email: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val tokenExpiresAt: Long? = null,
    val baseUrl: String? = null,
    val updatedAt: Long
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val theme: String = ThemeMode.SYSTEM,
    val lastTool: String = "brush",
    val lastColorArgb: Long = 0xFF000000L,
    val lastBrushWidth: Float = 4f,
    val recentColorsJson: String = "[]",
    val recentBrushesJson: String = "[]",
    val updatedAt: Long
)
