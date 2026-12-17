package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.data.SessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class AgentDefaultsController(
    private val scope: CoroutineScope,
    private val repo: SessionRepository,
    private val route: () -> SessionRoute,
    private val _toast: MutableStateFlow<String?>,
    private val _sessionConfig: StateFlow<SessionConfigUi?>,
) {
    private val bridgeId get() = route().bridge
    private val tool get() = route().tool
    private val _agentDefault = MutableStateFlow<AgentDefaultUi?>(null)
    val agentDefault: StateFlow<AgentDefaultUi?> = _agentDefault.asStateFlow()
    private val _agentDefaultBusy = MutableStateFlow(false)
    val agentDefaultBusy: StateFlow<Boolean> = _agentDefaultBusy.asStateFlow()
    private var agentDefaultJob: Job? = null
    private var agentDefaultGen = 0L
    private var agentDefaultKey = ""
    private var agentDefaultLoaded = false
    fun refreshAgentDefault(force: Boolean = false) {
        val key = "$bridgeId\u0000$tool"
        if (bridgeId.isBlank() || tool.isBlank() || tool.equals("shell", ignoreCase = true)) return
        if (!force && agentDefaultLoaded && agentDefaultKey == key && agentDefaultJob?.isActive != true) return
        agentDefaultKey = key
        val gen = ++agentDefaultGen
        agentDefaultJob?.cancel()
        _agentDefaultBusy.value = true
        agentDefaultJob = scope.launch {
            runCatchingNonCancel { repo.getAgentDefault(bridgeId, tool) }
                .onSuccess { d ->
                    if (gen == agentDefaultGen && key == "$bridgeId\u0000$tool") {
                        _agentDefault.value = AgentDefaultUi(
                            tool = d?.tool.orEmpty().ifBlank { tool },
                            model = d?.model.orEmpty(),
                            thinkingLevel = d?.thinking_level.orEmpty(),
                        )
                        agentDefaultLoaded = true
                    }
                }
                .onFailure {
                    if (gen == agentDefaultGen) _toast.value = "读取默认配置失败"
                }
            if (gen == agentDefaultGen) _agentDefaultBusy.value = false
        }
    }

    fun saveAgentDefault() {
        val cfg = _sessionConfig.value ?: return
        if (bridgeId.isBlank() || tool.isBlank() || cfg.model.isBlank() || _agentDefaultBusy.value) return
        val model = cfg.model
        val level = cfg.thinkingLevel
        val gen = ++agentDefaultGen
        agentDefaultJob?.cancel()
        _agentDefaultBusy.value = true
        agentDefaultJob = scope.launch {
            runCatchingNonCancel { repo.setAgentDefault(bridgeId, tool, model, level) }
                .onSuccess { d ->
                    if (gen == agentDefaultGen) {
                        _agentDefault.value = AgentDefaultUi(tool, d?.model.orEmpty(), d?.thinking_level.orEmpty())
                        agentDefaultLoaded = true
                        _toast.value = "已设为新会话默认"
                    }
                }
                .onFailure {
                    if (gen == agentDefaultGen) _toast.value = "保存默认配置失败"
                }
            if (gen == agentDefaultGen) _agentDefaultBusy.value = false
        }
    }

    fun clearAgentDefault() {
        if (bridgeId.isBlank() || tool.isBlank() || _agentDefaultBusy.value) return
        val gen = ++agentDefaultGen
        agentDefaultJob?.cancel()
        _agentDefaultBusy.value = true
        agentDefaultJob = scope.launch {
            runCatchingNonCancel { repo.clearAgentDefault(bridgeId, tool) }
                .onSuccess { d ->
                    if (gen == agentDefaultGen) {
                        _agentDefault.value = AgentDefaultUi(tool, d?.model.orEmpty(), d?.thinking_level.orEmpty())
                        agentDefaultLoaded = true
                        _toast.value = "已取消默认配置"
                    }
                }
                .onFailure {
                    if (gen == agentDefaultGen) _toast.value = "取消默认配置失败"
                }
            if (gen == agentDefaultGen) _agentDefaultBusy.value = false
        }
    }

    fun reset() {
        agentDefaultGen++
        agentDefaultJob?.cancel()
        agentDefaultJob = null
        agentDefaultKey = ""
        agentDefaultLoaded = false
        _agentDefault.value = null
        _agentDefaultBusy.value = false
    }
}
