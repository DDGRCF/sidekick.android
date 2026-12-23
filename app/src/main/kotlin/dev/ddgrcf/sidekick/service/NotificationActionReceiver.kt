package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.proto.v1.RuntimeAnswer
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

@AndroidEntryPoint
class NotificationActionReceiver : BroadcastReceiver() {
    @Inject
    lateinit var repository: SessionRepository

    @Inject
    lateinit var notifier: AgentEventNotifier

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val bridgeId = intent.getStringExtra(EXTRA_BRIDGE_ID).orEmpty()
        val sid = intent.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        if (bridgeId.isBlank() || sid.isBlank()) return

        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty()
        val toolName = intent.getStringExtra(EXTRA_TOOL_NAME).orEmpty()
        val questionId = intent.getStringExtra(EXTRA_QUESTION_ID).orEmpty()
        val agentTool = intent.getStringExtra(EXTRA_AGENT_TOOL).orEmpty()
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)

        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                withTimeout(ACTION_TIMEOUT_MS) {
                    when (action) {
                        ACTION_APPROVE_ONCE, ACTION_APPROVE_SESSION, ACTION_DECLINE -> {
                            if (requestId.isBlank()) return@withTimeout
                            val decision = when (action) {
                                ACTION_APPROVE_ONCE -> "accept"
                                ACTION_APPROVE_SESSION -> "acceptForSession"
                                else -> "decline"
                            }
                            runCatching {
                                repository.respondRuntimeRequest(
                                    bridgeId = bridgeId,
                                    sid = sid,
                                    requestId = requestId,
                                    decision = decision,
                                )
                            }.onSuccess {
                                notifier.onApprovalActionHandled(bridgeId, sid, requestId, decision, toolName)
                            }.onFailure { err ->
                                notifier.onActionFailed(
                                    bridgeId = bridgeId,
                                    sid = sid,
                                    notifId = notifId,
                                    tool = agentTool,
                                    errorText = tr(R.string.docklet_approval_failed, err.message ?: tr(R.string.docklet_tap_to_open_the_session_and)),
                                )
                            }
                        }

                        ACTION_INLINE_REPLY -> {
                            val replyText = RemoteInput.getResultsFromIntent(intent)
                                ?.getCharSequence(KEY_REPLY_TEXT)
                                ?.toString()
                                ?.trim()
                                .orEmpty()
                            if (replyText.isBlank()) return@withTimeout
                            val res = runCatching {
                                if (requestId.isNotBlank() && questionId.isNotBlank()) {
                                    repository.respondRuntimeRequest(
                                        bridgeId = bridgeId,
                                        sid = sid,
                                        requestId = requestId,
                                        answers = listOf(
                                            RuntimeAnswer(
                                                question_id = questionId,
                                                custom_text = replyText,
                                            ),
                                        ),
                                    )
                                } else {
                                    repository.sendInput(
                                        bridgeId = bridgeId,
                                        sid = sid,
                                        text = replyText,
                                        submit = true,
                                    )
                                }
                            }
                            res.onSuccess {
                                if (requestId.isNotBlank() && questionId.isNotBlank()) {
                                    notifier.onApprovalActionHandled(bridgeId, sid, requestId, "answered", toolName)
                                } else {
                                    notifier.onInlineReplySent(bridgeId, sid, notifId)
                                }
                            }.onFailure { err ->
                                notifier.onActionFailed(
                                    bridgeId = bridgeId,
                                    sid = sid,
                                    notifId = notifId,
                                    tool = agentTool,
                                    errorText = when (err.message) {
                                        "request not pending", "runtime session not found" -> tr(R.string.docklet_this_question_has_closed_and_no)
                                        "invalid response" -> tr(R.string.docklet_invalid_answer_open_the_session_to)
                                        else -> tr(R.string.docklet_could_not_send_reply, err.message ?: tr(R.string.docklet_tap_to_open_the_session_and))
                                    },
                                )
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val ACTION_TIMEOUT_MS = 10_000L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        const val ACTION_APPROVE_ONCE = "dev.ddgrcf.sidekick.action.APPROVE_ONCE"
        const val ACTION_APPROVE_SESSION = "dev.ddgrcf.sidekick.action.APPROVE_SESSION"
        const val ACTION_DECLINE = "dev.ddgrcf.sidekick.action.DECLINE"
        const val ACTION_INLINE_REPLY = "dev.ddgrcf.sidekick.action.INLINE_REPLY"

        const val KEY_REPLY_TEXT = "key_reply_text"

        const val EXTRA_BRIDGE_ID = "extra_bridge_id"
        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_REQUEST_ID = "extra_request_id"
        const val EXTRA_TOOL_NAME = "extra_tool_name"
        const val EXTRA_QUESTION_ID = "extra_question_id"
        const val EXTRA_AGENT_TOOL = "extra_agent_tool"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
