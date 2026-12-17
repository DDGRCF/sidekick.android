package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.util.ChatTrace
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Collections
import java.util.IdentityHashMap

enum class ToolActivityKind {
    COMMAND,
    READ,
    EDIT,
    SEARCH,
    WEB,
    AGENT,
    OTHER,
}

data class TranslatedToolActivity(
    val callId: String,
    val kind: ToolActivityKind,
    val verb: String,
    val target: String,
    val statusLabel: String,
    val isRunning: Boolean,
    val isError: Boolean,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val detailInput: String = "",
    val detailDiff: String = "",
    val detailOutput: String = "",
    val rawToolName: String = "",
    // Timestamp of the message carrying the tool call / its result, used for the
    // execution pulse ("running for 45s"). 0 when unknown.
    val startedMs: Long = 0,
    val endedMs: Long = 0,
    // True for a tool result whose ToolCall lived in another turn. Those are re-attached to
    // their call by stitchToolResultsAcrossTurns instead of rendering as a detached card.
    val orphanResult: Boolean = false,
)

data class ChatQuestionOption(
    val label: String,
    val description: String = "",
)

data class ChatQuestionPrompt(
    val callId: String,
    val header: String,
    val question: String,
    val options: List<ChatQuestionOption>,
    val multiSelect: Boolean = false,
    val answered: Boolean = false,
    val answerSummary: String = "",
    val questionId: String = "",
    val selectedAnswers: List<String>? = null,
    val cancelled: Boolean = false,
)

sealed interface TurnWorkStep {
    data class Thinking(val text: String) : TurnWorkStep

    /**
     * Assistant prose inside an interleaved turn. Kept in the timeline (not hoisted into a
     * separate list) so the reader sees the agent's words in the exact position they were
     * emitted, between the tool calls they describe.
     */
    data class Prose(val text: String) : TurnWorkStep
    data class Note(val text: String) : TurnWorkStep
    data class Activity(val activity: TranslatedToolActivity) : TurnWorkStep
    data class Question(val prompt: ChatQuestionPrompt) : TurnWorkStep
    data class Media(val media: UiPart.Media) : TurnWorkStep
}

data class SessionAttachmentEntry(
    val turnIndex: Int,
    val turnKey: String,
    val senderLabel: String,
    val isUser: Boolean,
    val media: UiPart.Media,
    val contextExcerpt: String,
)

sealed interface ChatTurn {
    val key: String

    /** First record. This remains stable when more steps arrive. */
    val seq: Long

    /** Last folded record, used to detect content changes, never for prompt ordering. */
    val lastSeq: Long get() = seq

    data class User(
        override val key: String,
        override val seq: Long,
        val textParts: List<UiPart.Text>,
        val mediaParts: List<UiPart.Media>,
        override val lastSeq: Long = seq,
    ) : ChatTurn

    data class Assistant(
        override val key: String,
        override val seq: Long,
        val model: String?,
        val thinkingBlocks: List<String>,
        val activities: List<TranslatedToolActivity>,
        val timeline: List<TurnWorkStep> = emptyList(),
        val questions: List<ChatQuestionPrompt> = emptyList(),
        val textBlocks: List<String>,
        val mediaParts: List<UiPart.Media>,
        override val lastSeq: Long = seq,
    ) : ChatTurn

    data class SystemEvent(
        override val key: String,
        override val seq: Long,
        val kind: String,
        val title: String,
        val detail: String = "",
        val isError: Boolean = false,
        override val lastSeq: Long = seq,
    ) : ChatTurn
}

fun hasNonQuestionToolCall(parts: List<UiPart>): Boolean =
    parts.filterIsInstance<UiPart.ToolCall>()
        .any { !isInteractiveQuestionTool(normalizeToolName(it.name)) }

private val harnessBlockRegex = Regex(
    """<(environment_context|permissions\s+instructions|collaboration_mode|skills_instructions|multi_agent_role|multi_agent_mode|user_instructions|system-reminder|ide_opened_file|ide_selection|t3_code_[a-zA-Z0-9_]+|ADDITIONAL_METADATA|USER_SETTINGS_CHANGE|INSTRUCTIONS)\b[^>]*>[\s\S]*?</(?:environment_context|permissions\s+instructions|collaboration_mode|skills_instructions|multi_agent_role|multi_agent_mode|user_instructions|system-reminder|ide_opened_file|ide_selection|t3_code_[a-zA-Z0-9_]+|ADDITIONAL_METADATA|USER_SETTINGS_CHANGE|INSTRUCTIONS)>""",
    setOf(RegexOption.IGNORE_CASE),
)

private val userRequestRegex = Regex("""<USER_REQUEST>\s*([\s\S]*?)\s*</USER_REQUEST>""", setOf(RegexOption.IGNORE_CASE))
private val lenientJson = Json { ignoreUnknownKeys = true }

fun cleanUserPromptText(raw: String): String {
    var s = raw.trim()
    if (s.isEmpty()) return ""
    val match = userRequestRegex.find(s)
    if (match != null) {
        s = match.groupValues[1].trim()
    }
    s = harnessBlockRegex.replace(s, "")
    return s.trim()
}

/**
 * Translates raw sequential protocol/JSONL messages into modern T3Code-style semantic turns:
 * - Drops internal system/developer prompts and empty injected harness envelopes.
 * - Merges consecutive assistant/tool steps between user prompts into a single coherent Assistant turn.
 * - Pairs ToolCall + ToolResult into human-readable work-log entries with diff/command summaries.
 */
fun groupMessagesIntoChatTurns(
    messages: List<MessageEntity>,
    decodeParts: (String) -> List<UiPart>,
): List<ChatTurn> = finalizeTurns(rawTurns(messages, decodeParts))

private fun finalizeTurns(turns: List<ChatTurn>) =
    settleStaleCompactionEvents(stitchToolResultsAcrossTurns(turns))

// Owned by one collector. Only cache at boundaries where flushAssistant has reset
// all pending state. Late results and compaction still reconcile across the boundary.
internal class IncrementalTurnGrouper(private val decodeParts: (String) -> List<UiPart>) {
    private var prefixRows = emptyList<MessageEntity>()
    private var prefixTurns = emptyList<ChatTurn>()

    fun group(rows: List<MessageEntity>): List<ChatTurn> {
        if (rows.size < prefixRows.size || rows.subList(0, prefixRows.size) != prefixRows) {
            prefixRows = emptyList()
            prefixTurns = emptyList()
        }
        val offset = prefixRows.size
        var completedRows = 0
        var completedTurns = 0
        val tail = rawTurns(rows.subList(offset, rows.size), decodeParts) { rowCount, turnCount ->
            completedRows = rowCount
            completedTurns = turnCount
        }
        val all = if (prefixTurns.isEmpty()) tail else prefixTurns + tail
        if (completedRows > 0) {
            prefixRows = rows.take(offset + completedRows)
            prefixTurns = all.take(prefixTurns.size + completedTurns)
        }
        return finalizeTurns(all)
    }
}

private fun rawTurns(
    messages: List<MessageEntity>,
    decodeParts: (String) -> List<UiPart>,
    onBoundary: (Int, Int) -> Unit = { _, _ -> },
): List<ChatTurn> {
    val turns = mutableListOf<ChatTurn>()

    var pendingStartSeq: Long? = null
    var pendingLastSeq: Long = 0L
    var pendingModel: String? = null
    val pendingThinking = mutableListOf<String>()
    val pendingCalls = mutableListOf<UiPart.ToolCall>()
    val pendingResultsById = LinkedHashMap<String, UiPart.ToolResult>()
    val orphanResults = mutableListOf<UiPart.ToolResult>()
    val pendingTexts = mutableListOf<String>()
    val pendingMedia = mutableListOf<UiPart.Media>()
    // Per-part timestamps taken from the containing message, for execution-pulse
    // durations. Keyed by object identity / callId because parts carry no time.
    val callStartMs = IdentityHashMap<UiPart.ToolCall, Long>()
    val resultMsByCallId = HashMap<String, Long>()
    // Chronological raw entries inside the current continuous Assistant turn:
    // ("thinking" -> text, "text" -> text, "call" -> ToolCall)
    val rawOrder = mutableListOf<Any>()

    fun flushAssistant() {
        val startSeq = pendingStartSeq ?: return
        val activities = mutableListOf<TranslatedToolActivity>()
        val questions = mutableListOf<ChatQuestionPrompt>()
        val usedResultIds = HashSet<String>()
        val translatedByCall = IdentityHashMap<UiPart.ToolCall, TranslatedToolActivity>()
        val questionsByCall = IdentityHashMap<UiPart.ToolCall, List<ChatQuestionPrompt>>()
        val hasLaterTextOrThinkingByCall = IdentityHashMap<UiPart.ToolCall, Boolean>()
        val hasLaterToolCallByCall = IdentityHashMap<UiPart.ToolCall, Boolean>()
        var seenTextOrThinkingAfter = false
        var seenToolCallAfter = false
        for (idx in rawOrder.lastIndex downTo 0) {
            when (val entry = rawOrder[idx]) {
                is UiPart.Text, is UiPart.Thinking -> seenTextOrThinkingAfter = true
                is UiPart.ToolCall -> {
                    if (seenTextOrThinkingAfter) hasLaterTextOrThinkingByCall[entry] = true
                    if (seenToolCallAfter) hasLaterToolCallByCall[entry] = true
                    seenToolCallAfter = true
                }
            }
        }
        for (call in pendingCalls) {
            val res = if (call.callId.isNotBlank()) pendingResultsById[call.callId] else null
            if (res != null) usedResultIds += call.callId
            val extractedQuestions = extractInteractiveQuestions(call, res)
            if (extractedQuestions.isNotEmpty()) {
                questions += extractedQuestions
                questionsByCall[call] = extractedQuestions
            } else {
                // Only content that followed this call *inside its own turn* proves the call is
                // done. A user prompt that splits the turn proves nothing: the agent keeps working
                // after an interjection, so treating a split turn as "over" used to freeze a still
                // running step into a fake "完成" card above the user's new message.
                val hasLaterTextOrThinking = hasLaterTextOrThinkingByCall[call] == true
                val hasLaterToolCall = hasLaterToolCallByCall[call] == true
                val superseded = hasLaterTextOrThinking || (res != null && hasLaterToolCall)
                val translated = translateToolActivity(
                    call,
                    res,
                    superseded = superseded,
                    startedMs = callStartMs[call] ?: 0,
                    endedMs = resultMsByCallId[call.callId] ?: 0,
                )
                activities += translated
                translatedByCall[call] = translated
            }
        }
        val orphanActivities = mutableListOf<TranslatedToolActivity>()
        for ((cid, res) in pendingResultsById) {
            if (cid !in usedResultIds) {
                val a = translateOrphanToolResult(res)
                activities += a
                orphanActivities += a
            }
        }
        for (res in orphanResults) {
            val a = translateOrphanToolResult(res)
            activities += a
            orphanActivities += a
        }

        // Strict timeline: prose, thinking and tool activity are emitted in the exact order
        // the agent produced them. Aggregating every tool call into one card above a block of
        // text (the previous layout) destroyed that ordering, so a reader could not tell what
        // the agent said before versus after a failing command. `textBlocks` is still filled
        // for copy/quote actions, which need the answer as one string.
        val timeline = mutableListOf<TurnWorkStep>()
        val finalTexts = mutableListOf<String>()
        rawOrder.forEachIndexed { index, entry ->
            when (entry) {
                is UiPart.Thinking -> timeline += TurnWorkStep.Thinking(entry.text.trim())
                is UiPart.ToolCall -> {
                    val qs = questionsByCall[entry]
                    if (qs != null) {
                        qs.forEach { timeline += TurnWorkStep.Question(it) }
                    } else {
                        translatedByCall[entry]?.let { timeline += TurnWorkStep.Activity(it) }
                    }
                }
                is UiPart.Text -> {
                    val next = rawOrder.getOrNull(index + 1) as? UiPart.ToolCall
                    val prompts = next?.let { questionsByCall[it] }
                    val t = if (prompts == null) entry.text.trim() else stripQuestionEcho(entry.text, prompts)
                    if (t.isNotEmpty()) {
                        finalTexts += t
                        timeline += TurnWorkStep.Prose(t)
                    }
                }
                is UiPart.Media -> timeline += TurnWorkStep.Media(entry)
                is UiPart.SystemEvent -> Unit
            }
        }
        for (oa in orphanActivities) {
            timeline += TurnWorkStep.Activity(oa)
        }

        val hasContent = pendingThinking.isNotEmpty() ||
            activities.isNotEmpty() ||
            timeline.isNotEmpty() ||
            questions.isNotEmpty() ||
            finalTexts.isNotEmpty() ||
            pendingMedia.isNotEmpty()
        if (hasContent) {
            ChatTrace.d(
                "turn.flush",
                "assistant turn key=asst-$startSeq seq=$startSeq model=$pendingModel " +
                    "thinking=${pendingThinking.size} calls=${pendingCalls.size} results=${pendingResultsById.size} " +
                    "orphans=${orphanResults.size} timeline=${timeline.size} texts=${finalTexts.size}",
            )
            turns += ChatTurn.Assistant(
                key = "asst-$startSeq",
                seq = startSeq,
                model = pendingModel,
                thinkingBlocks = pendingThinking.toList(),
                activities = activities,
                timeline = timeline,
                questions = questions,
                textBlocks = finalTexts,
                mediaParts = pendingMedia.toList(),
                lastSeq = maxOf(startSeq, pendingLastSeq),
            )
        }
        pendingStartSeq = null
        pendingLastSeq = 0L
        pendingModel = null
        pendingThinking.clear()
        pendingCalls.clear()
        pendingResultsById.clear()
        orphanResults.clear()
        pendingTexts.clear()
        pendingMedia.clear()
        callStartMs.clear()
        resultMsByCallId.clear()
        rawOrder.clear()
    }

    for ((index, msg) in messages.withIndex()) {
        val role = msg.role
        val parts = decodeParts(msg.partsJson)
        val systemEvents = parts.filterIsInstance<UiPart.SystemEvent>()
        if (systemEvents.isNotEmpty()) {
            flushAssistant()
            systemEvents.forEachIndexed { idx, ev ->
                turns += ChatTurn.SystemEvent(
                    key = if (systemEvents.size == 1) "sys-${msg.seq}" else "sys-${msg.seq}-$idx",
                    seq = msg.seq,
                    kind = ev.kind,
                    title = ev.title,
                    detail = ev.detail,
                    isError = ev.isError,
                )
            }
            onBoundary(index + 1, turns.size)
            continue
        }
        if (role != "ROLE_USER" && role != "ROLE_ASSISTANT" && role != "ROLE_TOOL") {
            continue
        }
        if (parts.isEmpty()) continue

        if (role == "ROLE_USER") {
            val cleanedTexts = parts.filterIsInstance<UiPart.Text>()
                .mapNotNull { tp ->
                    val cleaned = cleanUserPromptText(tp.text)
                    if (cleaned.isNotEmpty()) UiPart.Text(cleaned) else null
                }
            val media = parts.filterIsInstance<UiPart.Media>()
            if (cleanedTexts.isEmpty() && media.isEmpty()) {
                continue
            }
            flushAssistant()
            ChatTrace.d(
                "turn.user",
                "user turn key=user-${msg.seq} seq=${msg.seq} texts=${cleanedTexts.size} media=${media.size}",
            )
            turns += ChatTurn.User(
                key = "user-${msg.seq}",
                seq = msg.seq,
                textParts = cleanedTexts,
                mediaParts = media,
            )
            onBoundary(index + 1, turns.size)
            continue
        }

        if (pendingStartSeq == null) {
            pendingStartSeq = msg.seq
        }
        pendingLastSeq = maxOf(pendingLastSeq, msg.seq)
        if (!msg.model.isNullOrBlank()) {
            pendingModel = msg.model
        }
        for (p in parts) {
            when (p) {
                is UiPart.Thinking -> {
                    val t = p.text.trim()
                    if (t.isNotEmpty()) {
                        pendingThinking += t
                        rawOrder += UiPart.Thinking(t)
                    }
                }
                is UiPart.ToolCall -> {
                    pendingCalls += p
                    if (msg.createdMs > 0) callStartMs[p] = msg.createdMs
                    rawOrder += p
                }
                is UiPart.ToolResult -> {
                    if (p.callId.isNotBlank()) {
                        pendingResultsById[p.callId] = p
                        if (msg.createdMs > 0) resultMsByCallId[p.callId] = msg.createdMs
                    } else {
                        orphanResults += p
                    }
                }
                is UiPart.Text -> {
                    val t = p.text.trim()
                    if (t.isNotEmpty()) {
                        pendingTexts += t
                        rawOrder += UiPart.Text(t)
                    }
                }
                is UiPart.Media -> {
                    pendingMedia += p
                    rawOrder += p
                }
                is UiPart.SystemEvent -> Unit
            }
        }
    }
    flushAssistant()
    return turns
}

/**
 * A `compact_started` system event is rewritten in place by the bridge to `compact_completed` or
 * `compact_failed` on the same seq. If an older cache still contains a `compact_started` row that
 * is already followed by newer turns (new dialogue or a later compaction result), it can no longer
 * be actively running: drop duplicates superseded by a later compaction event, and settle any
 * superseded spinner before later dialogue so stale spinners never persist mid-transcript.
 */
private fun settleStaleCompactionEvents(turns: List<ChatTurn>): List<ChatTurn> {
    if (turns.size < 2) return turns
    val out = ArrayList<ChatTurn>(turns.size)
    for (i in turns.indices) {
        val turn = turns[i]
        if (turn is ChatTurn.SystemEvent && turn.kind == "compact_started" && i < turns.lastIndex) {
            val following = turns.subList(i + 1, turns.size)
            val supersededByCompactOutcome = following.any { next ->
                next is ChatTurn.SystemEvent &&
                    (next.kind == "compact_completed" || next.kind == "compact_failed" || next.kind == "compact_started")
            }
            if (supersededByCompactOutcome) {
                continue
            }
            val followedByDialogue = following.any { it is ChatTurn.User || it is ChatTurn.Assistant }
            if (followedByDialogue) {
                out += turn.copy(
                    kind = "compact_completed",
                    title = "上下文已压缩",
                    detail = turn.detail,
                    isError = false,
                )
                continue
            }
        }
        out += turn
    }
    return out
}

private fun stitchToolResultsAcrossTurns(turns: List<ChatTurn>): List<ChatTurn> {
    if (turns.size < 2) return turns

    class Slot(val turnIndex: Int, val activityIndex: Int, val activity: TranslatedToolActivity)

    val owners = HashMap<String, Slot>()
    val questionOwners = HashMap<String, Int>()
    val lateAnswers = HashMap<String, String>()
    val duplicateCallIds = HashSet<String>()
    for ((ti, turn) in turns.withIndex()) {
        if (turn !is ChatTurn.Assistant) continue
        for (q in turn.questions) {
            if (q.callId.isBlank() || q.answered) continue
            val prev = questionOwners.put(q.callId, ti)
            if (prev != null && prev != ti) duplicateCallIds += q.callId
        }
        for ((ai, a) in turn.activities.withIndex()) {
            if (a.callId.isBlank() || a.orphanResult) continue
            if (owners.containsKey(a.callId)) {
                // Two live calls share an id. Attaching a late result to "the first owner" pins it
                // to the wrong call and the work log shows one tool finishing inside another's
                // card. Leave both cards alone instead.
                duplicateCallIds += a.callId
                continue
            }
            owners[a.callId] = Slot(ti, ai, a)
        }
    }
    if (duplicateCallIds.isNotEmpty()) {
        ChatTrace.w("turn.stitch", "duplicate callIds across turns: $duplicateCallIds — skipping stitch for them")
        duplicateCallIds.forEach { owners.remove(it) }
    }
    duplicateCallIds.forEach { questionOwners.remove(it) }
    if (owners.isEmpty() && questionOwners.isEmpty()) return turns

    val replaced = IdentityHashMap<TranslatedToolActivity, TranslatedToolActivity>()
    val dropped: MutableSet<TranslatedToolActivity> =
        Collections.newSetFromMap(IdentityHashMap<TranslatedToolActivity, Boolean>())

    for ((ti, turn) in turns.withIndex()) {
        if (turn !is ChatTurn.Assistant) continue
        for (a in turn.activities) {
            if (!a.orphanResult || a.callId.isBlank() || a in dropped) continue
            val questionTurn = questionOwners[a.callId]
            if (questionTurn != null && questionTurn < ti && a.callId !in owners) {
                lateAnswers[a.callId] = a.detailOutput
                dropped += a
                continue
            }
            val owner = owners[a.callId] ?: continue
            if (owner.turnIndex >= ti || owner.activity in replaced) continue
            dropped += a
            replaced[owner.activity] = owner.activity.copy(
                statusLabel = a.statusLabel,
                isRunning = false,
                isError = owner.activity.isError || a.isError,
                detailOutput = a.detailOutput,
                endedMs = if (a.endedMs > 0) a.endedMs else owner.activity.endedMs,
            )
        }
    }
    if (replaced.isEmpty() && lateAnswers.isEmpty()) return turns

    fun patch(a: TranslatedToolActivity): TranslatedToolActivity = replaced[a] ?: a

    fun answer(q: ChatQuestionPrompt) = lateAnswers[q.callId]?.takeUnless { q.answered }?.let { q.withResult(it) } ?: q
    return turns.mapNotNull { turn ->
        if (turn !is ChatTurn.Assistant) return@mapNotNull turn
        val patched = turn.copy(
            questions = turn.questions.map(::answer),
            activities = turn.activities.filterNot { it in dropped }.map(::patch),
            timeline = turn.timeline
                .filterNot { it is TurnWorkStep.Activity && it.activity in dropped }
                .map { step ->
                    when (step) {
                        is TurnWorkStep.Activity -> TurnWorkStep.Activity(patch(step.activity))
                        is TurnWorkStep.Question -> TurnWorkStep.Question(answer(step.prompt))
                        else -> step
                    }
                },
        )
        // A turn that existed only to carry the detached result is empty now; dropping it keeps the
        // transcript from showing a blank assistant bubble between the prompt and the real answer.
        val isEmpty = patched.activities.isEmpty() &&
            patched.timeline.isEmpty() &&
            patched.textBlocks.isEmpty() &&
            patched.thinkingBlocks.isEmpty() &&
            patched.mediaParts.isEmpty() &&
            patched.questions.isEmpty()
        if (isEmpty) null else patched
    }
}

private val WHITESPACE_COLLAPSE_REGEX = Regex("\\s+")

private fun attachmentExcerpt(raw: String, maxChars: Int = 48): String {
    val compact = raw.replace(WHITESPACE_COLLAPSE_REGEX, " ").trim()
    if (compact.length <= maxChars) return compact
    return compact.take(maxChars - 1).trimEnd() + "…"
}

fun collectSessionAttachments(
    turns: List<ChatTurn>,
    fallbackAssistantLabel: String = "Agent",
): List<SessionAttachmentEntry> {
    val out = mutableListOf<SessionAttachmentEntry>()
    turns.forEachIndexed { turnIndex, turn ->
        when (turn) {
            is ChatTurn.User -> {
                if (turn.mediaParts.isEmpty()) return@forEachIndexed
                val excerpt = attachmentExcerpt(turn.textParts.firstOrNull { it.text.isNotBlank() }?.text.orEmpty())
                turn.mediaParts.forEach { media ->
                    out += SessionAttachmentEntry(
                        turnIndex = turnIndex,
                        turnKey = turn.key,
                        senderLabel = "我",
                        isUser = true,
                        media = media,
                        contextExcerpt = excerpt,
                    )
                }
            }
            is ChatTurn.Assistant -> {
                val timelineMedia = turn.timeline.mapNotNull { (it as? TurnWorkStep.Media)?.media }
                val rawMedia = if (timelineMedia.isNotEmpty()) timelineMedia else turn.mediaParts
                if (rawMedia.isEmpty()) return@forEachIndexed
                val sender = turn.model?.takeIf { it.isNotBlank() } ?: fallbackAssistantLabel
                val excerpt = attachmentExcerpt(turn.textBlocks.firstOrNull { it.isNotBlank() }.orEmpty())
                val seenIds = HashSet<String>()
                rawMedia.forEach { media ->
                    val dedupKey = media.mediaId.ifBlank { "${media.name}:${media.sizeBytes}" }
                    if (seenIds.add(dedupKey)) {
                        out += SessionAttachmentEntry(
                            turnIndex = turnIndex,
                            turnKey = turn.key,
                            senderLabel = sender,
                            isUser = false,
                            media = media,
                            contextExcerpt = excerpt,
                        )
                    }
                }
            }
            is ChatTurn.SystemEvent -> Unit
        }
    }
    return out
}

/**
 * Short "what is happening right now" label for the collapsed work-log summary,
 * e.g. "运行 ./gradlew test". Returns null when nothing is actively running, so
 * callers can fall back to the backwards-looking counting summary.
 */
fun currentActionLabel(activities: List<TranslatedToolActivity>): String? {
    val running = activities.lastOrNull { it.isRunning } ?: return null
    val conciseVerb = when (running.kind) {
        ToolActivityKind.COMMAND -> "运行"
        ToolActivityKind.READ -> "读取"
        ToolActivityKind.EDIT -> if (running.verb.contains("写入")) "写入" else "修改"
        ToolActivityKind.SEARCH -> if (running.verb.contains("目录")) "查看" else "搜索"
        ToolActivityKind.WEB -> "检索"
        ToolActivityKind.AGENT -> "委派"
        ToolActivityKind.OTHER -> running.verb
    }
    return if (running.target.isNotBlank()) "$conciseVerb ${running.target}" else conciseVerb
}

fun summarizeTurnWorkLog(thinkingCount: Int, activities: List<TranslatedToolActivity>): String {
    val parts = mutableListOf<String>()
    val reads = activities.count { it.kind == ToolActivityKind.READ }
    val edits = activities.count { it.kind == ToolActivityKind.EDIT }
    val cmds = activities.count { it.kind == ToolActivityKind.COMMAND }
    val searches = activities.count { it.kind == ToolActivityKind.SEARCH }
    val webs = activities.count { it.kind == ToolActivityKind.WEB }
    val agents = activities.count { it.kind == ToolActivityKind.AGENT }
    val others = activities.count { it.kind == ToolActivityKind.OTHER }

    if (reads > 0) parts += "读取 $reads 个文件"
    if (edits > 0) parts += "修改 $edits 个文件"
    if (cmds > 0) parts += "运行 $cmds 条命令"
    if (searches > 0) parts += "搜索 $searches 次"
    if (webs > 0) parts += "检索网页 $webs 次"
    if (agents > 0) parts += "委派 $agents 个子任务"
    if (others > 0) parts += "$others 项工具操作"

    return when {
        activities.isNotEmpty() && parts.isNotEmpty() -> {
            val prefix = if (activities.any { it.isRunning }) "正在执行" else "已执行 ${activities.size} 步"
            "$prefix · ${parts.take(3).joinToString("、")}"
        }
        thinkingCount > 0 -> "已思考（点击展开摘要）"
        else -> "执行过程"
    }
}

private fun translateToolActivity(
    call: UiPart.ToolCall,
    result: UiPart.ToolResult?,
    superseded: Boolean = false,
    startedMs: Long = 0,
    endedMs: Long = 0,
): TranslatedToolActivity {
    val obj = parseJsonObject(call.inputJson)
    val normName = toolActionName(call.name, obj)
    val statusRaw = call.status.uppercase()
    val isRunning = !superseded && (statusRaw.contains("RUNNING") || statusRaw.contains("PENDING"))
    val isError = (!isRunning && result?.isError == true) || statusRaw.contains("ERROR") || statusRaw.contains("FAILED")
    val statusLabel = when {
        isError -> "失败"
        isRunning -> "执行中"
        else -> "完成"
    }

    val kind = classifyToolKind(normName)
    val verb = when {
        normName == "update_steps" -> "推进步骤"
        normName == "exit_plan_mode" -> "提交计划"
        normName == "enter_plan_mode" -> "进入规划"
        normName == "manage_task" -> "后台任务"
        else -> when (kind) {
            ToolActivityKind.COMMAND -> "运行命令"
            ToolActivityKind.READ -> "读取文件"
            ToolActivityKind.EDIT -> if (normName.contains("write") || normName.contains("create")) "写入文件" else "修改文件"
            ToolActivityKind.SEARCH -> if (normName.contains("list") || normName.contains("dir")) "查看目录" else "搜索代码"
            ToolActivityKind.WEB -> "检索网页"
            ToolActivityKind.AGENT -> "委派子任务"
            ToolActivityKind.OTHER -> normName.ifBlank { "工具调用" }
        }
    }

    val target = extractToolTarget(kind, normName, obj, call.inputJson)
    val (diffText, added, removed) = if (kind == ToolActivityKind.EDIT) {
        extractDiffInfo(obj, call.inputJson)
    } else {
        Triple("", 0, 0)
    }

    val detailInput = when (kind) {
        ToolActivityKind.COMMAND -> extractStringArg(obj, "command", "cmd", "CommandLine", "script") ?: call.inputJson
        ToolActivityKind.EDIT -> if (diffText.isNotEmpty()) "" else call.inputJson
        else -> call.inputJson
    }.trim()

    return TranslatedToolActivity(
        callId = call.callId,
        kind = kind,
        verb = verb,
        target = target,
        statusLabel = statusLabel,
        isRunning = isRunning,
        isError = isError,
        addedLines = added,
        removedLines = removed,
        detailInput = detailInput,
        detailDiff = diffText,
        detailOutput = result?.output?.trim().orEmpty(),
        rawToolName = call.name,
        startedMs = startedMs,
        endedMs = endedMs,
    )
}

/** Compact duration formatting for the execution pulse: "45s", "2m05s", "1h03m". */
fun formatPulseDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000).coerceAtLeast(0)
    return when {
        totalSec < 60 -> "${totalSec}s"
        totalSec < 3600 -> "${totalSec / 60}m%02ds".format(totalSec % 60)
        else -> "${totalSec / 3600}h%02dm".format((totalSec % 3600) / 60)
    }
}

private fun translateOrphanToolResult(res: UiPart.ToolResult): TranslatedToolActivity {
    val firstLine = res.output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    return TranslatedToolActivity(
        callId = res.callId,
        kind = ToolActivityKind.OTHER,
        orphanResult = true,
        verb = if (res.isError) "执行出错" else "工具输出",
        target = firstLine.take(64),
        statusLabel = if (res.isError) "失败" else "完成",
        isRunning = false,
        isError = res.isError,
        detailOutput = res.output.trim(),
    )
}

// Older OpenCode bridges sometimes stored the target filename as the tool title.
private fun toolActionName(raw: String, obj: JsonObject?): String {
    val path = (obj?.get("filePath") as? JsonPrimitive)?.contentOrNull
    if (path != null && (raw == path || raw == path.substringAfterLast('/'))) {
        return when {
            "oldString" in obj || "newString" in obj -> "edit"
            "content" in obj -> "write"
            else -> "read"
        }
    }
    return normalizeToolName(raw)
}

private fun normalizeToolName(raw: String): String {
    var name = raw.trim().lowercase()
    if (name.startsWith("mcp_")) {
        name = name.substringAfterLast("__").substringAfterLast("_fast_")
    }
    return name.substringAfterLast('.')
}

private fun classifyToolKind(normName: String): ToolActivityKind = when {
    normName in setOf("bash", "sh", "shell", "exec", "exec_command", "run_command", "run_checks", "terminal") ||
        normName.contains("command") || normName.contains("shell") || normName.contains("bash") -> ToolActivityKind.COMMAND

    normName in setOf("read", "read_file", "view_file", "view_file_outline", "read_slices", "quick_outline", "cat") ||
        normName.startsWith("read_") || normName.startsWith("view_") -> ToolActivityKind.READ

    normName in setOf("edit", "edit_file", "write", "write_file", "apply_patch", "apply_edits", "replace_file_content", "multi_replace_file_content", "patch") ||
        normName.contains("edit") || normName.contains("write") || normName.contains("patch") || normName.contains("replace") -> ToolActivityKind.EDIT

    normName in setOf("grep", "rg", "glob", "find", "search", "grep_search", "find_by_name", "list_dir", "batch_search", "ls") ||
        normName.contains("search") || normName.contains("grep") || normName.contains("glob") || normName.contains("find") || normName.contains("list_") -> ToolActivityKind.SEARCH

    normName.contains("web") || normName.contains("fetch") || normName.contains("browser") || normName.contains("url") -> ToolActivityKind.WEB

    normName.contains("subagent") || normName == "task" || normName == "agent" -> ToolActivityKind.AGENT

    else -> ToolActivityKind.OTHER
}

private fun parseJsonObject(raw: String): JsonObject? {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("{")) return null
    return runCatching { lenientJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
}

private fun extractStringArg(obj: JsonObject?, vararg keys: String): String? {
    if (obj == null) return null
    for (k in keys) {
        val v = obj[k] ?: obj.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value
        val s = (v as? JsonPrimitive)?.contentOrNull?.trim()
        if (!s.isNullOrEmpty()) return s
    }
    return null
}

private fun extractIntArg(obj: JsonObject?, vararg keys: String): Int? {
    if (obj == null) return null
    for (k in keys) {
        val v = obj[k] ?: obj.entries.firstOrNull { it.key.equals(k, ignoreCase = true) }?.value
        val n = (v as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        if (n != null) return n
    }
    return null
}

internal fun extractToolTargetSummary(toolName: String, inputJson: String): String {
    val obj = parseJsonObject(inputJson)
    val normName = toolActionName(toolName, obj)
    val kind = classifyToolKind(normName)
    return extractToolTarget(kind, normName, obj, inputJson)
}

private fun extractToolTarget(kind: ToolActivityKind, normName: String, obj: JsonObject?, rawInput: String): String {
    val candidate = when (kind) {
        ToolActivityKind.COMMAND -> {
            extractStringArg(obj, "toolSummary", "command", "cmd", "CommandLine", "script")
                ?: (obj?.get("commands") as? JsonArray)?.firstOrNull()?.let { el ->
                    extractStringArg(el as? JsonObject, "name", "command")
                }
        }
        ToolActivityKind.READ -> {
            val p = extractStringArg(obj, "path", "Path", "file_path", "filePath", "AbsolutePath", "file")
                ?: (obj?.get("paths") as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }
            val start = extractIntArg(obj, "StartLine", "start_line", "offset")
            val end = extractIntArg(obj, "EndLine", "end_line")
            val base = p?.substringAfterLast('/')
            when {
                base != null && start != null && end != null -> "$base · L$start-$end"
                base != null && start != null -> "$base · L$start"
                base != null -> base
                else -> extractStringArg(obj, "toolSummary")
            }
        }
        ToolActivityKind.EDIT -> {
            val p = extractStringArg(obj, "path", "Path", "file_path", "filePath", "TargetFile", "file")
                ?: (obj?.get("edits") as? JsonArray)?.mapNotNull { el ->
                    extractStringArg(el as? JsonObject, "path")?.substringAfterLast('/')
                }?.distinct()?.take(2)?.joinToString(", ")
                ?: (extractStringArg(obj, "patch", "diff") ?: rawInput)
                    .lineSequence()
                    .map { it.trim() }
                    .firstNotNullOfOrNull { line ->
                        when {
                            line.startsWith("*** Update File:") -> line.removePrefix("*** Update File:").trim()
                            line.startsWith("*** Add File:") -> line.removePrefix("*** Add File:").trim()
                            line.startsWith("*** Delete File:") -> line.removePrefix("*** Delete File:").trim()
                            else -> null
                        }
                    }
            p?.substringAfterLast('/')
        }
        ToolActivityKind.SEARCH -> {
            extractStringArg(obj, "pattern", "query", "Query", "Pattern", "glob", "toolSummary")
                ?: (obj?.get("queries") as? JsonArray)?.firstOrNull()?.let { el ->
                    extractStringArg(el as? JsonObject, "pattern")
                }
                ?: extractStringArg(obj, "path", "SearchPath", "DirectoryPath")?.substringAfterLast('/')
        }
        ToolActivityKind.WEB -> extractStringArg(obj, "query", "url", "Url")
        ToolActivityKind.AGENT -> extractStringArg(obj, "Role", "role", "description", "Prompt")
        ToolActivityKind.OTHER -> when (normName) {
            "update_steps" -> {
                val stepArr = obj?.get("steps") as? JsonArray
                val inProg = stepArr?.firstNotNullOfOrNull { el ->
                    val sObj = el as? JsonObject ?: return@firstNotNullOfOrNull null
                    if (extractStringArg(sObj, "status")?.equals("in_progress", ignoreCase = true) == true) {
                        extractStringArg(sObj, "title")
                    } else {
                        null
                    }
                }
                val lastDone = stepArr?.lastOrNull()?.let { el ->
                    extractStringArg(el as? JsonObject, "title")
                }
                inProg ?: lastDone ?: "更新进度"
            }
            "exit_plan_mode" -> "开始执行"
            "enter_plan_mode" -> "分析与设计"
            "manage_task" -> extractStringArg(obj, "Action", "action") ?: "查看状态"
            else -> extractStringArg(obj, "toolSummary", "path", "query", "command", "name")
        }
    }

    val cleaned = candidate
        ?.lineSequence()
        ?.map { it.trim() }
        ?.firstOrNull { it.isNotEmpty() }
        ?: rawInput.trim().takeIf { it.isNotEmpty() && !it.startsWith("{") }
        ?: normName
    return if (cleaned.length <= 72) cleaned else cleaned.take(71) + "…"
}

private fun extractDiffInfo(obj: JsonObject?, rawInput: String): Triple<String, Int, Int> {
    val patch = extractStringArg(obj, "patch", "diff")
        ?: rawInput.takeIf { it.contains("*** Update File:") || it.contains("@@ ") }
    if (!patch.isNullOrBlank()) {
        var added = 0
        var removed = 0
        patch.lineSequence().forEach { ln ->
            when {
                ln.startsWith("+") && !ln.startsWith("+++") -> added++
                ln.startsWith("-") && !ln.startsWith("---") -> removed++
            }
        }
        return Triple(patch.trim(), added, removed)
    }

    val oldText = extractStringArg(obj, "Target", "old_string", "oldString", "oldText", "TargetContent", "old_str")
    val newText = extractStringArg(obj, "Replacement", "new_string", "newString", "newText", "ReplacementContent", "new_str")
    if (oldText != null || newText != null) {
        val oldLines = oldText?.lines().orEmpty()
        val newLines = newText?.lines().orEmpty()
        val diff = buildString {
            oldLines.take(40).forEach { appendLine("- $it") }
            if (oldLines.size > 40) appendLine("- … (${oldLines.size - 40} more lines)")
            newLines.take(40).forEach { appendLine("+ $it") }
            if (newLines.size > 40) appendLine("+ … (${newLines.size - 40} more lines)")
        }.trim()
        return Triple(diff, newLines.size, oldLines.size)
    }

    val editsArr = obj?.get("edits") as? JsonArray
    if (!editsArr.isNullOrEmpty()) {
        var added = 0
        var removed = 0
        val previewLines = mutableListOf<String>()
        val multipleFiles = editsArr.size > 1
        var truncatedPreview = false
        fun appendPreview(line: String) {
            if (previewLines.size < 40) {
                previewLines += line
            } else {
                truncatedPreview = true
            }
        }
        fun appendDiffPair(oldStr: String, newStr: String) {
            if (oldStr.isNotEmpty()) {
                val lines = oldStr.lines()
                removed += lines.size
                lines.forEach { appendPreview("- $it") }
            }
            if (newStr.isNotEmpty()) {
                val lines = newStr.lines()
                added += lines.size
                lines.forEach { appendPreview("+ $it") }
            }
        }
        for (el in editsArr) {
            val editObj = el as? JsonObject ?: continue
            val fileLabel = extractStringArg(editObj, "path", "Path", "file_path")?.substringAfterLast('/')
            if (multipleFiles && !fileLabel.isNullOrBlank()) {
                appendPreview("// $fileLabel")
            }
            val hunks = editObj["hunks"] as? JsonArray
            if (hunks != null) {
                hunks.forEach { hunkEl ->
                    val hunk = hunkEl as? JsonObject ?: return@forEach
                    appendDiffPair(
                        extractStringArg(hunk, "target", "Target", "old_string", "oldString", "oldText", "old_str").orEmpty(),
                        extractStringArg(hunk, "replacement", "Replacement", "new_string", "newString", "newText", "new_str").orEmpty(),
                    )
                }
            } else {
                appendDiffPair(
                    extractStringArg(editObj, "old_string", "oldString", "oldText", "old_str", "target", "Target").orEmpty(),
                    extractStringArg(editObj, "new_string", "newString", "newText", "new_str", "replacement", "Replacement").orEmpty(),
                )
            }
            val created = extractStringArg(editObj, "create")
            if (!created.isNullOrEmpty()) {
                val lines = created.lines()
                added += lines.size
                lines.forEach { appendPreview("+ $it") }
            }
        }
        if (previewLines.isNotEmpty() || added > 0 || removed > 0) {
            val text = buildString {
                previewLines.forEach { appendLine(it) }
                if (truncatedPreview) appendLine("… (更多变更已折叠)")
            }.trim()
            return Triple(text, added, removed)
        }
    }

    val content = extractStringArg(obj, "Content", "content", "CodeContent")
    if (content != null) {
        val lines = content.lines()
        val preview = lines.take(40).joinToString("\n") { "+ $it" } +
            if (lines.size > 40) "\n+ … (${lines.size - 40} more lines)" else ""
        return Triple(preview, lines.size, 0)
    }
    return Triple("", 0, 0)
}

private fun isInteractiveQuestionTool(normName: String): Boolean =
    normName in setOf("ask_user_question", "askuserquestion", "ask_question", "request_user_input")

private fun ChatQuestionPrompt.withResult(output: String): ChatQuestionPrompt {
    val raw = output.trim()
    val answers = parseJsonObject(raw)?.get("answers") as? JsonObject
    if (answers == null || questionId.isBlank()) {
        return copy(answered = true, answerSummary = raw, cancelled = raw == "已取消")
    }
    val values = (answers[questionId] as? JsonObject)?.get("answers") as? JsonArray
    val labels = values.orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    return copy(
        answered = true,
        selectedAnswers = labels,
        answerSummary = labels.joinToString("、"),
        cancelled = answers.isEmpty(),
    )
}

private fun extractInteractiveQuestions(call: UiPart.ToolCall, result: UiPart.ToolResult?): List<ChatQuestionPrompt> {
    val normName = normalizeToolName(call.name)
    if (!isInteractiveQuestionTool(normName)) return emptyList()
    val obj = parseJsonObject(call.inputJson) ?: return emptyList()
    val arr = obj["questions"] as? JsonArray ?: return emptyList()
    val out = mutableListOf<ChatQuestionPrompt>()
    for (el in arr) {
        val qObj = el as? JsonObject ?: continue
        val qText = extractStringArg(qObj, "question") ?: continue
        val header = extractStringArg(qObj, "header").orEmpty()
        val multi = (qObj["multiSelect"] as? JsonPrimitive)?.contentOrNull?.equals("true", ignoreCase = true) == true ||
            (qObj["is_multi_select"] as? JsonPrimitive)?.contentOrNull?.equals("true", ignoreCase = true) == true
        val opts = (qObj["options"] as? JsonArray)?.mapNotNull { optEl ->
            when (optEl) {
                is JsonPrimitive -> optEl.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { ChatQuestionOption(it) }
                is JsonObject -> {
                    val label = extractStringArg(optEl, "label", "title", "text") ?: return@mapNotNull null
                    val desc = extractStringArg(optEl, "description", "detail").orEmpty()
                    ChatQuestionOption(label = label, description = desc)
                }
                else -> null
            }
        }.orEmpty()
        out += ChatQuestionPrompt(
            callId = call.callId,
            header = header,
            question = qText,
            options = opts,
            multiSelect = multi,
            questionId = extractStringArg(qObj, "id").orEmpty(),
        ).let { prompt -> if (result != null) prompt.withResult(result.output) else prompt }
    }
    return out
}

private val borderDecorChars = " \t─━═-_~·•●◦○◌◆▸⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏✶✽✻✢✳◐◓◑◒╭╮╰╯┌┐└┘│├┤┬┴┼*=".toSet()
private val statusKeywords = listOf(
    "working",
    "thinking",
    "generating",
    "pondering",
    "brewing",
    "reasoning",
    "compacting",
    "auto-compacting",
    "retrying",
    "summarizing",
    "loading",
)

/**
 * Defensive client-side sanitizer for live StreamingDraft text: strips residual
 * terminal spinner borders (e.g. `----working-----`, `── ⠋ Working... ───`)
 * and pure horizontal box rules before rendering in Chat.
 */
fun sanitizeStreamingDraftText(raw: String): String {
    if (raw.isBlank()) return ""
    val kept = mutableListOf<String>()
    for (line in raw.lines()) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            if (kept.isNotEmpty() && kept.last().isNotEmpty()) kept += ""
            continue
        }
        val stripped = trimmed.trim { it in borderDecorChars }
        if (stripped.isEmpty()) continue
        val low = stripped.lowercase()
        val hasRuleEdge = trimmed.startsWith("--") || trimmed.startsWith("──") ||
            trimmed.startsWith("━━") || trimmed.endsWith("--") || trimmed.endsWith("──")
        val isSpinnerLead = trimmed.first() in "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏✶✽✻✢✳◦◌◐◓◑◒"
        val isStatusText = statusKeywords.any { low.startsWith(it) } ||
            low.contains("esc to interrupt") || low.contains("esc to cancel") || low.contains("ctrl+c to")
        if (isStatusText && (hasRuleEdge || isSpinnerLead || stripped.length <= 48)) {
            continue
        }
        kept += line.trimEnd()
    }
    while (kept.isNotEmpty() && kept.last().isBlank()) {
        kept.removeAt(kept.lastIndex)
    }
    return kept.joinToString("\n").trim()
}

private val optionMarker = Regex("""^(?:[-*•+]|[0-9]+[.)、])\s+""")

/** Only remove a complete adjacent question and ordered list duplicated by a card. */
internal fun stripQuestionEcho(text: String, prompts: List<ChatQuestionPrompt>): String {
    fun plain(line: String) = line.trim().removeSurrounding("**").removeSurrounding("`").trim()
    val lines = text.lines().toMutableList()
    for (prompt in prompts.asReversed()) {
        if (prompt.options.isEmpty()) continue
        var index = lines.indexOfLast { it.isNotBlank() }
        fun previous() {
            do { index-- } while (index >= 0 && lines[index].isBlank())
        }
        val matches = prompt.options.asReversed().all { option ->
            val line = lines.getOrNull(index)?.trim() ?: return@all false
            if (!optionMarker.containsMatchIn(line) || plain(line.replaceFirst(optionMarker, "")) != plain(option.label)) {
                return@all false
            }
            previous()
            true
        }
        if (matches && index >= 0 && plain(lines[index]) == plain(prompt.question)) {
            lines.subList(index, lines.size).clear()
        }
    }
    return lines.joinToString("\n").trim()
}
