package com.chenghuang.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.User
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RootState {
    data object Checking : RootState
    data class Login(val notice: String? = null) : RootState
    data class Main(val user: User?, val sessionId: Long) : RootState
}

class AppViewModel(private val repo: LifeRepository) : ViewModel() {
    private val _state = MutableStateFlow<RootState>(RootState.Checking)
    val state: StateFlow<RootState> = _state.asStateFlow()
    private var sessionCounter = 0L

    init {
        repo.onUnauthorized = {
            val current = _state.value
            // 只从已登录状态切回登录页；登录页自身的 401 不覆盖
            if (current is RootState.Main || current is RootState.Checking) {
                _state.value = RootState.Login("登录状态已失效，请重新登录")
            }
        }
        viewModelScope.launch { bootstrap() }
    }

    private suspend fun bootstrap() {
        if (!repo.hasSession()) {
            _state.value = RootState.Login()
            return
        }
        try {
            val user = repo.me()
            sessionCounter += 1
            _state.value = RootState.Main(user, sessionCounter)
        } catch (e: ApiException) {
            when (e.code) {
                401 -> _state.value = RootState.Login("登录状态已失效，请重新登录")
                403 -> _state.value = RootState.Login(e.userMessage)
                else -> {
                    // 网络不可用：保留登录态，用本地缓存离线浏览
                    sessionCounter += 1
                    _state.value = RootState.Main(null, sessionCounter)
                }
            }
        }
    }

    fun onLoggedIn(user: User) {
        sessionCounter += 1
        _state.value = RootState.Main(user, sessionCounter)
    }

    fun logout() {
        viewModelScope.launch {
            repo.logout()
            _state.value = RootState.Login()
        }
    }
}
