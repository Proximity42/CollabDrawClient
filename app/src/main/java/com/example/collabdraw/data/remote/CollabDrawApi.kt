package com.example.collabdraw.data.remote

import com.example.collabdraw.data.remote.dto.AuthResponse
import com.example.collabdraw.data.remote.dto.BoardsResponse
import com.example.collabdraw.data.remote.dto.BoardResponse
import com.example.collabdraw.data.remote.dto.CreateBoardRequest
import com.example.collabdraw.data.remote.dto.CreateInviteResponse
import com.example.collabdraw.data.remote.dto.JoinBoardRequest
import com.example.collabdraw.data.remote.dto.LoginRequest
import com.example.collabdraw.data.remote.dto.RegisterRequest
import retrofit2.http.Body
import retrofit2.http.GET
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
}
