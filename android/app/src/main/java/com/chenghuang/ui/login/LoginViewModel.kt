package com.chenghuang.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.User
import com.chenghuang.data.prefs.AppPrefs
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val showPassword: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

class LoginViewModel(
    private val repo: LifeRepository,
    private val prefs: AppPrefs,
) : ViewModel() {
    private val _state = MutableStateFlow(
        LoginUiState(
            serverUrl = prefs.serverUrl ?: "",
            username = prefs.username ?: "",
        ),
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onServerChange(v: String) = _state.update { it.copy(serverUrl = v, error = null) }
    fun onUsernameChange(v: String) = _state.update { it.copy(username = v, error = null) }
    fun onPasswordChange(v: String) = _state.update { it.copy(password = v, error = null) }
    fun toggleShowPassword() = _state.update { it.copy(showPassword = !it.showPassword) }

    fun login(onSuccess: (User) -> Unit) {
        val current = _state.value
        if (current.loading) return
        if (current.serverUrl.isBlank()) {
            _state.update { it.copy(error = "请填写服务器地址，例如 http://192.168.1.10:9080") }
            return
        }
        if (current.password.isEmpty()) {
            _state.update { it.copy(error = "请填写密码") }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val user = repo.login(current.serverUrl, current.username, current.password)
                _state.update { it.copy(loading = false, password = "") }
                onSuccess(user)
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.userMessage) }
            }
        }
    }

    fun consumeError() = _state.update { it.copy(error = null) }
}
