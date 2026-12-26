package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.motion.*

@Composable
internal fun AvatarInspector(identity: AgentIdentity, phase: String, controller: AgentAvatarController) {
    val renderer = remember { ModelPreview() }
    var camera by remember(identity.portrait) { mutableStateOf(ModelView.DEFAULT) }
    val view = LocalView.current
    val hint = tr(R.string.agent_avatar_drag_hint)
    fun react(zone: TouchZone) {
        controller.director.enqueue(listOf(AvatarReactionStep(zone.action, 1200L)), AvatarPriority.USER)
        val dizzy = controller.tap()
        if (dizzy) SidekickHaptics.tick(view) else SidekickHaptics.click(view)
    }
    Box(
        Modifier.size(212.dp).clipToBounds().testTag("avatar_inspector")
            .background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                Color.Transparent)), CircleShape)
            .semantics {
                contentDescription = hint
                onClick { react(TouchZone.CENTER); true }
            }
            .pointerInput(controller, identity.portrait) {
                detectTapGestures(
                    onDoubleTap = { camera = ModelView.DEFAULT },
                    onTap = { point ->
                        renderer.hit(point.x / size.width, point.y / size.height)?.let(::react)
                    },
                )
            }
            .pointerInput(identity.portrait) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dragging = false
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        val multi = event.changes.count { it.pressed } >= 2
                        if (!dragging && !multi &&
                            (event.changes.first().position - down.position).getDistance() < viewConfiguration.touchSlop) continue
                        dragging = true
                        val pan = event.calculatePan()
                        val dx = pan.x / size.width
                        val dy = pan.y / size.height
                        camera = if (multi) {
                            val center = event.calculateCentroid(useCurrent = false)
                            camera.transform(center.x / size.width, center.y / size.height, event.calculateZoom(), dx, dy)
                        } else camera.orbit(dx, dy)
                        event.changes.forEach { it.consume() }
                    } while (true)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AgentAvatar(identity, 212.dp, phase, controller = controller, inspector = renderer, camera = camera)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { camera = camera.transform(0.5f, 0.5f, 0.8f) }) { Text("−") }
        TextButton(onClick = { camera = ModelView.DEFAULT }) {
            Text(tr(R.string.avatar_camera_reset, (camera.zoom * 100).toInt()))
        }
        TextButton(onClick = { camera = camera.transform(0.5f, 0.5f, 1.25f) }) { Text("+") }
    }
    Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
