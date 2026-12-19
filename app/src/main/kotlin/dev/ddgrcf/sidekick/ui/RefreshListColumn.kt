package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** PullToRefreshBox handles the drag. Keep loading feedback outside the list's measured height. */
@Composable
internal fun BoxScope.RefreshListColumn(
    state: LazyListState,
    showProgress: Boolean,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        overscrollEffect = null,
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        // At the top, anchor the existing gap instead of following the previous first row
        // when a refreshed session moves up. Further down, normal stable row keys take over.
        item { Spacer(Modifier.height(4.dp)) }
        content()
    }
    if (showProgress) {
        LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(2.dp))
    }
}
