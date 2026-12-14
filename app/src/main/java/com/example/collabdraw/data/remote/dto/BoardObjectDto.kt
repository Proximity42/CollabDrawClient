package com.example.collabdraw.data.remote.dto

import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.model.StrokePayload
import com.example.collabdraw.data.model.toStroke
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BoardObjectDto(
    @SerialName("object_id")
    val objectId: String,
    val kind: String = "stroke",
    val payload: StrokePayload? = null,
    @SerialName("z_index")
    val zIndex: Int = 0,
    val version: Int = 1,
    @SerialName("created_by_id")
    val createdById: Long? = null,
    @SerialName("updated_by_id")
    val updatedById: Long? = null,
    @SerialName("inserted_at")
    val insertedAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null
) {
    fun toStroke(): Stroke? =
        if (kind == "stroke") {
            payload?.toStroke(objectId, zIndex)
        } else {
            null
        }
}

@Serializable
data class BoardJoinResponse(
    @SerialName("board_id")
    val boardId: Long? = null,
    val role: String? = null,
    val objects: List<BoardObjectDto> = emptyList()
)
