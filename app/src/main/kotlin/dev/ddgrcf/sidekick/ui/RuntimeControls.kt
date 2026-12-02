package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.ModelOptionUi
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeModeUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.WorkspaceContextUi
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

fun shortenModelLabel(raw: String): String {
    val t = raw.trim()
    if (t.isEmpty()) return "默认模型"
    return t.substringAfterLast('/').ifBlank { t }
}

private fun isOffThinkingLevel(level: String): Boolean {
    val normalized = level.trim()
    return normalized.isEmpty() ||
        normalized.equals("off", ignoreCase = true) ||
        normalized.equals("none", ignoreCase = true)
}

internal fun thinkingLevelRank(level: String): Int = when (level.trim().lowercase()) {
    "", "off", "none" -> 0
    "minimal" -> 1
    "low" -> 2
    "medium" -> 3
    "high" -> 4
    "xhigh" -> 5
    "max" -> 6
    else -> -1
}

internal fun clampThinkingLevel(current: String, levels: List<String>): String {
    if (levels.isEmpty()) return current
    val trimmed = current.trim()
    levels.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
    val wantRank = thinkingLevelRank(trimmed)
    if (wantRank < 0) return levels.first()
    var upBest: String? = null
    var upRank = Int.MAX_VALUE
    var downBest: String? = null
    var downRank = -1
    for (lvl in levels) {
        val rank = thinkingLevelRank(lvl)
        if (rank < 0) continue
        if (rank >= wantRank && rank < upRank) {
            upBest = lvl
            upRank = rank
        }
        if (rank <= wantRank && rank > downRank) {
            downBest = lvl
            downRank = rank
        }
    }
    return upBest ?: downBest ?: levels.first()
}

internal fun resolveActiveThinkingLevels(config: SessionConfigUi): List<String> {
    val activeModel = config.availableModels.firstOrNull { it.id == config.model }
        ?: config.availableModels.firstOrNull { it.current }
    if (activeModel != null) {
        if (!activeModel.reasoning && activeModel.thinkingLevels.isEmpty()) {
            return emptyList()
        }
        if (activeModel.thinkingLevels.isNotEmpty()) {
            return activeModel.thinkingLevels
        }
    }
    if (config.availableThinkingLevels.isNotEmpty()) {
        return config.availableThinkingLevels
    }
    return listOf("off", "low", "medium", "high")
}

internal fun aiPrismSpectrumColors(isDark: Boolean): List<Color> = if (isDark) {
    listOf(
        Color(0xFF5EEAD4), // Aqua mist
        Color(0xFF38BDF8), // Glacier cyan
        Color(0xFF4F8BFF), // Electric sapphire
        Color(0xFFFDBA74), // Champagne gold
        Color(0xFFFB7185), // Solar rose plasma
    )
} else {
    listOf(
        Color(0xFF0D9488),
        Color(0xFF0284C7),
        Color(0xFF2563EB),
        Color(0xFFEA580C),
        Color(0xFFE11D48),
    )
}

internal fun thinkingEffortFraction(level: String, levels: List<String>): Float {
    val trimmed = level.trim()
    if (isOffThinkingLevel(trimmed)) return 0f
    val active = levels.filterNot { isOffThinkingLevel(it) }
    val activeIdx = active.indexOfFirst { it.equals(trimmed, ignoreCase = true) }
    if (activeIdx >= 0) {
        return if (active.size <= 1) {
            0.5f
        } else {
            (activeIdx.toFloat() / (active.size - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    return when (trimmed.lowercase()) {
        "minimal" -> 0.1f
        "low" -> 0.25f
        "medium" -> 0.5f
        "high" -> 0.8f
        "xhigh", "max" -> 1f
        else -> 0.5f
    }
}

internal fun sampleAiPrismSpectrum(fraction: Float, isDark: Boolean): Color {
    val stops = aiPrismSpectrumColors(isDark)
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped <= 0f) return stops.first()
    if (clamped >= 1f) return stops.last()
    val scaled = clamped * (stops.size - 1)
    val index = scaled.toInt().coerceIn(0, stops.size - 2)
    return lerp(stops[index], stops[index + 1], scaled - index)
}

internal fun thinkingEffortAccentColor(
    level: String,
    levels: List<String>,
    isDark: Boolean,
): Color {
    if (isOffThinkingLevel(level)) return Color(0xFF64748B)
    return sampleAiPrismSpectrum(thinkingEffortFraction(level, levels), isDark)
}

@Composable
fun ComposerConfigIcon(
    config: SessionConfigUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val availableThinkingLevels = remember(config.availableThinkingLevels, config.model, config.availableModels) {
        resolveActiveThinkingLevels(config)
    }
    val rawThinking = config.thinkingLevel.trim()
    val thinking = remember(rawThinking, availableThinkingLevels) {
        if (rawThinking.isEmpty()) "" else clampThinkingLevel(rawThinking, availableThinkingLevels)
    }
    val isThinkingActive = !isOffThinkingLevel(thinking) && availableThinkingLevels.isNotEmpty()
    val isDark = SidekickThemeExtras.colors.isDark
    val thinkingAccent by animateColorAsState(
        targetValue = thinkingEffortAccentColor(thinking, availableThinkingLevels, isDark),
        label = "composerConfigIconAccent",
    )
    val nonDefaultMode = config.runtimeMode != RuntimeModeUi.APPROVAL_REQUIRED &&
        config.runtimeMode != RuntimeModeUi.UNSPECIFIED
    IconButton(
        onClick = onClick,
        modifier = modifier.testTag("composer_config_pill"),
    ) {
        Icon(
            imageVector = Icons.Rounded.Psychology,
            contentDescription = "模型与思考设置",
            tint = when {
                isThinkingActive -> thinkingAccent
                nonDefaultMode -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
fun ThinkingEffortSlider(
    levels: List<String>,
    selectedLevel: String,
    onSelectLevel: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (levels.isEmpty()) return
    val isDark = SidekickThemeExtras.colors.isDark
    val hairlineColor = SidekickThemeExtras.colors.hairline
    val spectrumColors = remember(isDark) { aiPrismSpectrumColors(isDark) }
    val haptic = LocalHapticFeedback.current
    val maxIdx = (levels.size - 1).coerceAtLeast(0)

    val effectiveSelected = remember(levels, selectedLevel) {
        clampThinkingLevel(selectedLevel, levels)
    }
    val selectedIdx = remember(levels, effectiveSelected) {
        levels.indexOfFirst { it.equals(effectiveSelected.trim(), ignoreCase = true) }
            .let { if (it >= 0) it else 0 }
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var optimisticIdx by remember { mutableIntStateOf(selectedIdx) }
    var lastHapticIdx by remember { mutableIntStateOf(selectedIdx) }

    LaunchedEffect(levels, selectedIdx) {
        if (!isDragging) {
            optimisticIdx = selectedIdx
            lastHapticIdx = selectedIdx
        }
    }

    val currentLevels by rememberUpdatedState(levels)
    val currentOnSelectLevel by rememberUpdatedState(onSelectLevel)

    val committedFraction = when {
        levels.size == 1 -> if (isOffThinkingLevel(levels.first())) 0f else 1f
        maxIdx == 0 -> 0f
        else -> optimisticIdx.coerceIn(0, maxIdx).toFloat() / maxIdx.toFloat()
    }
    val targetFraction = if (isDragging) dragFraction else committedFraction
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (isDragging) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 560f)
        },
        label = "thinkingEffortFraction",
    )

    val liveIdx = if (isDragging) {
        if (levels.size <= 1) 0 else (dragFraction * maxIdx).roundToInt().coerceIn(0, maxIdx)
    } else {
        optimisticIdx.coerceIn(0, maxIdx)
    }
    val liveLevel = levels[liveIdx]
    val liveIsOff = isOffThinkingLevel(liveLevel)
    val liveAccent by animateColorAsState(
        targetValue = thinkingEffortAccentColor(liveLevel, levels, isDark),
        label = "thinkingLiveAccent",
    )

    val shimmerTransition = rememberInfiniteTransition(label = "aiPrismAurora")
    val shimmerPhase by shimmerTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerPhase",
    )
    val auraBreath by shimmerTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "auraBreath",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "思考强度",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                modifier = Modifier
                    .semantics(mergeDescendants = true) {}
                    .testTag("settings_sheet_thinking_badge"),
                shape = RoundedCornerShape(999.dp),
                color = liveAccent.copy(alpha = if (liveIsOff) 0.10f else 0.18f),
                border = BorderStroke(
                    width = 0.85.dp,
                    color = liveAccent.copy(alpha = if (liveIsOff) 0.28f else 0.65f),
                ),
            ) {
                Text(
                    text = liveLevel,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = liveAccent,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("settings_sheet_thinking_slider")
                .semantics {
                    if (maxIdx > 0) {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = optimisticIdx.coerceIn(0, maxIdx).toFloat(),
                            range = 0f..maxIdx.toFloat(),
                            steps = (levels.size - 2).coerceAtLeast(0),
                        )
                        setProgress { value ->
                            val idx = value.roundToInt().coerceIn(0, maxIdx)
                            optimisticIdx = idx
                            onSelectLevel(levels[idx])
                            true
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val lvls = currentLevels
                        if (lvls.isEmpty()) return@awaitEachGesture
                        val localMaxIdx = (lvls.size - 1).coerceAtLeast(0)
                        val thumbW = 30.dp.toPx()
                        val trackLeft = thumbW / 2f
                        val trackRight = (size.width.toFloat() - thumbW / 2f).coerceAtLeast(trackLeft + 1f)
                        val usableW = (trackRight - trackLeft).coerceAtLeast(1f)
                        fun xToF(x: Float): Float = ((x - trackLeft) / usableW).coerceIn(0f, 1f)
                        fun fToIdx(f: Float): Int =
                            if (localMaxIdx <= 0) 0 else (f * localMaxIdx).roundToInt().coerceIn(0, localMaxIdx)

                        down.consume()
                        var latestFraction = xToF(down.position.x)
                        isDragging = true
                        dragFraction = latestFraction
                        val startIdx = fToIdx(latestFraction)
                        if (startIdx != lastHapticIdx) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lastHapticIdx = startIdx
                        }

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            latestFraction = xToF(change.position.x)
                            dragFraction = latestFraction
                            val nearest = fToIdx(latestFraction)
                            if (nearest != lastHapticIdx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                lastHapticIdx = nearest
                            }
                        }

                        val finalIdx = fToIdx(latestFraction)
                        optimisticIdx = finalIdx
                        lastHapticIdx = finalIdx
                        dragFraction = if (localMaxIdx <= 0) 0f else finalIdx.toFloat() / localMaxIdx.toFloat()
                        isDragging = false
                        currentOnSelectLevel(lvls[finalIdx])
                    }
                },
        ) {
            val grooveBg = if (isDark) Color(0xFF0A0D14) else Color(0xFFE2E8F0)
            val thumbCore = if (isDark) Color(0xFF0F1522) else Color.White
            val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

            Canvas(modifier = Modifier.fillMaxSize()) {
                val thumbW = 30.dp.toPx()
                val thumbH = 28.dp.toPx()
                val trackH = 16.dp.toPx()
                val trackPad = 7.dp.toPx()
                val trackLeft = thumbW / 2f
                val trackRight = (size.width - thumbW / 2f).coerceAtLeast(trackLeft + 1f)
                val usableW = (trackRight - trackLeft).coerceAtLeast(1f)
                val centerY = size.height / 2f
                val thumbCx = trackLeft + usableW * animatedFraction

                val barLeft = trackLeft - trackPad
                val barRight = trackRight + trackPad
                val barW = (barRight - barLeft).coerceAtLeast(1f)
                val barTop = centerY - trackH / 2f
                val barRadius = CornerRadius(trackH / 2f, trackH / 2f)

                val fullSpectrumBrush = Brush.horizontalGradient(
                    colors = spectrumColors,
                    startX = barLeft,
                    endX = barRight,
                )

                // Recessed obsidian groove + faint ambient prism underlay
                drawRoundRect(
                    color = grooveBg,
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                )
                drawRoundRect(
                    brush = fullSpectrumBrush,
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                    alpha = 0.12f,
                )
                drawRoundRect(
                    color = hairlineColor,
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                    style = Stroke(width = 1.dp.toPx()),
                )

                // 3-layer OLED luminous bloom + prism energy strip + gliding shimmer
                if (!liveIsOff && thumbCx > barLeft + 2.dp.toPx()) {
                    val effortIntensity = (0.55f + 0.45f * animatedFraction) * auraBreath
                    val activeRight = (thumbCx + 2.dp.toPx()).coerceAtMost(barRight)
                    val activeW = (activeRight - barLeft).coerceAtLeast(1f)

                    val bloomSpecs = if (isDark) {
                        listOf(
                            3.dp.toPx() to (0.24f * effortIntensity),
                            7.dp.toPx() to (0.12f * effortIntensity),
                            12.dp.toPx() to (0.05f * effortIntensity),
                        )
                    } else {
                        listOf(
                            3.dp.toPx() to (0.14f * effortIntensity),
                            6.dp.toPx() to (0.06f * effortIntensity),
                        )
                    }
                    for ((pad, alpha) in bloomSpecs) {
                        val glowH = trackH + pad * 2f
                        drawRoundRect(
                            brush = fullSpectrumBrush,
                            topLeft = Offset((barLeft - pad * 0.4f).coerceAtLeast(0f), centerY - glowH / 2f),
                            size = Size(activeW + pad * 0.8f, glowH),
                            cornerRadius = CornerRadius(glowH / 2f, glowH / 2f),
                            alpha = alpha.coerceIn(0f, 0.35f),
                        )
                    }

                    clipRect(left = barLeft, top = barTop, right = thumbCx, bottom = barTop + trackH) {
                        drawRoundRect(
                            brush = fullSpectrumBrush,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barW, trackH),
                            cornerRadius = barRadius,
                        )
                        val shimmerW = (barW * 0.34f).coerceAtLeast(48.dp.toPx())
                        val shimmerCenter = barLeft + barW * shimmerPhase
                        val shimmerBrush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = 0.38f),
                                Color.Transparent,
                            ),
                            startX = shimmerCenter - shimmerW / 2f,
                            endX = shimmerCenter + shimmerW / 2f,
                        )
                        drawRoundRect(
                            brush = shimmerBrush,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barW, trackH),
                            cornerRadius = barRadius,
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.45f),
                            start = Offset(barLeft + trackH * 0.45f, barTop + 2.dp.toPx()),
                            end = Offset((thumbCx - 2.dp.toPx()).coerceAtLeast(barLeft + trackH * 0.45f), barTop + 2.dp.toPx()),
                            strokeWidth = 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Luminous detent ticks along track
                val tickH = 6.dp.toPx()
                val tickW = 2.dp.toPx()
                for (i in levels.indices) {
                    val f = if (maxIdx == 0) 0f else i.toFloat() / maxIdx.toFloat()
                    val tx = trackLeft + usableW * f
                    val onActiveSide = !liveIsOff && tx <= thumbCx
                    drawRoundRect(
                        color = if (onActiveSide) Color.White.copy(alpha = 0.82f) else onSurfaceVariant.copy(alpha = 0.45f),
                        topLeft = Offset(tx - tickW / 2f, centerY - tickH / 2f),
                        size = Size(tickW, tickH),
                        cornerRadius = CornerRadius(tickW / 2f, tickW / 2f),
                    )
                }

                // Radial luminous halo behind knob when active
                if (!liveIsOff) {
                    val haloRadius = thumbW * 0.95f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                liveAccent.copy(alpha = if (isDark) 0.42f else 0.24f),
                                liveAccent.copy(alpha = 0f),
                            ),
                            center = Offset(thumbCx, centerY),
                            radius = haloRadius,
                        ),
                        radius = haloRadius,
                        center = Offset(thumbCx, centerY),
                    )
                }

                // Obsidian-crystal lever knob with luminous rim and white-hot light filament
                val knobLeft = thumbCx - thumbW / 2f
                val knobTop = centerY - thumbH / 2f
                val knobRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (isDark) 0.42f else 0.16f),
                    topLeft = Offset(knobLeft, knobTop + 1.5.dp.toPx()),
                    size = Size(thumbW, thumbH),
                    cornerRadius = knobRadius,
                )
                drawRoundRect(
                    color = thumbCore,
                    topLeft = Offset(knobLeft, knobTop),
                    size = Size(thumbW, thumbH),
                    cornerRadius = knobRadius,
                )
                drawRoundRect(
                    color = liveAccent,
                    topLeft = Offset(knobLeft, knobTop),
                    size = Size(thumbW, thumbH),
                    cornerRadius = knobRadius,
                    style = Stroke(width = 2.dp.toPx()),
                )

                val filamentHalfH = 5.dp.toPx()
                val filamentColor = if (liveIsOff) {
                    Color(0xFF64748B)
                } else if (isDark) {
                    Color(0xFFF8FAFC)
                } else {
                    liveAccent
                }
                drawLine(
                    color = filamentColor,
                    start = Offset(thumbCx, centerY - filamentHalfH),
                    end = Offset(thumbCx, centerY + filamentHalfH),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_sheet_thinking"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            levels.forEachIndexed { idx, level ->
                val isSelected = idx == liveIdx
                val align = when (idx) {
                    0 -> Alignment.CenterStart
                    levels.lastIndex -> Alignment.CenterEnd
                    else -> Alignment.Center
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            optimisticIdx = idx
                            lastHapticIdx = idx
                            onSelectLevel(level)
                        }
                        .testTag("thinking_level_${level.lowercase()}")
                        .padding(horizontal = 2.dp),
                    contentAlignment = align,
                ) {
                    Text(
                        text = level,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (isSelected) liveAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionSettingsBottomSheet(
    config: SessionConfigUi,
    onSelectModel: (String) -> Unit,
    onSelectThinking: (String) -> Unit,
    onSelectRuntimeMode: (RuntimeModeUi) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    fun isModelSelected(m: ModelOptionUi): Boolean =
        m.id == config.model || (config.model.isBlank() && m.current)

    val filteredModels = remember(config.availableModels, config.model, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            val selected = config.availableModels.filter(::isModelSelected)
            val rest = config.availableModels.filterNot(::isModelSelected)
            selected + rest
        } else {
            config.availableModels
                .withIndex()
                .filter { (_, m) ->
                    m.id.lowercase().contains(q) ||
                        m.name.lowercase().contains(q) ||
                        m.provider.lowercase().contains(q)
                }
                .sortedWith(
                    compareBy<IndexedValue<ModelOptionUi>>(
                        { (_, m) ->
                            val id = m.id.lowercase()
                            val name = m.name.lowercase()
                            val provider = m.provider.lowercase()
                            when {
                                name == q || id == q -> 0
                                name.startsWith(q) || id.startsWith(q) -> 1
                                provider.startsWith(q) -> 2
                                else -> 3
                            }
                        },
                        { (_, m) -> if (isModelSelected(m)) 0 else 1 },
                        { (idx, _) -> idx },
                    ),
                )
                .map { it.value }
        }
    }
    val thinkingLevels = remember(config.availableThinkingLevels, config.model, config.availableModels) {
        resolveActiveThinkingLevels(config)
    }
    val runtimeModes = remember(config.supportedRuntimeModes) {
        if (config.supportedRuntimeModes.isNotEmpty()) {
            config.supportedRuntimeModes
        } else {
            listOf(
                RuntimeModeUi.APPROVAL_REQUIRED,
                RuntimeModeUi.AUTO_ACCEPT_EDITS,
                RuntimeModeUi.AUTO,
                RuntimeModeUi.FULL_ACCESS,
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "模型与思考控制",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (config.isRunning) {
                        Text(
                            text = if (config.supportsMidTurnConfig) {
                                "运行中可实时切换参数"
                            } else {
                                "当前轮次执行中，更改将在下一轮自动生效"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭设置")
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .testTag("session_settings_sheet"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (thinkingLevels.isNotEmpty()) {
                    item(key = "thinking") {
                        ThinkingEffortSlider(
                            levels = thinkingLevels,
                            selectedLevel = config.thinkingLevel,
                            onSelectLevel = onSelectThinking,
                        )
                    }
                }

            if (config.availableModels.isNotEmpty()) {
                item(key = "models-search") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "模型选择 (${filteredModels.size})",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("搜索模型或提供商…") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "清空搜索",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_sheet_model_search"),
                        )
                    }
                }
                if (filteredModels.isEmpty()) {
                    item(key = "models-empty") {
                        Text(
                            text = "未找到匹配模型",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                } else {
                    itemsIndexed(filteredModels, key = { _, m -> "model-${m.id}" }) { idx, m ->
                        val isSelected = isModelSelected(m)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = { onSelectModel(m.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("settings_sheet_model_item"),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                                } else {
                                    Color.Transparent
                                },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = m.name.ifBlank { m.id },
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (m.provider.isNotBlank() || m.id != m.name) {
                                            Text(
                                                text = listOf(m.provider, m.id).filter { it.isNotBlank() }.joinToString(" · "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "当前模型",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (idx < filteredModels.lastIndex) {
                                HairlineDivider()
                            }
                        }
                    }
                }
            }

            item(key = "modes-header") {
                Row(
                    modifier = Modifier.testTag("settings_sheet_modes"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "权限与执行模式",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            val visibleModes = runtimeModes.filter { it != RuntimeModeUi.UNSPECIFIED }
            itemsIndexed(visibleModes, key = { _, m -> "mode-${m.name}" }) { idx, mode ->
                val isSelected = config.runtimeMode == mode
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { onSelectRuntimeMode(mode) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                        } else {
                            Color.Transparent
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选模式",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    if (idx < visibleModes.lastIndex) {
                        HairlineDivider()
                    }
                }
            }
            }
        }
    }
}

@Composable
fun DockedApprovalCard(
    request: RuntimeRequestUi,
    onDecision: (decision: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    val title = request.title.ifBlank { "请求执行工具" }
    var detailExpanded by rememberSaveable(request.requestId) { mutableStateOf(false) }
    val showToolTag = request.toolName.isNotBlank() &&
        !title.contains(request.toolName, ignoreCase = true)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pending_approval_card"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = extras.warning,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (showToolTag) {
                    Text(
                        text = request.toolName,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (request.detail.isNotBlank()) {
                val scrollModifier = if (detailExpanded) {
                    Modifier
                        .heightIn(max = 120.dp)
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .clickable { detailExpanded = !detailExpanded }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = request.detail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (detailExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(scrollModifier),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { onDecision("accept") },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("允许一次", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { onDecision("acceptForSession") },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("本会话允许", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = { onDecision("decline") },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = "拒绝",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

internal data class QuestionHoverPreview(
    val header: String = "",
    val question: String = "",
    val optionIndex: Int? = null,
    val optionLabel: String? = null,
    val optionDescription: String? = null,
    val optionPreview: String? = null,
    val canSelect: Boolean = false,
    val isSelected: Boolean = false,
    val onSelect: (() -> Unit)? = null,
)

@Composable
internal fun QuestionDetailHoverDialog(
    preview: QuestionHoverPreview,
    onDismiss: () -> Unit,
    onCopyCode: (String) -> Unit = {},
) {
    val extras = SidekickThemeExtras.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 540.dp)
                .testTag("question_hover_preview_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, extras.hairline),
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val badgeText = when {
                        preview.optionIndex != null -> "选项 ${preview.optionIndex + 1}"
                        preview.header.isNotBlank() -> preview.header.trim()
                        else -> "问题详情"
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (preview.optionIndex != null && preview.header.isNotBlank()) {
                        Text(
                            text = preview.header.trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }

                SelectionContainer(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!preview.optionLabel.isNullOrBlank()) {
                            Text(
                                text = preview.optionLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (!preview.optionDescription.isNullOrBlank()) {
                            Text(
                                text = preview.optionDescription,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!preview.optionPreview.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.5.dp, extras.hairline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = preview.optionPreview,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 18.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        if (preview.question.isNotBlank()) {
                            if (!preview.optionLabel.isNullOrBlank()) {
                                HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                                Text(
                                    text = "所属提问",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MarkdownContent(
                                md = preview.question,
                                textColor = if (preview.optionLabel.isNullOrBlank()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                onCopyCode = onCopyCode,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                    ) {
                        Text("关闭")
                    }
                    if (preview.canSelect && preview.onSelect != null) {
                        FilledTonalButton(
                            onClick = {
                                preview.onSelect.invoke()
                                onDismiss()
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                        ) {
                            Text(if (preview.isSelected) "已选中" else "选择此项")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DockedUserInputCard(
    request: RuntimeRequestUi,
    onSubmit: (answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    expandSignal: Int = 0,
) {
    val extras = SidekickThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.42f).dp.coerceIn(220.dp, 380.dp)

    var collapsed by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var expandedSheet by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var hoverPreview by remember { mutableStateOf<QuestionHoverPreview?>(null) }

    val selectedMap = remember(request.requestId) { mutableStateMapOf<String, Set<String>>() }
    val customMap = remember(request.requestId) { mutableStateMapOf<String, String>() }
    val answeredCount = request.questions.count { q ->
        !selectedMap[q.id].isNullOrEmpty() || !customMap[q.id].isNullOrBlank()
    }
    val canSubmit = request.questions.isEmpty() || answeredCount > 0
    val hasLongContent = remember(request.questions) {
        request.questions.any { q ->
            q.question.length > 60 || q.options.any { o ->
                o.label.length > 48 || o.description.isNotBlank() || o.preview.isNotBlank()
            }
        }
    }

    LaunchedEffect(expandSignal) {
        if (expandSignal > 0) {
            collapsed = false
        }
    }

    hoverPreview?.let { preview ->
        QuestionDetailHoverDialog(
            preview = preview,
            onDismiss = { hoverPreview = null },
        )
    }

    @Composable
    fun QuestionsListBody(listModifier: Modifier) {
        LazyColumn(
            modifier = listModifier,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(request.questions, key = { it.id }) { q ->
                val chosen = selectedMap[q.id].orEmpty()
                val customText = customMap[q.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (q.header.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        ) {
                            Text(
                                text = q.header.trim(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    hoverPreview = QuestionHoverPreview(
                                        header = q.header,
                                        question = q.question,
                                    )
                                },
                            ),
                    ) {
                        MarkdownContent(
                            md = q.question,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = {},
                        )
                    }
                    q.options.forEachIndexed { optIdx, opt ->
                        val value = opt.id.ifBlank { opt.label }
                        val isPicked = value in chosen
                        val pickOption = {
                            selectedMap[q.id] = if (q.multiSelect) {
                                if (isPicked) chosen - value else chosen + value
                            } else {
                                setOf(value)
                            }
                            if (!q.multiSelect) {
                                customMap.remove(q.id)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("docked_question_option_$optIdx")
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = pickOption,
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        hoverPreview = QuestionHoverPreview(
                                            header = q.header,
                                            question = q.question,
                                            optionIndex = optIdx,
                                            optionLabel = opt.label,
                                            optionDescription = opt.description,
                                            optionPreview = opt.preview,
                                            canSelect = true,
                                            isSelected = isPicked,
                                            onSelect = {
                                                if (!isPicked || !q.multiSelect) {
                                                    pickOption()
                                                }
                                            },
                                        )
                                    },
                                ),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPicked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (isPicked) 1.dp else 0.5.dp,
                                color = if (isPicked) MaterialTheme.colorScheme.primary else extras.hairline,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = when {
                                        q.multiSelect && isPicked -> Icons.Rounded.CheckBox
                                        q.multiSelect -> Icons.Rounded.CheckBoxOutlineBlank
                                        isPicked -> Icons.Rounded.RadioButtonChecked
                                        else -> Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = if (isPicked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (opt.description.isNotBlank()) {
                                        Text(
                                            text = opt.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (opt.preview.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(0.5.dp, extras.hairline),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = opt.preview,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (q.allowCustomAnswer || q.options.isEmpty()) {
                        OutlinedTextField(
                            value = customText,
                            onValueChange = {
                                customMap[q.id] = it
                                if (!q.multiSelect && it.isNotBlank()) {
                                    selectedMap.remove(q.id)
                                }
                            },
                            placeholder = { Text("或输入自定义回答…") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun ActionBar() {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (request.dismissible) {
                TextButton(
                    onClick = { onSubmit(emptyList(), true) },
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                ) {
                    Text("取消")
                }
            }
            if (hasLongContent) {
                Text(
                    text = "长按选项可查看完整内容",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Button(
                enabled = canSubmit,
                onClick = {
                    val answers = request.questions.map { q ->
                        RuntimeAnswerInput(
                            questionId = q.id,
                            selectedValues = selectedMap[q.id].orEmpty().toList(),
                            customText = customMap[q.id].orEmpty(),
                        )
                    }
                    onSubmit(answers, false)
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text("提交回答")
            }
        }
    }

    if (expandedSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { expandedSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                    Text(
                        text = request.title.ifBlank { "等待你的回答" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (request.questions.size > 1) {
                        Text(
                            text = "$answeredCount / ${request.questions.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { expandedSheet = false },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "收起全屏作答")
                    }
                }
                QuestionsListBody(
                    listModifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                )
                ActionBar()
            }
        }
    }

    if (collapsed) {
        Surface(
            onClick = { collapsed = false },
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("pending_user_input_pill"),
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "等待你的选择 · ${request.questions.size} 个问题",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandLess,
                    contentDescription = "展开提问卡片",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pending_user_input_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(16.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                )
                Text(
                    text = request.title.ifBlank { "等待你的回答" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (request.questions.size > 1) {
                    Text(
                        text = "$answeredCount / ${request.questions.size}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { expandedSheet = true },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = "全屏展开作答",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = { collapsed = true },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = "收起提问卡片",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            QuestionsListBody(
                listModifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxListHeight)
                    .testTag("user_input_questions_list"),
            )

            ActionBar()
        }
    }
}

@Composable
fun HeaderWorkspacePill(
    workspaceContext: WorkspaceContextUi?,
    turnStartedMs: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (workspaceContext == null && turnStartedMs == null) return
    val extras = SidekickThemeExtras.colors
    var nowMs by remember(turnStartedMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(turnStartedMs) {
        if (turnStartedMs != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val showGit = workspaceContext != null &&
        (workspaceContext.gitBranch.isNotBlank() || workspaceContext.changedFiles.isNotEmpty() || workspaceContext.cwd.isNotBlank())
    val showNvim = workspaceContext != null && workspaceContext.nvimConnected
    val showTimer = turnStartedMs != null
    if (!showGit && !showNvim && !showTimer) return

    val changedCount = workspaceContext?.changedFiles?.size ?: 0
    val errCount = remember(workspaceContext?.diagnostics) {
        workspaceContext?.diagnostics?.count { it.severity.equals("error", ignoreCase = true) } ?: 0
    }
    val secsText = if (turnStartedMs != null) {
        "${((nowMs - turnStartedMs).coerceAtLeast(0L) / 1000L)}s"
    } else {
        ""
    }
    val branchBase = when {
        workspaceContext == null -> ""
        workspaceContext.gitBranch.isNotBlank() -> workspaceContext.gitBranch
        workspaceContext.cwd.isNotBlank() -> workspaceContext.cwd.substringAfterLast('/')
        showNvim -> workspaceContext.nvimFile.substringAfterLast('/').ifBlank { "Neovim" }
        else -> ""
    }
    val label = buildList {
        if (branchBase.isNotBlank()) add(branchBase)
        if (changedCount > 0) add("$changedCount 改动")
        if (errCount > 0) add("${errCount}错")
        if (secsText.isNotBlank()) add(secsText)
    }.joinToString(" · ").ifBlank { "工作区" }

    val icon = when {
        errCount > 0 -> Icons.Rounded.ErrorOutline
        changedCount > 0 || showGit -> Icons.Rounded.Edit
        showNvim -> Icons.Rounded.Code
        else -> Icons.Rounded.Schedule
    }
    val iconTint = when {
        errCount > 0 -> MaterialTheme.colorScheme.error
        changedCount > 0 -> MaterialTheme.colorScheme.primary
        showNvim -> extras.success
        showTimer && !showGit -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClickLabel = "查看分支改动与 Neovim 上下文", onClick = onClick)
            .testTag("header_workspace_pill"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, extras.hairline),
            modifier = Modifier.widthIn(max = 176.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (errCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showNvim && errCount == 0 && (showGit || changedCount > 0)) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = extras.success,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun SidekickContextBar(
    workspaceContext: WorkspaceContextUi?,
    turnStartedMs: Long?,
    onOpenDiff: () -> Unit,
    onOpenNvim: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (workspaceContext == null && turnStartedMs == null) return
    val extras = SidekickThemeExtras.colors
    var nowMs by remember(turnStartedMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(turnStartedMs) {
        if (turnStartedMs != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val showGit = workspaceContext != null &&
        (workspaceContext.gitBranch.isNotBlank() || workspaceContext.changedFiles.isNotEmpty() || workspaceContext.cwd.isNotBlank())
    val showNvim = workspaceContext != null && workspaceContext.nvimConnected
    val showTimer = turnStartedMs != null
    if (!showGit && !showNvim && !showTimer) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("sidekick_context_bar"),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showGit) {
                val branch = workspaceContext.gitBranch.ifBlank { workspaceContext.cwd.substringAfterLast('/').ifBlank { "workspace" } }
                val count = workspaceContext.changedFiles.size
                val label = if (count > 0) "$branch · $count 改动" else branch
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenDiff)
                        .testTag("context_bar_git_pill")
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (showGit && showNvim) {
                Box(
                    modifier = Modifier
                        .height(14.dp)
                        .width(0.5.dp)
                        .background(extras.hairline),
                )
            }

            if (showNvim) {
                val filePart = workspaceContext.nvimFile.substringAfterLast('/').ifBlank { "已连接" }
                val linePart = if (workspaceContext.nvimLine > 0 && workspaceContext.nvimFile.isNotBlank()) ":${workspaceContext.nvimLine}" else ""
                val errCount = remember(workspaceContext.diagnostics) {
                    workspaceContext.diagnostics.count { it.severity.equals("error", ignoreCase = true) }
                }
                val nvimLabel = buildString {
                    append("Neovim · ")
                    append(filePart)
                    append(linePart)
                    if (errCount > 0) append(" · $errCount 错误")
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenNvim)
                        .testTag("context_bar_nvim_pill")
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (errCount > 0) Icons.Rounded.ErrorOutline else Icons.Rounded.Code,
                            contentDescription = null,
                            tint = if (errCount > 0) MaterialTheme.colorScheme.error else extras.success,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = nvimLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (errCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (showTimer) {
                if (showGit || showNvim) {
                    Box(
                        modifier = Modifier
                            .height(14.dp)
                            .width(0.5.dp)
                            .background(extras.hairline),
                    )
                }
                val secs = ((nowMs - turnStartedMs).coerceAtLeast(0L) / 1000L)
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("context_bar_timer_pill")
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "${secs}s",
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceDiffSheet(
    workspaceContext: WorkspaceContextUi,
    loading: Boolean,
    onRefresh: () -> Unit,
    onAttachSummary: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "工作区变更 (${workspaceContext.gitBranch.ifBlank { "HEAD" }})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (workspaceContext.cwd.isNotBlank()) {
                        Text(
                            text = workspaceContext.cwd,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新变更")
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭变更")
                }
            }

            WorkspaceDiffContent(
                workspaceContext = workspaceContext,
                loading = loading,
                onAttachSummary = onAttachSummary,
                onDismiss = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun WorkspaceDiffContent(
    workspaceContext: WorkspaceContextUi,
    loading: Boolean,
    onAttachSummary: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val parsedByFile = remember(workspaceContext.gitDiff) {
        parseUnifiedDiffByFile(workspaceContext.gitDiff)
    }
    var expandedFile by rememberSaveable(workspaceContext.cwd, workspaceContext.changedFiles.size) {
        mutableStateOf(
            if (workspaceContext.changedFiles.size == 1) workspaceContext.changedFiles.first().path else null,
        )
    }
    var fullscreenPayload by remember { mutableStateOf<Triple<String, String, List<DiffLine>>?>(null) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (workspaceContext.changedFiles.isNotEmpty() || workspaceContext.gitDiff.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (workspaceContext.changedFiles.isNotEmpty()) {
                    WorkspaceActionButton(
                        icon = Icons.Rounded.Edit,
                        label = "插入改动摘要",
                        emphasized = true,
                        onClick = {
                            onAttachSummary()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (workspaceContext.gitDiff.isNotBlank()) {
                    WorkspaceActionButton(
                        icon = Icons.Rounded.OpenInFull,
                        label = "全屏查看全部",
                        emphasized = workspaceContext.changedFiles.isEmpty(),
                        onClick = {
                            val allLines = parseSinglePatchSnippet(workspaceContext.gitDiff)
                            fullscreenPayload = Triple(
                                "全部变更 (${workspaceContext.gitBranch.ifBlank { "HEAD" }})",
                                "${workspaceContext.changedFiles.size} 个文件",
                                allLines,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HairlineDivider()
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .testTag("workspace_diff_sheet"),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (workspaceContext.changedFiles.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = "当前工作区干净，暂无未提交改动",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                workspaceContext.changedFiles.forEachIndexed { idx, f ->
                    val fileDiff = parsedByFile[f.path]
                    val isExpanded = expandedFile == f.path
                    item(key = "file-${f.path}") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable {
                                        expandedFile = if (isExpanded) null else f.path
                                    }
                                    .testTag("diff_file_row_${f.path}"),
                                color = if (isExpanded) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
                                } else {
                                    Color.Transparent
                                },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = f.status,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = primaryColor,
                                    )
                                    Text(
                                        text = f.path,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DiffStatText(added = f.added, removed = f.removed)
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (isExpanded) "收起文件 Diff" else "展开文件 Diff",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            if (idx < workspaceContext.changedFiles.lastIndex && !isExpanded) {
                                HairlineDivider()
                            }
                        }
                    }
                    if (isExpanded) {
                        item(key = "diff-${f.path}") {
                            if (fileDiff != null && fileDiff.lines.isNotEmpty()) {
                                DiffCodeBlock(
                                    lines = fileDiff.lines,
                                    maxLines = 80,
                                    onCopyDiff = {
                                        clipboard.setText(AnnotatedString(fileDiff.lines.joinToString("\n") { it.text }))
                                    },
                                    onOpenFullscreen = {
                                        fullscreenPayload = Triple(
                                            f.path,
                                            formatDiffStats(fileDiff.added, fileDiff.removed),
                                            fileDiff.lines,
                                        )
                                    },
                                )
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Text(
                                        text = when {
                                            loading -> "正在加载该文件的 Diff 预览…"
                                            f.status == "D" -> "该文件已删除"
                                            else -> "暂无可预览文本差异（可能是二进制文件、空文件或超过单次 Diff 上限）"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fullscreenPayload?.let { (title, subtitle, lines) ->
        FullscreenDiffDialog(
            title = title,
            subtitle = subtitle,
            lines = lines,
            onCopyDiff = {
                clipboard.setText(AnnotatedString(lines.joinToString("\n") { it.text }))
            },
            onDismiss = { fullscreenPayload = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NvimContextSheet(
    workspaceContext: WorkspaceContextUi,
    onRefresh: () -> Unit,
    onInsertSnippet: (kind: String) -> Unit,
    onOpenInNvim: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Neovim 实时上下文",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (workspaceContext.nvimFile.isNotBlank()) {
                        Text(
                            text = "${workspaceContext.nvimFile}:${workspaceContext.nvimLine}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新编辑器上下文")
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭编辑器上下文")
                }
            }

            NvimContextContent(
                workspaceContext = workspaceContext,
                onInsertSnippet = onInsertSnippet,
                onOpenInNvim = onOpenInNvim,
                onDismiss = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun NvimContextContent(
    workspaceContext: WorkspaceContextUi,
    onInsertSnippet: (kind: String) -> Unit,
    onOpenInNvim: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!workspaceContext.nvimConnected &&
            workspaceContext.nvimFile.isBlank() &&
            workspaceContext.openBuffers.isEmpty() &&
            workspaceContext.diagnostics.isEmpty()
        ) {
            Text(
                text = "当前工作区未检测到运行中的 Neovim 实例",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        val hasSnippetActions = workspaceContext.nvimFile.isNotBlank() ||
            workspaceContext.diagnostics.isNotEmpty() ||
            workspaceContext.changedFiles.isNotEmpty()
        val hasActions = onOpenInNvim != null || hasSnippetActions
        if (hasActions) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onOpenInNvim != null) {
                    WorkspaceActionButton(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = "在 Neovim 打开当前会话",
                        emphasized = true,
                        onClick = {
                            onDismiss()
                            onOpenInNvim()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (hasSnippetActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (workspaceContext.nvimFile.isNotBlank()) {
                            WorkspaceActionButton(
                                icon = Icons.Rounded.Description,
                                label = "插入当前文件",
                                emphasized = false,
                                onClick = {
                                    onInsertSnippet("file")
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (workspaceContext.diagnostics.isNotEmpty()) {
                            WorkspaceActionButton(
                                icon = Icons.Rounded.ErrorOutline,
                                label = "诊断 (${workspaceContext.diagnostics.size})",
                                emphasized = false,
                                onClick = {
                                    onInsertSnippet("diagnostics")
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (workspaceContext.changedFiles.isNotEmpty()) {
                            WorkspaceActionButton(
                                icon = Icons.Rounded.Code,
                                label = "Git 改动",
                                emphasized = false,
                                onClick = {
                                    onInsertSnippet("git_diff")
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            HairlineDivider()
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .testTag("nvim_context_sheet"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (workspaceContext.openBuffers.isNotEmpty()) {
                item(key = "buffers-hdr") {
                    Text(
                        text = "已打开缓冲区 (${workspaceContext.openBuffers.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                items(workspaceContext.openBuffers, key = { "buf-$it" }) { b ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Description,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = b,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (workspaceContext.diagnostics.isNotEmpty()) {
                item(key = "diag-hdr") {
                    Text(
                        text = "LSP 诊断 (${workspaceContext.diagnostics.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                itemsIndexed(
                    workspaceContext.diagnostics,
                    key = { idx, d -> "diag-$idx-${d.file}-${d.line}-${d.col}" },
                ) { idx, d ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "${d.file}:${d.line}:${d.col} · ${d.severity}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (d.severity.equals("error", ignoreCase = true)) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            text = d.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (idx < workspaceContext.diagnostics.lastIndex) {
                        HairlineDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceContextSheet(
    workspaceContext: WorkspaceContextUi,
    loading: Boolean,
    initialTab: String = "diff",
    onRefresh: (includeDiff: Boolean) -> Unit,
    onAttachDiffSummary: () -> Unit,
    onInsertNvimSnippet: (kind: String) -> Unit,
    onOpenInNvim: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val changedCount = workspaceContext.changedFiles.size
    val errCount = remember(workspaceContext.diagnostics) {
        workspaceContext.diagnostics.count { it.severity.equals("error", ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 580.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append("工作区")
                            if (workspaceContext.gitBranch.isNotBlank()) {
                                append(" · ")
                                append(workspaceContext.gitBranch)
                            }
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val subtitle = when {
                        selectedTab == "nvim" && workspaceContext.nvimFile.isNotBlank() ->
                            "${workspaceContext.nvimFile}:${workspaceContext.nvimLine}"
                        workspaceContext.cwd.isNotBlank() -> workspaceContext.cwd
                        else -> ""
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (selectedTab == "nvim" && workspaceContext.nvimFile.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(
                        onClick = { onRefresh(selectedTab == "diff") },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新工作区上下文")
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭工作区")
                }
            }

            WorkspaceSheetSegmentedTabs(
                selectedTab = selectedTab,
                changedCount = changedCount,
                nvimConnected = workspaceContext.nvimConnected,
                errCount = errCount,
                onSelectDiff = {
                    selectedTab = "diff"
                    if (workspaceContext.gitDiff.isBlank()) {
                        onRefresh(true)
                    }
                },
                onSelectNvim = { selectedTab = "nvim" },
            )

            if (selectedTab == "nvim") {
                NvimContextContent(
                    workspaceContext = workspaceContext,
                    onInsertSnippet = onInsertNvimSnippet,
                    onOpenInNvim = onOpenInNvim,
                    onDismiss = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                )
            } else {
                WorkspaceDiffContent(
                    workspaceContext = workspaceContext,
                    loading = loading,
                    onAttachSummary = onAttachDiffSummary,
                    onDismiss = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                )
            }
        }
    }
}

@Composable
private fun WorkspaceSheetSegmentedTabs(
    selectedTab: String,
    changedCount: Int,
    nvimConnected: Boolean,
    errCount: Int,
    onSelectDiff: () -> Unit,
    onSelectNvim: () -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val diffSelected = selectedTab == "diff"
            val nvimSelected = selectedTab == "nvim"
            WorkspaceSegmentTab(
                label = if (changedCount > 0) "变更 Diff ($changedCount)" else "变更 Diff",
                icon = Icons.Rounded.Code,
                selected = diffSelected,
                onClick = onSelectDiff,
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_sheet_tab_diff"),
            )
            WorkspaceSegmentTab(
                label = when {
                    errCount > 0 -> "Neovim · $errCount 错误"
                    nvimConnected -> "Neovim · 已连接"
                    else -> "Neovim"
                },
                icon = Icons.Rounded.Description,
                selected = nvimSelected,
                onClick = onSelectNvim,
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_sheet_tab_nvim"),
            )
        }
    }
}

@Composable
private fun WorkspaceSegmentTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    Surface(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .semantics {
                this.selected = selected
                this.role = Role.Tab
            },
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        border = if (selected) BorderStroke(0.5.dp, extras.hairline) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun WorkspaceActionButton(
    icon: ImageVector,
    label: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    val containerColor = if (emphasized) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val contentColor = if (emphasized) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val borderColor = if (emphasized) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    } else {
        extras.hairline
    }
    Surface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(0.5.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
