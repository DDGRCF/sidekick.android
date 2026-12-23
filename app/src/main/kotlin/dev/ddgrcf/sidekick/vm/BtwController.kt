package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.data.SessionRepository
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class BtwController(
    private val scope: CoroutineScope,
    private val repo: SessionRepository,
    private val route: () -> SessionRoute,
    private val _toast: MutableStateFlow<String?>,
) {
    private val bridgeId get() = route().bridge
    private val sid get() = route().session
    private val convId get() = route().conversation
    private val tool get() = route().tool
    private val _btwState = MutableStateFlow(BtwSheetState())
    val btwState: StateFlow<BtwSheetState> = _btwState.asStateFlow()
    private var btwJob: Job? = null
    fun openBtwSheet(quote: QuotedMessage? = null, autoSubmitQuestion: String? = null) {
        val autoQ = autoSubmitQuestion?.trim().orEmpty()
        _btwState.update { cur ->
            cur.copy(
                visible = true,
                pendingQuote = if (autoQ.isEmpty() && quote != null) quote else cur.pendingQuote,
            )
        }
        if (autoQ.isNotEmpty()) {
            if (_btwState.value.isBusy) {
                _toast.value = tr(R.string.docklet_the_previous_aside_is_still_being)
                return
            }
            sendBtwQuestionInternal(autoQ, explicitQuote = quote, clearPendingQuote = false)
        }
    }

    fun dismissBtwSheet() {
        _btwState.update { it.copy(visible = false) }
    }

    fun clearBtwQuote() {
        _btwState.update { it.copy(pendingQuote = null) }
    }

    fun clearBtwHistory() {
        btwJob?.cancel()
        btwJob = null
        _btwState.update { it.copy(turns = emptyList(), pendingQuote = null) }
    }

    fun cancelBtwQuery() {
        btwJob?.cancel()
        btwJob = null
        _btwState.update { cur ->
            cur.copy(
                turns = cur.turns.map { t ->
                    if (t.isLoading) t.copy(isLoading = false, error = tr(R.string.docklet_cancelled)) else t
                },
            )
        }
    }

    fun sendBtwQuestion(rawQuestion: String) {
        sendBtwQuestionInternal(rawQuestion, explicitQuote = null, clearPendingQuote = true)
    }

    fun retryBtwTurn(turnId: String) {
        if (_btwState.value.isBusy) return
        val target = _btwState.value.turns.firstOrNull { it.id == turnId } ?: return
        _btwState.update { cur ->
            cur.copy(turns = cur.turns.filterNot { it.id == turnId })
        }
        val quote = if (target.quoteExcerpt.isNotBlank()) {
            QuotedMessage(target.quoteAuthor.ifBlank { tr(R.string.docklet_conversation) }, target.quoteExcerpt)
        } else {
            null
        }
        sendBtwQuestionInternal(target.question, explicitQuote = quote, clearPendingQuote = false)
    }

    private fun sendBtwQuestionInternal(
        rawQuestion: String,
        explicitQuote: QuotedMessage?,
        clearPendingQuote: Boolean,
    ) {
        val question = rawQuestion.trim()
        if (question.isEmpty() || _btwState.value.isBusy) return
        val bid = bridgeId
        if (bid.isBlank()) {
            _toast.value = tr(R.string.docklet_not_connected_to_the_bridge_host)
            return
        }
        val quote = explicitQuote ?: if (clearPendingQuote) _btwState.value.pendingQuote else null
        val priorHistory = _btwState.value.turns
            .filter { !it.isLoading && it.error == null && it.answer.isNotBlank() }
            .flatMap { listOf("user" to it.question, "assistant" to it.answer) }
        val turnId = UUID.randomUUID().toString()
        val newTurn = BtwTurnUi(
            id = turnId,
            question = question,
            quoteAuthor = quote?.author.orEmpty(),
            quoteExcerpt = quote?.excerpt.orEmpty(),
            isLoading = true,
        )
        _btwState.update { cur ->
            cur.copy(
                visible = true,
                pendingQuote = if (clearPendingQuote) null else cur.pendingQuote,
                turns = cur.turns + newTurn,
            )
        }

        val activeSid = sid.takeIf { it.isNotBlank() && !it.startsWith("_resume_") }.orEmpty()
        val effectiveConvId = convId.ifBlank {
            route().activeConversation.takeUnless { it.startsWith("_pending_") }.orEmpty()
        }
        val activeTool = tool
        val activeCwd = route().cwd
        btwJob?.cancel()
        btwJob = scope.launch {
            val res = runCatching {
                repo.queryBtw(
                    bridgeId = bid,
                    sid = activeSid,
                    tool = activeTool,
                    cwd = activeCwd,
                    convId = effectiveConvId,
                    question = question,
                    quoteAuthor = quote?.author.orEmpty(),
                    quoteExcerpt = quote?.excerpt.orEmpty(),
                    history = priorHistory,
                )
            }
            res.onSuccess { resp ->
                _btwState.update { cur ->
                    cur.copy(
                        turns = cur.turns.map { t ->
                            if (t.id == turnId) {
                                t.copy(
                                    answer = resp.answer,
                                    model = resp.model,
                                    isLoading = false,
                                    error = null,
                                )
                            } else {
                                t
                            }
                        },
                    )
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) throw err
                _btwState.update { cur ->
                    cur.copy(
                        turns = cur.turns.map { t ->
                            if (t.id == turnId) {
                                t.copy(isLoading = false, error = err.message ?: tr(R.string.docklet_aside_query_failed))
                            } else {
                                t
                            }
                        },
                    )
                }
            }
        }
    }

    fun reset() {
        btwJob?.cancel()
        btwJob = null
        _btwState.value = BtwSheetState()
    }
}
