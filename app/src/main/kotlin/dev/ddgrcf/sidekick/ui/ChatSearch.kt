package dev.ddgrcf.sidekick.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

internal fun matchingTurnKeys(turns: List<ChatTurn>, query: String): List<String> {
    val term = query.trim()
    if (term.isEmpty()) return emptyList()
    fun matches(value: String) = value.contains(term, ignoreCase = true)
    return turns.mapNotNull { turn ->
        val hit = when (turn) {
            is ChatTurn.User -> turn.textParts.any { matches(it.text) } || turn.mediaParts.any { matches(it.name) }
            is ChatTurn.Assistant -> turn.textBlocks.any(::matches) || turn.mediaParts.any { matches(it.name) }
            is ChatTurn.SystemEvent -> matches(turn.title) || matches(turn.detail)
        }
        if (hit) turn.key else null
    }
}

@Composable
internal fun ConversationSearch(
    turns: List<ChatTurn>,
    target: String?,
    onTarget: (String?) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<String>()) }
    val latestTurns by rememberUpdatedState(turns)
    val currentTarget by rememberUpdatedState(target)
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        val term = query.trim()
        if (term.isEmpty()) return@LaunchedEffect
        delay(180)
        snapshotFlow { latestTurns }.conflate().collect { rows ->
            val keys = withContext(Dispatchers.Default) { matchingTurnKeys(rows, term) }
            hits = keys
            if (currentTarget !in keys) onTarget(keys.lastOrNull())
        }
    }
    val index = hits.indexOf(target)
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                hits = emptyList()
                onTarget(null)
            },
            singleLine = true,
            placeholder = { Text("搜索已加载消息", maxLines = 1) },
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        if (query.isNotBlank()) Text("${index + 1}/${hits.size}", Modifier.padding(start = 6.dp))
        IconButton(enabled = index > 0, onClick = { onTarget(hits[index - 1]) }) {
            Icon(Icons.Rounded.KeyboardArrowUp, "上一条")
        }
        IconButton(enabled = index >= 0 && index < hits.lastIndex, onClick = { onTarget(hits[index + 1]) }) {
            Icon(Icons.Rounded.KeyboardArrowDown, "下一条")
        }
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "关闭搜索") }
    }
}
