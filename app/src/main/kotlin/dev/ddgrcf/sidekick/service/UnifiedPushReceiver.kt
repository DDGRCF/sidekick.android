package dev.ddgrcf.sidekick.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

@Serializable
data class OfflinePushPayload(
    val v: Int = 1,
    val kind: String = "",
    val bridge_id: String = "",
    val bridge_name: String = "",
    val sid: String = "",
    val tool: String = "",
    val ts: Long = 0L,
)

@AndroidEntryPoint
class UnifiedPushReceiver : BroadcastReceiver() {
    @Inject
    lateinit var pushManager: UnifiedPushManager

    @Inject
    lateinit var notifier: AgentEventNotifier

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pending = goAsync()
        val appCtx = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (action) {
                    UnifiedPushManager.ACTION_NEW_ENDPOINT -> {
                        val token = intent.getStringExtra(UnifiedPushManager.EXTRA_TOKEN).orEmpty()
                        val endpoint = intent.getStringExtra(UnifiedPushManager.EXTRA_ENDPOINT).orEmpty()
                        pushManager.onNewEndpointReceived(token, endpoint)
                            .onFailure { Log.w(TAG, "failed to sync UnifiedPush endpoint", it) }
                    }

                    UnifiedPushManager.ACTION_REGISTRATION_FAILED -> {
                        val msg = intent.getStringExtra(UnifiedPushManager.EXTRA_MESSAGE).orEmpty()
                        Log.w(TAG, "UnifiedPush registration failed: $msg")
                    }

                    UnifiedPushManager.ACTION_UNREGISTERED -> {
                        val token = intent.getStringExtra(UnifiedPushManager.EXTRA_TOKEN).orEmpty()
                        pushManager.onUnregisteredFromDistributor(token)
                    }

                    UnifiedPushManager.ACTION_MESSAGE -> {
                        val raw = intent.getByteArrayExtra(UnifiedPushManager.EXTRA_BYTES_MESSAGE)
                            ?.toString(Charsets.UTF_8)
                            ?: intent.getStringExtra(UnifiedPushManager.EXTRA_MESSAGE)
                            ?: ""
                        handleIncomingPush(appCtx, raw)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "UnifiedPush broadcast handling error", t)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handleIncomingPush(appCtx: Context, raw: String) {
        val payload = parseOfflinePushPayload(raw)

        notifier.postOfflinePushWakeup(
            kind = payload.kind,
            bridgeId = payload.bridge_id,
            bridgeName = payload.bridge_name,
            sid = payload.sid,
            tool = payload.tool,
        )

        // Best-effort tunnel wakeup so full E2E transcript/approval details sync right away.
        // Android 12+ may refuse background FGS starts; ignore safely since the notification is posted.
        runCatching {
            RelayForegroundService.start(appCtx)
        }
    }

    companion object {
        private const val TAG = "UnifiedPushReceiver"
        private val payloadJson = Json { ignoreUnknownKeys = true }

        internal fun parseOfflinePushPayload(raw: String): OfflinePushPayload {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) {
                return OfflinePushPayload(kind = "turn_completed")
            }
            return runCatching {
                payloadJson.decodeFromString<OfflinePushPayload>(trimmed)
            }.getOrElse {
                OfflinePushPayload(kind = "turn_completed")
            }
        }
    }
}
