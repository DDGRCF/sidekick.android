package dev.ddgrcf.sidekick.motion

import kotlin.math.*

/** 室内场景按地面深度排序。投影、碰撞、点按都使用同一个坐标系。 */
class RoomRenderer(private val models: List<PixelCharacter>) {
    private val frame = StagePixels()
    private val anchors = models.map { AvatarAnchors() }
    private val order = IntArray(models.size + 1) { it }
    private val clock = LongArray(models.size) { Long.MIN_VALUE }
    private val cache = models.map { IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION) }
    private val w = Playroom.WIDTH
    private val h = Playroom.HEIGHT

    private fun paintActor(room: Playroom, index: Int, now: Long, active: Boolean, reduced: Boolean) {
        val actor = room.actors[index]
        val model = models[index]
        val n = PixelStack.RESOLUTION
        val size = actor.size.roundToInt()
        val left = (actor.x - size / 2f).roundToInt()
        val pixels = cache[index]
        // 位移随每帧更新，体素姿态单独限频。缓存每个角色最后一帧，避免静止时反复光栅化。
        val interval = if (actor.pace > 0.2f || actor.pop > 0 || actor.tap > 0 || room.catcher >= 0) 36 else 78
        if (reduced || clock[index] < 0 || now - clock[index] >= interval) {
            val pose = room.pose(index, model, now, active, reduced)
            PixelStack.render(model, pose, pixels, null, anchors[index])
            clock[index] = now
        }
        val top = (actor.y - actor.jump - size * 0.845f).roundToInt()
        frame.ellipse(actor.x.toInt(),actor.y.toInt(),(size * 0.28f - actor.jump * 0.24f).toInt(),5,0x31436E,0.24f)
        for (y in max(0,-top) until min(size,h-top)) {
            val src = ((2*y+1)*n/(2*size))*n
            val dst = (y+top)*w+left
            for (x in max(0,-left) until min(size,w-left)) {
                val argb = pixels[src+(2*x+1)*n/(2*size)]
                if (argb ushr 24 >= 110) frame.pixels[dst+x] = argb or -0x1000000
            }
        }
        if (active) {
            val x = actor.x.toInt()
            frame.ellipse(x,top+2,12,6,0x2A3258)
            for (i in -1..1) frame.ellipse(x+6*i,top+2,1,1,
                if (reduced || (now / 270L) % 3 == i+1L) 0xFFDD8A else 0x95A4C8)
        }
    }

    private fun ball(room: Playroom) {
        val x = room.ballX.roundToInt()
        val y = room.ballY.roundToInt()
        frame.ellipse(x,y,9,3,0x31436E,0.24f)
        val up = y - 9 - room.height.roundToInt()
        frame.glow(x,up,22,0xFFE088,0.6f)
        frame.ellipse(x,up,10,10,0x4E2D47)
        frame.ellipse(x,up,9,9,0xE47439)
        frame.ellipse(x-1,up-1,8,7,0xFFBE42)
        frame.star(x,up,5,0xFFF8BA)
        frame.rect(x-5,up-6,3,2,0xFFFFFE)
        if (room.flash > 0f) for (i in 0..6) {
            val t = 1f - room.flash
            val a = i * 2 * PI / 7
            val r = 11 + 29 * t
            frame.star((room.sparkX+cos(a)*r).toInt(),(room.sparkY+sin(a)*r*0.75-10*t).toInt(),
                (room.flash * 3).roundToInt(), if (i%2==0) 0xFFF2A2 else 0x82F8E7)
        }
    }

    /** 返回值在下次绘制时覆盖。调用方在交给显示线程前复制。 */
    fun render(room: Playroom, now: Long, working: Set<Int> = emptySet(), reduced: Boolean = false): IntArray {
        require(room.actors.size == models.size)
        platform.copyInto(frame.pixels)
        fun depth(i: Int) = if (i == models.size) room.ballY + 12f else room.actors[i].y
        for (i in 1..order.lastIndex) {
            val item = order[i]
            var j = i
            while (j > 0 && depth(order[j-1]) > depth(item)) {
                order[j] = order[j-1]
                j--
            }
            order[j] = item
        }
        for (i in order) {
            if (i == models.size) ball(room)
            else paintActor(room, i, now, i in working, reduced)
        }
        return frame.pixels
    }

    /** 使用头部、耳朵与眼睛的实际投影判断触摸侧。 */
    fun touch(room: Playroom, x: Float, y: Float): Int? {
        val i = room.hit(x,y) ?: return null
        val a = room.actors[i]
        val localX = (x - a.x) / a.size + 0.5f
        val localY = (y - a.y + a.jump) / a.size + 0.845f
        val points = anchors[i]
        fun near(part: String) = points.x(part) != 0f &&
            hypot(points.x(part) - localX, points.y(part) - localY) < 0.14f
        val side = when {
            near("earL") -> -1
            near("earR") -> 1
            localY < 0.33f -> if (localX < 0.5f) -1 else 1
            else -> 0
        }
        when {
            side != 0 -> room.poke(i, side)
            near("pawL") -> room.wave(i, -1)
            near("pawR") -> room.wave(i, 1)
            else -> room.poke(i)
        }
        return i
    }

    companion object {
        val platform: IntArray by lazy { StagePixels().platform() }
    }
}
