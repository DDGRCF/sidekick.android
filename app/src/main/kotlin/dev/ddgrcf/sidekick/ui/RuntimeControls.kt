package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.quantity
import dev.ddgrcf.sidekick.i18n.tr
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MenuDefaults
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.outlined.StarBorder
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
import androidx.compose.ui.text.style.TextAlign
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
    if (t.isEmpty()) return tr(R.string.docklet_default_model)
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
    if (resetsAtUnixSec <= now.epochSecond) return tr(R.string.docklet_waiting_to_refresh)
    val reset = Instant.ofEpochSecond(resetsAtUnixSec).atZone(zone)
    val today = now.atZone(zone).toLocalDate()
    val date = when (reset.toLocalDate()) {
        today -> tr(R.string.docklet_today)
        today.plusDays(1) -> tr(R.string.docklet_tomorrow)
        else -> reset.format(DateTimeFormatter.ofPattern("MM-dd"))
    }
    return tr(R.string.docklet_resets, date, reset.format(DateTimeFormatter.ofPattern("HH:mm")))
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
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        Box(
            modifier = Modifier
                .testTag("composer_config_pill")
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = androidx.compose.ui.semantics.Role.Button,
                ) {
                    if (!hapticFiredOnPress) SidekickHaptics.click(view)
                    hapticFiredOnPress = false
                    onClick()
                },
            contentAlignment = Alignment.Center,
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
                    contentDescription = if (showRing) tr(R.string.docklet_model_and_reasoning_settings_context, ctxPercent) else tr(R.string.docklet_model_and_reasoning_settings),
                    tint = when {
                        isThinkingActive -> thinkingAccent
                        nonDefaultMode -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.secondary
                    },
                    modifier = Modifier.size(20.dp),
                )
            }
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
                text = tr(R.string.docklet_reasoning_effort),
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
        !hasDefault -> tr(R.string.docklet_set_as_default)
        matches -> tr(R.string.docklet_default_2)
        else -> tr(R.string.docklet_update_default)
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
            title = { Text(tr(R.string.docklet_update_default_2)) },
            text = {
                Text(
                    tr(R.string.docklet_current_n, config.model, config.thinkingLevel.ifBlank { tr(R.string.docklet_reasoning_off) }) +
                        tr(R.string.docklet_default_3, pick?.model.orEmpty(), pick?.thinkingLevel.orEmpty().ifBlank { tr(R.string.docklet_reasoning_off) }),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUpdate = false
                    onSave()
                }) { Text(tr(R.string.docklet_use_current_settings)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        confirmUpdate = false
                        onClear()
                    }) { Text(tr(R.string.docklet_clear_default)) }
                    TextButton(onClick = { confirmUpdate = false }) { Text(tr(R.string.docklet_back)) }
                }
            },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(tr(R.string.docklet_clear_default_2)) },
            text = { Text(tr(R.string.docklet_new_sessions_will_use_the_agent)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClear()
                }) { Text(tr(R.string.docklet_clear_default)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(tr(R.string.docklet_back)) }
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
            title = { Text(tr(R.string.docklet_allow_full_access)) },
            text = {
                Text(if (codex) tr(R.string.docklet_starting_with_the_next_input_codex)
                    else tr(R.string.docklet_starting_with_the_next_input_claude))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFull = false
                    onSelectRuntimeMode(RuntimeModeUi.FULL_ACCESS)
                }) { Text(tr(R.string.docklet_allow_full_access_2)) }
            },
            dismissButton = { TextButton(onClick = { confirmFull = false }) { Text(tr(R.string.docklet_cancel)) } },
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
                        text = tr(R.string.docklet_model_and_reasoning_controls),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (!config.cachedModelOptions &&
                    (config.model.isNotBlank() || config.availableModels.isNotEmpty() || thinkingLevels.isNotEmpty())
                ) {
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
                    Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_settings))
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
                            Text(tr(R.string.docklet_remaining_quota), style = MaterialTheme.typography.labelLarge)
                            QuotaPlaceholder(loading = refreshingUsage)
                        }
                    }
                } else if (requestedUsage == "context" && config.contextUsage == null) {
                    item(key = "missing-usage") {
                        Text(
                            text = if (refreshingUsage) tr(R.string.docklet_refreshing_usage) else tr(R.string.docklet_context_usage_unavailable),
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
                            text = if (config.cachedModelOptions) tr(R.string.docklet_cached_models)
                                else tr(R.string.docklet_choose_model, filteredModels.size),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        SidekickSearchField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = tr(R.string.docklet_search_models_or_providers),
                            clearContentDescription = tr(R.string.docklet_clear_search),
                            fieldTestTag = "settings_sheet_model_search",
                        )
                    }
                }
                if (filteredModels.isEmpty()) {
                    item(key = "models-empty") {
                        Text(
                            text = tr(R.string.docklet_no_matching_models),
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
                                enabled = !config.cachedModelOptions,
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
                                    MaterialTheme.colorScheme.primaryContainer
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
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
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
                                            contentDescription = tr(R.string.docklet_current_model),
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
                                terminalMode -> tr(R.string.docklet_terminal_mode_active)
                                refreshingUsage -> tr(R.string.docklet_loading)
                                else -> tr(R.string.docklet_model_information_unavailable)
                            }
                            Text(
                                text = modelTitle,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (terminalMode) Text(
                                text = tr(R.string.docklet_switch_to_streaming_mode_or_run),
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
                                            Text(tr(R.string.docklet_switch_to_streaming), textAlign = TextAlign.Center)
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
                                            Text(tr(R.string.docklet_terminal_model), textAlign = TextAlign.Center)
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
                            RuntimeModeUi.FULL_ACCESS -> tr(R.string.docklet_omp_startup_permissions_full_access)
                            RuntimeModeUi.AUTO_ACCEPT_EDITS -> tr(R.string.docklet_omp_startup_permissions_allow_writes)
                            RuntimeModeUi.APPROVAL_REQUIRED -> tr(R.string.docklet_omp_startup_permissions_ask_and_remember)
                            else -> tr(R.string.docklet_permissions_managed_by_omp)
                        }
                    } else tr(R.string.docklet_permissions_managed_by_agent)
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
                            changingAccess -> tr(R.string.docklet_confirming_permissions)
                            !canChange -> tr(R.string.docklet_permissions_can_change_after_the_current)
                            config.runtimeMode == RuntimeModeUi.UNSPECIFIED -> tr(R.string.docklet_permissions_current_policy_not_matched)
                            else -> tr(R.string.docklet_permissions_effective_on_next_input)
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
                            MaterialTheme.colorScheme.primaryContainer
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
                                        codex && mode == RuntimeModeUi.APPROVAL_REQUIRED -> tr(R.string.docklet_read_only_approval)
                                        codex && mode == RuntimeModeUi.AUTO -> tr(R.string.docklet_workspace_write)
                                        else -> mode.label
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = when {
                                        codex && mode == RuntimeModeUi.APPROVAL_REQUIRED -> tr(R.string.docklet_read_only_by_default_writes_require)
                                        codex && mode == RuntimeModeUi.AUTO -> tr(R.string.docklet_allow_workspace_writes_operations_outside_it)
                                        else -> mode.description
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = tr(R.string.docklet_selected_mode),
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
    val title = request.title.ifBlank { tr(R.string.docklet_tool_execution_requested) }
    var detailExpanded by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var copiedDetail by remember(request.requestId) { mutableStateOf(false) }
    LaunchedEffect(copiedDetail) {
        if (copiedDetail) {
            delay(1500)
            copiedDetail = false
        }
    }
    val clipboard = LocalClipboardManager.current
    val actions = request.approvalOptions.associate { it.id to it.label }
    val scopes = listOf("acceptForSession", "acceptAlways").filter { it in actions }
    var showScopes by remember(request.requestId) { mutableStateOf(false) }
    var confirmAlways by remember(request.requestId) { mutableStateOf(false) }
    fun label(id: String, fallback: String) = actions[id]?.takeIf { it.isNotBlank() && it != id } ?: fallback
    fun decide(id: String) {
        if (id !in actions) return
        if (id == "decline") SidekickHaptics.heavy(view) else SidekickHaptics.click(view)
        onDecision(id)
    }

    if (confirmAlways && "acceptAlways" in actions) {
        AlertDialog(
            onDismissRequest = { confirmAlways = false },
            title = { Text(tr(R.string.docklet_always_allow)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium)
                    if (request.detail.isNotBlank()) {
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = extras.codeBg,
                            border = BorderStroke(0.5.dp, extras.codeBorder),
                        ) {
                            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
                                SelectionContainer {
                                    Text(
                                        request.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 18.sp,
                                        ),
                                        color = extras.codeText,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { confirmAlways = false; decide("acceptAlways") }) {
                    Text(label("acceptAlways", tr(R.string.docklet_always_allow_2)))
                }
            },
            dismissButton = { TextButton(onClick = { confirmAlways = false }) { Text(tr(R.string.docklet_cancel)) } },
        )
    }
    Surface(
        modifier = modifier.fillMaxWidth().testTag("pending_approval_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.size(26.dp).background(extras.warningContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Shield, null, Modifier.size(15.dp), tint = extras.warning)
                }
                Text(
                    text = request.toolName.takeUnless { it.isBlank() || title.contains(it, ignoreCase = true) }
                        ?: tr(R.string.docklet_permission_confirmation),
                    style = MaterialTheme.typography.labelLarge,
                    color = extras.warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onOpenBtw != null) {
                    DockedCardBtwPill(onClick = onOpenBtw, modifier = Modifier.testTag("approval_btw_button"))
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.heightIn(max = 80.dp).verticalScroll(rememberScrollState()),
            )
            if (request.detail.isNotBlank()) {
                val scrollModifier = if (detailExpanded) {
                    Modifier
                        .heightIn(max = 140.dp)
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier
                }
                val likelyLong = request.detail.contains('\n') || request.detail.length > 72
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = extras.codeBg,
                    border = BorderStroke(0.5.dp, extras.codeBorder),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable(onClickLabel = if (detailExpanded) tr(R.string.docklet_collapse_details) else tr(R.string.docklet_expand_details)) {
                                SidekickHaptics.tick(view)
                                detailExpanded = !detailExpanded
                            }
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = request.detail,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
                            color = extras.codeText,
                            maxLines = if (detailExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(vertical = 9.dp).then(scrollModifier),
                        )
                        if (likelyLong) {
                            Icon(
                                if (detailExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp).size(18.dp),
                            )
                        }
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(request.detail))
                            SidekickHaptics.tick(view)
                            copiedDetail = true
                        }) {
                            Icon(
                                if (copiedDetail) Icons.Rounded.Check else ActionIcons.Copy,
                                tr(R.string.docklet_copy_approval_details),
                                Modifier.size(17.dp),
                                tint = if (copiedDetail) extras.runningDot else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shape = RoundedCornerShape(12.dp)
                if ("decline" in actions) {
                    Surface(
                        onClick = { decide("decline") },
                        shape = shape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, extras.hairline),
                        modifier = Modifier.weight(0.55f).heightIn(min = 48.dp),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label("decline", tr(R.string.docklet_deny)),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if ("accept" in actions) {
                    Button(
                        onClick = { decide("accept") },
                        shape = shape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(label("accept", tr(R.string.docklet_allow_once)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (scopes.isNotEmpty()) {
                    Box {
                        Surface(
                            onClick = { showScopes = true },
                            shape = shape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, extras.hairline),
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.MoreHoriz,
                                    tr(R.string.docklet_more_authorization_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showScopes,
                            onDismissRequest = { showScopes = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.5.dp, extras.hairline),
                        ) {
                            val menuColors = MenuDefaults.itemColors(
                                leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            scopes.forEach { id ->
                                val isAlways = id == "acceptAlways"
                                DropdownMenuItem(
                                    colors = menuColors,
                                    leadingIcon = {
                                        Icon(
                                            if (isAlways) Icons.Rounded.AllInclusive else Icons.Rounded.VerifiedUser,
                                            null,
                                            Modifier.size(19.dp),
                                        )
                                    },
                                    text = { Text(label(id, if (isAlways) tr(R.string.docklet_always_allow_2) else tr(R.string.docklet_allow_for_this_session))) },
                                    onClick = {
                                        showScopes = false
                                        if (isAlways) confirmAlways = true else decide(id)
                                    },
                                )
                            }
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
                text = tr(R.string.docklet_aside),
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
                        preview.optionIndex != null -> tr(R.string.docklet_option, preview.optionIndex + 1)
                        preview.header.isNotBlank() -> preview.header.trim()
                        else -> tr(R.string.docklet_question_details)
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
                                    text = tr(R.string.docklet_related_question),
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
                        Text(tr(R.string.docklet_close))
                    }
                    if (preview.canSelect && preview.onSelect != null) {
                        FilledTonalButton(
                            onClick = {
                                preview.onSelect.invoke()
                                onDismiss()
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                        ) {
                            Text(if (preview.isSelected) tr(R.string.docklet_selected) else tr(R.string.docklet_select_this_option))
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
    val urgent = seconds <= 10
    Surface(
        shape = RoundedCornerShape(50),
        color = if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    ) {
        Text(
            if (seconds == 0L) tr(R.string.docklet_ended) else "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
            ),
            color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun DockedUserInputCard(
    request: RuntimeRequestUi,
    onSubmit: (answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    expandSignal: Int = 0,
    inTimeline: Boolean = false,
    onOpenBtw: (() -> Unit)? = null,
) {
    val extras = SidekickThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.42f).dp.coerceIn(140.dp, 360.dp)

    val compact = inTimeline && (request.questions.size > 2 || request.questions.any {
        it.options.size > 5 || it.question.length > 200
    })
    var collapsed by rememberSaveable(request.requestId) { mutableStateOf(compact) }
    var lastSignal by rememberSaveable(request.requestId) { mutableStateOf(expandSignal) }
    fun submit(cancel: Boolean) {
        onSubmit(if (cancel) emptyList() else request.answers(), cancel)
    }
    var expandedSheet by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var hoverPreview by remember(request.requestId) { mutableStateOf<QuestionHoverPreview?>(null) }

    val cardTitle = request.title.takeUnless {
        it.isBlank() || it == request.questions.firstOrNull()?.question || it == "是否允许使用该工具？"
    } ?: if (request.blocking) tr(R.string.docklet_please_answer) else tr(R.string.docklet_optional_questions)
    val selectedMap = request.selections
    val customMap = request.custom
    val answeredCount = request.questions.count { q ->
        !selectedMap[q.id].isNullOrEmpty() || !customMap[q.id].isNullOrBlank()
    }
    val canSubmit = request.validAnswers(request.answers())
    var page by rememberSaveable(request.requestId) { mutableStateOf(0) }
    val index = page.coerceIn(0, request.questions.lastIndex.coerceAtLeast(0))
    val current = request.questions.getOrNull(index)
    val currentAnswered = current != null &&
        (!selectedMap[current.id].isNullOrEmpty() || !customMap[current.id].isNullOrBlank())

    LaunchedEffect(request.requestId, collapsed) {
        dev.ddgrcf.sidekick.util.ChatTrace.i("question.card", "collapsed=$collapsed count=${request.questions.size} options=${request.questions.sumOf { it.options.size }}")
    }
    LaunchedEffect(expandSignal) {
        if (expandSignal != lastSignal) {
            lastSignal = expandSignal
            if (compact) expandedSheet = true else collapsed = false
        }
    }

    hoverPreview?.let { preview ->
        QuestionDetailHoverDialog(
            preview = preview,
            onDismiss = { hoverPreview = null },
        )
    }

    @Composable
    fun QuestionsListBody(listModifier: Modifier, allQuestions: Boolean = false) {
        LazyColumn(
            modifier = listModifier,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                if (allQuestions) request.questions else listOfNotNull(current),
                key = { position, _ -> if (allQuestions) position else index },
            ) { position, q ->
                val fieldIndex = if (allQuestions) position else index
                val prompt = q.question
                val multiple = q.multiSelect
                val choices = q.options
                val inputLabel = when {
                    q.options.isEmpty() -> tr(R.string.docklet_enter_an_answer)
                    q.allowCustomAnswer -> tr(R.string.docklet_other_answer)
                    else -> null
                }
                val chosen = selectedMap[q.id].orEmpty()
                val customText = customMap[q.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (allQuestions) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                q.header.ifBlank { tr(R.string.docklet_question, position + 1) },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f),
                            )
                            if (multiple) Text(tr(R.string.docklet_multiple_choice), style = MaterialTheme.typography.labelSmall)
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
                                        question = prompt,
                                    )
                                },
                            ),
                    ) {
                        MarkdownContent(
                            md = prompt,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = {},
                        )
                    }
                    choices.forEachIndexed { optIdx, opt ->
                        val value = opt.id.ifBlank { opt.label }
                        val isPicked = value in chosen
                        val pickOption = {
                            SidekickHaptics.tick(view)
                            selectedMap[q.id] = if (multiple) {
                                if (isPicked) chosen - value else chosen + value
                            } else {
                                setOf(value)
                            }
                            if (!multiple) {
                                customMap.remove(q.id)
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("docked_question_option_$optIdx")
                                .semantics { selected = isPicked; role = if (multiple) Role.Checkbox else Role.RadioButton }
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = pickOption,
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        hoverPreview = QuestionHoverPreview(
                                            header = q.header,
                                            question = prompt,
                                            optionIndex = optIdx,
                                            optionLabel = opt.label,
                                            optionDescription = opt.description,
                                            optionPreview = opt.preview,
                                            canSelect = true,
                                            isSelected = isPicked,
                                            onSelect = {
                                                if (!isPicked || !multiple) {
                                                    pickOption()
                                                }
                                            },
                                        )
                                    },
                                ),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.45f),
                            border = BorderStroke(
                                width = if (isPicked) 1.dp else 0.5.dp,
                                color = if (isPicked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = when {
                                        multiple && isPicked -> Icons.Rounded.CheckBox
                                        multiple -> Icons.Rounded.CheckBoxOutlineBlank
                                        isPicked -> Icons.Rounded.RadioButtonChecked
                                        else -> Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = if (isPicked) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(18.dp),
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
                                        color = if (isPicked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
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
                    if (inputLabel != null) {
                        OutlinedTextField(
                            value = customText,
                            onValueChange = {
                                customMap[q.id] = it
                                if (!multiple && it.isNotBlank()) {
                                    selectedMap.remove(q.id)
                                }
                            },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(17.dp)) },
                            placeholder = { Text(inputLabel) },
                            maxLines = 4,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().testTag("answer_field_$fieldIndex"),
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun ActionBar(allQuestions: Boolean = false) {
        val hasNext = !allQuestions && index < request.questions.lastIndex
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (request.dismissible) {
                TextButton(onClick = {
                    SidekickHaptics.tick(view)
                    submit(true)
                }) { Text(tr(R.string.docklet_cancel)) }
            }
            if (!allQuestions && index > 0) {
                TextButton(onClick = { page = index - 1 }) { Text(tr(R.string.docklet_previous_2)) }
            }
            Button(
                enabled = if (hasNext) currentAnswered else canSubmit,
                onClick = {
                    SidekickHaptics.click(view)
                    if (hasNext) page = index + 1 else submit(false)
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Text(if (hasNext) tr(R.string.docklet_next_steps) else tr(R.string.docklet_submit_answer))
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
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            SidekickHaptics.tick(view)
                            expandedSheet = false
                        },
                        modifier = Modifier.testTag("close_answer_sheet").defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_collapse_full_screen_answers))
                    }
                }
                QuestionsListBody(
                    listModifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    allQuestions = true,
                )
                ActionBar(allQuestions = true)
            }
        }
    }

    if (collapsed) {
        Surface(
            onClick = {
                SidekickHaptics.tick(view)
                if (compact) expandedSheet = true else collapsed = false
            },
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("pending_user_input_pill"),
            shape = RoundedCornerShape(14.dp),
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
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (compact) {
                        Text(
                            request.questions.first().question.ifBlank { cardTitle },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        if (compact && answeredCount == 0) tr(R.string.chat_open_form, request.questions.size)
                        else tr(R.string.docklet_continue_answering_completed, answeredCount, request.questions.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandLess,
                    contentDescription = tr(R.string.docklet_expand_question_card),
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
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.QuestionAnswer, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = (current?.header?.takeIf { it.isNotBlank() } ?: cardTitle) +
                        if (current?.multiSelect == true) tr(R.string.docklet_multiple_choice_2) else "",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (request.questions.size > 1) {
                    Text(
                        text = "${index + 1} / ${request.questions.size}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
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
                        contentDescription = tr(R.string.docklet_expand_answers_full_screen),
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
                        contentDescription = tr(R.string.docklet_collapse_question_card),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (request.questions.size > 1) {
                val questionProgress by animateFloatAsState(
                    targetValue = (index + 1).toFloat() / request.questions.size,
                    animationSpec = tween(SidekickMotion.Control),
                    label = "questionProgress",
                )
                LinearProgressIndicator(
                    progress = { questionProgress },
                    modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = extras.hairline,
                    drawStopIndicator = {},
                )
            }

            androidx.compose.runtime.key(request.requestId, index) {
                QuestionsListBody(
                    listModifier = Modifier
                        .fillMaxWidth()
                        .then(if (inTimeline) Modifier.weight(1f, fill = false) else Modifier)
                        .heightIn(max = maxListHeight)
                        .testTag("user_input_questions_list"),
                )
            }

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
                        label = tr(R.string.docklet_insert_change_summary),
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
                        label = tr(R.string.docklet_view_all_full_screen),
                        emphasized = workspaceContext.changedFiles.isEmpty(),
                        onClick = {
                            val allLines = parseSinglePatchSnippet(workspaceContext.gitDiff)
                            fullscreenPayload = Triple(
                                tr(R.string.docklet_all_changes, workspaceContext.gitBranch.ifBlank { "HEAD" }),
                                quantity(R.plurals.docklet_files, workspaceContext.changedFiles.size),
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
                            loading -> tr(R.string.docklet_reading_workspace)
                            workspaceContext.cwd.isBlank() -> tr(R.string.docklet_unable_to_get_working_directory_refresh)
                            workspaceContext.gitBranch.isBlank() -> tr(R.string.docklet_no_git_branch_found_in_the)
                            else -> tr(R.string.docklet_the_workspace_is_clean_no_uncommitted)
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
                                    MaterialTheme.colorScheme.primaryContainer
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
                                        contentDescription = if (isExpanded) tr(R.string.docklet_collapse_file_diff) else tr(R.string.docklet_expand_file_diff),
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
                                            loading -> tr(R.string.docklet_loading_file_diff_preview)
                                            f.status == "D" -> tr(R.string.docklet_this_file_was_deleted)
                                            else -> tr(R.string.docklet_no_text_diff_available_for_preview)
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
fun WorkspaceContextSheet(
    workspaceContext: WorkspaceContextUi,
    loading: Boolean,
    initialTab: String = "diff",
    onRefresh: (includeDiff: Boolean) -> Unit,
    onAttachDiffSummary: () -> Unit,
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
    var selectedTab by remember(initialTab) { mutableStateOf(if (initialTab == "files") "files" else "diff") }

    val changedCount = workspaceContext.changedFiles.size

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
                            append(tr(R.string.docklet_workspace))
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
                    val subtitle = workspaceContext.cwd
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                RefreshIconButton(
                    refreshing = loading,
                    contentDescription = tr(R.string.docklet_refresh_workspace_context),
                    onClick = {
                        SidekickHaptics.click(view)
                        if (selectedTab == "files") {
                            onReloadFileBrowser()
                            onRefresh(true)
                        } else {
                            onRefresh(selectedTab == "diff")
                        }
                    },
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_close_workspace))
                }
            }

            WorkspaceSheetSegmentedTabs(
                selectedTab = selectedTab,
                changedCount = changedCount,
                onSelectDiff = {
                    selectedTab = "diff"
                    if (workspaceContext.gitDiff.isBlank()) {
                        onRefresh(true)
                    }
                },
                onSelectFiles = { selectedTab = "files" },
            )

            if (selectedTab == "files") {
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
    onSelectDiff: () -> Unit,
    onSelectFiles: () -> Unit,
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
            WorkspaceSegmentTab(
                label = if (changedCount > 0) tr(R.string.docklet_changes_diff, changedCount) else tr(R.string.docklet_changes_diff_2),
                icon = Icons.Rounded.Code,
                selected = diffSelected,
                onClick = onSelectDiff,
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_sheet_tab_diff"),
            )
            WorkspaceSegmentTab(
                label = tr(R.string.docklet_file),
                icon = OpenFolderIcon,
                selected = filesSelected,
                onClick = onSelectFiles,
                modifier = Modifier
                    .weight(1f)
                    .testTag("workspace_sheet_tab_files"),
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
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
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
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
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
                textAlign = TextAlign.Center,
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
                                    text = tr(R.string.docklet_context),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (hasBreakdown) {
                                    Icon(
                                        imageVector = if (showTokenDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = if (showTokenDetails) tr(R.string.docklet_collapse_details_2) else tr(R.string.docklet_expand_details_2),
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
                                        isCompacting -> tr(R.string.docklet_compacting_context)
                                        isRunning -> tr(R.string.docklet_cannot_compact_while_running)
                                        else -> tr(R.string.docklet_compact_context)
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
                        if (usage.inputTokens > 0L) add(tr(R.string.docklet_input, formatCompactTokens(usage.inputTokens)))
                        if (usage.cacheReadTokens > 0L) add(tr(R.string.docklet_cache, formatCompactTokens(usage.cacheReadTokens)))
                        if (usage.outputTokens > 0L) add(tr(R.string.docklet_output, formatCompactTokens(usage.outputTokens)))
                        if (usage.hasCost) add(String.format(Locale.US, tr(R.string.docklet_cost_3f), usage.costUsd))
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
                                text = if (activeQuota.windows.isEmpty() && activeQuota.plan.isNotBlank()) tr(R.string.docklet_subscription_plan) else tr(R.string.docklet_remaining_quota),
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
    SettingsTactileIconButton(
        onClick = onClick,
        enabled = !refreshing,
        highlighted = refreshing,
        dimWhenDisabled = false,
        contentDescription = if (refreshing) tr(R.string.docklet_refreshing_quota_and_usage) else tr(R.string.docklet_refresh_quota_and_usage),
        modifier = modifier.testTag("settings_refresh_usage_button"),
    ) { contentColor ->
        RefreshIcon(refreshing, contentDescription = null, tint = contentColor, modifier = Modifier.size(18.dp))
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
                    append(window.label.ifBlank { tr(R.string.docklet_window) })
                    append(tr(R.string.docklet_remaining))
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
