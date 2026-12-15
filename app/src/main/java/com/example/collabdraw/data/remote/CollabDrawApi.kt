package com.example.collabdraw.data.remote

import com.example.collabdraw.data.remote.dto.AuthResponse
import com.example.collabdraw.data.remote.dto.BoardMemberResponse
import com.example.collabdraw.data.remote.dto.BoardMembersResponse
import com.example.collabdraw.data.remote.dto.BoardsResponse
import com.example.collabdraw.data.remote.dto.BoardResponse
import com.example.collabdraw.data.remote.dto.CreateBoardRequest
import com.example.collabdraw.data.remote.dto.CreateInviteResponse
import com.example.collabdraw.data.remote.dto.JoinBoardRequest
import com.example.collabdraw.data.remote.dto.LoginRequest
import com.example.collabdraw.data.remote.dto.OkResponse
import com.example.collabdraw.data.remote.dto.RegisterRequest
import com.example.collabdraw.data.remote.dto.UpdateBoardRequest
import com.example.collabdraw.data.remote.dto.UpdateMemberRoleRequest
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.POST

interface CollabDrawApi {

    @POST("api/register")
    suspend fun register(@Body request: RegisterRequest): AuthResponse

    @POST("api/login")
    suspend fun login(@Body request: LoginRequest): AuthResponse

    @GET("api/boards")
    suspend fun getBoards(): BoardsResponse

    @POST("api/boards")
    suspend fun createBoard(@Body request: CreateBoardRequest): BoardResponse

    @POST("api/boards/{id}/invite")
    suspend fun createInvite(@Path("id") boardId: String): CreateInviteResponse

    @POST("api/boards/join")
    suspend fun joinBoard(@Body request: JoinBoardRequest): BoardResponse

    @PATCH("api/boards/{id}")
    suspend fun updateBoard(
        @Path("id") boardId: String,
        @Body request: UpdateBoardRequest
    ): BoardResponse

    @DELETE("api/boards/{id}")
    suspend fun deleteBoard(@Path("id") boardId: String): OkResponse

    @GET("api/boards/{id}/members")
    suspend fun getBoardMembers(@Path("id") boardId: String): BoardMembersResponse

    @PATCH("api/boards/{id}/members/{userId}")
    suspend fun updateMemberRole(
        @Path("id") boardId: String,
        @Path("userId") userId: Long,
        @Body request: UpdateMemberRoleRequest
    ): BoardMemberResponse
}
