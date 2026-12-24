package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.vm.MediaKind

object ToolVisuals {
    fun color(tool: String): Color = color(tool, isDark = true)

    fun color(tool: String, isDark: Boolean): Color = when (tool.trim().lowercase()) {
        "codex" -> if (isDark) Color(0xFF10A37F) else Color(0xFF047857)
        "claude" -> if (isDark) Color(0xFFD97757) else Color(0xFFC25E3D)
        "pi" -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        "omp" -> if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
        "devin" -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
        "antigravity", "agy" -> if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
        "grok" -> if (isDark) Color(0xFFF59E0B) else Color(0xFFB45309)
        "opencode" -> if (isDark) Color(0xFFE5E7EB) else Color(0xFF111827)
        "shell" -> if (isDark) Color(0xFF3FB950) else Color(0xFF15803D)
        else -> if (isDark) Color(0xFF8B949E) else Color(0xFF475569)
    }

    internal fun brandResource(tool: String): Int? = when (tool.trim().lowercase()) {
        "codex" -> R.drawable.ic_agent_codex
        "openai" -> R.drawable.ic_agent_openai
        "claude" -> R.drawable.ic_agent_claude
        "pi" -> R.drawable.ic_agent_pi
        "omp" -> R.drawable.ic_agent_omp
        "devin" -> R.drawable.ic_agent_devin
        "antigravity", "agy" -> R.drawable.ic_agent_antigravity
        "grok" -> R.drawable.ic_agent_grok
        "opencode" -> R.drawable.ic_agent_opencode
        else -> null
    }

    @Composable
    fun icon(tool: String): ImageVector {
        val resource = brandResource(tool)
        if (resource != null) return ImageVector.vectorResource(resource)
        return TerminalIcon
    }

    fun iconTint(tool: String, isDark: Boolean): Color = when (tool.trim().lowercase()) {
        "codex", "devin", "claude" -> Color.Unspecified
        "openai", "opencode", "grok", "pi" -> if (isDark) Color(0xFFF2F3F5) else Color(0xFF161719)
        else -> color(tool, isDark)
    }

    fun label(tool: String): String = when (tool.trim().lowercase()) {
        "antigravity" -> "agy"
        "shell" -> tr(R.string.docklet_terminal)
        else -> tool
    }
}

internal val MediaKind.icon: ImageVector
    get() = when (this) {
        MediaKind.IMAGE -> AttachmentIcons.Image
        MediaKind.VIDEO -> AttachmentIcons.Video
        MediaKind.AUDIO -> AttachmentIcons.Audio
        MediaKind.FILE -> DocumentIcon
    }
