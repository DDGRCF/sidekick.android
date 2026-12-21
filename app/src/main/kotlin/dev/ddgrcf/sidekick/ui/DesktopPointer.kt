package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt

// Relative motion keeps the finger away from the target and works across monitors.
internal class Trackpad(
    private val density: Float,
    private val slop: Float,
    private val holdMs: Long,
    private val send: (String) -> Unit,
) {
    private var movement = Offset.Zero
    private var wheel = 0f
    private var scrolling = false
    private var moving = false
    private var dragging = false

    fun pan(delta: Offset, fingers: Int, elapsed: Long) {
        if (fingers > 1) scrolling = true
        if (scrolling) {
            if (fingers == 2 && !dragging) {
                wheel -= delta.y / (density * 24)
                val steps = wheel.toInt()
                if (steps != 0) {
                    send("s ${steps.coerceIn(-8, 8)}")
                    wheel -= steps
                }
            }
            return
        }
        movement += delta
        if (!moving) {
            if (movement.getDistance() < slop) return
            moving = true
            if (elapsed >= holdMs) {
                dragging = true
                send("d")
            }
        }
        val unit = density / 2.5f
        val dx = (movement.x / unit).roundToInt()
        val dy = (movement.y / unit).roundToInt()
        if (dx != 0 || dy != 0) {
            send("m ${dx.coerceIn(-512, 512)} ${dy.coerceIn(-512, 512)}")
            movement -= Offset(dx * unit, dy * unit)
        }
    }

    fun finish(elapsed: Long?) {
        if (dragging) send("u")
        else if (elapsed != null && !moving && !scrolling) send(if (elapsed >= holdMs) "r" else "l")
    }
}

internal fun Modifier.trackpad(receiver: DesktopReceiver?, mode: DesktopMode, screen: Int) =
    pointerInput(receiver, mode, screen) {
        if (receiver == null) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val pad = Trackpad(density, viewConfiguration.touchSlop, viewConfiguration.longPressTimeoutMillis, receiver::sendPointer)
            var completed: Long? = null
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) break
                    val count = event.changes.count { it.pressed }
                    val elapsed = event.changes.first().uptimeMillis - down.uptimeMillis
                    if (count == 0) {
                        completed = elapsed
                        break
                    }
                    pad.pan(event.calculatePan(), count, elapsed)
                    event.changes.forEach { it.consume() }
                }
            } finally {
                pad.finish(completed)
            }
        }
    }

// One relative motion per display frame. A button transition flushes prior motion in order.
internal class MouseBatch(private val write: (String) -> Unit) {
    private var x = 0
    private var y = 0
    fun add(command: String): Boolean {
        if (command.startsWith("m ")) {
            val split = command.indexOf(' ', 2)
            val dx = command.substring(2, split).toInt()
            val dy = command.substring(split + 1).toInt()
            if (x + dx !in -512..512 || y + dy !in -512..512) flush()
            x += dx
            y += dy
            return true
        }
        flush()
        write(command)
        return false
    }
    fun flush() {
        if (x != 0 || y != 0) write("m $x $y")
        x = 0
        y = 0
    }
}
