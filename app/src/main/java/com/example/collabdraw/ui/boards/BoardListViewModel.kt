package com.example.collabdraw.ui.boards

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.collabdraw.data.local.CachedBoardEntity
import com.example.collabdraw.data.repository.AuthRepository
import com.example.collabdraw.data.repository.BoardRepository
import com.example.collabdraw.data.repository.SessionRepository
import com.example.collabdraw.ui.common.isUnauthorized
import com.example.collabdraw.ui.common.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BoardListUiState(
    val boards: List<CachedBoardEntity> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val isCreatingBoard: Boolean = false,
    val createError: String? = null,
    val createdBoardId: String? = null
)

@HiltViewModel
class BoardListViewModel @Inject constructor(
    private val boardRepository: BoardRepository,
    private val authRepository: AuthRepository,
    private val sessionRepository: SessionRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BoardListUiState())
    val uiState = _uiState.asStateFlow()

    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            sessionRepository.restore()
            boardRepository.observeBoards().collect { boards ->
                _uiState.update { it.copy(boards = boards) }
            }
        }

        refresh()
    }

    fun refresh() {
        if (_uiState.value.isLoading) return

        refreshJob?.cancel()
        refreshJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, error = null) }

                val result = boardRepository.refreshBoards()

                result.fold(
                    onSuccess = {
                        _uiState.update { it.copy(isLoading = false) }
                    },
                    onFailure = { error ->
                        if (error.isUnauthorized()) {
                            authRepository.logout()
                        } else {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = error.toUserMessage()
                                )
                            }
                        }
                    }
                )
            }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun createBoard(
        title: String,
        description: String?,
        visibility: String
    ) {
        if (_uiState.value.isCreatingBoard) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCreatingBoard = true,
                    createError = null
                )
            }

            boardRepository.createBoard(title, description, visibility)
                .fold(
                    onSuccess = { board ->
                        _uiState.update {
                            it.copy(
                                isCreatingBoard = false,
                                createdBoardId = board.boardId
                            )
                        }
                    },
                    onFailure = { error ->
                        if (error.isUnauthorized()) {
                            authRepository.logout()
                        } else {
                            _uiState.update {
                                it.copy(
                                    isCreatingBoard = false,
                                    createError = error.toUserMessage()
                                )
                            }
                        }
                    }
                )
        }
    }

    fun consumeCreatedBoard() {
        _uiState.update { it.copy(createdBoardId = null) }
    }

    fun clearCreateError() {
        _uiState.update { it.copy(createError = null) }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
        }
    }
}
