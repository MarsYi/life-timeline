package com.chenghuang.ui.event

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.chenghuang.data.model.Category
import com.chenghuang.ui.components.AttachmentCell
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.ConfirmDialog
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.components.ErrorBanner
import com.chenghuang.ui.components.LtDatePickerDialog
import com.chenghuang.ui.components.LoadingBox
import com.chenghuang.ui.components.SelectPill
import com.chenghuang.ui.components.categoryVisual
import com.chenghuang.ui.components.rememberImagePicker
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAccentSoft
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtFaint
import com.chenghuang.ui.theme.LtGreen
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtLineStrong
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.ui.theme.LtSurfaceSoft
import com.chenghuang.ui.vm.currentContainer
import com.chenghuang.ui.vm.rememberVM
import com.chenghuang.util.ImageCompressor
import com.chenghuang.util.lunarDayLabel
import com.chenghuang.util.lunarMonthLabel
import com.chenghuang.util.parseDate
import com.chenghuang.util.repeatUnitLabel
import com.chenghuang.util.todayStr
import com.chenghuang.util.weekdayOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val SheetShape = RoundedCornerShape(18.dp)
private val BlockShape = RoundedCornerShape(12.dp)
private val TileShape = RoundedCornerShape(10.dp)
private val AiExamplePrompts = listOf(
    "我爸农历生日七月初二",
    "今天换了净水器滤芯",
    "车险 3 月 15 日到期",
)

@Composable
fun EventFormScreen(
    eventId: String?,
    prefillDate: String?,
    sessionKey: Long,
    instanceKey: Int,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val vm: EventFormViewModel = rememberVM(key = "form-$sessionKey") {
        EventFormViewModel(it.repository, it.aiRecordClient)
    }
    val state by vm.state.collectAsState()
    val repo = currentContainer().repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showDatePicker by remember { mutableStateOf(false) }
    var pendingRemoveAttachmentId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(eventId, prefillDate, instanceKey) {
        vm.start(eventId, prefillDate, force = true)
    }
    BackHandler(enabled = !state.saving) { onDismiss() }

    val picker = rememberImagePicker { uris ->
        scope.launch {
            val (files, hint) = withContext(Dispatchers.IO) { ImageCompressor.compressAll(context, uris) }
            vm.addPendingFiles(files, hint)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = LtBg) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (!state.saving) onDismiss() }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = LtInk,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Text(
                    text = when {
                        eventId == null && state.mode == "record" -> "新建记录"
                        eventId == null -> "新建事件"
                        state.mode == "record" -> "编辑记录"
                        else -> "编辑事件"
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LtInk,
                )
            }

            if (state.loading) {
                LoadingBox(modifier = Modifier.weight(1f), text = "加载中…")
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val err = state.error
                    if (err != null) {
                        ErrorBanner(
                            text = err,
                            onRetry = if (state.categories.isEmpty()) {
                                { vm.start(eventId, prefillDate, force = true) }
                            } else {
                                null
                            },
                        )
                    }

                    if (eventId == null) {
                        AiCaptureCard(state = state, vm = vm)
                    }

                    Surface(
                        shape = SheetShape,
                        color = LtSurface,
                        border = BorderStroke(1.dp, LtLine),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            ModeSection(state = state, vm = vm)
                            FormDivider()

                            FieldLabel("事件标题", required = true)
                            CompactTextField(
                                value = state.title,
                                onValueChange = vm::onTitleChange,
                                placeholder = if (state.mode == "record") "例如：更换净水器滤芯" else "例如：爸爸生日、汽车保养",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                height = 48,
                            )
                            Spacer(Modifier.height(12.dp))
                            FieldLabel("分类", required = true)
                            CategoryPicker(
                                categories = state.categories,
                                selectedId = state.categoryId,
                                onSelect = vm::selectCategory,
                            )
                            FormDivider()

                            Text(
                                text = if (state.mode == "record") "发生时间" else "到期与提醒",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = LtInk,
                            )
                            Spacer(Modifier.height(10.dp))
                            if (state.mode != "record") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SelectPill("公历", selected = state.calendarType == "solar") { vm.setCalendarType("solar") }
                                    SelectPill("农历", selected = state.calendarType == "lunar") { vm.setCalendarType("lunar") }
                                }
                                Spacer(Modifier.height(10.dp))
                            }

                            if (state.mode == "record" || state.calendarType == "solar") {
                                DateBlock(
                                    label = if (state.mode == "record") "发生日期" else "下次到期日期",
                                    date = state.nextDueDate,
                                    onClick = { showDatePicker = true },
                                )
                                if (state.mode != "record") {
                                    Spacer(Modifier.height(12.dp))
                                    FieldLabel("提前提醒")
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CompactTextField(
                                            value = state.leadDays,
                                            onValueChange = vm::onLeadDaysChange,
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            suffix = "天",
                                            modifier = Modifier.width(94.dp),
                                            height = 42,
                                        )
                                        Row(
                                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            listOf(0, 1, 3, 7, 15).forEach { days ->
                                                SelectPill(
                                                    text = if (days == 0) "当天" else "${days}天",
                                                    selected = state.leadDays == days.toString(),
                                                ) { vm.onLeadDaysChange(days.toString()) }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    RepeatSection(state = state, vm = vm)
                                }
                            } else {
                                LunarSection(state = state, vm = vm)
                            }
                            FormDivider()

                            FieldLabel("备注（可选）")
                            CompactTextField(
                                value = state.note,
                                onValueChange = vm::onNoteChange,
                                placeholder = "补充说明，例如型号、地点、金额等",
                                singleLine = false,
                                minLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                                height = 88,
                            )
                            FormDivider()

                            AttachmentSection(
                                state = state,
                                repo = repo,
                                onLaunchGallery = picker.launchGallery,
                                onLaunchCamera = picker.launchCamera,
                                onRemoveExisting = { pendingRemoveAttachmentId = it },
                                onRemovePending = vm::removePendingFile,
                            )
                        }
                    }
                }

                Surface(color = LtBg) {
                    Column {
                        HorizontalDivider(color = LtLine)
                        Button(
                            onClick = { vm.save(eventId, onSaved) },
                            enabled = !state.saving,
                            shape = BlockShape,
                            colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .height(48.dp),
                        ) {
                            if (state.saving) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("保存中…", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            } else {
                                Text(
                                    text = if (state.mode == "record") "保存记录" else "保存事件",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        LtDatePickerDialog(
            initialDate = state.nextDueDate,
            onDismiss = { showDatePicker = false },
            onSelected = vm::setNextDueDate,
        )
    }

    val removing = pendingRemoveAttachmentId
    if (removing != null && eventId != null) {
        ConfirmDialog(
            title = "移除附件",
            message = "该附件会立即从本机移除；若已同步到服务端，下次同步时会删除服务端附件（服务端移入回收站保留 30 天）。确定移除吗？",
            confirmText = "移除",
            danger = true,
            loading = state.removingAttachmentId == removing,
            onConfirm = {
                vm.removeExistingAttachment(eventId, removing)
                pendingRemoveAttachmentId = null
            },
            onDismiss = { pendingRemoveAttachmentId = null },
        )
    }
}

@Composable
private fun AiCaptureCard(state: EventFormUiState, vm: EventFormViewModel) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFD6E1FB)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(TileShape)
                        .background(LtAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("AI", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("一句话快速填写", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = LtInk)
                    Text("识别后只填入下方表单，不会自动保存", fontSize = 11.sp, color = LtFaint)
                }
            }
            Spacer(Modifier.height(10.dp))
            CompactTextField(
                value = state.aiInput,
                onValueChange = vm::onAiInputChange,
                placeholder = "例如：我爸农历生日七月初二 / 今天换了净水器滤芯",
                singleLine = false,
                minLines = 2,
                enabled = !state.aiLoading,
                modifier = Modifier.fillMaxWidth(),
                height = 68,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("试试", fontSize = 11.sp, color = LtFaint)
                AiExamplePrompts.forEach { example ->
                    Text(
                        text = example,
                        fontSize = 11.5.sp,
                        color = LtInk2,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(LtSurfaceSoft)
                            .border(1.dp, LtLine, RoundedCornerShape(50))
                            .clickable(enabled = !state.aiLoading) { vm.onAiInputChange(example) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "支持农历、公历与重复提醒",
                    fontSize = 11.sp,
                    color = LtFaint,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = vm::runAiParse,
                    enabled = !state.aiLoading && state.aiInput.isNotBlank(),
                    shape = TileShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    if (state.aiLoading) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text("识别中…", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    } else {
                        Text("AI 识别并填入", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            val elapsedMs = state.aiElapsedMs
            val aiErr = state.aiError
            if (!aiErr.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(color = Color(0xFFFDECEC), shape = TileShape) {
                    Text(
                        text = buildString {
                            append(aiErr)
                            if (elapsedMs != null) append("（耗时 ${formatAiElapsed(elapsedMs)}）")
                        },
                        fontSize = 11.5.sp,
                        color = Color(0xFFB3261E),
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            } else if (state.aiFilled) {
                Spacer(Modifier.height(8.dp))
                Surface(color = Color(0xFFEAF6F1), shape = TileShape) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(LtGreen),
                        )
                        Spacer(Modifier.width(7.dp))
                        val cost = elapsedMs?.let { "，耗时 ${formatAiElapsed(it)}" }.orEmpty()
                        Text(
                            text = "已填入下方表单$cost，请确认后保存",
                            fontSize = 11.5.sp,
                            color = LtGreen,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSection(state: EventFormUiState, vm: EventFormViewModel) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BlockShape)
            .background(Color(0xFFF1F2EF))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        ModeOption(
            text = "到期提醒",
            selected = state.mode != "record",
            modifier = Modifier.weight(1f),
        ) { vm.setMode("reminder") }
        ModeOption(
            text = "仅作记录",
            selected = state.mode == "record",
            modifier = Modifier.weight(1f),
        ) { vm.setMode("record") }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = if (state.mode == "record") {
            "记下已经发生的事，方便日后回顾；不计算到期，也不发送提醒。"
        } else {
            "在到期前按提前天数提醒你，并显示在时间线和日历中。"
        },
        fontSize = 11.5.sp,
        color = LtMuted,
        lineHeight = 16.sp,
    )
}

@Composable
private fun ModeOption(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(TileShape)
            .background(if (selected) Color.White else Color.Transparent)
            .border(1.dp, if (selected) LtLine else Color.Transparent, TileShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) LtAccent else LtMuted,
        )
    }
}

@Composable
private fun CategoryPicker(
    categories: List<Category>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    if (categories.isEmpty()) {
        Text("暂无分类", fontSize = 12.5.sp, color = LtFaint)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        categories.chunked(3).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowItems.forEach { category ->
                    val visual = categoryVisual(category.name)
                    val selected = category.id == selectedId
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(TileShape)
                            .background(visual.background)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) LtAccent else visual.border,
                                shape = TileShape,
                            )
                            .clickable { onSelect(category.id) }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(visual.emoji, fontSize = 13.sp)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = category.name,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) visual.accent else LtInk2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DateBlock(label: String, date: String, onClick: () -> Unit) {
    val parsed = parseDate(date)
    val isToday = date == todayStr()
    FieldLabel(label, required = true)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BlockShape)
            .background(LtSurfaceSoft)
            .border(1.dp, LtLine, BlockShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(48.dp),
        ) {
            Text(
                text = parsed?.dayOfMonth?.toString() ?: "--",
                fontSize = 25.sp,
                fontWeight = FontWeight.SemiBold,
                color = LtInk,
                lineHeight = 27.sp,
            )
            Text(
                text = parsed?.let { "${it.monthValue} 月" } ?: "日期",
                fontSize = 10.5.sp,
                color = LtFaint,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = parsed?.let { "${it.year} 年 · ${weekdayOf(date)}" } ?: "请选择日期",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (parsed == null) LtFaint else LtInk,
                )
                if (isToday) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "今天",
                        fontSize = 10.5.sp,
                        color = LtAccent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(LtAccentSoft)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (parsed != null) date else "点击选择日期",
                fontSize = 11.sp,
                color = LtFaint,
            )
        }
        Text("更改", fontSize = 12.sp, color = LtAccent, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun RepeatSection(state: EventFormUiState, vm: EventFormViewModel) {
    FieldLabel("重复规则")
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SelectPill("不重复", state.repeatUnit == "none") { vm.setRepeatUnit("none") }
        SelectPill("每天", state.repeatUnit == "day") { vm.setRepeatUnit("day") }
        SelectPill("每月", state.repeatUnit == "month") { vm.setRepeatUnit("month") }
        SelectPill("每年", state.repeatUnit == "year") { vm.setRepeatUnit("year") }
    }
    if (state.repeatUnit != "none") {
        Spacer(Modifier.height(9.dp))
        Surface(
            shape = TileShape,
            color = LtSurfaceSoft,
            border = BorderStroke(1.dp, LtLine),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("间隔", fontSize = 12.sp, color = LtMuted, modifier = Modifier.width(34.dp))
                OutlinedButton(
                    onClick = { vm.changeInterval(-1) },
                    shape = TileShape,
                    border = BorderStroke(1.dp, LtLine),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(30.dp),
                ) { Text("−", fontSize = 15.sp, color = LtInk) }
                Text(
                    text = repeatUnitLabel(state.repeatUnit, state.repeatInterval),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = LtInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { vm.changeInterval(1) },
                    shape = TileShape,
                    border = BorderStroke(1.dp, LtLine),
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.size(30.dp),
                ) { Text("＋", fontSize = 14.sp, color = LtInk) }
            }
        }
        Spacer(Modifier.height(10.dp))
        FieldLabel("推进方式")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SelectPill("固定日期推进", state.repeatMode == "fixed_schedule") { vm.setRepeatMode("fixed_schedule") }
            SelectPill("完成后推进", state.repeatMode == "after_completion") { vm.setRepeatMode("after_completion") }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                state.repeatUnit == "year" && state.repeatMode == "fixed_schedule" ->
                    "每年固定日期（纪念日/生日）会记录最初发生的日期，并自动滚动到下一个周年日提醒，不会显示逾期。"
                state.repeatMode == "fixed_schedule" ->
                    "固定日期推进：点击「完成」后，从原到期日顺延一个周期；到期未完成会一直显示为逾期。"
                else ->
                    "完成后推进：下一次到期日 = 实际完成日 + 周期（适合保养等按实际完成时间计算的周期）；到期未完成会一直显示为逾期。"
            },
            fontSize = 11.5.sp,
            color = LtMuted,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun LunarSection(state: EventFormUiState, vm: EventFormViewModel) {
    Surface(
        shape = BlockShape,
        color = LtSurfaceSoft,
        border = BorderStroke(1.dp, LtLine),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "农历 ${lunarMonthLabel(state.lunarMonth)}${lunarDayLabel(state.lunarDay)}",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = LtInk,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "每年同一天重复，下次到期日由本机自动换算",
                fontSize = 11.sp,
                color = LtFaint,
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            FieldLabel("农历月", required = true)
            SelectField(
                text = lunarMonthLabel(state.lunarMonth),
                options = (1..12).map { it to lunarMonthLabel(it) },
                onSelect = vm::setLunarMonth,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            FieldLabel("农历日", required = true)
            SelectField(
                text = lunarDayLabel(state.lunarDay),
                options = (1..30).map { it to lunarDayLabel(it) },
                onSelect = vm::setLunarDay,
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { vm.setLunarLeap(!state.lunarIsLeap) },
    ) {
        Checkbox(
            checked = state.lunarIsLeap,
            onCheckedChange = vm::setLunarLeap,
            modifier = Modifier.size(32.dp),
            colors = CheckboxDefaults.colors(
                checkedColor = LtAccent,
                uncheckedColor = LtLineStrong,
            ),
        )
        Text("闰月", fontSize = 13.sp, color = LtInk)
    }
    Spacer(Modifier.height(2.dp))
    Text(
        "农历事件固定按每年同一农历日期重复；闰月年份缺失时自动回退到非闰月。",
        fontSize = 11.5.sp,
        color = LtMuted,
        lineHeight = 16.sp,
    )
}

@Composable
private fun AttachmentSection(
    state: EventFormUiState,
    repo: com.chenghuang.data.repo.LifeRepository,
    onLaunchGallery: () -> Unit,
    onLaunchCamera: () -> Unit,
    onRemoveExisting: (String) -> Unit,
    onRemovePending: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "票据附件（可选）",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = LtInk,
            modifier = Modifier.weight(1f),
        )
        AttachmentAction("相册", onLaunchGallery)
        Spacer(Modifier.width(6.dp))
        AttachmentAction("拍照", onLaunchCamera)
    }
    Spacer(Modifier.height(10.dp))
    if (state.existingAttachments.isNotEmpty()) {
        ExistingAttachmentsGrid(
            items = state.existingAttachments.map { it.id to repo.attachmentModel(it) },
            busyId = state.removingAttachmentId,
            onRemove = onRemoveExisting,
        )
        Spacer(Modifier.height(8.dp))
    }
    if (state.pendingFiles.isNotEmpty()) {
        PendingAttachmentsGrid(
            files = state.pendingFiles,
            onRemove = onRemovePending,
        )
        Spacer(Modifier.height(8.dp))
    }
    if (state.existingAttachments.isEmpty() && state.pendingFiles.isEmpty()) {
        Text(
            "可添加票据或发票图片（PNG/JPEG，单张 ≤20MB），保存时自动压缩并保存到本机。",
            fontSize = 11.5.sp,
            color = LtFaint,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun AttachmentAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = LtAccent,
        modifier = Modifier
            .clip(TileShape)
            .background(LtAccentSoft.copy(alpha = 0.65f))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    )
}

@Composable
private fun FormDivider() {
    HorizontalDivider(
        color = LtLine,
        modifier = Modifier.padding(vertical = 14.dp),
    )
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier, required: Boolean = false) {
    Row(modifier = modifier.padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = LtMuted)
        if (required) {
            Text(" *", fontSize = 12.sp, color = LtRedRequired)
        }
    }
}

private val LtRedRequired = Color(0xFFE5484D)

@Composable
private fun <T> SelectField(
    text: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    placeholder: String = "请选择",
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(ControlShape)
                .background(LtSurface)
                .border(1.dp, if (expanded) LtAccent else LtLine, ControlShape)
                .clickable { expanded = true }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text.ifBlank { placeholder },
                fontSize = 13.5.sp,
                color = if (text.isBlank()) LtFaint else LtInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = LtMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = LtSurface,
            shape = ControlShape,
        ) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label, fontSize = 13.5.sp, color = LtInk) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun ExistingAttachmentsGrid(
    items: List<Pair<String, Any?>>,
    busyId: String?,
    onRemove: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { (id, url) ->
                    AttachmentCell(
                        model = url,
                        busy = busyId == id,
                        onDelete = { onRemove(id) },
                        modifier = Modifier.weight(1f).aspectRatio(1f),
                    )
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun formatAiElapsed(ms: Long): String {
    if (ms < 1000) return "${ms} 毫秒"
    val tenths = ms / 100
    return "${tenths / 10}.${tenths % 10} 秒"
}

@Composable
private fun PendingAttachmentsGrid(files: List<File>, onRemove: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        files.withIndex().toList().chunked(3).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { (index, file) ->
                    AttachmentCell(
                        model = file.toUri(),
                        onDelete = { onRemove(index) },
                        modifier = Modifier.weight(1f).aspectRatio(1f),
                    )
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
