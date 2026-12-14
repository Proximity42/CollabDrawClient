package com.example.collabdraw.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BoardsResponse(
    val data: List<BoardDto> = emptyList()
)

@Serializable
data class BoardResponse(
    val data: BoardDto
)

@Serializable
data class CreateBoardRequest(
    val title: String,
    val description: String? = null,
    val visibility: String = "private"
)

@Serializable
data class BoardDto(
    val id: Long,
    val title: String,
    val description: String? = null,
    val visibility: String = "private",
    @SerialName("invite_code")
    val inviteCode: String? = null,
    @SerialName("preview_url")
    val previewUrl: String? = null,
    val version: Int = 1,
    @SerialName("owner_id")
    val ownerId: Long,
    val role: String? = null,
    val owner: UserDto? = null,
    @SerialName("inserted_at")
    val insertedAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null
)
