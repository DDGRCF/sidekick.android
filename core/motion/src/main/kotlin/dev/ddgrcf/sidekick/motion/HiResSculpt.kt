package dev.ddgrcf.sidekick.motion

/** 根据角色大小、姿态和腾空幅度设置取景，再投影到当前画布。 */
internal object HiResSculpt {
    private class Framing(val scale: Float, val ox: Float, val oy: Float)

    private val framingMap: Map<String, Framing> = mapOf(
        // 第一批：人形/玩偶风（9）— 统一饱满比例并贴合底部阴影
        "dino" to Framing(1.38f, 134f, 134f),
        "dragon" to Framing(1.14f, 128f, 138f),
        "tiger" to Framing(1.46f, 122f, 130f),
        "lion" to Framing(1.36f, 128f, 132f),
        "robot" to Framing(1.30f, 128f, 134f),
        "cat" to Framing(1.38f, 125f, 132f),
        "dog" to Framing(1.50f, 128f, 128f),
        "bunny" to Framing(1.02f, 128f, 144f),
        "fox" to Framing(1.34f, 118f, 132f),
        // 第二批：纯动物 / 神兽（9）— 舒展饱满且翅尾零裁切
        "azure_dragon" to Framing(1.09f, 124f, 134f),
        "ember_dragon" to Framing(1.09f, 126f, 134f),
        "frost_dragon" to Framing(1.14f, 122f, 125f),
        "storm_dragon" to Framing(1.11f, 126f, 130f),
        "koi_fish" to Framing(1.08f, 126f, 124f),
        "phoenix" to Framing(0.94f, 128f, 124f),
        "spirit_deer" to Framing(1.12f, 122f, 138f),
        "nine_tail_fox" to Framing(1.16f, 134f, 124f),
        "star_jellyfish" to Framing(1.22f, 128f, 126f),
        // 第三批：重装厚重方块风（9）— 扎实醒目稳踩底部阴影
        "cube_bot" to Framing(1.28f, 128f, 132f),
        "cube_tv" to Framing(1.26f, 128f, 132f),
        "cube_knight" to Framing(1.18f, 124f, 130f),
        "cube_astro" to Framing(1.24f, 128f, 126f),
        "cube_arcade" to Framing(1.46f, 128f, 126f),
        "cube_cat" to Framing(1.34f, 125f, 130f),
        "cube_dino" to Framing(1.42f, 138f, 126f),
        "cube_owl" to Framing(1.42f, 128f, 128f),
        "cube_core" to Framing(1.14f, 128f, 124f),
        // 第四批：方块大头（9）— 巨型饱满头颅、超高辨识度
        "head_bot" to Framing(1.36f, 128f, 136f),
        "head_kitty" to Framing(1.38f, 128f, 136f),
        "head_tv" to Framing(1.34f, 128f, 138f),
        "head_shiba" to Framing(1.36f, 128f, 136f),
        "head_frog" to Framing(1.34f, 128f, 136f),
        "head_panda" to Framing(1.36f, 128f, 134f),
        "head_dev" to Framing(1.36f, 128f, 130f),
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

    /** 在混合前换算目标转角，打断整圈特技时不会突然套用待机的角度倍率。 */
    fun orient(id: String, input: StackPose): StackPose {
        if (input.oriented) return input
        val pose = input.forBody(Locomotion.of(id))
        val factor = when {
            isPureCreature(id) -> 0.35f
            isCubeHead(id) -> 0.60f
            isBlockChar(id) -> 0.50f
            id == "sprout" -> 0.55f
            else -> 0.65f
        }
        val response = if (id == "spirit_deer") 0.15f else 0.30f
        val roll = if (pose.mood == "cartwheel") pose.roll else
            pose.roll * factor + pose.balanceX * (response - 0.32f * factor)
        val spin = pose.mood == "spin" || pose.mood == "flip" || pose.mood == "foxfire"
        val yaw = if (spin || !isPureCreature(id)) pose.yaw else pose.yaw * 0.45f + pose.balanceX * 0.20f
        return pose.copy(yaw = yaw, roll = roll, oriented = true)
    }

    fun render(
        character: PixelCharacter, input: StackPose, out: IntArray, maskScratch: BooleanArray?,
        c: SculptCanvas.Canvas = SculptCanvas.acquireBuffer().canvas,
    ) {
        val id = character.id
        val f = framingMap[id] ?: Framing(1.25f, SculptCanvas.HALF, SculptCanvas.HALF + 8f)
        val pose = orient(id, input)
        val tumble = pose.mood == "cartwheel"
        fun pitch(factor: Float) = (pose.pitch - 0.28f) * factor + pose.balanceY * (0.20f - 0.14f * factor)
        // 腾空时限制纵向拉伸，给耳朵、天线和翻转的四肢留出空间。
        val stretch = (pose.squash - 1f).coerceAtLeast(0f)
        val lift = (-pose.bobY / 7f).coerceIn(0f, 1f)
        val margin = maxOf(kotlin.math.abs(pose.balanceX), kotlin.math.abs(pose.balanceY)) * 0.045f
        // 远近在投影前生效，关节命中、粒子锚点和轮廓一起移动。前扑留出翼尖空间。
        val distance = 1f + pose.depth * if (pose.depth < 0f) 0.28f else 0.065f
        // 长角、长羽和长尾预留空间，尺寸与形态同时连续插值。
        val allowance = when (id) {
            "dino", "fox", "cube_bot", "cube_tv" -> 0.055f + character.form.study * 0.135f
            "phoenix", "nine_tail_fox", "koi_fish" -> 0.12f
            "star_jellyfish", "dragon", "bunny", "spirit_deer" -> 0.09f
            else -> 0.055f
        }
        val scale = f.scale * (1f - character.form.maturity * allowance) * distance * (1f - margin - stretch * 0.52f - lift * (if (tumble) 0.17f else 0.08f))
        val bob = pose.bobY * if (pose.bobY < 0f) 0.70f else 1f
        when {
            id == "sprout" -> {
                c.reset(pose.yaw + 0.16f, 0.19f + pose.balanceY * 0.18f, pose.roll, pose.squash,
                    pose.shakeX, pose.bobY, oy = 142f, scale = 1.65f * distance * (1f - margin))
                Sprout.draw(c, character, pose)
            }
            isPureCreature(id) -> {
                c.reset(
                    yaw = pose.yaw,
                    pitch = pitch(0.42f),
                    roll = pose.roll,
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
                    pitch = 0.22f + pitch(0.65f),
                    roll = pose.roll,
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
                    pitch = 0.24f + pitch(0.60f),
                    roll = pose.roll,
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
                    pitch = pitch(0.42f),
                    roll = pose.roll,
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
        c.contact = pose.ao && id != "sprout"
        c.finish(out, pose.outline)
        if (maskScratch != null) c.buf.mask.copyInto(maskScratch)
    }
}
