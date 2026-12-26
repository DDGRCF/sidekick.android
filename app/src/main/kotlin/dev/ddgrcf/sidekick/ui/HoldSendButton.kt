package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun HoldSendButton(faceSize: Dp, label: String, send: () -> Unit, queue: () -> Unit, queueOnly: Boolean = false) {
    val latestSend by rememberUpdatedState(send)
    val latestQueue by rememberUpdatedState(queue)
    val view = LocalView.current
    val queueLabel = tr(R.string.docklet_hold_to_queue)
    val colors = MaterialTheme.colorScheme
    var progress by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier.size(faceSize + 12.dp).testTag("composer_steer_button")
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { latestSend(); true }
                onLongClick(label = queueLabel) { latestQueue(); true }
            }
            .focusable()
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    coroutineScope {
                        // 快速轻点立即提交。圆环出现后，松开或滑出只能取消，不能误触插话。
                        var holding = false
                        val timer = launch {
                            delay(180L)
                            holding = true
                            val start = withFrameMillis { it }
                            do {
                                val elapsed = withFrameMillis { it } - start
                                progress = (elapsed / 550f).coerceIn(0f, 1f)
                            } while (progress < 1f)
                            SidekickHaptics.heavy(view)
                            latestQueue()
                        }
                        try {
                            if (tryAwaitRelease() && !holding) {
                                SidekickHaptics.click(view)
                                latestSend()
                            }
                        } finally {
                            timer.cancel()
                            progress = 0f
                        }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0f) {
            CircularProgressIndicator(
                progress = { progress }, modifier = Modifier.size(faceSize + 8.dp).testTag("composer_queue_progress"),
                strokeWidth = 2.dp, color = colors.secondary,
            )
        }
        Box(Modifier.size(faceSize).testTag("composer_steer_face").background(colors.secondary, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(if (queueOnly || progress > 0f) Icons.Rounded.Schedule else Icons.Rounded.ArrowUpward, null, Modifier.size(20.dp), tint = colors.onSecondary)
        }
    }
}
