package dev.ddgrcf.sidekick.core.store

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dev.ddgrcf.sidekick.core.noise.DHKeyPair
import dev.ddgrcf.sidekick.core.noise.NoiseSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

@Serializable
data class SecretPrefs(
    val relayUrl: String = "",
    val accessToken: String = "",
    val accessExpiresAtMs: Long = 0L,
    val refreshToken: String = "",
    val userId: String = "",
    val userLogin: String = "",
    val deviceId: String = "",
    val noiseStaticPrivB64: String = "",
    val peerPins: Map<String, String> = emptyMap(),
    val lastBridgeId: String = "",
    val themeMode: String = "system",
    val notifyTurnCompleted: Boolean = true,
    val notifyApprovals: Boolean = true,
    val notifyErrors: Boolean = true,
    val notifyLiveStatus: Boolean = true,
    val notifyPreview: Boolean = true,
    val notifyTurnSilent: Boolean = false,
    val notifyMinTurnSeconds: Int = 0,
    val bridgeNames: Map<String, String> = emptyMap(),
    val localLlmEnabled: Boolean = false,
    val localLlmModelId: String = "minicpm5-2b",
    val localLlmBackend: String = "auto",
    val localLlmIdleUnloadSec: Int = 120,
    val localLlmAutoTitle: Boolean = true,
    val localLlmPauseLowBattery: Boolean = true,
    val localLlmCustomUrls: Map<String, String> = emptyMap(),
    val localLlmMaxTokens: Int = 0,
    val pushEnabled: Boolean = false,
    val pushMode: String = "unifiedpush",
    val pushDistributor: String = "",
    val pushEndpoint: String = "",
    val pushToken: String = "",
    // Last ntfy message id the phone's own topic subscriber has consumed. ntfy keeps a
    // 12h server-side cache, so reconnecting with `since=<id>` replays only what this
    // device missed instead of the whole topic.
    val pushNtfyLastId: String = "",
    // Terminal display: "" means the system monospace face; otherwise the id of a user
    // font installed under filesDir/terminal-fonts/.
    val terminalFontId: String = "",
    val terminalFontSize: Float = 11.5f,
)

object SecretPrefsSerializer : Serializer<SecretPrefs> {
    private val json = Json { ignoreUnknownKeys = true }

    override val defaultValue: SecretPrefs = SecretPrefs()

    override suspend fun readFrom(input: InputStream): SecretPrefs {
        val text = input.readBytes().toString(Charsets.UTF_8)
        if (text.isBlank()) return defaultValue
        return try {
            json.decodeFromString<SecretPrefs>(text)
        } catch (e: Exception) {
            throw CorruptionException("Cannot read SecretPrefs", e)
        }
    }

    override suspend fun writeTo(t: SecretPrefs, output: OutputStream) {
        output.write(json.encodeToString(t).toByteArray(Charsets.UTF_8))
    }
}

class SecretStore(
    private val dataStore: DataStore<SecretPrefs>,
) {
    val prefs: Flow<SecretPrefs> = dataStore.data

    suspend fun current(): SecretPrefs = dataStore.data.first()

    suspend fun updateRelayUrl(url: String) {
        dataStore.updateData { it.copy(relayUrl = url.trim().trimEnd('/')) }
    }

    suspend fun updateTokens(
        accessToken: String,
        expiresAtMs: Long,
        refreshToken: String,
        userId: String = "",
        deviceId: String = "",
    ) {
        dataStore.updateData { cur ->
            cur.copy(
                accessToken = accessToken,
                accessExpiresAtMs = expiresAtMs,
                refreshToken = refreshToken.ifEmpty { cur.refreshToken },
                userId = userId.ifEmpty { cur.userId },
                deviceId = deviceId.ifEmpty { cur.deviceId },
            )
        }
    }

    suspend fun updateDeviceId(deviceId: String) {
        dataStore.updateData { it.copy(deviceId = deviceId) }
    }

    suspend fun updateLastBridgeId(bridgeId: String) {
        dataStore.updateData { it.copy(lastBridgeId = bridgeId) }
    }

    suspend fun updateTerminalFont(id: String? = null, fontSize: Float? = null) {
        val normalizedSize = fontSize?.coerceIn(7.5f, 22f)
        dataStore.updateData { cur ->
            cur.copy(
                terminalFontId = (id ?: cur.terminalFontId).trim(),
                terminalFontSize = normalizedSize ?: cur.terminalFontSize,
            )
        }
    }

    suspend fun updateThemeMode(mode: String) {
        val normalized = when (mode.lowercase()) {
            "dark", "light" -> mode.lowercase()
            else -> "system"
        }
        dataStore.updateData { it.copy(themeMode = normalized) }
    }

    suspend fun updateNotificationPrefs(
        notifyTurnCompleted: Boolean? = null,
        notifyApprovals: Boolean? = null,
        notifyErrors: Boolean? = null,
        notifyLiveStatus: Boolean? = null,
        notifyPreview: Boolean? = null,
        notifyTurnSilent: Boolean? = null,
        notifyMinTurnSeconds: Int? = null,
    ) {
        dataStore.updateData { cur ->
            val clampedMin = (notifyMinTurnSeconds ?: cur.notifyMinTurnSeconds).coerceAtLeast(0)
            cur.copy(
                notifyTurnCompleted = notifyTurnCompleted ?: cur.notifyTurnCompleted,
                notifyApprovals = notifyApprovals ?: cur.notifyApprovals,
                notifyErrors = notifyErrors ?: cur.notifyErrors,
                notifyLiveStatus = notifyLiveStatus ?: cur.notifyLiveStatus,
                notifyPreview = notifyPreview ?: cur.notifyPreview,
                notifyTurnSilent = notifyTurnSilent ?: cur.notifyTurnSilent,
                notifyMinTurnSeconds = clampedMin,
            )
        }
    }

    suspend fun updatePushPrefs(
        pushEnabled: Boolean? = null,
        pushMode: String? = null,
        pushDistributor: String? = null,
        pushEndpoint: String? = null,
        pushToken: String? = null,
        pushNtfyLastId: String? = null,
    ) {
        dataStore.updateData { cur ->
            cur.copy(
                pushEnabled = pushEnabled ?: cur.pushEnabled,
                pushMode = pushMode ?: cur.pushMode,
                pushDistributor = pushDistributor ?: cur.pushDistributor,
                pushEndpoint = pushEndpoint ?: cur.pushEndpoint,
                pushToken = pushToken ?: cur.pushToken,
                pushNtfyLastId = pushNtfyLastId ?: cur.pushNtfyLastId,
            )
        }
    }

    suspend fun cacheBridgeNames(names: Map<String, String>) {
        if (names.isEmpty()) return
        val cleaned = names.filterValues { it.isNotBlank() }
        if (cleaned.isEmpty()) return
        dataStore.updateData { cur ->
            val merged = cur.bridgeNames + cleaned
            if (merged == cur.bridgeNames) cur else cur.copy(bridgeNames = merged)
        }
    }

    suspend fun updateLocalLlmPrefs(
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
        dataStore.updateData { cur ->
            val nextUrls = if (!customUrlModelId.isNullOrBlank() && customUrlValue != null) {
                val trimmed = customUrlValue.trim()
                if (trimmed.isEmpty()) cur.localLlmCustomUrls - customUrlModelId else cur.localLlmCustomUrls + (customUrlModelId to trimmed)
            } else {
                cur.localLlmCustomUrls
            }
            val nextMaxTokens = maxTokens?.let { v ->
                if (v in setOf(0, 2048, 4096, 8192)) v else 0
            } ?: cur.localLlmMaxTokens
            cur.copy(
                localLlmEnabled = enabled ?: cur.localLlmEnabled,
                localLlmModelId = modelId?.trim()?.takeIf { it.isNotEmpty() } ?: cur.localLlmModelId,
                localLlmBackend = backend?.trim()?.takeIf { it.isNotEmpty() } ?: cur.localLlmBackend,
                localLlmIdleUnloadSec = idleUnloadSec?.coerceAtLeast(0) ?: cur.localLlmIdleUnloadSec,
                localLlmAutoTitle = autoTitle ?: cur.localLlmAutoTitle,
                localLlmPauseLowBattery = pauseLowBattery ?: cur.localLlmPauseLowBattery,
                localLlmCustomUrls = nextUrls,
                localLlmMaxTokens = nextMaxTokens,
            )
        }
    }

    suspend fun ensureNoiseKeyPair(): DHKeyPair {
        var result: DHKeyPair? = null
        dataStore.updateData { cur ->
            if (cur.noiseStaticPrivB64.isNotEmpty()) {
                val priv = Base64.getDecoder().decode(cur.noiseStaticPrivB64)
                result = NoiseSession.keyPairFromPrivate(priv)
                cur
            } else {
                val kp = NoiseSession.generateKeyPair()
                result = kp
                val privB64 = Base64.getEncoder().encodeToString(kp.privateKey)
                cur.copy(noiseStaticPrivB64 = privB64)
            }
        }
        return result ?: error("failed to initialize noise key pair")
    }

    suspend fun pinPeer(deviceId: String, pubkey: ByteArray) {
        val b64 = Base64.getEncoder().encodeToString(pubkey)
        dataStore.updateData { cur ->
            cur.copy(peerPins = cur.peerPins + (deviceId to b64))
        }
    }

    suspend fun getPeerPin(deviceId: String): ByteArray? {
        val b64 = current().peerPins[deviceId] ?: return null
        return Base64.getDecoder().decode(b64)
    }

    suspend fun removePeerPin(deviceId: String) {
        dataStore.updateData { cur ->
            cur.copy(
                peerPins = cur.peerPins - deviceId,
                bridgeNames = cur.bridgeNames - deviceId,
                lastBridgeId = if (cur.lastBridgeId == deviceId) "" else cur.lastBridgeId,
            )
        }
    }

    suspend fun clearAuth() {
        dataStore.updateData { cur ->
            SecretPrefs(
                relayUrl = cur.relayUrl,
                noiseStaticPrivB64 = cur.noiseStaticPrivB64,
                peerPins = emptyMap(),
                themeMode = cur.themeMode,
                notifyTurnCompleted = cur.notifyTurnCompleted,
                notifyApprovals = cur.notifyApprovals,
                notifyErrors = cur.notifyErrors,
                notifyLiveStatus = cur.notifyLiveStatus,
                notifyPreview = cur.notifyPreview,
                notifyTurnSilent = cur.notifyTurnSilent,
                notifyMinTurnSeconds = cur.notifyMinTurnSeconds,
                localLlmEnabled = cur.localLlmEnabled,
                localLlmModelId = cur.localLlmModelId,
                localLlmBackend = cur.localLlmBackend,
                localLlmIdleUnloadSec = cur.localLlmIdleUnloadSec,
                localLlmAutoTitle = cur.localLlmAutoTitle,
                localLlmPauseLowBattery = cur.localLlmPauseLowBattery,
                localLlmCustomUrls = cur.localLlmCustomUrls,
                localLlmMaxTokens = cur.localLlmMaxTokens,
                pushMode = cur.pushMode,
            )
        }
    }

    companion object {
        fun fingerprintFromBase64(b64: String): String {
            return try {
                val raw = Base64.getDecoder().decode(b64)
                val digest = MessageDigest.getInstance("SHA-256").digest(raw)
                digest.take(6).joinToString("") { "%02x".format(it) }
            } catch (_: Exception) {
                ""
            }
        }

        fun create(context: Context): SecretStore {
            AeadConfig.register()
            val keysetHandle = AndroidKeysetManager.Builder()
                .withSharedPref(context.applicationContext, "sidekick_tink_keyset", "sidekick_tink_prefs")
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri("android-keystore://sidekick_master_key")
                .build()
                .keysetHandle
            val aead = keysetHandle.getPrimitive(Aead::class.java)
            val ds = DataStoreFactory.create(
                serializer = AeadSerializer(aead, SecretPrefsSerializer),
                corruptionHandler = ReplaceFileCorruptionHandler { SecretPrefs() },
                produceFile = { File(context.applicationContext.filesDir, "sidekick_secrets.pb") },
            )
            return SecretStore(ds)
        }
    }
}
