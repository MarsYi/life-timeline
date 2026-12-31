package com.chenghuang.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chenghuang.data.model.TimelineItem
import com.chenghuang.ui.components.CardShape
import com.chenghuang.ui.components.CategoryEmojiBadge
import com.chenghuang.ui.components.CategoryWatermark
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.categoryVisual
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.components.EmptyState
import com.chenghuang.ui.components.ErrorBanner
import com.chenghuang.ui.components.LtCard
import com.chenghuang.ui.components.LoadingBox
import com.chenghuang.ui.components.OfflineBanner
import com.chenghuang.ui.components.SoftChip
import com.chenghuang.ui.components.StatusDot
import com.chenghuang.ui.components.StatusPill
import com.chenghuang.ui.components.statusColor
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAccentSoft
import com.chenghuang.ui.theme.LtAmber
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtFaint
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtRed
import com.chenghuang.ui.theme.NumericStyle
import com.chenghuang.ui.vm.currentContainer
import com.chenghuang.util.HolidayAgendaEntry
import com.chenghuang.util.HolidayAgendaKind
import com.chenghuang.util.TimelineAgendaEntry
import com.chenghuang.util.buildTimelineAgenda
import com.chenghuang.util.daysSince
import com.chenghuang.util.eventSubtitle
import com.chenghuang.util.monthDayOf
import com.chenghuang.util.repeatLabelOf
import com.chenghuang.util.statusMeta
import com.chenghuang.util.weekdayOf
import kotlin.math.abs

@Composable
fun TimelineScreen(
    vm: TimelineViewModel,
    refreshSignal: Int,
    syncing: Boolean,
    pendingCount: Int,
    onSync: () -> Unit,
    onOpenEvent: (String) -> Unit,
    onCreateEvent: () -> Unit,
    onAiRecord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val repo = currentContainer().repository

    LaunchedEffect(Unit) { vm.initialLoad() }
    LaunchedEffect(refreshSignal) {
        if (refreshSignal > 0) {
            vm.loadCategories()
            vm.refresh()
            vm.loadHighlights()
        }
    }

    val err = state.error
    val agenda = remember(state.items, state.highlights, state.q, state.categoryId) {
        buildTimelineAgenda(
            events = state.items,
            highlights = state.highlights,
            mergeHolidays = state.q.isBlank() && state.categoryId == null,
        )
    }
    Column(modifier = modifier.fillMaxSize().background(LtBg)) {
        Column(modifier = Modifier.padding(horizontal = 14.dp).padding(top = 6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("时间线", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = LtInk, modifier = Modifier.weight(1f))
                if (pendingCount > 0) {
                    Text(
                        "$pendingCount 项待同步",
                        fontSize = 11.sp,
                        color = LtAccent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
                Text(
                    text = "AI 记录",
                    fontSize = 12.sp,
                    color = LtAccent,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(LtAccentSoft)
                        .clickable(onClick = onAiRecord)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
                IconButton(
                    onClick = onSync,
                    enabled = !syncing,
                    modifier = Modifier.size(40.dp),
                ) {
                    if (syncing) {
                        CircularProgressIndicator(
                            color = LtAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "同步", tint = LtInk2, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))

            if (!err.isNullOrBlank()) {
                ErrorBanner(text = err, onRetry = {
                    vm.loadCategories()
                    vm.refresh()
                })
                Spacer(Modifier.height(6.dp))
            }

            val clearTrailing: (@Composable () -> Unit)? = if (state.q.isNotEmpty()) {
                {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable {
                                vm.onQueryChange("")
                                vm.search()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "清空", tint = LtFaint, modifier = Modifier.size(14.dp))
                    }
                }
            } else {
                null
            }
            CompactTextField(
                value = state.q,
                onValueChange = vm::onQueryChange,
                placeholder = "搜索标题、备注、分类…",
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.search() }),
                leading = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = LtFaint, modifier = Modifier.size(16.dp))
                },
                trailing = clearTrailing,
                modifier = Modifier.fillMaxWidth(),
                height = 38,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterPill(label = "全部", selected = state.categoryId == null) { vm.selectCategory(null) }
                state.categories.forEach { c ->
                    FilterPill(label = c.name, selected = state.categoryId == c.id) {
                        vm.selectCategory(if (state.categoryId == c.id) null else c.id)
                    }
                }
                if (state.q.isNotBlank() || state.categoryId != null) {
                    FilterPill(label = "重置", selected = false, active = true) { vm.resetFilters() }
                }
            }
        }

        when {
            state.loading && state.items.isEmpty() -> LoadingBox(modifier = Modifier.weight(1f))
            state.items.isEmpty() && state.records.isEmpty() && state.loaded -> Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(28.dp))
                if (state.q.isBlank() && state.categoryId == null) {
                    EmptyState(
                        title = "还没有事件",
                        description = "记录父母生日、车辆保养、证件到期等重要日子，数据保存在本机，离线也能使用。",
                        actionLabel = "新建事件",
                        onAction = onCreateEvent,
                    )
                } else {
                    EmptyState(
                        title = "没有匹配的事件",
                        description = "试试更换关键词或分类筛选。",
                        actionLabel = "重置筛选",
                        onAction = { vm.resetFilters() },
                    )
                }
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.q.isBlank() && state.categoryId == null && state.items.isNotEmpty()) {
                    item(key = "hero") { HeroCard(items = state.items) }
                }
                if (state.loading) {
                    item(key = "refreshing") {
                        LinearProgressIndicator(
                            color = LtAccent,
                            trackColor = LtAccentSoft,
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                        )
                    }
                }
                items(agenda, key = { it.key }) { entry ->
                    when (entry) {
                        is TimelineAgendaEntry.Event -> TimelineCard(
                            item = entry.item,
                            coverUrl = repo.coverModel(entry.item.coverThumbUrl),
                            onClick = { onOpenEvent(entry.item.id) },
                        )
                        is TimelineAgendaEntry.Holiday -> HolidayAgendaCard(entry.entry)
                    }
                }
                if (state.records.isNotEmpty()) {
                    item(key = "records_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "往期记录",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LtInk2,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                "共 ${state.records.size} 条",
                                fontSize = 11.sp,
                                color = LtMuted,
                            )
                        }
                    }
                    items(state.records, key = { "record_${it.id}" }) { item ->
                        RecordCard(
                            item = item,
                            coverUrl = repo.coverModel(item.coverThumbUrl),
                            onClick = { onOpenEvent(item.id) },
                        )
                    }
                }
                item(key = "footer") {
                    TimelineFooter(
                        state = state,
                        onLoadMore = vm::loadMore,
                    )
                }
            }
        }
    }
}

private data class HolidayVisual(
    val emoji: String,
    val background: Color,
    val border: Color,
    val accent: Color,
)

private fun holidayVisual(entry: HolidayAgendaEntry): HolidayVisual = when (entry.kind) {
    HolidayAgendaKind.WEEKEND -> HolidayVisual("☕", Color(0xFFF4F1FA), Color(0xFFDDD5F0), Color(0xFF6B5AA6))
    HolidayAgendaKind.SOLAR_TERM -> HolidayVisual("🌿", Color(0xFFEAF5EF), Color(0xFFCFE5D8), Color(0xFF2F7D5B))
    HolidayAgendaKind.FESTIVAL -> if (entry.isOffDay) {
        HolidayVisual("🏖️", Color(0xFFFFF3E8), Color(0xFFF6DDC6), Color(0xFFC2692B))
    } else {
        HolidayVisual("🎉", Color(0xFFFFF4F2), Color(0xFFF1D3CD), Color(0xFFB5543B))
    }
}

@Composable
private fun HolidayAgendaCard(entry: HolidayAgendaEntry) {
    val visual = holidayVisual(entry)
    val chip = when (entry.kind) {
        HolidayAgendaKind.WEEKEND -> "休息"
        HolidayAgendaKind.SOLAR_TERM -> "节气"
        HolidayAgendaKind.FESTIVAL -> if (entry.isOffDay) "放假" else "节日"
    }
    LtCard(
        padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        color = visual.background,
        borderColor = visual.border,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(visual.emoji, fontSize = 14.sp, lineHeight = 18.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = entry.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = LtInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(4.dp))
            SoftChip(chip, color = visual.accent, bg = Color.White.copy(alpha = 0.72f))
            Spacer(Modifier.width(6.dp))
            Text(
                text = agendaSubtitle(entry),
                fontSize = 10.5.sp,
                color = LtMuted,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (entry.inProgress) "进行中" else daysLabel(entry.daysUntil),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = visual.accent,
                maxLines = 1,
            )
        }
    }
}

private fun agendaSubtitle(entry: HolidayAgendaEntry): String = when (entry.kind) {
    HolidayAgendaKind.WEEKEND -> {
        val end = entry.endDate
        if (entry.inProgress) {
            val todayPart = if (entry.weekday.isBlank()) "今天" else "今天${entry.weekday}"
            if (!end.isNullOrBlank()) "$todayPart · ${monthDayText(end)} 结束" else todayPart
        } else if (!end.isNullOrBlank()) {
            "${monthDayText(entry.date)} ~ ${monthDayText(end)}"
        } else {
            monthDayText(entry.date)
        }
    }
    HolidayAgendaKind.FESTIVAL -> {
        val end = entry.endDate
        val range = if (!end.isNullOrBlank() && end != entry.date) {
            "${monthDayText(entry.date)} ~ ${monthDayText(end)}"
        } else {
            monthDayText(entry.date)
        }
        if (entry.weekday.isBlank()) range else "$range · ${entry.weekday}"
    }
    HolidayAgendaKind.SOLAR_TERM -> {
        if (entry.weekday.isBlank()) monthDayText(entry.date) else "${monthDayText(entry.date)} · ${entry.weekday}"
    }
}

private fun daysLabel(days: Int): String = if (days == 0) "今天" else "还有 $days 天"

private fun monthDayText(date: String): String = if (date.length >= 10) date.substring(5) else date

@Composable
private fun FilterPill(label: String, selected: Boolean, active: Boolean = false, onClick: () -> Unit) {
    val bg = when {
        selected -> LtAccent
        active -> LtAccentSoft
        else -> Color.White
    }
    val fg = when {
        selected -> Color.White
        active -> LtAccent
        else -> LtInk2
    }
    val borderColor = when {
        selected -> LtAccent
        active -> LtAccent
        else -> LtLine
    }
    Text(
        text = label,
        color = fg,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun HeroCard(items: List<TimelineItem>) {
    val active = items.filter { !it.archived && it.status != "completed" }
    val hero = active.minByOrNull { it.daysUntil ?: 99999 }
    val overdue = active.count { it.status == "overdue" }
    val soon = active.count { it.status == "today" || it.status == "upcoming" }
    val done = items.count { it.archived || it.status == "completed" }

    val visual = categoryVisual(hero?.categoryName.orEmpty())
    LtCard(color = visual.background, borderColor = visual.border) {
        if (hero != null) {
            val tone = when (hero.status) {
                "overdue" -> LtRed
                "today" -> LtAccent
                else -> LtInk
            }
            val bigText = when (hero.status) {
                "today" -> "今天"
                "overdue" -> "逾期 ${abs(hero.daysUntil ?: 0)} 天"
                else -> "${hero.daysUntil ?: 0} 天后"
            }
            val caption = when (hero.status) {
                "overdue" -> "已逾期未处理"
                "today" -> "今天到期"
                else -> "最近到期"
            }
            Box(modifier = Modifier.fillMaxWidth()) {
                CategoryWatermark(
                    emoji = visual.emoji,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-8).dp),
                    size = 58.dp,
                    alpha = 0.95f,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 52.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(bigText, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = tone, style = NumericStyle, lineHeight = 28.sp)
                            Spacer(Modifier.width(6.dp))
                            Text(caption, fontSize = 11.5.sp, color = LtMuted, modifier = Modifier.padding(bottom = 3.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(hero.title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = LtInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        val parts = buildList {
                            add("${hero.nextDueDate} · ${weekdayOf(hero.nextDueDate)}")
                            if (hero.calendarType == "lunar" && !hero.lunarLabel.isNullOrBlank()) add(hero.lunarLabel)
                            val repeat = hero.repeatLabel.ifBlank {
                                repeatLabelOf(hero.calendarType, hero.repeatUnit, hero.repeatInterval, hero.repeatMode)
                            }
                            if (repeat != "不重复") add(repeat)
                        }
                        Text(parts.joinToString(" · "), fontSize = 11.5.sp, color = LtMuted, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            Text("暂无待处理事件", fontSize = 14.sp, color = LtMuted)
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = visual.border)
        Spacer(Modifier.height(7.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            StatColumn("已逾期", overdue, if (overdue > 0) LtRed else LtFaint)
            StatColumn("即将到期", soon, if (soon > 0) LtAmber else LtFaint)
            StatColumn("已完成", done, LtInk)
        }
    }
}

@Composable
private fun StatColumn(label: String, value: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$value", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = color, style = NumericStyle)
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 11.sp, color = LtMuted)
    }
}

@Composable
private fun TimelineCard(item: TimelineItem, coverUrl: Any?, onClick: () -> Unit) {
    val effectiveStatus = if (item.archived) "completed" else item.status
    val (month, day) = monthDayOf(item.sortDate.ifBlank { item.nextDueDate })
    val status = statusMeta(effectiveStatus)
    val visual = categoryVisual(item.categoryName)
    LtCard(
        modifier = Modifier.clip(CardShape).clickable(onClick = onClick),
        padding = PaddingValues(11.dp),
        color = visual.background,
        borderColor = visual.border,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            CategoryWatermark(
                emoji = visual.emoji,
                modifier = Modifier.align(Alignment.CenterEnd).offset(x = 22.dp, y = 6.dp),
                size = 78.dp,
                alpha = 0.16f,
                rotation = -12f,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.width(36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("${month.toInt()}月", fontSize = 10.5.sp, color = LtMuted, style = NumericStyle)
                    Text(day, fontSize = 21.sp, fontWeight = FontWeight.Medium, color = LtInk, style = NumericStyle, lineHeight = 24.sp)
                }
                Spacer(Modifier.width(6.dp))
                CategoryEmojiBadge(emoji = visual.emoji, size = 34.dp)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(color = Color(status.color), size = 6)
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = item.title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = LtInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (item.categoryName.isNotBlank()) {
                            SoftChip(item.categoryName, color = visual.accent, bg = Color.White.copy(alpha = 0.72f))
                        }
                        StatusPill(effectiveStatus, if (item.archived) "已完成" else status.label)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = eventSubtitle(item.calendarType, item.lunarLabel, item.nextDueDate),
                        fontSize = 11.5.sp,
                        color = LtInk2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val daysLine = when {
                            item.archived && item.lastCompletedAt != null -> {
                                val since = daysSince(item.lastCompletedAt)
                                if (since != null) "上次完成后已过 $since 天" else "已归档"
                            }
                            item.archived -> "已归档"
                            item.status == "completed" -> "已归档"
                            else -> daysTextFor(item.status, item.daysUntil)
                        }
                        Text(
                            text = daysLine,
                            fontSize = 11.5.sp,
                            fontWeight = if (!item.archived) FontWeight.Medium else FontWeight.Normal,
                            color = if (item.archived) LtMuted else Color(status.color),
                        )
                        val repeat = item.repeatLabel.ifBlank {
                            repeatLabelOf(item.calendarType, item.repeatUnit, item.repeatInterval, item.repeatMode)
                        }
                        if (repeat.isNotBlank() && repeat != "不重复") {
                            Text(" · $repeat", fontSize = 11.5.sp, color = LtMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (coverUrl != null) {
                    Spacer(Modifier.width(8.dp))
                    Box {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = "附件缩略图",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(LtBg),
                        )
                        if (item.attachmentCount > 1) {
                            Text(
                                text = "${item.attachmentCount}",
                                fontSize = 9.5.sp,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(50))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordCard(item: TimelineItem, coverUrl: Any?, onClick: () -> Unit) {
    val (month, day) = monthDayOf(item.nextDueDate)
    val visual = categoryVisual(item.categoryName)
    LtCard(
        modifier = Modifier.clip(CardShape).clickable(onClick = onClick),
        padding = PaddingValues(11.dp),
        color = visual.background,
        borderColor = visual.border,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.width(36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${month.toInt()}月", fontSize = 10.5.sp, color = LtMuted, style = NumericStyle)
                Text(day, fontSize = 21.sp, fontWeight = FontWeight.Medium, color = LtInk, style = NumericStyle, lineHeight = 24.sp)
            }
            Spacer(Modifier.width(6.dp))
            CategoryEmojiBadge(emoji = visual.emoji, size = 34.dp)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = LtInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (item.categoryName.isNotBlank()) {
                        SoftChip(item.categoryName, color = visual.accent, bg = Color.White.copy(alpha = 0.72f))
                    }
                    StatusPill("recorded")
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "发生日期 ${item.nextDueDate} · ${weekdayOf(item.nextDueDate)}",
                    fontSize = 11.5.sp,
                    color = LtInk2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (coverUrl != null) {
                Spacer(Modifier.width(8.dp))
                AsyncImage(
                    model = coverUrl,
                    contentDescription = "附件缩略图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(LtBg),
                )
            }
        }
    }
}

private fun daysTextFor(status: String, daysUntil: Int?): String {
    if (status == "completed") return "已归档"
    if (daysUntil == null) return ""
    return when {
        daysUntil == 0 -> "今天到期"
        daysUntil > 0 -> "$daysUntil 天后到期"
        else -> "逾期 ${abs(daysUntil)} 天"
    }
}

@Composable
private fun TimelineFooter(state: TimelineUiState, onLoadMore: () -> Unit) {
    val hasMore = state.items.size < state.total
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            state.loadingMore -> LoadingBox()
            hasMore -> Button(
                onClick = onLoadMore,
                shape = ControlShape,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = LtInk2),
                border = androidx.compose.foundation.BorderStroke(1.dp, LtLine),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp),
            ) { Text("加载更多（已显示 ${state.items.size} / ${state.total}）", fontSize = 12.sp) }
            state.items.isNotEmpty() -> Text(
                text = "已显示全部 · 共 ${state.total} 条",
                fontSize = 11.5.sp,
                color = LtFaint,
            )
            else -> Unit
        }
    }
}
