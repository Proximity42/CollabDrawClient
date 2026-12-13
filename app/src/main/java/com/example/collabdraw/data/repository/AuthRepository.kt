package com.example.collabdraw.data.repository

import com.example.collabdraw.data.local.CachedBoardDao
import com.example.collabdraw.data.remote.CollabDrawApi
import com.example.collabdraw.data.remote.dto.LoginRequest
import com.example.collabdraw.data.remote.dto.RegisterRequest
import com.example.collabdraw.data.remote.safeApiCall
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepository @Inject constructor(
    private val api: CollabDrawApi,
    private val sessionRepository: SessionRepository,
    private val cachedBoardDao: CachedBoardDao
) {
    suspend fun login(email: String, password: String): Result<Unit> =
        safeApiCall {
            val response =
                api.login(
                    LoginRequest(
                        email = email.trim(),
                        password = password
                    )
                )

            cachedBoardDao.clear()
            sessionRepository.save(response.token, response.user)
        }

    suspend fun register(
        email: String,
        password: String,
        displayName: String
    ): Result<Unit> =
        safeApiCall {
            val response =
                api.register(
                    RegisterRequest(
                        email = email.trim(),
                        password = password,
                        displayName = displayName.trim()
                    )
                )

            cachedBoardDao.clear()
            sessionRepository.save(response.token, response.user)
        }

    suspend fun logout() {
        cachedBoardDao.clear()
        sessionRepository.clear()
    }
}
