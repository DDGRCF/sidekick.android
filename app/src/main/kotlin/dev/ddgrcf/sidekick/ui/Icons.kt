package dev.ddgrcf.sidekick.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.R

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
        return if (tool.trim().equals("omp", ignoreCase = true)) OmpIcon else TerminalIcon
    }

    fun iconTint(tool: String, isDark: Boolean): Color = when (tool.trim().lowercase()) {
        "codex", "devin", "claude" -> Color.Unspecified
        "openai", "opencode", "grok", "pi" -> if (isDark) Color(0xFFF2F3F5) else Color(0xFF161719)
        else -> color(tool, isDark)
    }

    fun label(tool: String): String = when (tool.trim().lowercase()) {
        "antigravity" -> "agy"
        "shell" -> "终端"
        else -> tool
    }
}

private fun strokedAgentIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            fillAlpha = 1f,
            stroke = SolidColor(Color.Black),
            strokeAlpha = 1f,
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            strokeLineMiter = 4f,
            pathFillType = PathFillType.NonZero,
            pathBuilder = block,
        )
    }.build()

private val OmpIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickOmp") {
        // Outer circle (cx=12, cy=12, r=9)
        moveTo(21f, 12f)
        arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 3f, 12f)
        arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 21f, 12f)
        close()
        // Inner pi glyph
        moveTo(8f, 9f)
        lineTo(16f, 9f)
        moveTo(10f, 9f)
        lineTo(10f, 16f)
        moveTo(14f, 9f)
        lineTo(14f, 14.8f)
        quadTo(14f, 16f, 15.5f, 16f)
    }
}
