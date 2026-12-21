package com.chenghuang.ui.vm

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.chenghuang.AppContainer
import com.chenghuang.LifeApp

@Composable
fun currentContainer(): AppContainer =
    (LocalContext.current.applicationContext as LifeApp).container

@Composable
inline fun <reified VM : ViewModel> rememberVM(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = currentContainer()
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}
