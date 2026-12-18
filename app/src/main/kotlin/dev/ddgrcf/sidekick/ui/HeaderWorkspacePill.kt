package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.WorkspaceContextUi
import kotlinx.coroutines.delay

/** 展开只读会话已有的工作区摘要，进入详情时才加载差异。 */
@Composable
fun HeaderWorkspacePill(
    workspaceContext: WorkspaceContextUi?,
    turnStartedMs: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    sessionId: String = "",
    menuOpen: Boolean = false,
) {
    val directory = workspaceContext?.cwd.orEmpty().trimEnd('/').substringAfterLast('/')
        .ifBlank { if (workspaceContext?.cwd == "/") "/" else "" }
    val branch = workspaceContext?.gitBranch.orEmpty()
    val changes = workspaceContext?.changedFiles?.size ?: 0
    val errors = remember(workspaceContext?.diagnostics) {
        workspaceContext?.diagnostics?.count { it.severity.equals("error", true) } ?: 0
    }
    val nvim = workspaceContext?.nvimConnected == true
    val git = branch.isNotBlank() || changes > 0
    val summary = branch.ifBlank { directory }.ifBlank { if (nvim) "Neovim" else "" }
    val title = directory.ifBlank { summary }
    val subtitle = remember(branch, title, errors, nvim) {
        buildList {
            if (branch.isNotBlank() && branch != title) add(branch)
            if (errors > 0) add("${errors} 个错误")
            if (nvim && title != "Neovim") add("Neovim")
        }.joinToString(" · ")
    }
    val hasDetails = summary.isNotBlank() || changes > 0
    val start = turnStartedMs?.takeIf { it > 0 }
    val canExpand = hasDetails && (start != null || subtitle.isNotEmpty() || title != summary)
    val interaction = remember(sessionId) { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var expanded by remember(sessionId, canExpand) { mutableStateOf(false) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(expanded, pressed, menuOpen) {
        if (expanded && !pressed && !menuOpen) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(5_000L, true, true, true) ?: 5_000L)
            expanded = false
        }
    }
    val action = if (expanded || !canExpand) "打开工作区" else "展开工作区信息"
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClickLabel = action) {
                if (expanded || !canExpand) {
                    expanded = false
                    onClick()
                } else expanded = true
            }
            .semantics { stateDescription = if (expanded) "工作区已展开" else "工作区已收起" }
            .testTag("header_workspace_pill"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(15.dp),
            color = if (pressed) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
            modifier = Modifier.widthIn(max = 164.dp),
        ) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    (fadeIn(tween(140, delayMillis = 60)) togetherWith fadeOut(tween(90)))
                        .using(SizeTransform { _, _ -> tween(220) })
                },
                contentAlignment = Alignment.CenterEnd,
                label = "workspaceSummary",
            ) { detailed ->
                val timer = !detailed && start != null
                val twoLines = detailed && subtitle.isNotEmpty()
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = if (twoLines) 3.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        when {
                            timer -> Icons.Rounded.Schedule
                            git && !detailed -> Icons.Rounded.AccountTree
                            else -> Icons.Rounded.FolderOpen
                        },
                        contentDescription = if (!timer && !hasDetails) "工作区" else null,
                        tint = if (timer || changes > 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    if (timer) {
                        WorkspaceTimer(start)
                    } else if (hasDetails) {
                        if (summary.isNotEmpty()) {
                            Column(Modifier.weight(1f, fill = false)) {
                                Text(
                                    if (detailed) title else summary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                if (twoLines) {
                                    Text(
                                        subtitle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (changes > 0) {
                            Text(
                                if (changes > 99) "99+" else changes.toString(),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.semantics { contentDescription = "$changes 个文件有改动" },
                            )
                        }
                        if (detailed) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(14.dp))
                    } else if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceTimer(start: Long) {
    var now by remember(start) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(start) {
        while (true) {
            delay(1_000L)
            now = System.currentTimeMillis()
        }
    }
    Text(formatPulseDuration(now - start), style = MaterialTheme.typography.labelMedium, maxLines = 1)
}
