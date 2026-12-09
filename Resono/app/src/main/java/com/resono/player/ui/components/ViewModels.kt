package com.resono.player.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.resono.player.AppContainer
import com.resono.player.appContainer
import kotlinx.coroutines.flow.SharingStarted

/** Creates a screen ViewModel with dependencies from the [AppContainer]. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val container = LocalContext.current.appContainer
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}

/** Keep upstream flows alive briefly across configuration changes. */
val WhileUiSubscribed: SharingStarted = SharingStarted.WhileSubscribed(5_000)
