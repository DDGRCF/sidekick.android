package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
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
                    Text("关闭")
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
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) dismiss()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    key(bridgeId, attempt) {
        var mouseEnabled by remember { mutableStateOf(pointer) }
        var activeReceiver by remember { mutableStateOf<DesktopReceiver?>(null) }
        var label by remember { mutableStateOf("正在连接电脑…") }
        var failure by remember { mutableStateOf<String?>(null) }
        var live by remember { mutableStateOf(false) }
        var sources by remember { mutableStateOf(PreviewSources()) }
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
            val receiver = DesktopReceiver(ready.await(), pointer) { layout.aspect = it }
            try {
                val h264 = receiver.open()
                activeReceiver = receiver
                val result = receiver.watchDesktop(
                    h264 && !softwareRetry, chooseAgain, pointer, actions, budgets,
                    sources = { sources = it }, request = { request(bridgeId, it) },
                ) { message, playing ->
                    label = message
                    live = playing
                }
                if (result == PreviewAction.Choose) {
                    chooseAgain = true
                    attempt++
                } else dismiss()
            } catch (e: LinkageError) {
                failure = "视频引擎无法加载，请重新打开应用或更新引擎"
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                failure = e.message?.take(140) ?: "屏幕预览中断"
            } finally {
                live = false
                layout.keyboard = false
                activeReceiver = null
                receiver.close()
            }
        }
        val mouseActive = mouseEnabled && sources.inputs and 2 != 0
        DesktopPane(layout, live, dismiss, sources.copy(pointer = mouseActive), {
            if (it == PreviewAction.TogglePointer) {
                // A local pause keeps the already-approved stream and never reopens the picker.
                mouseEnabled = !mouseEnabled
            } else {
                layout.keyboard = false
                actions.trySend(it)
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
                            stats.ifEmpty { "采样中…" },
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
                        TextButton(onClick = { chooseAgain = false; softwareRetry = !pointer; pointer = false; attempt++ }, colors = ButtonDefaults.textButtonColors(contentColor = colors.secondary)) {
                            Text(if (pointer) "仅查看" else "重新连接")
                        }
                    }
                }
            }
        }
    }
}

private suspend fun DesktopReceiver.watchDesktop(
    h264: Boolean,
    chooseAgain: Boolean,
    pointer: Boolean,
    actions: Channel<PreviewAction>,
    budgets: Channel<VideoBudget>,
    sources: (PreviewSources) -> Unit,
    request: suspend (DesktopPreviewRequest) -> DesktopPreviewResponse,
    status: (String, Boolean) -> Unit,
): PreviewAction {
    val token = UUID.randomUUID().toString()
    suspend fun signal(action: String, sdp: String = "", source: Int = 0, profile: Int = 0) =
        request(DesktopPreviewRequest(
            token = token, action = action, answer = sdp, h264 = (action == "start" || action == "interact") && h264,
            source_index = source, video_profile = profile,
            choose_again = (action == "start" || action == "interact") && chooseAgain,
        ))
    var current = 1
    var stopped = false
    var deadline = SystemClock.elapsedRealtime() + 90_000
    var playing = false
    try {
        val start = if (pointer) "interact" else "start"
        var response = signal(start)
        check(response.state != "busy") { "已有屏幕预览，请稍后重试" }
        while (true) {
            check(SystemClock.elapsedRealtime() < deadline) { "预览超时，请检查电脑授权和网络" }
            when (response.state) {
                "waiting" -> status(if (pointer) "请在电脑上允许共享画面和键鼠" else "请在电脑上选择屏幕或窗口，可多选", false)
                "offer" -> {
                    status("正在建立视频直连…", false)
                    val sdp = withTimeoutOrNull(9000) { answer(response.offer) } ?: error("视频协商超时")
                    response = signal("answer", sdp)
                    deadline = SystemClock.elapsedRealtime() + 20_000
                    continue
                }
                "connecting", "live" -> {
                    check(!failed) { "视频连接已断开" }
                    if (response.state == "live") {
                        check(response.source_count in 1..4) { "无效的共享来源数量" }
                        sources(PreviewSources(response.source_count, current, response.remembered, pointer, inputs))
                    }
                    val frame = lastFrameMs
                    if (playing && pointer && !pointerReady) error("输入连接已断开")
                    if (frame > 0 && (!pointer || pointerReady)) {
                        deadline = frame + 15_000
                        playing = true
                        status("", true)
                    }
                }
                else -> error("共享已结束")
            }
            val action = withTimeoutOrNull(if (playing) 2500L else 350L) {
                select<PreviewAction> {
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
                    check(signal("forget").state == "stopped") { "电脑未确认清除共享记录" }
                    stopped = true
                    return action
                }
                null -> signal("poll")
            }
        }
    } finally {
        if (!stopped) withContext(NonCancellable) {
            runCatching { withTimeout(2000) { signal("stop") } }
        }
    }
}
