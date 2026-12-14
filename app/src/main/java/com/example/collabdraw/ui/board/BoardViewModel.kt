package com.example.collabdraw.ui.board

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.collabdraw.data.model.Stroke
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
    val error: String? = null
)

@HiltViewModel
class BoardViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val boardRepository: BoardRepository
) : ViewModel() {

    private val boardId: String = savedStateHandle.get<String>("boardId").orEmpty()

    private val _uiState = MutableStateFlow(BoardUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val board = boardRepository.getBoard(boardId)

            if (board == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        boardFound = false
                    )
                }
                return@launch
            }

            val strokes = boardRepository.getStrokes(boardId)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    title = board.title,
                    strokes = strokes
                )
            }
        }
    }

    fun addStroke(stroke: Stroke) {
        _uiState.update {
            it.copy(strokes = it.strokes + stroke)
        }

        val zIndex = _uiState.value.strokes.lastIndex

        viewModelScope.launch {
            boardRepository.saveStroke(boardId, stroke, zIndex)
                .onFailure { error ->
                    _uiState.update {
                        it.copy(error = error.toUserMessage())
                    }
                }
        }
    }

    fun clearBoard() {
        _uiState.update { it.copy(strokes = emptyList()) }

        viewModelScope.launch {
            boardRepository.clearBoard(boardId)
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
}
