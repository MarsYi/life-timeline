package com.chenghuang.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.CalendarDay
import com.chenghuang.data.model.HolidayItem
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class CalendarUiState(
    val year: Int = LocalDate.now().year,
    val month: Int = LocalDate.now().monthValue,
    val loading: Boolean = true,
    val days: Map<String, CalendarDay> = emptyMap(),
    val holidays: Map<String, HolidayItem> = emptyMap(),
    val selectedDate: String? = null,
    val fromCache: Boolean = false,
    val cacheSavedAt: Long? = null,
    val error: String? = null,
)

class CalendarViewModel(private val repo: LifeRepository) : ViewModel() {
    private val _state = MutableStateFlow(CalendarUiState())
    val state: StateFlow<CalendarUiState> = _state.asStateFlow()

    private var loadedKey: String? = null
    private var holidayYear: Int? = null
    private var holidays: Map<String, HolidayItem> = emptyMap()
    private var generation = 0

    fun start() {
        val s = _state.value
        if (loadedKey == null) {
            _state.update { it.copy(selectedDate = LocalDate.now().toString()) }
            load(s.year, s.month)
        }
    }

    fun refresh() {
        val s = _state.value
        holidayYear = null
        load(s.year, s.month, force = true)
    }

    fun selectDate(date: String) = _state.update { it.copy(selectedDate = date) }

    fun prevMonth() {
        val s = _state.value
        val d = LocalDate.of(s.year, s.month, 1).minusMonths(1)
        load(d.year, d.monthValue)
    }

    fun nextMonth() {
        val s = _state.value
        val d = LocalDate.of(s.year, s.month, 1).plusMonths(1)
        load(d.year, d.monthValue)
    }

    fun goToday() {
        val today = LocalDate.now()
        val s = _state.value
        _state.update { it.copy(selectedDate = today.toString()) }
        if (s.year == today.year && s.month == today.monthValue && loadedKey == "${today.year}-${today.monthValue}") return
        load(today.year, today.monthValue)
    }

    private fun load(year: Int, month: Int, force: Boolean = false) {
        val key = "$year-$month"
        if (!force && loadedKey == key && _state.value.error == null && _state.value.days.isNotEmpty()) return
        loadedKey = key
        val gen = ++generation
        val today = LocalDate.now()
        val defaultSelected = if (today.year == year && today.monthValue == month) {
            today.toString()
        } else {
            LocalDate.of(year, month, 1).toString()
        }
        _state.update {
            it.copy(
                year = year,
                month = month,
                loading = true,
                days = if (force || it.year == year && it.month == month) it.days else emptyMap(),
                holidays = holidays,
                selectedDate = it.selectedDate?.takeIf { d -> d.startsWith("%04d-%02d".format(year, month)) } ?: defaultSelected,
                error = null,
            )
        }
        viewModelScope.launch {
            var error: String? = null
            var fromCache = false
            var savedAt: Long? = null
            var days: Map<String, CalendarDay> = emptyMap()
            try {
                val result = repo.calendar(year, month)
                days = result.data.days.associateBy { it.date }
                fromCache = result.fromCache
                savedAt = result.savedAt
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                error = e.userMessage
            } catch (e: Throwable) {
                error = e.message ?: "加载失败"
            }
            if (holidayYear != year) {
                try {
                    holidays = repo.holidays(year).data.associateBy { it.date }
                    holidayYear = year
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    holidays = emptyMap()
                }
            }
            if (gen != generation) return@launch
            _state.update {
                it.copy(
                    loading = false,
                    days = days,
                    holidays = holidays,
                    fromCache = fromCache,
                    cacheSavedAt = savedAt,
                    error = error,
                )
            }
        }
    }
}
