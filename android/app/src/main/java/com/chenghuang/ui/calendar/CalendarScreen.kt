package com.chenghuang.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.data.model.CalendarEvent
import com.chenghuang.ui.components.CategoryEmojiBadge
import com.chenghuang.ui.components.ErrorBanner
import com.chenghuang.ui.components.LtCard
import com.chenghuang.ui.components.categoryVisual
import com.chenghuang.ui.components.LoadingBox
import com.chenghuang.ui.components.OfflineBanner
import com.chenghuang.ui.components.SoftChip
import com.chenghuang.ui.components.StatusPill
import com.chenghuang.ui.components.statusColor
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAccentSoft
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtFaint
import com.chenghuang.ui.theme.LtGreen
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.ui.theme.NumericStyle
import com.chenghuang.util.toMondayIndex
import com.chenghuang.util.weekHeaderLabels
import com.chenghuang.util.weekdayOf
import java.time.LocalDate

@Composable
fun CalendarScreen(
    vm: CalendarViewModel,
    refreshSignal: Int,
    onOpenEvent: (String) -> Unit,
    onCreateEvent: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(refreshSignal) { if (refreshSignal > 0) vm.refresh() }

    val today = remember { LocalDate.now() }
    val todayStr = today.toString()
    val cells: List<LocalDate?> = remember(state.year, state.month) {
        val first = LocalDate.of(state.year, state.month, 1)
        val leading = first.dayOfWeek.toMondayIndex()
        val len = first.lengthOfMonth()
        val total = ((leading + len + 6) / 7) * 7
        List(total) { i ->
            val dayNum = i - leading + 1
            if (dayNum in 1..len) first.withDayOfMonth(dayNum) else null
        }
    }
    val selected = state.selectedDate
    val selectedEvents: List<CalendarEvent> = selected?.let { state.days[it]?.events }.orEmpty()
    val selectedHoliday = selected?.let { d ->
        state.days[d]?.holidays?.firstOrNull()?.let { it.name to it.isOffDay }
            ?: state.holidays[d]?.let { it.name to it.isOffDay }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(LtBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp)
            .padding(top = 6.dp, bottom = 88.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("日历", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = LtInk, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.refresh() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "刷新", tint = LtInk2, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.height(6.dp))

        if (state.fromCache) {
            OfflineBanner(savedAt = state.cacheSavedAt)
            Spacer(Modifier.height(8.dp))
        }
        val err = state.error
        if (err != null) {
            ErrorBanner(text = err, onRetry = { vm.refresh() })
            Spacer(Modifier.height(8.dp))
        }

        LtCard(padding = PaddingValues(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.prevMonth() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "上个月", tint = LtInk, modifier = Modifier.size(22.dp))
                }
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${state.year} 年 ${state.month} 月",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = LtInk,
                    )
                    if (state.year != today.year || state.month != today.monthValue) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "回到今天",
                            fontSize = 11.sp,
                            color = LtAccent,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                                .clickable { vm.goToday() }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
                IconButton(onClick = { vm.nextMonth() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.KeyboardArrowRight, contentDescription = "下个月", tint = LtInk, modifier = Modifier.size(22.dp))
                }
            }
            if (state.loading) {
                LinearProgressIndicator(
                    color = LtAccent,
                    trackColor = LtAccentSoft,
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
                Spacer(Modifier.height(4.dp))
            }
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                weekHeaderLabels().forEach { label ->
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        color = LtMuted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (state.loading && state.days.isEmpty()) {
                LoadingBox(text = "加载日历…")
            } else {
                cells.chunked(7).forEach { week ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        week.forEach { date ->
                            if (date == null) {
                                Spacer(Modifier.weight(1f).height(48.dp))
                            } else {
                                DayCell(
                                    date = date,
                                    dateStr = date.toString(),
                                    isToday = date.toString() == todayStr,
                                    selected = date.toString() == selected,
                                    events = state.days[date.toString()]?.events.orEmpty(),
                                    holidayLabel = state.days[date.toString()]?.holidays?.firstOrNull()?.name
                                        ?: state.holidays[date.toString()]?.name,
                                    isOffDay = state.days[date.toString()]?.holidays?.firstOrNull()?.isOffDay
                                        ?: state.holidays[date.toString()]?.isOffDay,
                                    hasHoliday = state.days[date.toString()]?.holidays?.isNotEmpty() == true ||
                                        state.holidays.containsKey(date.toString()),
                                    onClick = { vm.selectDate(date.toString()) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HolidayBadge("休", isOffDay = true)
                    Spacer(Modifier.width(3.dp))
                    Text("法定休假", fontSize = 10.5.sp, color = LtMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HolidayBadge("班", isOffDay = false)
                    Spacer(Modifier.width(3.dp))
                    Text("调休上班", fontSize = 10.5.sp, color = LtMuted)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(5.dp).background(LtAccent, CircleShape))
                    Spacer(Modifier.width(3.dp))
                    Text("有事件", fontSize = 10.5.sp, color = LtMuted)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (selected != null) {
            LtCard(padding = PaddingValues(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = formatSelectedDate(selected),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = LtInk,
                        )
                        val h = selectedHoliday
                        if (h != null) {
                            Spacer(Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (h.first.isNotBlank()) {
                                    SoftChip(
                                        text = h.first,
                                        color = if (h.second) LtGreen else LtMuted,
                                        bg = if (h.second) LtGreen.copy(alpha = 0.10f) else Color(0xFFF1F1EE),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                HolidayBadge(if (h.second) "休" else "班", h.second)
                            }
                        }
                    }
                    TextButton(
                        onClick = { onCreateEvent(selected) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp),
                    ) {
                        Text("在此日新建", fontSize = 12.sp, color = LtAccent, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (selectedEvents.isEmpty()) {
                    Text(
                        "当天没有到期事件。",
                        fontSize = 12.sp,
                        color = LtFaint,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        selectedEvents.forEach { ev ->
                            val visual = categoryVisual(ev.categoryName)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                                    .background(visual.background)
                                    .clickable { onOpenEvent(ev.id) }
                                    .padding(horizontal = 9.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CategoryEmojiBadge(emoji = visual.emoji, size = 28.dp)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ev.title,
                                        fontSize = 13.5.sp,
                                        color = LtInk,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = buildString {
                                        if (ev.categoryName.isNotBlank()) append(ev.categoryName)
                                        if (!ev.lunarLabel.isNullOrBlank()) {
                                            if (isNotEmpty()) append(" · ")
                                            append(ev.lunarLabel)
                                        }
                                    }
                                    if (sub.isNotBlank()) {
                                        Text(sub, fontSize = 11.sp, color = LtMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                StatusPill(ev.status)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    dateStr: String,
    isToday: Boolean,
    selected: Boolean,
    events: List<CalendarEvent>,
    holidayLabel: String?,
    isOffDay: Boolean?,
    hasHoliday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.height(48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(
                    when {
                        selected -> LtAccent
                        isToday -> LtAccentSoft
                        else -> Color.Transparent
                    },
                )
                .then(
                    if (isToday && !selected) Modifier.border(1.dp, LtAccent.copy(alpha = 0.45f), CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                fontSize = 12.5.sp,
                fontWeight = if (selected || isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Color.White else if (isToday) LtAccent else LtInk,
                style = NumericStyle,
            )
        }
        Spacer(Modifier.height(1.dp))
        Box(modifier = Modifier.height(16.dp), contentAlignment = Alignment.Center) {
            if (hasHoliday) {
                if (isOffDay == true && !holidayLabel.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        HolidayBadge("休", isOffDay = true, small = true)
                        if (holidayLabel.length <= 2) {
                            Text(holidayLabel, fontSize = 7.5.sp, color = LtGreen, maxLines = 1, lineHeight = 9.sp)
                        }
                    }
                } else {
                    HolidayBadge(if (isOffDay == true) "休" else "班", isOffDay == true, small = true)
                }
            } else if (events.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    events.take(3).forEach { ev ->
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .background(statusColor(ev.status), CircleShape),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HolidayBadge(
    text: String,
    isOffDay: Boolean,
    small: Boolean = false,
) {
    val color = if (isOffDay) LtGreen else LtMuted
    val bg = if (isOffDay) LtGreen.copy(alpha = 0.12f) else Color(0xFFF1F1EE)
    Text(
        text = text,
        color = color,
        fontSize = if (small) 8.5.sp else 10.5.sp,
        lineHeight = if (small) 10.sp else 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .background(bg, androidx.compose.foundation.shape.RoundedCornerShape(3.dp))
            .padding(horizontal = if (small) 2.5.dp else 5.dp, vertical = if (small) 0.5.dp else 1.dp),
    )
}

private fun formatSelectedDate(dateStr: String): String {
    val d = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: return dateStr
    return "${d.monthValue} 月 ${d.dayOfMonth} 日 · ${weekdayOf(dateStr)}"
}
