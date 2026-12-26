package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
    var editingPose by remember(identity.portrait) { mutableStateOf(false) }
    val view = LocalView.current
    val currentCamera by rememberUpdatedState(camera)
    val hint = tr(if (ModelPreview.hasJoints(PixelStack.character(identity.portrait).id)) R.string.avatar_joint_hint
        else R.string.agent_avatar_drag_hint)
    fun resetView() {
        renderer.endDrag(false)
        camera = ModelView.DEFAULT
        controller.touchWake()
    }
    fun react(zone: TouchZone) {
        val dizzy = controller.tap(zone)
        if (dizzy) SidekickHaptics.tick(view) else SidekickHaptics.click(view)
    }
    val zoomIn = tr(R.string.avatar_zoom_in)
    val zoomOut = tr(R.string.avatar_zoom_out)
    val reset = tr(R.string.avatar_camera_reset, (camera.zoom * 100).toInt())
    AvatarScene {
        Box(
            Modifier.size(224.dp).clipToBounds().testTag("avatar_inspector")
                .semantics {
                    contentDescription = hint
                    customActions = listOf(
                        CustomAccessibilityAction(tr(R.string.avatar_signature)) { controller.doubleTap(); true },
                        CustomAccessibilityAction(zoomIn) { camera = camera.transform(0.5f, 0.5f, 1.25f); true },
                        CustomAccessibilityAction(zoomOut) { camera = camera.transform(0.5f, 0.5f, 0.8f); true },
                        CustomAccessibilityAction(reset) { resetView(); true },
                    )
                    onClick { react(TouchZone.CENTER); true }
                }
                .pointerInput(controller, identity.portrait) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (currentCamera == ModelView.DEFAULT) controller.doubleTap() else resetView()
                        },
                        onTap = { point ->
                            renderer.hit(point.x / size.width, point.y / size.height)?.let(::react)
                        },
                    )
                }
                .pointerInput(identity.portrait) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val nx = down.position.x / size.width
                        val ny = down.position.y / size.height
                        if (renderer.hit(nx, ny) != null) controller.followTouch(nx, ny)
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
                                editingPose = true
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
                                        val point = event.changes.first().position
                                        controller.followTouch(point.x / size.width, point.y / size.height)
                                    }
                                    else -> camera = camera.orbit(dx, dy)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        } finally {
                            editingPose = false
                            if (grabbed) {
                                renderer.endDrag(ValueAnimator.areAnimatorsEnabled())
                                controller.touchWake()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            AgentAvatar(identity, 224.dp, phase, controller = controller, inspector = renderer, camera = camera,
                editingPose = editingPose)
        }
        if (camera != ModelView.DEFAULT) {
            IconButton(onClick = ::resetView, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = reset, modifier = Modifier.size(20.dp))
            }
        }
    }
}
