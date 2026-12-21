package com.chenghuang.data.repo

import com.chenghuang.data.cache.CacheStore
import com.chenghuang.data.model.Attachment
import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.CalendarResponse
import com.chenghuang.data.model.Category
import com.chenghuang.data.model.ChangePasswordRequest
import com.chenghuang.data.model.CompleteRequest
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.model.EventPayload
import com.chenghuang.data.model.HolidayItem
import com.chenghuang.data.model.LoginRequest
import com.chenghuang.data.model.TimelineItem
import com.chenghuang.data.model.TimelineResponse
import com.chenghuang.data.model.User
import com.chenghuang.data.prefs.AppPrefs
import com.chenghuang.data.remote.ApiException
import com.chenghuang.data.remote.ApiService
import com.chenghuang.data.remote.PersistentCookieJar
import com.chenghuang.data.remote.buildApi
import com.chenghuang.data.remote.normalizeServerUrl
import com.chenghuang.data.remote.resolveUrl
import com.chenghuang.data.remote.toApiException
import com.chenghuang.util.CalendarHighlightsCalc
import com.chenghuang.util.EventRules
import com.chenghuang.util.TIMELINE_ORDER
import com.chenghuang.util.parseDate
import com.chenghuang.util.withEffectiveSchedule
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.time.LocalDate

data class CachedResult<T>(
    val data: T,
    val fromCache: Boolean = false,
    val savedAt: Long? = null,
)

class LifeRepository(
    private val prefs: AppPrefs,
    private val cookieJar: PersistentCookieJar,
    private val cache: CacheStore,
    private val okHttpClient: OkHttpClient,
    private val json: Json,
) {
    var onUnauthorized: (() -> Unit)? = null
    var onReminderEvents: ((List<EventItem>) -> Unit)? = null
    var onRemindersCleared: (() -> Unit)? = null

    @Volatile
    private var apiBase: String? = null

    @Volatile
    private var apiService: ApiService? = null

    private var eventMetaCache: Map<String, EventItem>? = null
    private var reminderEvents: List<EventItem>? = null

    fun hasSession(): Boolean = !prefs.serverUrl.isNullOrBlank() && cookieJar.hasCookies()

    fun baseUrl(): String? = prefs.serverUrl

    fun absUrl(relative: String?): String? = resolveUrl(prefs.serverUrl, relative)

    fun clearLocalCache() {
        cache.clear()
        prefs.cacheSavedAt = null
        eventMetaCache = null
        reminderEvents = null
        onRemindersCleared?.invoke()
    }

    private fun publishReminderEvents(events: List<EventItem>) {
        reminderEvents = events
        onReminderEvents?.invoke(events)
    }

    private fun mergeReminderEvent(event: EventItem) {
        val current = reminderEvents ?: return
        publishReminderEvents(current.filterNot { it.id == event.id } + event)
    }

    private fun removeReminderEvent(id: String) {
        val current = reminderEvents ?: return
        publishReminderEvents(current.filterNot { it.id == id })
    }

    suspend fun refreshReminderEvents() {
        try {
            val items = call { it.events().items }
            cache.putValue(KEY_EVENTS, items)
            eventMetaCache = items.associateBy { it.id }
            publishReminderEvents(items)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            val fallback = reminderEvents ?: cache.getValue<List<EventItem>>(KEY_EVENTS)?.data
            if (fallback != null) publishReminderEvents(fallback)
        }
    }

    private fun api(): ApiService {
        val base = prefs.serverUrl ?: throw ApiException("请先配置服务器地址")
        val existing = apiService
        if (existing != null && apiBase == base) return existing
        val service = buildApi(base, okHttpClient, json)
        apiBase = base
        apiService = service
        return service
    }

    private suspend fun <T> call(block: suspend (ApiService) -> T): T {
        try {
            return block(api())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            val ex = e.toApiException()
            if (ex.code == 401) {
                cookieJar.clear()
                prefs.clearSession()
                onUnauthorized?.invoke()
            }
            throw ex
        }
    }

    // ---------- 认证 ----------

    suspend fun login(rawServerUrl: String, username: String?, password: String): User {
        val base = normalizeServerUrl(rawServerUrl) ?: throw ApiException("服务器地址格式不正确，例如 http://192.168.1.10:9080")
        val previousBase = prefs.serverUrl
        val previousUsername = prefs.username
        prefs.serverUrl = base
        apiBase = null
        apiService = null
        cookieJar.clear()
        return try {
            val user = api().login(LoginRequest(username?.trim()?.takeIf { it.isNotEmpty() }, password)).user
            prefs.username = user.username
            eventMetaCache = null
            user
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            // 登录失败不保留新地址下的会话痕迹，但保留地址便于用户修改密码重试
            cookieJar.clear()
            if (previousBase != null && previousBase != base) {
                prefs.username = previousUsername
            }
            throw e.toApiException()
        }
    }

    suspend fun me(): User = call { it.me().user }

    suspend fun logout() {
        runCatching { call { it.logout() } }
        cookieJar.clear()
        prefs.clearSession()
        clearLocalCache()
    }

    suspend fun changePassword(oldPassword: String, newPassword: String) {
        call { it.changePassword(ChangePasswordRequest(oldPassword, newPassword)) }
    }

    // ---------- 时间线 / 事件 ----------

    private fun normalizeTimeline(resp: TimelineResponse): TimelineResponse {
        val today = LocalDate.now()
        val items = resp.items.map { it.withEffectiveSchedule(today) }.sortedWith(TIMELINE_ORDER)
        return resp.copy(items = items)
    }

    suspend fun timeline(q: String?, categoryId: String?, page: Int, pageSize: Int = PAGE_SIZE): CachedResult<TimelineResponse> {
        val cacheable = page == 1 && q.isNullOrBlank() && categoryId.isNullOrBlank()
        return try {
            val raw = call {
                it.timeline(q?.takeIf { s -> s.isNotBlank() }, categoryId?.takeIf { it.isNotBlank() }, page, pageSize)
            }
            val data = normalizeTimeline(raw)
            if (cacheable) {
                cache.putValue(KEY_TIMELINE, data)
                prefs.cacheSavedAt = System.currentTimeMillis()
            }
            CachedResult(data)
        } catch (e: ApiException) {
            if (cacheable && e.code == null) {
                cache.getValue<TimelineResponse>(KEY_TIMELINE)?.let {
                    return CachedResult(normalizeTimeline(it.data), true, it.savedAt)
                }
            }
            throw e
        }
    }

    suspend fun widgetEvents(): List<TimelineItem> {
        return try {
            val raw = call { it.timeline(null, null, 1, PAGE_SIZE) }
            val data = normalizeTimeline(raw)
            cache.putValue(KEY_TIMELINE, data)
            prefs.cacheSavedAt = System.currentTimeMillis()
            data.items
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            cache.getValue<TimelineResponse>(KEY_TIMELINE)?.let { normalizeTimeline(it.data).items } ?: emptyList()
        }
    }

    suspend fun getEvent(id: String): CachedResult<EventItem> {
        return try {
            val ev = call { it.getEvent(id) }.withEffectiveSchedule()
            cache.putValue(eventKey(id), ev)
            CachedResult(ev)
        } catch (e: ApiException) {
            if (e.code == null) {
                cache.getValue<EventItem>(eventKey(id))?.let {
                    return CachedResult(it.data.withEffectiveSchedule(), true, it.savedAt)
                }
            }
            throw e
        }
    }

    suspend fun createEvent(payload: EventPayload): EventItem {
        val ev = call { it.createEvent(payload) }.withEffectiveSchedule()
        eventMetaCache = null
        mergeReminderEvent(ev)
        return ev
    }

    suspend fun updateEvent(id: String, payload: EventPayload): EventItem {
        val ev = call { it.updateEvent(id, payload) }.withEffectiveSchedule()
        eventMetaCache = null
        mergeReminderEvent(ev)
        return ev
    }

    suspend fun deleteEvent(id: String) {
        call { it.deleteEvent(id) }
        eventMetaCache = null
        cache.remove(eventKey(id))
        removeReminderEvent(id)
    }

    suspend fun completeEvent(id: String, doneOn: String?, note: String): EventItem {
        val before = cache.getValue<EventItem>(eventKey(id))?.data?.withEffectiveSchedule()
        var ev = call { it.completeEvent(id, CompleteRequest(doneOn?.takeIf { it.isNotBlank() }, note)) }.withEffectiveSchedule()
        if (before != null && !before.archived && !ev.archived) {
            val doneDate = parseDate(doneOn?.takeIf { it.isNotBlank() }) ?: LocalDate.now()
            val expected = EventRules.nextFixedDueAfterComplete(before, doneDate)
            if (expected != null && expected != ev.nextDueDate) {
                val payload = EventPayload(
                    title = before.title,
                    categoryId = before.categoryId,
                    calendarType = before.calendarType,
                    lunarMonth = before.lunarMonth,
                    lunarDay = before.lunarDay,
                    lunarIsLeap = before.lunarIsLeap,
                    nextDueDate = expected,
                    repeatUnit = before.repeatUnit,
                    repeatInterval = before.repeatInterval,
                    repeatMode = before.repeatMode,
                    leadDays = before.leadDays,
                    note = before.note,
                )
                ev = call { it.updateEvent(id, payload) }.withEffectiveSchedule()
            }
        }
        eventMetaCache = null
        cache.putValue(eventKey(id), ev)
        mergeReminderEvent(ev)
        return ev
    }

    suspend fun uploadAttachments(eventId: String, files: List<File>): List<Attachment> {
        return call { api ->
            val parts = files.map { file ->
                MultipartBody.Part.createFormData("files", file.name, file.asRequestBody("image/jpeg".toMediaType()))
            }
            api.uploadAttachments(eventId, parts).items
        }
    }

    suspend fun deleteAttachment(eventId: String, attachmentId: String) {
        call { it.deleteAttachment(eventId, attachmentId) }
    }

    // ---------- 分类 ----------

    suspend fun categories(): CachedResult<List<Category>> {
        return try {
            val items = call { it.categories().items }
            cache.putValue(KEY_CATEGORIES, items)
            CachedResult(items)
        } catch (e: ApiException) {
            if (e.code == null) {
                cache.getValue<List<Category>>(KEY_CATEGORIES)?.let { return CachedResult(it.data, true, it.savedAt) }
            }
            throw e
        }
    }

    // ---------- 日历 / 节假日 ----------

    private suspend fun loadEventMeta(allowNetwork: Boolean): Map<String, EventItem> {
        eventMetaCache?.let { return it }
        var items: List<EventItem>? = null
        if (allowNetwork) {
            try {
                items = call { it.events().items }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == null) items = cache.getValue<List<EventItem>>(KEY_EVENTS)?.data
            }
        } else {
            items = cache.getValue<List<EventItem>>(KEY_EVENTS)?.data
        }
        val loaded = items ?: return emptyMap()
        val map = loaded.associateBy { it.id }
        eventMetaCache = map
        if (allowNetwork) {
            cache.putValue(KEY_EVENTS, loaded)
            publishReminderEvents(loaded)
        }
        return map
    }

    suspend fun calendar(year: Int, month: Int): CachedResult<CalendarResponse> {
        val key = "calendar_${year}_$month"
        return try {
            val raw = call { it.calendar(year, month) }
            val data = raw.withEffectiveSchedule(loadEventMeta(allowNetwork = true))
            cache.putValue(key, data)
            CachedResult(data)
        } catch (e: ApiException) {
            if (e.code == null) {
                cache.getValue<CalendarResponse>(key)?.let {
                    val data = it.data.withEffectiveSchedule(loadEventMeta(allowNetwork = false))
                    return CachedResult(data, true, it.savedAt)
                }
            }
            throw e
        }
    }

    suspend fun holidays(year: Int): CachedResult<List<HolidayItem>> {
        val key = "holidays_$year"
        return try {
            val items = call { it.holidays(year) }.items
            cache.putValue(key, items)
            CachedResult(items)
        } catch (e: ApiException) {
            if (e.code == null) {
                cache.getValue<List<HolidayItem>>(key)?.let { return CachedResult(it.data, true, it.savedAt) }
            }
            throw e
        }
    }

    suspend fun holidayHighlights(): CachedResult<CalendarHighlights> {
        return try {
            CachedResult(call { it.upcomingHolidays() })
        } catch (e: ApiException) {
            if (e.code == 404) {
                CachedResult(buildLocalHighlights(withHolidays = true))
            } else if (e.code == null) {
                CachedResult(CalendarHighlightsCalc.build(LocalDate.now()))
            } else {
                throw e
            }
        }
    }

    private suspend fun buildLocalHighlights(withHolidays: Boolean): CalendarHighlights {
        val today = LocalDate.now()
        val holidays = mutableListOf<HolidayItem>()
        if (withHolidays) {
            for (year in listOf(today.year, today.year + 1)) {
                try {
                    holidays += call { it.holidays(year) }.items
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    if (e.code == 401) throw e
                }
            }
        }
        return CalendarHighlightsCalc.build(today, holidays)
    }

    suspend fun defaultLeadDays(): Int {
        return runCatching { call { it.notifySettings().defaultLeadDays }.coerceIn(0, 365) }.getOrDefault(7)
    }

    private fun eventKey(id: String) = "event_$id"

    companion object {
        const val PAGE_SIZE = 20
        private const val KEY_TIMELINE = "timeline"
        private const val KEY_CATEGORIES = "categories"
        private const val KEY_EVENTS = "events"
    }
}
