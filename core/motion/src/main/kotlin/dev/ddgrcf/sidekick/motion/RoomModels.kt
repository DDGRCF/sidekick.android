package dev.ddgrcf.sidekick.motion

/** 展柜展示全部 36 款角色（四组各九款，不含芽芽）。旧存档编号仍可读可渲染。 */
object RoomModels {
    val dolls = (0..8).toList()
    val animals = (9..17).toList()
    val blocks = (18..26).toList()
    val cubeDolls = (27..35).toList()
    val slots = dolls + animals + blocks + cubeDolls

    fun section(slot: Int) = when (slot) {
        in 9..17 -> 1
        in 18..26, 36 -> 2
        in 27..35 -> 3
        else -> 0
    }
}
