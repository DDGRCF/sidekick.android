package dev.ddgrcf.sidekick.motion

/** 根据角色大小、姿态和腾空幅度设置取景，再投影到当前画布。 */
internal object HiResSculpt {
    const val N = SculptCanvas.N

    private class Framing(val scale: Float, val ox: Float, val oy: Float)

    private val framingMap: Map<String, Framing> = mapOf(
        // 第一批：人形/玩偶风（9）— 统一饱满比例并贴合底部阴影
        "dino" to Framing(1.38f, 134f, 134f),
        "dragon" to Framing(1.14f, 128f, 136f),
        "tiger" to Framing(1.46f, 122f, 130f),
        "lion" to Framing(1.36f, 128f, 132f),
        "robot" to Framing(1.30f, 128f, 134f),
        "cat" to Framing(1.38f, 125f, 132f),
        "dog" to Framing(1.50f, 128f, 128f),
        "bunny" to Framing(1.02f, 128f, 144f),
        "fox" to Framing(1.34f, 118f, 132f),
        // 第二批：纯动物 / 神兽（9）— 舒展饱满且翅尾零裁切
        "azure_dragon" to Framing(1.09f, 126f, 136f),
        "ember_dragon" to Framing(1.09f, 126f, 134f),
        "frost_dragon" to Framing(1.14f, 122f, 125f),
        "storm_dragon" to Framing(1.11f, 126f, 130f),
        "koi_fish" to Framing(1.08f, 126f, 124f),
        "phoenix" to Framing(0.94f, 128f, 124f),
        "spirit_deer" to Framing(1.12f, 122f, 138f),
        "nine_tail_fox" to Framing(1.16f, 128f, 124f),
        "star_jellyfish" to Framing(1.22f, 128f, 126f),
        // 第三批：重装厚重方块风（9）— 扎实醒目稳踩底部阴影
        "cube_bot" to Framing(1.28f, 128f, 132f),
        "cube_tv" to Framing(1.26f, 128f, 132f),
        "cube_knight" to Framing(1.18f, 108f, 130f),
        "cube_astro" to Framing(1.24f, 128f, 126f),
        "cube_arcade" to Framing(1.46f, 128f, 126f),
        "cube_cat" to Framing(1.34f, 125f, 130f),
        "cube_dino" to Framing(1.42f, 138f, 126f),
        "cube_owl" to Framing(1.42f, 128f, 128f),
        "cube_core" to Framing(1.18f, 128f, 122f),
        // 第四批：方块大头（9）— 巨型饱满头颅、超高辨识度
        "head_bot" to Framing(1.36f, 128f, 136f),
        "head_kitty" to Framing(1.38f, 128f, 136f),
        "head_tv" to Framing(1.34f, 128f, 138f),
        "head_shiba" to Framing(1.36f, 128f, 136f),
        "head_frog" to Framing(1.34f, 128f, 132f),
        "head_panda" to Framing(1.36f, 128f, 134f),
        "head_dev" to Framing(1.34f, 128f, 130f),
        "head_slime" to Framing(1.36f, 128f, 132f),
        "head_king" to Framing(1.30f, 128f, 138f),
    )

    private val pureCreatureIds = setOf(
        "azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon",
        "koi_fish", "phoenix", "spirit_deer", "nine_tail_fox", "star_jellyfish",
    )

    private val blockIds = setOf(
        "cube_bot", "cube_tv", "cube_knight", "cube_astro", "cube_arcade",
        "cube_cat", "cube_dino", "cube_owl", "cube_core",
    )

    private val cubeHeadIds = setOf(
        "head_bot", "head_kitty", "head_tv", "head_shiba", "head_frog",
        "head_panda", "head_dev", "head_slime", "head_king",
    )

    fun isPureCreature(id: String): Boolean = id in pureCreatureIds
    fun isBlockChar(id: String): Boolean = id in blockIds
    fun isCubeHead(id: String): Boolean = id in cubeHeadIds

    fun render(
        character: PixelCharacter, pose: StackPose, out: IntArray, maskScratch: BooleanArray?,
        c: SculptCanvas.Canvas = SculptCanvas.acquireBuffer().canvas,
    ) {
        val id = character.id
        val f = framingMap[id] ?: Framing(1.25f, SculptCanvas.HALF, SculptCanvas.HALF + 8f)
        // 整圈旋转保留角度。普通摆动和传感器倾斜按体型衰减。
        val tumble = pose.mood == "cartwheel"
        fun bank(factor: Float) = if (tumble) pose.roll else pose.roll * factor
        val spin = pose.mood == "spin" || pose.mood == "flip" || pose.mood == "foxfire"
        // 腾空时限制纵向拉伸，给耳朵、天线和翻转的四肢留出空间。
        val stretch = (pose.squash - 1f).coerceAtLeast(0f)
        val lift = (-pose.bobY / 7f).coerceIn(0f, 1f)
        val scale = f.scale * (1f - stretch * 0.52f - lift * (if (tumble) 0.17f else 0.08f))
        val bob = pose.bobY * if (pose.bobY < 0f) 0.70f else 1f
        when {
            id == "sprout" -> {
                c.reset(pose.yaw + 0.16f, 0.19f, bank(0.55f), pose.squash,
                    pose.shakeX, pose.bobY, oy = 142f, scale = 1.65f)
                Sprout.draw(c, character, pose)
            }
            isPureCreature(id) -> {
                c.reset(
                    yaw = if (spin) pose.yaw else pose.yaw * 0.45f,
                    pitch = (pose.pitch - 0.28f) * 0.42f,
                    roll = bank(0.35f),
                    squash = character.proportion,
                    shakeX = pose.shakeX,
                    bobY = pose.bobY * 0.35f,
                    ox = f.ox,
                    oy = f.oy,
                    scale = scale,
                )
                when (id) {
                    "azure_dragon" -> SculptCreatures.drawAzureDragon(c, character, pose)
                    "ember_dragon" -> SculptCreatures.drawEmberDragon(c, character, pose)
                    "frost_dragon" -> SculptCreatures.drawFrostDragon(c, character, pose)
                    "storm_dragon" -> SculptCreatures.drawStormDragon(c, character, pose)
                    "koi_fish" -> SculptCreatures.drawKoi(c, character, pose)
                    "phoenix" -> SculptCreatures.drawPhoenix(c, character, pose)
                    "spirit_deer" -> SculptCreatures.drawSpiritDeer(c, character, pose)
                    "nine_tail_fox" -> SculptCreatures.drawNineTailFox(c, character, pose)
                    "star_jellyfish" -> SculptCreatures.drawStarJellyfish(c, character, pose)
                }
            }
            isCubeHead(id) -> {
                c.reset(
                    yaw = pose.yaw + 0.22f,
                    pitch = 0.22f + (pose.pitch - 0.28f) * 0.65f,
                    roll = bank(0.60f),
                    squash = pose.squash * character.proportion,
                    shakeX = pose.shakeX,
                    bobY = bob,
                    ox = f.ox,
                    oy = f.oy,
                    scale = scale,
                )
                SculptCubeHeads.draw(c, character, pose)
            }
            isBlockChar(id) -> {
                c.reset(
                    yaw = pose.yaw + 0.24f,
                    pitch = 0.24f + (pose.pitch - 0.28f) * 0.60f,
                    roll = bank(0.50f),
                    squash = pose.squash * character.proportion,
                    shakeX = pose.shakeX,
                    bobY = bob,
                    ox = f.ox,
                    oy = f.oy,
                    scale = scale,
                )
                SculptBlocks.draw(c, character, pose)
            }
            else -> {
                c.reset(
                    yaw = pose.yaw,
                    pitch = (pose.pitch - 0.28f) * 0.42f,
                    roll = bank(0.65f),
                    squash = pose.squash * character.proportion,
                    shakeX = pose.shakeX,
                    bobY = bob,
                    ox = f.ox,
                    oy = f.oy,
                    scale = scale,
                )
                SculptFigurines.draw(c, character, pose)
            }
        }
        c.finish(out, pose.outline)
        if (maskScratch != null) c.buf.mask.copyInto(maskScratch)
    }
}
