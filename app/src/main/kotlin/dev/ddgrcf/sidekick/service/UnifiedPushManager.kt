package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.core.relay.RelayApi
import dev.ddgrcf.sidekick.core.relay.TokenManager
import dev.ddgrcf.sidekick.core.store.SecretStore
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class PushDistributorInfo(
    val packageName: String,
    val label: String,
)

/**
 * Native, zero-dependency implementation of the UnifiedPush Android connector
 * protocol plus direct ntfy topic URL registration against sidekick-relay.
 */
@Singleton
class UnifiedPushManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val secretStore: SecretStore,
    private val api: RelayApi,
    private val tokenManager: TokenManager,
) {
    fun listInstalledDistributors(): List<PushDistributorInfo> {
        val pm = context.packageManager
        val intent = Intent(ACTION_REGISTER)
        val matches = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryBroadcastReceivers(intent, PackageManager.MATCH_ALL)
        }
        val seen = LinkedHashSet<String>()
        val out = mutableListOf<PushDistributorInfo>()
        for (ri in matches) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = runCatching {
                val appInfo = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(pkg)
            out += PushDistributorInfo(packageName = pkg, label = label)
        }
        return out.sortedBy { it.label.lowercase() }
    }

    suspend fun registerUnifiedPush(distributorPackage: String): String {
        val pkg = distributorPackage.trim()
        require(pkg.isNotEmpty()) { tr(R.string.docklet_select_an_installed_unifiedpush_distributor_such) }
        val cur = secretStore.current()
        val token = cur.pushToken.ifBlank { UUID.randomUUID().toString() }
        secretStore.updatePushPrefs(
            pushEnabled = true,
            pushMode = MODE_UNIFIED_PUSH,
            pushDistributor = pkg,
            pushToken = token,
        )
        val broadcast = Intent(ACTION_REGISTER).apply {
            setPackage(pkg)
            putExtra(EXTRA_TOKEN, token)
            putExtra(EXTRA_APPLICATION, context.packageName)
            putExtra(EXTRA_MESSAGE, tr(R.string.docklet_docklet_offline_alerts))
        }
        context.sendBroadcast(broadcast)
        return token
    }

    suspend fun saveDirectNtfyEndpoint(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        require(trimmed.startsWith("https://")) { tr(R.string.docklet_the_ntfy_endpoint_must_start_with) }
        val cur = secretStore.current()
        if (cur.pushDistributor.isNotBlank() && cur.pushToken.isNotBlank()) {
            sendUnregisterBroadcast(cur.pushDistributor, cur.pushToken)
        }
        val deviceId = cur.deviceId
        require(deviceId.isNotBlank()) { tr(R.string.docklet_this_device_is_not_registered_sign) }
        val saved = tokenManager.withValidToken { baseUrl, accessToken ->
            api.registerPush(baseUrl, accessToken, deviceId, trimmed, MODE_NTFY)
        }
        secretStore.updatePushPrefs(
            pushEnabled = true,
            pushMode = MODE_NTFY,
            pushDistributor = "",
            pushEndpoint = saved.push_endpoint.ifBlank { trimmed },
            // A new topic has its own message history; resuming from the old
            // topic's cursor would replay unrelated ids or skip the fresh ones.
            pushNtfyLastId = "",
        )
        return saved.push_endpoint.ifBlank { trimmed }
    }

    suspend fun onNewEndpointReceived(token: String, endpoint: String): Result<String> = runCatching {
        val cur = secretStore.current()
        if (cur.pushToken.isNotBlank() && token.isNotBlank() && cur.pushToken != token) {
            error(tr(R.string.docklet_ignoring_mismatched_unifiedpush_token))
        }
        val clean = endpoint.trim()
        require(clean.isNotEmpty()) { tr(R.string.docklet_the_distributor_returned_an_empty_endpoint) }
        val deviceId = cur.deviceId
        if (deviceId.isNotBlank()) {
            tokenManager.withValidToken { baseUrl, accessToken ->
                api.registerPush(baseUrl, accessToken, deviceId, clean, MODE_UNIFIED_PUSH)
            }
        }
        secretStore.updatePushPrefs(
            pushEnabled = true,
            pushMode = MODE_UNIFIED_PUSH,
            pushEndpoint = clean,
        )
        clean
    }

    suspend fun disablePush() {
        val cur = secretStore.current()
        if (cur.pushDistributor.isNotBlank() && cur.pushToken.isNotBlank()) {
            sendUnregisterBroadcast(cur.pushDistributor, cur.pushToken)
        }
        if (cur.deviceId.isNotBlank()) {
            runCatching {
                tokenManager.withValidToken { baseUrl, accessToken ->
                    api.clearPush(baseUrl, accessToken, cur.deviceId)
                }
            }
        }
        secretStore.updatePushPrefs(
            pushEnabled = false,
            pushDistributor = "",
            pushEndpoint = "",
            pushToken = "",
            pushNtfyLastId = "",
        )
    }

    suspend fun onUnregisteredFromDistributor(token: String) {
        val cur = secretStore.current()
        if (cur.pushToken.isNotBlank() && token.isNotBlank() && cur.pushToken != token) return
        if (cur.deviceId.isNotBlank()) {
            runCatching {
                tokenManager.withValidToken { baseUrl, accessToken ->
                    api.clearPush(baseUrl, accessToken, cur.deviceId)
                }
            }
        }
        secretStore.updatePushPrefs(
            pushEnabled = false,
            pushEndpoint = "",
        )
    }

    suspend fun sendTestPush() {
        val cur = secretStore.current()
        require(cur.deviceId.isNotBlank()) { tr(R.string.docklet_this_device_is_not_registered) }
        require(cur.pushEndpoint.isNotBlank()) { tr(R.string.docklet_no_valid_offline_push_endpoint_available) }
        tokenManager.withValidToken { baseUrl, accessToken ->
            api.sendTestPush(baseUrl, accessToken, cur.deviceId)
        }
    }

    private fun sendUnregisterBroadcast(distributorPackage: String, token: String) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_UNREGISTER).apply {
                    setPackage(distributorPackage)
                    putExtra(EXTRA_TOKEN, token)
                },
            )
        }
    }

    companion object {
        const val MODE_UNIFIED_PUSH = "unifiedpush"
        const val MODE_NTFY = "ntfy"

        const val ACTION_REGISTER = "org.unifiedpush.android.distributor.REGISTER"
        const val ACTION_UNREGISTER = "org.unifiedpush.android.distributor.UNREGISTER"

        const val ACTION_NEW_ENDPOINT = "org.unifiedpush.android.connector.NEW_ENDPOINT"
        const val ACTION_REGISTRATION_FAILED = "org.unifiedpush.android.connector.REGISTRATION_FAILED"
        const val ACTION_UNREGISTERED = "org.unifiedpush.android.connector.UNREGISTERED"
        const val ACTION_MESSAGE = "org.unifiedpush.android.connector.MESSAGE"

        const val EXTRA_TOKEN = "token"
        const val EXTRA_APPLICATION = "application"
        const val EXTRA_ENDPOINT = "endpoint"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_BYTES_MESSAGE = "bytesMessage"
    }
}
