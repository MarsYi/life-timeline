package com.chenghuang.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chenghuang.ui.main.MainScreen
import com.chenghuang.ui.theme.LtAccent
import com.chenghuang.ui.theme.LtBg
import com.chenghuang.ui.vm.rememberVM

@Composable
fun RootScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = LtBg) {
        val vm: AppViewModel = rememberVM { AppViewModel(it.repository) }
        val state by vm.state.collectAsStateWithLifecycle()
        when (val s = state) {
            is RootState.Main -> MainScreen(
                user = s.user,
                sessionId = s.sessionId,
                onLoggedIn = vm::onLoggedIn,
                onLogout = vm::logout,
            )
        }
    }
}
