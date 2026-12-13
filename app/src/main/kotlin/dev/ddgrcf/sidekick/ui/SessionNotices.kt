package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val LocalSessionNotices = staticCompositionLocalOf<SessionNotices?> { null }

/** One queue per conversation. A dialog owns the visible host until it closes. */
internal class SessionNotices(scope: CoroutineScope) {
    val host = SnackbarHostState()
    val show: (String) -> Unit = { message -> scope.launch { host.showSnackbar(message) } }
    val windows = mutableStateListOf<Any>()
}

@Composable
internal fun SessionNoticeLayer(content: @Composable () -> Unit) {
    val notices = LocalSessionNotices.current
    if (notices == null) {
        content()
        return
    }
    val window = remember { Any() }
    DisposableEffect(notices) {
        notices.windows.add(window)
        onDispose { notices.windows.remove(window) }
    }
    Box {
        content()
        if (notices.windows.lastOrNull() === window) {
            SnackbarHost(notices.host, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }
}

@Composable
internal fun rememberSessionNotice(): (String) -> Unit {
    LocalSessionNotices.current?.let { return it.show }
    val context = LocalContext.current
    return remember(context) { { text -> toastShort(context, text) } }
}
