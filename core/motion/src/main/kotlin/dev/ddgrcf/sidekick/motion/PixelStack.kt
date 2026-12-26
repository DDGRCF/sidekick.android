package dev.ddgrcf.sidekick.motion

import kotlin.math.*
import dev.ddgrcf.sidekick.motion.growth.Growth
import dev.ddgrcf.sidekick.motion.behavior.Temperament
import dev.ddgrcf.sidekick.motion.growth.grown

private val hatchling = Growth(0).form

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
    val growth: Growth? = null,
) {
    val form = growth?.form ?: hatchling
    val temperament = growth?.temperament ?: Temperament(id.hashCode())
    internal val style = MotionStyle(id, temperament, growth?.preference)
    val proportion = growth?.let { 1f + (it.study - it.train) * 0.000055f - it.bond * 0.000025f } ?: 1f

    override fun equals(other: Any?): Boolean =
        other is PixelCharacter && id == other.id && growth == other.growth && accessory == other.accessory &&
            bgArgb == other.bgArgb && paletteArgb.contentEquals(other.paletteArgb)

    override fun hashCode(): Int = (id.hashCode() * 31 + bgArgb) * 31 + growth.hashCode()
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
    /** 屏幕空间的惯性位移与随后发生的伸手动作。 */
    val driftX: Float = 0f,
    val driftY: Float = 0f,
    val depth: Float = 0f,
    val catchReach: Float = 0f,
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
    /** 行走相位按实际路程推进，左右脚相差半个周期。 */
    val stride: Float = 0f,
    /** 沿地面迈步与提脚相差四分之一周期。正负号决定离地的是哪侧。 */
    val stepLift: Float = stride,
    val airborne: Float = 0f,
    /** 保留未按物种转换的动作进度，避免从共用的笑脸倒推跳跃。 */
    val travelPhase: Float = -1f,
    val idleWeight: Float = if (mood == "idle") 1f else 0f,
    /** 当前转角已按物种折算，直接用于关节过渡和投影。 */
    val oriented: Boolean = false,
    val neck: Float = 0f,
    val reach: Float = 0f,
    val compress: Float = 0f,
    val earLeft: Float = 0f,
    val earRight: Float = 0f,
    val rest: Float = if (mood == "stopped" || mood == "sleep_yawn") 1f else 0f,
    val focus: Float = when (mood) { "read", "working", "search", "thinking" -> 1f; else -> 0f },
    val excitement: Float = when (mood) { "done", "pounce", "hyper_hop", "roar", "love" -> 1f; else -> 0f },
    /** 独立于自发转身和特技的重心。翼、颈、耳等局部关节可以各自补偿。 */
    val balanceX: Float = 0f,
    val balanceY: Float = 0f,
    /** 负值后缩、正值前扑，保持默认视角下的命中点和渲染取景一致。 */
    val depth: Float = 0f,
    /** 局部骨架摆幅。只缩短行程，保留全局和片段时钟。 */
    internal val motionScale: Float = 1f,
    /** 对闭合轨迹单独积分，切换动作时保留龙身和环绕配件当前位置。 */
    internal val orbitClock: Float = -1f,
)

/** 头像动作、材质和 384×384 绘制入口。 */
object PixelStack {
    const val RESOLUTION = 384

    private const val OUTLINE_ARGB = 0xFF21234E.toInt()
    private const val WHITE_ARGB = 0xFFFEFEFA.toInt()
    private const val HEART_ARGB = 0xFFFF6B9D.toInt()
    private const val YELLOW_ARGB = 0xFFFFE56B.toInt()
    private const val MINT_ARGB = 0xFF69F6DA.toInt()
    private const val SKY_ARGB = 0xFF7CEBFF.toInt()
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

    internal val observing = setOf("monitoring", "disconnected", "interrupting", "connecting")
    private val actionSet: Set<String> = actions.toSet() + speciesSignatures + setOf("soar", "swim") + observing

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
        "monitoring" to MotionClip(2800L, looping = true),
        "disconnected" to MotionClip(3400L, looping = true),
        "interrupting" to MotionClip(1800L, looping = true),
        "connecting" to MotionClip(2200L, looping = true),
        // 一次性闭环动作（严格首尾回正 / 整数圈旋转）
        "spin" to MotionClip(1020L),
        "flip" to MotionClip(960L),
        "cartwheel" to MotionClip(1080L),
        "jump" to MotionClip(840L),
        "soar" to MotionClip(1480L),
        "swim" to MotionClip(1560L),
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
        "koi_fish" -> "swim"
        "phoenix" -> "soar"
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
        "sprout" -> "hyper_hop"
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
        "azure_dragon" -> "fire"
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
        "sprout" -> "spark"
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

    /** 槽位已持久化。新角色只能追加，分组由编辑器处理。 */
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
        spec("sprout", "robot", "DAF5EE", "32AF98", "98F2BD", "FFC066", "FFF0C3", "167478", "FF8467", "203650", "92DA48", "39864D", "1B4760", "8BF9F0", "FFA75B", true),
    )

    fun character(slot: Int, growth: Growth?): PixelCharacter {
        val base = character(slot)
        return if (growth != null) base.grown(growth) else base
    }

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

    private val noBlink = setOf(
            "done", "failed", "laugh", "angry", "stretch", "eat",
            "cry", "love", "surprised", "scared", "celebrate", "party",
            "roar", "fire_breath", "pounce", "king_roar", "laser_scan", "hyper_hop",
        )
    private val yawTurns = setOf("spin", "flip", "foxfire")
    private val ballistic = setOf("jump", "pounce")
    private val blushing = setOf("shy", "peek", "peek_right", "laugh", "love", "sing", "celebrate", "purr_knead", "tail_wag")
    private val openMouth = setOf("sleep_yawn", "eat", "surprised", "sing", "roar", "fire_breath", "king_roar")
    private val furious = setOf("angry", "roar", "pounce", "king_roar")
    private val smiling = setOf("laugh", "jump", "bow", "proud", "sing", "celebrate", "clap", "party")

    /** 同一会话共享的姿态只采样一次。体感在自主动作之后叠加，各入口使用同一增益。 */
    fun sessionProjection(character: PixelCharacter, pose: StackPose, interaction: StackInteraction): StackPose =
        pose.projectMotion(character, interaction)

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
                blink = action == "stopped" || action == "sleep_yawn",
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
        val blink = effectiveAction !in noBlink &&
            !interaction.dizzy && tap == 0f && !interaction.surprised &&
            (effectiveAction == "stopped" || (effectiveAction == "sleep_yawn" && (t % 2.8f) > 1.0f) || (tGlobal % blinkWindow) > blinkWindow - 0.16f)

        val fullSpinYaw = effectiveAction in yawTurns
        var yaw = when (effectiveAction) {
            in observing -> sin(t * 1.15f) * 0.12f
            "idle" -> sin(t * 1.1f) * (0.10f * (1f - energy * 0.7f))
            "wave" -> sin(t * 3.0f) * 0.22f
            "thinking" -> -0.24f + sin(t * 1.3f) * 0.14f
            "dispatch" -> sin(u * 2f * PI.toFloat()) * 0.34f
            "working" -> sin(t * 2.2f) * 0.16f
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
        val balanceX = interaction.tiltX.coerceIn(-1f, 1f)
        val balanceY = interaction.tiltY.coerceIn(-1f, 1f)
        yaw += balanceX * 0.40f
        yaw += interaction.physicsYawBoost.coerceIn(-0.48f, 0.48f)

        var bobY = when (effectiveAction) {
            "idle" -> 0f
            "done" -> -abs(sin(u * 2f * PI.toFloat())) * 3.0f
            "wave" -> sin(u * 3f * PI.toFloat()) * 1.2f
            "stopped" -> sin(t * 1.5f) * 0.7f
            "working" -> sin(t * 7.2f) * 0.65f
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
        if (isOneShot && effectiveAction !in ballistic) bobY *= env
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
        var blushBoost = effectiveAction in blushing
        val surprisedMouth = interaction.surprised || interaction.physicsScared || effectiveAction in openMouth
        val angryEyes = effectiveAction in furious
        val cryEyes = effectiveAction == "cry"
        val loveEyes = effectiveAction == "love"
        val pawIn = if (effectiveAction == "clap") (abs(sin(t * 10.0f)) * 2.8f) else 0f
        var pawL: Float
        var pawR: Float

        when (effectiveAction) {
            "working" -> {
                val stroke = sin(t * 14f) * (0.92f + 0.28f * sin(t * 2.2f))
                pawL = 1.3f + stroke
                pawR = 1.3f - stroke
            }
            "wave" -> { pawL = 0f; pawR = 3.2f + sin(t * 12.0f) * 1.1f }
            "salute" -> { pawL = 0.2f; pawR = 4.2f }
            "done", "jump", "celebrate" -> { val l = 2.8f + sin(t * 10.0f) * 1.2f; pawL = l; pawR = l }
            "approval", "stretch" -> { pawL = 3.6f; pawR = 3.6f }
            "thinking" -> { pawL = 0f; pawR = 1.9f + sin(t * 3.0f) * 0.7f }
            "dispatch" -> { pawL = 0.4f; pawR = 2.2f + sin(t * 8.0f) * 1.0f }
            "question", "confused" -> { pawL = 1.8f; pawR = 0.3f }
            "dance", "party" -> {
                val swing = sin(t * (if (effectiveAction == "party") 7.8f else 5.2f)) * 1.6f
                pawL = 2.2f + swing
                pawR = 2.2f - swing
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
            "purr_knead" -> { val f = sin(t * 10f); pawL = 1.9f + f; pawR = 1.9f - f }
            "tail_wag" -> { pawL = 2.6f; pawR = 2.6f }
            "hyper_hop" -> { pawL = 4.2f; pawR = 4.2f }
            "foxfire" -> { pawL = 2.4f + sin(t * 8f) * 1.2f; pawR = 2.4f + cos(t * 8f) * 1.2f }
            "idle", "stopped", in observing -> { pawL = 0f; pawR = 0f }
            "run" -> { pawL = 0f; pawR = 0f } // 与步幅一起由 withMotionGoals 计算
            "squat" -> {
                val up = sin(t * 4.6f) > 0f
                pawL = if (up) 3.8f else 0.5f; pawR = if (up) 3.8f else 0.5f
            }
            "cartwheel" -> { pawL = 4.4f; pawR = 4.4f }
            "bounce" -> { val l = 2.0f + abs(sin(t * 8.2f)) * 2.4f; pawL = l; pawR = l }
            else -> {
                pawL = max(0f, sin(t * 2.2f)) * (0.8f + energy * 0.9f)
                pawR = max(0f, -sin(t * 2.2f)) * (0.8f + energy * 0.9f)
            }
        }

        if (isOneShot) {
            pawL *= env
            pawR *= env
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
            "monitoring", "connecting" -> sin(t * 2.1f) * 0.85f
            "interrupting" -> -0.48f
            "disconnected" -> sin(t * 0.94f) * 0.42f
            "thinking" -> -0.9f
            "peek" -> -1.4f
            "peek_right" -> 1.4f
            "search" -> sin(t * 3.8f) * 1.6f
            "dispatch" -> sin(t * 4.2f) * 1.3f
            "working", "summarizing" -> sin(t * 6.5f) * 0.7f
            else -> 0f
        } + interaction.lookX.coerceIn(-1f, 1f) * 1.65f

        var gazeZ = when (effectiveAction) {
            "disconnected" -> -0.33f
            "interrupting", "connecting" -> 0.26f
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
            fullSpinYaw || effectiveAction == "cartwheel" || fxMark == "fire" -> effectiveAction
            tap > 0f && !interaction.dizzy -> "done"
            effectiveAction in smiling -> "done"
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

        val finalRoll = if (effectiveAction == "cartwheel") {
            dynamicRoll
        } else {
            (dynamicRoll.coerceIn(-0.26f, 0.26f) * env + balanceX * 0.32f).coerceIn(-0.62f, 0.62f)
        }
        val basePitch = if (isOneShot) 0.28f + (dynamicPitch - 0.28f) * env else dynamicPitch
        val finalPitch = basePitch + balanceY * 0.14f
        val combinedEarLag = (interaction.earLag + balanceX * 0.85f + interaction.physicsEarLag).coerceIn(-1f, 1f)
        if (isOneShot) {
            pawL *= env
            pawR *= env
        }
        // 重心偏移时对侧伸爪平衡，明确的动作、触摸、抓边继续优先。
        val balancing = effectiveAction == "idle" && tap == 0f && send == 0f && interaction.clingPaws == 0
        if (balancing) {
            pawL += max(0f, balanceX) * 3.2f
            pawR += max(0f, -balanceX) * 3.2f
        }
        if (interaction.clingPaws != 0) {
            pawL = interaction.gripPaw(-1, tGlobal)
            pawR = interaction.gripPaw(1, tGlobal)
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
            balanceX = balanceX,
            balanceY = balanceY,
            gazeX = gazeX + balanceX * (1f - abs(interaction.lookX).coerceAtMost(1f)),
            gazeZ = gazeZ - balanceY * (1f - abs(interaction.lookY).coerceAtMost(1f)),
            neck = if (balancing) -0.16f * balanceX else 0f,
            reach = if (balancing) abs(balanceX) * 0.62f else 0f,
            compress = if (balancing) max(0f, balanceY) * 0.62f else 0f,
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
            travelPhase = if (Locomotion.travels(effectiveAction)) u else -1f,
        ).withMotionGoals(effectiveAction, u, env, interaction.clingPaws == 0).reactToMotion(interaction, balancing)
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
            rest = mixF(from.rest, to.rest),
            focus = mixF(from.focus, to.focus),
            excitement = mixF(from.excitement, to.excitement),
            balanceX = mixF(from.balanceX, to.balanceX),
            balanceY = mixF(from.balanceY, to.balanceY),
            depth = mixF(from.depth, to.depth),
            stride = mixF(from.stride, to.stride),
            stepLift = mixF(from.stepLift, to.stepLift),
            airborne = mixF(from.airborne, to.airborne),
            idleWeight = mixF(from.idleWeight, to.idleWeight),
            neck = mixF(from.neck, to.neck),
            reach = mixF(from.reach, to.reach),
            compress = mixF(from.compress, to.compress),
            earLeft = mixF(from.earLeft, to.earLeft),
            earRight = mixF(from.earRight, to.earRight),
        )
    }

    /** 保留手动驱动和桌面预览使用的接口。 */
    class StackPoseSpring {
        private val dynamics = PoseDynamics()

        fun reset(pose: StackPose) = dynamics.reset(pose)

        fun syncAngles(yawRad: Float, rollRad: Float) = dynamics.syncAngles(yawRad, rollRad)

        fun step(
            target: StackPose, dtSec: Float, stiffness: Float = 16f,
            maxYawRate: Float = Float.POSITIVE_INFINITY,
        ) = dynamics.step(target, dtSec, stiffness, maxYawRate)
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

    fun render(character: PixelCharacter, pose: StackPose, out: IntArray, maskScratch: BooleanArray? = null) =
        render(character, pose, out, maskScratch, null)

    fun render(
        character: PixelCharacter, pose: StackPose, out: IntArray, maskScratch: BooleanArray?, anchors: AvatarAnchors?,
    ) {
        val n = RESOLUTION
        require(out.size >= n * n && (maskScratch == null || maskScratch.size >= n * n))
        val canvas = SculptCanvas.acquireBuffer().canvas
        HiResSculpt.render(character, pose, out, maskScratch, canvas)
        anchors?.copyFrom(canvas.anchors)
        drawMarks(character.id, pose, out, n, canvas.anchors)
    }

    /** 返回当前线程的复用帧，必须在同线程下一次绘制前复制进位图。 */
    fun renderFrame(character: PixelCharacter, pose: StackPose, anchors: AvatarAnchors? = null): IntArray {
        val pixels = SculptCanvas.acquireBuffer().out
        render(character, pose, pixels, null, anchors)
        return pixels
    }

    internal fun drawMarks(id: String, pose: StackPose, out: IntArray, n: Int, anchors: AvatarAnchors) {
        // 避开头顶鹿角，大图转向后仍保留近侧耳朵的抓取空间。
        val corner = if (id == "spirit_deer" && anchors.x("head") >= 0.5f) 50 else 206
        val size = 5 * n / SculptCanvas.DESIGN_SIZE
        pose.badge?.let { key ->
            val sprite = BotMotion.sprites[key] ?: return@let
            val fy = (46f + sin(pose.elapsedSec * 4.8f) * 5.6f).roundToInt()
            blitScaled(out, n, sprite, corner * n / SculptCanvas.DESIGN_SIZE, fy * n / SculptCanvas.DESIGN_SIZE, scale = size)
        }
        pose.fxMark?.let { key ->
            if (key == "crown" || key == "cup" || key == "book" || key == "magnifier" || key == "zzz" || key == "exclaim" || key == "qmark" || key == "anger") {
                val fx = if (key == "crown") 128 else corner
                val fy = if (key == "crown") (26f + sin(pose.elapsedSec * 4f) * 3.6f).roundToInt() else (48f + sin(pose.elapsedSec * 5f) * 6f).roundToInt()
                blitFx(out, n, key, fx * n / SculptCanvas.DESIGN_SIZE, fy * n / SculptCanvas.DESIGN_SIZE, scale = size)
            }
        }
    }
}
