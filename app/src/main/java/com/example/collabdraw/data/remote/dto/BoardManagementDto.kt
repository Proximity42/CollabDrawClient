package com.example.collabdraw.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UpdateBoardRequest(
    val title: String? = null,
    val description: String? = null,
    val visibility: String? = null
)

@Serializable
data class BoardMemberDto(
    @SerialName("user_id")
    val userId: Long,
    val role: String,
    @SerialName("display_name")
    val displayName: String? = null,
    val email: String? = null
)

@Serializable
data class BoardMembersResponse(
    val data: List<BoardMemberDto> = emptyList()
)

@Serializable
data class BoardMemberResponse(
    val data: BoardMemberDto
)

@Serializable
data class UpdateMemberRoleRequest(
    val role: String
)

@Serializable
data class OkResponse(
    val ok: Boolean = true
)
