package dev.ddgrcf.sidekick.vm

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.ddgrcf.sidekick.core.relay.AuthResult
import dev.ddgrcf.sidekick.core.relay.RelayApi
import dev.ddgrcf.sidekick.core.relay.TokenManager
import dev.ddgrcf.sidekick.core.store.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val LAB_ENDPOINT = "https://163.47.43.135:18443"

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val api: RelayApi,
    private val secretStore: SecretStore,
    private val tokenManager: TokenManager,
) : ViewModel() {
    val isLoggedIn: StateFlow<Boolean?> = secretStore.prefs
        .map { it.refreshToken.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val themeMode: StateFlow<String> = secretStore.prefs
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "system")

    private val _relayUrl = MutableStateFlow(if (dev.ddgrcf.sidekick.BuildConfig.OFFICIAL) "https://117.72.202.164" else LAB_ENDPOINT)
    val relayUrl: StateFlow<String> = _relayUrl.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _navEvent = MutableStateFlow<AuthNavEvent>(AuthNavEvent.Idle)
    val navEvent: StateFlow<AuthNavEvent> = _navEvent.asStateFlow()

    init {
        viewModelScope.launch {
            tokenManager.logoutEvents.collect {
                _navEvent.value = AuthNavEvent.Idle
            }
        }
    }

    suspend fun pairedWorkstations() = secretStore.current().peerPins.keys

    fun setRelayUrl(url: String) {
        _relayUrl.value = url
    }

    fun buildGitHubStartUrl(): String {
        val base = RelayApi.normalizeHttp(_relayUrl.value)
        viewModelScope.launch { secretStore.updateRelayUrl(base) }
        return "$base/auth/github/start?redirect_uri=${dev.ddgrcf.sidekick.BuildConfig.AUTH_SCHEME}://auth/callback"
    }

    fun handleOAuthCallback(code: String) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching {
                val base = secretStore.current().relayUrl.ifBlank { RelayApi.normalizeHttp(_relayUrl.value) }
                switchRelayIfNeeded(base)
                secretStore.updateRelayUrl(base)
                when (val res = api.exchangeAuthCode(base, code)) {
                    is AuthResult.Authenticated -> {
                        completeAuthenticatedSession(base, res.tokens)
                    }
                    is AuthResult.MfaRequired -> {
                        _navEvent.value = AuthNavEvent.RequireTotp(res.mfaTicket, res.totpEnrolled)
                    }
                }
            }.onFailure { e ->
                _error.value = e.message ?: "登录失败"
            }
            _loading.value = false
        }
    }

    fun loginLab(code: String) {
        if (_loading.value) return
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching {
                val base = LAB_ENDPOINT
                require(code.matches(Regex("[0-9a-fA-F]{16}"))) { "请输入 16 位连接码" }
                switchRelayIfNeeded(base)
                secretStore.updateRelayUrl(base)
                val kp = secretStore.ensureNoiseKeyPair()
                val reply = api.loginLab(base, code.lowercase(), java.util.Base64.getEncoder().encodeToString(kp.publicKey))
                val pin = java.util.Base64.getDecoder().decode(reply.bridge_pubkey)
                require(pin.size == 32 && reply.tokens.device_id.isNotBlank())
                secretStore.pinPeer(reply.bridge_id, pin)
                secretStore.cacheBridgeNames(mapOf(reply.bridge_id to "工作站"))
                secretStore.updateLastBridgeId(reply.bridge_id)
                completeAuthenticatedSession(base, reply.tokens)
            }.onFailure { e ->
                _error.value = when (e) {
                    is javax.net.ssl.SSLPeerUnverifiedException, is javax.net.ssl.SSLHandshakeException ->
                        "服务器证书校验失败，请检查系统时间和应用版本"
                    is java.net.SocketTimeoutException -> "连接服务器超时，请切换网络后重试"
                    is java.io.IOException -> "服务器连接中断，请检查网络或代理后重试"
                    else -> e.message ?: "连接工作站失败"
                }
            }
            _loading.value = false
        }
    }

    fun verifyTotp(mfaTicket: String, code: String) {
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            runCatching {
                val base = secretStore.current().relayUrl
                val tok = api.verifyTotp(base, mfaTicket, code.trim())
                completeAuthenticatedSession(base, tok)
            }.onFailure { e ->
                _error.value = e.message ?: "验证码错误"
            }
            _loading.value = false
        }
    }

    private suspend fun switchRelayIfNeeded(newBase: String) {
        val prev = secretStore.current().relayUrl
        if (prev.isNotBlank() && prev != newBase) {
            secretStore.clearAuth()
        }
    }

    private suspend fun completeAuthenticatedSession(base: String, tok: dev.ddgrcf.sidekick.core.relay.TokenPair) {
        secretStore.updateTokens(
            tok.access_token,
            tok.expires_at_ms,
            tok.refresh_token,
            tok.user_id,
            tok.device_id,
        )
        ensurePhoneDeviceRegistered(base, tok.access_token)
        _navEvent.value = AuthNavEvent.LoggedIn
    }

    fun consumeNavEvent() {
        _navEvent.value = AuthNavEvent.Idle
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch {
            secretStore.updateThemeMode(mode)
        }
    }

    private suspend fun ensurePhoneDeviceRegistered(base: String, accessToken: String) {
        val prefs = secretStore.current()
        if (prefs.deviceId.isNotBlank()) return
        val kp = secretStore.ensureNoiseKeyPair()
        val pubB64 = java.util.Base64.getEncoder().encodeToString(kp.publicKey)
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android" }
        val reg = api.registerDevice(base, accessToken, model, pubB64)
        secretStore.updateTokens(reg.access_token, reg.expires_at_ms, reg.refresh_token, deviceId = reg.device_id)
    }
}
