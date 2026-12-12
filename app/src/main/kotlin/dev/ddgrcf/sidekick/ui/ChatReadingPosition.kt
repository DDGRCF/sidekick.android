package dev.ddgrcf.sidekick.ui

import android.content.Context
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.UUID

internal fun Context.chatReadingPositions() = getSharedPreferences("chat_reading_positions", Context.MODE_PRIVATE)

internal const val CHAT_END_OFFSET = 1_000_000

internal data class ChatStart(val index: Int, val offset: Int, val follow: Boolean)

internal fun chatStart(items: List<ChatItem>, total: Int, saved: String?): ChatStart {
    if (saved != null) {
        val key = saved.substringBefore(':')
        val offset = saved.substringAfter(':', "").toIntOrNull()
        val index = items.indexOfFirst { it is ChatItem.Turn && it.key == key }
        if (index >= 0 && offset != null && offset >= 0) return ChatStart(index, offset, false)
    }
    // LazyColumn clamps an oversized offset to the real end, including a tall last turn.
    return ChatStart((total - 1).coerceAtLeast(0), CHAT_END_OFFSET, true)
}

internal fun chatReadingKey(bridge: String, conversation: String): String? {
    if (bridge.isBlank() || conversation.isBlank() || conversation.startsWith("_pending_")) return null
    return UUID.nameUUIDFromBytes("$bridge\u0000$conversation".toByteArray()).toString()
}

// Save the measured turn key (not its shifting list index) only on background or exit.
// The bottom is represented by no bookmark, so new replies are visible on re-entry.
@Composable
internal fun SaveChatPosition(key: String?, state: LazyListState, followBottom: () -> Boolean) {
    if (key == null) return
    val prefs = LocalContext.current.chatReadingPositions()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(key, state, lifecycle) {
        fun save() {
            val info = state.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull { it.index == state.firstVisibleItemIndex } ?: return
            val turn = first.key as? String ?: return
            val value = if (followBottom() || !state.canScrollForward ||
                !(turn.startsWith("user-") || turn.startsWith("asst-") || turn.startsWith("sys-"))
            ) null else "$turn:${state.firstVisibleItemScrollOffset}"
            if (prefs.getString(key, null) != value) prefs.edit().putString(key, value).apply()
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) save() }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            save()
        }
    }
}
