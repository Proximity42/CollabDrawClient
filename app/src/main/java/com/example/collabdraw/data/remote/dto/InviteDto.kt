package com.example.collabdraw.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CreateInviteResponse(
    @SerialName("invite_code")
    val inviteCode: String,
    @SerialName("invite_link")
    val inviteLink: String? = null
)

@Serializable
data class JoinBoardRequest(
    @SerialName("invite_code")
    val inviteCode: String
)
