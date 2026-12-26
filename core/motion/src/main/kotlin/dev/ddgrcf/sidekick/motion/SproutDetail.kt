package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.stack.Slices

/** 近景才加载双密度模型。屏框、侧面散热孔和背板使用实际深度。 */
internal object SproutDetail {
    val shell = Slices(28, 20, 20).apply {
        for (h in 0..19) for (z in 0..19) for (x in 0..27) {
            val ex = minOf(x, 27 - x)
            val ey = minOf(h, 19 - h)
            val ez = minOf(z, 19 - z)
            if (ex + ez < 5 || ex + ey < 4 || ey + ez < 4 || ex + ey + ez < 8) continue
            val window = ex >= 4 && ey >= 4 && ex + ey >= 10
            val rim = ex >= 3 && ey >= 3 && ex + ey >= 8
            if (z == 19 && window) continue
            val vent = h in 10..13 && z in 6..12 && z % 2 == 0
            if (ex == 0 && vent) continue
            val panel = ex >= 6 && ey >= 5 && ex + ey >= 13
            if (z == 0 && panel && !((x == 6 || x == 21) && h == 10)) continue
            val material = when {
                z == 18 && window -> 6
                z == 19 && rim -> if (ey == 3 && h < 10) 2 else 4
                z == 19 && ex == 2 && h in 7..10 -> 9
                ex == 1 && vent -> 10
                z == 1 && panel -> when {
                    x in 10..17 && h in 7..12 && (x + h) % 3 == 0 -> 10
                    x == 19 && h in 7..9 -> 7
                    else -> 4
                }
                z == 0 && ex == 5 && ey == 5 -> 3
                z == 0 && ex >= 5 && ey >= 4 -> 2
                h <= 1 || h == 3 && z < 15 -> 4
                h == 19 && x in 11..16 && z in 7..12 -> 8
                h == 19 || h >= 15 && ex + ey == 4 -> 2
                z == 3 && ey >= 2 -> 4
                else -> 1
            }
            set(x, h, z, material)
        }
    }.compile()

    val glove = Slices(6, 8, 6).apply {
        for (h in 0..7) for (z in 0..5) for (x in 0..5) {
            val edge = minOf(x, 5 - x) + minOf(z, 5 - z)
            if (edge < 1 || (h == 0 || h == 7) && edge < 3) continue
            val material = when {
                h == 1 -> 4
                h == 0 || h > 5 -> 3
                z == 5 && h == 4 && x in 2..3 -> 5
                else -> 9
            }
            set(x, h, z, material)
        }
    }.compile()

    val boot = Slices(8, 6, 10).apply {
        for (h in 0..5) for (z in 0..9) for (x in 0..7) {
            val edge = minOf(x, 7 - x)
            if (edge + minOf(z, 9 - z) < 2) continue
            if (h > 3 && (z > 6 || edge < 1)) continue
            set(x, h, z, when {
                h == 0 -> if (z % 3 == 0) 10 else 4
                h == 1 || h > 3 -> 4
                z >= 8 && h == 3 -> 3
                else -> 9
            })
        }
    }.compile()

    val leaves = Array(2) { index ->
        Slices(12, 8, 5).apply {
            for (x in 0..11) {
                val height = (x * 7 / 11)
                val radius = minOf(x, 11 - x, 2)
                for (dy in -radius..radius) for (dz in -radius..radius) {
                    if (kotlin.math.abs(dy) + kotlin.math.abs(dz) > radius + 1) continue
                    val h = height + dy
                    if (h !in 0..7) continue
                    val material = when {
                        dy == 0 && dz == radius -> 8
                        dy == radius -> 2
                        dy == -radius -> 8
                        else -> 7
                    }
                    set(if (index == 0) 11 - x else x, h, 2 + dz, material)
                }
            }
        }.compile()
    }
}
