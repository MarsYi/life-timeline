package com.chenghuang.ui.timeline

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.chenghuang.data.model.Attachment
import com.chenghuang.data.model.EventItem
import com.chenghuang.ui.components.AttachmentCell
import com.chenghuang.ui.components.CardShape
import com.chenghuang.ui.components.CategoryEmojiBadge
import com.chenghuang.ui.components.CategoryWatermark
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.ConfirmDialog
import com.chenghuang.ui.components.categoryVisual
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.components.ErrorBanner
import com.chenghuang.ui.components.LtCard
import com.chenghuang.ui.components.LtDatePickerDialog
import com.chenghuang.ui.components.LoadingBox
import com.chenghuang.ui.components.OfflineBanner
import com.chenghuang.ui.components.SoftChip
import com.chenghuang.ui.components.StatusPill
import com.chenghuang.ui.components.rememberImagePicker
import com.chenghuang.ui.components.statusColor
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAccentSoft
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtFaint
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtRed
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.ui.theme.NumericStyle
import com.chenghuang.ui.vm.currentContainer
import com.chenghuang.ui.vm.rememberVM
import com.chenghuang.util.ImageCompressor
import com.chenghuang.util.daysSince
import com.chenghuang.util.eventSubtitle
import com.chenghuang.util.fmtDateTime
import com.chenghuang.util.repeatLabelOf
import com.chenghuang.util.todayStr
import com.chenghuang.util.weekdayOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailSheet(
    eventId: String,
    sessionKey: Long,
    refreshSignal: Int,
    onDismiss: () -> Unit,
    onEdit: (String) -> Unit,
    onChanged: () -> Unit,
    onDeleted: () -> Unit,
) {
    val vm: EventDetailViewModel = rememberVM(key = "detail-$sessionKey") { EventDetailViewModel(it.repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val repo = currentContainer().repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var confirmDelete by remember { mutableStateOf(false) }
    var pendingRemoveAttachment by remember { mutableStateOf<Attachment?>(null) }
    var completeOpen by remember { mutableStateOf(false) }
    var completeDate by remember { mutableStateOf(todayStr()) }
    var completeNote by remember { mutableStateOf("") }
    var showCompletePicker by remember { mutableStateOf(false) }
    var previewModel by remember { mutableStateOf<Any?>(null) }

    LaunchedEffect(eventId, refreshSignal) {
        if (vm.state.value.event?.id != eventId) vm.reset()
        vm.load(eventId)
    }
    LaunchedEffect(eventId) { completeNote = "" }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(3200)
            vm.clearMessage()
        }
    }

    val picker = rememberImagePicker { uris ->
        scope.launch {
            val (files, hint) = withContext(Dispatchers.IO) { ImageCompressor.compressAll(context, uris) }
            vm.upload(eventId, files, hint, onChanged)
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LtBg,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 20.dp),
        ) {
            val ev = state.event
            when {
                state.loading && ev == null -> LoadingBox(modifier = Modifier.padding(top = 20.dp), text = "加载中…")
                ev == null -> {
                    ErrorBanner(text = state.error ?: "加载失败", onRetry = { vm.load(eventId) })
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = onDismiss) { Text("关闭", color = LtAccent) }
                }
                else -> DetailBody(
                    ev = ev,
                    state = state,
                    fromCache = state.fromCache,
                    cacheSavedAt = state.cacheSavedAt,
                    previewEnabled = true,
                    onClose = onDismiss,
                    onEdit = { onEdit(ev.id) },
                    onCompleteClick = {
                        completeDate = todayStr()
                        completeNote = ""
                        completeOpen = true
                    },
                    onDeleteClick = { confirmDelete = true },
                    onPickGallery = picker.launchGallery,
                    onPickCamera = picker.launchCamera,
                    attachmentModel = { att -> repo.attachmentModel(att) },
                    onPreview = { att -> previewModel = repo.previewModel(att) },
                    onRemoveAttachment = { att -> pendingRemoveAttachment = att },
                )
            }
        }
    }

    if (completeOpen && state.event != null) {
        val ev = state.event!!
        AlertDialog(
            onDismissRequest = { if (!state.completing) completeOpen = false },
            containerColor = LtSurface,
            shape = CardShape,
            title = { Text("完成事件", fontWeight = FontWeight.SemiBold, fontSize = 16.sp) },
            text = {
                Column {
                    Text(
                        "标记「${ev.title}」为已完成。当前到期日：${ev.nextDueDate}",
                        fontSize = 12.5.sp,
                        color = LtInk2,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("实际完成日期", fontSize = 11.5.sp, color = LtMuted)
                    Spacer(Modifier.height(4.dp))
                    Box {
                        CompactTextField(
                            value = completeDate,
                            onValueChange = {},
                            readOnly = true,
                            enabled = false,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            height = 40,
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clickable(enabled = !state.completing) { showCompletePicker = true },
                        )
                    }
                    Spacer(Modifier.height(9.dp))
                    Text("完成备注（可选）", fontSize = 11.5.sp, color = LtMuted)
                    Spacer(Modifier.height(4.dp))
                    CompactTextField(
                        value = completeNote,
                        onValueChange = { completeNote = it },
                        placeholder = "例如：已续费 / 保单号",
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (ev.repeatUnit == "none") "一次性事件完成后会归档，不再提醒。"
                        else "完成后会按重复规则自动计算下一次到期日；每年固定日期（纪念日/生日）自动滚动到下一个周年日提醒，完成后推进事件按实际完成日期计算。",
                        fontSize = 11.5.sp,
                        color = LtFaint,
                        lineHeight = 16.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.complete(eventId, completeDate, completeNote.trim(), onChanged = onChanged, onDone = { completeOpen = false })
                    },
                    enabled = !state.completing,
                ) { Text(if (state.completing) "处理中…" else "确认完成", color = LtAccent) }
            },
            dismissButton = {
                TextButton(onClick = { completeOpen = false }, enabled = !state.completing) { Text("取消", color = LtMuted) }
            },
        )
    }

    if (showCompletePicker) {
        LtDatePickerDialog(
            initialDate = completeDate,
            onDismiss = { showCompletePicker = false },
            onSelected = { completeDate = it },
        )
    }

    if (confirmDelete && state.event != null) {
        val ev = state.event!!
        val extra = if (ev.attachmentCount > 0) {
            "；其名下的 ${ev.attachmentCount} 张附件也会一并删除"
        } else {
            ""
        }
        ConfirmDialog(
            title = "删除事件",
            message = "确定删除「${ev.title}」吗？事件删除后不可恢复$extra。",
            confirmText = "删除",
            danger = true,
            loading = state.deleting,
            onConfirm = { vm.delete(eventId) { onDeleted() } },
            onDismiss = { confirmDelete = false },
        )
    }

    val removing = pendingRemoveAttachment
    if (removing != null) {
        ConfirmDialog(
            title = "移除附件",
            message = "该附件会立即从本机移除；若已同步到服务端，下次同步时会删除服务端附件（服务端移入回收站保留 30 天）。确定移除吗？",
            confirmText = "移除",
            danger = true,
            loading = state.busyAttachmentId == removing.id,
            onConfirm = {
                vm.removeAttachment(eventId, removing.id, onChanged)
                pendingRemoveAttachment = null
            },
            onDismiss = { pendingRemoveAttachment = null },
        )
    }

    val preview = previewModel
    if (preview != null) {
        Dialog(
            onDismissRequest = { previewModel = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xFF0F1012)),
            ) {
                AsyncImage(
                    model = preview,
                    contentDescription = "原图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
                IconButton(
                    onClick = { previewModel = null },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
                ) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                }
                Text(
                    "本地附件可直接预览；服务端附件原图需要联网加载",
                    fontSize = 11.5.sp,
                    color = Color(0xAAFFFFFF),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp),
                )
            }
        }
    }
}

@Composable
fun DetailBody(
    ev: EventItem,
    state: EventDetailUiState,
    fromCache: Boolean,
    cacheSavedAt: Long?,
    previewEnabled: Boolean,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    onCompleteClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onPickGallery: () -> Unit,
    onPickCamera: () -> Unit,
    attachmentModel: (Attachment) -> Any?,
    onPreview: (Attachment) -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
) {
    val isRecord = ev.mode == "record"
    val effectiveStatus = when {
        isRecord -> "recorded"
        ev.archived -> "completed"
        else -> ev.status
    }
    val visual = categoryVisual(ev.categoryName)

    Row(verticalAlignment = Alignment.Top) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            CategoryEmojiBadge(emoji = visual.emoji, size = 38.dp)
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(effectiveStatus)
                    if (ev.categoryName.isNotBlank()) SoftChip(ev.categoryName, color = visual.accent, bg = visual.background)
                }
                Spacer(Modifier.height(5.dp))
                Text(ev.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = LtInk, lineHeight = 23.sp)
                Spacer(Modifier.height(3.dp))
                Text(
                    if (isRecord) {
                        "发生日期 ${ev.nextDueDate} · ${weekdayOf(ev.nextDueDate)}"
                    } else {
                        eventSubtitle(ev.calendarType, ev.lunarLabel, ev.nextDueDate) +
                            " · ${weekdayOf(ev.nextDueDate)}"
                    },
                    fontSize = 12.sp,
                    color = LtMuted,
                )
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Close, contentDescription = "关闭", tint = LtMuted, modifier = Modifier.size(19.dp))
        }
    }

    Spacer(Modifier.height(8.dp))
    if (fromCache) {
        OfflineBanner(savedAt = cacheSavedAt)
        Spacer(Modifier.height(6.dp))
    }
    if (!state.error.isNullOrBlank() && state.event != null) {
        ErrorBanner(text = state.error)
        Spacer(Modifier.height(6.dp))
    }
    val message = state.message
    if (!message.isNullOrBlank()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LtAccentSoft, ControlShape)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(message, color = LtAccent, fontSize = 11.5.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
    }

    LtCard(
        padding = androidx.compose.foundation.layout.PaddingValues(12.dp),
        color = visual.background,
        borderColor = visual.border,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            CategoryWatermark(
                emoji = visual.emoji,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 8.dp),
                size = 74.dp,
                alpha = 0.14f,
                rotation = -10f,
            )
            Column {
                if (isRecord) {
                    InfoRow(
                        label = "发生日期",
                        value = "${ev.nextDueDate} · ${weekdayOf(ev.nextDueDate)}",
                        valueColor = LtInk,
                    )
                    InfoRow("事件类型", "仅作记录，不计算到期、不发送提醒")
                    if (ev.note.isNotBlank()) InfoRow("备注", ev.note)
                } else {
                    InfoRow(
                        label = "下次到期",
                        value = "${ev.nextDueDate} · ${weekdayOf(ev.nextDueDate)}",
                        valueColor = if (ev.archived) LtMuted else statusColor(effectiveStatus),
                    )
                    if (ev.calendarType == "lunar" && !ev.lunarLabel.isNullOrBlank()) {
                        InfoRow("农历", ev.lunarLabel)
                    }
                    InfoRow(
                        "重复规则",
                        ev.repeatLabel.ifBlank { repeatLabelOf(ev.calendarType, ev.repeatUnit, ev.repeatInterval, ev.repeatMode) },
                    )
                    InfoRow("提前提醒", "${ev.leadDays} 天")
                    if (ev.note.isNotBlank()) InfoRow("备注", ev.note)
                    if (ev.lastCompletedAt != null) {
                        val since = daysSince(ev.lastCompletedAt)
                        val suffix = if (since != null) " · 已过 $since 天" else ""
                        InfoRow("上次完成", fmtDateTime(ev.lastCompletedAt) + suffix)
                    }
                    if (ev.archived) InfoRow("状态", "已完成并归档，不再提醒")
                }
            }
        }
    }

    Spacer(Modifier.height(9.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (!isRecord && !ev.archived) {
            Button(
                onClick = onCompleteClick,
                shape = ControlShape,
                colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
                modifier = Modifier.weight(1f).height(38.dp),
            ) { Text("完成", fontSize = 13.sp) }
        }
        OutlinedButton(
            onClick = onEdit,
            shape = ControlShape,
            border = BorderStroke(1.dp, LtLine),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = LtInk),
            modifier = Modifier.weight(1f).height(38.dp),
        ) { Text("编辑", fontSize = 13.sp) }
        OutlinedButton(
            onClick = onDeleteClick,
            shape = ControlShape,
            border = BorderStroke(1.dp, LtLine),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = LtRed),
            modifier = Modifier.weight(1f).height(38.dp),
        ) { Text("删除", fontSize = 13.sp) }
    }

    Spacer(Modifier.height(13.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "票据附件（${ev.attachments.size} 张）",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = LtInk,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onPickGallery,
            enabled = !state.uploading,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(30.dp),
        ) { Text("相册", fontSize = 12.5.sp, color = LtAccent) }
        TextButton(
            onClick = onPickCamera,
            enabled = !state.uploading,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(30.dp),
        ) { Text("拍照", fontSize = 12.5.sp, color = LtAccent) }
    }
    if (state.uploading) {
        LinearProgressIndicator(
            color = LtAccent,
            trackColor = LtAccentSoft,
            modifier = Modifier.fillMaxWidth().height(2.dp),
        )
        Spacer(Modifier.height(6.dp))
    }
    if (ev.attachments.isEmpty()) {
        Text(
            "还没有附件，点击上方「相册」或「拍照」添加 PNG / JPEG 图片（单张不超过 20MB，保存在本机，同步后上传）。",
            fontSize = 12.sp,
            color = LtFaint,
            lineHeight = 17.sp,
        )
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ev.attachments.chunked(3).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { att ->
                        AttachmentCell(
                            model = attachmentModel(att),
                            busy = state.busyAttachmentId == att.id || state.uploading,
                            onClick = { if (previewEnabled) onPreview(att) },
                            onDelete = { onRemoveAttachment(att) },
                            modifier = Modifier.weight(1f).aspectRatio(1f),
                        )
                    }
                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    if (ev.logs.isNotEmpty()) {
        Spacer(Modifier.height(13.dp))
        Text("完成记录", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = LtInk)
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ev.logs.forEach { log ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            fmtDateTime(log.happenedAt),
                            fontSize = 11.5.sp,
                            color = LtMuted,
                            style = NumericStyle,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${if (log.action.isBlank() || log.action == "complete") "完成" else log.action}  ${log.fromDueDate ?: "—"} → ${log.toDueDate ?: "归档"}",
                            fontSize = 11.5.sp,
                            color = LtInk2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (log.note.isNotBlank()) {
                        Text("备注：${log.note}", fontSize = 11.5.sp, color = LtMuted, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = LtInk) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, fontSize = 12.sp, color = LtMuted, modifier = Modifier.width(68.dp))
        Text(
            value,
            fontSize = 12.5.sp,
            color = valueColor,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
    }
}
