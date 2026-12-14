package com.example.collabdraw.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.collabdraw.data.repository.AuthRepository
import com.example.collabdraw.ui.common.toUserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val email: String = "",
    val password: String = "",
    val displayName: String = "",
    val isRegister: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState = _uiState.asStateFlow()

    fun onEmailChange(value: String) {
        _uiState.update { it.copy(email = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun onDisplayNameChange(value: String) {
        _uiState.update { it.copy(displayName = value, error = null) }
    }

    fun toggleMode() {
        _uiState.update {
            it.copy(
                isRegister = !it.isRegister,
                error = null
            )
        }
    }

    fun submit() {
        val state = _uiState.value
        val validationError = validate(state)

        if (validationError != null) {
            _uiState.update { it.copy(error = validationError) }
            return
        }

        if (state.isLoading) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }

            val result =
                if (state.isRegister) {
                    authRepository.register(
                        email = state.email,
                        password = state.password,
                        displayName = state.displayName
                    )
                } else {
                    authRepository.login(
                        email = state.email,
                        password = state.password
                    )
                }

            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(isLoading = false) }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = error.toUserMessage()
                        )
                    }
                }
            )
        }
    }

    private fun validate(state: AuthUiState): String? {
        if (state.email.isBlank()) return "Введите email"
        if (!state.email.contains("@")) return "Введите корректный email"
        if (state.password.length < 8) return "Пароль должен содержать минимум 8 символов"
        if (state.isRegister && state.displayName.isBlank()) return "Введите имя"
        return null
    }
}
