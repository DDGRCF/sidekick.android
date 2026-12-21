package dev.ddgrcf.sidekick.ui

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

@Stable
internal class DesktopLayout {
    var mode by mutableStateOf(DesktopMode.Split)
        private set
    private var previous by mutableStateOf(DesktopMode.Split)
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

    fun resize(value: Float) {
        fraction = value.coerceIn(.25f, .72f)
    }

    fun splitHeight(height: Int, density: Float): Int {
        val limit = (height - 120 * density).coerceAtLeast(height * .5f)
        return (height * fraction).coerceIn(minOf(132 * density, limit), limit).roundToInt()
    }

    fun window(area: IntSize, density: Float): IntRect {
        val margin = minOf((8 * density).roundToInt(), area.width / 8, area.height / 8)
        val maxWidth = area.width - margin * 2
        val maxHeight = area.height - margin * 2
        val width = (area.width * widthFraction).roundToInt()
            .coerceIn(minOf((192 * density).roundToInt(), maxWidth), maxWidth)
        val height = (width * 9f / 16).roundToInt().coerceAtMost(maxHeight)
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
    video: @Composable (toggle: () -> Unit) -> Unit,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val mode = layout.mode
    var controls by remember(mode, live) { mutableStateOf(true) }
    val full = mode == DesktopMode.Full
    val floating = mode == DesktopMode.Floating
    if (full) ImmersivePreview()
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
            video { controls = !controls }
            if (controls || !live) {
                val shape = RoundedCornerShape(24.dp)
                Row(
                    Modifier.align(Alignment.TopEnd).padding(4.dp)
                        .background(colors.secondaryContainer.copy(alpha = .96f), shape)
                        .border(1.dp, colors.onSecondaryContainer.copy(alpha = .14f), shape),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    @Composable fun action(target: DesktopMode, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
                        if (mode != target) IconButton(onClick = {
                            if (target == DesktopMode.Full) focus.clearFocus(force = true)
                            layout.select(target)
                        }) { Icon(icon, label, Modifier.size(20.dp), tint = colors.onSecondaryContainer) }
                    }
                    action(DesktopMode.Split, Icons.Rounded.Splitscreen, "上下分屏")
                    action(DesktopMode.Floating, Icons.Rounded.PictureInPictureAlt, "悬浮小窗")
                    action(DesktopMode.Full, Icons.Rounded.Fullscreen, "全屏预览")
                    VerticalDivider(Modifier.height(18.dp), color = colors.onSecondaryContainer.copy(alpha = .22f))
                    IconButton(onClick = dismiss) {
                        Icon(Icons.Rounded.Close, "结束预览", Modifier.size(20.dp), tint = colors.onSurface)
                    }
                }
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
                if (canvas.height > 0) layout.resize(layout.fraction + delta / canvas.height)
            }
            Box(
                Modifier.fillMaxWidth().height(24.dp).background(strip)
                    .draggable(drag, Orientation.Vertical, interactionSource = interactions)
                    .semantics {
                        contentDescription = "调整分屏高度"
                        progressBarRangeInfo = ProgressBarRangeInfo(layout.fraction, 0.25f..0.72f)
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
private fun ImmersivePreview() {
    val window = LocalActivity.current?.window ?: return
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
