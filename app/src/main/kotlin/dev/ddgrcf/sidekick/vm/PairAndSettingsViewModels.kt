package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.os.Build
import dev.ddgrcf.sidekick.ui.chatReadingPositions
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.llm.InstalledLocalModel
import dev.ddgrcf.sidekick.core.llm.LlmEngineStatus
import dev.ddgrcf.sidekick.core.relay.QrPairingPayload
import dev.ddgrcf.sidekick.core.relay.RelayApi
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.relay.TokenManager
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.data.LlmBenchmarkUiState
import dev.ddgrcf.sidekick.data.LocalAiCoordinator
import dev.ddgrcf.sidekick.data.ModelTransferState
import dev.ddgrcf.sidekick.service.PushDistributorInfo
import dev.ddgrcf.sidekick.service.UnifiedPushManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject

@HiltViewModel
class PairViewModel @Inject constructor(
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val socketManager: RelaySocketManager,
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    private val _isError = MutableStateFlow(false)
    val isError: StateFlow<Boolean> = _isError.asStateFlow()

    private val _pairedSuccess = MutableStateFlow(false)
    val pairedSuccess: StateFlow<Boolean> = _pairedSuccess.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun consumePairedSuccess() {
        _pairedSuccess.value = false
    }

    fun pairWithQrJson(rawJson: String) {
        val qr = runCatching { json.decodeFromString<QrPairingPayload>(rawJson) }.getOrNull()
        if (qr == null || qr.v != 1 || qr.eid.isBlank()) {
            _isError.value = true
            _status.value = tr(R.string.docklet_invalid_pairing_qr_code)
            return
        }
        if (qr.psk.isBlank()) {
            _isError.value = true
            _status.value = tr(R.string.docklet_qr_code_is_missing_a_psk)
            return
        }
        approveAndHandshake(enrollId = qr.eid, userCode = null, expectedPk = qr.pk, psk = qr.psk)
    }

    fun pairWithManualCode(userCode: String, psk: String) {
        if (psk.isBlank()) {
            _isError.value = true
            _status.value = tr(R.string.docklet_one_time_psk_is_missing_downgrading)
            return
        }
        approveAndHandshake(enrollId = null, userCode = userCode.trim(), expectedPk = null, psk = psk.trim())
    }

    private fun approveAndHandshake(enrollId: String?, userCode: String?, expectedPk: String?, psk: String) {
        viewModelScope.launch {
            _busy.value = true
            _isError.value = false
            _status.value = tr(R.string.docklet_pairing)
            runCatching {
                var deviceId = secretStore.current().deviceId
                if (deviceId.isBlank()) {
                    val kp = secretStore.ensureNoiseKeyPair()
                    val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.publicKey)
                    val reg = tokenManager.withValidToken { url, tok ->
                        api.registerDevice(url, tok, "${Build.MANUFACTURER} ${Build.MODEL}".trim(), pubB64)
                    }
                    secretStore.updateTokens(reg.access_token, reg.expires_at_ms, reg.refresh_token, deviceId = reg.device_id)
                    deviceId = reg.device_id
                }
                val approved = tokenManager.withValidToken { url, tok ->
                    api.approveEnroll(url, tok, enrollId, userCode, deviceId)
                }
                socketManager.pairWithBridge(
                    bridgeId = approved.bridge_device_id,
                    pskB64 = psk,
                    expectedBridgePubB64 = expectedPk ?: approved.bridge_pubkey,
                )
                if (approved.bridge_name.isNotBlank()) {
                    secretStore.cacheBridgeNames(mapOf(approved.bridge_device_id to approved.bridge_name))
                }
                _isError.value = false
                _status.value = tr(R.string.docklet_successfully_paired, approved.bridge_name)
                _pairedSuccess.value = true
            }.onFailure { e ->
                _isError.value = true
                _status.value = e.message ?: tr(R.string.docklet_pairing_failed)
            }
            _busy.value = false
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val downloads: dev.ddgrcf.sidekick.ui.Downloads,
    private val api: RelayApi,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val socketManager: RelaySocketManager,
    private val coordinator: dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator,
    private val localAi: LocalAiCoordinator,
    private val pushManager: UnifiedPushManager,
) : ViewModel() {
    val prefs = secretStore.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, dev.ddgrcf.sidekick.core.store.SecretPrefs())

    fun pendingSavePaths(): Set<String> = downloads.rows.value.asSequence()
        .filter { it.record.uri.isEmpty() && it.record.cache.isNotBlank() }
        .map { it.record.cache }.toSet()

    val installedLocalModels: StateFlow<List<InstalledLocalModel>> = localAi.installedModels
    val localModelTransfer: StateFlow<ModelTransferState> = localAi.transferState
    val localLlmEngineStatus: StateFlow<LlmEngineStatus> = localAi.engineStatus
    val localLlmBenchmark: StateFlow<LlmBenchmarkUiState> = localAi.benchmarkState
    val modelsDirPath: String get() = localAi.modelsDirPath()

    private val _pushDistributors = MutableStateFlow<List<PushDistributorInfo>>(emptyList())
    val pushDistributors: StateFlow<List<PushDistributorInfo>> = _pushDistributors.asStateFlow()

    private val _pushBusy = MutableStateFlow(false)
    val pushBusy: StateFlow<Boolean> = _pushBusy.asStateFlow()

    private val _devices = MutableStateFlow<List<RelayDevice>>(emptyList())
    val devices: StateFlow<List<RelayDevice>> = _devices.asStateFlow()

    private val _otpauthUri = MutableStateFlow<String?>(null)
    val otpauthUri: StateFlow<String?> = _otpauthUri.asStateFlow()

    private val _recoveryCodes = MutableStateFlow<List<String>>(emptyList())
    val recoveryCodes: StateFlow<List<String>> = _recoveryCodes.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refreshDevices()
        refreshPushDistributors()
    }

    fun refreshPushDistributors() {
        _pushDistributors.value = runCatching { pushManager.listInstalledDistributors() }.getOrDefault(emptyList())
    }

    fun enableUnifiedPush(distributorPackage: String) {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.registerUnifiedPush(distributorPackage)
                _message.value = tr(R.string.docklet_registration_requested_from_distributor_waiting_for)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_unifiedpush_registration_failed) }
            _pushBusy.value = false
        }
    }

    fun saveDirectNtfyUrl(rawUrl: String) {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.saveDirectNtfyEndpoint(rawUrl)
                _message.value = tr(R.string.docklet_ntfy_offline_push_address_saved)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_failed_to_save_push_address) }
            _pushBusy.value = false
        }
    }

    fun disableOfflinePush() {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.disablePush()
                _message.value = tr(R.string.docklet_background_offline_push_disabled)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_failed_to_disable_push) }
            _pushBusy.value = false
        }
    }

    fun sendTestPush() {
        viewModelScope.launch {
            _pushBusy.value = true
            runCatching {
                pushManager.sendTestPush()
                _message.value = tr(R.string.docklet_requested_a_test_push_from_relay)
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_failed_to_send_test_push) }
            _pushBusy.value = false
        }
    }

    fun refreshDevices() {
        viewModelScope.launch {
            runCatching {
                val devs = tokenManager.withValidToken { url, tok -> api.listDevices(url, tok) }
                _devices.value = devs
                secretStore.cacheBridgeNames(
                    devs.filter { it.kind == "bridge" && it.name.isNotBlank() }.associate { it.id to it.name },
                )
            }
        }
    }

    fun enrollTotp() {
        viewModelScope.launch {
            runCatching {
                val res = tokenManager.withValidToken { url, tok -> api.enrollTotp(url, tok) }
                _otpauthUri.value = res.otpauth_uri
            }.onFailure { _message.value = it.message }
        }
    }

    fun confirmTotp(code: String) {
        viewModelScope.launch {
            runCatching {
                val res = tokenManager.withValidToken { url, tok -> api.confirmTotp(url, tok, code.trim()) }
                _otpauthUri.value = null
                _recoveryCodes.value = res.recovery_codes
            }.onFailure { _message.value = it.message ?: tr(R.string.docklet_totp_verification_failed) }
        }
    }

    fun dismissRecoveryCodes() {
        _recoveryCodes.value = emptyList()
    }

    fun setTerminalFont(id: String) {
        viewModelScope.launch { secretStore.updateTerminalFont(id = id) }
    }

    fun setTerminalFontSize(size: Float) {
        viewModelScope.launch { secretStore.updateTerminalFont(fontSize = size) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            secretStore.updateThemeMode(mode)
        }
    }

    fun updateNotificationPrefs(
        notifyTurnCompleted: Boolean? = null,
        notifyApprovals: Boolean? = null,
        notifyErrors: Boolean? = null,
        notifyLiveStatus: Boolean? = null,
        notifyPreview: Boolean? = null,
        notifyTurnSilent: Boolean? = null,
        notifyMinTurnSeconds: Int? = null,
    ) {
        viewModelScope.launch {
            secretStore.updateNotificationPrefs(
                notifyTurnCompleted = notifyTurnCompleted,
                notifyApprovals = notifyApprovals,
                notifyErrors = notifyErrors,
                notifyLiveStatus = notifyLiveStatus,
                notifyPreview = notifyPreview,
                notifyTurnSilent = notifyTurnSilent,
                notifyMinTurnSeconds = notifyMinTurnSeconds,
            )
        }
    }

    fun updateLocalLlmPrefs(
        enabled: Boolean? = null,
        modelId: String? = null,
        backend: String? = null,
        idleUnloadSec: Int? = null,
        autoTitle: Boolean? = null,
        pauseLowBattery: Boolean? = null,
        customUrlModelId: String? = null,
        customUrlValue: String? = null,
        maxTokens: Int? = null,
    ) {
        if (backend != null) {
            localAi.onBackendPreferenceChanged()
        } else if (maxTokens != null) {
            localAi.onContextLengthChanged()
        }
        viewModelScope.launch {
            secretStore.updateLocalLlmPrefs(
                enabled = enabled,
                modelId = modelId,
                backend = backend,
                idleUnloadSec = idleUnloadSec,
                autoTitle = autoTitle,
                pauseLowBattery = pauseLowBattery,
                customUrlModelId = customUrlModelId,
                customUrlValue = customUrlValue,
                maxTokens = maxTokens,
            )
        }
    }

    fun refreshLocalModels() {
        localAi.refreshInstalledModels()
    }

    fun downloadLocalModel(modelId: String, customUrl: String = "") {
        localAi.downloadModel(modelId, customUrl)
    }

    fun importLocalModel(modelId: String, uri: android.net.Uri) {
        localAi.importModel(modelId, uri)
    }

    fun cancelLocalModelTransfer() {
        localAi.cancelTransfer()
    }

    fun deleteLocalModel(modelId: String) {
        localAi.deleteModel(modelId)
    }

    fun unloadLocalModel() {
        localAi.unloadModelNow()
    }

    fun benchmarkLocalModel(modelId: String) {
        localAi.runBenchmark(modelId)
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            runCatching {
                tokenManager.withValidToken { url, tok -> api.revokeDevice(url, tok, deviceId) }
                secretStore.removePeerPin(deviceId)
                socketManager.removeBridge(deviceId)
                coordinator.clearBridge(deviceId)
                refreshDevices()
            }.onFailure { _message.value = it.message }
        }
    }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { pushManager.disablePush() }
            val cur = secretStore.current()
            api.logout(cur.relayUrl, cur.refreshToken)
            downloads.clearAccount()
            dev.ddgrcf.sidekick.util.ChatTrace.clear()
            context.chatReadingPositions().edit().clear().apply()
            coordinator.clearAll()
            socketManager.stop()
            secretStore.clearAuth()
            onDone()
        }
    }
}
