package dev.ddgrcf.sidekick.motion

internal object JvmPlatform {
    private val local = ThreadLocal.withInitial { SculptCanvas.Buffer() }
    fun buffer(): SculptCanvas.Buffer = local.get()!!
    fun table(): String = checkNotNull(BotMotion::class.java.getResourceAsStream("/docklet/bot_motion.json"))
        .bufferedReader().use { it.readText() }
}
