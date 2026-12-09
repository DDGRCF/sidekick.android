package dev.ddgrcf.sidekick.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object ToolVisuals {
    fun color(tool: String): Color = color(tool, isDark = true)

    fun color(tool: String, isDark: Boolean): Color = when (tool.lowercase()) {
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

    fun icon(tool: String): ImageVector = when (tool.lowercase()) {
        "codex" -> CodexIcon
        "claude" -> ClaudeIcon
        "pi" -> PiIcon
        "omp" -> OmpIcon
        "devin" -> DevinIcon
        "antigravity", "agy" -> AntigravityIcon
        "grok" -> GrokIcon
        "opencode" -> OpenCodeIcon
        else -> Icons.Rounded.Terminal
    }

    fun label(tool: String): String = when (tool.lowercase()) {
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

private val CodexIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickCodex") {
        // Outer circle (cx=12, cy=12, r=9)
        moveTo(21f, 12f)
        arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 3f, 12f)
        arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 21f, 12f)
        close()
        // < > chevrons
        moveTo(9.5f, 9.5f)
        lineTo(7f, 12f)
        lineTo(9.5f, 14.5f)
        moveTo(14.5f, 9.5f)
        lineTo(17f, 12f)
        lineTo(14.5f, 14.5f)
    }
}

private val ClaudeIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickClaude") {
        // 6-ray sunburst
        moveTo(12f, 3f)
        lineTo(12f, 7f)
        moveTo(12f, 17f)
        lineTo(12f, 21f)
        moveTo(4.9f, 6.5f)
        lineTo(8.4f, 8.5f)
        moveTo(15.6f, 15.5f)
        lineTo(19.1f, 17.5f)
        moveTo(19.1f, 6.5f)
        lineTo(15.6f, 8.5f)
        moveTo(8.4f, 15.5f)
        lineTo(4.9f, 17.5f)
    }
}

private val PiIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickPi") {
        moveTo(5f, 7f)
        lineTo(19f, 7f)
        moveTo(9f, 7f)
        lineTo(9f, 17f)
        moveTo(15f, 7f)
        lineTo(15f, 15f)
        quadTo(15f, 17f, 17f, 17f)
    }
}

private val DevinIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickDevin") {
        // Rounded rect x=4..20, y=5..19, r=3
        moveTo(7f, 5f)
        lineTo(17f, 5f)
        quadTo(20f, 5f, 20f, 8f)
        lineTo(20f, 16f)
        quadTo(20f, 19f, 17f, 19f)
        lineTo(7f, 19f)
        quadTo(4f, 19f, 4f, 16f)
        lineTo(4f, 8f)
        quadTo(4f, 5f, 7f, 5f)
        close()
        // >_
        moveTo(8f, 10f)
        lineTo(10.5f, 12f)
        lineTo(8f, 14f)
        moveTo(13f, 14f)
        lineTo(16f, 14f)
    }
}

private val AntigravityIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickAntigravity") {
        moveTo(12f, 4f)
        lineTo(19f, 19f)
        lineTo(12f, 16f)
        lineTo(5f, 19f)
        close()
    }
}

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

private val GrokIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickGrok") {
        // Core ring (cx=12, cy=12, r=7.5)
        moveTo(19.5f, 12f)
        arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 4.5f, 12f)
        arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 19.5f, 12f)
        close()
        // Slashed orbit bar
        moveTo(5.5f, 18.5f)
        lineTo(18.5f, 5.5f)
    }
}

private val OpenCodeIcon: ImageVector by lazy {
    strokedAgentIcon("SidekickOpenCode") {
        // Bracketed terminal prompt inside a rounded square.
        moveTo(7f, 5f)
        lineTo(17f, 5f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 19f, 7f)
        lineTo(19f, 17f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 17f, 19f)
        lineTo(7f, 19f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 5f, 17f)
        lineTo(5f, 7f)
        arcTo(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 7f, 5f)
        close()
        // Chevron
        moveTo(9f, 9.5f)
        lineTo(11.5f, 12f)
        lineTo(9f, 14.5f)
        // Cursor line
        moveTo(13f, 15f)
        lineTo(16f, 15f)
    }
}
