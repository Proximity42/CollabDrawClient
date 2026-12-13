package com.example.collabdraw.data.repository

import com.example.collabdraw.BuildConfig
import com.example.collabdraw.data.local.SessionDao
import com.example.collabdraw.data.local.SessionEntity
import com.example.collabdraw.data.remote.dto.UserDto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionState {
    data object Loading : SessionState
    data class Authenticated(val session: SessionEntity) : SessionState
    data object Unauthenticated : SessionState
}

@Singleton
class SessionRepository @Inject constructor(
    private val sessionDao: SessionDao
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)

    @Volatile
    private var current: SessionEntity? = null

    private var loaded = false

    val state: StateFlow<SessionState> = _state.asStateFlow()

    suspend fun restore() {
        mutex.withLock {
            if (loaded) return

            val session = sessionDao.get()
            current = session
            loaded = true

            _state.value =
                if (session != null && !session.accessToken.isNullOrBlank()) {
                    SessionState.Authenticated(session)
                } else {
                    SessionState.Unauthenticated
                }
        }
    }

    suspend fun save(token: String, user: UserDto) {
        mutex.withLock {
            val session =
                SessionEntity(
                    id = 1,
                    userId = user.id,
                    email = user.email,
                    displayName = user.displayName,
                    avatarUrl = user.avatarUrl,
                    accessToken = token,
                    baseUrl = BuildConfig.API_BASE_URL,
                    updatedAt = System.currentTimeMillis()
                )

            sessionDao.upsert(session)
            current = session
            loaded = true
            _state.value = SessionState.Authenticated(session)
        }
    }

    suspend fun clear() {
        mutex.withLock {
            sessionDao.clear()
            current = null
            loaded = true
            _state.value = SessionState.Unauthenticated
        }
    }

    fun token(): String? = current?.accessToken

    fun currentSession(): SessionEntity? = current
}
