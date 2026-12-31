package com.chenghuang.ui.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.LifeApp
import com.chenghuang.data.model.AiEventDraft
import com.chenghuang.data.model.User
import com.chenghuang.data.remote.ApiException
import com.chenghuang.ui.ai.AiRecordScreen
import com.chenghuang.ui.ai.AiRecordViewModel
import com.chenghuang.ui.calendar.CalendarScreen
import com.chenghuang.ui.calendar.CalendarViewModel
import com.chenghuang.ui.event.EventFormScreen
import com.chenghuang.ui.login.LoginScreen
import com.chenghuang.ui.settings.SettingsScreen
import com.chenghuang.ui.settings.SettingsViewModel
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAccentSoft
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.ui.timeline.EventDetailSheet
import com.chenghuang.ui.timeline.TimelineScreen
import com.chenghuang.ui.timeline.TimelineViewModel
import com.chenghuang.ui.vm.currentContainer
import com.chenghuang.ui.vm.rememberVM
import com.chenghuang.widget.TimelineWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class MainTab(val label: String, val icon: ImageVector)

private val TABS = listOf(
    MainTab("时间线", Icons.Default.List),
    MainTab("日历", Icons.Default.DateRange),
    MainTab("设置", Icons.Default.Settings),
)

@Composable
fun MainScreen(
    user: User?,
    sessionId: Long,
    onLoggedIn: (User) -> Unit,
    onLogout: () -> Unit,
) {
    val timelineVm: TimelineViewModel = rememberVM(key = "timeline-$sessionId") { TimelineViewModel(it.repository) }
    val calendarVm: CalendarViewModel = rememberVM(key = "calendar-$sessionId") { CalendarViewModel(it.repository) }
    val settingsVm: SettingsViewModel = rememberVM(key = "settings-$sessionId") { SettingsViewModel(it.repository, it.prefs) }
    val aiVm: AiRecordViewModel = rememberVM(key = "ai-$sessionId") { AiRecordViewModel(it.repository, it.aiRecordClient) }

    val context = LocalContext.current
    val container = currentContainer()
    val repository = remember(context) { (context.applicationContext as? LifeApp)?.container?.repository }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { TABS.size })
    val tab = pagerState.currentPage
    var dragTab by remember { mutableStateOf<Int?>(null) }
    var dataVersion by remember { mutableIntStateOf(0) }
    var detailEventId by remember { mutableStateOf<String?>(null) }
    var formOpen by remember { mutableStateOf(false) }
    var formEventId by remember { mutableStateOf<String?>(null) }
    var formPrefillDate by remember { mutableStateOf<String?>(null) }
    var formDraft by remember { mutableStateOf<AiEventDraft?>(null) }
    var formInstance by remember { mutableIntStateOf(0) }
    var aiOpen by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var pendingCount by remember { mutableIntStateOf(0) }
    var lastSyncAt by remember { mutableStateOf<Long?>(repository?.lastSyncAt()) }
    var loggedIn by remember { mutableStateOf(repository?.hasSession() == true) }
    var loginOpen by remember { mutableStateOf(false) }
    var loginNotice by remember { mutableStateOf<String?>(null) }
    var loginForSync by remember { mutableStateOf(false) }
    val calendarState by calendarVm.state.collectAsStateWithLifecycle()

    LaunchedEffect(sessionId) {
        TimelineWidgetUpdater.refresh(context)
        repository?.refreshReminderEvents()
    }
    LaunchedEffect(dataVersion, user) {
        val repo = repository ?: return@LaunchedEffect
        pendingCount = runCatching { repo.pendingCount() }.getOrDefault(0)
        lastSyncAt = repo.lastSyncAt()
        loggedIn = repo.hasSession()
    }

    fun openForm(eventId: String?, prefillDate: String?, draft: AiEventDraft? = null) {
        formEventId = eventId
        formPrefillDate = prefillDate
        formDraft = draft
        formInstance += 1
        formOpen = true
    }

    fun bumpData() {
        dataVersion += 1
        TimelineWidgetUpdater.refresh(context)
        scope.launch { repository?.refreshReminderEvents() }
    }

    fun performSync() {
        val repo = repository ?: return
        if (!repo.hasSession()) {
            loginNotice = null
            loginForSync = true
            loginOpen = true
            return
        }
        if (syncing) return
        syncing = true
        scope.launch {
            try {
                val result = repo.sync()
                loggedIn = repo.hasSession()
                lastSyncAt = repo.lastSyncAt()
                pendingCount = try { repo.pendingCount() } catch (e: Throwable) { pendingCount }
                bumpData()
                snackbarHostState.showSnackbar(result.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val api = e as? ApiException
                val msg = api?.userMessage ?: e.message ?: "同步失败"
                loggedIn = repo.hasSession()
                if (api?.code == 401) {
                    loginNotice = msg
                    loginForSync = true
                    loginOpen = true
                }
                lastSyncAt = repo.lastSyncAt()
                pendingCount = try { repo.pendingCount() } catch (e: Throwable) { pendingCount }
                snackbarHostState.showSnackbar(msg)
            } finally {
                syncing = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(LtBg)) {
        Scaffold(
            containerColor = LtBg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (tab == 0 || tab == 1) {
                    FloatingActionButton(
                        onClick = {
                            val date = if (tab == 1) calendarState.selectedDate else null
                            openForm(null, date)
                        },
                        containerColor = LtAccent,
                        contentColor = Color.White,
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "新建事件", modifier = Modifier.size(22.dp))
                    }
                }
            },
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
                        .background(Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .background(Color.Transparent)
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        dragTab = ((offset.x / size.width) * TABS.size)
                                            .toInt().coerceIn(0, TABS.size - 1)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        dragTab = ((change.position.x / size.width) * TABS.size)
                                            .toInt().coerceIn(0, TABS.size - 1)
                                    },
                                    onDragEnd = {
                                        val target = dragTab
                                        dragTab = null
                                        if (target != null && target != pagerState.currentPage) {
                                            scope.launch { pagerState.animateScrollToPage(target) }
                                        }
                                    },
                                    onDragCancel = { dragTab = null },
                                )
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val activeTab = dragTab ?: tab
                        TABS.forEachIndexed { index, item ->
                            val selected = activeTab == index
                            val tint by animateColorAsState(
                                targetValue = if (selected) LtAccent else LtMuted,
                                label = "tabTint",
                            )
                            val bg by animateColorAsState(
                                targetValue = if (selected) LtAccent.copy(alpha = 0.14f) else Color.Transparent,
                                label = "tabBg",
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(bg)
                                    .clickable {
                                        scope.launch { pagerState.animateScrollToPage(index) }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    item.icon,
                                    contentDescription = item.label,
                                    tint = tint,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(Modifier.height(1.dp))
                                Text(
                                    item.label,
                                    fontSize = 10.sp,
                                    lineHeight = 11.sp,
                                    color = tint,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            },
        ) { inner ->
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize().padding(inner),
            ) { page ->
                when (page) {
                    0 -> TimelineScreen(
                        vm = timelineVm,
                        refreshSignal = dataVersion,
                        syncing = syncing,
                        pendingCount = pendingCount,
                        onSync = { performSync() },
                        onOpenEvent = { detailEventId = it },
                        onCreateEvent = { openForm(null, null) },
                        onAiRecord = { aiOpen = true },
                        modifier = Modifier.fillMaxSize(),
                    )
                    1 -> CalendarScreen(
                        vm = calendarVm,
                        refreshSignal = dataVersion,
                        onOpenEvent = { detailEventId = it },
                        onCreateEvent = { date -> openForm(null, date) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    else -> SettingsScreen(
                        user = user,
                        vm = settingsVm,
                        refreshSignal = dataVersion,
                        loggedIn = loggedIn,
                        syncing = syncing,
                        pendingCount = pendingCount,
                        lastSyncAt = lastSyncAt,
                        onSync = { performSync() },
                        onConfigureSync = {
                            loginNotice = null
                            loginForSync = false
                            loginOpen = true
                        },
                        onLogout = {
                            onLogout()
                            loggedIn = false
                            dataVersion += 1
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val openDetailId = detailEventId
        if (openDetailId != null) {
            EventDetailSheet(
                eventId = openDetailId,
                sessionKey = sessionId,
                refreshSignal = 0,
                onDismiss = { detailEventId = null },
                onEdit = { id ->
                    detailEventId = null
                    openForm(id, null)
                },
                onChanged = { bumpData() },
                onDeleted = {
                    detailEventId = null
                    bumpData()
                    scope.launch { snackbarHostState.showSnackbar("事件已删除") }
                },
            )
        }

        if (aiOpen) {
            val prefs = container.prefs
            AiRecordScreen(
                vm = aiVm,
                configured = !prefs.aiBaseUrl.isNullOrBlank() && !prefs.aiApiKey.isNullOrBlank() && !prefs.aiModel.isNullOrBlank(),
                onDismiss = { aiOpen = false },
                onOpenSettings = {
                    aiOpen = false
                    scope.launch { pagerState.animateScrollToPage(2) }
                },
                onParsed = { draft ->
                    aiOpen = false
                    openForm(null, null, draft)
                },
            )
        }

        if (formOpen) {
            EventFormScreen(
                eventId = formEventId,
                prefillDate = formPrefillDate,
                prefill = formDraft,
                sessionKey = sessionId,
                instanceKey = formInstance,
                onDismiss = {
                    formOpen = false
                    formDraft = null
                },
                onSaved = { message ->
                    formOpen = false
                    formDraft = null
                    bumpData()
                    scope.launch { snackbarHostState.showSnackbar(message) }
                },
            )
        }

        if (loginOpen) {
            Surface(modifier = Modifier.fillMaxSize(), color = LtBg) {
                LoginScreen(
                    notice = loginNotice,
                    onLoggedIn = { loggedInUser ->
                        loginOpen = false
                        onLoggedIn(loggedInUser)
                        loggedIn = repository?.hasSession() == true
                        lastSyncAt = repository?.lastSyncAt()
                        loginNotice = null
                        dataVersion += 1
                        if (loginForSync) {
                            loginForSync = false
                            performSync()
                        }
                    },
                    onCancel = {
                        loginOpen = false
                        loginForSync = false
                        loginNotice = null
                    },
                )
            }
        }
    }
}
