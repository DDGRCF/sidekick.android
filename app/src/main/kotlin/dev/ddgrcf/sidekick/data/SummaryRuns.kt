package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.llm.CompactMessage
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import dev.ddgrcf.sidekick.core.store.SessionAiMetaEntity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

internal data class SummaryKey(val bridge: String, val session: String)

// 旧版可能只写过标题，或独立刷新标题后仍留着旧概要。
internal fun SessionAiMetaEntity.isLinked(): Boolean {
    if (summaryMarkdown.isBlank()) return false
    val topic = TranscriptCompactor.summaryTitle(summaryMarkdown)
    // 无可靠标题也记录已处理的消息边界，重新打开时无需反复推理。
    if (smartTitle.isEmpty()) return titleMsgSeq == coveredMsgSeq && topic.isEmpty()
    return (titleMsgSeq == coveredMsgSeq || titleMsgSeq == 0L) &&
        TranscriptCompactor.isUsableSmartTitle(smartTitle) && topic == smartTitle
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
    private val runs = ConcurrentHashMap<SummaryKey, MutableStateFlow<Frame?>>()

    private fun MutableStateFlow<Frame?>.updates() = filterNotNull().transformWhile {
        emit(it.state)
        !it.finished
    }

    fun active(key: SummaryKey): Flow<SummaryStreamState>? = runs[key]?.updates()

    fun startOrJoin(
        key: SummaryKey,
        generate: suspend ((SummaryStreamState) -> Unit) -> SummaryStreamState,
    ): Flow<SummaryStreamState> {
        val stream = MutableStateFlow<Frame?>(null)
        runs.putIfAbsent(key, stream)?.let { return it.updates() }
        scope.launch {
            val result = try {
                generate { stream.value = Frame(it, false) }
            } catch (_: CancellationException) {
                SummaryStreamState(error = "生成已中断，请重试")
            } catch (e: Exception) {
                SummaryStreamState(error = e.message ?: "生成概要失败")
            }
            runs.remove(key, stream)
            stream.value = Frame(result, true)
        }
        return stream.updates()
    }
}
