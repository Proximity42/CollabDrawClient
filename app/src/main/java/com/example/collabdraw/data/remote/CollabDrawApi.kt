package com.example.collabdraw.data.remote

import com.example.collabdraw.data.remote.dto.AuthResponse
import com.example.collabdraw.data.remote.dto.BoardsResponse
import com.example.collabdraw.data.remote.dto.LoginRequest
import com.example.collabdraw.data.remote.dto.RegisterRequest
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface CollabDrawApi {

    @POST("api/register")
    suspend fun register(@Body request: RegisterRequest): AuthResponse

    @POST("api/login")
    suspend fun login(@Body request: LoginRequest): AuthResponse

    @GET("api/boards")
    suspend fun getBoards(): BoardsResponse
}
