package com.chenghuang.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.ui.components.ControlShape
import com.chenghuang.ui.login.LoginScreen
import com.chenghuang.ui.main.MainScreen
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.theme.LtInk
import com.chenghuang.ui.theme.LtMuted
import com.chenghuang.ui.vm.rememberVM

private enum class LocalNetPermission { Checking, Granted, Denied }

private fun hasLocalNetworkPermission(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < 37 ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_LOCAL_NETWORK,
        ) == PackageManager.PERMISSION_GRANTED

@Composable
fun RootScreen() {
    val context = LocalContext.current
    var perm by remember {
        mutableStateOf(
            if (hasLocalNetworkPermission(context)) LocalNetPermission.Granted else LocalNetPermission.Checking,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        perm = if (granted) LocalNetPermission.Granted else LocalNetPermission.Denied
    }

    LaunchedEffect(perm) {
        if (perm == LocalNetPermission.Checking) {
            permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (perm == LocalNetPermission.Denied && hasLocalNetworkPermission(context)) {
            perm = LocalNetPermission.Granted
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = LtBg) {
        when (perm) {
            LocalNetPermission.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LtAccent)
            }
            LocalNetPermission.Denied -> LocalNetworkPermissionScreen(
                onRequest = { permissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) },
                onOpenSettings = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    }
                },
            )
            LocalNetPermission.Granted -> RootContent()
        }
    }
}

@Composable
private fun RootContent() {
    val vm: AppViewModel = rememberVM { AppViewModel(it.repository) }
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        RootState.Checking -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = LtAccent)
        }
        is RootState.Login -> LoginScreen(
            notice = s.notice,
            onLoggedIn = vm::onLoggedIn,
        )
        is RootState.Main -> MainScreen(
            user = s.user,
            sessionId = s.sessionId,
            onLogout = vm::logout,
        )
    }
}

@Composable
private fun LocalNetworkPermissionScreen(
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("需要「本地网络」权限", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = LtInk)
        Spacer(Modifier.height(8.dp))
        Text(
            "人生时间线需要连接你自建在局域网（如 192.168.x.x:9080）或私有网络中的服务端，安卓 17 要求授予「本地网络」权限后才能访问局域网地址。\n\n授权后即可正常登录并加载你的时间线数据。",
            fontSize = 12.5.sp,
            color = LtMuted,
            lineHeight = 19.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onRequest,
            shape = ControlShape,
            colors = ButtonDefaults.buttonColors(containerColor = LtAccent, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(42.dp),
        ) {
            Text("授予本地网络权限", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onOpenSettings) {
            Text("前往系统设置开启", fontSize = 12.5.sp, color = LtAccent)
        }
    }
}
