package dev.ddgrcf.sidekick.motion

import kotlin.math.*

/** 角色配色与物种定义，自包含于 Android 像素头像模块。每种物种有完全独立的 3D 体素剪影。 */
data class PixelCharacter(
    val id: String,
    val tool: String,
    val accessory: String,
    val bgArgb: Int,
    val paletteArgb: IntArray, // index 1..10 对应材质 ID
    val eyeArgb: Int,
    val pawArgb: Int,
    val bodyHiArgb: Int,
    val screenFace: Boolean = false,
) {
    override fun equals(other: Any?): Boolean =
        other is PixelCharacter && id == other.id && accessory == other.accessory &&
            bgArgb == other.bgArgb && paletteArgb.contentEquals(other.paletteArgb)

    override fun hashCode(): Int = id.hashCode() * 31 + bgArgb
}

/** 实时交互输入快照：支持盯光标、按键活力、惊讶、发送、流式速率、配饰滞后与点击特效。 */
data class StackInteraction(
    val lookX: Float = 0f,
    val lookY: Float = 0f,
    val typingEnergy: Float = 0f,
    val surprised: Boolean = false,
    val triggerIdea: Boolean = false,
    val tapProgress: Float = 0f,
    val burstKind: String = "heart",
    val dizzy: Boolean = false,
    val sendProgress: Float = 0f,
    val streamRate: Float = 0f,
    val earLag: Float = 0f,
    val enterProgress: Float = 1f,
    val sleepy: Boolean = false,
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val clingPaws: Int = 0, // 0 无 1 抓顶 2 抓左 3 抓右 4 打滑张开
    val physicsSquash: Float = 1f,
    val physicsScared: Boolean = false,
    val physicsYawBoost: Float = 0f,
    val physicsEarLag: Float = 0f,
)

/** 单帧实时驱动参数，时间由调用方提供。 */
data class StackPose(
    val yaw: Float = 0f,
    val pitch: Float = 0.28f,
    val roll: Float = 0f,
    val bobY: Float = 0f,
    val shakeX: Float = 0f,
    val squash: Float = 1f,
    val blink: Boolean = false,
    val mood: String = "idle",
    val pawL: Float = 0f,
    val pawR: Float = 0f,
    val laptop: Boolean = false,
    val badge: String? = null,
    val gazeX: Float = 0f,
    val gazeZ: Float = 0f,
    val blushBoost: Boolean = false,
    val surprisedMouth: Boolean = false,
    val angryEyes: Boolean = false,
    val cryEyes: Boolean = false,
    val loveEyes: Boolean = false,
    val pawIn: Float = 0f,
    val dizzy: Boolean = false,
    val burstProgress: Float = 0f,
    val burstKind: String = "heart",
    val fxMark: String? = null,
    val codeSpeed: Float = 1f,
    val earLag: Float = 0f,
    val elapsedSec: Float = 0f,
    /** 全局单调连续时钟（秒）：物种自身游动/扇翅/行波绝不因一次性动作起止而归零跳帧！ */
    val animSec: Float = elapsedSec,
    val ao: Boolean = true,
    val outline: Boolean = true,
)

/**
 * 纯 Kotlin 96×96 高清混合堆叠像素（t3ssel8r 风格 G-buffer）软栅格引擎。
 * 特性：深度+法线双缓冲、冷暖色相偏移 3 阶 Cel 光照、受光彩色外描边、
 * 重叠深度内描边、机器人直角棱边与顶部棱线高光。
 * 内置 9 只剪影完全独立的 30×28×36 体素角色：
 * 恐龙、神龙、老虎、狮子、机器人、小猫、小狗、机器兔、小狐。
 */
object PixelStack {
    const val RESOLUTION = 256

    private const val GX = 30
    private const val GY = 28
    private const val GZ = 36
    private const val CX = (GX - 1) / 2.0f
    private const val CY = (GY - 1) / 2.0f

    private const val EMPTY: Byte = 0
    private const val BODY: Byte = 1
    private const val BODY_HI: Byte = 2
    private const val HEAD_MAIN: Byte = 3
    private const val HEAD_BACK: Byte = 4
    private const val HEAD_TRIM: Byte = 5
    private const val VISOR: Byte = 6
    private const val ACCENT: Byte = 7
    private const val STRIPE: Byte = 8
    private const val BELLY: Byte = 9
    private const val NOSE: Byte = 10

    private const val OUTLINE_ARGB = 0xFF21234E.toInt()
    private const val WHITE_ARGB = 0xFFFEFEFA.toInt()
    private const val BLUSH_ARGB = 0xFFFF83A1.toInt()
    private const val HEART_ARGB = 0xFFFF6B9D.toInt()
    private const val YELLOW_ARGB = 0xFFFFE56B.toInt()
    private const val MINT_ARGB = 0xFF69F6DA.toInt()
    private const val SKY_ARGB = 0xFF7CEBFF.toInt()
    private const val SCREEN_BG_ARGB = 0xFF2A2E5E.toInt()
    private const val CODE_DIM_ARGB = 0xFFA9A0FF.toInt()
    private const val WARM_HI_ARGB = 0xFFFFF2CC.toInt()
    private const val COOL_SH_ARGB = 0xFF2D275C.toInt()

    private const val LIGHT_X = -0.40f
    private const val LIGHT_Y = 0.60f
    private const val LIGHT_Z = 0.69f

    private class GBuffer(size: Int) {
        val depth = FloatArray(size)
        val nx = FloatArray(size)
        val ny = FloatArray(size)
        val nz = FloatArray(size)
        val lit = ByteArray(size)
        val raw = IntArray(size)
    }

    private val gBufferLocal = ThreadLocal.withInitial { GBuffer(RESOLUTION * RESOLUTION) }

    private val fxSprites: Map<String, Array<String>> = mapOf(
        "heart" to arrayOf(
            ".kk.kk.",
            "khhkhwk",
            "khhhhhk",
            ".khhhk.",
            "..khk..",
            "...k...",
        ),
        "star" to arrayOf(
            "...k...",
            "..kyk..",
            ".kkykk.",
            "kyywykk",
            ".kkykk.",
            "..kyk..",
            "...k...",
        ),
        "note" to arrayOf(
            "...kkk.",
            "...kskk",
            "...ks.k",
            "..ksk..",
            ".kksk..",
            "ksssk..",
            ".kkk...",
        ),
        "spark" to arrayOf(
            "..g..",
            ".gwg.",
            "gwwwg",
            ".gwg.",
            "..g..",
        ),
        "mini_star" to arrayOf(
            ".y.",
            "ywy",
            ".y.",
        ),
        "anger" to arrayOf(
            ".r...r.",
            ".r.k.r.",
            "rr.r.rr",
            "...k...",
            "rr.r.rr",
            ".r.k.r.",
            ".r...r.",
        ),
        "snack" to arrayOf(
            "..kkk..",
            ".kccck.",
            "kcrcwck",
            "kccccck",
            ".kcrck.",
            "..kkk..",
        ),
        "sweat" to arrayOf(
            "..k..",
            ".ksk.",
            "kswwk",
            "ksssk",
            ".kkk.",
        ),
        "zzz" to arrayOf(
            "kkkkk..",
            "...k...",
            "..k..kk",
            ".k..k..",
            "kkkkkkk",
        ),
        "exclaim" to arrayOf(
            ".kkk.",
            ".krk.",
            ".krk.",
            ".krk.",
            ".kkk.",
            ".....",
            ".krk.",
            ".kkk.",
        ),
        "qmark" to arrayOf(
            ".kkk.",
            "ksssk",
            "..ksk",
            ".ksk.",
            ".kkk.",
            ".....",
            ".ksk.",
            ".kkk.",
        ),
        "crown" to arrayOf(
            "k..k..k",
            "kykykyk",
            "kyyryyk",
            "kyyyyyk",
            ".kkkkk.",
        ),
        "cup" to arrayOf(
            ".w..w..",
            "..w..w.",
            "kkkkkk.",
            "kwwwwkk",
            "kcccckk",
            "kwwwwk.",
            ".kkkk..",
        ),
        "book" to arrayOf(
            ".kkkkkkk.",
            "kwwwkwwwk",
            "kwswkwswk",
            "kwwwkwwwk",
            "ksssksssk",
            ".kkk.kkk.",
        ),
        "magnifier" to arrayOf(
            ".kkk...",
            "ksssk..",
            "kswsk..",
            "ksssk..",
            ".kkkk..",
            "...kck.",
            "....kk.",
        ),
        "confetti" to arrayOf(
            "y..h..g",
            ".s...y.",
            "h..y..s",
            "..g.h..",
            "s..h..y",
        ),
        "tear" to arrayOf(
            "..k..",
            ".ksk.",
            "ksswk",
            ".ksk.",
            "..k..",
        ),
        "fire" to arrayOf(
            "...k...",
            "..kyk..",
            ".kryrk.",
            "krywyk.",
            "krwywrk",
            ".rryrk.",
            "..kkk..",
        ),
        "claw" to arrayOf(
            "ky...k.",
            ".ry.y.k",
            "..ry.r.",
            "k..ry..",
            ".r..ry.",
            "..k..r.",
        ),
        "bolt" to arrayOf(
            "..kkk..",
            ".kyyk..",
            "kyywk..",
            "kyyyyk.",
            "..kywk.",
            ".kyyk..",
            ".kkk...",
        ),
        "bone" to arrayOf(
            ".kk.kk.",
            "kwwkwwk",
            ".kwwwk.",
            "kwwkwwk",
            ".kk.kk.",
        ),
        "foxfire" to arrayOf(
            "...s...",
            "..sgs..",
            ".kggsk.",
            "kggwgsk",
            "ksgwgsk",
            ".ksgsk.",
            "..kkk..",
        ),
        "plane" to arrayOf(
            "....kk.",
            "..kkwk.",
            "kkwwswk",
            ".kswwk.",
            "..kssk.",
            "...kk..",
        ),
        "dust" to arrayOf(
            ".w..",
            "wwc.",
            ".ccc",
            "..c.",
        ),
        "pixel" to arrayOf(
            "k",
        ),
    )

    private val fxColors: Map<Char, Int> = mapOf(
        'k' to OUTLINE_ARGB,
        'h' to HEART_ARGB,
        'w' to WHITE_ARGB,
        'y' to YELLOW_ARGB,
        's' to SKY_ARGB,
        'g' to MINT_ARGB,
        'r' to 0xFFFF5E6C.toInt(),
        'c' to 0xFFF2B66D.toInt(),
    )

    /** 供外部破界粒子层复用同一套像素点阵精灵，确保特效与玩偶本体画风 100% 同源。 */
    fun fxSpriteRows(kind: String): Array<String>? = fxSprites[kind]

    /** 供外部破界粒子层复用同一套受光调色板与描边色。 */
    fun fxColor(ch: Char): Int? = fxColors[ch]

    /** 玩偶本体描边色（#21234E）。 */
    const val OUTLINE_COLOR: Int = OUTLINE_ARGB

    /**
     * 返回指定物种各器官相对于 128×128 画布中心的发射锚点偏移（单位：画布像素 px）。
     * 用于让喷火、泪珠、激光、爪痕、纸飞机、叹号等特效真正从玩偶身体部位发出。
     */
    fun emitAnchorPx(speciesId: String, anchor: String, yaw: Float = 0f): Pair<Float, Float> {
        val turnX = sin(yaw) * 14f
        val headY = when (speciesId) {
            "bunny" -> -40f
            "robot" -> -38f
            "dragon" -> -35f
            "fox" -> -34f
            "cat" -> -32f
            "dino", "lion" -> -28f
            "tiger" -> -24f
            "dog" -> -19f
            else -> -30f
        }
        val mouthY = when (speciesId) {
            "dog", "tiger" -> 8f
            "lion", "dino" -> 6f
            "dragon" -> 3f
            "robot" -> 2f
            else -> 5f
        }
        val eyeY = mouthY - 12f
        return when (anchor) {
            "head" -> Pair(turnX * 0.6f, headY)
            "mouth" -> Pair(turnX, mouthY)
            "eyeL" -> Pair(-11f + turnX * 0.7f, eyeY)
            "eyeR" -> Pair(11f + turnX * 0.7f, eyeY)
            "pawL" -> Pair(-24f + turnX * 0.4f, 28f)
            "pawR" -> Pair(24f + turnX * 0.4f, 28f)
            "feet" -> Pair(0f, 44f)
            else -> Pair(turnX * 0.3f, 0f)
        }
    }

    /** 全部 44 个通用动作 + 1 个物种专属招牌入口（按角色自动映射为 9 种独立招牌动作）。 */
    val actions: List<String> = listOf(
        "signature",
        "idle", "wave", "thinking", "dispatch", "working", "summarizing",
        "approval", "question", "done", "failed", "stopped", "independent",
        "dance", "spin", "jump", "run", "squat", "cartwheel", "bounce",
        "peek", "shy", "laugh",
        "angry", "eat", "sleep_yawn", "bow", "nod", "stretch",
        "cry", "love", "surprised", "proud", "confused", "scared",
        "clap", "salute", "peek_right", "sing", "flip", "party",
        "coffee", "read", "search", "celebrate",
    )

    private val speciesSignatures = setOf(
        "roar", "fire_breath", "pounce", "king_roar", "laser_scan",
        "purr_knead", "tail_wag", "hyper_hop", "foxfire",
    )

    private val actionSet: Set<String> = actions.toSet() + speciesSignatures

    /** 动作闭环元数据：每个一次性动作都有标准闭环时长，首尾收敛到中性站姿，杜绝中途硬切。 */
    data class MotionClip(val durationMs: Long, val looping: Boolean = false)

    private val clips: Map<String, MotionClip> = mapOf(
        // 持续循环状态
        "idle" to MotionClip(2800L, looping = true),
        "still" to MotionClip(1000L, looping = true),
        "working" to MotionClip(2000L, looping = true),
        "thinking" to MotionClip(2400L, looping = true),
        "summarizing" to MotionClip(2200L, looping = true),
        "approval" to MotionClip(2000L, looping = true),
        "question" to MotionClip(2000L, looping = true),
        "stopped" to MotionClip(2800L, looping = true),
        "independent" to MotionClip(2400L, looping = true),
        "read" to MotionClip(2000L, looping = true),
        "coffee" to MotionClip(2200L, looping = true),
        // 一次性闭环动作（严格首尾回正 / 整数圈旋转）
        "spin" to MotionClip(1020L),
        "flip" to MotionClip(960L),
        "cartwheel" to MotionClip(1080L),
        "jump" to MotionClip(840L),
        "bounce" to MotionClip(1120L),
        "squat" to MotionClip(1200L),
        "run" to MotionClip(1160L),
        "search" to MotionClip(1520L),
        "wave" to MotionClip(1120L),
        "bow" to MotionClip(980L),
        "nod" to MotionClip(820L),
        "stretch" to MotionClip(1280L),
        "dance" to MotionClip(1360L),
        "party" to MotionClip(1440L),
        "celebrate" to MotionClip(1360L),
        "clap" to MotionClip(1080L),
        "salute" to MotionClip(1020L),
        "sing" to MotionClip(1320L),
        "laugh" to MotionClip(1060L),
        "shy" to MotionClip(1180L),
        "love" to MotionClip(1160L),
        "peek" to MotionClip(1220L),
        "peek_right" to MotionClip(1220L),
        "eat" to MotionClip(1280L),
        "sleep_yawn" to MotionClip(1480L),
        "angry" to MotionClip(1120L),
        "cry" to MotionClip(1380L),
        "surprised" to MotionClip(760L),
        "proud" to MotionClip(1160L),
        "confused" to MotionClip(1180L),
        "scared" to MotionClip(1060L),
        "done" to MotionClip(1180L),
        "failed" to MotionClip(1120L),
        "dispatch" to MotionClip(920L),
        // 9 个物种专属招牌闭环动作
        "roar" to MotionClip(1160L),
        "fire_breath" to MotionClip(1280L),
        "pounce" to MotionClip(1180L),
        "king_roar" to MotionClip(1180L),
        "laser_scan" to MotionClip(1260L),
        "purr_knead" to MotionClip(1320L),
        "tail_wag" to MotionClip(1120L),
        "hyper_hop" to MotionClip(1160L),
        "foxfire" to MotionClip(1260L),
    )

    fun clipDurationMs(action: String): Long = clips[resolveAction(action)]?.durationMs ?: 1200L

    fun isLoopingAction(action: String): Boolean = clips[resolveAction(action)]?.looping == true

    /** 将弧度严格归一化到 [-π, π]，确保任何角度插值都走最短圆弧。 */
    fun wrapAngle(rad: Float): Float {
        val twoPi = (PI * 2.0).toFloat()
        var a = rad % twoPi
        if (a > PI.toFloat()) a -= twoPi
        if (a < -PI.toFloat()) a += twoPi
        return a
    }

    /** 最短圆弧角度插值：彻底消除从 2π 倒转 6 整圈回 0 的问题。 */
    fun lerpAngle(from: Float, to: Float, t: Float): Float {
        val f = t.coerceIn(0f, 1f)
        val delta = wrapAngle(to - from)
        return from + delta * f
    }

    private fun smooth01(x: Float): Float {
        val c = x.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /** 三段闭环包络：0..14% 起势渐入 -> 14..82% 动作保持 -> 82..100% 缓冲回正到 0。 */
    private fun clipEnvelope(u: Float): Float = when {
        u < 0.14f -> smooth01(u / 0.14f)
        u > 0.82f -> smooth01((1f - u) / 0.18f)
        else -> 1f
    }

    /** 每个物种独一无二的专属招牌动作！ */
    fun signatureAction(speciesId: String): String = when (speciesId) {
        "dino" -> "roar"           // 恐龙咆哮跺脚
        "dragon" -> "fire_breath"  // 神龙腾云喷火
        "tiger" -> "pounce"        // 猛虎扑跃爪痕
        "lion" -> "king_roar"      // 王者低吼震波
        "robot" -> "laser_scan"    // 机器人激光扫描
        "cat" -> "purr_knead"      // 猫咪踩奶呼噜
        "dog" -> "tail_wag"        // 狗狗高速摇尾
        "bunny" -> "hyper_hop"     // 机器兔能量连跳
        "fox" -> "foxfire"         // 小狐狸狐火幻舞
        // 9 只纯神兽 / 自然动物专属动作
        "azure_dragon" -> "fire_breath"
        "ember_dragon" -> "fire_breath"
        "frost_dragon" -> "spin"
        "storm_dragon" -> "laser_scan"
        "koi_fish" -> "bounce"
        "phoenix" -> "celebrate"
        "spirit_deer" -> "hyper_hop"
        "nine_tail_fox" -> "foxfire"
        "star_jellyfish" -> "dance"
        // 9 只方块风 / 体素机甲专属动作
        "cube_bot" -> "laser_scan"
        "cube_tv" -> "dance"
        "cube_knight" -> "salute"
        "cube_astro" -> "bounce"
        "cube_arcade" -> "party"
        "cube_cat" -> "purr_knead"
        "cube_dino" -> "roar"
        "cube_owl" -> "spin"
        "cube_core" -> "spin"
        // 9 只超大号方块大头专属动作
        "head_bot" -> "laser_scan"
        "head_kitty" -> "purr_knead"
        "head_tv" -> "dance"
        "head_shiba" -> "tail_wag"
        "head_frog" -> "bounce"
        "head_panda" -> "nod"
        "head_dev" -> "laser_scan"
        "head_slime" -> "bounce"
        "head_king" -> "proud"
        else -> "dance"
    }

    /** 每个物种对应的专属破界粒子特效！ */
    fun signatureBurst(speciesId: String): String = when (speciesId) {
        "dino" -> "fire"
        "dragon" -> "fire"
        "tiger" -> "claw"
        "lion" -> "star"
        "robot" -> "bolt"
        "cat" -> "heart"
        "dog" -> "bone"
        "bunny" -> "bolt"
        "fox" -> "foxfire"
        "azure_dragon" -> "foxfire"
        "ember_dragon" -> "fire"
        "frost_dragon" -> "star"
        "storm_dragon" -> "bolt"
        "koi_fish" -> "tear"
        "phoenix" -> "fire"
        "spirit_deer" -> "star"
        "nine_tail_fox" -> "foxfire"
        "star_jellyfish" -> "spark"
        "cube_bot" -> "bolt"
        "cube_tv" -> "note"
        "cube_knight" -> "star"
        "cube_astro" -> "mini_star"
        "cube_arcade" -> "spark"
        "cube_cat" -> "heart"
        "cube_dino" -> "fire"
        "cube_owl" -> "star"
        "cube_core" -> "bolt"
        "head_bot" -> "bolt"
        "head_kitty" -> "heart"
        "head_tv" -> "note"
        "head_shiba" -> "bone"
        "head_frog" -> "spark"
        "head_panda" -> "heart"
        "head_dev" -> "bolt"
        "head_slime" -> "spark"
        "head_king" -> "star"
        else -> "star"
    }

    fun resolveAction(phase: String): String {
        val norm = BotMotion.action(phase)
        if (norm != "still") return norm
        return if (phase in actionSet) phase else "still"
    }

    private fun rgb(hex: String): Int = hex.toInt(16) or 0xFF000000.toInt()

    private fun spec(
        id: String,
        tool: String,
        bg: String,
        body: String,
        bodyHi: String,
        belly: String,
        headMain: String,
        headBack: String,
        headTrim: String,
        visor: String,
        accent: String,
        stripe: String,
        nose: String,
        eye: String,
        paw: String,
        screenFace: Boolean,
    ): PixelCharacter {
        val pal = IntArray(11)
        pal[1] = rgb(body)
        pal[2] = rgb(bodyHi)
        pal[3] = rgb(headMain)
        pal[4] = rgb(headBack)
        pal[5] = rgb(headTrim)
        pal[6] = rgb(visor)
        pal[7] = rgb(accent)
        pal[8] = rgb(stripe)
        pal[9] = rgb(belly)
        pal[10] = rgb(nose)
        return PixelCharacter(id, tool, id, rgb(bg), pal, rgb(eye), rgb(paw), pal[2], screenFace)
    }

    fun isPureCreature(id: String): Boolean = HiResSculpt.isPureCreature(id)

    /** 36 只 256×256 精雕高清形象：0..8 人形（9）、9..17 神兽（9）、18..26 方块（9）、27..35 方块大头（9）。 */
    val characters: List<PixelCharacter> = listOf(
        spec("dino", "dino", "DCF5E5", "3F9B66", "66C488", "F9E79F", "4FAF73", "348553", "8ADBA5", "348553", "FF9E44", "24663E", "244732", "1E2630", "8ADBA5", false),
        spec("dragon", "dragon", "E0F3F7", "2E7C8F", "55B2C4", "FFE599", "378FA4", "215C6B", "8CE0F0", "215C6B", "FFD15C", "E85D5D", "193842", "1A2836", "8CE0F0", false),
        spec("tiger", "tiger", "FFF0DB", "F2993F", "FFB86B", "FFF6E8", "F7A244", "D97C26", "FFF6E8", "FFF6E8", "FFD9A8", "3B2820", "D9626B", "231F20", "FFF6E8", false),
        spec("lion", "lion", "FFF4D6", "E8B454", "F7CE79", "FFF3D6", "F5C362", "C99236", "FFE8B3", "FFF3D6", "A85D2A", "7A3E1A", "4A2A20", "2B1F1B", "FFE8B3", false),
        spec("robot", "robot", "DFE8FA", "6474A8", "97A7DB", "394570", "DCE4F5", "8594C2", "FEFEFA", "1F264A", "FF83A1", "69F6DA", "1F264A", "69F6DA", "B8C5EA", true),
        spec("cat", "cat", "FCE8F0", "7A839E", "A6AECC", "FEFEFA", "8B94B0", "616985", "FEFEFA", "FEFEFA", "FF96B7", "4D546B", "FF83A1", "202438", "FEFEFA", false),
        spec("dog", "dog", "F7EDE1", "C98E59", "E3AF7B", "FFF3E2", "D49B64", "A66E3F", "FFF3E2", "FFF3E2", "7D4C2B", "7D4C2B", "2A2020", "231D1A", "FFF3E2", false),
        spec("bunny", "bunny", "D5F2EC", "655ADC", "A9A0FF", "DEDFFF", "FEFEFA", "A9A0FF", "DEDFFF", "21234E", "FF83A1", "69F6DA", "FF83A1", "69F6DA", "FEFEFA", true),
        spec("fox", "fox", "FDEADF", "E86D3A", "FF9461", "FFF5EB", "ED7642", "BA4F22", "FFF5EB", "FFF5EB", "3A2824", "FFF5EB", "2E201E", "231A1A", "3A2824", false),
        // 第二批：9 只纯动物 / 神兽（槽位 9..17）
        // 参数顺序：id, tool, bg, body(1), bodyHi(2), belly(9), headMain(3), headBack(4), headTrim(5), visor(6), accent(7), stripe(8), nose(10), eye, paw, screenFace
        spec("azure_dragon", "dragon", "DCF4F5", "2A9EAC", "6CDCE0", "F8DE8C", "2A9EAC", "2EC4B2", "F6CC5C", "8CE0F0", "FFC04C", "1E6B7A", "193842", "FFE850", "6CDCE0", false),
        spec("ember_dragon", "dragon", "FDE8DF", "D43E2E", "FF7E40", "FFD476", "D43E2E", "FF8A22", "FFE284", "FFC026", "FFC026", "9E241C", "3E1A16", "FFF460", "FF7E40", false),
        spec("frost_dragon", "dragon", "E2F3FF", "54A6E8", "BAEAFF", "F2F8FF", "54A6E8", "80E2FF", "D8FAFF", "74ECFC", "74ECFC", "3A72B2", "244668", "76FCFF", "BAEAFF", false),
        spec("storm_dragon", "dragon", "EAE4FB", "6444C4", "A47EFC", "94ECFF", "6444C4", "78E0FF", "FFEC60", "60F4FF", "60F4FF", "412C88", "241C48", "78FCFF", "A47EFC", false),
        spec("koi_fish", "koi", "FFF0E8", "F8F4EC", "FFFBF5", "FFFBF5", "F8F4EC", "F2E8D8", "FF985C", "FF985C", "EC4A34", "D83824", "2A2020", "1C182A", "F8F4EC", false),
        spec("phoenix", "phoenix", "FFF0DF", "E44630", "FF942C", "FFE256", "E44630", "C83222", "FFC23A", "FFC23A", "FF942C", "B8281C", "3A1A14", "1C182A", "FF942C", false),
        spec("spirit_deer", "deer", "E5F4F8", "E8F2F6", "FEFEFA", "FEFEFA", "E8F2F6", "90C2D4", "F4CA5A", "90C2D4", "F4CA5A", "445878", "243044", "242C44", "E8F2F6", false),
        spec("nine_tail_fox", "fox9", "FCEEE8", "FCF6F0", "FEFEFA", "FFD0B8", "FCF6F0", "EEDFD6", "EA583E", "EA583E", "EA583E", "B83828", "261C2C", "6CF4E4", "FCF6F0", false),
        spec("star_jellyfish", "jelly", "E6ECFF", "7CAEFF", "B4D4FF", "B4D4FF", "7CAEFF", "6488E8", "9084FF", "94F8F4", "FF96DE", "6C5CE0", "1E2448", "94F8F4", "7CAEFF", false),
        // 第三批：9 只干脆利落的 3D 方块风 / 体素机甲（槽位 18..26）
        // 参数顺序：id, tool, bg, body(1), bodyHi(2), belly(9), headMain(3), headBack(4), headTrim(5), visor(6), accent(7), stripe(8), nose(10), eye, paw, screenFace
        spec("cube_bot", "robot", "DFE8FA", "5C74B2", "92AAE4", "3A4672", "DCE6F8", "8498C8", "FEFEFA", "242D54", "FF7FA4", "69F6DA", "242D54", "69F6DA", "B4C4EA", true),
        spec("cube_tv", "robot", "FCEEE6", "D8705C", "F29A82", "FFF4E4", "E8DDD0", "BFB0A0", "FEFEFA", "2C324E", "FF6E5A", "56D6C8", "2C324E", "6EF4E4", "E8DDD0", true),
        spec("cube_knight", "robot", "E4EAF6", "5A6C90", "8EA2C8", "D8E2F4", "5A6C90", "3E4C6A", "F4C852", "2C3854", "F4C852", "D64A58", "2C3854", "70F2FF", "8EA2C8", true),
        spec("cube_astro", "robot", "E6ECFA", "EEF2FA", "FEFEFA", "DCE4F4", "EEF2FA", "8898C4", "FEFEFA", "3E4A74", "FF9844", "F6B846", "283254", "72F8FF", "EEF2FA", true),
        spec("cube_arcade", "robot", "ECE4FC", "6848B8", "9674E4", "3B2D64", "6848B8", "463082", "FFD85A", "242040", "FF6A94", "FFE054", "242040", "68F8E2", "9674E4", true),
        spec("cube_cat", "cat", "F2E8FC", "9A88D4", "C4B6EE", "FEFEFA", "9A88D4", "7260AE", "FFA2C2", "2A2648", "FF7FA8", "69F6DA", "2A2648", "7CF4FF", "FEFEFA", true),
        spec("cube_dino", "dino", "E0F4E4", "409E66", "6EC88E", "FCE898", "409E66", "2A7448", "8AE0A8", "244A34", "FF9A3C", "2A7448", "244A34", "7CFFE2", "8AE0A8", true),
        spec("cube_owl", "robot", "F2EFE2", "728E78", "9EBA9F", "F8F0D8", "728E78", "4F6654", "D8A84E", "363848", "D8A84E", "B47E30", "363848", "FFE45C", "D8A84E", true),
        spec("cube_core", "robot", "E2E8FA", "3A4278", "6874B8", "242854", "3A4278", "242854", "FF74B0", "1E2242", "FFD84E", "6EF8FF", "1E2242", "6EF8FF", "6874B8", true),
        // 第四批：9 只超大号方块大头纯头颅玩偶（槽位 27..35）
        // 参数顺序：id, tool, bg, body(1), bodyHi(2), belly(9), headMain(3), headBack(4), headTrim(5), visor(6), accent(7), stripe(8), nose(10), eye, paw, screenFace
        spec("head_bot", "robot", "DFE8FA", "E2E8F8", "FEFEFA", "3A4672", "E2E8F8", "889BC8", "FEFEFA", "2C3660", "FF7FA4", "69F6DA", "2C3660", "69F6DA", "E2E8F8", true),
        spec("head_kitty", "cat", "FCECF4", "F4C8DE", "FFE4F2", "FFF8FC", "F4C8DE", "DC9EBC", "FF92B8", "2A2648", "FF749C", "DC9EBC", "FF749C", "7CF6FF", "F4C8DE", true),
        spec("head_tv", "robot", "E0F4F0", "7CC4B8", "AEE2D8", "F6EFE4", "7CC4B8", "4F8E84", "FEFEFA", "2C364E", "FF7462", "4F8E84", "2C364E", "74F8EC", "7CC4B8", true),
        spec("head_shiba", "dog", "FBEEDB", "E49E52", "F7BC74", "FFF4E2", "E49E52", "B8742E", "FFF4E2", "3A2820", "FF8298", "3A2820", "2C201C", "231B18", "E49E52", false),
        spec("head_frog", "dino", "E2F4DF", "68B85C", "92DA7E", "E8F4B8", "68B85C", "44863A", "FEFEFA", "2E5828", "FF98AE", "44863A", "2E5828", "1F2622", "68B85C", false),
        spec("head_panda", "cat", "EEF2EE", "F6F6F4", "FEFEFA", "FEFEFA", "F6F6F4", "C8CCC8", "2B2B34", "2B2B34", "60B85A", "2B2B34", "2B2B34", "69F6DA", "F6F6F4", false),
        spec("head_dev", "robot", "E4EAF6", "485686", "7484BC", "2A3256", "485686", "2E385C", "FEFEFA", "222848", "1F243E", "69F6DA", "222848", "6CF8E8", "485686", true),
        spec("head_slime", "jelly", "E6F2FF", "6CC2FF", "B4E4FF", "E0F6FF", "6CC2FF", "4494E0", "FEFEFA", "285690", "FF88C8", "60F6DC", "285690", "8EF6FF", "6CC2FF", true),
        spec("head_king", "lion", "EFE8FA", "5C489E", "8C76CC", "382A66", "5C489E", "3C2C72", "FF6088", "262044", "FFC844", "E0A422", "262044", "FFE85E", "5C489E", true),
    )

    fun character(slot: Int): PixelCharacter =
        characters[slot.coerceIn(0, characters.lastIndex)]

    /** 根据工具名返回默认推荐槽位（仅作编辑器初始高亮，未保存时仍保持原图标）。 */
    fun defaultSlot(tool: String): Int = when (tool.trim().lowercase()) {
        "pi" -> 5        // cat
        "codex" -> 4     // robot
        "claude", "claude-code" -> 3 // lion
        "omp" -> 2       // tiger
        "opencode" -> 0  // dino
        "devin" -> 6     // dog
        "grok" -> 8      // fox
        "agy", "antigravity" -> 1 // dragon
        else -> 7        // bunny
    }.coerceIn(0, characters.lastIndex)

    fun phaseOffsetMs(seed: String): Long =
        ((seed.fold(0) { acc, c -> acc * 31 + c.code } and 0x7FFF) % 3700).toLong()

    private val modelCache = mutableMapOf<String, ByteArray>()

    @Synchronized
    private fun modelFor(species: String): ByteArray =
        modelCache.getOrPut(species) { buildModel(species) }

    private fun buildModel(species: String): ByteArray {
        val grid = ByteArray(GX * GY * GZ)
        fun put(x: Int, y: Int, z: Int, mat: Byte) {
            if (x in 0 until GX && y in 0 until GY && z in 0 until GZ) {
                grid[(z * GY + y) * GX + x] = mat
            }
        }
        fun ellip(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, matFn: (Int, Int, Int, Float) -> Byte) {
            val z0 = max(0, (cz - rz).toInt() - 1)
            val z1 = min(GZ - 1, (cz + rz).toInt() + 1)
            val y0 = max(0, (cy - ry).toInt() - 1)
            val y1 = min(GY - 1, (cy + ry).toInt() + 1)
            val x0 = max(0, (cx - rx).toInt() - 1)
            val x1 = min(GX - 1, (cx + rx).toInt() + 1)
            for (z in z0..z1) for (y in y0..y1) for (x in x0..x1) {
                val d = ((x - cx) / rx).pow(2) + ((y - cy) / ry).pow(2) + ((z - cz) / rz).pow(2)
                if (d <= 1f) {
                    val m = matFn(x, y, z, d)
                    if (m != EMPTY) put(x, y, z, m)
                }
            }
        }

        when (species) {
            "dino" -> {
                ellip(CX, CY, 5.0f, 6.2f, 5.2f, 4.5f) { x, y, z, _ ->
                    if (y > CY + 2.0f && abs(x - CX) <= 3.5f && z <= 8) BELLY else if (y > CY + 1f) BODY_HI else BODY
                }
                for (dy in 1..6) {
                    val r = max(1.1f, 3.0f - dy * 0.35f)
                    ellip(CX, CY - 4.0f - dy * 0.9f, 4.5f - dy * 0.25f, r, 1.5f, r) { _, _, _, _ ->
                        if (dy < 5) BODY else HEAD_BACK
                    }
                }
                ellip(CX, CY - 0.4f, 14.5f, 7.4f, 6.2f, 6.2f) { _, y, _, _ ->
                    if (y < CY - 2f) HEAD_BACK else HEAD_MAIN
                }
                ellip(CX, CY + 5.4f, 13.6f, 5.6f, 4.6f, 3.8f) { _, _, z, _ ->
                    when { z <= 11 -> BELLY; z >= 16 -> HEAD_TRIM; else -> HEAD_MAIN }
                }
                put(12, 23, 15, NOSE); put(17, 23, 15, NOSE)
                // 可爱白色小獠牙（下颌左右露齿）
                put(11, 22, 11, BELLY); put(18, 22, 11, BELLY)
                put(11, 22, 10, BELLY); put(18, 22, 10, BELLY)
                // 侧绕翘尾（正面一眼看到恐龙尾巴剪影）
                for (i in 0..6) {
                    ellip(
                        CX + 5.2f + i * 0.9f,
                        CY - 2.0f - i * 0.4f,
                        4.0f + i * 0.55f,
                        max(1.0f, 2.2f - i * 0.2f),
                        max(1.0f, 1.9f - i * 0.18f),
                        max(1.0f, 2.1f - i * 0.2f),
                    ) { _, _, _, _ -> if (i % 2 == 0) BODY else BODY_HI }
                }
                // 加高三联橙色背冠 + 左右小脊角
                for ((sy, sz, h, w0) in listOf(
                    intArrayOf(12, 20, 6, 2),
                    intArrayOf(8, 17, 5, 1),
                    intArrayOf(5, 13, 4, 1),
                    intArrayOf(4, 9, 3, 1),
                    intArrayOf(3, 5, 2, 1),
                )) {
                    for (dz in 0 until h) {
                        val w = when {
                            dz < h - 2 -> w0
                            dz < h - 1 -> 1
                            else -> 0
                        }
                        for (dx in -w..w) {
                            put(14 + dx, sy, sz + dz, ACCENT)
                            put(15 + dx, sy, sz + dz, ACCENT)
                        }
                    }
                }
                for (side in intArrayOf(-1, 1)) {
                    ellip(CX + side * 3.4f, CY - 0.8f, 22.0f, 1.5f, 1.4f, 2.5f) { _, _, _, _ -> ACCENT }
                }
            }
            "dragon" -> {
                ellip(CX, CY, 5.2f, 5.8f, 5.0f, 4.4f) { x, y, _, _ ->
                    if (y > CY + 1.8f && abs(x - CX) <= 3.0f) BELLY else BODY
                }
                for (i in 0..5) {
                    val r = max(1.0f, 2.3f - i * 0.25f)
                    ellip(CX + i * 0.4f, CY - 4.0f - i * 1.0f, 4.5f + sin(i * 0.8f), r, 1.4f, r) { _, _, _, _ -> BODY }
                }
                for (side in intArrayOf(-1, 1)) {
                    for (dw in 1..6) {
                        val wx = (CX + side * (5.2f + dw * 0.9f)).toInt()
                        val wy = (CY - 3.5f - dw * 0.25f).toInt()
                        val wzTop = 10f + dw * 0.85f
                        val zStart = max(4, (wzTop - 4.5f + dw * 0.3f).toInt())
                        for (z in zStart..wzTop.toInt()) {
                            put(wx, wy, z, if (z >= wzTop.toInt() - 1) ACCENT else STRIPE)
                            put(wx, wy + 1, z, if (z < wzTop.toInt()) BODY_HI else ACCENT)
                        }
                    }
                }
                ellip(CX, CY - 0.5f, 14.8f, 7.6f, 6.2f, 5.8f) { _, y, _, _ ->
                    if (y < CY - 2f) HEAD_BACK else HEAD_MAIN
                }
                ellip(CX, CY + 4.8f, 13.5f, 4.4f, 3.6f, 3.2f) { _, y, _, _ ->
                    if (y > CY + 6f) HEAD_TRIM else HEAD_MAIN
                }
                put(13, 21, 15, NOSE); put(16, 21, 15, NOSE)
                for (side in intArrayOf(-1, 1)) {
                    val bx = if (side == -1) 10 else 19
                    for (dz in 0..8) {
                        val z = 19 + dz
                        val hx = bx + side * (dz / 3)
                        val hy = 11 - (dz / 2)
                        put(hx, hy, z, ACCENT)
                        put(hx + (if (side == -1) -1 else 1), hy, z, ACCENT)
                        put(hx, hy + 1, z, ACCENT)
                        if (dz == 4) {
                            put(hx + side * 2, hy, z + 1, ACCENT)
                            put(hx + side * 2, hy, z + 2, HEAD_TRIM)
                        }
                    }
                }
                for ((sy, sz) in listOf(Pair(12, 20), Pair(8, 17), Pair(6, 13), Pair(5, 9))) {
                    for (dx in 14..15) {
                        put(dx, sy, sz, STRIPE); put(dx, sy, sz + 1, STRIPE); put(dx, sy, sz + 2, ACCENT)
                    }
                }
            }
            "tiger" -> {
                ellip(CX, CY, 5.0f, 6.4f, 5.2f, 4.4f) { x, y, z, _ ->
                    when {
                        y > CY + 2.2f && abs(x - CX) <= 3.6f -> BELLY
                        (z == 3 || z == 6) && abs(x - CX) >= 4f -> STRIPE
                        else -> BODY
                    }
                }
                for (i in 0..5) {
                    ellip(CX + 3.5f + i * 0.5f, CY - 4.0f - i * 0.7f, 4.5f + i * 0.6f, 1.4f, 1.4f, 1.4f) { _, _, _, _ ->
                        if (i % 2 == 1) STRIPE else BODY
                    }
                }
                ellip(CX, CY, 14.8f, 9.2f, 7.2f, 6.6f) { _, y, _, _ ->
                    if (y < CY - 2f) HEAD_BACK else HEAD_MAIN
                }
                for (side in intArrayOf(-1, 1)) {
                    ellip(CX + side * 8.2f, CY + 1.5f, 12.2f, 2.8f, 2.6f, 2.6f) { _, _, _, _ -> BELLY }
                }
                ellip(CX, CY + 5.6f, 12.4f, 3.8f, 2.6f, 2.4f) { _, _, _, _ -> BELLY }
                put(14, 21, 13, NOSE); put(15, 21, 13, NOSE); put(14, 21, 12, NOSE); put(15, 21, 12, NOSE)
                for (z in 18..20) for (x in 12..17) {
                    if (z == 19 && x != 14 && x != 15) continue
                    put(x, 19, z, STRIPE); put(x, 20, z, STRIPE)
                }
                for (side in intArrayOf(-1, 1)) for (z in intArrayOf(13, 15)) for (dxx in 0..2) {
                    put((CX + side * (5.5f + dxx)).toInt(), 19, z, STRIPE)
                }
                for (side in intArrayOf(-1, 1)) {
                    ellip(CX + side * 6.8f, CY - 0.5f, 20.5f, 2.8f, 1.8f, 2.8f) { _, y, _, d ->
                        when { y < CY - 0.5f -> STRIPE; y > CY + 0.4f && d < 0.55f -> ACCENT; else -> HEAD_MAIN }
                    }
                }
            }
            "lion" -> {
                ellip(CX, CY, 5.0f, 6.2f, 5.0f, 4.4f) { x, y, _, _ ->
                    if (y > CY + 2.0f && abs(x - CX) <= 3.2f) BELLY else BODY
                }
                for (i in 0..5) {
                    val r = if (i < 4) 1.2f else 2.2f
                    ellip(CX + 3.0f + i * 0.5f, CY - 4.0f - i * 0.7f, 4.0f + i * 0.5f, r, r, r) { _, _, _, _ ->
                        if (i >= 4) ACCENT else BODY
                    }
                }
                for (ai in 0 until 16) {
                    val ang = (ai / 16.0f) * 2f * PI.toFloat()
                    ellip(CX + cos(ang) * 8.2f, CY - 1.2f, 14.8f + sin(ang) * 6.8f, 3.6f, 3.4f, 3.6f) { _, y, _, _ ->
                        if (y < CY - 3.2f) STRIPE else ACCENT
                    }
                }
                ellip(CX, CY - 2.6f, 14.8f, 9.6f, 5.0f, 7.6f) { _, y, _, _ ->
                    if (y < CY - 5.5f) STRIPE else ACCENT
                }
                ellip(CX, CY + 2.0f, 14.5f, 6.8f, 4.6f, 5.4f) { _, _, _, _ -> HEAD_MAIN }
                ellip(CX, CY + 5.8f, 12.6f, 3.6f, 2.4f, 2.2f) { _, _, _, _ -> BELLY }
                put(14, 21, 13, NOSE); put(15, 21, 13, NOSE); put(14, 21, 12, NOSE); put(15, 21, 12, NOSE)
                for (side in intArrayOf(-1, 1)) {
                    ellip(CX + side * 6.2f, CY + 1.0f, 20.6f, 2.2f, 1.6f, 2.2f) { _, y, _, d ->
                        if (y > CY + 1.5f && d < 0.5f) BELLY else HEAD_MAIN
                    }
                }
            }
            "robot" -> {
                for (z in 1..8) for (y in 9..18) for (x in 8..21) {
                    if ((x == 8 || x == 21) && (y == 9 || y == 18)) continue
                    val mat = when {
                        y == 18 && x in 11..18 && z in 3..6 -> BELLY
                        y == 18 -> BODY_HI
                        else -> BODY
                    }
                    put(x, y, z, mat)
                }
                put(12, 18, 5, STRIPE); put(13, 18, 5, STRIPE); put(15, 18, 5, ACCENT); put(16, 18, 5, ACCENT); put(17, 18, 5, HEAD_TRIM)
                for (z in 9..21) for (y in 7..20) for (x in 5..24) {
                    val ce = x == 5 || x == 24
                    val cye = y == 7 || y == 20
                    val cze = z == 9 || z == 21
                    if ((ce && cye) || (ce && cze) || (cye && cze)) continue
                    val mat = when {
                        y >= 18 && z in 11..19 && x in 7..22 -> VISOR
                        y <= 10 -> HEAD_BACK
                        z == 21 -> HEAD_TRIM
                        else -> HEAD_MAIN
                    }
                    put(x, y, z, mat)
                }
                for (side in intArrayOf(-1, 1)) {
                    val bx = if (side == -1) 4 else 25
                    for (z in 13..17) for (y in 12..15) {
                        put(bx, y, z, if ((z == 13 || z == 17) && (y == 12 || y == 15)) HEAD_BACK else HEAD_TRIM)
                    }
                }
                for (z in 22..28) { put(10, 13, z, HEAD_BACK); put(10, 14, z, HEAD_BACK) }
                ellip(10f, 13.5f, 29.2f, 1.8f, 1.8f, 1.8f) { _, _, _, _ -> STRIPE }
                for (z in 22..25) { put(19, 13, z, HEAD_BACK); put(19, 14, z, HEAD_BACK) }
                ellip(19f, 13.5f, 26.2f, 1.5f, 1.5f, 1.5f) { _, _, _, _ -> ACCENT }
            }
            "cat" -> {
                ellip(CX, CY, 5.0f, 5.6f, 4.8f, 4.4f) { x, y, _, _ ->
                    if (y > CY + 1.8f && abs(x - CX) <= 3.0f) BELLY else BODY
                }
                for (i in 0..9) {
                    val tx = CX + 4.8f + sin(i * 0.7f) * 1.4f
                    val ty = CY - 4.2f - min(4.0f, i * 0.4f)
                    val tz = 3.5f + i * 1.1f
                    ellip(tx, ty, tz, 1.35f, 1.35f, 1.35f) { _, _, _, _ ->
                        when { i >= 8 -> HEAD_TRIM; i % 3 == 1 -> STRIPE; else -> BODY }
                    }
                }
                ellip(CX, CY, 14.5f, 8.6f, 6.8f, 6.2f) { _, y, _, _ ->
                    if (y < CY - 2f) HEAD_BACK else HEAD_MAIN
                }
                ellip(CX, CY + 5.2f, 12.2f, 3.2f, 2.2f, 2.0f) { _, _, _, _ -> BELLY }
                put(14, 20, 13, NOSE); put(15, 20, 13, NOSE)
                for (sx in intArrayOf(11, 12, 14, 15, 17, 18)) for (z in 18..20) {
                    if ((sx == 14 || sx == 15) && z == 18) continue
                    put(sx, 19, z, STRIPE)
                }
                for (side in intArrayOf(-1, 1)) {
                    val ex = if (side == -1) 8 else 21
                    for (dz in 0..8) {
                        val z = 19 + dz
                        val hw = when { dz < 2 -> 3; dz < 5 -> 2; dz < 7 -> 1; else -> 0 }
                        for (dy in -1..1) {
                            if (dz >= 6 && dy == -1) continue
                            for (dx in -hw..hw) {
                                val mat = when {
                                    dy == 1 && abs(dx) <= max(0, hw - 1) && dz in 1..5 -> ACCENT
                                    dy == -1 -> HEAD_BACK
                                    else -> HEAD_MAIN
                                }
                                put(ex + dx, 13 + dy, z, mat)
                            }
                        }
                    }
                }
            }
            "dog" -> {
                ellip(CX, CY, 5.0f, 6.2f, 5.0f, 4.4f) { x, y, _, _ ->
                    if (y > CY + 2.0f && abs(x - CX) <= 3.2f) BELLY else BODY
                }
                for (i in 0..3) {
                    ellip(CX + 3.0f + i * 0.8f, CY - 4.0f - i * 0.5f, 5.0f + i * 0.9f, 1.5f, 1.5f, 1.5f) { _, _, _, _ ->
                        if (i == 3) HEAD_TRIM else BODY
                    }
                }
                ellip(CX, CY, 14.8f, 8.2f, 6.8f, 6.3f) { _, y, _, _ ->
                    if (y < CY - 2f) HEAD_BACK else HEAD_MAIN
                }
                ellip(CX, CY + 5.8f, 12.6f, 4.2f, 3.6f, 3.0f) { _, _, _, _ -> BELLY }
                ellip(CX, CY + 8.8f, 13.4f, 1.5f, 1.2f, 1.2f) { _, _, _, _ -> NOSE }
                put(14, 22, 10, ACCENT); put(15, 22, 10, ACCENT)
                for (side in intArrayOf(-1, 1)) for (dz in 0..10) {
                    val z = 19f - dz
                    val ex = CX + side * (7.8f + if (dz in 3..6) 1.4f else 0.6f)
                    val ey = CY + if (dz < 4) 0.6f else 1.4f
                    ellip(ex, ey, z, if (dz < 8) 2.2f else 1.8f, 2.2f, 1.6f) { _, y, _, _ ->
                        if (dz >= 7 || y < CY) ACCENT else STRIPE
                    }
                }
            }
            "bunny" -> {
                ellip(CX, CY, 5.0f, 6.0f, 5.0f, 4.4f) { _, y, z, _ ->
                    if (y > CY + 1.8f && z in 4..6) BODY_HI else BODY
                }
                for (x in 14..15) { put(x, 18, 4, HEAD_TRIM); put(x, 18, 5, ACCENT) }
                ellip(CX, CY, 14.5f, 9.2f, 7.2f, 6.4f) { x, y, z, _ ->
                    when {
                        y > CY + 2.4f && z in 10..18 && abs(x - CX) <= 6.0f -> VISOR
                        y < CY - 1.8f -> HEAD_BACK
                        z >= 19 -> HEAD_TRIM
                        else -> HEAD_MAIN
                    }
                }
                for (side in intArrayOf(-1, 1)) {
                    val earX = if (side == -1) 10 else 19
                    for (z in 20..30) {
                        val by = if (z < 27) 13 else 12
                        for (dy in -1..1) for (dx in -1..1) {
                            if (z == 30 && abs(dx) + abs(dy) > 1) continue
                            val mat = when {
                                dy == 1 && dx == 0 && z in 22..27 -> ACCENT
                                dy == -1 -> HEAD_BACK
                                z < 27 -> HEAD_MAIN
                                else -> HEAD_TRIM
                            }
                            put(earX + dx, by + dy, z, mat)
                        }
                    }
                }
            }
            "fox" -> {
                ellip(CX, CY, 5.0f, 5.8f, 4.8f, 4.4f) { x, y, _, _ ->
                    if (y > CY + 1.8f && abs(x - CX) <= 3.2f) BELLY else BODY
                }
                for (i in 0..7) {
                    val r = 2.0f + sin(i * 0.45f) * 1.4f
                    ellip(CX + 3.2f + i * 0.8f, CY - 4.0f - i * 0.7f, 4.2f + i * 0.8f, r, r * 0.85f, r) { _, _, _, _ ->
                        if (i >= 5) BELLY else BODY
                    }
                }
                ellip(CX, CY, 14.5f, 8.6f, 6.8f, 6.0f) { _, y, _, _ ->
                    if (y < CY - 2f) HEAD_BACK else HEAD_MAIN
                }
                for (side in intArrayOf(-1, 1)) {
                    ellip(CX + side * 7.8f, CY + 2.2f, 11.8f, 3.0f, 2.8f, 2.4f) { _, _, _, _ -> BELLY }
                }
                ellip(CX, CY + 6.2f, 12.6f, 3.0f, 3.6f, 2.4f) { _, _, z, _ ->
                    if (z <= 12) BELLY else HEAD_MAIN
                }
                ellip(CX, CY + 9.2f, 13.0f, 1.1f, 1.0f, 1.0f) { _, _, _, _ -> NOSE }
                for (side in intArrayOf(-1, 1)) {
                    val ex = if (side == -1) 7 else 22
                    for (dz in 0..9) {
                        val z = 19 + dz
                        val hw = when { dz < 2 -> 3; dz < 6 -> 2; dz < 8 -> 1; else -> 0 }
                        val drift = side * (dz / 3)
                        for (dy in -1..1) {
                            if (dz >= 7 && dy == -1) continue
                            for (dx in -hw..hw) {
                                val mat = when {
                                    dz >= 7 -> ACCENT
                                    dy == 1 && abs(dx) <= max(0, hw - 1) && dz in 1..5 -> BELLY
                                    dy == -1 -> HEAD_BACK
                                    else -> HEAD_MAIN
                                }
                                put(ex + dx + drift, 13 + dy, z, mat)
                            }
                        }
                    }
                }
            }
        }
        return grid
    }

    fun pose(
        phase: String,
        elapsedMs: Long,
        reduced: Boolean = false,
        phaseOffsetMs: Long = 0L,
        interaction: StackInteraction = StackInteraction(),
        localElapsedMs: Long = elapsedMs,
    ): StackPose {
        val action = resolveAction(phase)
        if (reduced || action == "still") {
            return StackPose(
                yaw = 0f,
                mood = if (action == "still") "idle" else action,
                laptop = action == "working",
                badge = badgeFor(action),
            )
        }
        val tGlobal = (elapsedMs.coerceAtLeast(0L) + phaseOffsetMs) * 0.001f
        val clip = clips[action]
        val isOneShot = clip != null && !clip.looping
        val t = if (isOneShot) localElapsedMs.coerceAtLeast(0L) * 0.001f else tGlobal
        val u = if (isOneShot) (localElapsedMs.coerceAtLeast(0L).toFloat() / clip.durationMs).coerceIn(0f, 1f) else 0f
        val env = if (isOneShot) clipEnvelope(u) else 1f
        val easeU = smooth01(u)
        val energy = interaction.typingEnergy.coerceIn(0f, 1f)
        val stream = interaction.streamRate.coerceIn(0f, 1f)
        val tap = interaction.tapProgress.coerceIn(0f, 1f)
        val send = interaction.sendProgress.coerceIn(0f, 1f)

        // 待机仅在纯空闲状态下保持轻柔呼吸（动作穿插统一由 AvatarDirector 的闭环剧场编排）
        val effectiveAction = when {
            interaction.sleepy && action == "idle" && energy < 0.05f && tap == 0f && send == 0f -> "stopped"
            else -> action
        }

        val blinkWindow = if (energy > 0.35f) 4.8f else 3.7f
        val blink = effectiveAction !in setOf(
            "done", "failed", "laugh", "angry", "stretch", "eat",
            "cry", "love", "surprised", "scared", "celebrate", "party",
            "roar", "fire_breath", "pounce", "king_roar", "laser_scan", "hyper_hop",
        ) &&
            !interaction.dizzy && tap == 0f && !interaction.surprised &&
            (effectiveAction == "stopped" || (effectiveAction == "sleep_yawn" && (t % 2.8f) > 1.0f) || (tGlobal % blinkWindow) > blinkWindow - 0.16f)

        val fullSpinYaw = effectiveAction in setOf("spin", "flip", "foxfire")
        var yaw = when (effectiveAction) {
            "idle" -> sin(t * 1.1f) * (0.24f * (1f - energy * 0.7f))
            "wave" -> sin(t * 3.0f) * 0.22f
            "thinking" -> -0.24f + sin(t * 1.3f) * 0.14f
            "dispatch" -> sin(u * 2f * PI.toFloat()) * 0.34f
            "working" -> sin(t * (2.2f + stream * 1.2f)) * 0.16f
            "summarizing" -> sin(t * 1.9f) * 0.22f
            "approval" -> sin(t * 2.2f) * 0.12f
            "question" -> 0.20f + sin(t * 1.8f) * 0.10f
            "done" -> sin(u * 2f * PI.toFloat()) * 0.32f
            "failed" -> sin(u * 6f * PI.toFloat()) * 0.18f
            "stopped" -> sin(t * 0.8f) * 0.08f
            "independent" -> sin(t * 2.0f) * 0.32f
            "dance" -> sin(u * 4f * PI.toFloat()) * 0.48f
            "spin" -> easeU * (2f * PI.toFloat())
            "jump" -> sin(u * 2f * PI.toFloat()) * 0.14f
            "peek" -> 0.42f + sin(u * 2f * PI.toFloat()) * 0.10f
            "peek_right" -> -0.42f + sin(u * 2f * PI.toFloat()) * 0.10f
            "shy" -> sin(u * 4f * PI.toFloat()) * 0.28f
            "laugh" -> sin(u * 4f * PI.toFloat()) * 0.15f
            "angry" -> sin(u * 6f * PI.toFloat()) * 0.14f
            "eat" -> sin(u * 3f * PI.toFloat()) * 0.14f
            "sleep_yawn" -> sin(u * PI.toFloat()) * 0.10f
            "bow" -> sin(u * PI.toFloat()) * 0.08f
            "nod" -> 0f
            "stretch" -> sin(u * 2f * PI.toFloat()) * 0.12f
            "cry" -> sin(u * 4f * PI.toFloat()) * 0.14f
            "love" -> sin(u * 2f * PI.toFloat()) * 0.24f
            "surprised" -> sin(u * 4f * PI.toFloat()) * 0.08f
            "proud" -> -0.14f + sin(u * 2f * PI.toFloat()) * 0.14f
            "confused" -> sin(u * 2f * PI.toFloat()) * 0.36f
            "scared" -> sin(u * 10f * PI.toFloat()) * 0.10f
            "clap" -> sin(u * 2f * PI.toFloat()) * 0.14f
            "salute" -> -0.08f
            "sing" -> sin(u * 4f * PI.toFloat()) * 0.24f
            "flip" -> easeU * (2f * PI.toFloat())
            "party" -> sin(u * 4f * PI.toFloat()) * 0.52f
            "coffee" -> sin(t * 1.5f) * 0.12f
            "read" -> sin(t * 1.6f) * 0.12f
            "search" -> sin(u * 2f * PI.toFloat()) * 0.48f
            "celebrate" -> sin(u * 4f * PI.toFloat()) * 0.30f
            "roar" -> sin(u * 6f * PI.toFloat()) * 0.14f
            "fire_breath" -> -0.26f + sin(u * 3f * PI.toFloat()) * 0.16f
            "pounce" -> sin(u * 2f * PI.toFloat()) * 0.22f
            "king_roar" -> sin(u * 4f * PI.toFloat()) * 0.20f
            "laser_scan" -> sin(u * 2f * PI.toFloat()) * 0.50f
            "purr_knead" -> sin(u * 3f * PI.toFloat()) * 0.20f
            "tail_wag" -> sin(u * 8f * PI.toFloat()) * 0.34f
            "hyper_hop" -> sin(u * 2f * PI.toFloat()) * 0.20f
            "foxfire" -> easeU * (2f * PI.toFloat())
            "run" -> sin(u * 4f * PI.toFloat()) * 0.22f
            "squat" -> sin(u * 2f * PI.toFloat()) * 0.10f
            "cartwheel" -> sin(u * 2f * PI.toFloat()) * 0.18f
            "bounce" -> sin(u * 2f * PI.toFloat()) * 0.26f
            else -> 0f
        }
        if (isOneShot && !fullSpinYaw) yaw *= env
        if (interaction.enterProgress in 0f..0.99f) {
            val e = 1f - (1f - interaction.enterProgress) * (1f - interaction.enterProgress)
            yaw += (1f - e) * PI.toFloat()
        }
        yaw += interaction.lookX.coerceIn(-1f, 1f) * 0.46f
        yaw += interaction.tiltX.coerceIn(-1f, 1f) * 0.34f
        yaw += interaction.physicsYawBoost.coerceIn(-0.48f, 0.48f)

        var bobY = when (effectiveAction) {
            "done" -> -abs(sin(u * 2f * PI.toFloat())) * 3.0f
            "wave" -> sin(u * 3f * PI.toFloat()) * 1.2f
            "stopped" -> sin(t * 1.5f) * 0.7f
            "working" -> sin(t * (7.2f + stream * 5.0f)) * 0.65f
            "dance" -> -abs(sin(u * 4f * PI.toFloat())) * 2.6f
            "spin" -> -sin(u * PI.toFloat()) * 2.8f
            "jump" -> if (u < 0.16f) smooth01(u / 0.16f) * 1.8f else if (u < 0.84f) -sin(((u - 0.16f) / 0.68f) * PI.toFloat()) * 6.4f else smooth01((1f - u) / 0.16f) * 1.4f
            "celebrate" -> -abs(sin(u * 2f * PI.toFloat())) * 5.2f
            "flip" -> -sin(u * PI.toFloat()) * 6.6f
            "party" -> -abs(sin(u * 4f * PI.toFloat())) * 3.4f
            "laugh" -> -abs(sin(u * 5f * PI.toFloat())) * 1.8f
            "angry" -> sin(u * 8f * PI.toFloat()) * 0.6f
            "eat" -> sin(u * 4f * PI.toFloat()) * 0.7f
            "bow" -> sin(u * PI.toFloat()) * 2.8f
            "nod" -> abs(sin(u * 2f * PI.toFloat())) * 1.9f
            "stretch" -> -sin(u * PI.toFloat()) * 2.0f
            "cry" -> abs(sin(u * 3f * PI.toFloat())) * 1.2f
            "love" -> -abs(sin(u * 2f * PI.toFloat())) * 2.0f
            "surprised" -> -sin(u * PI.toFloat()) * 4.0f
            "proud" -> -sin(u * PI.toFloat()) * 1.4f
            "scared" -> 0.7f + sin(u * 12f * PI.toFloat()) * 0.5f
            "clap" -> -abs(sin(u * 4f * PI.toFloat())) * 1.4f
            "sing" -> sin(u * 4f * PI.toFloat()) * 1.4f
            "coffee" -> sin(t * 2.2f) * 0.6f
            "roar" -> -sin(u * PI.toFloat()) * 4.6f
            "fire_breath" -> -sin(u * PI.toFloat()) * 3.4f
            "pounce" -> {
                if (u < 0.28f) smooth01(u / 0.28f) * 2.2f
                else if (u < 0.86f) -sin(((u - 0.28f) / 0.58f) * PI.toFloat()) * 6.8f
                else smooth01((1f - u) / 0.14f) * 1.2f
            }
            "king_roar" -> -sin(u * PI.toFloat()) * 2.8f
            "laser_scan" -> sin(u * 2f * PI.toFloat()) * 0.5f
            "purr_knead" -> sin(u * 4f * PI.toFloat()) * 0.9f
            "tail_wag" -> -abs(sin(u * 4f * PI.toFloat())) * 2.4f
            "hyper_hop" -> -abs(sin(u * 2f * PI.toFloat())) * 7.2f
            "foxfire" -> -sin(u * PI.toFloat()) * 3.8f
            "run" -> -abs(sin(u * 4f * PI.toFloat())) * 4.2f
            "squat" -> {
                val ph = sin(u * 4f * PI.toFloat())
                if (ph < 0f) -ph * 3.0f else -ph * 4.6f
            }
            "cartwheel" -> -sin(u * PI.toFloat()) * 7.0f
            "bounce" -> -abs(sin(u * 2f * PI.toFloat())) * 7.4f
            else -> sin(t * 2.6f) * 0.9f
        }
        if (isOneShot && effectiveAction !in setOf("jump", "pounce")) bobY *= env
        if (energy > 0.05f) bobY += sin(tGlobal * 14f) * energy * 0.85f

        var shakeX = when (effectiveAction) {
            "failed" -> sin(u * 10f * PI.toFloat()) * 1.6f
            "angry" -> sin(u * 10f * PI.toFloat()) * 0.9f
            "scared" -> sin(u * 14f * PI.toFloat()) * 1.3f
            "cry" -> sin(u * 6f * PI.toFloat()) * 0.45f
            "dance" -> sin(u * 4f * PI.toFloat()) * 1.5f
            "party" -> sin(u * 4f * PI.toFloat()) * 1.8f
            "roar", "king_roar" -> sin(u * 12f * PI.toFloat()) * 1.8f
            "fire_breath" -> sin(u * 8f * PI.toFloat()) * 1.0f
            "tail_wag" -> sin(u * 8f * PI.toFloat()) * 1.9f
            "pounce" -> if (u in 0.28f..0.86f) sin(u * 6f * PI.toFloat()) * 1.4f else 0f
            "run" -> sin(u * 4f * PI.toFloat()) * 2.6f
            "cartwheel" -> sin(u * 2f * PI.toFloat()) * 3.8f * sin(u * PI.toFloat())
            else -> 0f
        }
        if (isOneShot) shakeX *= env

        var squash = 1f + (when (effectiveAction) {
            "dance" -> cos(u * 8f * PI.toFloat()) * 0.08f
            "party" -> cos(u * 8f * PI.toFloat()) * 0.10f
            "jump" -> if (u < 0.16f) -0.16f else if (u < 0.84f) 0.14f else -0.12f
            "celebrate" -> sin(u * 4f * PI.toFloat()) * 0.11f
            "flip" -> sin(u * 2f * PI.toFloat()) * 0.13f
            "laugh" -> sin(u * 6f * PI.toFloat()) * 0.07f
            "angry", "scared" -> -0.07f
            "bow", "cry" -> -0.08f
            "surprised" -> 0.12f
            "proud" -> 0.06f
            "stretch" -> sin(u * PI.toFloat()) * 0.15f
            "sleep_yawn" -> sin(u * PI.toFloat()) * 0.07f
            "roar", "king_roar" -> 0.13f * sin(u * PI.toFloat())
            "fire_breath" -> 0.08f * sin(u * PI.toFloat())
            "pounce" -> if (u < 0.28f) -0.18f else if (u < 0.86f) 0.16f else -0.12f
            "hyper_hop" -> cos(u * 4f * PI.toFloat()) * 0.13f
            "purr_knead" -> sin(u * 4f * PI.toFloat()) * 0.06f
            "tail_wag" -> 0.04f
            "run" -> cos(u * 8f * PI.toFloat()) * 0.08f
            "squat" -> {
                val ph = sin(u * 4f * PI.toFloat())
                if (ph < 0f) ph * 0.20f else ph * 0.14f
            }
            "cartwheel" -> 0.02f
            "bounce" -> cos(u * 4f * PI.toFloat()) * 0.14f
            else -> 0f
        }) * env
        var blushBoost = effectiveAction in setOf("shy", "peek", "peek_right", "laugh", "love", "sing", "celebrate", "purr_knead", "tail_wag")
        val surprisedMouth = interaction.surprised || interaction.physicsScared || effectiveAction in setOf("sleep_yawn", "eat", "surprised", "sing", "roar", "fire_breath", "king_roar")
        val angryEyes = effectiveAction in setOf("angry", "roar", "pounce", "king_roar")
        val cryEyes = effectiveAction == "cry"
        val loveEyes = effectiveAction == "love"
        val pawIn = if (effectiveAction == "clap") (abs(sin(t * 10.0f)) * 2.8f) else 0f
        var pawL: Float
        var pawR: Float

        val workFreq = 18.0f + stream * 12.0f
        when (effectiveAction) {
            "working" -> {
                val flip = sin(t * workFreq) > 0f
                pawL = if (flip) 2.4f else 0.2f
                pawR = if (flip) 0.2f else 2.4f
            }
            "wave" -> { pawL = 0f; pawR = 3.2f + sin(t * 12.0f) * 1.1f }
            "salute" -> { pawL = 0.2f; pawR = 4.2f }
            "done", "jump", "celebrate" -> { val l = 2.8f + sin(t * 10.0f) * 1.2f; pawL = l; pawR = l }
            "approval", "stretch" -> { pawL = 3.6f; pawR = 3.6f }
            "thinking" -> { pawL = 0f; pawR = 1.9f + sin(t * 3.0f) * 0.7f }
            "dispatch" -> { pawL = 0.4f; pawR = 2.2f + sin(t * 8.0f) * 1.0f }
            "question", "confused" -> { pawL = 1.8f; pawR = 0.3f }
            "dance", "party" -> {
                val up = sin(t * (if (effectiveAction == "party") 7.8f else 5.2f)) > 0f
                pawL = if (up) 3.8f else 0.6f
                pawR = if (up) 0.6f else 3.8f
            }
            "shy" -> { pawL = 2.2f + sin(t * 6f) * 0.4f; pawR = 2.2f - sin(t * 6f) * 0.4f }
            "cry" -> { pawL = 2.4f + sin(t * 8f) * 0.4f; pawR = 2.4f - sin(t * 8f) * 0.4f }
            "love" -> { pawL = 2.1f + sin(t * 5f) * 0.5f; pawR = 2.1f + sin(t * 5f) * 0.5f }
            "surprised", "scared" -> { pawL = 2.8f; pawR = 2.8f }
            "proud" -> { pawL = 1.0f; pawR = 1.0f }
            "clap" -> { pawL = 2.0f; pawR = 2.0f }
            "sing" -> { pawL = 1.6f + sin(t * 8f) * 0.9f; pawR = 2.6f - sin(t * 8f) * 0.9f }
            "flip" -> { pawL = 3.2f; pawR = 3.2f }
            "coffee" -> { pawL = 0.4f; pawR = 2.4f + sin(t * 2.2f) * 0.9f }
            "read", "search" -> { pawL = 1.8f; pawR = 1.8f }
            "laugh" -> { pawL = 2.0f + abs(sin(t * 16f)) * 1.2f; pawR = 2.0f + abs(cos(t * 16f)) * 1.2f }
            "angry" -> { pawL = 1.8f; pawR = 1.8f }
            "eat" -> { pawL = 2.4f + sin(t * 10f) * 0.8f; pawR = 2.4f - sin(t * 10f) * 0.8f }
            "bow" -> { pawL = 0.3f; pawR = 0.3f }
            "roar", "king_roar" -> { pawL = 3.8f + sin(t * 16f) * 0.8f; pawR = 3.8f + sin(t * 16f) * 0.8f }
            "fire_breath" -> { pawL = 3.0f; pawR = 3.8f }
            "pounce" -> { val up = (t % 1.4f) >= 0.4f; pawL = if (up) 4.4f else 0.2f; pawR = if (up) 4.4f else 0.2f }
            "laser_scan" -> { pawL = 1.6f; pawR = 3.4f }
            "purr_knead" -> { val f = sin(t * 10f) > 0f; pawL = if (f) 2.9f else 0.9f; pawR = if (f) 0.9f else 2.9f }
            "tail_wag" -> { pawL = 2.6f; pawR = 2.6f }
            "hyper_hop" -> { pawL = 4.2f; pawR = 4.2f }
            "foxfire" -> { pawL = 2.4f + sin(t * 8f) * 1.2f; pawR = 2.4f + cos(t * 8f) * 1.2f }
            "run" -> { pawL = 2.2f + sin(t * 13f) * 2.2f; pawR = 2.2f - sin(t * 13f) * 2.2f }
            "squat" -> {
                val up = sin(t * 4.6f) > 0f
                pawL = if (up) 3.8f else 0.5f; pawR = if (up) 3.8f else 0.5f
            }
            "cartwheel" -> { pawL = 4.4f; pawR = 4.4f }
            "bounce" -> { val l = 2.0f + abs(sin(t * 8.2f)) * 2.4f; pawL = l; pawR = l }
            else -> {
                pawL = max(0f, sin(t * (2.2f + energy * 9f))) * (0.8f + energy * 0.9f)
                pawR = max(0f, -sin(t * (2.2f + energy * 9f))) * (0.8f + energy * 0.9f)
            }
        }

        if (interaction.surprised) {
            bobY -= 1.2f
            squash = 1.07f
            pawL = max(pawL, 1.8f)
            pawR = max(pawR, 1.8f)
        }
        if (send > 0f) {
            val s = sin(send * PI.toFloat())
            bobY -= s * 2.8f
            squash = 1f + s * 0.08f
            pawR = max(pawR, 3.6f * s)
        }

        var burstProgress = 0f
        var burstKind = interaction.burstKind
        if (tap > 0f) {
            blushBoost = true
            burstProgress = tap
            if (interaction.dizzy) {
                yaw += tap * 2f * PI.toFloat() * 1.5f
                shakeX += sin(tap * 24f) * 1.3f * (1f - tap)
                squash = 1f + sin(tap * 18f) * 0.08f * (1f - tap)
                bobY -= sin(tap * PI.toFloat()) * 3.0f
                pawL = 2.6f; pawR = 2.6f
            } else {
                squash = when {
                    tap < 0.18f -> 1f - 0.16f * sin((tap / 0.18f) * PI.toFloat())
                    tap < 0.55f -> 1f + 0.14f * sin(((tap - 0.18f) / 0.37f) * PI.toFloat())
                    else -> 1f - 0.05f * sin(((tap - 0.55f) / 0.45f) * PI.toFloat())
                }
                bobY -= sin(min(1f, tap * 1.35f) * PI.toFloat()) * 3.4f
                pawL = max(pawL, 2.8f * sin(tap * PI.toFloat()))
                pawR = max(pawR, 2.8f * sin(tap * PI.toFloat()))
            }
        } else if (send > 0f) {
            burstProgress = send
            burstKind = "send"
        }

        val gazeX = when (effectiveAction) {
            "thinking" -> -0.9f
            "peek" -> -1.4f
            "peek_right" -> 1.4f
            "search" -> sin(t * 3.8f) * 1.6f
            "dispatch" -> sin(t * 4.2f) * 1.3f
            "working", "summarizing" -> sin(t * (6.5f + stream * 5f)) * 0.7f
            else -> 0f
        } + interaction.lookX.coerceIn(-1f, 1f) * 1.65f

        var gazeZ = when (effectiveAction) {
            "thinking", "proud" -> 0.6f
            "working", "bow", "eat", "read", "cry" -> -0.4f
            else -> 0f
        } + interaction.lookY.coerceIn(-1f, 1f) * 1.15f
        if (interaction.triggerIdea) gazeZ += 0.6f

        val fxMark = when (effectiveAction) {
            "dance", "sing" -> "note"
            "shy", "peek", "peek_right", "love" -> "heart"
            "laugh", "clap" -> "mini_star"
            "angry" -> "anger"
            "eat" -> "snack"
            "sleep_yawn" -> "zzz"
            "cry" -> "tear"
            "surprised" -> "exclaim"
            "proud" -> "crown"
            "confused" -> "qmark"
            "scared" -> "sweat"
            "salute", "flip" -> "star"
            "party", "celebrate" -> "confetti"
            "coffee" -> "cup"
            "read" -> "book"
            "search" -> "magnifier"
            "roar", "fire_breath" -> "fire"
            "pounce" -> "claw"
            "king_roar" -> "crown"
            "laser_scan", "hyper_hop" -> "bolt"
            "purr_knead" -> "heart"
            "tail_wag" -> "bone"
            "foxfire" -> "foxfire"
            "run" -> "dust"
            "cartwheel" -> "star"
            "bounce" -> "spark"
            else -> null
        }

        val activeBadge = when {
            interaction.triggerIdea -> "idea"
            tap > 0f && !interaction.dizzy -> null
            send > 0f -> "send"
            fxMark != null -> null
            else -> badgeFor(effectiveAction)
        }

        val renderMood = when {
            tap > 0f && !interaction.dizzy -> "done"
            effectiveAction in setOf("laugh", "jump", "bow", "proud", "sing", "celebrate", "clap", "party") -> "done"
            effectiveAction == "sleep_yawn" -> "stopped"
            else -> effectiveAction
        }

        val dynamicPitch = when (effectiveAction) {
            "bow" -> 0.38f + abs(sin(t * 2.6f)) * 0.10f
            "read", "working", "summarizing", "eat" -> 0.32f + sin(t * 2.4f) * 0.02f
            "nod" -> 0.28f + abs(sin(t * 7.0f)) * 0.10f
            "proud", "celebrate", "surprised", "jump" -> 0.21f + sin(t * 4.0f) * 0.02f
            "sleep_yawn" -> 0.33f + sin(t * 1.4f) * 0.04f
            "cry" -> 0.35f
            "stretch" -> 0.22f
            "roar", "king_roar", "fire_breath" -> 0.20f + sin(t * 14f) * 0.02f
            "pounce" -> if ((t % 1.4f) < 0.4f) 0.36f else 0.21f
            "purr_knead" -> 0.31f + sin(t * 6f) * 0.02f
            "tail_wag" -> 0.25f
            "hyper_hop" -> 0.22f
            else -> 0.28f
        } + (if (tap > 0f && !interaction.dizzy) -0.05f * sin(tap * PI.toFloat()) else 0f)

        val dynamicRoll = when (effectiveAction) {
            "dance" -> sin(t * 5.2f) * 0.14f
            "party" -> sin(t * 7.8f) * 0.18f
            "sing" -> sin(t * 4.2f) * 0.09f
            "confused" -> sin(t * 2.4f) * 0.16f
            "peek" -> -0.10f
            "peek_right" -> 0.10f
            "shy" -> sin(t * 4.4f) * 0.08f
            "wave" -> sin(t * 3.0f) * 0.07f
            "love" -> sin(t * 3.0f) * 0.10f
            "proud" -> -0.07f
            "question" -> 0.11f
            "thinking" -> -0.08f
            "sleep_yawn" -> sin(t * 1.1f) * 0.08f
            "cry" -> sin(t * 5.0f) * 0.06f
            "tail_wag" -> sin(t * 14.0f) * 0.16f
            "roar", "king_roar" -> sin(t * 18.0f) * 0.09f
            "purr_knead" -> sin(t * 4.5f) * 0.10f
            "foxfire" -> sin(t * 5.5f) * 0.12f
            "run" -> sin(t * 13.0f) * 0.14f
            "cartwheel" -> easeU * (2f * PI.toFloat())
            "bounce" -> sin(u * 2f * PI.toFloat()) * 0.14f
            else -> 0f
        } + (if (interaction.dizzy && tap > 0f) sin(tap * 18f) * 0.16f * (1f - tap) else 0f)

        val tiltXClamped = interaction.tiltX.coerceIn(-1f, 1f)
        val tiltYClamped = interaction.tiltY.coerceIn(-1f, 1f)
        val finalRoll = if (effectiveAction == "cartwheel") {
            dynamicRoll
        } else {
            (dynamicRoll.coerceIn(-0.26f, 0.26f) * env + tiltXClamped * 0.26f).coerceIn(-0.62f, 0.62f)
        }
        val basePitch = if (isOneShot) 0.28f + (dynamicPitch - 0.28f) * env else dynamicPitch
        val finalPitch = basePitch + tiltYClamped * 0.10f
        val combinedEarLag = (interaction.earLag + tiltXClamped * 0.85f + interaction.physicsEarLag).coerceIn(-1f, 1f)
        if (isOneShot) {
            pawL *= env
            pawR *= env
        }
        // 物理抓边/打滑爪势覆盖
        when (interaction.clingPaws) {
            1 -> { pawL = 5.2f; pawR = 5.2f }              // 抓顶边：双爪高举死死扣住
            2 -> { pawL = 5.0f; pawR = 1.6f + abs(sin(tGlobal * 14f)) * 1.4f } // 抓左边
            3 -> { pawL = 1.6f + abs(sin(tGlobal * 14f)) * 1.4f; pawR = 5.0f } // 抓右边
            4 -> { pawL = 3.8f; pawR = 3.8f }              // 打滑张开维持平衡
        }
        val finalSquash = (squash * interaction.physicsSquash).coerceIn(0.74f, 1.24f)

        return StackPose(
            yaw = yaw,
            pitch = finalPitch.coerceIn(0.14f, 0.52f),
            roll = finalRoll,
            bobY = bobY,
            shakeX = shakeX,
            squash = finalSquash,
            blink = blink,
            mood = renderMood,
            pawL = pawL,
            pawR = pawR,
            laptop = effectiveAction == "working" || effectiveAction == "summarizing",
            badge = activeBadge,
            gazeX = gazeX,
            gazeZ = gazeZ,
            blushBoost = blushBoost,
            surprisedMouth = surprisedMouth,
            angryEyes = angryEyes,
            cryEyes = cryEyes,
            loveEyes = loveEyes,
            pawIn = pawIn,
            dizzy = interaction.dizzy && tap > 0f,
            burstProgress = burstProgress,
            burstKind = burstKind,
            fxMark = fxMark,
            codeSpeed = 1f + stream * 2.2f,
            earLag = combinedEarLag,
            elapsedSec = t,
            animSec = tGlobal,
        )
    }

    /** 平滑混合两个姿态（角度走最短圆弧，绝不倒转多圈）。 */
    fun lerpPose(from: StackPose, to: StackPose, factor: Float): StackPose {
        val f = factor.coerceIn(0f, 1f)
        val e = f * f * (3f - 2f * f)
        fun mixF(a: Float, b: Float) = a + (b - a) * e
        return to.copy(
            yaw = lerpAngle(from.yaw, to.yaw, e),
            pitch = mixF(from.pitch, to.pitch),
            roll = lerpAngle(from.roll, to.roll, e),
            bobY = mixF(from.bobY, to.bobY),
            shakeX = mixF(from.shakeX, to.shakeX),
            squash = mixF(from.squash, to.squash),
            pawL = mixF(from.pawL, to.pawL),
            pawR = mixF(from.pawR, to.pawR),
            pawIn = mixF(from.pawIn, to.pawIn),
            gazeX = mixF(from.gazeX, to.gazeX),
            gazeZ = mixF(from.gazeZ, to.gazeZ),
            earLag = mixF(from.earLag, to.earLag),
        )
    }

    /** 连续阻尼弹簧姿态滤波器：动作切换时自然延续动量，角度误差始终走最短圆弧。 */
    class StackPoseSpring {
        private var initialized = false
        private var yaw = 0f
        private var pitch = 0.28f
        private var roll = 0f
        private var bobY = 0f
        private var shakeX = 0f
        private var squash = 1f
        private var pawL = 0f
        private var pawR = 0f
        private var gazeX = 0f
        private var gazeZ = 0f
        private var earLag = 0f

        fun reset(pose: StackPose) {
            initialized = true
            yaw = pose.yaw
            pitch = pose.pitch
            roll = pose.roll
            bobY = pose.bobY
            shakeX = pose.shakeX
            squash = pose.squash
            pawL = pose.pawL
            pawR = pose.pawR
            gazeX = pose.gazeX
            gazeZ = pose.gazeZ
            earLag = pose.earLag
        }

        fun syncAngles(yawRad: Float, rollRad: Float) {
            yaw = wrapAngle(yawRad)
            roll = wrapAngle(rollRad)
        }

        fun step(target: StackPose, dtSec: Float, stiffness: Float = 16f): StackPose {
            if (!initialized) {
                reset(target)
                return target
            }
            val dt = dtSec.coerceIn(0.001f, 0.08f)
            val k = 1f - exp(-stiffness * dt)
            // 角度直接走最短圆弧，且当目标正在执行整圈 spin/flip/cartwheel 时保留原进度方向。
            yaw = wrapAngle(yaw + wrapAngle(target.yaw - yaw) * k)
            roll = wrapAngle(roll + wrapAngle(target.roll - roll) * k)
            pitch += (target.pitch - pitch) * k
            bobY += (target.bobY - bobY) * k
            shakeX += (target.shakeX - shakeX) * k
            squash += (target.squash - squash) * k
            pawL += (target.pawL - pawL) * k
            pawR += (target.pawR - pawR) * k
            gazeX += (target.gazeX - gazeX) * k
            gazeZ += (target.gazeZ - gazeZ) * k
            earLag += (target.earLag - earLag) * k
            return target.copy(
                yaw = yaw,
                pitch = pitch,
                roll = roll,
                bobY = bobY,
                shakeX = shakeX,
                squash = squash,
                pawL = pawL,
                pawR = pawR,
                gazeX = gazeX,
                gazeZ = gazeZ,
                earLag = earLag,
            )
        }
    }

    private fun badgeFor(action: String): String? = when (action) {
        "wave" -> "star"
        "thinking" -> "idea"
        "dispatch" -> "send"
        "working" -> "keys"
        "summarizing" -> "note"
        "approval" -> "approve"
        "question" -> "ask"
        "done" -> "ok"
        "failed" -> "alert"
        "stopped" -> "rest"
        "independent" -> "out"
        else -> null
    }

    private fun shade(argb: Int, factor: Float): Int {
        val r = (((argb shr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((argb shr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val it = 1f - t
        val r = (((a shr 16) and 0xFF) * it + ((b shr 16) and 0xFF) * t).toInt().coerceIn(0, 255)
        val g = (((a shr 8) and 0xFF) * it + ((b shr 8) and 0xFF) * t).toInt().coerceIn(0, 255)
        val bl = ((a and 0xFF) * it + (b and 0xFF) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    private fun blitFx(out: IntArray, n: Int, key: String, cx: Int, cy: Int, scale: Int = 3) {
        val rows = fxSprites[key] ?: return
        val w = rows[0].length
        val h = rows.size
        val x0 = cx - (w * scale) / 2
        val y0 = cy - (h * scale) / 2
        for (sy in 0 until h) {
            val row = rows[sy]
            for (sx in 0 until w) {
                val col = fxColors[row[sx]] ?: continue
                for (dy in 0 until scale) {
                    val ty = y0 + sy * scale + dy
                    if (ty !in 0 until n) continue
                    for (dx in 0 until scale) {
                        val tx = x0 + sx * scale + dx
                        if (tx in 0 until n) out[ty * n + tx] = col
                    }
                }
            }
        }
    }

    private fun blitScaled(out: IntArray, n: Int, sprite: Sprite, cx: Int, cy: Int, scale: Int = 3) {
        val x0 = cx - (sprite.width * scale) / 2
        val y0 = cy - (sprite.height * scale) / 2
        for (sy in 0 until sprite.height) for (sx in 0 until sprite.width) {
            val px = sprite.argb[sy * sprite.width + sx]
            if (px == 0) continue
            for (dy in 0 until scale) {
                val ty = y0 + sy * scale + dy
                if (ty !in 0 until n) continue
                for (dx in 0 until scale) {
                    val tx = x0 + sx * scale + dx
                    if (tx in 0 until n) out[ty * n + tx] = px
                }
            }
        }
    }

    fun render(character: PixelCharacter, pose: StackPose, out: IntArray, maskScratch: BooleanArray) {
        val n = RESOLUTION
        require(out.size >= n * n && maskScratch.size >= n * n)
        HiResSculpt.render(character, pose, out, maskScratch)
        pose.badge?.let { key ->
            val sprite = BotMotion.sprites[key] ?: return@let
            val fy = (46f + sin(pose.elapsedSec * 4.8f) * 5.6f).roundToInt()
            blitScaled(out, n, sprite, 206, fy, scale = 5)
        }
        pose.fxMark?.let { key ->
            if (key == "crown" || key == "cup" || key == "book" || key == "magnifier" || key == "zzz" || key == "exclaim" || key == "qmark" || key == "anger") {
                val fx = if (key == "crown") 128 else 206
                val fy = if (key == "crown") (26f + sin(pose.elapsedSec * 4f) * 3.6f).roundToInt() else (48f + sin(pose.elapsedSec * 5f) * 6f).roundToInt()
                blitFx(out, n, key, fx, fy, scale = 5)
            }
        }
        return
        val total = n * n
        require(out.size >= total && maskScratch.size >= total)
        out.fill(0, 0, total)
        maskScratch.fill(false, 0, total)

        val gb = gBufferLocal.get()!!
        val depth = gb.depth
        val nxBuf = gb.nx
        val nyBuf = gb.ny
        val nzBuf = gb.nz
        val lit = gb.lit
        val raw = gb.raw
        depth.fill(-999f, 0, total)
        lit.fill(0, 0, total)
        raw.fill(0, 0, total)

        val grid = modelFor(character.id)
        val cosY = cos(pose.yaw)
        val sinY = sin(pose.yaw)
        val scx = 63.5f + pose.shakeX * 2.0f
        val baseY = 109.0f + pose.bobY * 2.0f
        val squash = pose.squash.coerceIn(0.76f, 1.24f)
        // 近等比例 3D 体素比例（zStep/scaleX ≈ 0.905）：挺拔饱满不压扁，配合正交射线采样彻底消除层间横纹。
        val scaleX = 3.16f / sqrt(squash)
        val zStep = 2.86f * squash
        val pitch = pose.pitch
        val pal = character.paletteArgb
        val organic = if (character.id == "robot") 0.10f else 0.42f

        val xMin = (scx - 50f).toInt().coerceIn(1, n - 2)
        val xMax = (scx + 50f).toInt().coerceIn(1, n - 2)
        val yMin = (baseY - GZ * zStep - 16f).toInt().coerceIn(1, n - 2)
        val yMax = (baseY + 16f).toInt().coerceIn(1, n - 2)

        fun occ(vx: Int, vy: Int, vz: Int): Float =
            if (vx in 0 until GX && vy in 0 until GY && vz in 0 until GZ && grid[(vz * GY + vy) * GX + vx] != EMPTY) 1f else 0f

        // Pass 1: 正交体素射线采样（沿视线 ry 由前向后连续步进）+ G-buffer + 冷暖 3 阶 Cel 光照。
        // 避免离散层堆叠在低 pitch / 高 zStep 下出现透明缝隙与百叶窗横条纹。
        val ryStep = 0.28f
        val rySlope = pitch * scaleX / zStep
        val ryMax = 19.5f
        val ryMin = -19.5f
        val vzBaseOffset = baseY / zStep
        val ryShiftBase = ryMax * rySlope
        val zStepInv = 1f / zStep
        val earLagFactor = pose.earLag * (2.1f / 9f)
        for (sx in xMin..xMax) {
            val rx = (sx - scx) / scaleX
            for (sy in yMin..yMax) {
                val wzAtZero = vzBaseOffset - sy * zStepInv
                // 快速剔除完全不可能命中 [0, GZ) 的像素行
                if (wzAtZero + ryShiftBase < -0.5f || wzAtZero - ryShiftBase > GZ - 0.5f) continue
                var ry = ryMax
                while (ry >= ryMin) {
                    val wz = wzAtZero + ry * rySlope
                    val z = wz.roundToInt()
                    if (z in 0 until GZ) {
                        val lagOffset = if (z >= 21) (z - 20) * earLagFactor else 0f
                        val rxAdj = rx - lagOffset
                        val vx = (rxAdj * cosY + ry * sinY + CX).roundToInt()
                        val vy = (-rxAdj * sinY + ry * cosY + CY).roundToInt()
                        if (vx in 0 until GX && vy in 0 until GY) {
                            val mat = grid[(z * GY + vy) * GX + vx].toInt() and 0xFF
                            if (mat != 0) {
                                var gx = (occ(vx - 1, vy, z) - occ(vx + 1, vy, z)) + (vx - CX) * organic
                                var gy = (occ(vx, vy - 1, z) - occ(vx, vy + 1, z)) + (vy - CY) * organic
                                var gz = (occ(vx, vy, z - 1) - occ(vx, vy, z + 1)) + (z - 14.0f) * (organic * 0.6f)
                                val invLen = 1f / (sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(1e-4f))
                                gx *= invLen; gy *= invLen; gz *= invLen

                                val rnx = gx * cosY - gy * sinY
                                val rny = gx * sinY + gy * cosY
                                val rnz = gz

                                val idx = sy * n + sx
                                maskScratch[idx] = true
                                val baseCol = pal[mat]
                                raw[idx] = baseCol
                                depth[idx] = z * 0.9f + ry * 0.65f
                                nxBuf[idx] = rnx
                                nyBuf[idx] = rny
                                nzBuf[idx] = rnz

                                var c = baseCol
                                if (pose.ao) {
                                    val topEmpty = z + 1 >= GZ || grid[((z + 1) * GY + vy) * GX + vx] == EMPTY
                                    val hitTop = topEmpty && wz > z + 0.12f
                                    val ndotl = rnx * LIGHT_X + rny * LIGHT_Y + rnz * LIGHT_Z
                                    val hAo = 0.85f + 0.15f * (z.toFloat() / (GZ - 1))
                                    c = when {
                                        hitTop && ndotl > 0.24f -> {
                                            lit[idx] = 2
                                            mix(shade(c, 1.14f), WARM_HI_ARGB, 0.10f)
                                        }
                                        ndotl > 0.42f -> {
                                            lit[idx] = 2
                                            mix(shade(c, 1.09f), WARM_HI_ARGB, 0.08f)
                                        }
                                        ndotl < -0.10f || hAo < 0.88f -> {
                                            lit[idx] = 0
                                            shade(mix(c, COOL_SH_ARGB, 0.28f), 0.90f)
                                        }
                                        else -> {
                                            lit[idx] = 1
                                            c
                                        }
                                    }
                                } else {
                                    lit[idx] = 1
                                }
                                out[idx] = c
                                break
                            }
                        }
                    }
                    ry -= ryStep
                }
            }
        }

        // Pass 2: t3ssel8r 边缘检测（受光彩色外描边 + 重叠深度内描边 + 机器人棱边 + 顶棱高光）
        if (pose.outline) {
            for (sy in yMin..yMax) {
                val row = sy * n
                for (sx in xMin..xMax) {
                    val idx = row + sx
                    if (!maskScratch[idx]) {
                        val nIdx = when {
                            maskScratch[idx + n] -> idx + n
                            maskScratch[idx - 1] -> idx - 1
                            maskScratch[idx + 1] -> idx + 1
                            maskScratch[idx - n] -> idx - n
                            else -> -1
                        }
                        if (nIdx != -1) {
                            val isTopLit = maskScratch[idx + n] && lit[idx + n].toInt() == 2
                            val baseColor = raw[nIdx]
                            out[idx] = if (isTopLit) {
                                shade(mix(baseColor, OUTLINE_ARGB, 0.52f), 0.72f)
                            } else {
                                shade(mix(baseColor, OUTLINE_ARGB, 0.68f), 0.56f)
                            }
                        }
                        continue
                    }

                    val z0 = depth[idx]
                    val nx0 = nxBuf[idx]
                    val ny0 = nyBuf[idx]
                    val nz0 = nzBuf[idx]
                    val isRobot = character.id == "robot"
                    for (k in 0..1) {
                        val j = if (k == 0) idx + 1 else idx + n
                        if (!maskScratch[j]) continue
                        val dz = z0 - depth[j]
                        if (abs(dz) > 5.0f) {
                            if (dz > 0f && lit[idx].toInt() >= 2) {
                                out[idx] = mix(out[idx], WARM_HI_ARGB, 0.22f)
                            } else if (dz < 0f) {
                                out[idx] = shade(mix(raw[idx], OUTLINE_ARGB, 0.58f), 0.70f)
                            }
                        } else if (isRobot) {
                            val dotN = nx0 * nxBuf[j] + ny0 * nyBuf[j] + nz0 * nzBuf[j]
                            if (dotN < 0.22f) {
                                val litEdge = (ny0 + nz0) > (nyBuf[j] + nzBuf[j])
                                if (litEdge && lit[idx].toInt() >= 1) {
                                    out[idx] = mix(out[idx], WARM_HI_ARGB, 0.24f)
                                } else if (!litEdge) {
                                    out[idx] = shade(mix(raw[idx], OUTLINE_ARGB, 0.50f), 0.76f)
                                }
                            }
                        }
                    }
                    if (!maskScratch[idx - n] && nz0 > 0.35f && lit[idx].toInt() >= 1) {
                        out[idx] = mix(out[idx], WARM_HI_ARGB, 0.22f)
                    }
                }
            }
        }

        fun setPx(x: Float, y: Float, argb: Int) {
            val ix = x.roundToInt()
            val iy = y.roundToInt()
            if (ix in 0 until n && iy in 0 until n) out[iy * n + ix] = argb
        }

        fun setPx(x: Int, y: Int, argb: Int) {
            if (x in 0 until n && y in 0 until n) out[y * n + x] = argb
        }

        fun projX(wx: Float, wy: Float) = scx + (wx * cosY - wy * sinY) * scaleX
        fun projY(wx: Float, wy: Float, wz: Float) = baseY - wz * zStep + (wx * sinY + wy * cosY) * pitch * scaleX
        fun projDepth(wx: Float, wy: Float) = wx * sinY + wy * cosY

        fun drawPaw(side: Float, lift: Float) {
            val px = projX(side * (7.8f - pose.pawIn), 2.2f).roundToInt()
            val py = projY(side * (7.8f - pose.pawIn), 2.2f, 5.2f + lift).roundToInt()
            val darker = shade(mix(character.pawArgb, COOL_SH_ARGB, 0.26f), 0.90f)
            val hi = mix(shade(character.pawArgb, 1.08f), WARM_HI_ARGB, 0.22f)
            val outC = shade(mix(character.pawArgb, OUTLINE_ARGB, 0.68f), 0.58f)
            for (dy in -6..6) for (dx in -6..6) {
                if (character.id == "robot") {
                    val edge = abs(dx) == 6 || abs(dy) == 6
                    setPx(px + dx, py + dy, if (edge) outC else if (dy <= -2) hi else if (dy <= 3) character.pawArgb else darker)
                } else {
                    val dist = sqrt((dx * dx + dy * dy).toFloat())
                    if (dist > 6.3f) continue
                    val edge = dist > 5.1f
                    setPx(px + dx, py + dy, if (edge) outC else if (dy <= -2 && dx <= 2) hi else if (dy <= 2) character.pawArgb else darker)
                }
            }
        }

        val lDep = projDepth(-7.8f, 2.2f)
        val rDep = projDepth(7.8f, 2.2f)
        if (lDep < 0f) drawPaw(-1f, pose.pawL)
        if (rDep < 0f) drawPaw(1f, pose.pawR)

        // 1.5× 高清独立贴面五官：机器人/机器兔用 5×7 发光屏眼，动物用 5×5 双高光圆眼
        if (cosY > 0.12f) {
            val ec = character.eyeArgb
            val faceWy = when (character.id) {
                "dino", "dragon" -> 7.1f
                "robot" -> 7.3f
                else -> 7.5f
            }
            for (side in intArrayOf(-1, 1)) {
                val wx = pose.gazeX + side * 3.1f
                val wz = 15.6f + pose.gazeZ
                if (projDepth(wx, faceWy) < 0.8f) continue
                val ex = projX(wx, faceWy).roundToInt()
                val ey = projY(wx, faceWy, wz).roundToInt()
                when {
                    pose.dizzy || pose.mood == "failed" -> {
                        val col = if (pose.dizzy) YELLOW_ARGB else BLUSH_ARGB
                        for (i in -2..2) {
                            setPx(ex + i, ey + i, col)
                            setPx(ex + i, ey - i, col)
                        }
                    }
                    pose.loveEyes -> {
                        // 粉色像素爱心眼
                        setPx(ex - 2, ey - 1, HEART_ARGB); setPx(ex - 1, ey - 2, HEART_ARGB)
                        setPx(ex, ey - 1, HEART_ARGB); setPx(ex + 1, ey - 2, HEART_ARGB)
                        setPx(ex + 2, ey - 1, HEART_ARGB)
                        for (dx in -2..2) setPx(ex + dx, ey, HEART_ARGB)
                        for (dx in -1..1) setPx(ex + dx, ey + 1, HEART_ARGB)
                        setPx(ex, ey + 2, HEART_ARGB)
                        setPx(ex - 1, ey - 1, WHITE_ARGB)
                    }
                    pose.cryEyes -> {
                        // 泪眼 + 滚动蓝泪珠
                        for (dx in -2..2) { setPx(ex + dx, ey, ec); setPx(ex + dx, ey + 1, SKY_ARGB) }
                        val dropY = ey + 2 + ((pose.elapsedSec * 9f).toInt() % 4)
                        setPx(ex, dropY, SKY_ARGB); setPx(ex, dropY + 1, WHITE_ARGB)
                        setPx(ex + side, dropY, SKY_ARGB)
                    }
                    pose.angryEyes -> {
                        for (dy in -1..2) for (dx in -2..2) {
                            if (abs(dx) == 2 && dy == 2) continue
                            setPx(ex + dx, ey + dy, ec)
                        }
                        for (i in 0..3) {
                            setPx(ex + side * (3 - i), ey - 3 + (i shr 1), OUTLINE_ARGB)
                            setPx(ex + side * (3 - i), ey - 2 + (i shr 1), OUTLINE_ARGB)
                        }
                    }
                    pose.blink || pose.mood == "stopped" -> {
                        for (dx in -3..3) {
                            setPx(ex + dx, ey, ec)
                            if (abs(dx) <= 2) setPx(ex + dx, ey + 1, ec)
                        }
                    }
                    pose.mood == "done" -> {
                        setPx(ex - 3, ey + 1, ec); setPx(ex - 2, ey, ec); setPx(ex - 1, ey - 1, ec)
                        setPx(ex, ey - 1, ec); setPx(ex + 1, ey - 1, ec); setPx(ex + 2, ey, ec); setPx(ex + 3, ey + 1, ec)
                        setPx(ex - 2, ey + 1, ec); setPx(ex - 1, ey, ec); setPx(ex + 1, ey, ec); setPx(ex + 2, ey + 1, ec)
                    }
                    character.screenFace -> {
                        if (pose.mood == "working" || pose.mood == "summarizing") {
                            for (dy in -1..3) for (dx in -2..2) {
                                if ((abs(dx) == 2) && dy == -1) continue
                                setPx(ex + dx, ey + dy - 1, ec)
                            }
                            setPx(ex + (if (side == -1) -1 else 1), ey - 1, WHITE_ARGB)
                            setPx(ex + (if (side == -1) -1 else 1), ey, WHITE_ARGB)
                        } else {
                            for (dy in -3..3) for (dx in -2..2) {
                                if (abs(dy) == 3 && abs(dx) == 2) continue
                                setPx(ex + dx, ey + dy, ec)
                            }
                            setPx(ex - 1, ey - 2, WHITE_ARGB); setPx(ex, ey - 2, WHITE_ARGB)
                            setPx(ex - 1, ey - 1, WHITE_ARGB); setPx(ex + 1, ey + 1, WHITE_ARGB)
                        }
                    }
                    else -> {
                        for (dy in -2..2) for (dx in -2..2) {
                            if (abs(dx) == 2 && abs(dy) == 2) continue
                            setPx(ex + dx, ey + dy, ec)
                        }
                        setPx(ex - 1, ey - 1, WHITE_ARGB); setPx(ex, ey - 1, WHITE_ARGB)
                        setPx(ex - 1, ey, WHITE_ARGB)
                        setPx(ex + 1, ey + 1, if (character.id == "dragon") YELLOW_ARGB else WHITE_ARGB)
                    }
                }
            }
            if (cosY > 0.25f) for (side in intArrayOf(-1, 1)) {
                val wx = side * 5.2f
                val wy = faceWy - 0.3f
                if (projDepth(wx, wy) > 1.0f) {
                    val bx = projX(wx, wy).roundToInt()
                    val by = projY(wx, wy, 13.0f).roundToInt()
                    val bCol = if (pose.blushBoost) HEART_ARGB else BLUSH_ARGB
                    for (dx in 0..2) setPx(bx + side * dx - side, by, bCol)
                    setPx(bx, by + 1, bCol)
                    if (pose.blushBoost) {
                        setPx(bx + side, by + 1, bCol)
                        setPx(bx - side, by + 1, bCol)
                    }
                }
            }
            if ((pose.surprisedMouth || pose.mood == "done" || pose.mood == "question" || pose.mood == "wave") && cosY > 0.45f) {
                val mx = projX(0f, faceWy + 0.5f).roundToInt()
                val my = projY(0f, faceWy + 0.5f, 12.1f).roundToInt()
                if (pose.surprisedMouth || pose.mood == "question") {
                    setPx(mx - 1, my, ec); setPx(mx, my, ec); setPx(mx + 1, my, ec)
                    setPx(mx - 1, my + 1, ec); setPx(mx + 1, my + 1, ec)
                    setPx(mx - 1, my + 2, ec); setPx(mx, my + 2, ec); setPx(mx + 1, my + 2, ec)
                } else {
                    setPx(mx - 2, my, ec); setPx(mx - 1, my + 1, ec); setPx(mx, my + 1, ec)
                    setPx(mx + 1, my + 1, ec); setPx(mx + 2, my, ec)
                }
            }
        }

        if (lDep >= 0f) drawPaw(-1f, pose.pawL)
        if (rDep >= 0f) drawPaw(1f, pose.pawR)

        if (pose.laptop) {
            val lx0 = 47
            val ly0 = 94
            val lw = 34
            val lh = 17
            for (y in ly0 until ly0 + lh) for (x in lx0 until lx0 + lw) {
                val corner = (x == lx0 || x == lx0 + lw - 1) && (y == ly0 || y == ly0 + lh - 1)
                if (corner) continue
                val edge = x == lx0 || x == lx0 + lw - 1 || y == ly0 || y == ly0 + lh - 1
                val col = when {
                    edge -> OUTLINE_ARGB
                    y == ly0 + 1 -> mix(character.bodyHiArgb, WARM_HI_ARGB, 0.25f)
                    y == ly0 + lh - 2 -> CODE_DIM_ARGB
                    else -> SCREEN_BG_ARGB
                }
                out[y * n + x] = col
            }
            val pulse = (pose.elapsedSec * 7f * pose.codeSpeed).toInt().coerceAtLeast(0) % 3
            for (row in 0..2) {
                val w = 12 + ((row + pulse) % 9)
                val col = if (row == pulse) character.eyeArgb else CODE_DIM_ARGB
                for (dx in 0 until w) {
                    out[(ly0 + 4 + row * 4) * n + (lx0 + 5 + dx)] = col
                    out[(ly0 + 5 + row * 4) * n + (lx0 + 5 + dx)] = col
                }
            }
        }

        if (pose.burstProgress in 0.01f..0.99f) {
            val p = pose.burstProgress
            val easeOut = 1f - (1f - p) * (1f - p)
            if (pose.dizzy) {
                for (i in 0..2) {
                    val ang = p * 10f + i * (2f * PI.toFloat() / 3f)
                    val sx = (64f + cos(ang) * 32f).roundToInt()
                    val sy = (25f + sin(ang) * 8.5f).roundToInt()
                    blitFx(out, n, if (i == 0) "star" else "mini_star", sx, sy, scale = 3)
                }
            } else if (pose.burstKind == "send") {
                val sprite = BotMotion.sprites["send"]
                if (sprite != null) {
                    val sx = (72f + easeOut * 32f).roundToInt()
                    val sy = (48f - easeOut * 29f).roundToInt()
                    blitScaled(out, n, sprite, sx, sy, scale = 3)
                }
            } else {
                val mainY = (40f - easeOut * 24f + p * p * 8f).roundToInt()
                val mainX = (64f + sin(p * 6f) * 5.0f).roundToInt()
                if (p < 0.88f) blitFx(out, n, pose.burstKind, mainX, mainY, scale = 3)
                val spread = easeOut * 38f
                val drop = p * p * 17f
                val angles = floatArrayOf(-2.5f, -1.9f, -1.2f, -0.6f, 0.2f, 2.9f)
                for (i in angles.indices) {
                    if (p > 0.78f && i % 2 == 0) continue
                    val ang = angles[i]
                    val px = (64f + cos(ang) * spread).roundToInt()
                    val py = (56f + sin(ang) * spread + drop).roundToInt()
                    if (i % 3 == 0 && p < 0.65f) {
                        blitFx(out, n, "mini_star", px, py, scale = 3)
                    } else if (px in 3 until n - 3 && py in 3 until n - 3) {
                        val dotCol = when (i % 3) { 0 -> YELLOW_ARGB; 1 -> HEART_ARGB; else -> MINT_ARGB }
                        for (dy in 0..1) for (dx in 0..1) setPx(px + dx, py + dy, dotCol)
                    }
                }
            }
        }

        pose.fxMark?.let { key ->
            val fx: Int
            val fy: Int
            when (key) {
                "snack", "book" -> {
                    fx = (64f + sin(pose.elapsedSec * 6f) * 2.0f).roundToInt()
                    fy = 93
                }
                "cup" -> {
                    fx = 80
                    fy = (82f + sin(pose.elapsedSec * 2.2f) * 3.8f).roundToInt()
                }
                "magnifier" -> {
                    fx = (64f + sin(pose.elapsedSec * 3.8f) * 24f).roundToInt()
                    fy = 74
                }
                "crown" -> {
                    fx = 64
                    fy = (13f + sin(pose.elapsedSec * 4.0f) * 1.8f).roundToInt()
                }
                "confetti" -> {
                    fx = 64
                    fy = (14f + sin(pose.elapsedSec * 5.0f) * 2.6f).roundToInt()
                }
                "fire" -> {
                    fx = (96f + sin(pose.elapsedSec * 14f) * 5f).roundToInt()
                    fy = (42f - abs(sin(pose.elapsedSec * 10f)) * 8f).roundToInt()
                }
                "claw" -> {
                    fx = (88f + sin(pose.elapsedSec * 8f) * 6f).roundToInt()
                    fy = (50f + cos(pose.elapsedSec * 8f) * 6f).roundToInt()
                }
                "bolt" -> {
                    fx = (98f + sin(pose.elapsedSec * 16f) * 4f).roundToInt()
                    fy = (38f + cos(pose.elapsedSec * 12f) * 4f).roundToInt()
                }
                "foxfire" -> {
                    fx = (64f + cos(pose.elapsedSec * 4.5f) * 36f).roundToInt()
                    fy = (40f + sin(pose.elapsedSec * 4.5f) * 14f).roundToInt()
                }
                else -> {
                    fx = 104
                    fy = (22f + sin(pose.elapsedSec * 5.2f) * 4.0f).roundToInt()
                }
            }
            blitFx(out, n, key, fx, fy, scale = 3)
        }

        pose.badge?.let { key ->
            val sprite = BotMotion.sprites[key] ?: return@let
            val fy = (24f + sin(pose.elapsedSec * 4.8f) * 2.8f).roundToInt()
            blitScaled(out, n, sprite, 102, fy, scale = 3)
        }
    }
}
