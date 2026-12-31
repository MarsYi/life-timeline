package com.chenghuang.ui.event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.data.model.Attachment
import com.chenghuang.data.model.Category
import com.chenghuang.data.model.EventPayload
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import com.chenghuang.util.ResolvedQuickTemplate
import com.chenghuang.util.parseDate
import com.chenghuang.util.todayStr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class EventFormUiState(
    val loading: Boolean = true,
    val saving: Boolean = false,
    val loaded: Boolean = false,
    val title: String = "",
    val categories: List<Category> = emptyList(),
    val categoryId: String? = null,
    val mode: String = "reminder",
    val leadDays: String = "7",
    val calendarType: String = "solar",
    val nextDueDate: String = "",
    val lunarMonth: Int = 1,
    val lunarDay: Int = 1,
    val lunarIsLeap: Boolean = false,
    val repeatUnit: String = "none",
    val repeatInterval: Int = 1,
    val repeatMode: String = "fixed_schedule",
    val note: String = "",
    val existingAttachments: List<Attachment> = emptyList(),
    val pendingFiles: List<File> = emptyList(),
    val removingAttachmentId: String? = null,
    val error: String? = null,
)

class EventFormViewModel(private val repo: LifeRepository) : ViewModel() {
    private val _state = MutableStateFlow(EventFormUiState())
    val state: StateFlow<EventFormUiState> = _state.asStateFlow()
    private var started = false

    fun start(eventId: String?, prefillDate: String?, prefill: AiEventDraft? = null, force: Boolean = false) {
        if (started && !force) return
        started = true
        _state.value = EventFormUiState(loading = true)
        viewModelScope.launch {
            val categories = runCatching { repo.categories() }.getOrNull()?.data ?: emptyList()
            if (eventId != null) {
                try {
                    val ev = repo.getEvent(eventId).data
                    _state.update {
                        it.copy(
                            categories = categories.ifEmpty { it.categories },
                            title = ev.title,
                            categoryId = ev.categoryId,
                            mode = if (ev.mode == "record") "record" else "reminder",
                            leadDays = ev.leadDays.toString(),
                            calendarType = ev.calendarType,
                            nextDueDate = if (ev.mode == "record" || ev.calendarType == "solar") ev.nextDueDate else "",
                            lunarMonth = ev.lunarMonth ?: 1,
                            lunarDay = ev.lunarDay ?: 1,
                            lunarIsLeap = ev.lunarIsLeap,
                            repeatUnit = ev.repeatUnit,
                            repeatInterval = ev.repeatInterval.coerceAtLeast(1),
                            repeatMode = ev.repeatMode,
                            note = ev.note,
                            existingAttachments = ev.attachments,
                            loading = false,
                            loaded = true,
                            error = null,
                        )
                    }
                } catch (e: ApiException) {
                    _state.update { it.copy(loading = false, loaded = true, error = e.userMessage) }
                }
            } else if (prefill != null) {
                val today = todayStr()
                val mode = if (prefill.mode == "record") "record" else "reminder"
                val rawDate = prefill.date.ifBlank { prefillDate ?: today }
                val parsedDate = parseDate(rawDate)
                val date = if (mode == "record") {
                    val d = parsedDate ?: java.time.LocalDate.now()
                    if (d > java.time.LocalDate.now()) today else d.toString()
                } else {
                    parsedDate?.toString() ?: today
                }
                val categoryId = prefill.categoryId?.takeIf { id -> categories.any { it.id == id } }
                    ?: categories.firstOrNull()?.id
                val repeatUnit = if (mode == "record") {
                    "none"
                } else {
                    prefill.repeatUnit.takeIf { it in setOf("none", "day", "month", "year") } ?: "none"
                }
                val repeatInterval = if (repeatUnit == "none") 1 else prefill.repeatInterval.coerceIn(1, 999)
                val repeatMode = if (mode == "record" || repeatUnit == "none") {
                    "fixed_schedule"
                } else {
                    prefill.repeatMode.takeIf { it in setOf("fixed_schedule", "after_completion") } ?: "fixed_schedule"
                }
                _state.update {
                    it.copy(
                        categories = categories,
                        title = prefill.title.trim(),
                        categoryId = categoryId,
                        mode = mode,
                        leadDays = (if (mode == "record") 0 else prefill.leadDays.coerceIn(0, 365)).toString(),
                        calendarType = "solar",
                        nextDueDate = date,
                        repeatUnit = repeatUnit,
                        repeatInterval = repeatInterval,
                        repeatMode = repeatMode,
                        note = prefill.note,
                        loading = false,
                        loaded = true,
                        error = if (categories.isEmpty()) "无法加载分类，请稍后重试" else null,
                    )
                }
            } else {
                val lead = runCatching { repo.defaultLeadDays() }.getOrDefault(7)
                _state.update {
                    it.copy(
                        categories = categories,
                        categoryId = categories.firstOrNull()?.id,
                        leadDays = lead.toString(),
                        nextDueDate = prefillDate ?: todayStr(),
                        loading = false,
                        loaded = true,
                        error = if (categories.isEmpty()) "无法加载分类，请稍后重试" else null,
                    )
                }
            }
        }
    }

    fun onTitleChange(v: String) = _state.update { it.copy(title = v, error = null) }
    fun selectCategory(id: String) = _state.update { it.copy(categoryId = id, error = null) }
    fun applyTemplate(template: ResolvedQuickTemplate) = _state.update {
        it.copy(
            title = template.title,
            categoryId = template.categoryId,
            mode = "reminder",
            calendarType = "solar",
            nextDueDate = it.nextDueDate.ifBlank { todayStr() },
            repeatUnit = template.repeatUnit,
            repeatInterval = 1,
            repeatMode = "fixed_schedule",
            leadDays = template.leadDays.toString(),
            error = null,
        )
    }
    fun setMode(mode: String) = _state.update {
        if (mode == "record") {
            val today = todayStr()
            val due = it.nextDueDate
            val dueDate = parseDate(due)
            val fallback = if (dueDate == null || dueDate > java.time.LocalDate.now()) today else due
            it.copy(
                mode = "record",
                calendarType = "solar",
                nextDueDate = fallback,
                repeatUnit = "none",
                repeatInterval = 1,
                repeatMode = "fixed_schedule",
                error = null,
            )
        } else {
            it.copy(
                mode = "reminder",
                nextDueDate = it.nextDueDate.ifBlank { todayStr() },
                error = null,
            )
        }
    }

    fun onLeadDaysChange(v: String) = _state.update { it.copy(leadDays = v.filter { c -> c.isDigit() }.take(3)) }
    fun onNoteChange(v: String) = _state.update { it.copy(note = v) }
    fun setNextDueDate(v: String) = _state.update { it.copy(nextDueDate = v, error = null) }
    fun setLunarMonth(m: Int) = _state.update { it.copy(lunarMonth = m) }
    fun setLunarDay(d: Int) = _state.update { it.copy(lunarDay = d) }
    fun setLunarLeap(leap: Boolean) = _state.update { it.copy(lunarIsLeap = leap) }

    fun setCalendarType(type: String) = _state.update {
        if (type == "lunar") {
            it.copy(
                calendarType = "lunar",
                repeatUnit = "year",
                repeatInterval = 1,
                repeatMode = "fixed_schedule",
                error = null,
            )
        } else {
            it.copy(
                calendarType = "solar",
                nextDueDate = it.nextDueDate.ifBlank { todayStr() },
                error = null,
            )
        }
    }

    fun setRepeatUnit(unit: String) = _state.update {
        if (unit == "none") {
            it.copy(repeatUnit = unit, repeatInterval = 1, repeatMode = "fixed_schedule")
        } else {
            it.copy(repeatUnit = unit)
        }
    }

    fun changeInterval(delta: Int) = _state.update {
        it.copy(repeatInterval = (it.repeatInterval + delta).coerceIn(1, 999))
    }

    fun setRepeatMode(mode: String) = _state.update { it.copy(repeatMode = mode) }

    fun addPendingFiles(files: List<File>, hint: String? = null) = _state.update {
        it.copy(pendingFiles = it.pendingFiles + files, error = hint)
    }

    fun removePendingFile(index: Int) = _state.update {
        it.copy(pendingFiles = it.pendingFiles.filterIndexed { i, _ -> i != index })
    }

    fun removeExistingAttachment(eventId: String, attachmentId: String) {
        if (_state.value.removingAttachmentId != null) return
        _state.update { it.copy(removingAttachmentId = attachmentId) }
        viewModelScope.launch {
            try {
                repo.deleteAttachment(eventId, attachmentId)
                _state.update { s ->
                    s.copy(
                        removingAttachmentId = null,
                        existingAttachments = s.existingAttachments.filter { it.id != attachmentId },
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(removingAttachmentId = null, error = e.userMessage) }
            }
        }
    }

    fun save(eventId: String?, onSaved: (String) -> Unit) {
        val s = _state.value
        if (s.saving) return
        val title = s.title.trim()
        if (title.isEmpty()) {
            _state.update { it.copy(error = if (s.mode == "record") "请填写记录标题" else "请填写事件标题") }
            return
        }
        val categoryId = s.categoryId
        if (categoryId.isNullOrBlank()) {
            _state.update { it.copy(error = "请选择分类") }
            return
        }
        val isRecord = s.mode == "record"
        val payload: EventPayload
        if (isRecord) {
            val occurred = parseDate(s.nextDueDate)
            if (occurred == null) {
                _state.update { it.copy(error = "请选择有效的发生日期") }
                return
            }
            if (occurred > java.time.LocalDate.now()) {
                _state.update { it.copy(error = "发生日期不能晚于今天") }
                return
            }
            payload = EventPayload(
                title = title,
                categoryId = categoryId,
                mode = "record",
                calendarType = "solar",
                nextDueDate = s.nextDueDate,
                repeatUnit = "none",
                repeatInterval = 1,
                repeatMode = "fixed_schedule",
                leadDays = 0,
                note = s.note.trim(),
            )
        } else {
            val lead = s.leadDays.trim().toIntOrNull()
            if (lead == null || lead !in 0..365) {
                _state.update { it.copy(error = "提前提醒天数需为 0–365 的整数") }
                return
            }
            if (s.calendarType == "lunar") {
                payload = EventPayload(
                    title = title,
                    categoryId = categoryId,
                    mode = "reminder",
                    calendarType = "lunar",
                    lunarMonth = s.lunarMonth,
                    lunarDay = s.lunarDay,
                    lunarIsLeap = s.lunarIsLeap,
                    nextDueDate = null,
                    repeatUnit = "year",
                    repeatInterval = 1,
                    repeatMode = "fixed_schedule",
                    leadDays = lead,
                    note = s.note.trim(),
                )
            } else {
                if (parseDate(s.nextDueDate) == null) {
                    _state.update { it.copy(error = "请选择有效的下次到期日期") }
                    return
                }
                payload = EventPayload(
                    title = title,
                    categoryId = categoryId,
                    mode = "reminder",
                    calendarType = "solar",
                    nextDueDate = s.nextDueDate,
                    repeatUnit = s.repeatUnit,
                    repeatInterval = if (s.repeatUnit == "none") 1 else s.repeatInterval.coerceIn(1, 999),
                    repeatMode = if (s.repeatUnit == "none") "fixed_schedule" else s.repeatMode,
                    leadDays = lead,
                    note = s.note.trim(),
                )
            }
        }

        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                val saved = if (eventId == null) repo.createEvent(payload) else repo.updateEvent(eventId, payload)
                val noun = if (isRecord) "记录" else "事件"
                var message = if (eventId == null) "${noun}已创建（保存在本机）" else "${noun}已更新（保存在本机）"
                if (s.pendingFiles.isNotEmpty()) {
                    try {
                        repo.uploadAttachments(saved.id, s.pendingFiles)
                        message += "，附件已保存到本机，同步时上传"
                    } catch (e: ApiException) {
                        message += "，但附件保存失败：${e.userMessage}（可在事件详情中重新添加）"
                    }
                }
                _state.update { it.copy(saving = false) }
                onSaved(message)
            } catch (e: ApiException) {
                _state.update { it.copy(saving = false, error = e.userMessage) }
            }
        }
    }
}
