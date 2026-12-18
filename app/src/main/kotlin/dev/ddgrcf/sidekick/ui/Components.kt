package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = SidekickThemeExtras.colors.hairline,
    )
}

@Composable
fun ConnectionStatusPill(
    state: ConnectionState,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    val icon: ImageVector
    val tint: Color
    val label: String
    when (state) {
        ConnectionState.CONNECTED -> {
            icon = Icons.Rounded.CloudDone
            tint = extras.success
            label = "已连接"
        }
        ConnectionState.CONNECTING -> {
            icon = Icons.Rounded.Sync
            tint = extras.warning
            label = "连接中"
        }
        ConnectionState.OFFLINE -> {
            icon = Icons.Rounded.CloudOff
            tint = MaterialTheme.colorScheme.error
            label = "离线"
        }
    }

    Row(
        modifier = modifier.padding(horizontal = if (compact) 4.dp else 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = if (compact) label else null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        if (!compact) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}

@Composable
fun ToolIcon(
    tool: String,
    size: Dp = 22.dp,
    contentDescription: String? = tool,
    modifier: Modifier = Modifier,
) {
    val isDark = SidekickThemeExtras.colors.isDark
    Icon(
        imageVector = ToolVisuals.icon(tool),
        contentDescription = contentDescription,
        tint = ToolVisuals.iconTint(tool, isDark),
        modifier = modifier.size(size),
    )
}

@Composable
fun SessionActivityBadge(
    activity: SessionLiveActivity,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val extras = SidekickThemeExtras.colors
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activity.state, activity.sinceMs) {
        if (activity.state == SessionActivityState.WORKING && activity.sinceMs > 0L) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }
    val elapsedText = if (activity.state == SessionActivityState.WORKING && activity.sinceMs > 0L) {
        val sec = ((nowMs - activity.sinceMs).coerceAtLeast(0L) / 1000L)
        when {
            sec < 60L -> "${sec}s"
            sec < 3600L -> "${sec / 60L}m"
            else -> "${sec / 3600L}h"
        }
    } else {
        null
    }

    val containerColor: Color
    val contentColor: Color
    val borderStroke: BorderStroke?
    val label: String
    when (activity.state) {
        SessionActivityState.APPROVAL -> {
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
            borderStroke = null
            label = "等待审批"
        }
        SessionActivityState.INPUT -> {
            containerColor = extras.warningContainer
            contentColor = extras.onWarningContainer
            borderStroke = null
            label = "等你回答"
        }
        SessionActivityState.WORKING -> {
            containerColor = MaterialTheme.colorScheme.secondaryContainer
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            borderStroke = null
            label = if (elapsedText != null) "工作中 · $elapsedText" else "工作中"
        }
        SessionActivityState.ERROR -> {
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
            borderStroke = null
            label = "异常中断"
        }
        SessionActivityState.IDLE -> {
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            borderStroke = BorderStroke(0.5.dp, extras.hairline)
            label = "空闲"
        }
    }

    if (compact && (activity.state == SessionActivityState.IDLE || activity.state == SessionActivityState.WORKING)) {
        val working = activity.state == SessionActivityState.WORKING
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (working) CircularProgressIndicator(Modifier.size(12.dp), color = extras.success, strokeWidth = 2.dp)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                color = if (working) extras.success else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        border = borderStroke,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when (activity.state) {
                SessionActivityState.WORKING -> CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.8.dp,
                    color = contentColor,
                )
                SessionActivityState.APPROVAL -> Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp),
                )
                SessionActivityState.INPUT -> Icon(
                    imageVector = Icons.Rounded.HelpOutline,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp),
                )
                SessionActivityState.ERROR -> Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp),
                )
                SessionActivityState.IDLE -> Icon(
                    imageVector = Icons.Rounded.Sensors,
                    contentDescription = null,
                    tint = extras.success,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (activity.state == SessionActivityState.IDLE) FontWeight.Medium else FontWeight.SemiBold,
                ),
                color = contentColor,
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun ErrorBanner(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                TextButton(
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SwipeRevealActionRow(
    revealed: Boolean,
    actionLabel: String,
    actionContentDescription: String,
    onRevealChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onAction: () -> Unit,
    clickEnabled: Boolean = true,
    backgroundColor: Color = MaterialTheme.colorScheme.background,
    actionIcon: ImageVector = Icons.Rounded.DeleteOutline,
    actionContainerColor: Color = MaterialTheme.colorScheme.error,
    actionContentColor: Color = MaterialTheme.colorScheme.onError,
    content: @Composable () -> Unit,
) {
    val actionWidthDp = 84.dp
    val actionWidthPx = with(LocalDensity.current) { actionWidthDp.toPx() }
    val offsetX = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    LaunchedEffect(revealed, isDragging) {
        if (isDragging) return@LaunchedEffect
        val target = if (revealed) -actionWidthPx else 0f
        if (abs(offsetX.value - target) > 0.5f) {
            offsetX.animateTo(target, tween(180))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clipToBounds(),
    ) {
        val actionVisible = revealed || offsetX.value < -8f
        if (actionVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(actionWidthDp)
                    .fillMaxHeight()
                    .background(actionContainerColor)
                    .clickable(enabled = revealed || offsetX.value <= -actionWidthPx * 0.45f) {
                        SidekickHaptics.heavy(view)
                        onAction()
                    }
                    .testTag("swipe_action_$actionContentDescription"),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = actionIcon,
                        contentDescription = actionContentDescription,
                        tint = actionContentColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = actionContentColor,
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .background(backgroundColor)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        val next = (offsetX.value + delta).coerceIn(-actionWidthPx, 0f)
                        scope.launch { offsetX.snapTo(next) }
                    },
                    onDragStarted = {
                        isDragging = true
                        if (revealed) {
                            onRevealChange(true)
                        }
                    },
                    onDragStopped = {
                        isDragging = false
                        val open = offsetX.value <= -actionWidthPx * 0.45f
                        onRevealChange(open)
                        scope.launch { offsetX.animateTo(if (open) -actionWidthPx else 0f, tween(180)) }
                    },
                )
                .combinedClickable(
                    onClick = {
                        if (revealed) {
                            onRevealChange(false)
                        } else if (clickEnabled) {
                            onClick()
                        }
                    },
                    onLongClick = {
                        if (revealed) {
                            onRevealChange(false)
                        }
                        SidekickHaptics.heavy(view)
                        onLongClick()
                    },
                ),
        ) {
            content()
        }
    }
}

@Composable
internal fun rememberSkeletonPulseAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "skeleton_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton_alpha",
    )
    return alpha
}

@Composable
internal fun ListRowSkeleton(
    count: Int = 3,
    modifier: Modifier = Modifier,
) {
    val alpha = rememberSkeletonPulseAlpha()
    val barColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val subtleColor = MaterialTheme.colorScheme.surfaceContainer
    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(alpha),
    ) {
        repeat(count) { idx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 68.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .background(barColor, CircleShape),
                )
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.56f else 0.42f)
                            .height(14.dp)
                            .background(barColor, RoundedCornerShape(6.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (idx % 2 == 0) 0.78f else 0.64f)
                            .height(11.dp)
                            .background(subtleColor, RoundedCornerShape(6.dp)),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(18.dp)
                        .background(subtleColor, RoundedCornerShape(6.dp)),
                )
            }
            if (idx < count - 1) {
                HairlineDivider(Modifier.padding(start = 52.dp))
            } else {
                HairlineDivider()
            }
        }
    }
}

@Composable
internal fun SheetActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = {
            if (destructive) SidekickHaptics.heavy(view) else SidekickHaptics.tick(view)
            onClick()
        },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = MaterialTheme.typography.bodyLarge, color = tint)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
