package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontFamily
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
    active: Boolean = true,
) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<String>()) }
    val latestTurns by rememberUpdatedState(turns)
    val currentTarget by rememberUpdatedState(target)
    val focus = remember { FocusRequester() }
    BackHandler(enabled = active, onBack = onClose)
    LaunchedEffect(active) { if (active) focus.requestFocus() }
    LaunchedEffect(query, active) {
        if (!active) return@LaunchedEffect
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
    Column(Modifier.fillMaxWidth()) {
        SidekickTopSearchBar(
            query = query,
            barHeight = SessionHeaderHeight,
            onSearch = { if (hits.isNotEmpty()) onTarget(hits.getOrNull(index - 1) ?: hits.last()) },
            onQueryChange = {
                query = it
                hits = emptyList()
                onTarget(null)
            },
            placeholder = tr(R.string.docklet_search_loaded_messages),
            onClose = onClose,
            focusRequester = focus,
            fieldTrailingContent = if (query.isNotBlank()) {
                {
                    Text(
                        text = "${if (hits.isEmpty()) 0 else index + 1}/${hits.size}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
            } else {
                null
            },
            actions = {
                IconButton(
                    enabled = index > 0,
                    onClick = { hits.getOrNull(index - 1)?.let(onTarget) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowUp, tr(R.string.docklet_previous))
                }
                IconButton(
                    enabled = index >= 0 && index < hits.lastIndex,
                    onClick = { hits.getOrNull(index + 1)?.let(onTarget) },
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, tr(R.string.docklet_next))
                }
            },
        )
        HairlineDivider()
    }
}
