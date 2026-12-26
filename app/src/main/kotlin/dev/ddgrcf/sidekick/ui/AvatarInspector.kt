package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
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
    val hint = tr(if (ModelPreview.hasJoints(PixelStack.character(identity.portrait).id)) R.string.avatar_joint_hint
        else R.string.agent_avatar_drag_hint)
    fun resetView() {
        renderer.endDrag(false)
        camera = ModelView.DEFAULT
        controller.touchWake()
    }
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
                    onDoubleTap = { resetView() },
                    onTap = { point ->
                        renderer.hit(point.x / size.width, point.y / size.height)?.let(::react)
                    },
                )
            }
            .pointerInput(identity.portrait) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dragging = false
                    var grabbed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.none { it.pressed }) break
                            val multi = event.changes.count { it.pressed } >= 2
                            val travel = event.changes.first().position - down.position
                            if (!dragging && !multi && travel.getDistance() < viewConfiguration.touchSlop) continue
                            val pan = if (!dragging && !multi) travel else event.calculatePan()
                            if (!dragging && !multi) {
                                grabbed = renderer.beginDrag(down.position.x / size.width, down.position.y / size.height)
                            }
                            dragging = true
                            val dx = pan.x / size.width
                            val dy = pan.y / size.height
                            when {
                                multi -> {
                                    if (grabbed) {
                                        renderer.endDrag(false)
                                        grabbed = false
                                    }
                                    val center = event.calculateCentroid(useCurrent = false)
                                    camera = camera.transform(center.x / size.width, center.y / size.height,
                                        event.calculateZoom(), dx, dy)
                                }
                                grabbed -> {
                                    renderer.dragBy(dx, dy)
                                    controller.touchWake()
                                }
                                else -> camera = camera.orbit(dx, dy)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    } finally {
                        if (grabbed) {
                            renderer.endDrag(ValueAnimator.areAnimatorsEnabled())
                            controller.touchWake()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AgentAvatar(identity, 212.dp, phase, controller = controller, inspector = renderer, camera = camera)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { camera = camera.transform(0.5f, 0.5f, 0.8f) }) { Text("−") }
        TextButton(onClick = { resetView() }) {
            Text(tr(R.string.avatar_camera_reset, (camera.zoom * 100).toInt()))
        }
        TextButton(onClick = { camera = camera.transform(0.5f, 0.5f, 1.25f) }) { Text("+") }
    }
    Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
