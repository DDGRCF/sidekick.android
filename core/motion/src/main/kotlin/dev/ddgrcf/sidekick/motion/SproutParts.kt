package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.stack.Slices

/** 每行沿 X，每组从后往前，层号从脚底向上。各实例共用编译结果。 */
internal object SproutParts {
    val shell = Slices(14, 10, 10).apply {
        for (h in 0..9) {
            val inset = when (h) { 0, 9 -> 2; 1, 8 -> 1; else -> 0 }
            for (z in 0..9) for (x in 0..13) {
                val edge = minOf(x, 13 - x)
                val side = minOf(z, 9 - z)
                if (edge < inset || side < inset || edge + side < 3) continue
                val color = when {
                    z >= 8 && edge >= 2 && h in 2..7 -> 6
                    h == 9 -> 2
                    h <= 1 -> 4
                    z == 0 && h == 4 && x in 5..8 -> 9
                    else -> 1
                }
                set(x, h, z, color)
            }
        }
    }.compile()

    val foot = Slices(4, 3, 5).apply {
        layer(0, ".44.", "4444", "4444", "4444", ".44.")
        layer(1, ".99.", "9999", "9999", "9999", ".99.")
        layer(2, "....", ".44.", ".44.", ".44.", "....")
    }.compile()

    val hand = Slices(3, 4, 3).apply {
        layer(0, ".9.", "999", ".9.")
        layer(1, "999", "999", "999")
        layer(2, "999", "999", "939")
        layer(3, ".3.", "333", ".3.")
    }.compile()

    val stem = Slices(1, 1, 1).apply { layer(0, "8") }.compile()

    private fun leaf(left: Boolean) = Slices(6, 4, 3).apply {
        for (h in 0..3) for (x in h..minOf(5, h + 2)) {
            val i = if (left) 5 - x else x
            set(i, h, 1, if (x == h) 8 else 7)
            if (h in 1..2) set(i, h, 2, 7)
        }
    }.compile()

    val leaves = arrayOf(leaf(true), leaf(false))
    val flower = Slices(5, 5, 2).apply {
        layer(0, ".555.", ".....")
        layer(1, "55555", "..9..")
        layer(2, "55555", ".939.")
        layer(3, "55555", "..9..")
        layer(4, ".555.", ".....")
    }.compile()
}
