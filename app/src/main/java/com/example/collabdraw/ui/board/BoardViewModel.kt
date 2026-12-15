package com.example.collabdraw.ui.board

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.collabdraw.data.local.BoardRole
import com.example.collabdraw.data.local.OperationType
import com.example.collabdraw.data.model.Stroke
import com.example.collabdraw.data.remote.BoardConnectionState
import com.example.collabdraw.data.remote.BoardSocketClient
import com.example.collabdraw.data.remote.BoardSocketEvent
import com.example.collabdraw.data.repository.BoardRepository
import com.example.collabdraw.ui.common.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BoardUiState(
    val isLoading: Boolean = true,
    val boardFound: Boolean = true,
    val title: String = "",
    val strokes: List<Stroke> = emptyList(),
    val error: String? = null,
    val connectionState: BoardConnectionState = BoardConnectionState.CONNECTING,
    val role: String? = null,
    val pendingCount: Int = 0,
    val inviteCode: String? = null,
    val inviteLink: String? = null,
    val isInviteLoading: Boolean = false,
    val inviteError: String? = null,
    val showInviteDialog: Boolean = false
) {
    val canEdit: Boolean
        get() = role != BoardRole.VIEWER

    val isOwner: Boolean
        get() = role == BoardRole.OWNER
}

@HiltViewModel
class BoardViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val boardRepository: BoardRepository,
    private val socketClient: BoardSocketClient
) : ViewModel() {

    private val boardId: String = savedStateHandle.get<String>("boardId").orEmpty()

    private val _uiState = MutableStateFlow(BoardUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            launch {
                socketClient.events.collect { event ->
                    handleSocketEvent(event)
                }
            }

            launch {
                boardRepository.observePendingCount(boardId).collect { count ->
                    _uiState.update { it.copy(pendingCount = count) }
                }
            }

            loadBoard()
        }
    }

    override fun onCleared() {
        socketClient.disconnect()
        super.onCleared()
    }

    private suspend fun loadBoard() {
        val board = boardRepository.getBoard(boardId)

        if (board == null) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    boardFound = false,
                    connectionState = BoardConnectionState.DISCONNECTED
                )
            }
            return
        }

        val strokes = boardRepository.getStrokes(boardId)

        _uiState.update {
            it.copy(
                isLoading = false,
                title = board.title,
                strokes = strokes,
                role = board.role,
                inviteCode = board.inviteCode,
                inviteLink = board.inviteCode?.let { "collabdraw://invite/$it" }
            )
        }

        socketClient.connect(boardId)
    }

    fun addStroke(stroke: Stroke) {
        if (!_uiState.value.canEdit) return

        val zIndex =
            (_uiState.value.strokes.maxOfOrNull { it.zIndex } ?: -1) + 1
        val strokeWithIndex = stroke.copy(zIndex = zIndex)

        _uiState.update {
            it.copy(strokes = it.strokes + strokeWithIndex)
        }

        viewModelScope.launch {
            boardRepository.enqueueStroke(boardId, strokeWithIndex)
                .onSuccess { operation ->
                    socketClient.sendStroke(
                        strokeWithIndex,
                        operation.operationId
                    )
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(error = error.toUserMessage())
                    }
                }
        }
    }

    fun clearBoard() {
        if (!_uiState.value.canEdit) return

        _uiState.update { it.copy(strokes = emptyList()) }

        viewModelScope.launch {
            boardRepository.enqueueClear(boardId)
                .onSuccess { operation ->
                    socketClient.sendClear(operation.operationId)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(error = error.toUserMessage())
                    }
                }
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(error = null) }
    }

    fun openInvite() {
        if (!_uiState.value.isOwner) return

        _uiState.update {
            it.copy(
                showInviteDialog = true,
                inviteError = null
            )
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isInviteLoading = true) }

            boardRepository.createInvite(boardId)
                .fold(
                    onSuccess = { invite ->
                        _uiState.update {
                            it.copy(
                                isInviteLoading = false,
                                inviteCode = invite.inviteCode,
                                inviteLink =
                                    invite.inviteLink
                                        ?: "collabdraw://invite/${invite.inviteCode}"
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isInviteLoading = false,
                                inviteError = error.toUserMessage()
                            )
                        }
                    }
                )
        }
    }

    fun dismissInvite() {
        _uiState.update {
            it.copy(
                showInviteDialog = false,
                inviteError = null
            )
        }
    }

    private suspend fun handleSocketEvent(event: BoardSocketEvent) {
        when (event) {
            is BoardSocketEvent.Synced -> {
                val syncPlan =
                    boardRepository.reconcileForSync(boardId, event.objects)

                _uiState.update {
                    it.copy(
                        strokes = syncPlan.strokes,
                        role = event.role ?: it.role
                    )
                }

                syncPlan.operations.forEach { operation ->
                    when (operation.opType) {
                        OperationType.CLEAR_BOARD -> {
                            socketClient.sendClear(operation.operationId)
                        }

                        OperationType.ADD_OBJECT -> {
                            boardRepository.strokeForOperation(operation)?.let { stroke ->
                                socketClient.sendStroke(
                                    stroke,
                                    operation.operationId
                                )
                            }
                        }
                    }
                }
            }

            is BoardSocketEvent.ObjectAdded -> {
                val stroke = event.objectDto.toStroke() ?: return

                boardRepository.saveServerStroke(boardId, event.objectDto)
                    .onFailure { error ->
                        _uiState.update {
                            it.copy(error = error.toUserMessage())
                        }
                    }

                _uiState.update { state ->
                    state.copy(
                        strokes =
                            (state.strokes.filterNot { it.id == stroke.id } + stroke)
                                .sortedWith(compareBy({ it.zIndex }, { it.id }))
                    )
                }
            }

            BoardSocketEvent.Cleared -> {
                _uiState.update { it.copy(strokes = emptyList()) }
                boardRepository.clearLocalObjects(boardId)
            }

            is BoardSocketEvent.ConnectionChanged -> {
                _uiState.update {
                    it.copy(connectionState = event.state)
                }
            }

            is BoardSocketEvent.Failed -> {
                _uiState.update {
                    it.copy(
                        connectionState = BoardConnectionState.DISCONNECTED,
                        error = event.message
                    )
                }
            }

            is BoardSocketEvent.OperationAcknowledged -> {
                if (event.success) {
                    boardRepository.acknowledgeOperation(event.operationId)
                } else {
                    boardRepository.markOperationFailed(
                        event.operationId,
                        "Сервер отклонил операцию"
                    )

                    _uiState.update {
                        it.copy(error = "Не удалось синхронизировать операцию")
                    }
                }
            }
        }
    }
}
