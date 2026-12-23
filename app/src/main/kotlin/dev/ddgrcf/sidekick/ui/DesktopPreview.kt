package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.os.SystemClock
import dev.ddgrcf.sidekick.util.ChatTrace
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.selects.select
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import dev.ddgrcf.sidekick.BuildConfig
import org.webrtc.SurfaceViewRenderer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ddgrcf.sidekick.proto.v1.DesktopPreviewRequest
import dev.ddgrcf.sidekick.proto.v1.DesktopPreviewResponse
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

internal fun videoEngineAvailable(context: android.content.Context) =
    !BuildConfig.OFFICIAL || BuildConfig.DEBUG || NativeEngine.VIDEO.installed(context)

@Composable
internal fun VideoInstallDialog(dismiss: () -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                EngineInstaller(NativeEngine.VIDEO)
                TextButton(onClick = dismiss, modifier = Modifier.align(Alignment.End).padding(end = 12.dp)) {
                    Text(tr(R.string.docklet_close))
                }
            }
        }
    }
}

@Composable
internal fun DesktopPreview(
    bridgeId: String,
    layout: DesktopLayout,
    request: suspend (String, DesktopPreviewRequest) -> DesktopPreviewResponse,
    dismiss: () -> Unit,
) {
    val owner = LocalLifecycleOwner.current
    var attempt by remember { mutableIntStateOf(0) }
    var pointer by remember { mutableStateOf(true) }
    var chooseAgain by remember { mutableStateOf(false) }
    var softwareRetry by remember { mutableStateOf(false) }
    val recovery = remember(bridgeId) { DesktopRecovery() }
    var background by remember(bridgeId) { mutableStateOf(false) }
    var restoring by remember(bridgeId) { mutableStateOf(false) }
    var mouseEnabled by remember(bridgeId) { mutableStateOf(true) }
    var selected by remember(bridgeId) { mutableIntStateOf(1) }
    var streamJob by remember(bridgeId) { mutableStateOf<Job?>(null) }
    val close by rememberUpdatedState(dismiss)
    DisposableEffect(owner, bridgeId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !background) {
                // Composition can be paused before the next frame. Cancel immediately.
                streamJob?.cancel()
                if (recovery.background(SystemClock.elapsedRealtime())) {
                    background = true
                    layout.keyboard = false
                } else close()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    if (background) {
        val state by owner.lifecycle.currentStateFlow.collectAsState()
        val window = LocalWindowInfo.current
        if (state == Lifecycle.State.RESUMED && window.isWindowFocused) {
            LaunchedEffect(owner, bridgeId) {
                val resume = recovery.resumeWhenStable(streamJob, SystemClock::elapsedRealtime) {
                    owner.lifecycle.currentState == Lifecycle.State.RESUMED && window.isWindowFocused
                } ?: return@LaunchedEffect
                if (resume) {
                    chooseAgain = false
                    restoring = true
                    attempt++
                    background = false
                } else close()
            }
        }
        return
    }
    key(bridgeId, attempt) {
        var activeReceiver by remember { mutableStateOf<DesktopReceiver?>(null) }
        var label by remember { mutableStateOf(if (restoring) tr(R.string.docklet_restoring_screen_share) else tr(R.string.docklet_connecting_to_computer)) }
        var failure by remember { mutableStateOf<String?>(null) }
        var live by remember { mutableStateOf(false) }
        var sources by remember { mutableStateOf(PreviewSources()) }
        var ending by remember { mutableStateOf(false) }
        val startup = remember { DesktopStartup() }
        val actions = remember { Channel<PreviewAction>(Channel.CONFLATED) }
        val budgets = remember { Channel<VideoBudget>(Channel.CONFLATED) }
        val context = LocalContext.current
        var load by remember { mutableStateOf(VideoBudget.Full) }
        var stats by remember { mutableStateOf("") }
        LaunchedEffect(live, activeReceiver) {
            val receiver = activeReceiver ?: return@LaunchedEffect
            if (!live) return@LaunchedEffect
            val monitor = VideoMonitor()
            while (isActive) {
                val sample = receiver.statistics()
                val current = sample?.let { monitor.sample(it) }
                if (layout.showStats && current != null) stats = current.label(sample)
                else stats = ""
                load = monitor.limit(context.desktopThermalStatus())
                delay(2000)
            }
        }
        val ready = remember { CompletableDeferred<SurfaceViewRenderer>() }
        LaunchedEffect(ready) {
            var restart = false
            streamJob = currentCoroutineContext().job
            val receiver = DesktopReceiver(ready.await(), pointer) { layout.aspect = it }
            try {
                val h264 = receiver.open()
                activeReceiver = receiver
                val result = receiver.watchDesktop(
                    h264 && !softwareRetry, chooseAgain, pointer, actions, budgets,
                    restoring, selected, startup,
                    sources = { sources = it }, request = { request(bridgeId, it) },
                ) { message, playing ->
                    label = message
                    live = playing
                    if (playing && !ending && sources.count > 0) {
                        recovery.playing(sources.remembered)
                        selected = sources.current
                    }
                }
                recovery.playing(false)
                if (result == PreviewAction.Choose) {
                    restoring = false
                    selected = 1
                    chooseAgain = true
                    restart = true
                } else dismiss()
            } catch (e: LinkageError) {
                failure = tr(R.string.docklet_could_not_load_video_engine_reopen)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (recovery.retry(SystemClock.elapsedRealtime(), e)) {
                    chooseAgain = false
                    restoring = true
                    restart = true
                } else {
                    recovery.playing(false)
                    failure = e.message?.take(140) ?: tr(R.string.docklet_screen_preview_interrupted)
                }
            } finally {
                live = false
                layout.keyboard = false
                activeReceiver = null
                receiver.close()
                if (restart && isActive) attempt++
            }
        }
        val mouseActive = mouseEnabled && sources.inputs and 2 != 0
        DesktopPane(layout, live, dismiss, sources.copy(pointer = mouseActive), {
            if (it == PreviewAction.TogglePointer) {
                // A local pause keeps the already-approved stream and never reopens the picker.
                mouseEnabled = !mouseEnabled
            } else {
                layout.keyboard = false
                if (!ending) {
                    ending = it == PreviewAction.Forget || it == PreviewAction.Choose
                    if (ending) recovery.playing(false)
                    actions.trySend(it)
                }
            }
        }, inputBar = {
            activeReceiver?.let { receiver ->
                DesktopKeyboard(receiver, sources.inputs and 4 != 0) { layout.keyboard = false }
            }
        }) { toggle ->
            if (failure == null) {
                val density = LocalDensity.current.density
                val mode = layout.mode
                var scale by remember(mode, sources.current, layout.aspect, mouseEnabled) { mutableFloatStateOf(1f) }
                var offset by remember(mode, sources.current, layout.aspect, mouseEnabled) { mutableStateOf(Offset.Zero) }
                var pixels by remember { mutableIntStateOf(0) }
                val budget = maxOf(load, VideoBudget.viewport(mode, pixels, scale))
                LaunchedEffect(live, budget, sources.count) {
                    if (live && sources.count > 0) {
                        delay(if (budget == VideoBudget.Hot) 0L else 400L)
                        budgets.trySend(budget)
                    }
                }
                val tap by rememberUpdatedState(toggle)
                Box(
                    Modifier.fillMaxSize().clipToBounds().then(
                        if (mouseActive) Modifier.trackpad(if (live) activeReceiver else null, mode, sources.current)
                        else Modifier.pointerInput(Unit) { detectTapGestures { tap() } }
                        .pointerInput(mode, density, sources.current, layout.aspect, layout.keyboard) {
                            detectTransformGestures { center, pan, zoom, _ ->
                                if (mode == DesktopMode.Floating && !layout.keyboard) {
                                    layout.move(layout.canvas.size, density, pan, zoom)
                                } else {
                                    val next = (scale * zoom).coerceIn(1f, 5f)
                                    val pivot = center - Offset(size.width / 2f, size.height / 2f)
                                    val position = pivot + (offset - pivot) * (next / scale) + pan
                                    val x = size.width * (next - 1) / 2f
                                    val y = size.height * (next - 1) / 2f
                                    offset = Offset(position.x.coerceIn(-x, x), position.y.coerceIn(-y, y))
                                    scale = next
                                }
                            }
                        },
                    ),
                ) {
                    AndroidView(
                        modifier = Modifier.align(Alignment.Center).aspectRatio(layout.aspect)
                            .onSizeChanged { pixels = maxOf(it.width, it.height) }.graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                        factory = { ctx -> SurfaceViewRenderer(ctx).also { ready.complete(it) } },
                    )
                    if (live && layout.showStats) {
                        Text(
                            stats.ifEmpty { tr(R.string.docklet_sampling) },
                            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                                .background(Color.Black.copy(alpha = .66f), MaterialTheme.shapes.small)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
            if (!live) {
                val colors = MaterialTheme.colorScheme
                Column(
                    Modifier.fillMaxSize().background(colors.surfaceContainerLow)
                        .verticalScroll(rememberScrollState()).padding(horizontal = 52.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    if (failure == null) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = colors.secondary, strokeWidth = 2.dp)
                    }
                    Text(
                        failure ?: label,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failure == null) colors.onSurfaceVariant else colors.error,
                    )
                    if (failure != null) {
                        DesktopRetryActions(pointer) { control ->
                            chooseAgain = false
                            restoring = false
                            softwareRetry = startup.preparing || !pointer
                            pointer = control
                            attempt++
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DesktopRetryActions(control: Boolean, reconnect: (Boolean) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = { reconnect(control) }) { Text(tr(R.string.docklet_reconnect)) }
        if (control) {
            TextButton(onClick = { reconnect(false) }) { Text(tr(R.string.docklet_view_only)) }
        }
    }
}

private suspend fun DesktopReceiver.watchDesktop(
    h264: Boolean,
    chooseAgain: Boolean,
    pointer: Boolean,
    actions: Channel<PreviewAction>,
    budgets: Channel<VideoBudget>,
    restoring: Boolean,
    previousSource: Int,
    startup: DesktopStartup,
    sources: (PreviewSources) -> Unit,
    request: suspend (DesktopPreviewRequest) -> DesktopPreviewResponse,
    status: (String, Boolean) -> Unit,
): PreviewAction {
    val token = UUID.randomUUID().toString()
    val start = when {
        restoring && pointer -> "resume_interact"
        restoring -> "resume"
        pointer -> "interact"
        else -> "start"
    }
    suspend fun signal(action: String, sdp: String = "", source: Int = 0, profile: Int = 0) =
        request(DesktopPreviewRequest(
            token = token, action = action, answer = sdp, h264 = action == start && h264,
            source_index = source, video_profile = profile,
            ice = if (action == "answer" || action == "poll") drainIce() else emptyList(),
            choose_again = action == start && !restoring && chooseAgain,
        ))
    var current = 1
    var restoreSource = restoring
    var stopped = false
    val started = SystemClock.elapsedRealtime()
    var deadline = started + 90_000
    var phase = ""
    fun trace(next: String) {
        if (phase == next) return
        phase = next
        ChatTrace.i("desktop.preview", "phase=$next elapsedMs=${SystemClock.elapsedRealtime() - started} h264=$h264 pointer=$pointer")
    }
    trace("start")
    var playing = false
    try {
        var response = if (restoring) {
            withTimeoutOrNull(15_000) {
                resumeDesktop { signal(start) }
            } ?: error(tr(R.string.docklet_screen_share_recovery_timed_out_reconnect))
        } else signal(start)
        check(response.state != "busy") { tr(R.string.docklet_a_screen_preview_is_already_active) }
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if (playing && now >= deadline) throw DesktopInterrupted()
            startup.checkDeadline(now, deadline)
            when (response.state) {
                "interrupted" -> throw DesktopInterrupted()
                "waiting" -> {
                    val message = startup.waiting(response.source_count, now, restoring, pointer)
                    trace(if (startup.preparing) "preparing" else "permission")
                    status(message, false)
                    response = signal("wait")
                    continue
                }
                "offer" -> {
                    startup.offered()
                    trace("offer")
                    status(tr(R.string.docklet_establishing_direct_video_connection), false)
                    val sdp = withTimeoutOrNull(9000) { answer(response.offer) } ?: error(tr(R.string.docklet_video_negotiation_timed_out))
                    addIce(response.ice)
                    response = signal("answer", sdp)
                    deadline = SystemClock.elapsedRealtime() + 20_000
                    continue
                }
                "connecting", "live" -> {
                    addIce(response.ice)
                    if (failed) throw DesktopInterrupted()
                    if (!playing) trace(if (response.state == "live") "waiting_frame" else "connecting")
                    if (response.state == "live") {
                        check(response.source_count in 1..4) { tr(R.string.docklet_invalid_number_of_shared_sources) }
                        if (restoreSource) {
                            restoreSource = false
                            if (previousSource in 2..response.source_count) {
                                current = previousSource
                                response = signal("poll", source = current)
                                continue
                            }
                        }
                        sources(PreviewSources(response.source_count, current, response.remembered, pointer, inputs))
                    }
                    val frame = lastFrameMs
                    if (playing && pointer && !pointerReady) throw DesktopInterrupted()
                    if (frame > 0 && (!pointer || pointerReady)) {
                        deadline = frame + 15_000
                        playing = true
                        trace("playing")
                        status("", true)
                    }
                }
                else -> error(tr(R.string.docklet_sharing_ended))
            }
            if (response.state == "connecting" && gathered) {
                response = signal(if (changes.tryReceive().isSuccess) "poll" else "wait")
                continue
            }
            val action = withTimeoutOrNull(if (playing) 4_000L else 350L) {
                select<PreviewAction?> {
                    changes.onReceive { null }
                    actions.onReceive { it }
                    budgets.onReceive { PreviewAction.Profile(it) }
                }
            }
            response = when (action) {
                is PreviewAction.Profile -> signal("poll", profile = action.budget.wire)
                is PreviewAction.Switch -> {
                    current = action.index
                    signal("poll", source = current)
                }
                PreviewAction.Choose -> return action
                PreviewAction.TogglePointer -> continue
                PreviewAction.Forget -> {
                    val forgotten = runCatching { signal("forget") }.getOrElse {
                        currentCoroutineContext().ensureActive()
                        error(tr(R.string.docklet_computer_did_not_confirm_clearing_the))
                    }
                    check(forgotten.state == "stopped") { tr(R.string.docklet_computer_did_not_confirm_clearing_the) }
                    stopped = true
                    return action
                }
                null -> signal("poll")
            }
        }
    } finally {
        ChatTrace.i("desktop.preview", "end=$phase elapsedMs=${SystemClock.elapsedRealtime() - started}")
        if (!stopped) finishDesktop({ signal("stop") }, { close() })
    }
}
