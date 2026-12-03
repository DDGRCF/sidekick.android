package dev.ddgrcf.sidekick.core.llm

import android.content.Context
import android.os.BatteryManager
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.ToolSet
import com.google.ai.edge.litertlm.tool
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

enum class LlmTaskPriority {
    BACKGROUND,
    FOREGROUND,
}

data class LlmEngineStatus(
    val loadedModelId: String = "",
    val backendUsed: String = "",
    val loading: Boolean = false,
    val lastLoadMs: Long = 0L,
    val lastSpeedCharsPerSec: Float = 0f,
    val lastTtftMs: Long = 0L,
    val lastError: String? = null,
)

data class LlmGenerationResult(
    val text: String,
    val modelId: String,
    val backendUsed: String,
    val loadMs: Long,
    val ttftMs: Long,
    val durationMs: Long,
    val charsPerSec: Float,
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
    private var activeBgJob: Job? = null
    @Volatile
    private var idleUnloadJob: Job? = null
    @Volatile
    private var idleTimeoutSec: Int = 120

    fun isLowBattery(): Boolean {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return false
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return pct in 1 until 15 && !bm.isCharging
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

    private fun unloadLocked() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        runCatching { engine?.close() }
        engine = null
        loadedModelId = ""
        loadedPath = ""
        loadedBackend = ""
        _status.value = _status.value.copy(
            loadedModelId = "",
            backendUsed = "",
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

    private fun ensureEngineLocked(
        modelId: String,
        modelFile: File,
        spec: LocalModelSpec,
        backendPref: LocalBackendPreference,
    ): Pair<Engine, Long> {
        val desiredBackend = if (backendPref == LocalBackendPreference.CPU) "cpu" else "gpu"
        engine?.let { cur ->
            if (loadedModelId == modelId &&
                loadedPath == modelFile.absolutePath &&
                (backendPref != LocalBackendPreference.CPU || loadedBackend == "cpu")
            ) {
                return cur to 0L
            }
            unloadLocked()
        }

        _status.value = _status.value.copy(loading = true, lastError = null)
        val t0 = System.currentTimeMillis()
        val cachePath = storage.cacheDir().absolutePath

        fun tryInit(backend: Backend, backendName: String): Engine {
            val cfg = EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = backend,
                maxNumTokens = spec.defaultMaxTokens,
                cacheDir = cachePath,
            )
            val created = Engine(cfg)
            created.initialize()
            loadedBackend = backendName
            return created
        }

        val created = try {
            if (desiredBackend == "gpu") {
                runCatching { tryInit(Backend.GPU(), "gpu") }
                    .getOrElse { tryInit(Backend.CPU(), "cpu") }
            } else {
                tryInit(Backend.CPU(), "cpu")
            }
        } catch (t: Throwable) {
            _status.value = _status.value.copy(loading = false, lastError = t.message ?: "模型加载失败")
            throw t
        }

        val loadMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
        engine = created
        loadedModelId = spec.id
        loadedPath = modelFile.absolutePath
        _status.value = _status.value.copy(
            loadedModelId = spec.id,
            backendUsed = loadedBackend,
            loading = false,
            lastLoadMs = loadMs,
            lastError = null,
        )
        return created to loadMs
    }

    suspend fun generateStreaming(
        modelId: String,
        backendPref: LocalBackendPreference,
        idleUnloadSec: Int,
        systemPrompt: String,
        userPrompt: String,
        priority: LlmTaskPriority = LlmTaskPriority.FOREGROUND,
        toolSets: List<ToolSet> = emptyList(),
        temperature: Double = 0.35,
        onDelta: suspend (accumulatedText: String) -> Unit = {},
    ): LlmGenerationResult = withContext(Dispatchers.IO) {
        val installed = storage.resolveInstalled(modelId)
            ?: error("尚未安装端侧模型 ${LocalModelCatalog.byId(modelId).displayName}")

        if (priority == LlmTaskPriority.FOREGROUND) {
            activeBgJob?.cancel()
        }
        val selfJob = coroutineContext[Job]
        if (priority == LlmTaskPriority.BACKGROUND) {
            activeBgJob = selfJob
        }

        try {
            inferMutex.withLock {
                idleUnloadJob?.cancel()
                val (eng, loadMs) = ensureEngineLocked(
                    modelId = installed.spec.id,
                    modelFile = installed.file,
                    spec = installed.spec,
                    backendPref = backendPref,
                )
                val toolProviders: List<ToolProvider> = toolSets.map { tool(it) }
                val convConfig = ConversationConfig(
                    systemInstruction = Contents.of(systemPrompt),
                    tools = toolProviders,
                    samplerConfig = SamplerConfig(
                        topK = 32,
                        topP = 0.9,
                        temperature = temperature,
                        seed = 42,
                    ),
                )
                val conv = eng.createConversation(convConfig)
                val sb = StringBuilder()
                val startInferMs = System.currentTimeMillis()
                var firstChunkMs = 0L
                try {
                    conv.sendMessageAsync(
                        userPrompt,
                        thinkingConfig = ThinkingConfig(enableThinking = false),
                    ).collect { chunk ->
                        coroutineContext.ensureActive()
                        val piece = chunk.contents.contents
                            .filterIsInstance<Content.Text>()
                            .joinToString("") { it.text }
                        if (piece.isNotEmpty()) {
                            if (firstChunkMs == 0L) {
                                firstChunkMs = System.currentTimeMillis()
                            }
                            sb.append(piece)
                            onDelta(sb.toString())
                        }
                    }
                } catch (c: CancellationException) {
                    throw c
                } finally {
                    runCatching { conv.close() }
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
                )
                scheduleIdleUnloadLocked(idleUnloadSec)
                LlmGenerationResult(
                    text = text,
                    modelId = installed.spec.id,
                    backendUsed = loadedBackend,
                    loadMs = loadMs,
                    ttftMs = ttftMs,
                    durationMs = totalInferMs,
                    charsPerSec = speed,
                )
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
    ): LlmGenerationResult = generateStreaming(
        modelId = modelId,
        backendPref = backendPref,
        idleUnloadSec = idleUnloadSec,
        systemPrompt = "你是一个简洁的端侧助手，只用中文回答。",
        userPrompt = "用一句话概括什么是端侧大语言模型。",
        priority = LlmTaskPriority.FOREGROUND,
    )
}
