package com.chenghuang.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.data.model.Category
import com.chenghuang.data.model.User
import com.chenghuang.ui.components.CardShape
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.ConfirmDialog
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.components.ErrorBanner
import com.chenghuang.ui.components.LtCard
import com.chenghuang.ui.components.SoftChip
import com.chenghuang.ui.components.formatFullTime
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
import com.chenghuang.util.fmtDateTime
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    user: User?,
    vm: SettingsViewModel,
    refreshSignal: Int,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(refreshSignal) {
        if (refreshSignal > 0) {
            vm.start()
            vm.loadCategories()
        }
    }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(3600)
            vm.clearMessage()
        }
    }

    var confirmLogout by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var addOpen by remember { mutableStateOf(false) }
    var addName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Category?>(null) }
    var renameName by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Category?>(null) }

    Column(modifier = modifier.fillMaxSize().background(LtBg)) {
        Column(modifier = Modifier.padding(horizontal = 14.dp).padding(top = 6.dp)) {
            Text("设置", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = LtInk)
            val msg = state.message
            if (!msg.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                val isError = listOf("失败", "不能", "无法", "不一致", "请输入", "需为", "不正确", "错误").any { msg.contains(it) }
                Text(
                    text = msg,
                    color = if (isError) Color(0xFFB3261E) else LtAccent,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isError) LtRed.copy(alpha = 0.08f) else LtAccentSoft, ControlShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // 连接与账号
            LtCard {
                SectionTitle("连接与账号")
                Spacer(Modifier.height(4.dp))
                InfoLine("服务器", state.serverUrl.ifBlank { "未配置" })
                InfoLine("账号", state.username.ifBlank { user?.username ?: "—" })
                InfoLine(
                    "本地缓存",
                    state.cacheSavedAt?.let { "保存于 ${formatFullTime(it)}" } ?: "暂无缓存",
                )
                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = LtLine)
                Spacer(Modifier.height(7.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { confirmClearCache = true },
                        shape = ControlShape,
                        border = BorderStroke(1.dp, LtLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LtInk),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(38.dp),
                    ) { Text("清除本地缓存", fontSize = 13.sp) }
                    OutlinedButton(
                        onClick = { confirmLogout = true },
                        shape = ControlShape,
                        border = BorderStroke(1.dp, LtRed.copy(alpha = 0.4f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LtRed),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(38.dp),
                    ) { Text("退出登录", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    "离线时可浏览本地缓存的最近一次时间线、事件详情、分类与日历数据；所有新建、修改、完成、删除与附件上传都需要联网。",
                    fontSize = 11.5.sp,
                    color = LtFaint,
                    lineHeight = 16.sp,
                )
            }

            // 分类管理
            LtCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        SectionTitle("分类管理")
                        Spacer(Modifier.height(1.dp))
                        Text("预置分类（生日、证件、车辆保养、纪念日、其他、药品、家电数码、健康医疗、居家生活、工作学习）可改名但不可删除；分类下仍有事件时无法删除。", fontSize = 11.5.sp, color = LtFaint, lineHeight = 16.sp)
                    }
                    TextButton(
                        onClick = {
                            addName = ""
                            addOpen = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp),
                    ) { Text("添加", fontSize = 12.5.sp, color = LtAccent, fontWeight = FontWeight.Medium) }
                }
                Spacer(Modifier.height(5.dp))
                val cErr = state.categoriesError
                if (cErr != null) {
                    ErrorBanner(text = cErr, onRetry = { vm.loadCategories() })
                    Spacer(Modifier.height(8.dp))
                }
                if (state.categoriesLoading && state.categories.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(color = LtAccent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("加载分类中…", fontSize = 12.sp, color = LtMuted)
                    }
                } else if (state.categories.isEmpty()) {
                    Text("还没有分类，点击右上角「添加」创建。", fontSize = 12.sp, color = LtFaint, modifier = Modifier.padding(vertical = 6.dp))
                } else {
                    state.categories.forEachIndexed { index, cat ->
                        if (index > 0) HorizontalDivider(color = LtLine.copy(alpha = 0.7f))
                        CategoryRow(
                            category = cat,
                            busy = state.busyCategoryId == cat.id,
                            onRename = {
                                renameName = cat.name
                                renameTarget = cat
                            },
                            onDelete = { deleteTarget = cat },
                        )
                    }
                }
            }

            // 修改密码
            ChangePasswordCard(
                changing = state.changingPassword,
                onSave = { old, new, confirm ->
                    vm.changePassword(old, new, confirm) { }
                },
            )
        }
    }

    if (confirmClearCache) {
        ConfirmDialog(
            title = "清除本地缓存",
            message = "将清除离线可浏览的时间线、事件详情、分类与日历缓存。之后离线状态下将无法查看数据，账号与服务器配置会保留。",
            confirmText = "清除",
            onConfirm = {
                confirmClearCache = false
                vm.clearCache()
            },
            onDismiss = { confirmClearCache = false },
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "退出登录",
            message = "退出后会清除本机保存的登录状态与离线缓存，需要重新输入密码登录。确定退出吗？",
            confirmText = "退出登录",
            danger = true,
            loading = state.loggingOut,
            onConfirm = {
                vm.logout(onLogout)
            },
            onDismiss = { if (!state.loggingOut) confirmLogout = false },
        )
    }

    if (addOpen) {
        AlertDialog(
            onDismissRequest = { if (!state.addingCategory) addOpen = false },
            containerColor = LtSurface,
            shape = CardShape,
            title = { Text("添加分类", fontWeight = FontWeight.SemiBold, fontSize = 16.sp) },
            text = {
                Column {
                    CompactTextField(
                        value = addName,
                        onValueChange = { addName = it },
                        placeholder = "分类名称，例如：保险",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        height = 42,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.addCategory(addName) {
                            addOpen = false
                            addName = ""
                        }
                    },
                    enabled = !state.addingCategory && addName.isNotBlank(),
                ) { Text(if (state.addingCategory) "添加中…" else "添加", color = LtAccent) }
            },
            dismissButton = {
                TextButton(onClick = { addOpen = false }, enabled = !state.addingCategory) { Text("取消", color = LtMuted) }
            },
        )
    }

    val rt = renameTarget
    if (rt != null) {
        AlertDialog(
            onDismissRequest = { if (state.busyCategoryId == null) renameTarget = null },
            containerColor = LtSurface,
            shape = CardShape,
            title = { Text("重命名分类", fontWeight = FontWeight.SemiBold, fontSize = 16.sp) },
            text = {
                CompactTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    placeholder = "新的分类名称",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    height = 42,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.renameCategory(rt.id, renameName) { renameTarget = null }
                    },
                    enabled = state.busyCategoryId == null && renameName.isNotBlank(),
                ) { Text(if (state.busyCategoryId == rt.id) "保存中…" else "保存", color = LtAccent) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }, enabled = state.busyCategoryId == null) { Text("取消", color = LtMuted) }
            },
        )
    }

    val dt = deleteTarget
    if (dt != null) {
        ConfirmDialog(
            title = "删除分类",
            message = "确定删除分类「${dt.name}」吗？如果该分类下还有事件，服务端会拒绝删除。",
            confirmText = "删除",
            danger = true,
            loading = state.busyCategoryId == dt.id,
            onConfirm = {
                deleteTarget = null
                vm.deleteCategory(dt.id)
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = LtInk)
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.5.dp), verticalAlignment = Alignment.Top) {
        Text(label, fontSize = 12.sp, color = LtMuted, modifier = Modifier.width(64.dp))
        Text(
            text = value,
            fontSize = 12.5.sp,
            color = LtInk2,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun CategoryRow(
    category: Category,
    busy: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = category.name,
            fontSize = 13.5.sp,
            color = LtInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (category.isPreset) {
            SoftChip("预置", color = LtMuted, bg = Color(0xFFF1F1EE))
            Spacer(Modifier.width(3.dp))
        }
        if (busy) {
            CircularProgressIndicator(color = LtAccent, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        } else {
            TextButton(
                onClick = onRename,
                contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                modifier = Modifier.height(28.dp),
            ) { Text("改名", fontSize = 12.sp, color = LtAccent) }
            if (!category.isPreset) {
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp),
                ) { Text("删除", fontSize = 12.sp, color = LtRed) }
            }
        }
    }
}

@Composable
private fun ChangePasswordCard(
    changing: Boolean,
    onSave: (old: String, new: String, confirm: String) -> Unit,
) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    LtCard {
        SectionTitle("修改密码")
        Spacer(Modifier.height(7.dp))
        PasswordField(value = old, onValue = { old = it; localError = null }, placeholder = "当前密码")
        Spacer(Modifier.height(6.dp))
        PasswordField(value = new, onValue = { new = it; localError = null }, placeholder = "新密码（6–72 位）")
        Spacer(Modifier.height(6.dp))
        PasswordField(value = confirm, onValue = { confirm = it; localError = null }, placeholder = "再次输入新密码")
        val err = localError
        if (err != null) {
            Spacer(Modifier.height(5.dp))
            Text(err, color = Color(0xFFB3261E), fontSize = 11.5.sp)
        }
        Spacer(Modifier.height(9.dp))
        Button(
            onClick = {
                when {
                    old.isBlank() -> localError = "请输入当前密码"
                    new.length !in 6..72 -> localError = "新密码长度需为 6–72 位"
                    new != confirm -> localError = "两次输入的新密码不一致"
                    else -> {
                        localError = null
                        onSave(old, new, confirm)
                        old = ""
                        new = ""
                        confirm = ""
                    }
                }
            },
            enabled = !changing,
            shape = ControlShape,
            colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(40.dp),
        ) {
            if (changing) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
                Text("提交中…", fontSize = 13.5.sp)
            } else {
                Text("修改密码", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("修改成功后当前登录状态保持不变。", fontSize = 11.5.sp, color = LtFaint)
    }
}

@Composable
private fun PasswordField(value: String, onValue: (String) -> Unit, placeholder: String) {
    CompactTextField(
        value = value,
        onValueChange = onValue,
        placeholder = placeholder,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
        height = 42,
    )
}
