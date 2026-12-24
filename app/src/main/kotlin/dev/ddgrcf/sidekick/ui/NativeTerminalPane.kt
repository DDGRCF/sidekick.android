package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.theme.DarkColorScheme
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.view.inputmethod.InputMethodManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.vm.NativeTerminalState
import dev.ddgrcf.sidekick.vm.PtyOutputChunk
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.connectbot.terminal.ModifierManager
import org.connectbot.terminal.SelectionController
import org.connectbot.terminal.Terminal
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.TerminalEmulatorFactory
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

internal val TerminalCanvasBg = Color(0xFF0D1117)
internal val TerminalCanvasFg = Color(0xFFE6EDF3)
internal val TerminalChromeBg = Color(0xFF141920)
internal val TerminalChromeBorder = Color(0xFF232B36)
private val TerminalSurfaceElevated = Color(0xFF1B222C)
private val TerminalKeyBg = Color(0xFF1D2430)
private val TerminalKeyActiveBg = DarkColorScheme.primaryContainer
private val TerminalKeyActiveFg = DarkColorScheme.onPrimaryContainer
internal val TerminalKeyFg = Color(0xFFE6EDF3)
private val TerminalMutedFg = Color(0xFF8B949E)
private val TerminalConnectedGreen = Color(0xFF3FB950)
private val TerminalConnectingAmber = Color(0xFFD29922)

// Crisp Catppuccin-Mocha-aligned 16-color ANSI palette for maximum legibility on dark canvas.
private val TerminalAnsiPalette = intArrayOf(
    0xFF45475A.toInt(), // 0 black
    0xFFF38BA8.toInt(), // 1 red
    0xFFA6E3A1.toInt(), // 2 green
    0xFFF9E2AF.toInt(), // 3 yellow
    0xFF89B4FA.toInt(), // 4 blue
    0xFFF5C2E7.toInt(), // 5 magenta
    0xFF94E2D5.toInt(), // 6 cyan
    0xFFBAC2DE.toInt(), // 7 white
    0xFF585B70.toInt(), // 8 bright black
    0xFFF38BA8.toInt(), // 9 bright red
    0xFFA6E3A1.toInt(), // 10 bright green
    0xFFF9E2AF.toInt(), // 11 bright yellow
    0xFF89B4FA.toInt(), // 12 bright blue
    0xFFF5C2E7.toInt(), // 13 bright magenta
    0xFF94E2D5.toInt(), // 14 bright cyan
    0xFFE6EDF3.toInt(), // 15 bright white
)

private class TerminalStickyModifiers : ModifierManager {
    var ctrlState by mutableStateOf(false)
    var altState by mutableStateOf(false)
    var shiftState by mutableStateOf(false)

    override fun isCtrlActive(): Boolean = ctrlState
    override fun isAltActive(): Boolean = altState
    override fun isShiftActive(): Boolean = shiftState

    override fun clearTransients() {
        ctrlState = false
        altState = false
        shiftState = false
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NativeTerminalPane(
    sessionId: String,
    tool: String,
    isRpcSession: Boolean,
    terminalState: NativeTerminalState,
    ptyOutputEvents: SharedFlow<PtyOutputChunk>?,
    onSendPtyBytes: (ByteArray) -> Unit,
    onResizePty: (cols: Int, rows: Int, force: Boolean) -> Unit,
    onToggleForceFit: (phoneCols: Int, phoneRows: Int) -> Unit,
    onSwitchToTerminal: (cols: Int, rows: Int) -> Unit,
    onReturnToChat: (() -> Unit)? = null,
    onCopyToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    fontId: String = "",
    initialFontSize: Float = 11.5f,
    onFontSizeChange: (Float) -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val uriHandler = LocalUriHandler.current

    if (isRpcSession) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(TerminalCanvasBg),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = DarkColorScheme.primary,
                )
                Text(
                    text = tr(R.string.docklet_switching_terminal),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TerminalKeyFg,
                )
            }
        }
        return
    }

    val modifiers = remember(sessionId) { TerminalStickyModifiers() }
    val focusRequester = remember(sessionId) { FocusRequester() }
    val density = LocalDensity.current
    var showSoftKeyboard by remember(sessionId) { mutableStateOf(false) }
    var userRequestedKeyboard by remember(sessionId) { mutableStateOf(false) }
    var selectionController by remember(sessionId) { mutableStateOf<SelectionController?>(null) }
    var measuredPhoneCols by remember(sessionId) { mutableIntStateOf(60) }

    // Clear any stale IME state left over from the chat composer on first entry into Terminal.
    LaunchedEffect(sessionId) {
        if (!userRequestedKeyboard) {
            (context as? Activity)?.window?.let { win ->
                WindowCompat.getInsetsController(win, view).hide(WindowInsetsCompat.Type.ime())
            }
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }
    var measuredPhoneRows by remember(sessionId) { mutableIntStateOf(28) }
    var hasMeasuredPhoneSize by remember(sessionId) { mutableStateOf(false) }
    val suppressEmulatorResize = remember(sessionId) { AtomicBoolean(false) }
    var fontSizeSp by remember(sessionId, initialFontSize) { mutableFloatStateOf(initialFontSize) }
    val terminalTypeface by produceState(android.graphics.Typeface.MONOSPACE, fontId) {
        value = if (fontId.isBlank()) android.graphics.Typeface.MONOSPACE else
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { TerminalFonts.typeface(context, fontId) }
    }
    var fontSizeApplyGen by remember(sessionId) { mutableIntStateOf(0) }

    val useDesktopFixedSize = terminalState.attachedLocally &&
        !terminalState.forceFitPhone &&
        terminalState.remoteCols >= 20 &&
        terminalState.remoteRows >= 8
    val forcedSize: Pair<Int, Int>? = if (useDesktopFixedSize) {
        terminalState.remoteRows to terminalState.remoteCols
    } else {
        null
    }

    val latestSendPtyBytes by rememberUpdatedState(onSendPtyBytes)
    val latestCopyToast by rememberUpdatedState(onCopyToast)
    val latestOnResizePty by rememberUpdatedState(onResizePty)
    val latestUseDesktopFixedSize by rememberUpdatedState(useDesktopFixedSize)
    val latestForceFitPhone by rememberUpdatedState(terminalState.forceFitPhone)

    // Create libvterm emulator safely; falls back gracefully on host JVM (Robolectric) without ARM64 JNI.
    val emulator: TerminalEmulator? = remember(sessionId) {
        runCatching {
            TerminalEmulatorFactory.create(
                initialRows = 28,
                initialCols = 60,
                defaultForeground = TerminalCanvasFg,
                defaultBackground = TerminalCanvasBg,
                onKeyboardInput = { bytes ->
                    if (bytes.isNotEmpty()) {
                        latestSendPtyBytes(bytes)
                    }
                },
                onBell = {
                    SidekickHaptics.tick(view)
                },
                onResize = { dims ->
                    if (suppressEmulatorResize.get()) {
                        return@create
                    }
                    if (dims.columns >= 20 && dims.rows >= 8) {
                        measuredPhoneCols = dims.columns
                        measuredPhoneRows = dims.rows
                        hasMeasuredPhoneSize = true
                    }
                },
                onClipboardCopy = { copied ->
                    if (copied.isNotEmpty()) {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("terminal", copied))
                        latestCopyToast(tr(R.string.docklet_terminal_selection_copied))
                    }
                },
                autoDetectUrls = true,
                boldAsBright = true,
            ).apply {
                applyColorScheme(
                    TerminalAnsiPalette,
                    0xFFE6EDF3.toInt(),
                    0xFF0D1117.toInt(),
                )
            }
        }.getOrNull()
    }

    val selecting = selectionController?.isSelectionActive == true
    BackHandler(enabled = selecting) { selectionController?.clearSelection() }
    val paste: () -> Unit = {
        SidekickHaptics.click(view)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) {
            latestCopyToast(tr(R.string.docklet_clipboard_is_empty))
        } else {
            selectionController?.clearSelection()
            if (emulator != null) emulator.pasteText(text)
            else latestSendPtyBytes(text.toByteArray(Charsets.UTF_8))
        }
    }

    DisposableEffect(emulator) {
        onDispose {
            runCatching { emulator?.close() }
        }
    }

    // Feed live VT100 byte stream from Go Bridge into libvterm.
    LaunchedEffect(emulator, ptyOutputEvents) {
        val emu = emulator ?: return@LaunchedEffect
        val flow = ptyOutputEvents ?: return@LaunchedEffect
        flow.collect { chunk ->
            if (chunk.data.isEmpty()) return@collect
            if (chunk.reset) {
                suppressEmulatorResize.set(true)
                try {
                    if (latestUseDesktopFixedSize && chunk.cols >= 20 && chunk.rows >= 8) {
                        val curDims = emu.dimensions
                        if (curDims.rows != chunk.rows || curDims.columns != chunk.cols) {
                            runCatching { emu.resize(chunk.rows, chunk.cols) }
                        }
                    } else if (hasMeasuredPhoneSize && measuredPhoneCols >= 20 && measuredPhoneRows >= 8) {
                        val curDims = emu.dimensions
                        if (curDims.rows != measuredPhoneRows || curDims.columns != measuredPhoneCols) {
                            runCatching { emu.resize(measuredPhoneRows, measuredPhoneCols) }
                        }
                    }
                    emu.clearScreen()
                    emu.writeInput(chunk.data, 0, chunk.data.size)
                } finally {
                    suppressEmulatorResize.set(false)
                }
                // If the initial server snapshot arrived at fallback 80x24 while phone dimensions
                // are already known, immediately push the phone dimensions so tmux fills the screen.
                if (
                    !latestUseDesktopFixedSize &&
                    hasMeasuredPhoneSize &&
                    measuredPhoneCols >= 20 &&
                    measuredPhoneRows >= 8 &&
                    (chunk.cols != measuredPhoneCols || chunk.rows != measuredPhoneRows)
                ) {
                    latestOnResizePty(measuredPhoneCols, measuredPhoneRows, latestForceFitPhone)
                }
            } else {
                emu.writeInput(chunk.data, 0, chunk.data.size)
            }
        }
    }

    // Debounce measured dimension updates so IME animations & candidate-bar toggles settle cleanly
    // into a single PtyResizeRequest without triggering mid-typing screen repaints.
    LaunchedEffect(
        terminalState.streamConnected,
        terminalState.forceFitPhone,
        useDesktopFixedSize,
        hasMeasuredPhoneSize,
        measuredPhoneCols,
        measuredPhoneRows,
    ) {
        if (!terminalState.streamConnected || !hasMeasuredPhoneSize) return@LaunchedEffect
        if (useDesktopFixedSize && !terminalState.forceFitPhone) return@LaunchedEffect
        if (measuredPhoneCols >= 20 && measuredPhoneRows >= 8) {
            delay(220L)
            onResizePty(measuredPhoneCols, measuredPhoneRows, terminalState.forceFitPhone)
        }
    }

    // Guard IME padding behind both explicit keyboard state AND live system IME visibility:
    // on first switch from chat, stale WindowInsets.ime can linger even with no visible keyboard,
    // which previously shoved the extra-keys bar up over a blank dark gap.
    val imeVisible = WindowInsets.isImeVisible
    val activeBottomInsets = if (showSoftKeyboard && imeVisible) {
        WindowInsets.ime.union(WindowInsets.navigationBars)
    } else {
        WindowInsets.navigationBars
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(TerminalCanvasBg)
            .windowInsetsPadding(activeBottomInsets)
            .testTag("native_terminal_pane"),
    ) {
        TerminalStatusStrip(
            terminalState = terminalState,
            displayCols = if (useDesktopFixedSize) terminalState.remoteCols else measuredPhoneCols,
            displayRows = if (useDesktopFixedSize) terminalState.remoteRows else measuredPhoneRows,
            useDesktopFixedSize = useDesktopFixedSize,
            onToggleForceFit = {
                SidekickHaptics.click(view)
                onToggleForceFit(measuredPhoneCols, measuredPhoneRows)
            },
            onZoomOut = {
                SidekickHaptics.tick(view)
                val next = (fontSizeSp - 1.0f).coerceIn(7.5f, 22f)
                if (next != fontSizeSp) {
                    onFontSizeChange(next)
                    fontSizeSp = next
                    fontSizeApplyGen++
                }
            },
            onZoomIn = {
                SidekickHaptics.tick(view)
                val next = (fontSizeSp + 1.0f).coerceIn(7.5f, 22f)
                if (next != fontSizeSp) {
                    onFontSizeChange(next)
                    fontSizeSp = next
                    fontSizeApplyGen++
                }
            },
        )

        val scrollStepPx = with(density) { 18.dp.toPx() }
        val scrollScope = rememberCoroutineScope()
        var flingJob by remember(sessionId) { mutableStateOf<Job?>(null) }
        DisposableEffect(sessionId) {
            onDispose { flingJob?.cancel() }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(TerminalCanvasBg)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .pointerInput(emulator, scrollStepPx) {
                    if (emulator == null) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        // Touching the terminal stops any in-flight momentum scroll immediately.
                        flingJob?.cancel()
                        flingJob = null
                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)
                        var totalX = 0f
                        var totalY = 0f
                        var accumY = 0f
                        var verticalScrollActive = false
                        var multiTouch = false
                        val touchSlop = viewConfiguration.touchSlop

                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            if (event.changes.size > 1) {
                                multiTouch = true
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (multiTouch) continue
                            if (selectionController?.isSelectionActive == true) continue

                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val delta = change.positionChange()
                            totalX += delta.x
                            totalY += delta.y
                            if (!verticalScrollActive) {
                                if (abs(totalY) > touchSlop && abs(totalY) > abs(totalX) * 1.25f) {
                                    verticalScrollActive = true
                                    accumY = totalY
                                }
                            } else {
                                accumY += delta.y
                            }

                            if (verticalScrollActive && abs(accumY) >= scrollStepPx) {
                                val steps = (abs(accumY) / scrollStepPx).toInt().coerceAtMost(6)
                                if (steps > 0) {
                                    // Natural touch scroll: drag down -> scroll up (wheel up 64); drag up -> scroll down (wheel down 65).
                                    val wheelUp = accumY > 0f
                                    accumY -= if (wheelUp) steps * scrollStepPx else -steps * scrollStepPx
                                    latestSendPtyBytes(buildSgrWheelSequence(wheelUp = wheelUp, steps = steps))
                                }
                            }
                        }

                        // Launch smooth physics-based momentum decay after finger release.
                        if (verticalScrollActive && !multiTouch && selectionController?.isSelectionActive != true) {
                            val initialVelocityY = velocityTracker.calculateVelocity().y.coerceIn(-9000f, 9000f)
                            if (abs(initialVelocityY) > 140f) {
                                val carry = accumY
                                flingJob = scrollScope.launch {
                                    var prev = 0f
                                    var flingAccum = carry
                                    AnimationState(
                                        initialValue = 0f,
                                        initialVelocity = initialVelocityY,
                                    ).animateDecay(
                                        exponentialDecay(frictionMultiplier = 1.55f),
                                    ) {
                                        val stepDelta = value - prev
                                        prev = value
                                        flingAccum += stepDelta
                                        if (abs(flingAccum) >= scrollStepPx) {
                                            val steps = (abs(flingAccum) / scrollStepPx).toInt().coerceAtMost(4)
                                            if (steps > 0) {
                                                val wheelUp = flingAccum > 0f
                                                flingAccum -= if (wheelUp) steps * scrollStepPx else -steps * scrollStepPx
                                                latestSendPtyBytes(buildSgrWheelSequence(wheelUp = wheelUp, steps = steps))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
        ) {
            if (emulator != null) {
                key(fontSizeApplyGen, fontId) {
                    TerminalSelectionTheme(onFeedback = onCopyToast) {
                        Terminal(
                            terminalEmulator = emulator,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("native_terminal_canvas"),
                            typeface = terminalTypeface,
                            initialFontSize = fontSizeSp.sp,
                            minFontSize = 7.5.sp,
                            maxFontSize = 22.sp,
                            backgroundColor = TerminalCanvasBg,
                            foregroundColor = TerminalCanvasFg,
                            selectionBackgroundColor = DarkColorScheme.primary,
                            selectionForegroundColor = DarkColorScheme.onPrimary,
                            keyboardEnabled = true,
                            showSoftKeyboard = showSoftKeyboard,
                            focusRequester = focusRequester,
                            forcedSize = forcedSize,
                            modifierManager = modifiers,
                            onSelectionControllerAvailable = { controller ->
                                selectionController = controller
                            },
                            onTerminalTap = {
                                userRequestedKeyboard = true
                                if (!showSoftKeyboard) {
                                    showSoftKeyboard = true
                                }
                                runCatching { focusRequester.requestFocus() }
                            },
                            onImeVisibilityChanged = { visible ->
                                if (!visible) {
                                    showSoftKeyboard = false
                                    userRequestedKeyboard = false
                                } else if (userRequestedKeyboard) {
                                    showSoftKeyboard = true
                                }
                            },
                            onHyperlinkClick = { url ->
                                runCatching { uriHandler.openUri(url) }
                            },
                            onPasteRequest = paste,
                        )
                    }
                }
            } else {
                // Fallback for host-JVM Robolectric tests where native libjni_cb_term.so is unavailable.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .testTag("native_terminal_fallback"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (terminalState.streamConnected) tr(R.string.docklet_connected) else tr(R.string.docklet_connecting_3),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = TerminalMutedFg,
                    )
                }
            }

            if (!terminalState.streamConnected && emulator != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = TerminalChromeBg.copy(alpha = 0.94f),
                    border = BorderStroke(0.5.dp, TerminalChromeBorder),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = DarkColorScheme.primary,
                        )
                        Text(
                            text = tr(R.string.docklet_connecting_terminal),
                            style = MaterialTheme.typography.labelMedium,
                            color = TerminalKeyFg,
                        )
                    }
                }
            }
        }

        TerminalExtraKeysBar(
            ctrlActive = modifiers.ctrlState,
            altActive = modifiers.altState,
            showSoftKeyboard = showSoftKeyboard,
            onToggleCtrl = {
                SidekickHaptics.tick(view)
                modifiers.ctrlState = !modifiers.ctrlState
            },
            onToggleAlt = {
                SidekickHaptics.tick(view)
                modifiers.altState = !modifiers.altState
            },
            onSendBytes = { bytes ->
                SidekickHaptics.tick(view)
                onSendPtyBytes(bytes)
                modifiers.clearTransients()
            },
            selecting = selecting,
            onPaste = paste,
            onToggleKeyboard = {
                SidekickHaptics.tick(view)
                val next = !showSoftKeyboard
                userRequestedKeyboard = next
                showSoftKeyboard = next
                if (next) {
                    runCatching { focusRequester.requestFocus() }
                } else {
                    (context as? Activity)?.window?.let { win ->
                        WindowCompat.getInsetsController(win, view).hide(WindowInsetsCompat.Type.ime())
                    }
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(view.windowToken, 0)
                }
            },
        )
    }
}

@Composable
private fun TerminalStatusStrip(
    terminalState: NativeTerminalState,
    displayCols: Int,
    displayRows: Int,
    useDesktopFixedSize: Boolean,
    onToggleForceFit: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
) {
    Surface(
        color = TerminalChromeBg,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("terminal_status_strip"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = TerminalSurfaceElevated,
                    border = BorderStroke(0.5.dp, TerminalChromeBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = TerminalIcon,
                            contentDescription = if (terminalState.streamConnected) tr(R.string.docklet_terminal_connected) else tr(R.string.docklet_terminal_connecting),
                            tint = if (terminalState.streamConnected) TerminalConnectedGreen else TerminalConnectingAmber,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = if (useDesktopFixedSize) {
                                tr(R.string.docklet_desktop, displayCols, displayRows)
                            } else {
                                "tmux ${displayCols}×${displayRows}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = TerminalKeyFg,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                if (terminalState.attachedLocally) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (terminalState.forceFitPhone) {
                            TerminalKeyActiveBg
                        } else {
                            TerminalSurfaceElevated
                        },
                        border = BorderStroke(
                            0.5.dp,
                            if (terminalState.forceFitPhone) TerminalKeyActiveFg else TerminalChromeBorder,
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleForceFit)
                            .testTag("terminal_fit_toggle"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (terminalState.forceFitPhone) Icons.Rounded.FitScreen else Icons.Rounded.Monitor,
                                contentDescription = null,
                                tint = if (terminalState.forceFitPhone) TerminalKeyActiveFg else TerminalKeyFg,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = if (terminalState.forceFitPhone) tr(R.string.docklet_phone_width) else tr(R.string.docklet_desktop_width),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (terminalState.forceFitPhone) TerminalKeyActiveFg else TerminalKeyFg,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (!useDesktopFixedSize) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TerminalSurfaceElevated,
                        border = BorderStroke(0.5.dp, TerminalChromeBorder),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clickable(onClick = onZoomOut)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "A-",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = TerminalKeyFg,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(0.5.dp)
                                    .height(14.dp)
                                    .background(TerminalChromeBorder),
                            )
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clickable(onClick = onZoomIn)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "A+",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = TerminalKeyFg,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(TerminalChromeBorder),
            )
        }
    }
}

@Composable
private fun TerminalExtraKeysBar(
    ctrlActive: Boolean,
    altActive: Boolean,
    showSoftKeyboard: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onSendBytes: (ByteArray) -> Unit,
    selecting: Boolean,
    onPaste: () -> Unit,
    onToggleKeyboard: () -> Unit,
) {
    Surface(
        color = TerminalChromeBg,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("terminal_extra_keys_bar"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(TerminalChromeBorder),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TerminalKeyCap(label = "ESC", onClick = { onSendBytes(byteArrayOf(0x1B)) })
                    TerminalKeyCap(label = "TAB", onClick = { onSendBytes(byteArrayOf(0x09)) })
                    TerminalKeyCap(label = "CTRL", active = ctrlActive, onClick = onToggleCtrl)
                    TerminalKeyCap(label = "ALT", active = altActive, onClick = onToggleAlt)
                    TerminalKeyCap(label = "^C", onClick = { onSendBytes(byteArrayOf(0x03)) })
                    TerminalKeyIconCap(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = tr(R.string.docklet_left_arrow),
                        onClick = { onSendBytes("\u001B[D".toByteArray()) },
                    )
                    TerminalKeyIconCap(
                        icon = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = tr(R.string.docklet_down_arrow),
                        onClick = { onSendBytes("\u001B[B".toByteArray()) },
                    )
                    TerminalKeyIconCap(
                        icon = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = tr(R.string.docklet_up_arrow),
                        onClick = { onSendBytes("\u001B[A".toByteArray()) },
                    )
                    TerminalKeyIconCap(
                        icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = tr(R.string.docklet_right_arrow),
                        onClick = { onSendBytes("\u001B[C".toByteArray()) },
                    )
                    TerminalKeyCap(label = "/", onClick = { onSendBytes("/".toByteArray()) })
                    TerminalKeyCap(label = "-", onClick = { onSendBytes("-".toByteArray()) })
                    TerminalKeyCap(label = "|", onClick = { onSendBytes("|".toByteArray()) })
                    TerminalKeyCap(label = "HOME", onClick = { onSendBytes("\u001B[H".toByteArray()) })
                    TerminalKeyCap(label = "END", onClick = { onSendBytes("\u001B[F".toByteArray()) })
                    TerminalKeyCap(label = "PGUP", onClick = { onSendBytes("\u001B[5~".toByteArray()) })
                    TerminalKeyCap(label = "PGDN", onClick = { onSendBytes("\u001B[6~".toByteArray()) })
                    TerminalKeyCap(label = "^D", onClick = { onSendBytes(byteArrayOf(0x04)) })
                    TerminalKeyCap(label = "^L", onClick = { onSendBytes(byteArrayOf(0x0C)) })
                }

                // Pinned right-side actions stay reachable regardless of horizontal key scroll.
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .height(22.dp)
                        .background(TerminalChromeBorder),
                )
                if (selecting) {
                    TerminalKeyCap(label = tr(R.string.docklet_paste), active = true, onClick = onPaste)
                } else {
                    TerminalKeyIconCap(
                        icon = AttachmentIcons.Clipboard,
                        contentDescription = tr(R.string.docklet_paste),
                        onClick = onPaste,
                    )
                }
                TerminalKeyIconCap(
                    icon = if (showSoftKeyboard) Icons.Rounded.KeyboardHide else Icons.Rounded.Keyboard,
                    contentDescription = if (showSoftKeyboard) tr(R.string.docklet_hide_keyboard) else tr(R.string.docklet_show_keyboard),
                    active = showSoftKeyboard,
                    onClick = onToggleKeyboard,
                )
            }
        }
    }
}

@Composable
private fun TerminalKeyCap(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) TerminalKeyActiveBg else TerminalKeyBg,
        border = BorderStroke(0.5.dp, if (active) TerminalKeyActiveFg else TerminalChromeBorder),
        modifier = Modifier
            .defaultMinSize(minWidth = 40.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (active) TerminalKeyActiveFg else TerminalKeyFg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun TerminalKeyIconCap(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) TerminalKeyActiveBg else TerminalKeyBg,
        border = BorderStroke(0.5.dp, if (active) TerminalKeyActiveFg else TerminalChromeBorder),
        modifier = Modifier
            .defaultMinSize(minWidth = 38.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) TerminalKeyActiveFg else TerminalKeyFg,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/**
 * Encodes SGR 1006 mouse wheel escape sequences so full-screen tmux/TUI sessions
 * scroll smoothly on touch drag even when libvterm's local scrollback is empty.
 */
internal fun buildSgrWheelSequence(wheelUp: Boolean, steps: Int = 1): ByteArray {
    val count = steps.coerceIn(1, 12)
    val unit = if (wheelUp) "\u001B[<64;10;5M" else "\u001B[<65;10;5M"
    return unit.repeat(count).toByteArray(Charsets.US_ASCII)
}

// termlib 0.4 writes directly to LocalClipboardManager even for a blank cell.
// Scope the guard to the terminal so normal text fields keep platform behaviour.
@Suppress("DEPRECATION")
@Composable
internal fun TerminalSelectionTheme(onFeedback: (String) -> Unit, content: @Composable () -> Unit) {
    val platform = LocalClipboardManager.current
    val feedback by rememberUpdatedState(onFeedback)
    val guarded = remember(platform) {
        object : androidx.compose.ui.platform.ClipboardManager by platform {
            override fun setText(annotatedString: AnnotatedString) {
                if (annotatedString.text.isBlank()) {
                    feedback(tr(R.string.docklet_no_text_selected_drag_the_handles))
                    return
                }
                platform.setText(annotatedString)
                feedback(tr(R.string.docklet_terminal_selection_copied))
            }
        }
    }
    CompositionLocalProvider(LocalClipboardManager provides guarded) {
        MaterialTheme(
            shapes = MaterialTheme.shapes.copy(large = RoundedCornerShape(10.dp)),
            typography = MaterialTheme.typography.copy(labelSmall = MaterialTheme.typography.labelMedium),
            colorScheme = MaterialTheme.colorScheme.copy(
                surfaceContainer = TerminalSurfaceElevated,
                onSurface = TerminalKeyFg,
            ),
            content = content,
        )
    }
}
