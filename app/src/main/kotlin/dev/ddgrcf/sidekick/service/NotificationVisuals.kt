package dev.ddgrcf.sidekick.service

import android.app.Person
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Icon
import java.util.concurrent.ConcurrentHashMap

internal object NotificationVisuals {
    const val COLOR_TURN_EMERALD = 0xFF10B981.toInt()
    const val COLOR_APPROVAL_AMBER = 0xFFF59E0B.toInt()
    const val COLOR_INPUT_INDIGO = 0xFF6366F1.toInt()
    const val COLOR_ERROR_CORAL = 0xFFEF4444.toInt()
    const val COLOR_WORKING_BLUE = 0xFF2563EB.toInt()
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

    private fun brandStyle(key: String): Triple<Int, Int, String> = when (key) {
        "codex" -> Triple(0xFF10A37F.toInt(), 0xFF047857.toInt(), "CX")
        "claude" -> Triple(0xFFD97757.toInt(), 0xFFB45309.toInt(), "CL")
        "pi" -> Triple(0xFF38BDF8.toInt(), 0xFF0369A1.toInt(), "π")
        "omp" -> Triple(0xFFA78BFA.toInt(), 0xFF6D28D9.toInt(), "Ω")
        "devin" -> Triple(0xFF34D399.toInt(), 0xFF047857.toInt(), "DV")
        "antigravity" -> Triple(0xFF60A5FA.toInt(), 0xFF1D4ED8.toInt(), "AG")
        "grok" -> Triple(0xFFF59E0B.toInt(), 0xFFB45309.toInt(), "GK")
        "opencode" -> Triple(0xFFE5E7EB.toInt(), 0xFF111827.toInt(), "OC")
        else -> {
            val monogram = key.filter { it.isLetterOrDigit() }.take(2).uppercase().ifBlank { "SK" }
            Triple(0xFF64748B.toInt(), 0xFF334155.toInt(), monogram)
        }
    }

    fun agentAvatarBitmap(tool: String): Bitmap {
        val key = normalizedToolKey(tool)
        return avatarCache.computeIfAbsent(key) {
            val size = 128
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val (c1, c2, glyph) = brandStyle(it)
            val r = size / 2f
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), c1, c2, Shader.TileMode.CLAMP)
            }
            canvas.drawCircle(r, r, r - 2f, bgPaint)

            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                color = 0x38FFFFFF
            }
            canvas.drawCircle(r, r, r - 3.5f, ringPaint)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = if (glyph.length == 1) 58f else 44f
            }
            val fm = textPaint.fontMetrics
            val y = r - (fm.ascent + fm.descent) / 2f
            canvas.drawText(glyph, r, y, textPaint)
            bmp
        }
    }

    fun agentIcon(tool: String): Icon = Icon.createWithBitmap(agentAvatarBitmap(tool))

    fun agentPerson(tool: String): Person = Person.Builder()
        .setName(displayToolName(tool))
        .setIcon(agentIcon(tool))
        .build()

    fun userPerson(): Person = Person.Builder()
        .setName("我")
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
            totalSec < 60L -> "耗时 ${totalSec}s"
            totalSec < 3600L -> {
                val m = totalSec / 60L
                val s = totalSec % 60L
                if (s > 0L) "耗时 ${m}m ${s}s" else "耗时 ${m}m"
            }
            else -> {
                val h = totalSec / 3600L
                val m = (totalSec % 3600L) / 60L
                if (m > 0L) "耗时 ${h}h ${m}m" else "耗时 ${h}h"
            }
        }
    }

    fun formatNotificationSubText(bridgeName: String, cwd: String, extra: String = ""): String {
        return listOf(bridgeName.trim(), repoNameFromCwd(cwd), extra.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
    }
}
