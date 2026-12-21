package com.chenghuang.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.Category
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
    val categoriesLoading: Boolean = true,
    val categories: List<Category> = emptyList(),
    val categoriesFromCache: Boolean = false,
    val categoriesError: String? = null,
    val busyCategoryId: String? = null,
    val addingCategory: Boolean = false,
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

    private var started = false

    fun start() {
        val s = _state.value
        _state.update {
            it.copy(
                serverUrl = prefs.serverUrl ?: s.serverUrl,
                username = prefs.username ?: s.username,
                cacheSavedAt = prefs.cacheSavedAt,
            )
        }
        if (!started) {
            started = true
            loadCategories()
        }
    }

    fun loadCategories() {
        _state.update { it.copy(categoriesLoading = true, categoriesError = null) }
        viewModelScope.launch {
            try {
                val res = repo.categories()
                _state.update {
                    it.copy(
                        categoriesLoading = false,
                        categories = res.data,
                        categoriesFromCache = res.fromCache,
                        categoriesError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        categoriesLoading = false,
                        categoriesError = (e as? ApiException)?.userMessage ?: (e.message ?: "加载分类失败"),
                    )
                }
            }
        }
    }

    fun addCategory(name: String, onDone: () -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(message = "分类名称不能为空") }
            return
        }
        if (_state.value.addingCategory) return
        _state.update { it.copy(addingCategory = true) }
        viewModelScope.launch {
            try {
                val created = repo.createCategory(trimmed)
                _state.update { s ->
                    s.copy(
                        addingCategory = false,
                        categories = s.categories + created,
                        message = "已添加分类「${created.name}」",
                    )
                }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        addingCategory = false,
                        message = (e as? ApiException)?.userMessage ?: "添加分类失败",
                    )
                }
            }
        }
    }

    fun renameCategory(id: String, name: String, onDone: () -> Unit) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(message = "分类名称不能为空") }
            return
        }
        if (_state.value.busyCategoryId != null) return
        _state.update { it.copy(busyCategoryId = id) }
        viewModelScope.launch {
            try {
                val updated = repo.renameCategory(id, trimmed)
                _state.update { s ->
                    s.copy(
                        busyCategoryId = null,
                        categories = s.categories.map { if (it.id == id) updated else it },
                        message = "分类已重命名为「${updated.name}」",
                    )
                }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        busyCategoryId = null,
                        message = (e as? ApiException)?.userMessage ?: "重命名失败",
                    )
                }
            }
        }
    }

    fun deleteCategory(id: String) {
        if (_state.value.busyCategoryId != null) return
        _state.update { it.copy(busyCategoryId = id) }
        viewModelScope.launch {
            try {
                repo.deleteCategory(id)
                _state.update { s ->
                    val removed = s.categories.firstOrNull { it.id == id }
                    s.copy(
                        busyCategoryId = null,
                        categories = s.categories.filter { it.id != id },
                        message = "已删除分类${if (removed != null) "「${removed.name}」" else ""}",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        busyCategoryId = null,
                        message = (e as? ApiException)?.userMessage ?: "删除分类失败",
                    )
                }
            }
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
