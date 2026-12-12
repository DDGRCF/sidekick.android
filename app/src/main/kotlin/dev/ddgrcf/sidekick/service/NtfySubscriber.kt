package dev.ddgrcf.sidekick.service

import android.util.Log
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.SecretStore
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Consumes the user's own ntfy topic so the app renders offline pushes itself
 * instead of handing them to the ntfy app.
 *
 * Why this exists: `PUT /devices/:id/push` registers a *publish* URL. Nothing on
 * the phone read the topic back, so the "direct ntfy" mode delivered into the ntfy
 * app's notification shade and never reached [AgentEventNotifier] — the approval /
 * question channels and the session deep link were silently dropped, and every
 * push looked like a plain "turn completed" alert.
 *
 * Only one connection is kept at a time, and it is parked while the relay tunnel is
 * up: the bridge does not dispatch pushes to an online phone, so subscribing then
 * would only race the waking socket for the same event.
 */
@Singleton
class NtfySubscriber @Inject constructor(
    private val secretStore: SecretStore,
    private val notifier: AgentEventNotifier,
    private val socketManager: RelaySocketManager,
) {
    private val client = OkHttpClient.Builder()
        // The stream never ends on its own; ntfy emits a keepalive within ~45s.
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var running = false

    fun start(scope: CoroutineScope) {
        if (running) return
        running = true
        scope.launch { supervisionLoop() }
    }

    fun stop() {
        running = false
        activeCall?.cancel()
        activeCall = null
    }

    private suspend fun supervisionLoop() {
        secretStore.prefs
            .map { prefs ->
                // Keyed on the endpoint only: the consumed message id is stored back
                // into prefs, so keying on it would restart the stream per event.
                if (prefs.pushEnabled && prefs.pushMode == UnifiedPushManager.MODE_NTFY) {
                    prefs.pushEndpoint.trim()
                } else {
                    ""
                }
            }
            .combine(socketManager.connectionState) { endpoint, state ->
                if (state == ConnectionState.CONNECTED) "" else endpoint
            }
            .distinctUntilChanged()
            .collectLatest { endpoint ->
                activeCall?.cancel()
                activeCall = null
                if (endpoint.isBlank()) return@collectLatest
                streamWithRetry(endpoint, secretStore.current().pushNtfyLastId)
            }
    }

    private suspend fun streamWithRetry(endpoint: String, initialCursor: String) {
        var cursor = initialCursor
        var backoffMs = QUICK_RETRY_MS
        while (running && currentCoroutineContext().isActive) {
            val outcome = runStream(endpoint, cursor)
            cursor = outcome.lastId
            backoffMs = if (outcome.reachedServer) {
                QUICK_RETRY_MS
            } else {
                (backoffMs * 2).coerceAtMost(BACKOFF_MAX_MS)
            }
            delay(backoffMs)
        }
    }

    /**
     * Runs one subscription attempt and returns once the stream ends. `reachedServer`
     * marks an attempt that got an HTTP 200, so a topic that dies right after a
     * healthy start reconnects immediately instead of ramping back off.
     */
    private suspend fun runStream(endpoint: String, cursor: String): StreamOutcome {
        val url = if (cursor.isBlank()) "$endpoint/json" else "$endpoint/json?since=$cursor"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/x-ndjson")
            .build()

        var lastId = cursor
        var reachedServer = false
        var lastError: IOException? = null
        callbackFlow<String> {
            val call = client.newCall(request)
            activeCall = call
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!call.isCanceled()) {
                        Log.w(TAG, "ntfy stream failed", e)
                        lastError = e
                    }
                    close()
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            Log.w(TAG, "ntfy stream HTTP ${resp.code}")
                            lastError = IOException("ntfy HTTP ${resp.code}")
                            close()
                            return
                        }
                        reachedServer = true
                        val source = resp.body?.source() ?: run {
                            lastError = IOException("ntfy stream has no body")
                            close()
                            return
                        }
                        try {
                            while (!source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                if (line.isBlank()) continue
                                if (trySendBlocking(line).isFailure) break
                            }
                        } catch (e: IOException) {
                            if (!call.isCanceled()) {
                                Log.w(TAG, "ntfy stream read error", e)
                                lastError = e
                            }
                        }
                    }
                    close()
                }
            })
            awaitClose {
                activeCall = null
                runCatching { call.cancel() }
            }
        }.collect { line ->
            val delivered = parseNtfyLine(line) ?: return@collect
            if (delivered.id.isNotBlank() && delivered.id == lastId) return@collect
            deliver(delivered)
            if (delivered.id.isNotBlank()) {
                lastId = delivered.id
                // The tunnel may return before this HTTP stream ends.
                if (secretStore.current().pushEndpoint.trim() == endpoint) {
                    runCatching { secretStore.updatePushPrefs(pushNtfyLastId = lastId) }
                }
            }
        }
        return StreamOutcome(lastId, reachedServer, lastError)
    }

    private suspend fun deliver(delivered: NtfyMessage) {
        notifier.postOfflinePushWakeup(
            kind = delivered.payload.kind,
            bridgeId = delivered.payload.bridge_id,
            bridgeName = delivered.payload.bridge_name,
            sid = delivered.payload.sid,
            tool = delivered.payload.tool,
        )
    }

    private data class StreamOutcome(
        val lastId: String,
        val reachedServer: Boolean,
        @Suppress("unused") val error: IOException?,
    )

    companion object {
        private const val TAG = "NtfySubscriber"
        private const val QUICK_RETRY_MS = 2_000L
        private const val BACKOFF_MAX_MS = 60_000L

        private val lineJson = Json { ignoreUnknownKeys = true }

        internal data class NtfyMessage(val id: String, val payload: OfflinePushPayload)

        /**
         * Decodes one line of the ntfy `/json` stream. Returns null for every event
         * that is not a notification (`open`, `keepalive`, `message_clear`, …) and
         * for a message whose body is not the push envelope, so a hand-published
         * test message on the same topic cannot produce a bogus alert.
         */
        internal fun parseNtfyLine(line: String): NtfyMessage? {
            val obj = runCatching { lineJson.parseToJsonElement(line).jsonObject }.getOrNull() ?: return null
            val event = runCatching { obj["event"]?.jsonPrimitive?.content }.getOrNull()
            if (event != "message") return null
            val id = runCatching { obj["id"]?.jsonPrimitive?.content }.getOrNull().orEmpty()
            val body = runCatching { obj["message"]?.jsonPrimitive?.content }.getOrNull().orEmpty()
            if (id.isBlank() || !body.trimStart().startsWith("{")) return null
            val payload = runCatching {
                lineJson.decodeFromString<OfflinePushPayload>(body)
            }.getOrNull() ?: return null
            return NtfyMessage(id, payload)
        }
    }
}
