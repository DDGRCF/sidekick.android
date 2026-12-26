package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade

/** 玻璃和密封圈围绕原面板组装。高光随观察方向移动，深度始终在表情之后。 */
internal fun Canvas.glass(
    x: Float, y: Float, z: Float, w: Float, h: Float, d: Float,
    glass: Int = SCREEN_BG_ARGB, bevel: Float = 1.4f,
) {
    val gasket = shade(glass, 0.57f)
    val steel = mix(glass, 0xFFA5BBDD.toInt(), 0.55f)
    this.bevel.draw(this, x, y, z - 0.55f, w + 1.4f, h + 1.4f, d, steel, bevel = bevel)
    this.bevel.draw(this, x, y, z, w, h, d, gasket, bevel = bevel)
    if (m22 <= 0f) return
    val front = z + d + 0.06f
    val u = w - bevel
    val v = h - bevel
    val high = mix(glass, 0xFF9BB9FF.toInt(), 0.20f)
    val low = mix(glass, 0xFF4E9ECC.toInt(), 0.14f)
    fun pane(y0: Float, y1: Float, top: Int, bottom: Int) {
        quad(x - u, y + y0, front, top, x + u, y + y0, front, top,
            x + u, y + y1, front, bottom, x - u, y + y1, front, bottom, flat = true)
    }
    pane(-v, v * 0.18f, high, gasket)
    pane(v * 0.18f, v, gasket, low)
    val glint = mix(high, WHITE_ARGB, 0.32f)
    val offset = u * (0.45f + 0.32f * m20)
    val end = y - v * (0.30f + 0.36f * m21)
    val f = front + 0.08f
    tri(x - u, y - v, f, glint, x - u + offset, y - v, f, high,
        x - u, end, f, high, flat = true)
    quad(x - u, y - v, f, glint, x + u, y - v, f, high,
        x + u, y - v + 0.8f, f, high, x - u, y - v + 0.8f, f, glint, flat = true)
}

/** 带凹槽的紧固件，沿壳体局部 Z 轴放置。 */
internal fun Canvas.rivet(x: Float, y: Float, z: Float, r: Float, metal: Int) {
    val dark = mix(metal, SculptCanvas.OUTLINE_ARGB, 0.62f)
    bevel.draw(this, x, y, z, r, r, r * 0.44f, dark, bevel = r * 0.42f)
    bevel.draw(this, x, y, z + r * 0.33f, r * 0.74f, r * 0.74f, r * 0.35f,
        metal, bevel = r * 0.32f)
    faceRect(x, y, z + r * 0.69f, r * 0.5f, r * 0.14f, dark)
}

/** 镶嵌的菱形宝石，四瓣切面共享中心的高点。 */
internal fun Canvas.jewel(x: Float, y: Float, z: Float, w: Float, h: Float, color: Int) {
    val glint = mix(color, WHITE_ARGB, 0.75f)
    val deep = shade(color, 0.60f)
    val peak = z + w * 0.52f
    for (side in -1..1 step 2) {
        val edge = if (side < 0) glint else color
        tri(x, y - h, z, glint, x + w * side, y, z, edge, x, y, peak, color)
        tri(x, y, peak, color, x + w * side, y, z, edge, x, y + h, z, deep)
    }
}
