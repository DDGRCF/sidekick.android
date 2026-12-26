package dev.ddgrcf.sidekick.motion.growth

import dev.ddgrcf.sidekick.motion.PixelCharacter
import dev.ddgrcf.sidekick.motion.SculptCanvas
import dev.ddgrcf.sidekick.motion.Sprout
import kotlin.math.sqrt

/** 在原物种的材质和体形范围内生成个体，保留面罩、瞳孔和识别色的对比。 */
internal fun PixelCharacter.grown(g: Growth): PixelCharacter {
    if (id == "sprout") return Sprout.personalize(this, g)
    if (g.steps == 0) return copy(growth = g)
    val colors = paletteArgb.copyOf()
    val study = sqrt(g.study / 1000f)
    val train = sqrt(g.train / 1000f)
    val bond = sqrt(g.bond / 1000f)
    val seed = (g.seed xor id.hashCode()) and 255
    val cool = if (seed < 128) 0xFF58CFE8.toInt() else 0xFF9392FE.toInt()
    val warm = if (seed % 2 == 0) 0xFFFF8C43.toInt() else 0xFFEFAE38.toInt()
    val petal = if (seed % 3 == 0) 0xFFEE74B6.toInt() else 0xFFFF8C8C.toInt()
    for (i in intArrayOf(1, 2, 3, 4, 5, 7, 8, 9)) {
        val weight = if (i == 5 || i == 7 || i == 8) 0.70f else 0.26f
        val ink = SculptCanvas.mix(colors[i], cool, study * weight)
        colors[i] = SculptCanvas.mix(SculptCanvas.mix(ink, warm, train * weight), petal, bond * weight)
    }
    return copy(paletteArgb = colors, bodyHiArgb = colors[2], growth = g)
}
