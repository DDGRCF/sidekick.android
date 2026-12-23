// 2026-12-22 补足历史重置后缺失的标题依据，复用已生成的概要。
package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.core.llm.CompactMessage
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import dev.ddgrcf.sidekick.core.store.SessionAiMetaEntity
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

/** 只在主题依据缺失时补页，游标不再前移或历史重置时立即结束。 */
internal suspend fun summaryWithRequests(
    initial: List<CompactMessage>,
    oldest: suspend () -> Long?,
    fetch: suspend () -> Boolean,
    reload: suspend () -> List<CompactMessage>,
): List<CompactMessage> {
    var rows = initial
    var previous = Long.MAX_VALUE
    repeat(3) {
        if (TranscriptCompactor.compactForTitle(rows.filter { it.isUser }).isNotBlank()) return rows
        val before = oldest() ?: return rows
        if (before <= 1 || before >= previous) return rows
        previous = before
        val added = fetch()
        rows = reload()
        if (!added) return rows
    }
    return rows
}

/** 仅以缓存覆盖范围内的用户意图补题，保留原概要正文和文件列表。 */
internal fun SessionAiMetaEntity.recoveredTitle(rows: List<CompactMessage>): String {
    if (smartTitle.isNotBlank() || rows.none { it.isUser && it.seq <= coveredMsgSeq }) return ""
    return TranscriptCompactor.linkedSummary(
        summaryMarkdown, rows.filter { it.seq <= coveredMsgSeq },
        knownFiles = touchedFilesCsv.split(',').filter { it.isNotBlank() },
    ).title
}

internal data class SummaryKey(val bridge: String, val session: String)

internal fun SessionAiMetaEntity.matchesModel(selected: String): Boolean =
    modelId == selected && isLinked()

// 旧版可能只写过标题，或独立刷新标题后仍留着旧概要。
internal fun SessionAiMetaEntity.isLinked(): Boolean {
    if (summaryMarkdown.isBlank()) return false
    val topic = TranscriptCompactor.summaryTitle(summaryMarkdown)
    // 无可靠标题也记录已处理的消息边界，重新打开时无需反复推理。
    if (smartTitle.isEmpty()) return titleMsgSeq == coveredMsgSeq && topic.isEmpty()
    return (titleMsgSeq == coveredMsgSeq || titleMsgSeq == 0L) &&
        TranscriptCompactor.isUsableSmartTitle(smartTitle) && topic == smartTitle
}

// 只在增量结果发布时保护同一会话、同一模型已验证的标题。全量重算不引入旧主题。
internal fun TranscriptCompactor.SessionSummary.forPublication(
    previous: SessionAiMetaEntity?,
    mode: AiRefreshMode,
): TranscriptCompactor.SessionSummary? {
    if (title.isNotBlank() || previous == null || previous.smartTitle.isBlank()) return this
    if (mode == AiRefreshMode.FULL) return null
    return copy(title = previous.smartTitle, markdown = tr(R.string.docklet_topic_n_n_n, previous.smartTitle, markdown))
}

// 自动任务为推理工作区和聊天界面预留空间，已加载的权重无需重复计算。
internal fun automaticSummaryFits(available: Long, threshold: Long, low: Boolean, coldBytes: Long): Boolean =
    !low && available - threshold - coldBytes >= 768L * 1024 * 1024

internal fun needsAutomaticSummary(messages: List<CompactMessage>, covered: Long): Boolean {
    val request = messages.lastOrNull { it.isUser &&
        TranscriptCompactor.extractUserIntent(it.textParts.joinToString("\n"), 200).isNotBlank()
    } ?: return false
    val reply = messages.lastOrNull { it.isAssistant && it.textParts.any(String::isNotBlank) } ?: return false
    return request.seq > covered && reply.seq > request.seq
}

/** 标题刷新、列表和聊天页共用一条生成流。页面退出只结束观察，生成成功仍会写入 Room。 */
internal class SummaryRuns(private val scope: CoroutineScope) {
    private data class Frame(val state: SummaryStreamState, val finished: Boolean)
    private class Run(val model: String, val full: Boolean) {
        val stream = MutableStateFlow<Frame?>(null)
        fun accepts(requested: String, mode: AiRefreshMode) =
            model == requested && (mode != AiRefreshMode.FULL || full)
    }
    private val runs = mutableMapOf<SummaryKey, Run>()

    private fun MutableStateFlow<Frame?>.updates() = filterNotNull().transformWhile {
        emit(it.state)
        !it.finished
    }

    fun active(key: SummaryKey, model: String, mode: AiRefreshMode): Flow<SummaryStreamState>? =
        synchronized(runs) { runs[key]?.takeIf { it.accepts(model, mode) }?.stream?.updates() }

    fun startOrJoin(
        key: SummaryKey,
        model: String,
        mode: AiRefreshMode,
        trace: SummaryTrace? = null,
        generate: suspend ((SummaryStreamState) -> Unit) -> SummaryStreamState,
    ): Flow<SummaryStreamState> {
        val run = Run(model, mode == AiRefreshMode.FULL)
        val stream = run.stream
        val previous = synchronized(runs) {
            val current = runs[key]
            if (current != null && current.accepts(model, mode)) {
                trace?.event("joined concurrent=true")
                return current.stream.updates()
            }
            runs.put(key, run)
        }
        scope.launch {
            val result = try {
                // 同一会话按顺序写库。全量重算等待增量结束，但不接收它的结果。
                if (previous != null) {
                    trace?.event("queued previousFull=${previous.full} modelChanged=${previous.model != model}")
                    previous.stream.updates().last()
                }
                generate { stream.value = Frame(it, false) }
            } catch (_: CancellationException) {
                SummaryStreamState(error = tr(R.string.docklet_generation_interrupted_try_again))
            } catch (e: Exception) {
                SummaryStreamState(error = e.message ?: tr(R.string.docklet_could_not_generate_a_summary))
            }
            synchronized(runs) { runs.remove(key, run) }
            stream.value = Frame(result, true)
        }
        return stream.updates()
    }
}
