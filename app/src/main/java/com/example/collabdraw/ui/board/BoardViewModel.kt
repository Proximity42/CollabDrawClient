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
import com.example.collabdraw.data.remote.dto.BoardMemberDto
import com.example.collabdraw.data.repository.BoardRepository
import com.example.collabdraw.data.repository.SessionRepository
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
    val description: String = "",
    val strokes: List<Stroke> = emptyList(),
    val error: String? = null,
    val connectionState: BoardConnectionState = BoardConnectionState.CONNECTING,
    val role: String? = null,
    val pendingCount: Int = 0,
    val inviteCode: String? = null,
    val inviteLink: String? = null,
    val isInviteLoading: Boolean = false,
    val inviteError: String? = null,
    val showInviteDialog: Boolean = false,
    val isUpdatingBoard: Boolean = false,
    val boardEditError: String? = null,
    val boardEditSaved: Boolean = false,
    val isDeletingBoard: Boolean = false,
    val boardDeleteError: String? = null,
    val boardDeleted: Boolean = false,
    val members: List<BoardMemberDto> = emptyList(),
    val isMembersLoading: Boolean = false,
    val membersError: String? = null,
    val memberUpdatingId: Long? = null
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
    private val socketClient: BoardSocketClient,
    private val sessionRepository: SessionRepository
) : ViewModel() {

    private val boardId: String = savedStateHandle.get<String>("boardId").orEmpty()

    private val _uiState = MutableStateFlow(BoardUiState())
    val uiState = _uiState.asStateFlow()

    private var forbiddenRecoveryInProgress = false

    init {
        viewModelScope.launch {
            sessionRepository.restore()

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
                description = board.description.orEmpty(),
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

    fun updateBoard(title: String, description: String) {
        if (!_uiState.value.isOwner || _uiState.value.isUpdatingBoard) return

        if (title.isBlank()) {
            _uiState.update {
                it.copy(boardEditError = "Введите название доски")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUpdatingBoard = true,
                    boardEditError = null
                )
            }

            boardRepository.updateBoard(boardId, title, description)
                .fold(
                    onSuccess = { board ->
                        _uiState.update {
                            it.copy(
                                isUpdatingBoard = false,
                                title = board.title,
                                description = board.description.orEmpty(),
                                inviteCode = board.inviteCode,
                                inviteLink =
                                    board.inviteCode?.let {
                                        "collabdraw://invite/$it"
                                    },
                                boardEditSaved = true
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isUpdatingBoard = false,
                                boardEditError = error.toUserMessage()
                            )
                        }
                    }
                )
        }
    }

    fun consumeBoardEditSaved() {
        _uiState.update { it.copy(boardEditSaved = false) }
    }

    fun deleteBoard() {
        if (!_uiState.value.isOwner || _uiState.value.isDeletingBoard) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDeletingBoard = true,
                    boardDeleteError = null
                )
            }

            boardRepository.deleteBoard(boardId)
                .fold(
                    onSuccess = {
                        _uiState.update {
                            it.copy(
                                isDeletingBoard = false,
                                boardDeleted = true
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isDeletingBoard = false,
                                boardDeleteError = error.toUserMessage()
                            )
                        }
                    }
                )
        }
    }

    fun clearBoardDeleteError() {
        _uiState.update { it.copy(boardDeleteError = null) }
    }

    fun loadMembers() {
        if (_uiState.value.isMembersLoading) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isMembersLoading = true,
                    membersError = null
                )
            }

            boardRepository.getMembers(boardId)
                .fold(
                    onSuccess = { members ->
                        _uiState.update {
                            it.copy(
                                isMembersLoading = false,
                                members = members
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isMembersLoading = false,
                                membersError = error.toUserMessage()
                            )
                        }
                    }
                )
        }
    }

    fun updateMemberRole(userId: Long, role: String) {
        if (!_uiState.value.isOwner || _uiState.value.memberUpdatingId != null) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    memberUpdatingId = userId,
                    membersError = null
                )
            }

            boardRepository.updateMemberRole(boardId, userId, role)
                .fold(
                    onSuccess = { updated ->
                        _uiState.update { state ->
                            state.copy(
                                memberUpdatingId = null,
                                members =
                                    state.members.map { member ->
                                        if (member.userId == updated.userId) {
                                            member.copy(role = updated.role)
                                        } else {
                                            member
                                        }
                                    }
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                memberUpdatingId = null,
                                membersError = error.toUserMessage()
                            )
                        }
                    }
                )
        }
    }

    private suspend fun handleSocketEvent(event: BoardSocketEvent) {
        when (event) {
            is BoardSocketEvent.Synced -> {
                forbiddenRecoveryInProgress = false
                val role = event.role ?: _uiState.value.role

                if (role == BoardRole.VIEWER) {
                    val hadPending = _uiState.value.pendingCount > 0
                    val result =
                        boardRepository.replaceWithServerState(
                            boardId,
                            event.objects
                        )

                    result.fold(
                        onSuccess = { strokes ->
                            _uiState.update {
                                it.copy(
                                    strokes = strokes,
                                    role = role,
                                    error =
                                        if (hadPending) {
                                            "Роль изменена: загружена актуальная версия доски"
                                        } else {
                                            it.error
                                        }
                                )
                            }
                        },
                        onFailure = { error ->
                            _uiState.update {
                                it.copy(
                                    role = role,
                                    error = error.toUserMessage()
                                )
                            }
                        }
                    )
                } else {
                    val syncPlan =
                        boardRepository.reconcileForSync(boardId, event.objects)

                    _uiState.update {
                        it.copy(
                            strokes = syncPlan.strokes,
                            role = role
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

                if (role != null) {
                    boardRepository.updateCachedBoardRole(boardId, role)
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

            is BoardSocketEvent.BoardUpdated -> {
                _uiState.update {
                    it.copy(
                        title = event.title,
                        description = event.description.orEmpty()
                    )
                }

                boardRepository.updateCachedBoardMetadata(
                    boardId,
                    event.title,
                    event.description
                )
            }

            is BoardSocketEvent.RoleUpdated -> {
                val currentUserId = sessionRepository.currentSession()?.userId

                if (currentUserId != null && event.userId == currentUserId) {
                    _uiState.update { it.copy(role = event.role) }
                    boardRepository.updateCachedBoardRole(boardId, event.role)
                } else {
                    _uiState.update { state ->
                        state.copy(
                            members =
                                state.members.map { member ->
                                    if (member.userId == event.userId) {
                                        member.copy(role = event.role)
                                    } else {
                                        member
                                    }
                                }
                        )
                    }
                }
            }

            is BoardSocketEvent.MemberJoined -> {
                _uiState.update { state ->
                    val newMember =
                        BoardMemberDto(
                            userId = event.userId,
                            role = event.role,
                            displayName = event.displayName,
                            email = event.email
                        )

                    val exists =
                        state.members.any { it.userId == event.userId }

                    state.copy(
                        members =
                            if (exists) {
                                state.members.map { member ->
                                    if (member.userId == event.userId) {
                                        newMember
                                    } else {
                                        member
                                    }
                                }
                            } else {
                                state.members + newMember
                            }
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
                } else if (event.reason == "forbidden") {
                    if (boardRepository.hasPendingOperation(event.operationId)) {
                        recoverFromForbiddenOperation()
                    }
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

    private suspend fun recoverFromForbiddenOperation() {
        if (forbiddenRecoveryInProgress) return

        forbiddenRecoveryInProgress = true
        boardRepository.discardLocalChanges(boardId)
        boardRepository.updateCachedBoardRole(boardId, BoardRole.VIEWER)

        _uiState.update {
            it.copy(
                role = BoardRole.VIEWER,
                error = "Роль изменена: загружаю актуальную версию доски"
            )
        }

        socketClient.requestSyncNow()
    }
}
