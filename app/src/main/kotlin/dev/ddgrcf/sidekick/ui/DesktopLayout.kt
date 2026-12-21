package dev.ddgrcf.sidekick.ui

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import kotlin.math.roundToInt

internal enum class DesktopMode { Split, Floating, Full }

internal sealed interface PreviewAction {
    data class Profile(val budget: VideoBudget) : PreviewAction
    data class Switch(val index: Int) : PreviewAction
    data object TogglePointer : PreviewAction
    data object Choose : PreviewAction
    data object Forget : PreviewAction
}

internal data class PreviewSources(
    val count: Int = 0,
    val current: Int = 1,
    val remembered: Boolean = false,
    val pointer: Boolean = false,
)

@Stable
internal class DesktopLayout {
    var showStats by mutableStateOf(false)
    var mode by mutableStateOf(DesktopMode.Split)
        private set
    private var previous by mutableStateOf(DesktopMode.Split)
    var aspect by mutableFloatStateOf(16f / 9f)
    private var adjusted by mutableStateOf(false)
    var fraction by mutableFloatStateOf(.44f)
        private set
    private var widthFraction by mutableFloatStateOf(.6f)
    private var anchor by mutableStateOf(Offset(1f, 0f))
    var canvas by mutableStateOf(IntRect.Zero)
    var origin by mutableStateOf(IntOffset.Zero)

    fun select(next: DesktopMode) {
        if (next == DesktopMode.Full && mode != next) previous = mode
        mode = next
    }

    fun exitFull() = select(previous)

    private var dragHeight = 0f
    private var snapped by mutableStateOf(false)

    private fun maxSplit(height: Int, density: Float) =
        (height - 120 * density).coerceIn(height * .5f, height * .72f)

    private fun fitHeight(density: Float) = canvas.width / aspect + 24 * density

    fun startDrag(density: Float) {
        dragHeight = splitHeight(canvas.height, density).toFloat()
    }

    fun dragBy(delta: Float, density: Float) {
        val height = canvas.height
        if (height <= 0 || canvas.width <= 0) return
        val target = fitHeight(density)
        val max = maxSplit(height, density)
        val min = minOf(132 * density, max)
        // Keep finger travel independent of the snapped surface so small deltas can release it.
        dragHeight = (dragHeight + delta).coerceIn(min, max)
        snapped = target in min..max && kotlin.math.abs(dragHeight - target) <= density * (if (snapped) 26 else 14)
        adjusted = true
        fraction = (if (snapped) target else dragHeight) / height
    }

    fun resize(value: Float) {
        adjusted = true
        snapped = false
        fraction = value.coerceIn(0f, .72f)
    }

    fun splitHeight(height: Int, density: Float): Int {
        val limit = maxSplit(height, density)
        val preferred = when {
            snapped && canvas.width > 0 -> fitHeight(density)
            adjusted || canvas.width <= 0 -> height * fraction
            else -> fitHeight(density).coerceAtMost(height * .6f)
        }
        return preferred.coerceIn(minOf(132 * density, limit), limit).roundToInt()
    }

    fun window(area: IntSize, density: Float): IntRect {
        val margin = minOf((8 * density).roundToInt(), area.width / 8, area.height / 8)
        val maxWidth = area.width - margin * 2
        val maxHeight = area.height - margin * 2
        val preferred = (area.width * widthFraction).roundToInt()
            .coerceIn(minOf((200 * density).roundToInt(), maxWidth), maxWidth)
        val height = (preferred / aspect).roundToInt().coerceAtMost(maxHeight)
        val width = (height * aspect).roundToInt().coerceIn(minOf((200 * density).roundToInt(), preferred), preferred)
        val x = margin + ((maxWidth - width) * anchor.x).roundToInt()
        val y = margin + ((maxHeight - height) * anchor.y).roundToInt()
        return IntRect(x, y, x + width, y + height)
    }

    fun move(area: IntSize, density: Float, pan: Offset, zoom: Float) {
        val old = window(area, density)
        widthFraction = (old.width * zoom / area.width.coerceAtLeast(1)).coerceIn(.3f, .94f)
        val next = window(area, density)
        val margin = minOf((8 * density).roundToInt(), area.width / 8, area.height / 8)
        fun position(center: Int, delta: Float, size: Int, available: Int, previous: Float): Float {
            val space = available - size - margin * 2
            return if (space <= 0) previous else ((center + delta - size / 2f - margin) / space).coerceIn(0f, 1f)
        }
        anchor = Offset(
            position(old.center.x, pan.x, next.width, area.width, anchor.x),
            position(old.center.y, pan.y, next.height, area.height, anchor.y),
        )
    }
}

// Keep the video in one composition slot above the scaffold, even in full screen.
@Composable
internal fun DesktopHost(
    layout: DesktopLayout?,
    preview: @Composable (DesktopLayout) -> Unit,
    chat: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    Box(Modifier.fillMaxSize().onGloballyPositioned { layout?.origin = it.positionInRoot().round() }) {
        val reserved = if (layout?.mode == DesktopMode.Split)
            layout.splitHeight(layout.canvas.height, density.density) else 0
        chat(if (layout == null) Modifier else Modifier.onGloballyPositioned {
            val bounds = it.boundsInRoot()
            layout.canvas = IntRect(bounds.topLeft.round(), bounds.bottomRight.round())
        }.padding(top = with(density) { reserved.toDp() }))
        if (layout != null) preview(layout)
    }
}

@Composable
internal fun DesktopPane(
    layout: DesktopLayout,
    live: Boolean,
    dismiss: () -> Unit,
    sources: PreviewSources = PreviewSources(),
    onSource: (PreviewAction) -> Unit = {},
    video: @Composable (toggle: () -> Unit) -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val mode = layout.mode
    var controls by remember(mode, live) { mutableStateOf(true) }
    var menu by remember(mode, live) { mutableStateOf(false) }
    var pressing by remember { mutableStateOf(false) }
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        3000L, containsIcons = true, containsText = false, containsControls = true,
    ) ?: 3000L
    LaunchedEffect(mode, live, controls, pressing, menu, timeout, sources.pointer) {
        if (live && !sources.pointer && controls && !pressing && !menu) {
            delay(timeout)
            controls = false
        }
    }
    val full = mode == DesktopMode.Full
    val floating = mode == DesktopMode.Floating
    var manualLandscape by remember(full, sources.current) { mutableStateOf<Boolean?>(null) }
    val landscape = manualLandscape ?: (layout.aspect >= 1f)
    if (full) ImmersivePreview(landscape)
    BackHandler {
        if (full) layout.exitFull() else dismiss()
    }
    val canvas = layout.canvas
    val window = if (floating) layout.window(canvas.size, density.density) else IntRect.Zero
    val size = if (floating) window.size else IntSize(canvas.width, layout.splitHeight(canvas.height, density.density))
    val offset = canvas.topLeft - layout.origin + if (floating) window.topLeft else IntOffset.Zero
    val frame = if (full) Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()
    else Modifier.offset { offset }.size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
        .clip(RoundedCornerShape(if (floating) 14.dp else 0.dp))
    val edge = if (floating) Modifier.border(1.dp, colors.outline.copy(alpha = .55f), RoundedCornerShape(14.dp)) else Modifier
    Column(frame.then(edge).background(Color.Black)) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            video { if (live) controls = !controls }
            androidx.compose.animation.AnimatedVisibility(
                visible = !live || sources.pointer || controls,
                modifier = Modifier.align(Alignment.TopEnd).pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pressing = true
                        try {
                            while (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) Unit
                        } finally {
                            pressing = false
                        }
                    }
                },
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(160)),
            ) {
                PreviewControls(
                    mode, live, layout::select, dismiss, sources, menu, { menu = it }, onSource,
                    landscape, { manualLandscape = !landscape }, layout,
                )
            }
        }
        if (mode == DesktopMode.Split) {
            val interactions = remember { MutableInteractionSource() }
            val dragging by interactions.collectIsDraggedAsState()
            val handle by animateColorAsState(
                if (dragging) colors.secondary else colors.secondary.copy(alpha = .65f),
                label = "previewDivider",
            )
            val strip by animateColorAsState(
                if (dragging) colors.secondaryContainer else colors.background,
                label = "previewStrip",
            )
            val drag = rememberDraggableState { delta ->
                layout.dragBy(delta, density.density)
            }
            Box(
                Modifier.fillMaxWidth().height(24.dp).background(strip)
                    .draggable(
                        drag, Orientation.Vertical, interactionSource = interactions,
                        onDragStarted = { layout.startDrag(density.density) },
                    )
                    .semantics {
                        contentDescription = "调整分屏高度"
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            (layout.splitHeight(canvas.height, density.density) / canvas.height.coerceAtLeast(1).toFloat()).coerceAtMost(.72f), 0f..0.72f,
                        )
                        setProgress { layout.resize(it); true }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(36.dp, 4.dp).background(handle, RoundedCornerShape(2.dp)))
            }
        }
    }
}

@Composable
private fun PreviewControls(
    mode: DesktopMode,
    live: Boolean,
    select: (DesktopMode) -> Unit,
    dismiss: () -> Unit,
    sources: PreviewSources,
    menu: Boolean,
    showMenu: (Boolean) -> Unit,
    onSource: (PreviewAction) -> Unit,
    landscape: Boolean,
    rotate: () -> Unit,
    layout: DesktopLayout,
) {
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(10.dp)
    // Keep 48 dp hit targets where possible and fit all actions in narrow floating windows.
    Box(Modifier.padding(4.dp)) {
        Box(Modifier.matchParentSize().padding(8.dp).background(Color.Black.copy(alpha = .68f), shape))
        val count = if (!live) 1 else (if (mode == DesktopMode.Full) 4 else 3) + (if (sources.count > 0) 2 else 0)
        BoxWithConstraints(Modifier.width((count * 48).dp)) {
            val buttonWidth = maxWidth / count
            Row {
                @Composable fun button(icon: ImageVector, label: String, active: Boolean = false, action: () -> Unit) {
                    val source = remember { MutableInteractionSource() }
                    Box(
                        Modifier.size(buttonWidth, 48.dp).clickable(
                            interactionSource = source, indication = null, role = Role.Button, onClick = action,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(shape)
                                .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                                .indication(source, ripple(color = Color.White)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon, label, Modifier.size(18.dp), tint = if (active) MaterialTheme.colorScheme.onPrimary else Color.White)
                        }
                    }
                }
                if (live) {
                    if (sources.count > 0) {
                        button(Icons.Rounded.Mouse, if (sources.pointer) "切换为仅查看" else "开启鼠标控制", sources.pointer) {
                            onSource(PreviewAction.TogglePointer)
                        }
                        Box {
                            button(Icons.Rounded.DesktopWindows, "共享来源") { showMenu(true) }
                            DropdownMenu(expanded = menu, onDismissRequest = { showMenu(false) }) {
                                fun pick(action: PreviewAction) {
                                    showMenu(false)
                                    onSource(action)
                                }
                                if (sources.count > 1) {
                                    for (index in 1..sources.count) {
                                        DropdownMenuItem(
                                            text = { Text("屏幕 $index") },
                                            trailingIcon = {
                                                if (sources.current == index) Icon(Icons.Rounded.Check, "当前屏幕")
                                            },
                                            onClick = {
                                                if (sources.current == index) showMenu(false)
                                                else pick(PreviewAction.Switch(index))
                                            },
                                        )
                                    }
                                    HorizontalDivider()
                                }
                                DropdownMenuItem(
                                    text = { Text(if (layout.showStats) "隐藏性能数据" else "显示性能数据") },
                                    onClick = { layout.showStats = !layout.showStats; showMenu(false) },
                                )
                                DropdownMenuItem(text = { Text("在电脑上重新选择") }, onClick = { pick(PreviewAction.Choose) })
                                if (sources.remembered) {
                                    DropdownMenuItem(
                                        text = { Text("忘记授权并结束", color = MaterialTheme.colorScheme.error) },
                                        onClick = { pick(PreviewAction.Forget) },
                                    )
                                }
                            }
                        }
                    }
                    if (mode == DesktopMode.Full) {
                        button(Icons.Rounded.ScreenRotation, if (landscape) "切换竖屏" else "切换横屏", action = rotate)
                    }
                    if (mode != DesktopMode.Split) button(Icons.Rounded.Splitscreen, "上下分屏") { select(DesktopMode.Split) }
                    if (mode != DesktopMode.Floating) button(Icons.Rounded.PictureInPictureAlt, "悬浮小窗") { select(DesktopMode.Floating) }
                    if (mode != DesktopMode.Full) button(Icons.Rounded.Fullscreen, "全屏预览") {
                        focus.clearFocus(force = true)
                        select(DesktopMode.Full)
                    }
                }
                button(Icons.Rounded.Close, "结束预览", action = dismiss)
            }
        }
    }
}

@Composable
private fun ImmersivePreview(landscape: Boolean) {
    val activity = LocalActivity.current ?: return
    val window = activity.window
    DisposableEffect(activity) {
        val previous = activity.requestedOrientation
        onDispose { activity.requestedOrientation = previous }
    }
    LaunchedEffect(activity, landscape) {
        activity.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }
    val view = LocalView.current
    DisposableEffect(window, view) {
        val controller = WindowCompat.getInsetsController(window, view)
        val previous = controller.systemBarsBehavior
        val insets = ViewCompat.getRootWindowInsets(view)
        val status = WindowInsetsCompat.Type.statusBars()
        val navigation = WindowInsetsCompat.Type.navigationBars()
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(status or navigation or WindowInsetsCompat.Type.ime())
        onDispose {
            controller.systemBarsBehavior = previous
            if (insets?.isVisible(status) != false) controller.show(status)
            if (insets?.isVisible(navigation) != false) controller.show(navigation)
        }
    }
}
