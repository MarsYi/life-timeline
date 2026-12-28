package com.chenghuang.ui.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.repo.LifeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class EventDetailUiState(
    val loading: Boolean = true,
    val event: EventItem? = null,
    val fromCache: Boolean = false,
    val cacheSavedAt: Long? = null,
    val error: String? = null,
    val message: String? = null,
    val uploading: Boolean = false,
    val completing: Boolean = false,
    val deleting: Boolean = false,
    val busyAttachmentId: String? = null,
)

class EventDetailViewModel(private val repo: LifeRepository) : ViewModel() {
    private val _state = MutableStateFlow(EventDetailUiState())
    val state: StateFlow<EventDetailUiState> = _state.asStateFlow()

    fun reset() {
        _state.value = EventDetailUiState()
    }

    fun load(id: String) {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val res = repo.getEvent(id)
                _state.update {
                    it.copy(
                        loading = false,
                        event = res.data,
                        fromCache = res.fromCache,
                        cacheSavedAt = res.savedAt,
                        error = null,
                    )
                }
            } catch (e: ApiException) {
                _state.update { it.copy(loading = false, error = e.userMessage) }
            }
        }
    }

    fun complete(id: String, doneOn: String?, note: String, onChanged: () -> Unit, onDone: () -> Unit) {
        if (_state.value.completing) return
        _state.update { it.copy(completing = true) }
        viewModelScope.launch {
            try {
                val updated = repo.completeEvent(id, doneOn, note)
                val msg = if (updated.archived) "已完成并归档" else "已完成，下次到期：${updated.nextDueDate}"
                _state.update { it.copy(completing = false, event = updated, message = msg) }
                onChanged()
                onDone()
            } catch (e: ApiException) {
                _state.update { it.copy(completing = false, message = e.userMessage) }
            }
        }
    }

    fun upload(id: String, files: List<File>, failedHint: String?, onChanged: () -> Unit) {
        if (files.isEmpty()) {
            if (failedHint != null) _state.update { it.copy(message = failedHint) }
            return
        }
        _state.update { it.copy(uploading = true) }
        viewModelScope.launch {
            try {
                val items = repo.uploadAttachments(id, files)
                _state.update { s ->
                    s.copy(
                        uploading = false,
                        event = s.event?.let { ev ->
                            val merged = ev.attachments + items
                            ev.copy(
                                attachments = merged,
                                attachmentCount = merged.size,
                                coverThumbUrl = merged.firstOrNull()?.thumbUrl,
                            )
                        },
                        message = buildString {
                            append(
                                if (items.size > 1) "已添加 ${items.size} 张附件到本机，同步时上传"
                                else "附件已保存到本机，同步时上传",
                            )
                            if (failedHint != null) append("；").append(failedHint)
                        },
                    )
                }
                onChanged()
            } catch (e: ApiException) {
                _state.update { it.copy(uploading = false, message = e.userMessage) }
            }
        }
    }

    fun removeAttachment(eventId: String, attachmentId: String, onChanged: () -> Unit) {
        if (_state.value.busyAttachmentId != null) return
        _state.update { it.copy(busyAttachmentId = attachmentId) }
        viewModelScope.launch {
            try {
                repo.deleteAttachment(eventId, attachmentId)
                _state.update { s ->
                    s.copy(
                        busyAttachmentId = null,
                        event = s.event?.let { ev ->
                            val left = ev.attachments.filter { it.id != attachmentId }
                            ev.copy(
                                attachments = left,
                                attachmentCount = left.size,
                                coverThumbUrl = left.firstOrNull()?.thumbUrl,
                            )
                        },
                        message = "附件已移除",
                    )
                }
                onChanged()
            } catch (e: ApiException) {
                _state.update { it.copy(busyAttachmentId = null, message = e.userMessage) }
            }
        }
    }

    fun delete(id: String, onDeleted: () -> Unit) {
        if (_state.value.deleting) return
        _state.update { it.copy(deleting = true) }
        viewModelScope.launch {
            try {
                repo.deleteEvent(id)
                _state.update { it.copy(deleting = false) }
                onDeleted()
            } catch (e: ApiException) {
                _state.update { it.copy(deleting = false, message = e.userMessage) }
            }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}
