package dev.ddgrcf.sidekick.ui

import android.content.ClipData
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.groups.AgentGroups
import dev.ddgrcf.sidekick.groups.GroupAttachments
import dev.ddgrcf.sidekick.groups.R as GroupR
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession
import kotlinx.coroutines.launch

// 群组独立持有草稿，主应用注入附件传输和渲染能力。
@Composable
internal fun WorkstationGroups(
    bridge: String,
    request: suspend (AgentGroupRequest) -> AgentGroupResponse,
    attachments: (@Composable (String) -> GroupAttachments)? = null,
    openSession: (AgentGroupSession) -> Unit = {},
    close: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val identities = LocalAgentIdentities.current ?: rememberAgentIdentities(bridge)
    val avatars = remember(bridge, identities) { WorkstationGroupAvatars(bridge, identities) }
    AgentGroups(
        bridge, request, avatars,
        prose = { text ->
            MarkdownContent(
                md = text, textColor = MaterialTheme.colorScheme.onSurface, cacheDocument = false,
                onCopyCode = { code ->
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(tr(R.string.docklet_code), code)))
                    }
                },
            )
        },
        action = { running, ready, perform ->
            ComposerTrailingControls(
                isRunning = running, hasPayload = ready && !running, onSend = perform, onInterrupt = perform,
                actionDescription = tr(if (running) GroupR.string.group_stop else GroupR.string.group_send),
            )
        },
        attachments = attachments,
        openSession = openSession,
        close = close,
    )
}
