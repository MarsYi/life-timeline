package com.chenghuang.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.User
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RootState {
    data class Main(val user: User?, val sessionId: Long) : RootState
}

class AppViewModel(private val repo: LifeRepository) : ViewModel() {
    private val _state = MutableStateFlow<RootState>(
        RootState.Main(
            user = repo.username()?.let { User(id = "", username = it) },
            sessionId = 1L,
        ),
    )
    val state: StateFlow<RootState> = _state.asStateFlow()

    fun onLoggedIn(user: User) {
        val current = _state.value
        if (current is RootState.Main) {
            _state.value = current.copy(user = user)
        }
    }

    fun logout() {
        viewModelScope.launch {
            repo.logout()
            val current = _state.value
            if (current is RootState.Main) {
                _state.value = current.copy(user = null)
            }
        }
    }
}
