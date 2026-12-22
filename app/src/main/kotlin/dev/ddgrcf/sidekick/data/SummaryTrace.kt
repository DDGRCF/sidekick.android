package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import dev.ddgrcf.sidekick.core.store.SessionAiMetaEntity
import dev.ddgrcf.sidekick.util.ChatTrace
import java.util.concurrent.atomic.AtomicLong

/** Only counts, decisions and catalog IDs. Never export titles, prompts or session identifiers. */
internal class SummaryTrace(key: SummaryKey, mode: AiRefreshMode) {
    private val prefix = "key=${token(key)} run=${sequence.incrementAndGet()} mode=$mode"

    fun event(fields: String) = ChatTrace.i("ai.summary", "$prefix $fields")

    fun request(meta: SessionAiMetaEntity?, selected: String, active: Boolean, cache: Boolean, byConversation: Boolean) {
        event("request selected=${model(selected)} conv=$byConversation active=$active cache=$cache linked=${meta?.isLinked()} " +
            "stored=${model(meta?.modelId)} covered=${meta?.coveredMsgSeq} oldLen=${meta?.smartTitle?.length}")
    }

    fun decision(result: TranscriptCompactor.TitleDecision) {
        event("title source=${result.source} firstReject=${result.rejected} requests=${result.requests} " +
            "vagueFocus=${result.vagueFocus} focusLen=${result.focusLength} " +
            "candidateLen=${result.candidateLength} sameTopic=${result.sameTopic} sameTitle=${result.sameTitle}")
    }

    companion object {
        private val sequence = AtomicLong()
        private val salt = kotlin.random.Random.nextInt()
        private fun token(key: SummaryKey) = (key.hashCode() xor salt).toUInt().toString(16)

        fun model(id: String?) = LocalModelCatalog.specs.firstOrNull { it.id == id }?.id ?: "unknown"

        fun display(key: SummaryKey, fromConversation: Boolean, fromSession: Boolean, result: SummaryStreamState) {
            val source = when {
                fromConversation -> "conversation"
                fromSession -> "session"
                else -> "default"
            }
            ChatTrace.i("ai.summary", "key=${token(key)} list=$source sheetLen=${result.smartTitle.length} " +
                "updated=${result.updatedMs} cached=${result.cachedUsed} error=${result.error != null}")
        }
    }
}
