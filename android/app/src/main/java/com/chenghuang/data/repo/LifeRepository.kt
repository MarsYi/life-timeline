package com.chenghuang.data.repo

import com.chenghuang.data.cache.CacheStore
import com.chenghuang.data.local.LocalStore
import com.chenghuang.data.model.Attachment
import com.chenghuang.data.model.CalendarDay
import com.chenghuang.data.model.CalendarEvent
import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.CalendarHoliday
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
import com.chenghuang.util.LunarCalendar
import com.chenghuang.util.parseDate
import com.chenghuang.util.repeatLabelOf
import com.chenghuang.util.withEffectiveSchedule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

data class CachedResult<T>(
    val data: T,
    val fromCache: Boolean = false,
    val savedAt: Long? = null,
)

data class SyncResult(
    val uploaded: Int,
    val downloaded: Int,
    val message: String,
)

class LifeRepository(
    private val prefs: AppPrefs,
    private val cookieJar: PersistentCookieJar,
    private val cache: CacheStore,
    private val local: LocalStore,
    private val filesDir: File,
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

    @Volatile
    private var prepared: Boolean = false

    private val prepareMutex = Mutex()
    private val syncMutex = Mutex()
    private val localWriteMutex = Mutex()
    private val attachmentsDir: File get() = File(filesDir, "local_attachments")

    private suspend fun <T> localWrite(block: suspend () -> T): T =
        localWriteMutex.withLock { withContext(Dispatchers.IO) { block() } }

    fun hasSession(): Boolean = !prefs.serverUrl.isNullOrBlank() && cookieJar.hasCookies()

    fun baseUrl(): String? = prefs.serverUrl

    fun username(): String? = prefs.username

    fun lastSyncAt(): Long? = prefs.lastSyncAt

    fun absUrl(relative: String?): String? = resolveUrl(prefs.serverUrl, relative)

    /** 附件缩略图模型：本机已缓存文件用 File，未缓存的服务端附件回退到绝对 URL。 */
    fun attachmentModel(att: Attachment): Any? =
        att.localPath?.takeIf { it.isNotBlank() && File(it).exists() }?.let { File(it) } ?: absUrl(att.thumbUrl)

    fun previewModel(att: Attachment): Any? =
        att.localPath?.takeIf { it.isNotBlank() && File(it).exists() }?.let { File(it) } ?: absUrl(att.originalUrl)

    fun coverModel(url: String?): Any? {
        if (url.isNullOrBlank()) return null
        if (url.startsWith("local://")) return File(attachmentsDir, url.removePrefix("local://"))
        return absUrl(url)
    }

    private suspend fun ensureReady() {
        if (prepared) return
        prepareMutex.withLock {
            if (prepared) return
            withContext(Dispatchers.IO) {
                migrateLegacyCacheIfNeeded()
                local.seedCategoriesIfEmpty(PRESET_CATEGORIES)
                publishLocalReminderEvents()
            }
            prepared = true
        }
    }

    private suspend fun migrateLegacyCacheIfNeeded() {
        if (local.metaGet(KEY_MIGRATED) == "1") return
        val cachedEvents = runCatching { cache.getValue<List<EventItem>>(KEY_EVENTS)?.data }.getOrNull()
        if (!cachedEvents.isNullOrEmpty() && local.countEvents() == 0) {
            for (item in cachedEvents) {
                val detail = runCatching { cache.getValue<EventItem>("event_${item.id}")?.data }.getOrNull()
                val merged = if (detail != null) {
                    val attachments = detail.attachments
                    detail.copy(
                        id = item.id,
                        categoryName = detail.categoryName.ifBlank { item.categoryName },
                        attachmentCount = attachments.size,
                        coverThumbUrl = attachments.firstOrNull()?.thumbUrl ?: detail.coverThumbUrl,
                    )
                } else {
                    item
                }
                local.upsertEvent(
                    LocalStore.StoredEvent(
                        localId = item.id,
                        serverId = item.id,
                        item = merged,
                        dirty = false,
                        deleted = false,
                        baseRev = merged.rev,
                    ),
                )
            }
        }
        val cachedCategories = runCatching { cache.getValue<List<Category>>(KEY_CATEGORIES)?.data }.getOrNull()
        if (!cachedCategories.isNullOrEmpty()) {
            local.replaceCategories(cachedCategories)
        }
        val year = LocalDate.now().year
        for (y in listOf(year, year + 1)) {
            if (local.holidaysForYear(y).isNotEmpty()) continue
            val cachedHolidays = runCatching { cache.getValue<List<HolidayItem>>("holidays_$y")?.data }.getOrNull()
            if (!cachedHolidays.isNullOrEmpty()) {
                local.replaceHolidays(y, cachedHolidays)
            }
        }
        if (prefs.lastSyncAt == null) {
            prefs.lastSyncAt = prefs.cacheSavedAt
        }
        local.metaSet(KEY_MIGRATED, "1")
    }

    private fun publishLocalReminderEvents() {
        val events = runCatching { local.events().map { it.item } }.getOrDefault(emptyList())
        onReminderEvents?.invoke(events)
    }

    suspend fun refreshReminderEvents() {
        ensureReady()
        withContext(Dispatchers.IO) { publishLocalReminderEvents() }
    }

    suspend fun pendingCount(): Int {
        ensureReady()
        return withContext(Dispatchers.IO) { local.pendingCount() }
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
        } catch (e: CancellationException) {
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

    // ---------- 认证与服务器绑定 ----------

    suspend fun login(rawServerUrl: String, username: String?, password: String): User {
        val base = normalizeServerUrl(rawServerUrl)
            ?: throw ApiException("服务器地址格式不正确，例如 http://192.168.1.10:9080")
        val previousBase = prefs.serverUrl
        val previousUsername = prefs.username
        prefs.serverUrl = base
        apiBase = null
        apiService = null
        cookieJar.clear()
        return try {
            val user = api().login(LoginRequest(username?.trim()?.takeIf { it.isNotEmpty() }, password)).user
            prefs.username = user.username
            user
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            cookieJar.clear()
            if (previousBase != null && previousBase != base) {
                prefs.username = previousUsername
            }
            throw e.toApiException()
        }
    }

    suspend fun me(): User = call { it.me().user }

    /** 仅解绑本机的同步登录态：保留本地数据与服务器地址，之后可随时重新登录同步。 */
    suspend fun logout() {
        cookieJar.clear()
        prefs.clearSession()
    }

    suspend fun changePassword(oldPassword: String, newPassword: String) {
        call { it.changePassword(ChangePasswordRequest(oldPassword, newPassword)) }
    }

    // ---------- 本地时间线 / 事件 ----------

    suspend fun timeline(
        q: String?,
        categoryId: String?,
        page: Int,
        pageSize: Int = PAGE_SIZE,
    ): CachedResult<TimelineResponse> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val keyword = q?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            val cat = categoryId?.trim()?.takeIf { it.isNotEmpty() }
            val filtered = local.events().asSequence()
                .map { it.item }
                .filter { it.mode != "record" }
                .map { it.withEffectiveSchedule(today) }
                .filter { ev -> cat == null || ev.categoryId == cat }
                .filter { ev ->
                    keyword == null || listOf(
                        ev.title,
                        ev.note,
                        ev.categoryName,
                        ev.lunarLabel.orEmpty(),
                    ).any { it.lowercase().contains(keyword) }
                }
                .sortedWith(EVENT_ORDER)
                .toList()
            val total = filtered.size
            val safePage = page.coerceAtLeast(1)
            val start = (safePage - 1) * pageSize
            val items = filtered.drop(start).take(pageSize).map { it.toTimelineItem() }
            CachedResult(
                TimelineResponse(items = items, total = total, page = safePage, pageSize = pageSize),
                savedAt = prefs.lastSyncAt,
            )
        }
    }

    suspend fun records(
        q: String?,
        categoryId: String?,
    ): List<TimelineItem> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val keyword = q?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            val cat = categoryId?.trim()?.takeIf { it.isNotEmpty() }
            local.events().asSequence()
                .map { it.item }
                .filter { it.mode == "record" }
                .filter { ev -> cat == null || ev.categoryId == cat }
                .filter { ev ->
                    keyword == null || listOf(
                        ev.title,
                        ev.note,
                        ev.categoryName,
                        ev.lunarLabel.orEmpty(),
                    ).any { it.lowercase().contains(keyword) }
                }
                .sortedWith(
                    compareByDescending<EventItem> { it.nextDueDate }
                        .thenByDescending { it.createdAt ?: "" },
                )
                .map { it.withEffectiveSchedule(today).toTimelineItem() }
                .toList()
        }
    }

    suspend fun widgetEvents(): List<TimelineItem> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            local.events().asSequence()
                .map { it.item }
                .filter { it.mode != "record" }
                .map { it.withEffectiveSchedule(today) }
                .sortedWith(EVENT_ORDER)
                .take(PAGE_SIZE)
                .map { it.toTimelineItem() }
                .toList()
        }
    }

    suspend fun getEvent(id: String): CachedResult<EventItem> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val stored = local.getEvent(id)?.takeIf { !it.deleted }
                ?: throw ApiException("事件不存在")
            CachedResult(stored.item.withEffectiveSchedule(), savedAt = prefs.lastSyncAt)
        }
    }

    suspend fun createEvent(payload: EventPayload): EventItem {
        ensureReady()
        return localWrite {
            val today = LocalDate.now()
            val cats = local.categories()
            val catName = cats.firstOrNull { it.id == payload.categoryId }?.name.orEmpty()
            val mode = if (payload.mode == "record") "record" else "reminder"
            val calendarType = if (mode == "record" || payload.calendarType != "lunar") "solar" else "lunar"
            val normalized = EventRules.normalizeSchedule(
                calendarType = calendarType,
                lunarMonth = payload.lunarMonth,
                lunarDay = payload.lunarDay,
                lunarIsLeap = payload.lunarIsLeap == true,
                nextDueDate = if (mode == "record") (payload.nextDueDate ?: today.toString()) else payload.nextDueDate,
                repeatUnit = if (mode == "record") "none" else payload.repeatUnit,
                repeatInterval = if (mode == "record") 1 else payload.repeatInterval,
                repeatMode = if (mode == "record") "fixed_schedule" else payload.repeatMode,
                today = today,
            )
            val nowIso = nowIso()
            val id = UUID.randomUUID().toString()
            val item = EventItem(
                id = id,
                title = payload.title.trim(),
                categoryId = payload.categoryId,
                categoryName = catName,
                mode = mode,
                calendarType = calendarType,
                lunarMonth = normalized.lunarMonth,
                lunarDay = normalized.lunarDay,
                lunarIsLeap = normalized.lunarIsLeap,
                lunarLabel = normalized.lunarMonth?.let { m ->
                    LunarCalendar.lunarLabel(m, normalized.lunarDay ?: 1, normalized.lunarIsLeap)
                },
                nextDueDate = normalized.nextDueDate,
                repeatUnit = normalized.repeatUnit,
                repeatInterval = normalized.repeatInterval,
                repeatMode = normalized.repeatMode,
                repeatLabel = if (mode == "record") "仅记录" else repeatLabelOf(
                    calendarType,
                    normalized.repeatUnit,
                    normalized.repeatInterval,
                    normalized.repeatMode,
                ),
                anchorMonth = normalized.anchorMonth,
                anchorDay = normalized.anchorDay,
                leadDays = if (mode == "record") 0 else payload.leadDays.coerceIn(0, 365),
                note = payload.note.trim(),
                archived = false,
                createdAt = nowIso,
                updatedAt = nowIso,
                rev = 0,
            )
            local.upsertEvent(
                LocalStore.StoredEvent(
                    localId = id,
                    serverId = null,
                    item = item,
                    dirty = true,
                    deleted = false,
                    baseRev = 0,
                ),
            )
            publishLocalReminderEvents()
            item.withEffectiveSchedule(today)
        }
    }

    suspend fun updateEvent(id: String, payload: EventPayload): EventItem {
        ensureReady()
        return localWrite {
            val today = LocalDate.now()
            val stored = local.getEvent(id)?.takeIf { !it.deleted }
                ?: throw ApiException("事件不存在")
            val cats = local.categories()
            val catName = cats.firstOrNull { it.id == payload.categoryId }?.name.orEmpty()
            val mode = if (payload.mode == "record") "record" else "reminder"
            val calendarType = if (mode == "record" || payload.calendarType != "lunar") "solar" else "lunar"
            val normalized = EventRules.normalizeSchedule(
                calendarType = calendarType,
                lunarMonth = payload.lunarMonth,
                lunarDay = payload.lunarDay,
                lunarIsLeap = payload.lunarIsLeap == true,
                nextDueDate = if (mode == "record") (payload.nextDueDate ?: today.toString()) else payload.nextDueDate,
                repeatUnit = if (mode == "record") "none" else payload.repeatUnit,
                repeatInterval = if (mode == "record") 1 else payload.repeatInterval,
                repeatMode = if (mode == "record") "fixed_schedule" else payload.repeatMode,
                today = today,
            )
            val nowIso = nowIso()
            val updated = stored.item.copy(
                title = payload.title.trim(),
                categoryId = payload.categoryId,
                categoryName = catName,
                mode = mode,
                calendarType = calendarType,
                lunarMonth = normalized.lunarMonth,
                lunarDay = normalized.lunarDay,
                lunarIsLeap = normalized.lunarIsLeap,
                lunarLabel = normalized.lunarMonth?.let { m ->
                    LunarCalendar.lunarLabel(m, normalized.lunarDay ?: 1, normalized.lunarIsLeap)
                },
                nextDueDate = normalized.nextDueDate,
                repeatUnit = normalized.repeatUnit,
                repeatInterval = normalized.repeatInterval,
                repeatMode = normalized.repeatMode,
                repeatLabel = if (mode == "record") "仅记录" else repeatLabelOf(
                    calendarType,
                    normalized.repeatUnit,
                    normalized.repeatInterval,
                    normalized.repeatMode,
                ),
                anchorMonth = normalized.anchorMonth,
                anchorDay = normalized.anchorDay,
                leadDays = if (mode == "record") 0 else payload.leadDays.coerceIn(0, 365),
                note = payload.note.trim(),
                archived = if (mode == "record") false else stored.item.archived,
                lastCompletedAt = stored.item.lastCompletedAt,
                updatedAt = nowIso,
            )
            local.upsertEvent(stored.copy(item = updated, dirty = true))
            publishLocalReminderEvents()
            updated.withEffectiveSchedule(today)
        }
    }

    suspend fun deleteEvent(id: String) {
        ensureReady()
        localWrite {
            val stored = local.getEvent(id) ?: return@localWrite
            if (stored.serverId == null) {
                cleanupEventFiles(stored)
                local.deleteEventRow(stored.localId)
            } else {
                local.upsertEvent(stored.copy(deleted = true, dirty = true))
            }
            publishLocalReminderEvents()
        }
    }

    suspend fun completeEvent(id: String, doneOn: String?, note: String): EventItem {
        ensureReady()
        return localWrite {
            val stored = local.getEvent(id)?.takeIf { !it.deleted }
                ?: throw ApiException("事件不存在")
            if (stored.item.mode == "record") throw ApiException("记录事件无需完成")
            if (stored.item.archived) throw ApiException("事件已完成归档")
            val doneDate = parseDate(doneOn?.takeIf { it.isNotBlank() }) ?: LocalDate.now()
            val nowIso = nowIso()
            val outcome = EventRules.complete(
                event = stored.item,
                doneOn = doneDate,
                note = note.trim(),
                nowIso = nowIso,
                logId = UUID.randomUUID().toString(),
            )
            val updated = outcome.updated
            local.upsertEvent(stored.copy(item = updated))
            local.addPendingCompletion(
                eventLocalId = stored.localId,
                doneOn = doneDate.toString(),
                note = note.trim(),
                preDue = outcome.fromDue,
                expectedDue = outcome.toDue,
                expectedArchived = updated.archived,
                createdAt = System.currentTimeMillis(),
            )
            publishLocalReminderEvents()
            updated.withEffectiveSchedule(doneDate)
        }
    }

    // ---------- 本地附件 ----------

    suspend fun uploadAttachments(eventId: String, files: List<File>): List<Attachment> {
        ensureReady()
        return localWrite {
            val stored = local.getEvent(eventId)?.takeIf { !it.deleted }
                ?: throw ApiException("事件不存在")
            val dir = attachmentsDir.apply { mkdirs() }
            val attachments = stored.item.attachments.toMutableList()
            val added = mutableListOf<Attachment>()
            var order = attachments.maxOfOrNull { it.sortOrder }?.plus(1) ?: 0
            for (file in files) {
                if (!file.exists()) continue
                val attId = "local-${UUID.randomUUID()}"
                val rawExt = file.name.substringAfterLast('.', "").lowercase()
                val ext = when (rawExt) {
                    "png" -> "png"
                    "webp" -> "webp"
                    "jpg", "jpeg" -> "jpg"
                    else -> "jpg"
                }
                val dest = File(dir, "$attId.$ext")
                if (file.absolutePath != dest.absolutePath) {
                    file.copyTo(dest, overwrite = true)
                }
                val mime = when (ext) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                }
                val att = Attachment(
                    id = attId,
                    eventId = stored.localId,
                    sortOrder = order++,
                    mime = mime,
                    sizeBytes = dest.length(),
                    thumbUrl = "local://${dest.name}",
                    originalUrl = "local://${dest.name}",
                    localPath = dest.absolutePath,
                )
                attachments += att
                added += att
                local.addPendingAttachment(
                    LocalStore.PendingAttachment(
                        attachmentId = attId,
                        eventLocalId = stored.localId,
                        filePath = dest.absolutePath,
                        sortOrder = att.sortOrder,
                        mime = att.mime,
                    ),
                )
            }
            val nowIso = nowIso()
            val updated = stored.item.copy(
                attachments = attachments,
                attachmentCount = attachments.size,
                coverThumbUrl = attachments.firstOrNull()?.let { localAttachmentRef(it) } ?: stored.item.coverThumbUrl,
                updatedAt = nowIso,
            )
            local.upsertEvent(stored.copy(item = updated))
            publishLocalReminderEvents()
            added
        }
    }

    suspend fun deleteAttachment(eventId: String, attachmentId: String) {
        ensureReady()
        localWrite {
            val stored = local.getEvent(eventId)?.takeIf { !it.deleted } ?: return@localWrite
            val target = stored.item.attachments.firstOrNull { it.id == attachmentId } ?: return@localWrite
            val remaining = stored.item.attachments.filterNot { it.id == attachmentId }
            if (attachmentId.startsWith("local-")) {
                local.deletePendingAttachment(attachmentId)
            } else {
                local.addPendingAttachmentDelete(stored.localId, attachmentId)
            }
            target.localPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
            val updated = stored.item.copy(
                attachments = remaining,
                attachmentCount = remaining.size,
                coverThumbUrl = remaining.firstOrNull()?.let { localAttachmentRef(it) },
                updatedAt = nowIso(),
            )
            local.upsertEvent(stored.copy(item = updated))
            publishLocalReminderEvents()
        }
    }

    // ---------- 本地分类 / 日历 / 节假日 ----------

    suspend fun categories(): CachedResult<List<Category>> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            CachedResult(local.categories(), savedAt = prefs.lastSyncAt)
        }
    }

    suspend fun calendar(year: Int, month: Int): CachedResult<CalendarResponse> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val start = LocalDate.of(year, month, 1)
            val end = start.withDayOfMonth(start.lengthOfMonth())
            val holidaysByDate = mutableMapOf<String, MutableList<CalendarHoliday>>()
            for (h in local.holidaysInRange(start.toString(), end.toString())) {
                holidaysByDate.getOrPut(h.date) { mutableListOf() }
                    .add(CalendarHoliday(name = h.name, isOffDay = h.isOffDay))
            }
            val eventsByDate = mutableMapOf<String, MutableList<CalendarEvent>>()
            val storedEvents = local.events().map { it.item }
            for (ev in storedEvents) {
                val projected = ev.withEffectiveSchedule(today)
                val occurrences = EventRules.occurrencesBetween(ev, start, end, today)
                for ((date, isReal) in occurrences) {
                    eventsByDate.getOrPut(date.toString()) { mutableListOf() }.add(
                        CalendarEvent(
                            id = ev.id,
                            title = ev.title,
                            categoryId = ev.categoryId,
                            categoryName = ev.categoryName,
                            status = if (isReal) projected.status else "projected",
                            isReal = isReal,
                            nextDueDate = projected.nextDueDate,
                            lunarLabel = ev.lunarLabel?.takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }
            val dates = (holidaysByDate.keys + eventsByDate.keys).sorted()
            val days = dates.map { date ->
                CalendarDay(
                    date = date,
                    holidays = holidaysByDate[date].orEmpty(),
                    events = eventsByDate[date].orEmpty().sortedWith(
                        compareBy<CalendarEvent>({ !it.isReal }, { it.title }),
                    ),
                )
            }
            CachedResult(CalendarResponse(year = year, month = month, days = days), savedAt = prefs.lastSyncAt)
        }
    }

    suspend fun holidays(year: Int): CachedResult<List<HolidayItem>> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            CachedResult(local.holidaysForYear(year), savedAt = prefs.lastSyncAt)
        }
    }

    suspend fun holidayHighlights(): CachedResult<CalendarHighlights> {
        ensureReady()
        return withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val holidays = buildList {
                addAll(local.holidaysForYear(today.year))
                addAll(local.holidaysForYear(today.year + 1))
            }
            CachedResult(CalendarHighlightsCalc.build(today, holidays), savedAt = prefs.lastSyncAt)
        }
    }

    suspend fun defaultLeadDays(): Int {
        ensureReady()
        return withContext(Dispatchers.IO) {
            local.metaGet(KEY_DEFAULT_LEAD_DAYS)?.toIntOrNull()?.coerceIn(0, 365) ?: 7
        }
    }

    // ---------- 手动同步 ----------

    suspend fun sync(): SyncResult {
        ensureReady()
        if (!hasSession()) throw ApiException("请先登录同步账号")
        return syncMutex.withLock {
            localWrite {
                var uploaded = 0
                var downloaded = 0

                // 1. 分类以服务端为准，并迁移本地分类引用
                val remoteCategories = call { it.categories().items }
                if (remoteCategories.isNotEmpty()) {
                    remapLocalCategories(remoteCategories)
                    local.replaceCategories(remoteCategories)
                }

                // 2. 推送本地删除
                val withDeleted = local.events(includeDeleted = true)
                for (stored in withDeleted.filter { it.deleted }) {
                    val sid = stored.serverId
                    if (sid != null) {
                        try {
                            call { it.deleteEvent(sid) }
                        } catch (e: ApiException) {
                            if (e.code != 404) throw e
                        }
                    }
                    cleanupEventFiles(stored)
                    local.deleteEventRow(stored.localId)
                    uploaded += 1
                }

                // 3. 推送新建 / 完成 / 更新
                val activeRows = local.events(includeDeleted = false)
                for (snapshot in activeRows) {
                    var current = snapshot
                    if (current.serverId == null) {
                        val payload = toPayload(current.item).copy(archived = null)
                        var remote = call { it.createEvent(payload) }
                        if (current.item.archived) {
                            val archivePayload = toPayload(current.item).copy(
                                nextDueDate = current.item.nextDueDate,
                                archived = true,
                            )
                            remote = call { it.updateEvent(remote.id, archivePayload) }
                        }
                        val merged = mergeServerEvent(remote, current)
                        current = current.copy(
                            serverId = remote.id,
                            item = merged,
                            dirty = false,
                            baseRev = remote.rev,
                        )
                        local.upsertEvent(current)
                        local.pendingCompletions(current.localId).forEach { op ->
                            local.deletePendingCompletion(op.id)
                        }
                        uploaded += 1
                    } else {
                        val sid = current.serverId!!.let { it }
                        val pendingOps = local.pendingCompletions(current.localId)
                        if (pendingOps.isNotEmpty()) {
                            var remoteState: EventItem? = try {
                                call { it.getEvent(sid) }.withEffectiveSchedule()
                            } catch (e: ApiException) {
                                if (e.code == 404) null else throw e
                            }
                            for (op in pendingOps) {
                                if (remoteState == null) break
                                val alreadyApplied = if (op.expectedArchived) {
                                    remoteState.archived
                                } else {
                                    !remoteState.archived && remoteState.nextDueDate == op.expectedDue
                                }
                                if (!alreadyApplied) {
                                    val completed = call {
                                        it.completeEvent(sid, CompleteRequest(op.doneOn, op.note))
                                    }.withEffectiveSchedule()
                                    var corrected = completed
                                    if (!op.expectedArchived && op.expectedDue != null &&
                                        completed.nextDueDate != op.expectedDue
                                    ) {
                                        corrected = call {
                                            it.updateEvent(
                                                sid,
                                                toPayload(current.item).copy(
                                                    nextDueDate = op.expectedDue,
                                                    archived = false,
                                                ),
                                            )
                                        }.withEffectiveSchedule()
                                    }
                                    remoteState = corrected
                                    current = current.copy(item = corrected.copy(
                                        id = current.localId,
                                        attachments = current.item.attachments,
                                        logs = current.item.logs,
                                    ))
                                    uploaded += 1
                                }
                                local.deletePendingCompletion(op.id)
                            }
                            current = local.getEvent(current.localId) ?: current
                        }
                        if (current.dirty) {
                            val remote = try {
                                call {
                                    it.updateEvent(sid, toPayload(current.item).copy(archived = current.item.archived))
                                }
                            } catch (e: ApiException) {
                                if (e.code != 404) throw e
                                val created = call { it.createEvent(toPayload(current.item).copy(archived = null)) }
                                if (current.item.archived) {
                                    call {
                                        it.updateEvent(
                                            created.id,
                                            toPayload(current.item).copy(archived = true),
                                        )
                                    }
                                } else {
                                    created
                                }
                            }
                            val merged = mergeServerEvent(remote, current)
                            current = current.copy(
                                serverId = remote.id,
                                item = merged,
                                dirty = false,
                                baseRev = remote.rev,
                            )
                            local.upsertEvent(current)
                            uploaded += 1
                        }
                    }
                }

                // 4. 上传待同步附件
                for (pending in local.pendingAttachments()) {
                    val stored = local.getEvent(pending.eventLocalId) ?: continue
                    val sid = stored.serverId ?: continue
                    val file = File(pending.filePath)
                    if (!file.exists()) {
                        local.deletePendingAttachment(pending.attachmentId)
                        continue
                    }
                    val part = MultipartBody.Part.createFormData(
                        "files",
                        file.name,
                        file.asRequestBody(pending.mime.toMediaType()),
                    )
                    val uploadedItem = try {
                        call { it.uploadAttachments(sid, listOf(part)) }.items.firstOrNull()
                    } catch (e: ApiException) {
                        if (e.code != 404) throw e
                        local.deletePendingAttachment(pending.attachmentId)
                        continue
                    }
                    local.deletePendingAttachment(pending.attachmentId)
                    if (uploadedItem != null) {
                        val uploadedWithLocal = uploadedItem.copy(localPath = file.absolutePath)
                        val fresh = local.getEvent(pending.eventLocalId)
                        if (fresh != null) {
                            val list = fresh.item.attachments.map { att ->
                                if (att.id == pending.attachmentId) uploadedWithLocal else att
                            }
                            local.upsertEvent(
                                fresh.copy(
                                    item = fresh.item.copy(
                                        attachments = list,
                                        attachmentCount = list.size,
                                        coverThumbUrl = list.firstOrNull()?.let { localAttachmentRef(it) },
                                    ),
                                ),
                            )
                        }
                    } else {
                        runCatching { file.delete() }
                    }
                    uploaded += 1
                }

                // 5. 推送待删除附件
                for ((eventLocalId, attachmentId) in local.pendingAttachmentDeletes()) {
                    val stored = local.getEvent(eventLocalId) ?: continue
                    val sid = stored.serverId ?: continue
                    try {
                        call { it.deleteAttachment(sid, attachmentId) }
                    } catch (e: ApiException) {
                        if (e.code != 404) throw e
                    }
                    local.deletePendingAttachmentDelete(eventLocalId, attachmentId)
                    val fresh = local.getEvent(eventLocalId)
                    if (fresh != null) {
                        val list = fresh.item.attachments.filterNot { it.id == attachmentId }
                        local.upsertEvent(
                            fresh.copy(
                                item = fresh.item.copy(
                                    attachments = list,
                                    attachmentCount = list.size,
                                    coverThumbUrl = list.firstOrNull()?.let { localAttachmentRef(it) },
                                ),
                            ),
                        )
                    }
                    uploaded += 1
                }

                // 6. 拉取服务端事件（保留本地未同步修改）
                val remoteEvents = call { it.events().items }
                val remoteIds = remoteEvents.map { it.id }.toSet()
                val localRows = local.events(includeDeleted = true)
                val localByServer = localRows.filter { it.serverId != null }.associateBy { it.serverId!! }
                for (remote in remoteEvents) {
                    val existing = localByServer[remote.id]
                    if (existing != null && (existing.dirty || existing.deleted)) continue
                    val needDetail = existing == null ||
                        existing.baseRev != remote.rev ||
                        (remote.lastCompletedAt != null && existing.item.logs.isEmpty())
                    val detail = if (needDetail) {
                        try {
                            call { it.getEvent(remote.id) }
                        } catch (e: ApiException) {
                            if (e.code == 404) continue else throw e
                        }
                    } else {
                        remote
                    }
                    val localId = existing?.localId ?: remote.id
                    val keptLogs = existing?.item?.logs.orEmpty()
                    val cachedAttachments = existing?.item?.attachments.orEmpty().associateBy { it.id }
                    val mergedAttachments = detail.attachments.map { att ->
                        val cachedPath = cachedAttachments[att.id]?.localPath
                            ?.takeIf { it.isNotBlank() && File(it).exists() }
                        if (cachedPath != null) att.copy(localPath = cachedPath) else att
                    }
                    val keptIds = mergedAttachments.map { it.id }.toSet()
                    existing?.item?.attachments.orEmpty()
                        .filter { it.id !in keptIds }
                        .forEach { att ->
                            att.localPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
                        }
                    val item = detail.copy(
                        id = localId,
                        attachments = mergedAttachments,
                        attachmentCount = mergedAttachments.size,
                        logs = if (detail.logs.isEmpty() && keptLogs.isNotEmpty()) keptLogs else detail.logs,
                    )
                    local.upsertEvent(
                        LocalStore.StoredEvent(
                            localId = localId,
                            serverId = remote.id,
                            item = item,
                            dirty = false,
                            deleted = false,
                            baseRev = detail.rev,
                        ),
                    )
                    downloaded += 1
                }
                for (row in localRows) {
                    val sid = row.serverId ?: continue
                    if (!row.dirty && !row.deleted && sid !in remoteIds) {
                        cleanupEventFiles(row)
                        local.deleteEventRow(row.localId)
                    }
                }

                // 6b. 把服务端附件下载到本机，保证离线也能查看与预览图片
                for (stored in local.events()) {
                    var changed = false
                    val cachedList = stored.item.attachments.map { att ->
                        val existingPath = att.localPath?.takeIf { it.isNotBlank() && File(it).exists() }
                        if (existingPath != null) return@map att
                        val downloadedPath = downloadAttachmentToLocal(att)
                        if (downloadedPath != null) {
                            changed = true
                            att.copy(localPath = downloadedPath)
                        } else {
                            att
                        }
                    }
                    if (changed) {
                        local.upsertEvent(
                            stored.copy(
                                item = stored.item.copy(
                                    attachments = cachedList,
                                    coverThumbUrl = cachedList.firstOrNull()?.let { localAttachmentRef(it) }
                                        ?: stored.item.coverThumbUrl,
                                ),
                            ),
                        )
                    }
                }

                // 7. 同步节假日与默认提前天数
                val year = LocalDate.now().year
                for (y in listOf(year, year + 1)) {
                    try {
                        val items = call { it.holidays(y) }.items
                        local.replaceHolidays(y, items)
                    } catch (e: ApiException) {
                        if (e.code == 401 || e.code == 403) throw e
                    }
                }
                runCatching { call { it.notifySettings().defaultLeadDays } }
                    .onSuccess { local.metaSet(KEY_DEFAULT_LEAD_DAYS, it.coerceIn(0, 365).toString()) }

                prefs.lastSyncAt = System.currentTimeMillis()
                publishLocalReminderEvents()
                SyncResult(
                    uploaded = uploaded,
                    downloaded = downloaded,
                    message = "同步完成：上传 $uploaded 项，拉取 $downloaded 条事件",
                )
            }
        }
    }

    private fun downloadAttachmentToLocal(att: Attachment): String? {
        if (att.id.isBlank()) return null
        val candidates = listOf(att.originalUrl, att.thumbUrl)
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("local://") }
            .distinct()
        if (candidates.isEmpty()) return null
        val ext = when (att.mime.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val dir = attachmentsDir.apply { mkdirs() }
        val dest = File(dir, "${att.id}.$ext")
        for (candidate in candidates) {
            val absolute = absUrl(candidate) ?: continue
            val ok = runCatching {
                val request = Request.Builder().url(absolute).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use false
                    val body = response.body ?: return@use false
                    body.byteStream().use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    true
                }
            }.getOrDefault(false)
            if (ok) return dest.absolutePath
            runCatching { dest.delete() }
        }
        return null
    }

    private fun remapLocalCategories(remoteCategories: List<Category>) {
        val oldCategories = local.categories().associateBy { it.id }
        val remoteById = remoteCategories.associateBy { it.id }
        val remoteByName = remoteCategories.associateBy { it.name }
        val fallback = remoteByName["其他"] ?: remoteCategories.firstOrNull()
        for (stored in local.events(includeDeleted = true)) {
            val currentId = stored.item.categoryId
            val matched = remoteById[currentId]
            if (matched != null) {
                if (stored.item.categoryName != matched.name) {
                    local.upsertEvent(stored.copy(item = stored.item.copy(categoryName = matched.name)))
                }
                continue
            }
            val oldName = oldCategories[currentId]?.name ?: stored.item.categoryName
            val target = remoteByName[oldName] ?: fallback ?: continue
            local.upsertEvent(
                stored.copy(
                    item = stored.item.copy(categoryId = target.id, categoryName = target.name),
                ),
            )
        }
    }

    private fun mergeServerEvent(remote: EventItem, localStored: LocalStore.StoredEvent): EventItem {
        return remote.copy(
            id = localStored.localId,
            attachments = localStored.item.attachments,
            logs = localStored.item.logs.ifEmpty { remote.logs },
            attachmentCount = localStored.item.attachments.size,
            coverThumbUrl = localStored.item.attachments.firstOrNull()?.let { localAttachmentRef(it) }
                ?: localStored.item.coverThumbUrl,
        )
    }

    private fun cleanupEventFiles(stored: LocalStore.StoredEvent) {
        stored.item.attachments.forEach { att ->
            att.localPath?.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        }
        local.pendingAttachments(stored.localId).forEach { pending ->
            runCatching { File(pending.filePath).delete() }
        }
    }

    private fun toPayload(item: EventItem): EventPayload = EventPayload(
        title = item.title,
        categoryId = item.categoryId,
        mode = if (item.mode == "record") "record" else "reminder",
        calendarType = item.calendarType,
        lunarMonth = item.lunarMonth,
        lunarDay = item.lunarDay,
        lunarIsLeap = item.lunarIsLeap,
        nextDueDate = item.nextDueDate,
        repeatUnit = item.repeatUnit,
        repeatInterval = item.repeatInterval,
        repeatMode = item.repeatMode,
        leadDays = item.leadDays,
        note = item.note,
        archived = item.archived,
    )

    private fun nowIso(): String = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME).let { ts ->
        if (ts.length == 19) "$ts.000" else ts
    }

    companion object {
        const val PAGE_SIZE = 20
        private const val KEY_EVENTS = "events"
        private const val KEY_CATEGORIES = "categories"
        const val KEY_MIGRATED = "migrated_v1"
        private const val KEY_DEFAULT_LEAD_DAYS = "default_lead_days"

        val PRESET_CATEGORIES = listOf(
            Category("00000000-0000-4000-8000-000000000001", "生日", 1, true),
            Category("00000000-0000-4000-8000-000000000002", "证件", 2, true),
            Category("00000000-0000-4000-8000-000000000003", "车辆保养", 3, true),
            Category("00000000-0000-4000-8000-000000000004", "纪念日", 4, true),
            Category("00000000-0000-4000-8000-000000000005", "其他", 5, true),
            Category("00000000-0000-4000-8000-000000000006", "药品", 6, true),
            Category("00000000-0000-4000-8000-000000000007", "家电数码", 7, true),
            Category("00000000-0000-4000-8000-000000000008", "健康医疗", 8, true),
            Category("00000000-0000-4000-8000-000000000009", "居家生活", 9, true),
            Category("00000000-0000-4000-8000-000000000010", "工作学习", 10, true),
        )
    }
}

private val EVENT_ORDER: Comparator<EventItem> = compareBy<EventItem>(
    { it.archived },
    { it.nextDueDate },
    { it.createdAt ?: "" },
)

private fun EventItem.toTimelineItem(): TimelineItem = TimelineItem(
    id = id,
    title = title,
    sortDate = nextDueDate,
    categoryId = categoryId,
    categoryName = categoryName,
    mode = mode,
    calendarType = calendarType,
    lunarLabel = lunarLabel,
    nextDueDate = nextDueDate,
    repeatUnit = repeatUnit,
    repeatInterval = repeatInterval,
    repeatMode = repeatMode,
    repeatLabel = repeatLabel,
    anchorMonth = anchorMonth,
    anchorDay = anchorDay,
    leadDays = leadDays,
    note = note,
    archived = archived,
    status = status,
    daysUntil = daysUntil,
    lastCompletedAt = lastCompletedAt,
    attachmentCount = attachmentCount.coerceAtLeast(attachments.size),
    coverThumbUrl = attachments.firstOrNull()?.let { localAttachmentRef(it) } ?: coverThumbUrl,
    createdAt = createdAt,
)

private fun localAttachmentRef(att: Attachment): String {
    val path = att.localPath?.takeIf { it.isNotBlank() } ?: return att.thumbUrl
    if (!File(path).exists()) return att.thumbUrl
    if (att.thumbUrl.startsWith("local://")) return att.thumbUrl
    return "local://${File(path).name}"
}
