package com.chenghuang.ui.login

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chenghuang.data.model.User
import com.chenghuang.ui.components.CompactTextField
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtAccentSoft
import com.chenghuang.ui.theme.LtAmber
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtInk2
import com.chenghuang.ui.theme.LtLine
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.theme.LtRed
import com.chenghuang.ui.theme.LtSurface
import com.chenghuang.ui.vm.rememberVM

private fun hasLocalNetworkPermission(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_LOCAL_NETWORK,
        ) == PackageManager.PERMISSION_GRANTED

@Composable
fun LoginScreen(
    notice: String? = null,
    onLoggedIn: (User) -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    val vm: LoginViewModel = rememberVM { LoginViewModel(it.repository, it.prefs) }
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(Unit) {
        if (!hasLocalNetworkPermission(context)) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
    BackHandler(enabled = onCancel != null) { onCancel?.invoke() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LtBg)
            .imePadding(),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 96.dp, y = (-70).dp)
                .size(260.dp)
                .background(LtAccentSoft.copy(alpha = 0.85f), CircleShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = (-72).dp, y = 330.dp)
                .size(176.dp)
                .background(Color(0xFFFFEDD8).copy(alpha = 0.75f), CircleShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 70.dp, y = 80.dp)
                .size(200.dp)
                .background(Color(0xFFE6F2EA).copy(alpha = 0.65f), CircleShape),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (onCancel != null) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) {
                        Text("暂不连接，先离线使用", fontSize = 12.sp, color = LtMuted)
                    }
                }
            } else {
                Spacer(Modifier.height(28.dp))
            }
            BrandMark()
            Spacer(Modifier.height(14.dp))
            Text(
                text = "人生时间线",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = LtInk,
                letterSpacing = 0.5.sp,
            )
            Spacer(Modifier.height(5.dp))
            Text("数据默认保存在本机；配置服务器后按需手动同步", fontSize = 12.5.sp, color = LtMuted)
            Spacer(Modifier.height(22.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = LtSurface,
                border = BorderStroke(1.dp, LtLine),
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    if (!notice.isNullOrBlank()) {
                        InfoBanner(notice)
                        Spacer(Modifier.height(12.dp))
                    }
                    FieldLabel("服务器地址")
                    CompactTextField(
                        value = state.serverUrl,
                        onValueChange = vm::onServerChange,
                        placeholder = "http://192.168.1.10:9080",
                        singleLine = true,
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                        height = 44,
                    )
                    Spacer(Modifier.height(11.dp))
                    FieldLabel("密码")
                    CompactTextField(
                        value = state.password,
                        onValueChange = vm::onPasswordChange,
                        placeholder = "登录密码",
                        singleLine = true,
                        enabled = !state.loading,
                        visualTransformation = if (state.showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailing = {
                            Text(
                                text = if (state.showPassword) "隐藏" else "显示",
                                fontSize = 11.5.sp,
                                color = LtAccent,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clickable(onClick = vm::toggleShowPassword)
                                    .padding(horizontal = 4.dp, vertical = 4.dp),
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                        height = 44,
                    )
                    Spacer(Modifier.height(11.dp))
                    FieldLabel("用户名（可选）")
                    CompactTextField(
                        value = state.username,
                        onValueChange = vm::onUsernameChange,
                        placeholder = "留空使用默认账号",
                        singleLine = true,
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { vm.login(onLoggedIn) }),
                        modifier = Modifier.fillMaxWidth(),
                        height = 44,
                    )

                    val loginError = state.error
                    if (!loginError.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LtRed.copy(alpha = 0.07f), ControlShape)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Text(loginError, color = LtRed, fontSize = 11.5.sp, lineHeight = 16.sp)
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { vm.login(onLoggedIn) },
                        enabled = !state.loading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LtAccent,
                            contentColor = Color.White,
                            disabledContainerColor = LtAccent.copy(alpha = 0.55f),
                            disabledContentColor = Color.White,
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    ) {
                        if (state.loading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(17.dp),
                            )
                        } else {
                            Text(if (onCancel != null) "登录并连接同步服务器" else "进入时间线", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            WarningNote(
                "服务器仅用于手动同步，登录后不会自动联网；所有记录仍保存在本机。\n" +
                    "注意：同一 IP 在 10 分钟内连续输错 5 次密码会被永久禁止访问，请确认地址与密码后再登录。\n" +
                    "若服务端开启了 COOKIE_SECURE，请使用 https:// 开头的地址访问；安卓 17 需要允许「本地网络」权限才能访问局域网地址。",
            )
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun BrandMark() {
    Box(
        modifier = Modifier
            .size(58.dp)
            .shadow(8.dp, RoundedCornerShape(18.dp), ambientColor = LtAccent.copy(alpha = 0.25f), spotColor = LtAccent.copy(alpha = 0.35f))
            .background(LtAccent, RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(36.dp)) {
            val w = size.width
            val h = size.height
            val p1 = Offset(w * 0.20f, h * 0.28f)
            val p2 = Offset(w * 0.76f, h * 0.42f)
            val p3 = Offset(w * 0.38f, h * 0.78f)
            val stroke = 2.dp.toPx()
            drawLine(Color.White.copy(alpha = 0.55f), p1, p2, strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(Color.White.copy(alpha = 0.55f), p2, p3, strokeWidth = stroke, cap = StrokeCap.Round)
            drawCircle(Color.White, radius = 3.2.dp.toPx(), center = p1)
            drawCircle(Color.White, radius = 3.2.dp.toPx(), center = p2)
            drawCircle(Color(0xFFFFD37A), radius = 4.2.dp.toPx(), center = p3)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = LtInk2,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun InfoBanner(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(LtAccent.copy(alpha = 0.07f), ControlShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = LtAccent, fontSize = 11.5.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun WarningNote(text: String) {
    Surface(
        color = Color(0xFFFFF8EC),
        shape = ControlShape,
        border = BorderStroke(1.dp, Color(0xFFF2E0BE)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp, end = 8.dp)
                    .size(6.dp)
                    .background(LtAmber, CircleShape),
            )
            Text(text, color = LtMuted, fontSize = 11.5.sp, lineHeight = 17.sp)
        }
    }
}
