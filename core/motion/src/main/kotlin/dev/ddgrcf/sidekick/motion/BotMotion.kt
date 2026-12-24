package dev.ddgrcf.sidekick.motion

import kotlinx.serialization.json.*
import kotlin.math.roundToInt

/** 帧位移单位为头像边长的百分比，像素图层使用 32 × 32 逻辑画布。 */
data class MotionFrame(
    val pose: Int, val x: Float, val y: Float, val angle: Float,
    val left: Int, val right: Int, val badge: String?, val finished: Boolean,
) {
    fun layers(): List<Layer> = buildList {
        add(Layer("body", 10, 23))
        add(Layer("shell", 6, 5))
        val eyes = when {
            pose == 2 -> "focus"
            pose == 0 -> "eyes"
            badge == null -> "blink"
            else -> "smile"
        }
        add(Layer(eyes, if (pose == 2) 13 else 12, 16))
        if (pose == 2) add(Layer("laptop", 9, 23))
        add(Layer("paw", 5, 23 - left))
        add(Layer("paw", 22, 23 - right))
    }
}
data class Layer(val sprite: String, val x: Int, val y: Int)
data class Sprite(val width: Int, val height: Int, val argb: IntArray)

/** 纯 Kotlin 采样器。时间由界面提供，不持有线程、时钟、网络或界面引用。 */
object BotMotion {
    private val data = checkNotNull(BotMotion::class.java.getResourceAsStream("/docklet/bot_motion.json"))
        .bufferedReader().use { Json.parseToJsonElement(it.readText()).jsonObject }
    private val palette = data.getValue("palette").jsonObject.mapValues {
        it.value.jsonPrimitive.content.toInt(16) or 0xff000000.toInt()
    }
    val sprites = data.getValue("sprites").jsonObject.mapValues { (_, value) ->
        val rows = value.jsonArray.map { it.jsonPrimitive.content }
        val w = rows.first().length
        require(rows.all { it.length == w })
        Sprite(w, rows.size, rows.joinToString("").map { if (it == '.') 0 else palette.getValue(it.toString()) }.toIntArray())
    }
    private data class Clip(val loop: Boolean, val badge: String?, val frames: List<List<Int>>)
    private val clips = data.getValue("clips").jsonObject.mapValues { (_, obj) ->
        val fields = obj.jsonObject
        Clip(fields["loop"]?.jsonPrimitive?.boolean == true, fields["badge"]?.jsonPrimitive?.content,
            fields.getValue("frames").jsonArray.map { frame -> frame.jsonArray.map { it.jsonPrimitive.int } })
    }
    private val aliases = data.getValue("aliases").jsonObject.mapValues { it.value.jsonPrimitive.content }
    val actions get() = clips.keys - "still"

    fun action(phase: String): String =
        (aliases[phase] ?: phase).takeIf { it in clips } ?: "still"

    fun sample(phase: String, elapsedMs: Long, reduced: Boolean = false): MotionFrame {
        val clip = clips.getValue(action(phase))
        val end = clip.frames.last()[0]
        val loop = clip.loop && end > 0
        val ms = elapsedMs.coerceAtLeast(0)
        val t = when {
            reduced -> if (loop) 0 else end
            loop -> (ms % end).toInt()
            else -> ms.coerceAtMost(end.toLong()).toInt()
        }
        val i = clip.frames.indexOfLast { it[0] <= t }
        val a = clip.frames[i]
        val b = clip.frames.getOrNull(i + 1) ?: a
        val u = (t - a[0]).toFloat() / (b[0] - a[0]).coerceAtLeast(1)
        val mix = u * u * (3 - 2 * u)
        fun at(n: Int) = a[n] + (b[n] - a[n]) * mix
        return MotionFrame(a[1], at(2), at(3), at(4), at(5).roundToInt(), at(6).roundToInt(),
            clip.badge.takeUnless { phase == "wave" && t == end }, reduced || (!loop && t == end))
    }
}
