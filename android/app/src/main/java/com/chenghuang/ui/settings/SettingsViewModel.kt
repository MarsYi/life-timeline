package com.chenghuang.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.prefs.AppPrefs
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val serverUrl: String = "",
    val username: String = "",
    val cacheSavedAt: Long? = null,
    val loggingOut: Boolean = false,
    val changingPassword: Boolean = false,
    val message: String? = null,
)

class SettingsViewModel(
    private val repo: LifeRepository,
    private val prefs: AppPrefs,
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    fun start() {
        val s = _state.value
        _state.update {
            it.copy(
                serverUrl = prefs.serverUrl ?: s.serverUrl,
                username = prefs.username ?: s.username,
                cacheSavedAt = prefs.cacheSavedAt,
            )
        }
    }

    fun clearCache() {
        repo.clearLocalCache()
        _state.update { it.copy(cacheSavedAt = null, message = "本地缓存已清除") }
    }

    fun changePassword(oldPassword: String, newPassword: String, confirmPassword: String, onDone: () -> Unit) {
        if (_state.value.changingPassword) return
        if (oldPassword.isBlank()) {
            _state.update { it.copy(message = "请输入当前密码") }
            return
        }
        if (newPassword.length !in 6..72) {
            _state.update { it.copy(message = "新密码长度需为 6–72 位") }
            return
        }
        if (newPassword != confirmPassword) {
            _state.update { it.copy(message = "两次输入的新密码不一致") }
            return
        }
        _state.update { it.copy(changingPassword = true, message = null) }
        viewModelScope.launch {
            try {
                repo.changePassword(oldPassword, newPassword)
                _state.update { it.copy(changingPassword = false, message = "密码已修改，下次请使用新密码登录") }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        changingPassword = false,
                        message = (e as? ApiException)?.userMessage ?: "修改密码失败",
                    )
                }
            }
        }
    }

    fun logout(onDone: () -> Unit) {
        if (_state.value.loggingOut) return
        _state.update { it.copy(loggingOut = true) }
        viewModelScope.launch {
            repo.logout()
            _state.update { it.copy(loggingOut = false) }
            onDone()
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}
