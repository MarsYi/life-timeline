package com.chenghuang.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.prefs.AppPrefs
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.remote.normalizeAiBaseUrl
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
    val loggingOut: Boolean = false,
    val changingPassword: Boolean = false,
    val aiBaseUrl: String = "",
    val aiApiKey: String = "",
    val aiModel: String = "",
    val aiConfigured: Boolean = false,
    val message: String? = null,
)

class SettingsViewModel(
    private val repo: LifeRepository,
    private val prefs: AppPrefs,
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    fun start() {
        val aiBaseUrl = prefs.aiBaseUrl.orEmpty()
        val aiApiKey = prefs.aiApiKey.orEmpty()
        val aiModel = prefs.aiModel.orEmpty()
        _state.update {
            it.copy(
                serverUrl = prefs.serverUrl.orEmpty(),
                username = prefs.username.orEmpty(),
                aiBaseUrl = aiBaseUrl,
                aiApiKey = aiApiKey,
                aiModel = aiModel,
                aiConfigured = aiBaseUrl.isNotBlank() && aiApiKey.isNotBlank() && aiModel.isNotBlank(),
            )
        }
    }

    fun onAiBaseUrlChange(value: String) = _state.update { it.copy(aiBaseUrl = value, message = null) }
    fun onAiApiKeyChange(value: String) = _state.update { it.copy(aiApiKey = value, message = null) }
    fun onAiModelChange(value: String) = _state.update { it.copy(aiModel = value, message = null) }

    fun saveAiConfig() {
        val s = _state.value
        val base = normalizeAiBaseUrl(s.aiBaseUrl)
        if (base == null) {
            _state.update { it.copy(message = "AI Base URL 格式不正确，请输入 http:// 或 https:// 开头的地址") }
            return
        }
        val key = s.aiApiKey.trim()
        if (key.isBlank()) {
            _state.update { it.copy(message = "请输入 AI API Key") }
            return
        }
        val model = s.aiModel.trim()
        if (model.isBlank()) {
            _state.update { it.copy(message = "请输入模型名称") }
            return
        }
        prefs.aiBaseUrl = base
        prefs.aiApiKey = key
        prefs.aiModel = model
        _state.update {
            it.copy(
                aiBaseUrl = base,
                aiApiKey = key,
                aiModel = model,
                aiConfigured = true,
                message = "AI 配置已保存",
            )
        }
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
            _state.update { it.copy(loggingOut = false, username = "", message = "已解绑同步账号，本地数据已保留") }
            onDone()
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}
