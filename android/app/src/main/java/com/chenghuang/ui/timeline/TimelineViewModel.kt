package com.chenghuang.ui.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.Category
import com.chenghuang.data.model.TimelineItem
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import com.chenghuang.util.TIMELINE_ORDER
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TimelineUiState(
    val items: List<TimelineItem> = emptyList(),
    val records: List<TimelineItem> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val categories: List<Category> = emptyList(),
    val highlights: CalendarHighlights? = null,
    val q: String = "",
    val categoryId: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    val fromCache: Boolean = false,
    val cacheSavedAt: Long? = null,
    val error: String? = null,
)

class TimelineViewModel(
    private val repo: LifeRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(TimelineUiState())
    val state: StateFlow<TimelineUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    fun initialLoad() {
        val s = _state.value
        if (s.loaded || s.loading) return
        loadCategories()
        refresh()
        loadHighlights()
    }

    fun loadHighlights() {
        viewModelScope.launch {
            try {
                val res = repo.holidayHighlights()
                _state.update { it.copy(highlights = res.data) }
            } catch (e: ApiException) {
                // 节假日信息保留本地兜底，非关键错误不打断时间线
            }
        }
    }

    fun loadCategories() {
        viewModelScope.launch {
            runCatching { repo.categories() }.onSuccess { res ->
                _state.update { it.copy(categories = res.data) }
            }
        }
    }

    fun onQueryChange(value: String) {
        _state.update { it.copy(q = value) }
    }

    fun selectCategory(id: String?) {
        if (_state.value.categoryId == id) return
        _state.update { it.copy(categoryId = id) }
        refresh()
    }

    fun search() = refresh()

    fun resetFilters() {
        _state.update { it.copy(q = "", categoryId = null) }
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        val snapshot = _state.value
        _state.update { it.copy(loading = true, error = null, fromCache = false) }
        loadJob = viewModelScope.launch {
            try {
                val res = repo.timeline(snapshot.q, snapshot.categoryId, 1, LifeRepository.PAGE_SIZE)
                val records = repo.records(snapshot.q, snapshot.categoryId)
                _state.update {
                    it.copy(
                        items = res.data.items,
                        records = records,
                        total = res.data.total,
                        page = 1,
                        loading = false,
                        loaded = true,
                        fromCache = res.fromCache,
                        cacheSavedAt = res.savedAt,
                        error = null,
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, loaded = true, error = e.userMessage) }
            }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.loadingMore) return
        if (s.items.size >= s.total) return
        _state.update { it.copy(loadingMore = true) }
        viewModelScope.launch {
            try {
                val next = s.page + 1
                val res = repo.timeline(s.q, s.categoryId, next, LifeRepository.PAGE_SIZE)
                _state.update {
                    it.copy(
                        items = (it.items + res.data.items).sortedWith(TIMELINE_ORDER),
                        total = res.data.total,
                        page = next,
                        loadingMore = false,
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loadingMore = false, error = e.userMessage) }
            }
        }
    }
}
