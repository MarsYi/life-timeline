package com.chenghuang.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.data.remote.AiException
import com.chenghuang.data.remote.AiRecordClient
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AiRecordUiState(
    val input: String = "",
    val loading: Boolean = false,
    val error: String? = null,
)

class AiRecordViewModel(
    private val repo: LifeRepository,
    private val client: AiRecordClient,
) : ViewModel() {
    private val _state = MutableStateFlow(AiRecordUiState())
    val state: StateFlow<AiRecordUiState> = _state.asStateFlow()

    fun reset() {
        _state.value = AiRecordUiState()
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value.take(1000), error = null) }
    }

    fun parse(onDraft: (AiEventDraft) -> Unit) {
        val snapshot = _state.value
        if (snapshot.loading) return
        val text = snapshot.input.trim()
        if (text.isEmpty()) {
            _state.update { it.copy(error = "请输入要记录的内容") }
            return
        }
        if (!client.isConfigured()) {
            _state.update { it.copy(error = "请先在设置中配置 AI 接口") }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val categories = runCatching { repo.categories().data }.getOrDefault(emptyList())
                val draft = client.parse(text, categories)
                _state.update { it.copy(loading = false, error = null) }
                onDraft(draft)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiException) {
                _state.update { it.copy(loading = false, error = e.userMessage) }
            } catch (e: Throwable) {
                _state.update { it.copy(loading = false, error = e.message ?: "AI 解析失败，请重试") }
            }
        }
    }
}
