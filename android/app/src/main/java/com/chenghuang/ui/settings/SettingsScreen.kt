package com.chenghuang.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.data.model.User
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.ConfirmDialog
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.components.LtCard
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
import com.chenghuang.util.Notifications
import com.chenghuang.util.ReminderScheduler
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(
    user: User?,
    vm: SettingsViewModel,
    refreshSignal: Int,
    loggedIn: Boolean,
    syncing: Boolean,
    pendingCount: Int,
    lastSyncAt: Long?,
    onSync: () -> Unit,
    onConfigureSync: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.start() }
    LaunchedEffect(refreshSignal) {
        if (refreshSignal > 0) {
            vm.start()
        }
    }
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(3600)
            vm.clearMessage()
        }
    }

    var confirmLogout by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
                .versionName
        }.getOrNull() ?: "1.0"
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            ReminderScheduler.reschedule(context)
            Toast.makeText(context, "已开启通知权限", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "未授予通知权限，请在系统设置中开启", Toast.LENGTH_LONG).show()
        }
    }
    val onNotificationSettings: () -> Unit = {
        if (!Notifications.hasPermission(context)) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(context)
        }
    }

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
            // 同步与账号
            LtCard {
                SectionTitle("同步与服务器")
                Spacer(Modifier.height(4.dp))
                InfoLine("服务器", state.serverUrl.ifBlank { "未配置（当前仅本机使用）" })
                InfoLine(
                    "同步账号",
                    when {
                        loggedIn && state.username.isNotBlank() -> state.username
                        loggedIn -> user?.username ?: "已登录"
                        else -> "未登录（仅本机使用）"
                    },
                )
                InfoLine("最近同步", lastSyncAt?.let { formatFullTime(it) } ?: "尚未同步")
                InfoLine(
                    "待同步",
                    if (pendingCount > 0) "$pendingCount 项本地修改待同步" else "没有待同步的修改",
                )
                Spacer(Modifier.height(9.dp))
                Button(
                    onClick = onSync,
                    enabled = !syncing,
                    shape = ControlShape,
                    colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                ) {
                    if (syncing) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("正在同步…", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                    } else {
                        Text(
                            if (loggedIn) "立即同步" else "登录并同步",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onConfigureSync,
                        shape = ControlShape,
                        border = BorderStroke(1.dp, LtLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LtInk),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(38.dp),
                    ) { Text(if (loggedIn) "切换账号 / 服务器" else "配置服务器并登录", fontSize = 13.sp) }
                    if (loggedIn) {
                        OutlinedButton(
                            onClick = { confirmLogout = true },
                            shape = ControlShape,
                            border = BorderStroke(1.dp, LtRed.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LtRed),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.weight(1f).height(38.dp),
                        ) { Text("解绑账号", fontSize = 13.sp) }
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    "所有事件、完成记录与附件都保存在本机，离线也能查看、新建、编辑、完成和删除；只有点击「立即同步」时才会联网，把本地修改上传并按服务端合并。",
                    fontSize = 11.5.sp,
                    color = LtFaint,
                    lineHeight = 16.sp,
                )
            }

            // 系统通知
            LtCard {
                SectionTitle("系统通知")
                Spacer(Modifier.height(4.dp))
                Text(
                    "每个事件会在到期前 N 天（该事件的提前天数）当天 9:00 自动发送提醒，到期当天也会提醒。若未收到提醒，请在「通知设置」中检查系统通知权限，以及小米手机的通知管理设置（允许通知、悬浮通知与锁屏通知）；小米省电策略可能延迟提醒，建议在电池设置中允许本应用后台运行。",
                    fontSize = 11.5.sp,
                    color = LtFaint,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onNotificationSettings,
                    shape = ControlShape,
                    border = BorderStroke(1.dp, LtLine),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LtInk),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                ) { Text("通知设置", fontSize = 13.sp) }
            }

            // AI 一键记录
            AiConfigCard(state = state, vm = vm)

            // 应用更新
            LtCard {
                SectionTitle("应用更新")
                Spacer(Modifier.height(4.dp))
                InfoLine("当前版本", "v$appVersion")
                Spacer(Modifier.height(4.dp))
                Text(
                    "点击下方按钮打开 GitHub Releases 发布页，下载最新的 APK 后直接安装即可覆盖更新，登录状态与数据都会保留（首次可能需要在系统设置中允许浏览器安装未知应用）。",
                    fontSize = 11.5.sp,
                    color = LtFaint,
                    lineHeight = 16.sp,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { openReleasePage(context) },
                    shape = ControlShape,
                    border = BorderStroke(1.dp, LtLine),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LtInk),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                ) { Text("前往发布页下载更新", fontSize = 13.sp) }
            }

            // 修改密码
            if (loggedIn) {
                ChangePasswordCard(
                    changing = state.changingPassword,
                    onSave = { old, new, confirm ->
                        vm.changePassword(old, new, confirm) { }
                    },
                )
            } else {
                LtCard {
                    SectionTitle("修改密码")
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "登录同步账号后可修改服务器端密码。",
                        fontSize = 11.5.sp,
                        color = LtFaint,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "解绑同步账号",
            message = "解绑后仅清除本机保存的登录状态，本地事件、附件与服务器地址都会保留，之后可随时重新登录同步。确定解绑吗？",
            confirmText = "解绑",
            danger = true,
            loading = state.loggingOut,
            onConfirm = {
                vm.logout(onLogout)
            },
            onDismiss = { if (!state.loggingOut) confirmLogout = false },
        )
    }

}

private const val RELEASES_URL = "https://github.com/MarsYi/life-timeline/releases"

private fun openReleasePage(context: Context) {
    val opened = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
    if (!opened) {
        Toast.makeText(context, "无法打开浏览器，请手动访问：$RELEASES_URL", Toast.LENGTH_LONG).show()
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    val started = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!started) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

@Composable
private fun AiConfigCard(state: SettingsUiState, vm: SettingsViewModel) {
    LtCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("AI 一键记录")
            Spacer(Modifier.weight(1f))
            Text(
                text = if (state.aiConfigured) "已配置" else "未配置",
                fontSize = 11.sp,
                color = if (state.aiConfigured) LtAccent else LtMuted,
                modifier = Modifier
                    .background(if (state.aiConfigured) LtAccentSoft else LtLine.copy(alpha = 0.35f), ControlShape)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            "配置任意 OpenAI 兼容接口（自建中转、DeepSeek、OpenRouter 等），即可在时间线点击「AI 记录」，用一句话自动识别并填入表单。",
            fontSize = 11.5.sp,
            color = LtFaint,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(9.dp))
        Text("Base URL", fontSize = 11.5.sp, color = LtMuted)
        Spacer(Modifier.height(4.dp))
        CompactTextField(
            value = state.aiBaseUrl,
            onValueChange = vm::onAiBaseUrlChange,
            placeholder = "https://api.example.com/v1",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            height = 42,
        )
        Spacer(Modifier.height(7.dp))
        Text("模型名称", fontSize = 11.5.sp, color = LtMuted)
        Spacer(Modifier.height(4.dp))
        CompactTextField(
            value = state.aiModel,
            onValueChange = vm::onAiModelChange,
            placeholder = "例如 deepseek-chat / gpt-4o-mini",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            height = 42,
        )
        Spacer(Modifier.height(7.dp))
        Text("API Key", fontSize = 11.5.sp, color = LtMuted)
        Spacer(Modifier.height(4.dp))
        CompactTextField(
            value = state.aiApiKey,
            onValueChange = vm::onAiApiKeyChange,
            placeholder = "sk-...",
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            height = 42,
        )
        Spacer(Modifier.height(9.dp))
        Button(
            onClick = vm::saveAiConfig,
            shape = ControlShape,
            colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(40.dp),
        ) {
            Text("保存 AI 配置", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "接口地址会自动补全 /chat/completions；若已填写完整路径则保持不变。API Key 仅保存在本机，不会上传到同步服务器。",
            fontSize = 11.sp,
            color = LtFaint,
            lineHeight = 15.sp,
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
