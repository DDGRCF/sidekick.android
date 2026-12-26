package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Visit
import kotlin.math.*

/** 伙伴在 384 × 228 的圆盘投影上活动。一个实例只属于一处可见的场景。 */
class Playroom(
    private val members: List<RoomMember>, visit: Visit = Visit(), private val reduced: Boolean = false,
) {
    companion object {
        const val WIDTH = 384
        const val HEIGHT = 228
        const val CX = 192f
        const val CY = 159f
        const val RX = 182f
        const val RY = 61f

        /** 盘面向内留出脚掌与球的半径。把目标和碰撞后的落脚点投到同一圈内。 */
        private fun edgeScale(x: Float, y: Float) =
            max(1f, hypot((x - CX) / 153f, (y - CY) / 51f))

        private const val MIN_X = 46f
        private const val MAX_X = WIDTH - MIN_X
        private const val BACK = 121f
        private const val FRONT = 209f
    }

    class Actor(index: Int) {
        var x = floatArrayOf(87f, 258f, 195f)[index]
        var y = floatArrayOf(146f, 133f, 201f)[index]
        internal var tx = x
        internal var ty = y
        internal var vx = 0f
        internal var vy = 0f
        internal var pace = 0f
        internal var travel = 0f
        internal var turn = if (index == 0) 0.38f else -0.35f
        internal var focus = 0f
        internal var focusY = 0f
        internal var neck = 0f
        internal var earLeft = 0f
        internal var earRight = 0f
        internal var leftSpeed = 0f
        internal var rightSpeed = 0f
        internal var land = 0f
        internal var oldX = x
        internal var oldY = y
        internal var tap = 0f
        internal var tapSide = 0
        internal var wave = 0
        internal val track = MotionTrack()

        internal var mode = Locomotion.GROUND
        internal var pop = 0f
        internal var partner = -1
        internal var action = "idle"
        internal var hit = false
        val size get() = 77f + (y - BACK) * 0.22f
        val jump get() = if (mode == Locomotion.GROUND && pop > 0) 22f * 4 * pop * (1f - pop) else 0f
    }

    private val session = RoomSession(members, visit)
    val actors = List(members.size, ::Actor)
    var ballX = 148f; private set
    var ballY = 177f; private set
    var height = 0f; private set
    var catcher = -1; private set
    var flash = 0f; private set
    var sparkX = 0f; private set
    var sparkY = 0f; private set
    var passes = 0; private set
    private var dx = 0f
    private var dy = 0f
    private var vz = 0f
    private var toX = ballX
    private var toY = ballY
    private var flight = 0f
    private var remaining = 0
    private var intermission = 0f
    private var time = 0L
    val untilBeatMs get() = SharedRoom.BEAT_MS - time % SharedRoom.BEAT_MS
    private var lastBeat = -1
    private var lastMode: Scene? = null
    private var rally = 0
    private val shelters = arrayOf(68f to 137f, 307f to 187f, 156f to 195f,
        292f to 128f, 97f to 195f, 188f to 133f)

    /** 命中前景优先，避免后排伙伴抢走输入。 */
    fun hit(x: Float, y: Float): Int? = actors.indices.filter {
        val a = actors[it]
        hypot(x - a.x, y - a.y + a.jump + a.size * 0.43f) <= a.size * 0.42f
    }.maxByOrNull { actors[it].y }

    fun poke(index: Int, side: Int = 0) {
        if (reduced) return
        val a = actors.getOrNull(index) ?: return
        a.wave = 0
        a.tapSide = side.coerceIn(-1, 1)
        a.tap = 1f
        if (side <= 0) a.leftSpeed += 13f
        if (side >= 0) a.rightSpeed -= 13f
        a.pop = if (side == 0) 1f else 0f
        a.hit = false
        for (other in actors) if (other != a) other.partner = index
        sparkle(a.x, a.y - a.size * 0.72f)
    }

    fun wave(index: Int, side: Int) {
        if (reduced) return
        val a = actors.getOrNull(index) ?: return
        a.wave = side.coerceIn(-1,1)
        a.tapSide = 0
        a.tap = 1f
        for (other in actors) if (other != a) other.partner = index
    }

    fun toss(x: Float, y: Float) {
        if (!x.isFinite() || !y.isFinite()) return
        val nearest = actors.indices.minBy { hypot(actors[it].x - x, actors[it].y - y) }
        remaining = actors.size - 1
        launch(x, y, nearest)
    }

    private fun launch(x: Float, y: Float, receiver: Int) {
        val targetX = x.coerceIn(MIN_X, MAX_X)
        val targetY = y.coerceIn(BACK, FRONT)
        val scale = edgeScale(targetX, targetY)
        toX = CX + (targetX - CX) / scale
        toY = CY + (targetY - CY) / scale
        if (reduced) {
            ballX = toX
            ballY = toY
            return
        }
        flight = 0.54f + hypot(toX - ballX, toY - ballY) * 0.0014f
        dx = (toX - ballX) / flight
        dy = (toY - ballY) / flight
        vz = 390f * flight - height / flight
        catcher = receiver
        intermission = 0f
    }

    private fun sparkle(x: Float, y: Float) {
        sparkX = x
        sparkY = y
        flash = 1f
    }

    /** 暂停期间不追赶时钟。16 毫秒左右一步，使低帧率下的碰撞和落地仍连续。 */
    fun advance(deltaMs: Long, mode: Scene, cue: Cue, nowMs: Long) {
        if (lastMode != mode) {
            lastMode = mode
            lastBeat = -1
            time = 0L
            catcher = -1
            intermission = 0f
            remaining = 0
            flight = 0f
            dx = 0f
            dy = 0f
        }
        if (reduced) {
            // 关闭动效也保留互动节拍。只结算当前一拍，不模拟追球或补演离屏时间。
            time += deltaMs.coerceIn(0L, SharedRoom.BEAT_MS)
            session.step(mode, cue, (time / SharedRoom.BEAT_MS).toInt(), nowMs)
            return
        }
        var left = deltaMs.coerceIn(0L, 120L)
        do {
            val beat = (time / SharedRoom.BEAT_MS).toInt()
            if (beat != lastBeat) {
                val moves = session.step(mode, cue, beat, nowMs)
                actors.forEachIndexed { i, actor -> actor.action = moves[i].action }
                if (beat % 2 == 0) plan(moves, beat / 2, mode)
                lastBeat = beat
            }
            val step = minOf(left, 16L)
            if (step > 0) tick(step * 0.001f)
            left -= step
            time += step
        } while (left > 0)
    }

    private fun plan(moves: List<Performance>, round: Int, mode: Scene) {
        val pair = moves.indices.filter { moves[it].approach != 0f }
        val center = floatArrayOf(150f, 226f, 183f)[round % 3]
        for ((i, a) in actors.withIndex()) {
            a.partner = pair.firstOrNull { i in pair && it != i } ?: -1
            if (mode == Scene.SOLO || actors.size == 1) {
                // 独处时不强制来回跑动，投球仍可唤起追逐。
                a.tx = a.x
                a.ty = a.y
            } else if (a.partner < 0) {
                val home = shelters[(round + 2 * i + 1) % shelters.size]
                a.tx = home.first
                a.ty = home.second
            } else {
                val side = if (a.x < actors[a.partner].x) -1 else 1
                a.tx = center + side * 47f
                a.ty = if ((side < 0) xor (round % 2 == 0)) 176f else 136f
            }
        }
        if (actors.size > 1 && catcher < 0 && (mode == Scene.SPAR || (mode == Scene.AUTO && round % 3 == 1))) {
            remaining = if (mode == Scene.SPAR) 3 else 1
            val receiver = (round + 1) % actors.size
            launch(if (actors[receiver].x > 190f) 302f else 68f, 198f, receiver)
        }
    }

    /** 眼睛先追目标，颈部和躯干随后跟进。耳部各自有阻尼，步幅只跟随实际位移。 */
    fun pose(index: Int, model: PixelCharacter, now: Long, working: Boolean, reduced: Boolean): StackPose {
        val a = actors[index]
        a.mode = Locomotion.of(model.id)
        val grounded = a.mode == Locomotion.GROUND
        if (reduced) return StackPose(yaw = a.turn, mood = "still")
        val chasing = catcher == index
        val reach = if (chasing) (1f - hypot(a.x - ballX, a.y - ballY) / 85f).coerceIn(0f, 1f) else 0f
        val action = when {
            !grounded && a.pop > 0f -> a.mode.clip
            a.tap > 0f && a.wave != 0 -> "idle"
            a.tap > 0f -> if (a.tapSide == 0) "laugh" else "shy"
            a.hit && a.pop > 0f -> "clap"
            working -> "thinking"
            chasing || a.pace > 0.55f -> "idle"
            else -> a.action
        }
        a.track.feeling = members[index].mind.feeling(now)
        val base = a.track.sample(model, action, now, offsetMs = index * 437L, context = MotionContext.PLAYROOM)
        // 追球时用速度驱动翼展、龙颈和鳍，避免在空中交替迈步。
        val stride = if (grounded) sin(a.travel) * a.pace else 0f
        val cruise = if (grounded) 0f else a.pace
        val cubes = model.id.startsWith("head_")
        val tuck = if (grounded) sin(a.land * PI.toFloat()) * 0.82f + abs(stride) * 0.13f else 0f
        val tap = a.tap * a.tap
        val gaze = if (a.tap > 0f) a.tapSide.toFloat() else a.focus
        val jump = a.jump / 22f
        val hello = (1f - cos(a.tap * 2f * PI.toFloat())) * 2.5f
        val lift = reach * (2.7f + 1.5f * a.focusY) + jump * 1.4f
        return base.copy(
            stride = stride, stepLift = if (grounded) cos(a.travel) * a.pace else 0f, airborne = max(jump, base.airborne),
            neck = a.neck, reach = maxOf(reach, base.reach, 0.48f * cruise), compress = if (grounded) max(tuck, base.compress) else 0f,
            excitement = max(base.excitement, cruise * 0.66f),
            earLeft = a.earLeft, earRight = a.earRight,
            earLag = (a.earLeft - a.earRight) * 0.5f + base.earLag,
            yaw = a.turn + base.yaw * 0.38f,
            pitch = base.pitch - a.focusY * 0.13f,
            gazeX = (gaze + base.gazeX * 0.24f).coerceIn(-1f, 1f),
            gazeZ = a.focusY + tap * 0.45f,
            roll = base.roll * 0.6f + stride * 0.08f + cruise * a.turn * 0.18f + a.tapSide * tap * 0.22f,
            blink = base.blink || a.land > 0.78f || a.tap in 0.70f..0.89f,
            pawL = base.pawL + lift + max(0f, stride) * 1.7f + if (a.wave < 0) hello else 0f,
            pawR = base.pawR + lift + max(0f, -stride) * 1.7f + if (a.wave > 0) hello else 0f,
            pawIn = base.pawIn + reach * 1.6f,
            squash = if (grounded) (base.squash - tuck * 0.15f + jump * 0.08f).coerceIn(0.79f, 1.15f) else 1f,
            bobY = base.bobY * 0.56f + tuck * 2.4f - abs(stride) * if (cubes) 6f else 1.4f,
            blushBoost = base.blushBoost || a.tap > 0f,
            badge = null, fxMark = null,
        )
    }

    private fun tick(dt: Float) {
        flash = (flash - dt * 2.2f).coerceAtLeast(0f)
        if (flight > 0f) {
            val step = minOf(flight, dt)
            ballX += dx * step
            ballY += dy * step
            flight -= step
        }
        if (intermission == 0f && (height > 0f || vz != 0f)) {
            height += vz * dt - 390f * dt * dt
            vz -= 780f * dt
            if (height <= 0f) {
                height = 0f
                vz = if (vz < -65f) -vz * 0.37f else 0f
            }
        }
        for ((i, a) in actors.withIndex()) {
            val airborne = a.mode == Locomotion.GROUND && a.pop > 0f
            a.oldX = a.x
            a.oldY = a.y
            val rate = if (a.mode == Locomotion.GROUND) 2.15f else 1000f / PixelStack.clipDurationMs(a.mode.clip)
            a.pop = max(0f, a.pop - dt * rate)
            a.tap = max(0f, a.tap - dt * 1.45f)
            a.land = max(0f, a.land - dt * 4.2f)
            if (airborne && a.pop == 0f) {
                a.land = 1f
                a.leftSpeed += 7f
                a.rightSpeed -= 8f
            }
            val chase = i == catcher
            val ex = (if (chase) toX else a.tx) - a.x
            val ey = (if (chase) toY else a.ty) - a.y
            val speed = if (chase) 186f else 71f + i * 6f
            val gain = min(5f, speed / max(1f, hypot(ex, ey)))
            a.vx += (ex * gain - a.vx) * (10f * dt)
            a.vy += (ey * gain - a.vy) * (10f * dt)
            val target = when {
                catcher >= 0 -> ballX
                a.partner >= 0 -> actors[a.partner].x
                else -> a.tx
            }
            a.focus += (((target - a.x) / 64f).coerceIn(-1f, 1f) - a.focus) * 13f * dt
            val turn = if (abs(a.vx) > 20f) a.vx.coerceIn(-70f, 70f) / 86f else a.focus * 0.48f
            val vertical = if (catcher >= 0) (a.y - 40f - ballY + height) / 48f else 0f
            a.focusY += (vertical.coerceIn(-1f, 1f) - a.focusY) * dt * 14f
            a.neck += (a.focus * 0.32f - a.neck) * dt * 8f
            val lag = (turn - a.turn) * 0.35f
            a.turn += (turn - a.turn) * dt * 5f
            a.leftSpeed -= ((a.earLeft + lag) * 190f + a.leftSpeed * 10f) * dt
            a.rightSpeed -= ((a.earRight + lag) * 165f + a.rightSpeed * 9f) * dt
            a.earLeft += a.leftSpeed * dt
            a.earRight += a.rightSpeed * dt
            a.x += a.vx * dt
            a.y += a.vy * dt
        }
        // 地面碰撞为椭圆。追球者有优先权，其余角色让路；用实际位移驱动步态。
        repeat(3) {
            for (i in actors.indices) for (j in 0 until i) {
                val a = actors[i]
                val b = actors[j]
                val x = a.x - b.x
                val y = (a.y - b.y) * 1.45f
                val d = hypot(x, y)
                if (d >= 68f) continue
                val share = if (i == catcher) 0.12f else if (j == catcher) 0.88f else 0.5f
                val pushX = if (d < 0.001f) 68f else x * (68f - d) / d
                val pushY = y * (68f - d) / max(0.001f, d) / 1.45f
                a.x += pushX * share
                a.y += pushY * share
                b.x -= pushX * (1f - share)
                b.y -= pushY * (1f - share)
            }
            for (a in actors) {
                val scale = edgeScale(a.x,a.y)
                a.x = (CX + (a.x - CX) / scale).coerceIn(MIN_X, MAX_X)
                a.y = (CY + (a.y - CY) / scale).coerceIn(BACK, FRONT)
            }
        }
        for (a in actors) {
            val distance = hypot(a.x - a.oldX, a.y - a.oldY)
            a.travel += distance * 0.14f
            a.pace += (min(1f, distance / (85f * dt)) - a.pace) * dt * 9f
        }
        val receiver = actors.getOrNull(catcher) ?: return
        if (intermission > 0f || (flight <= 0f && height < 17f && hypot(receiver.x - ballX, receiver.y - ballY) < 33f)) {
            if (intermission == 0f) {
                receiver.hit = true
                receiver.pop = 1f
                passes++
                sparkle(ballX, ballY - 18f)
            }
            intermission += dt
            // 将球收拢到身前，跟随接球者的实际高度。接住后暂停自由落体。
            val gather = min(1f, intermission / 0.125f)
            ballX += (receiver.x + receiver.turn * 13f - ballX) * gather
            ballY += (receiver.y + 1f - ballY) * gather
            height += (receiver.jump + receiver.size * 0.21f - height) * gather
            vz = 0f
            if (intermission > 0.29f) {
                if (remaining > 0) {
                    remaining--
                    val next = (catcher + 1) % actors.size
                    val target = actors[next]
                    val side = if (receiver.x < 192f) 1 else -1
                    val tx = if (actors.size == 1) 192f + side * 112 else target.x + side * 36f
                    launch(tx, if (rally++ % 2 == 0) 130f else 199f, next)
                } else {
                    catcher = -1
                    intermission = 0f
                }
            }
        }
    }
}
