package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import dev.ddgrcf.sidekick.vm.ContextUsageUi
import dev.ddgrcf.sidekick.vm.ModelOptionUi
import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import dev.ddgrcf.sidekick.vm.QuotaWindowUi
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.AgentDefaultUi
import dev.ddgrcf.sidekick.vm.RuntimeModeUi
import dev.ddgrcf.sidekick.vm.accessModes
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.WorkspaceContextUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileBrowserUi
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileViewerUi
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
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
        ?: config.availableModels.firstOrNull { config.model.isBlank() && it.current }
    return activeModel?.thinkingLevels?.takeIf { it.isNotEmpty() } ?: config.availableThinkingLevels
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

internal fun formatCompactTokens(tokens: Long): String = when {
    tokens >= 1_000_000L -> {
        val v = tokens / 1_000_000.0
        String.format(Locale.US, "%.1fM", v).replace(".0M", "M")
    }
    tokens >= 1_000L -> {
        val v = tokens / 1_000.0
        String.format(Locale.US, "%.1fk", v).replace(".0k", "k")
    }
    else -> tokens.toString()
}

internal fun formatQuotaResetTime(
    resetsAtUnixSec: Long,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    if (resetsAtUnixSec !in 1..253402300799L) return ""
    if (resetsAtUnixSec <= now.epochSecond) return "等待刷新"
    val reset = Instant.ofEpochSecond(resetsAtUnixSec).atZone(zone)
    val today = now.atZone(zone).toLocalDate()
    val date = when (reset.toLocalDate()) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> reset.format(DateTimeFormatter.ofPattern("MM-dd"))
    }
    return "$date ${reset.format(DateTimeFormatter.ofPattern("HH:mm"))} 重置"
}

@Composable
internal fun usageSeverityColor(percent: Int): Color {
    return when {
        percent >= 85 -> MaterialTheme.colorScheme.error
        percent >= 60 -> SidekickThemeExtras.colors.warning
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    }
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
    val ctxPercent = config.contextUsage?.percent ?: -1
    val showRing = ctxPercent in 0..100
    val ringColor = if (showRing) usageSeverityColor(ctxPercent) else Color.Transparent
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            SidekickHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(SidekickMotion.Press),
        label = "composerConfigIconScale",
    )
    val modelLabel = config.availableModels.firstOrNull { it.id == config.model }?.name
        ?.takeIf { it.isNotBlank() } ?: shortenModelLabel(config.model)
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Row(
            modifier = Modifier
                .testTag("composer_config_pill")
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = androidx.compose.ui.semantics.Role.Button,
                ) {
                    if (!hapticFiredOnPress) SidekickHaptics.click(view)
                    hapticFiredOnPress = false
                    onClick()
                }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (showRing) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = 2.dp.toPx()
                        val inset = strokePx / 2f + 1.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                        val sweep = (ctxPercent.coerceIn(0, 100) / 100f) * 360f
                        if (sweep > 0f) {
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = if (showRing) "模型与思考设置（上下文 $ctxPercent%）" else "模型与思考设置",
                    tint = when {
                        isThinkingActive -> thinkingAccent
                        nonDefaultMode -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                modelLabel, modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (isThinkingActive) Text(
                thinking, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                modifier = Modifier.widthIn(max = 56.dp), overflow = TextOverflow.Ellipsis,
            )
        }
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
    val view = LocalView.current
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
    var lastHapticIdx by remember { mutableIntStateOf(selectedIdx) }

    LaunchedEffect(levels, selectedIdx) {
        if (!isDragging) {
            lastHapticIdx = selectedIdx
        }
    }

    val currentLevels by rememberUpdatedState(levels)
    val currentOnSelectLevel by rememberUpdatedState(onSelectLevel)

    val committedFraction = when {
        levels.size == 1 -> if (isOffThinkingLevel(levels.first())) 0f else 1f
        maxIdx == 0 -> 0f
        else -> selectedIdx.coerceIn(0, maxIdx).toFloat() / maxIdx.toFloat()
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
        selectedIdx.coerceIn(0, maxIdx)
    }
    val liveLevel = levels[liveIdx]
    val liveIsOff = isOffThinkingLevel(liveLevel)
    val dragKnobScale by animateFloatAsState(
        targetValue = if (isDragging) 1.12f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "thinkingKnobScale",
    )
    val animatedTrackHeightDp by animateDpAsState(
        targetValue = if (isDragging) 12.dp else 10.dp,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thinkingTrackHeight",
    )
    val dragLiftDp by animateDpAsState(
        targetValue = if (isDragging) 3.dp else 1.5.dp,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "thinkingKnobLift",
    )
    val badgeScale = remember { Animatable(1f) }
    var badgeInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(liveIdx) {
        if (!badgeInitialized) {
            badgeInitialized = true
        } else {
            badgeScale.snapTo(1.08f)
            badgeScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessHigh,
                ),
            )
        }
    }
    val liveAccent by animateColorAsState(
        targetValue = thinkingEffortAccentColor(liveLevel, levels, isDark),
        animationSpec = tween(durationMillis = 240),
        label = "thinkingLiveAccent",
    )

    val shimmerPhase: Float
    val auraBreath: Float
    if (liveIsOff) {
        shimmerPhase = 0f
        auraBreath = 1f
    } else {
        val shimmerTransition = rememberInfiniteTransition(label = "aiPrismAurora")
        shimmerPhase = shimmerTransition.animateFloat(
            initialValue = -0.45f,
            targetValue = 1.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmerPhase",
        ).value
        auraBreath = shimmerTransition.animateFloat(
            initialValue = 0.92f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "auraBreath",
        ).value
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                    }
                    .semantics(mergeDescendants = true) {}
                    .testTag("settings_sheet_thinking_badge"),
                shape = RoundedCornerShape(999.dp),
                color = liveAccent.copy(alpha = if (liveIsOff) 0.08f else if (isDark) 0.14f else 0.11f),
                border = BorderStroke(
                    width = 0.75.dp,
                    color = liveAccent.copy(alpha = if (liveIsOff) 0.24f else 0.42f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Canvas(modifier = Modifier.size(6.dp)) {
                        drawCircle(
                            color = liveAccent.copy(alpha = if (liveIsOff) 0.55f else 0.95f),
                            radius = size.minDimension / 2f,
                        )
                    }
                    Text(
                        text = liveLevel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = liveAccent,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_sheet_thinking_slider")
                .semantics {
                    if (maxIdx > 0) {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = selectedIdx.coerceIn(0, maxIdx).toFloat(),
                            range = 0f..maxIdx.toFloat(),
                            steps = (levels.size - 2).coerceAtLeast(0),
                        )
                        setProgress { value ->
                            val idx = value.roundToInt().coerceIn(0, maxIdx)
                            SidekickHaptics.detent(view)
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
                        val thumbW = 16.dp.toPx()
                        val trackInset = 10.dp.toPx()
                        val trackLeft = trackInset + thumbW / 2f
                        val trackRight = (size.width.toFloat() - trackInset - thumbW / 2f).coerceAtLeast(trackLeft + 1f)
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
                            SidekickHaptics.detent(view)
                            lastHapticIdx = startIdx
                        } else {
                            SidekickHaptics.tick(view)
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
                                SidekickHaptics.detent(view)
                                lastHapticIdx = nearest
                            }
                        }

                        val finalIdx = fToIdx(latestFraction)
                        val snappedFraction = if (localMaxIdx <= 0) 0f else finalIdx.toFloat() / localMaxIdx.toFloat()
                        if (abs(latestFraction - snappedFraction) > 0.04f) {
                            SidekickHaptics.tick(view)
                        }
                        lastHapticIdx = finalIdx
                        dragFraction = snappedFraction
                        isDragging = false
                        currentOnSelectLevel(lvls[finalIdx])
                    }
                },
        ) {
            val grooveBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
            val thumbCore = if (isDark) Color(0xFFF1F5F9) else Color.White
            val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant

            Canvas(modifier = Modifier.fillMaxSize()) {
                val thumbW = 16.dp.toPx()
                val thumbH = 18.dp.toPx()
                val trackH = animatedTrackHeightDp.toPx()
                val trackInset = 10.dp.toPx()
                val trackLeft = trackInset + thumbW / 2f
                val trackRight = (size.width - trackInset - thumbW / 2f).coerceAtLeast(trackLeft + 1f)
                val usableW = (trackRight - trackLeft).coerceAtLeast(1f)
                val centerY = size.height / 2f
                val thumbCx = trackLeft + usableW * animatedFraction

                val barLeft = trackLeft - thumbW / 2f
                val barRight = trackRight + thumbW / 2f
                val barW = (barRight - barLeft).coerceAtLeast(1f)
                val barTop = centerY - trackH / 2f
                val barRadius = CornerRadius(trackH / 2f, trackH / 2f)

                val fullSpectrumBrush = Brush.horizontalGradient(
                    colors = spectrumColors,
                    startX = barLeft,
                    endX = barRight,
                )

                // Soft organic ambient glow (smooth radial falloff instead of stepped rectangles).
                if (!liveIsOff && thumbCx > barLeft + 2.dp.toPx()) {
                    val intensity = (0.45f + 0.55f * animatedFraction) * auraBreath * (if (isDragging) 1.15f else 1f)
                    val activeSpan = (thumbCx - barLeft).coerceAtLeast(1f)
                    val trailCenterX = barLeft + activeSpan * 0.62f
                    val trailRadius = (activeSpan * 0.55f + 16.dp.toPx()).coerceAtMost(size.width * 0.55f)
                    val trailPeak = (if (isDark) 0.14f else 0.08f) * intensity
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to liveAccent.copy(alpha = trailPeak.coerceIn(0f, 0.22f)),
                            0.55f to liveAccent.copy(alpha = (trailPeak * 0.35f).coerceIn(0f, 0.10f)),
                            1f to Color.Transparent,
                            center = Offset(trailCenterX, centerY),
                            radius = trailRadius,
                        ),
                        radius = trailRadius,
                        center = Offset(trailCenterX, centerY),
                    )

                    val knobHaloRadius = (20.dp.toPx() + 10.dp.toPx() * animatedFraction) * (if (isDragging) 1.18f else 1f)
                    val haloPeak = (if (isDark) 0.26f else 0.15f) * intensity
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to liveAccent.copy(alpha = haloPeak.coerceIn(0f, 0.34f)),
                            0.45f to liveAccent.copy(alpha = (haloPeak * 0.38f).coerceIn(0f, 0.14f)),
                            0.80f to liveAccent.copy(alpha = (haloPeak * 0.10f).coerceIn(0f, 0.04f)),
                            1f to Color.Transparent,
                            center = Offset(thumbCx, centerY),
                            radius = knobHaloRadius,
                        ),
                        radius = knobHaloRadius,
                        center = Offset(thumbCx, centerY),
                    )
                }

                // Minimal recessed groove with whisper-thin hairline edge.
                drawRoundRect(
                    color = grooveBg,
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                )
                drawRoundRect(
                    color = hairlineColor.copy(alpha = if (isDark) 0.55f else 0.7f),
                    topLeft = Offset(barLeft, barTop),
                    size = Size(barW, trackH),
                    cornerRadius = barRadius,
                    style = Stroke(width = 0.5.dp.toPx()),
                )

                // Sleek active prism fill + subtle silk shimmer clipped strictly inside the track.
                if (!liveIsOff && thumbCx > barLeft + 2.dp.toPx()) {
                    clipRect(left = barLeft, top = barTop, right = thumbCx, bottom = barTop + trackH) {
                        drawRoundRect(
                            brush = fullSpectrumBrush,
                            topLeft = Offset(barLeft, barTop),
                            size = Size(barW, trackH),
                            cornerRadius = barRadius,
                        )
                        val shimmerW = (barW * 0.52f).coerceAtLeast(64.dp.toPx())
                        val shimmerCenter = barLeft + barW * shimmerPhase
                        val shimmerAlpha = if (isDark) 0.16f else 0.22f
                        val shimmerBrush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = shimmerAlpha),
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
                            color = Color.White.copy(alpha = if (isDark) 0.20f else 0.28f),
                            start = Offset(barLeft + trackH * 0.5f, barTop + 1.dp.toPx()),
                            end = Offset((thumbCx - 2.dp.toPx()).coerceAtLeast(barLeft + trackH * 0.5f), barTop + 1.dp.toPx()),
                            strokeWidth = 0.75.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // Subtle circular detent dots along the track (fade out under the knob).
                val dotRadius = 1.6.dp.toPx()
                for (i in levels.indices) {
                    val f = if (maxIdx == 0) 0f else i.toFloat() / maxIdx.toFloat()
                    val tx = trackLeft + usableW * f
                    val distToKnob = abs(tx - thumbCx)
                    if (distToKnob < thumbW * 0.72f) continue
                    val onActiveSide = !liveIsOff && tx < thumbCx
                    drawCircle(
                        color = if (onActiveSide) {
                            Color.White.copy(alpha = 0.55f)
                        } else {
                            onSurfaceVariant.copy(alpha = if (isDark) 0.35f else 0.30f)
                        },
                        radius = dotRadius,
                        center = Offset(tx, centerY),
                    )
                }

                // Slim integrated pill thumb closely matched to track thickness.
                val drawW = thumbW * dragKnobScale
                val drawH = thumbH * dragKnobScale
                val knobLeft = thumbCx - drawW / 2f
                val knobTop = centerY - drawH / 2f
                val knobRadius = CornerRadius(drawW / 2f, drawW / 2f)
                drawRoundRect(
                    color = Color.Black.copy(alpha = if (isDark) 0.36f else 0.14f),
                    topLeft = Offset(knobLeft, knobTop + dragLiftDp.toPx()),
                    size = Size(drawW, drawH),
                    cornerRadius = knobRadius,
                )
                drawRoundRect(
                    color = thumbCore,
                    topLeft = Offset(knobLeft, knobTop),
                    size = Size(drawW, drawH),
                    cornerRadius = knobRadius,
                )
                drawRoundRect(
                    color = if (liveIsOff) onSurfaceVariant.copy(alpha = 0.45f) else liveAccent.copy(alpha = 0.90f),
                    topLeft = Offset(knobLeft, knobTop),
                    size = Size(drawW, drawH),
                    cornerRadius = knobRadius,
                    style = Stroke(width = if (isDragging) 1.8.dp.toPx() else 1.4.dp.toPx()),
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
                val labelInteraction = remember(level) { MutableInteractionSource() }
                val labelPressed by labelInteraction.collectIsPressedAsState()
                var labelHapticFired by remember(level) { mutableStateOf(false) }
                LaunchedEffect(labelPressed) {
                    if (labelPressed) {
                        SidekickHaptics.detent(view)
                        labelHapticFired = true
                    }
                }
                val labelScale by animateFloatAsState(
                    targetValue = if (labelPressed) 0.90f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessHigh,
                    ),
                    label = "thinkingLabelScale_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .graphicsLayer {
                            scaleX = labelScale
                            scaleY = labelScale
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            interactionSource = labelInteraction,
                            indication = ripple(bounded = true),
                        ) {
                            if (!labelHapticFired) {
                                SidekickHaptics.detent(view)
                            }
                            labelHapticFired = false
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

@Composable
private fun AgentDefaultButton(
    config: SessionConfigUi,
    defaultPick: AgentDefaultUi?,
    busy: Boolean,
    onSave: () -> Unit,
    onClear: () -> Unit,
) {
    var confirmClear by remember { mutableStateOf(false) }
    var confirmUpdate by remember { mutableStateOf(false) }
    val view = LocalView.current
    val pick = defaultPick
    val hasDefault = pick != null && pick.model.isNotBlank()
    val matches = pick != null && pick.model.isNotBlank() &&
        config.model.equals(pick.model, ignoreCase = true) &&
        config.thinkingLevel.equals(pick.thinkingLevel, ignoreCase = true)
    val label = when {
        !hasDefault -> "设为默认"
        matches -> "已默认"
        else -> "更新默认"
    }
    IconButton(
        onClick = {
            SidekickHaptics.click(view)
            if (!hasDefault) onSave() else if (matches) confirmClear = true else confirmUpdate = true
        },
        enabled = !busy && config.model.isNotBlank(),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .testTag("settings_sheet_agent_default"),
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            Icon(
                imageVector = if (matches) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                contentDescription = label,
                tint = if (matches) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current,
            )
        }
    }
    if (confirmUpdate) {
        AlertDialog(
            onDismissRequest = { confirmUpdate = false },
            title = { Text("更新默认？") },
            text = {
                Text(
                    "当前：${config.model} · ${config.thinkingLevel.ifBlank { "关闭" }}\n" +
                        "默认：${pick?.model.orEmpty()} · ${pick?.thinkingLevel.orEmpty().ifBlank { "关闭" }}",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUpdate = false
                    onSave()
                }) { Text("更新为当前") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        confirmUpdate = false
                        onClear()
                    }) { Text("取消默认") }
                    TextButton(onClick = { confirmUpdate = false }) { Text("返回") }
                }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("取消默认？") },
            text = { Text("新会话将恢复使用 Agent 自己的模型与思考强度。当前会话不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClear()
                }) { Text("取消默认") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("返回") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SessionSettingsBottomSheet(
    config: SessionConfigUi,
    requestedUsage: String = "",
    defaultPick: AgentDefaultUi? = null,
    defaultBusy: Boolean = false,
    onSaveAgentDefault: () -> Unit = {},
    onClearAgentDefault: () -> Unit = {},
    onSelectModel: (String) -> Unit,
    onSelectThinking: (String) -> Unit,
    onSelectRuntimeMode: (RuntimeModeUi) -> Unit,
    accessTool: String = "",
    changingAccess: Boolean = false,
    accessBlocked: Boolean = false,
    onCompactContext: (() -> Unit)? = null,
    isCompacting: Boolean = false,
    onRefreshUsage: (() -> Unit)? = null,
    refreshingUsage: Boolean = false,
    onTakeOverAsRpc: (() -> Unit)? = null,
    onOpenTerminalModelPicker: (() -> Unit)? = null,
    terminalMode: Boolean = false,
    maintenance: dev.ddgrcf.sidekick.vm.AgentMaintenanceUi? = null,
    onCheckVersion: () -> Unit = {},
    onInstallVersion: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val hasQuota = config.quota?.hasDetails == true
    val showUsageCard = config.contextUsage != null || hasQuota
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
    val runtimeModes = remember(config.supportedRuntimeModes, accessTool) {
        config.accessModes(accessTool)
    }
    val codex = accessTool.equals("codex", ignoreCase = true)
    val canChange = !terminalMode && !accessBlocked && !config.isRunning && !isCompacting && !changingAccess
    var confirmFull by remember(config.sessionId, config.runtimeMode, canChange, runtimeModes) { mutableStateOf(false) }
    if (confirmFull && canChange && RuntimeModeUi.FULL_ACCESS in runtimeModes) {
        AlertDialog(
            onDismissRequest = { confirmFull = false },
            title = { Text("允许完全访问？") },
            text = {
                Text(if (codex) "从下一次输入起，Codex 可在沙箱外执行命令、读写工作区以外的文件，且无需逐次确认。"
                    else "从下一次输入起，Claude 可跳过常规权限确认，直接执行命令和修改文件。")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFull = false
                    onSelectRuntimeMode(RuntimeModeUi.FULL_ACCESS)
                }) { Text("允许完全访问") }
            },
            dismissButton = { TextButton(onClick = { confirmFull = false }) { Text("取消") } },
        )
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
                }
                if (config.model.isNotBlank() || config.availableModels.isNotEmpty() || thinkingLevels.isNotEmpty()) {
                    AgentDefaultButton(
                        config = config,
                        defaultPick = defaultPick,
                        busy = defaultBusy,
                        onSave = onSaveAgentDefault,
                        onClear = onClearAgentDefault,
                    )
                }
                if (maintenance != null) {
                    AgentVersionButton(maintenance, onCheckVersion, onInstallVersion)
                }
                if (!showUsageCard && onRefreshUsage != null) {
                    SettingsRefreshButton(
                        refreshing = refreshingUsage,
                        onClick = onRefreshUsage,
                    )
                    Spacer(Modifier.width(4.dp))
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
                if (requestedUsage == "quota" && !hasQuota) {
                    item(key = "missing-quota") {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("额度余量", style = MaterialTheme.typography.labelLarge)
                            QuotaPlaceholder(loading = refreshingUsage)
                        }
                    }
                } else if (requestedUsage == "context" && config.contextUsage == null) {
                    item(key = "missing-usage") {
                        Text(
                            text = if (refreshingUsage) "正在刷新用量…" else "暂未获取到上下文用量",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (showUsageCard) {
                    item(key = "usage-and-quota") {
                        SessionUsageSection(
                            usage = config.contextUsage,
                            quota = config.quota,
                            isRunning = config.isRunning,
                            isCompacting = isCompacting,
                            refreshingUsage = refreshingUsage,
                            onCompactContext = onCompactContext,
                            onRefreshUsage = onRefreshUsage,
                        )
                    }
                }
                if (thinkingLevels.isNotEmpty()) {
                    item(key = "thinking-${config.model}") {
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
                        SidekickSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = "搜索模型或提供商…",
                            clearContentDescription = "清空搜索",
                            fieldTestTag = "settings_sheet_model_search",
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
                        val rowInteraction = remember(m.id) { MutableInteractionSource() }
                        val rowPressed by rowInteraction.collectIsPressedAsState()
                        val rowScale by animateFloatAsState(
                            targetValue = if (rowPressed) 0.985f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessHigh),
                            label = "modelRowScale_${m.id}",
                        )
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                onClick = {
                                    SidekickHaptics.click(view)
                                    onSelectModel(m.id)
                                },
                                interactionSource = rowInteraction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .graphicsLayer {
                                        scaleX = rowScale
                                        scaleY = rowScale
                                    }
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
            } else {
                item(key = "models-summary") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, SidekickThemeExtras.colors.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(if (terminalMode) "settings_sheet_terminal_model_card" else "settings_sheet_chat_model_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val modelTitle = when {
                                config.model.isNotBlank() && config.thinkingLevel.isNotBlank() ->
                                    "${config.model} · ${config.thinkingLevel}"
                                config.model.isNotBlank() -> config.model
                                terminalMode -> "当前为终端模式"
                                else -> "暂未获取到模型信息"
                            }
                            Text(
                                text = modelTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (terminalMode) Text(
                                text = "终端模式下切换流式或执行 /model 改模型",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (terminalMode && (onTakeOverAsRpc != null || onOpenTerminalModelPicker != null)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (onTakeOverAsRpc != null) {
                                        Button(
                                            onClick = {
                                                SidekickHaptics.confirm(view)
                                                onTakeOverAsRpc()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("settings_sheet_switch_rpc_btn"),
                                        ) {
                                            Text("切换流式", maxLines = 1, softWrap = false)
                                        }
                                    }
                                    if (onOpenTerminalModelPicker != null) {
                                        OutlinedButton(
                                            onClick = {
                                                SidekickHaptics.click(view)
                                                onOpenTerminalModelPicker()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("settings_sheet_terminal_model_btn"),
                                        ) {
                                            Text("终端 /model", maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (!terminalMode && runtimeModes.isEmpty()) {
                item(key = "managed-access") {
                    val label = if (accessTool.equals("omp", true)) {
                        when (config.runtimeMode) {
                            RuntimeModeUi.FULL_ACCESS -> "OMP 启动权限 · 完全访问"
                            RuntimeModeUi.AUTO_ACCEPT_EDITS -> "OMP 启动权限 · 允许写入"
                            RuntimeModeUi.APPROVAL_REQUIRED -> "OMP 启动权限 · 询问并记住决定"
                            else -> "权限由 OMP 管理"
                        }
                    } else "权限由 Agent 管理"
                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!terminalMode && runtimeModes.isNotEmpty()) {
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
                        text = when {
                            changingAccess -> "正在确认权限…"
                            !canChange -> "权限 · 当前操作结束后可切换"
                            config.runtimeMode == RuntimeModeUi.UNSPECIFIED -> "权限 · 当前策略未匹配"
                            else -> "权限 · 下次输入生效"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            itemsIndexed(runtimeModes, key = { _, m -> "mode-${m.name}" }) { idx, mode ->
                val isSelected = config.runtimeMode == mode
                val modeInteraction = remember(mode.name) { MutableInteractionSource() }
                val modePressed by modeInteraction.collectIsPressedAsState()
                val modeScale by animateFloatAsState(
                    targetValue = if (modePressed) 0.985f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessHigh),
                    label = "modeRowScale_${mode.name}",
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = {
                            SidekickHaptics.click(view)
                            if (mode == RuntimeModeUi.FULL_ACCESS) confirmFull = true
                            else onSelectRuntimeMode(mode)
                        },
                        enabled = canChange && !isSelected,
                        interactionSource = modeInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .graphicsLayer {
                                scaleX = modeScale
                                scaleY = modeScale
                            },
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
                                    text = when {
                                        codex && mode == RuntimeModeUi.APPROVAL_REQUIRED -> "只读审批"
                                        codex && mode == RuntimeModeUi.AUTO -> "工作区写入"
                                        else -> mode.label
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = when {
                                        codex && mode == RuntimeModeUi.APPROVAL_REQUIRED -> "默认只读，写入需申请授权"
                                        codex && mode == RuntimeModeUi.AUTO -> "允许写入工作区，越界操作需申请授权"
                                        else -> mode.description
                                    },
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
                    if (idx < runtimeModes.lastIndex) {
                        HairlineDivider()
                    }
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
    onOpenBtw: (() -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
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
                if (onOpenBtw != null) {
                    DockedCardBtwPill(
                        onClick = onOpenBtw,
                        modifier = Modifier.testTag("approval_btw_button"),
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
                        .clickable {
                            SidekickHaptics.tick(view)
                            detailExpanded = !detailExpanded
                        }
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
                val options = request.approvalOptions.associateBy { it.id }
                val defaults = mapOf(
                    "accept" to "允许一次",
                    "acceptForSession" to "本会话允许",
                    "acceptAlways" to "始终允许",
                    "decline" to "拒绝",
                )
                for ((decision, fallback) in defaults) {
                    if (decision !in options) continue
                    val label = options[decision]?.label?.takeIf { it.isNotBlank() && it != decision } ?: fallback
                    val click = {
                        if (decision == "decline") SidekickHaptics.heavy(view) else SidekickHaptics.click(view)
                        onDecision(decision)
                    }
                    if (decision == "accept") {
                        FilledTonalButton(
                            onClick = click,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(label, style = MaterialTheme.typography.labelMedium) }
                    } else {
                        TextButton(
                            onClick = click,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (decision == "decline") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockedCardBtwPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed) {
        if (pressed) {
            SidekickHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "dockedBtwPillScale",
    )

    Surface(
        onClick = {
            if (!hapticFiredOnPress) {
                SidekickHaptics.click(view)
            }
            hapticFiredOnPress = false
            onClick()
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, extras.hairline),
        modifier = modifier.graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.QuestionAnswer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "旁白",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
            )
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

@Composable
internal fun RequestCountdown(deadlineMs: Long?) {
    if (deadlineMs == null) return
    var left by remember(deadlineMs) { mutableStateOf(deadlineMs - System.currentTimeMillis()) }
    LaunchedEffect(deadlineMs) {
        while (left > 0) {
            delay(left.coerceAtMost(1000L))
            left = deadlineMs - System.currentTimeMillis()
        }
    }
    val seconds = (left.coerceAtLeast(0) + 999) / 1000
    Text(
        if (seconds == 0L) "已结束" else "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
        style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
        color = if (seconds <= 10) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DockedUserInputCard(
    request: RuntimeRequestUi,
    onSubmit: (answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    expandSignal: Int = 0,
    onOpenBtw: (() -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.42f).dp.coerceIn(140.dp, 360.dp)

    var collapsed by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var expandedSheet by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var hoverPreview by remember { mutableStateOf<QuestionHoverPreview?>(null) }

    val cardTitle = request.title.takeUnless {
        it.isBlank() || it == request.questions.firstOrNull()?.question || it == "是否允许使用该工具？"
    } ?: if (request.blocking) "请回答" else "可选提问"
    val selectedMap = request.selections
    val customMap = request.custom
    val answeredCount = request.questions.count { q ->
        !selectedMap[q.id].isNullOrEmpty() || !customMap[q.id].isNullOrBlank()
    }
    val canSubmit = request.validAnswers(request.answers())
    val hasLongContent = remember(request.questions) {
        request.questions.any { q ->
            q.question.length > 60 || q.options.any { o ->
                o.label.length > 48 || o.description.isNotBlank() || o.preview.isNotBlank()
            }
        }
    }

    LaunchedEffect(request.requestId, collapsed) {
        dev.ddgrcf.sidekick.util.ChatTrace.i("question.card", "collapsed=$collapsed count=${request.questions.size} options=${request.questions.sumOf { it.options.size }}")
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
            itemsIndexed(request.questions, key = { index, _ -> index }) { index, q ->
                val chosen = selectedMap[q.id].orEmpty()
                val customText = customMap[q.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val complete = chosen.isNotEmpty() || customText.isNotBlank()
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = if (complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                if (complete) Icon(Icons.Rounded.Check, "已回答", Modifier.size(16.dp))
                                else Text("${index + 1}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Text(
                            q.header.trim().ifBlank { if (request.questions.size > 1) "问题 ${index + 1}" else "你的回答" },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            when {
                                q.options.isEmpty() -> "文字回答"
                                q.multiSelect -> "多选"
                                else -> "单选"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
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
                            SidekickHaptics.tick(view)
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
                                .semantics { selected = isPicked; role = if (q.multiSelect) Role.Checkbox else Role.RadioButton }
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
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (isPicked) 1.5.dp else 0.5.dp,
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
                            placeholder = { Text(if (q.options.isEmpty()) "输入回答…" else "其他回答…") },
                            maxLines = 4,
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
                    onClick = {
                        SidekickHaptics.tick(view)
                        onSubmit(emptyList(), true)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                ) {
                    Text("取消")
                }
            }
            if (!canSubmit || hasLongContent) {
                Text(
                    text = if (!canSubmit) "还需回答 ${request.questions.size - answeredCount} 题" else "长按查看详情",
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
                    SidekickHaptics.click(view)
                    onSubmit(request.answers(), false)
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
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
                        text = cardTitle,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    RequestCountdown(request.deadlineMs)
                    if (request.questions.size > 1) {
                        Text(
                            text = "$answeredCount / ${request.questions.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            SidekickHaptics.tick(view)
                            expandedSheet = false
                        },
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
            onClick = {
                SidekickHaptics.tick(view)
                collapsed = false
            },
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
                    text = "继续作答 · 已完成 $answeredCount / ${request.questions.size}",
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
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    text = cardTitle,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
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
                if (onOpenBtw != null) {
                    DockedCardBtwPill(
                        onClick = onOpenBtw,
                        modifier = Modifier.testTag("user_input_btw_button"),
                    )
                }
                IconButton(
                    onClick = {
                        SidekickHaptics.tick(view)
                        expandedSheet = true
                    },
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
                    onClick = {
                        SidekickHaptics.tick(view)
                        collapsed = true
                    },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = "收起提问卡片",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (request.questions.size > 1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    request.questions.forEach { q ->
                        val done = !selectedMap[q.id].isNullOrEmpty() || !customMap[q.id].isNullOrBlank()
                        Box(Modifier.weight(1f).height(3.dp).background(
                            if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(50),
                        ))
                    }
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
    val parsedByFile by androidx.compose.runtime.produceState(
        initialValue = if (workspaceContext.gitDiff.length < 8192) {
            parseUnifiedDiffByFile(workspaceContext.gitDiff)
        } else {
            emptyMap()
        },
        workspaceContext.gitDiff,
    ) {
        if (workspaceContext.gitDiff.length >= 8192) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                parseUnifiedDiffByFile(workspaceContext.gitDiff)
            }
        } else {
            value = parseUnifiedDiffByFile(workspaceContext.gitDiff)
        }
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
                        text = when {
                            loading -> "正在读取工作区…"
                            workspaceContext.cwd.isBlank() -> "暂时无法获取工作目录，请刷新"
                            workspaceContext.gitBranch.isBlank() -> "当前目录未获取到 Git 分支"
                            else -> "当前工作区干净，暂无未提交改动"
                        },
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
        val showOpenInNvim = workspaceContext.nvimConnected && onOpenInNvim != null
        val hasActions = showOpenInNvim || hasSnippetActions
        if (hasActions) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showOpenInNvim) {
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
    fileBrowser: WorkspaceFileBrowserUi = WorkspaceFileBrowserUi(),
    fileViewer: WorkspaceFileViewerUi = WorkspaceFileViewerUi(),
    onOpenFileBrowser: () -> Unit = {},
    onToggleDir: (String) -> Unit = {},
    onRetryDir: (String) -> Unit = {},
    onReloadFileBrowser: () -> Unit = {},
    onCollapseLastDir: () -> Boolean = { false },
    onOpenFile: (String) -> Unit = {},
    onDownloadFile: (String) -> Unit = {},
    fileDownloads: Map<String, FileDownloadUi> = emptyMap(),
    onCancelFileDownload: (String) -> Unit = {},
    onOpenDownloadedFile: (String) -> Unit = {},
    onDismissFileDownloadError: (String) -> Unit = {},
    onMediaSavedToPublic: (String, String, String) -> Unit = { _, _, _ -> },
    onLoadMoreFile: () -> Unit = {},
    onCloseFileViewer: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val view = LocalView.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val changedCount = workspaceContext.changedFiles.size
    val errCount = remember(workspaceContext.diagnostics) {
        workspaceContext.diagnostics.count { it.severity.equals("error", ignoreCase = true) }
    }

    // Restores the directory this session last stayed in when the file tab becomes visible.
    LaunchedEffect(selectedTab) {
        if (selectedTab == "files") onOpenFileBrowser()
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                        onClick = {
                            SidekickHaptics.click(view)
                            if (selectedTab == "files") {
                                onReloadFileBrowser()
                                onRefresh(true)
                            } else {
                                onRefresh(selectedTab == "diff")
                            }
                        },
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
                onSelectFiles = { selectedTab = "files" },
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
            } else if (selectedTab == "files") {
                WorkspaceFileBrowser(
                    state = fileBrowser,
                    changedFiles = workspaceContext.changedFiles,
                    onToggleDir = onToggleDir,
                    onOpenFile = onOpenFile,
                    onRetryDir = onRetryDir,
                    onReloadRoot = onReloadFileBrowser,
                    onCollapseLastDir = onCollapseLastDir,
                    onBackAtRoot = onDismiss,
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

    WorkspaceFileViewerDialog(
        state = fileViewer,
        onClose = onCloseFileViewer,
        onLoadMore = onLoadMoreFile,
        onRetry = { onOpenFile(fileViewer.relPath) },
        onDownloadFull = onDownloadFile,
        downloadState = fileDownloads[fileViewer.relPath] ?: FileDownloadUi(),
        onCancelFileDownload = { onCancelFileDownload(fileViewer.relPath) },
        onOpenDownloaded = onOpenDownloadedFile,
        onDismissDownloadError = { onDismissFileDownloadError(fileViewer.relPath) },
        onMediaSaved = onMediaSavedToPublic,
    )
}

@Composable
private fun WorkspaceSheetSegmentedTabs(
    selectedTab: String,
    changedCount: Int,
    nvimConnected: Boolean,
    errCount: Int,
    onSelectDiff: () -> Unit,
    onSelectFiles: () -> Unit,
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
            val filesSelected = selectedTab == "files"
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
                label = "文件",
                icon = Icons.Rounded.FolderOpen,
                selected = filesSelected,
                onClick = onSelectFiles,
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_sheet_tab_files"),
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
    val view = LocalView.current
    Surface(
        onClick = {
            SidekickHaptics.tick(view)
            onClick()
        },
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

@Composable
internal fun SessionUsageSection(
    usage: ContextUsageUi?,
    quota: QuotaInfoUi?,
    isRunning: Boolean,
    isCompacting: Boolean = false,
    refreshingUsage: Boolean = false,
    onCompactContext: (() -> Unit)?,
    onRefreshUsage: (() -> Unit)?,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    var showTokenDetails by rememberSaveable { mutableStateOf(false) }
    val activeQuota = quota?.takeIf { it.hasDetails }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, extras.hairline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("session_usage_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (usage != null) {
                val pct = usage.percent
                val accent = if (pct in 0..100) usageSeverityColor(pct) else MaterialTheme.colorScheme.primary
                val usedLabel = if (usage.usedTokens == 0L && pct < 0) "—" else formatCompactTokens(usage.usedTokens)
                val summaryText = buildString {
                    append(usedLabel)
                    if (usage.maxTokens > 0L) {
                        append(" / ")
                        append(formatCompactTokens(usage.maxTokens))
                    }
                    if (pct in 0..100) {
                        append(" ($pct%)")
                    }
                }
                val hasBreakdown = usage.inputTokens > 0L || usage.outputTokens > 0L ||
                    usage.cacheReadTokens > 0L || usage.hasCost

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = hasBreakdown) {
                                SidekickHaptics.tick(view)
                                showTokenDetails = !showTokenDetails
                            }
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "上下文",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (hasBreakdown) {
                                    Icon(
                                        imageVector = if (showTokenDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (showTokenDetails) "收起明细" else "展开明细",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = if (pct >= 60) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (pct in 0..100) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction = (pct / 100f).coerceIn(0f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(accent),
                                )
                            }
                        }
                    }

                    val inlineRefresh = onRefreshUsage?.takeIf { activeQuota == null }
                    if (inlineRefresh != null || onCompactContext != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (inlineRefresh != null) {
                                SettingsRefreshButton(
                                    refreshing = refreshingUsage,
                                    onClick = inlineRefresh,
                                )
                            }
                            if (onCompactContext != null) {
                                SettingsTactileIconButton(
                                    onClick = onCompactContext,
                                    enabled = !isRunning && !isCompacting,
                                    urgent = pct >= 85 && !isCompacting,
                                    dimWhenDisabled = true,
                                    contentDescription = when {
                                        isCompacting -> "正在压缩上下文…"
                                        isRunning -> "当前正在运行，暂不可压缩"
                                        else -> "压缩上下文"
                                    },
                                    modifier = Modifier.testTag("settings_compact_button"),
                                ) { contentColor ->
                                    if (isCompacting) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 1.8.dp,
                                            color = contentColor,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Compress,
                                            contentDescription = null,
                                            tint = contentColor,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (showTokenDetails && hasBreakdown) {
                    val parts = buildList {
                        if (usage.inputTokens > 0L) add("输入 ${formatCompactTokens(usage.inputTokens)}")
                        if (usage.cacheReadTokens > 0L) add("缓存 ${formatCompactTokens(usage.cacheReadTokens)}")
                        if (usage.outputTokens > 0L) add("输出 ${formatCompactTokens(usage.outputTokens)}")
                        if (usage.hasCost) add(String.format(Locale.US, "花费 $%.3f", usage.costUsd))
                    }
                    if (parts.isNotEmpty()) {
                        Text(
                            text = parts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (usage != null && activeQuota != null) {
                HairlineDivider()
            }

            if (activeQuota != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (activeQuota.windows.isEmpty() && activeQuota.plan.isNotBlank()) "订阅套餐" else "额度余量",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (activeQuota.plan.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                ) {
                                    Text(
                                        text = activeQuota.planLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            if (activeQuota.summary.isNotBlank()) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = activeQuota.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (onRefreshUsage != null) {
                            SettingsRefreshButton(
                                refreshing = refreshingUsage,
                                onClick = onRefreshUsage,
                            )
                        }
                    }

                    QuotaWindowRows(activeQuota.windows)
                }
            }
        }
    }
}

@Composable
private fun SettingsTactileIconButton(
    onClick: () -> Unit,
    enabled: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    urgent: Boolean = false,
    dimWhenDisabled: Boolean = true,
    content: @Composable (contentColor: Color) -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    var hapticFiredOnPress by remember { mutableStateOf(false) }

    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            SidekickHaptics.click(view)
            hapticFiredOnPress = true
        }
    }

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "settings_chip_scale",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            urgent && pressed && enabled -> MaterialTheme.colorScheme.errorContainer
            urgent -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
            (pressed && enabled) || highlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 90),
        label = "settings_chip_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            urgent -> MaterialTheme.colorScheme.onErrorContainer
            (pressed && enabled) || highlighted -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(durationMillis = 90),
        label = "settings_chip_fg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            urgent && pressed && enabled -> MaterialTheme.colorScheme.error
            (pressed && enabled) || highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else -> extras.hairline
        },
        animationSpec = tween(durationMillis = 90),
        label = "settings_chip_border",
    )
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(if (!enabled && dimWhenDisabled) Modifier.alpha(0.42f) else Modifier)
            .clip(shape)
            .background(containerColor, shape)
            .border(
                width = if ((pressed && enabled) || highlighted) 1.dp else 0.5.dp,
                color = borderColor,
                shape = shape,
            )
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = {
                    if (!hapticFiredOnPress && enabled) {
                        SidekickHaptics.click(view)
                    }
                    hapticFiredOnPress = false
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        content(contentColor)
    }
}

@Composable
private fun SettingsRefreshButton(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spinDegState = if (refreshing) {
        val transition = rememberInfiniteTransition(label = "settings_refresh_spin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "settings_refresh_deg",
        )
    } else {
        null
    }

    SettingsTactileIconButton(
        onClick = onClick,
        enabled = !refreshing,
        highlighted = refreshing,
        dimWhenDisabled = false,
        contentDescription = if (refreshing) "正在刷新额度与用量" else "刷新额度与用量",
        modifier = modifier.testTag("settings_refresh_usage_button"),
    ) { contentColor ->
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = spinDegState?.value ?: 0f },
        )
    }
}

@Composable
private fun QuotaWindowRows(windows: List<QuotaWindowUi>) {
    // Agy changes group order with the active model. Keep the rows still and
    // compute text from each snapshot directly, never from the previous row.
    val ordered = remember(windows) {
        windows.sortedBy {
            when {
                it.label.startsWith("Gemini ") -> 0
                it.label.startsWith("Claude/GPT ") -> 1
                else -> 2
            }
        }
    }
    val now by androidx.compose.runtime.produceState(Instant.now(), ordered) {
        while (true) {
            val instant = Instant.now()
            value = instant
            val next = ordered.map { it.resetsAtUnixSec }
                .filter { it > instant.epochSecond && it <= 253402300799L }.minOrNull() ?: break
            delay(((next - instant.epochSecond) * 1000L - instant.nano / 1_000_000L).coerceIn(1L, 60_000L))
        }
    }
    ordered.forEach { window ->
        QuotaWindowRow(window, formatQuotaResetTime(window.resetsAtUnixSec, now))
    }
}

@Composable
private fun QuotaWindowRow(window: QuotaWindowUi, resetText: String) {
    val accent = usageSeverityColor(window.usedPercent)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                modifier = Modifier.weight(1f).padding(end = 6.dp),
                text = buildString {
                    append(window.label.ifBlank { "窗口" })
                    append(" · 剩余 ")
                    append(window.remainingPercent)
                    append("%")
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = if (window.usedPercent >= 60) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (resetText.isNotBlank()) {
                Text(
                    text = resetText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = (window.usedPercent / 100f).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
        }
    }
}
