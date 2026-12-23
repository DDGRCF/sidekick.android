package dev.ddgrcf.sidekick.core.llm

import android.content.Context
import android.os.BatteryManager
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

fun hasLocalEngine(context: Context): Boolean {
    val info = context.applicationInfo
    return info.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 ||
        info.splitNames?.contains("config.litert") == true || context.packageName != "dev.ddgrcf.sidekick"
}

enum class LlmTaskPriority {
    BACKGROUND,
    FOREGROUND,
}

data class LlmEngineStatus(
    val loadedModelId: String = "",
    val backendUsed: String = "",
    val activeMaxTokens: Int = 0,
    val loading: Boolean = false,
    val lastLoadMs: Long = 0L,
    val lastSpeedCharsPerSec: Float = 0f,
    val lastTtftMs: Long = 0L,
    val lastError: String? = null,
    val lastGpuError: String? = null,
)

data class LlmGenerationResult(
    val text: String,
    val modelId: String,
    val backendUsed: String,
    val maxTokensUsed: Int = 0,
    val loadMs: Long,
    val ttftMs: Long,
    val durationMs: Long,
    val charsPerSec: Float,
    val gpuFallbackReason: String? = null,
)

class LocalLlmEngine(
    private val context: Context,
    private val storage: LocalModelStorage,
) {
    private val lifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inferMutex = Mutex()
    private val _status = MutableStateFlow(LlmEngineStatus())
    val status: StateFlow<LlmEngineStatus> = _status.asStateFlow()

    @Volatile
    private var engine: Engine? = null
    @Volatile
    private var loadedModelId: String = ""
    @Volatile
    private var loadedPath: String = ""
    @Volatile
    private var loadedBackend: String = ""
    @Volatile
    private var loadedBackendPref: LocalBackendPreference? = null
    @Volatile
    private var loadedRequestedMaxTokens: Int = 0
    @Volatile
    private var loadedActiveMaxTokens: Int = 0
    @Volatile
    private var loadedEngineConversations: Int = 0
    @Volatile
    private var lastGpuErrorMessage: String? = null
    @Volatile
    private var activeBgJob: Job? = null
    @Volatile
    private var idleUnloadJob: Job? = null
    @Volatile
    private var idleTimeoutSec: Int = 120

    private val runMarker = File(storage.cacheDir(), "llm_run.marker")
    private val crashCountFile = File(storage.cacheDir(), "llm_crash_count")

    /**
     * How many consecutive processes died while an engine was loaded.
     *
     * A generation killed mid-flight leaves a half-written LiteRT compile cache behind, and the
     * next init then dereferences null inside liblitertlm_jni.so (SIGSEGV in callback_thread).
     * The first load of this process wipes the cache; only a second consecutive crash also forces
     * the CPU backend, because a stale cache is the likely cause and CPU is several times slower.
     */
    @Volatile
    private var crashStreak: Int = run {
        if (!runMarker.exists()) {
            runCatching { crashCountFile.delete() }
            0
        } else {
            val prev = crashCountFile.takeIf { it.isFile }?.readText()?.trim()?.toIntOrNull() ?: 0
            (prev + 1).also { n -> runCatching { crashCountFile.writeText(n.toString()) } }
        }
    }

    fun isLowBattery(): Boolean {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return false
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return pct in 1 until 20 && !bm.isCharging
    }

    fun cancelBackgroundTasks() {
        activeBgJob?.cancel()
    }

    suspend fun unload() {
        withContext(Dispatchers.IO) {
            inferMutex.withLock {
                unloadLocked()
            }
        }
    }

    /**
     * Releases a resident model immediately when Android signals memory pressure, without
     * interrupting or blocking an in-flight inference turn.
     */
    fun unloadIfIdleAsync() {
        lifecycleScope.launch {
            // Pressure during inference must survive until the native conversation is closed.
            inferMutex.withLock {
                if (engine != null) unloadLocked()
            }
        }
    }

    private fun unloadLocked() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        runCatching { engine?.close() }
        engine = null
        runCatching { runMarker.delete() }
        runCatching { crashCountFile.delete() }
        loadedModelId = ""
        loadedPath = ""
        loadedBackend = ""
        loadedBackendPref = null
        loadedRequestedMaxTokens = 0
        loadedActiveMaxTokens = 0
        loadedEngineConversations = 0
        _status.value = _status.value.copy(
            loadedModelId = "",
            backendUsed = "",
            activeMaxTokens = 0,
            loading = false,
        )
    }

    private fun scheduleIdleUnloadLocked(sec: Int) {
        idleTimeoutSec = sec
        idleUnloadJob?.cancel()
        if (sec <= 0) {
            unloadLocked()
            return
        }
        idleUnloadJob = lifecycleScope.launch {
            delay(sec * 1000L)
            inferMutex.withLock {
                if (engine != null && idleTimeoutSec > 0) {
                    unloadLocked()
                }
            }
        }
    }

    fun resetGpuProbe() {
        runCatching { File(storage.cacheDir(), "gpu_init_probe").delete() }
        lastGpuErrorMessage = null
        _status.value = _status.value.copy(lastGpuError = null, lastError = null)
    }

    private fun optimalCpuThreads(): Int =
        Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

    private fun formatGpuError(t: Throwable?): String {
        val raw = t?.cause?.message?.takeIf { it.isNotBlank() }
            ?: t?.message?.takeIf { it.isNotBlank() }
            ?: t?.javaClass?.simpleName
            ?: (if (java.util.Locale.getDefault().language == "zh") "未知 GPU 错误" else "Unknown GPU error")
        return raw.replace(Regex("\\s+"), " ").trim().take(200)
    }

    private fun ensureEngineLocked(
        modelId: String,
        modelFile: File,
        spec: LocalModelSpec,
        backendPref: LocalBackendPreference,
        requestedMaxTokens: Int = 0,
    ): Pair<Engine, Long> {
        val streak = crashStreak
        val forceCpu = streak >= 2
        if (streak > 0) {
            crashStreak = 0
            val keep = setOf(runMarker.name, crashCountFile.name)
            storage.cacheDir().listFiles()?.forEach { f ->
                if (f.name !in keep) runCatching { f.deleteRecursively() }
            }
            val reason = if (forceCpu) {
                (if (java.util.Locale.getDefault().language == "zh") "连续 $streak 次生成被中断，本次已清理 LiteRT 缓存并改用 CPU" else "Generation was interrupted $streak times in a row. LiteRT cache was cleared and CPU selected for this run.")
            } else {
                (if (java.util.Locale.getDefault().language == "zh") "上次生成被中断，本次已清理 LiteRT 缓存" else "Previous generation was interrupted. LiteRT cache was cleared for this run.")
            }
            if (forceCpu) lastGpuErrorMessage = reason
            android.util.Log.w("SidekickLlm", reason)
        }
        val effectivePref = when {
            forceCpu -> LocalBackendPreference.CPU
            backendPref == LocalBackendPreference.AUTO && spec.preferCpuInAuto -> LocalBackendPreference.CPU
            else -> backendPref
        }
        val targetMaxTokens = LocalModelCatalog.resolveEffectiveMaxTokens(spec, requestedMaxTokens, modelFile.name)

        engine?.let { cur ->
            val backendMatches = when (effectivePref) {
                LocalBackendPreference.CPU -> loadedBackend == "cpu"
                LocalBackendPreference.GPU -> loadedBackend == "gpu"
                LocalBackendPreference.AUTO ->
                    loadedBackend == "gpu" || (loadedBackend == "cpu" && loadedBackendPref == LocalBackendPreference.AUTO)
            }
            val needsFreshEngine = spec.resetEnginePerConversation && loadedEngineConversations > 0
            if (!needsFreshEngine &&
                loadedModelId == modelId &&
                loadedPath == modelFile.absolutePath &&
                backendMatches &&
                loadedRequestedMaxTokens == targetMaxTokens
            ) {
                return cur to 0L
            }
            unloadLocked()
        }

        _status.value = _status.value.copy(loading = true, lastError = null)
        val t0 = System.currentTimeMillis()
        val cacheDir = storage.cacheDir()
        val cachePath = cacheDir.absolutePath
        val gpuProbeFile = File(cacheDir, "gpu_init_probe")

        fun tryInit(backend: Backend, backendName: String): Engine {
            var maxTokensToUse = targetMaxTokens
            val created = try {
                val cfg = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = backend,
                    maxNumTokens = maxTokensToUse,
                    cacheDir = cachePath,
                )
                Engine(cfg).also { it.initialize() }
            } catch (t: Throwable) {
                if (maxTokensToUse > spec.defaultMaxTokens) {
                    android.util.Log.w(
                        "SidekickLlm",
                        "Engine init failed with maxNumTokens=$maxTokensToUse for ${spec.id}, falling back to ${spec.defaultMaxTokens}",
                        t,
                    )
                    maxTokensToUse = spec.defaultMaxTokens
                    val fallbackCfg = EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = backend,
                        maxNumTokens = maxTokensToUse,
                        cacheDir = cachePath,
                    )
                    Engine(fallbackCfg).also { it.initialize() }
                } else {
                    throw t
                }
            }
            loadedBackend = backendName
            loadedActiveMaxTokens = maxTokensToUse
            return created
        }

        val created = try {
            when (effectivePref) {
                LocalBackendPreference.CPU -> {
                    if (!forceCpu) lastGpuErrorMessage = null
                    tryInit(Backend.CPU(threadCount = optimalCpuThreads()), "cpu")
                }

                LocalBackendPreference.GPU -> {
                    if (gpuProbeFile.exists()) {
                        val reason = (if (java.util.Locale.getDefault().language == "zh") "上次 GPU 初始化触发原生异常中断，已中止加载（请切回「自动」或「CPU」，或在设置中重新选择「GPU」重试）" else "Previous GPU initialization caused a native crash. Loading stopped (switch to Auto or CPU, or select GPU again in settings to retry).")
                        lastGpuErrorMessage = reason
                        throw IllegalStateException(reason)
                    }
                    runCatching { gpuProbeFile.writeText("probing") }
                    try {
                        val gpuEngine = tryInit(Backend.GPU(), "gpu")
                        runCatching { gpuProbeFile.delete() }
                        lastGpuErrorMessage = null
                        gpuEngine
                    } catch (t: Throwable) {
                        runCatching { gpuProbeFile.delete() }
                        val reason = formatGpuError(t)
                        lastGpuErrorMessage = reason
                        throw IllegalStateException(
                            (if (java.util.Locale.getDefault().language == "zh") "GPU 初始化失败：$reason（当前为强制 GPU 模式，未回退 CPU；如需自动兜底请切换为「自动」）" else "GPU initialization failed: $reason (forced GPU mode; CPU fallback disabled. Switch to Auto for automatic fallback.)"),
                            t,
                        )
                    }
                }

                LocalBackendPreference.AUTO -> {
                    if (gpuProbeFile.exists()) {
                        // The probe file survives only when a previous GPU init
                        // killed the process. Skip GPU this once, but consume the
                        // file: a stale marker would otherwise disable GPU on
                        // this device forever, with no way back short of clearing
                        // app data.
                        runCatching { gpuProbeFile.delete() }
                        val reason = (if (java.util.Locale.getDefault().language == "zh") "上次 GPU 初始化异常中断，本次已自动回退 CPU；下次加载会重新尝试 GPU" else "Previous GPU initialization crashed. Automatically falling back to CPU; GPU will be retried on the next load.")
                        lastGpuErrorMessage = reason
                        android.util.Log.w("SidekickLlm", reason)
                        tryInit(Backend.CPU(threadCount = optimalCpuThreads()), "cpu")
                    } else {
                        runCatching { gpuProbeFile.writeText("probing") }
                        val gpuAttempt = runCatching { tryInit(Backend.GPU(), "gpu") }
                        runCatching { gpuProbeFile.delete() }
                        if (gpuAttempt.isSuccess) {
                            lastGpuErrorMessage = null
                            gpuAttempt.getOrThrow()
                        } else {
                            val err = gpuAttempt.exceptionOrNull()
                            val reason = formatGpuError(err)
                            lastGpuErrorMessage = reason
                            android.util.Log.w("SidekickLlm", "GPU init failed in AUTO mode, falling back to CPU: $reason", err)
                            tryInit(Backend.CPU(threadCount = optimalCpuThreads()), "cpu")
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            _status.value = _status.value.copy(
                loading = false,
                lastError = t.message ?: (if (java.util.Locale.getDefault().language == "zh") "模型加载失败" else "Model loading failed"),
                lastGpuError = lastGpuErrorMessage,
            )
            throw t
        }

        val loadMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        engine = created
        runCatching { runMarker.writeText(System.currentTimeMillis().toString()) }
        loadedModelId = spec.id
        loadedPath = modelFile.absolutePath
        loadedBackendPref = if (forceCpu) LocalBackendPreference.CPU else backendPref
        loadedRequestedMaxTokens = targetMaxTokens
        loadedEngineConversations = 0
        _status.value = _status.value.copy(
            loadedModelId = spec.id,
            backendUsed = loadedBackend,
            activeMaxTokens = loadedActiveMaxTokens,
            loading = false,
            lastLoadMs = loadMs,
            lastError = null,
            lastGpuError = lastGpuErrorMessage,
        )
        return created to loadMs
    }

    private suspend fun executeGenerationLocked(
        eng: Engine,
        modelId: String,
        loadMs: Long,
        backendPref: LocalBackendPreference,
        systemPrompt: String,
        userPrompt: String,
        temperature: Double,
        maxOutputTokens: Int?,
        onDelta: suspend (accumulatedText: String) -> Unit,
    ): LlmGenerationResult {
        val convConfig = ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(
                topK = 32,
                topP = 0.9,
                temperature = temperature,
                seed = 42,
            ),
            maxOutputToken = maxOutputTokens,
            thinkingConfig = ThinkingConfig(enableThinking = false),
        )
        val conv = eng.createConversation(convConfig)
        loadedEngineConversations++
        val sb = StringBuilder()
        val startInferMs = System.currentTimeMillis()
        var firstChunkMs = 0L
        val chunks = Channel<Message>(Channel.UNLIMITED)
        val callbackFinished = CompletableDeferred<Unit>()
        val callbackError = AtomicReference<Throwable?>(null)
        val cancelled = AtomicBoolean(false)
        var stoppedByLoop = false
        val maxChars = maxOutputTokens?.let { (it * 6).coerceAtLeast(1600) } ?: 6000

        try {
            conv.sendMessageAsync(
                userPrompt,
                object : MessageCallback {
                    override fun onMessage(message: Message) {
                        if (!cancelled.get()) {
                            chunks.trySend(message)
                        }
                    }

                    override fun onDone() {
                        chunks.close()
                        callbackFinished.complete(Unit)
                    }

                    override fun onError(throwable: Throwable) {
                        callbackError.compareAndSet(null, throwable)
                        chunks.close()
                        callbackFinished.complete(Unit)
                    }
                },
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )

            for (chunk in chunks) {
                coroutineContext.ensureActive()
                val piece = chunk.contents.contents
                    .filterIsInstance<Content.Text>()
                    .joinToString("") { it.text }
                if (piece.isNotEmpty()) {
                    if (firstChunkMs == 0L) {
                        firstChunkMs = System.currentTimeMillis()
                    }
                    sb.append(piece)
                    val accumulated = sb.toString()
                    val loop = GenerationLoopDetector.inspect(accumulated, maxChars = maxChars)
                    if (loop != null) {
                        android.util.Log.w(
                            "SidekickLlm",
                            "generation loop detected (${loop.reason}); stopping early at ${accumulated.length} chars",
                        )
                        sb.clear()
                        sb.append(loop.cleanText)
                        onDelta(loop.cleanText)
                        stoppedByLoop = true
                        cancelled.set(true)
                        runCatching { conv.cancelProcess() }
                        break
                    }
                    onDelta(accumulated)
                }
            }
            if (!stoppedByLoop) {
                callbackError.get()?.let { throw it }
            }
        } catch (c: CancellationException) {
            cancelled.set(true)
            runCatching { conv.cancelProcess() }
            throw c
        } finally {
            chunks.close()
            withContext(NonCancellable) {
                if (!callbackFinished.isCompleted) {
                    cancelled.set(true)
                    runCatching { conv.cancelProcess() }
                    // Wait for LiteRT-LM's native callback_thread to settle before destroying the
                    // C++ Conversation handle; calling close() mid-callback causes SIGSEGV UAF.
                    withTimeoutOrNull(2500L) { callbackFinished.await() }
                }
                runCatching { conv.close() }
            }
        }

        val endMs = System.currentTimeMillis()
        val totalInferMs = (endMs - startInferMs).coerceAtLeast(1L)
        val ttftMs = if (firstChunkMs > 0L) (firstChunkMs - startInferMs).coerceAtLeast(1L) else totalInferMs
        val genWindowSec = ((endMs - (if (firstChunkMs > 0L) firstChunkMs else startInferMs)).coerceAtLeast(100L)) / 1000f
        val text = sb.toString().trim()
        val speed = if (text.isNotEmpty()) (text.length / genWindowSec) else 0f

        _status.value = _status.value.copy(
            lastTtftMs = ttftMs,
            lastSpeedCharsPerSec = speed,
            lastError = null,
            lastGpuError = lastGpuErrorMessage,
        )
        val fallbackNote = if (loadedBackend == "cpu" && backendPref == LocalBackendPreference.AUTO) {
            lastGpuErrorMessage
        } else {
            null
        }
        return LlmGenerationResult(
            text = text,
            modelId = modelId,
            backendUsed = loadedBackend,
            maxTokensUsed = loadedActiveMaxTokens,
            loadMs = loadMs,
            ttftMs = ttftMs,
            durationMs = totalInferMs,
            charsPerSec = speed,
            gpuFallbackReason = fallbackNote,
        )
    }

    suspend fun generateStreaming(
        modelId: String,
        backendPref: LocalBackendPreference,
        idleUnloadSec: Int,
        systemPrompt: String,
        userPrompt: String,
        priority: LlmTaskPriority = LlmTaskPriority.FOREGROUND,
        temperature: Double = 0.35,
        maxOutputTokens: Int? = null,
        requestedMaxTokens: Int = 0,
        onDelta: suspend (accumulatedText: String) -> Unit = {},
    ): LlmGenerationResult = withContext(Dispatchers.IO) {
        check(hasLocalEngine(context)) { (if (java.util.Locale.getDefault().language == "zh") "请先在设置中安装本地推理引擎" else "Install the on-device inference engine in Settings first") }
        val installed = storage.resolveInstalled(modelId)
            ?: error((if (java.util.Locale.getDefault().language == "zh") "尚未安装端侧模型 ${LocalModelCatalog.byId(modelId).displayName}" else "On-device model ${LocalModelCatalog.byId(modelId).displayName} is not installed"))

        if (priority == LlmTaskPriority.FOREGROUND) {
            activeBgJob?.cancel()
        }
        val selfJob = coroutineContext[Job]
        if (priority == LlmTaskPriority.BACKGROUND) {
            activeBgJob = selfJob
        }

        try {
            withModelLease(inferMutex, {
                if (engine != null) scheduleIdleUnloadLocked(idleUnloadSec)
            }) {
                idleUnloadJob?.cancel()
                val (eng, loadMs) = ensureEngineLocked(
                    modelId = installed.spec.id,
                    modelFile = installed.file,
                    spec = installed.spec,
                    backendPref = backendPref,
                    requestedMaxTokens = requestedMaxTokens,
                )
                try {
                    executeGenerationLocked(
                        eng = eng,
                        modelId = installed.spec.id,
                        loadMs = loadMs,
                        backendPref = backendPref,
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt,
                        temperature = temperature,
                        maxOutputTokens = maxOutputTokens,
                        onDelta = onDelta,
                    )
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    if (backendPref == LocalBackendPreference.AUTO && loadedBackend == "gpu") {
                        val reason = (if (java.util.Locale.getDefault().language == "zh") "GPU 推理异常（${formatGpuError(t)}），已自动回退 CPU" else "GPU inference error (${formatGpuError(t)}); automatically fell back to CPU")
                        android.util.Log.w("SidekickLlm", reason, t)
                        lastGpuErrorMessage = reason
                        unloadLocked()
                        // The GPU attempt already streamed a prefix to the caller.
                        // The CPU retry starts from an empty buffer, so push an
                        // empty frame first: otherwise the UI sees the text shrink
                        // and then grow again.
                        runCatching { onDelta("") }
                        val (cpuEng, cpuLoadMs) = ensureEngineLocked(
                            modelId = installed.spec.id,
                            modelFile = installed.file,
                            spec = installed.spec,
                            backendPref = LocalBackendPreference.CPU,
                            requestedMaxTokens = requestedMaxTokens,
                        )
                        loadedBackendPref = LocalBackendPreference.AUTO
                        _status.value = _status.value.copy(lastGpuError = lastGpuErrorMessage)
                        executeGenerationLocked(
                            eng = cpuEng,
                            modelId = installed.spec.id,
                            loadMs = loadMs + cpuLoadMs,
                            backendPref = LocalBackendPreference.AUTO,
                            systemPrompt = systemPrompt,
                            userPrompt = userPrompt,
                            temperature = temperature,
                            maxOutputTokens = maxOutputTokens,
                            onDelta = onDelta,
                        )
                    } else if (backendPref == LocalBackendPreference.GPU) {
                        val reason = formatGpuError(t)
                        lastGpuErrorMessage = reason
                        unloadLocked()
                        val explicit = IllegalStateException((if (java.util.Locale.getDefault().language == "zh") "GPU 推理失败：$reason（强制 GPU 模式未回退 CPU）" else "GPU inference failed: $reason (CPU fallback disabled in forced GPU mode)"), t)
                        _status.value = _status.value.copy(
                            loading = false,
                            lastError = explicit.message,
                            lastGpuError = reason,
                        )
                        throw explicit
                    } else {
                        throw t
                    }
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            _status.value = _status.value.copy(loading = false, lastError = t.message)
            throw t
        } finally {
            if (priority == LlmTaskPriority.BACKGROUND && activeBgJob == selfJob) {
                activeBgJob = null
            }
        }
    }

    suspend fun benchmark(
        modelId: String,
        backendPref: LocalBackendPreference,
        idleUnloadSec: Int,
        requestedMaxTokens: Int = 0,
    ): LlmGenerationResult = generateStreaming(
        modelId = modelId,
        backendPref = backendPref,
        idleUnloadSec = idleUnloadSec,
        systemPrompt = "你是一个简洁的端侧助手，只用中文回答。",
        userPrompt = "用一句话概括什么是端侧大语言模型。",
        priority = LlmTaskPriority.FOREGROUND,
        maxOutputTokens = 96,
        requestedMaxTokens = requestedMaxTokens,
    )
}

// Rearm idle cleanup under the same lock, including cancellation and GPU fallback failures.
internal suspend fun <T> withModelLease(mutex: Mutex, release: () -> Unit, run: suspend () -> T): T =
    mutex.withLock {
        try {
            run()
        } finally {
            release()
        }
    }
