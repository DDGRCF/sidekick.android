package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.i18n.tr
import android.app.Person
import android.graphics.Bitmap
import android.graphics.Canvas
import android.content.Context
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.ui.ToolVisuals
import android.graphics.drawable.Icon
import java.util.concurrent.ConcurrentHashMap

internal fun Map<String, String>.notificationHost(id: String): String =
    if (size > 1) get(id).orEmpty() else ""

internal fun String.notificationTitle(tool: String, fallback: String): String {
    val title = trim().lineSequence().first().trimEnd()
    if (tool.isBlank()) return title.take(100).ifBlank { fallback }
    // Only strip a complete agent field. Keep subjects such as “Codex 登录失败”.
    val prefix = title.substringBefore('·').trim()
    val matches = NotificationVisuals.normalizedToolKey(prefix) == NotificationVisuals.normalizedToolKey(tool)
    val topic = if (matches) title.substringAfter('·', "").trim() else title
    return topic.take(100).ifBlank { fallback }
}

internal fun eventTitle(status: String, session: String, tool: String, preview: Boolean): String {
    if (!preview) return status
    val topic = session.notificationTitle(tool, "")
    return if (topic.isBlank() || topic == status) status else "$status · $topic"
}

internal object NotificationVisuals {
    const val COLOR_TURN_EMERALD = 0xFF10B981.toInt()
    const val COLOR_APPROVAL_AMBER = 0xFFF59E0B.toInt()
    const val COLOR_INPUT_INDIGO = 0xFF6366F1.toInt()
    const val COLOR_ERROR_CORAL = 0xFFEF4444.toInt()
    const val COLOR_WORKING_JADE = 0xFF08775E.toInt()
    const val COLOR_NEUTRAL_SLATE = 0xFF475569.toInt()

    private val avatarCache = ConcurrentHashMap<String, Bitmap>()

    fun normalizedToolKey(tool: String): String = when (tool.trim().lowercase()) {
        "agy", "antigravity" -> "antigravity"
        "claude", "claude-code" -> "claude"
        "codex" -> "codex"
        "pi" -> "pi"
        "omp" -> "omp"
        "devin" -> "devin"
        "grok" -> "grok"
        "opencode" -> "opencode"
        else -> tool.trim().lowercase().ifBlank { "agent" }
    }

    fun displayToolName(tool: String): String = when (normalizedToolKey(tool)) {
        "antigravity" -> "Antigravity"
        "claude" -> "Claude"
        "codex" -> "Codex"
        "pi" -> "Pi"
        "omp" -> "OMP"
        "devin" -> "Devin"
        "grok" -> "Grok"
        "opencode" -> "OpenCode"
        else -> tool.trim().replaceFirstChar { it.uppercaseChar() }.ifBlank { "Agent" }
    }

    // 系统会裁切通知头像，保留圆形安全边距和固定浅底，保证单色图标在深浅主题都清晰。
    internal fun agentAvatarBitmap(context: Context, tool: String): Bitmap {
        val key = normalizedToolKey(tool)
        val resource = ToolVisuals.brandResource(key)
        return avatarCache.computeIfAbsent(if (resource == null) "agent" else key) {
            val size = 128
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawCircle(64f, 64f, 64f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5F6F8.toInt() })
            val mark = requireNotNull(context.getDrawable(resource ?: R.drawable.ic_stat_sidekick)).mutate()
            val tint = ToolVisuals.iconTint(it, isDark = false)
            if (tint != Color.Unspecified) mark.setTint(tint.toArgb())
            mark.setBounds(20, 20, size - 20, size - 20)
            mark.draw(canvas)
            bitmap
        }
    }

    fun agentIcon(context: Context, tool: String): Icon = Icon.createWithBitmap(agentAvatarBitmap(context, tool))

    fun agentPerson(context: Context, tool: String, name: String = displayToolName(tool)): Person = Person.Builder()
        .setName(name)
        .setIcon(agentIcon(context, tool))
        .build()

    fun userPerson(): Person = Person.Builder()
        .setName(tr(R.string.docklet_me))
        .build()

    fun repoNameFromCwd(cwd: String): String {
        val clean = cwd.trim().trimEnd('/', '\\')
        if (clean.isEmpty()) return ""
        val idx = maxOf(clean.lastIndexOf('/'), clean.lastIndexOf('\\'))
        return if (idx >= 0) clean.substring(idx + 1) else clean
    }

    fun formatDurationCompact(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        if (totalSec <= 0L) return ""
        return when {
            totalSec < 60L -> tr(R.string.docklet_elapsed_s, totalSec)
            totalSec < 3600L -> {
                val m = totalSec / 60L
                val s = totalSec % 60L
                if (s > 0L) tr(R.string.docklet_elapsed_m_s, m, s) else tr(R.string.docklet_elapsed_m, m)
            }
            else -> {
                val h = totalSec / 3600L
                val m = (totalSec % 3600L) / 60L
                if (m > 0L) tr(R.string.docklet_elapsed_h_m, h, m) else tr(R.string.docklet_elapsed_h, h)
            }
        }
    }

    fun formatNotificationSubText(bridgeName: String, cwd: String, extra: String = ""): String {
        return listOf(bridgeName.trim(), repoNameFromCwd(cwd), extra.trim())
            .filter { it.isNotEmpty() }.distinct()
            .joinToString(" · ")
    }
}
