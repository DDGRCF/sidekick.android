package dev.ddgrcf.sidekick.core.llm

import kotlin.math.max
import java.security.MessageDigest

data class CompactMessage(
    val seq: Long,
    val role: String,
    val textParts: List<String> = emptyList(),
    val toolCalls: List<Pair<String, String>> = emptyList(),
    val toolErrors: List<String> = emptyList(),
    val mediaNames: List<String> = emptyList(),
    val isAssistant: Boolean = role.contains("ASSISTANT", ignoreCase = true),
    val isUser: Boolean = role.contains("USER", ignoreCase = true),
)

data class CompactedSummaryInput(
    val systemPrompt: String,
    val userPrompt: String,
    val isIncremental: Boolean,
    val coveredToSeq: Long,
    val touchedFiles: List<String>,
)

data class FollowUpPromptInput(
    val userPrompt: String,
    val droppedTurns: Int,
    val truncatedQuestion: Boolean,
)

data class BriefingSessionDigest(
    val bridgeId: String,
    val sid: String,
    val tool: String,
    val title: String,
    val stateLabel: String,
    val cwd: String,
    val digest: String,
    val sinceLabel: String = "",
)

/**
 * Deterministic 3-layer context compactor (L0 rule cleaning -> L1 task-budget slicing ->
 * L2 incremental rolling summary) designed to keep 1.7B~2B on-device LLM prompts fast and focused.
 */
object TranscriptCompactor {
    private val systemBlockRe = Regex(
        "<(?:CONTEXT_SUMMARY|SYSTEM_MESSAGE|CRITICAL_CONSTRAINT|TASK_CONTRACT|instructions)[^>]*>[\\s\\S]*?</(?:CONTEXT_SUMMARY|SYSTEM_MESSAGE|CRITICAL_CONSTRAINT|TASK_CONTRACT|instructions)>",
        RegexOption.IGNORE_CASE,
    )
    private val xmlTagRe = Regex("</?(?:USER_REQUEST|ADDITIONAL_METADATA|metadata|system)[^>]*>")
    private val fencedCodeRe = Regex("```[\\w+-]*\\n([\\s\\S]*?)```")
    private val multiBlankRe = Regex("\\n{3,}")
    private val fileTokenRe = Regex("(?:[\\w.-]+/)*[\\w.-]+\\.(?:kt|kts|go|lua|proto|py|ts|tsx|js|json|toml|yaml|yml|md|sh|xml|sql)")
    private val thinkBlockRe = Regex("<think>[\\s\\S]*?</think>", RegexOption.IGNORE_CASE)
    private val listPrefixRe = Regex("^(?:\\d+\\.|[-*•])\\s*")
    private val stackLineRe = Regex("(?:^|\\s)at\\s+[\\w.$]+\\(|Caused by:|\\.{3}\\s+\\d+\\s+more")
    private val logLineRe = Regex("^\\[(?:\\d{1,2}:\\d{2}(?::\\d{2})?|[A-Z]{3,6}|\\d{4}-\\d{2}-\\d{2})[^\\]]*]\\s|\\b\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}")
    private val pathOnlyRe = Regex("^[\\w./\\\\:@%+=~,#-]+$")
    private val codeMarkerRe = Regex("\\[代码[^\\]]*]")
    private val CJK_RANGE = 0x4E00..0x9FFF

    /** Sentence openers a small model adds when it answers with prose instead of a title. */
    private val TITLE_LEAD_INS = listOf(
        "用户正在", "用户想要", "用户希望", "用户请求", "用户需要", "用户想", "用户在", "用户要",
        "助手正在", "助手在", "本次会话", "这个会话", "会话内容", "关于", "讨论", "总结", "概要", "主题",
    )
    private val TITLE_PUNCT = charArrayOf('。', '，', '、', '；', '：', '！', '？', ',', ';', ':', '!', '?')
    private val TITLE_BREAK = charArrayOf('的', '与', '和', '及', '并')

    fun cleanTextL0(raw: String, maxCodePreviewChars: Int = 180): String {
        if (raw.isBlank()) return ""
        var s = systemBlockRe.replace(raw, " ")
        s = xmlTagRe.replace(s, "\n")
        s = fencedCodeRe.replace(s) { m ->
            val body = m.groupValues[1].trim()
            val lines = body.lines().size
            val preview = body.replace(Regex("\\s+"), " ").take(maxCodePreviewChars)
            if (lines <= 3 && body.length <= maxCodePreviewChars) {
                "[代码: $preview]"
            } else {
                "[代码片段 ${lines}行: $preview…]"
            }
        }
        s = multiBlankRe.replace(s, "\n\n").trim()
        return s
    }

    fun compactMessageLine(msg: CompactMessage, maxTextChars: Int): String {
        val parts = ArrayList<String>()
        val rolePrefix = when {
            msg.isUser -> "用户"
            msg.isAssistant -> "助手"
            else -> "工具"
        }
        val cleanedText = msg.textParts
            .map { cleanTextL0(it) }
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .trim()
        if (cleanedText.isNotEmpty()) {
            parts += if (cleanedText.length > maxTextChars) {
                val headLen = (maxTextChars * 0.65).toInt()
                val tailLen = (maxTextChars - headLen - 6).coerceAtLeast(40)
                cleanedText.take(headLen) + " … " + cleanedText.takeLast(tailLen)
            } else {
                cleanedText
            }
        }
        if (msg.toolCalls.isNotEmpty()) {
            val actions = msg.toolCalls.take(4).joinToString("；") { (name, target) ->
                if (target.isBlank()) name else "$name($target)"
            }
            val extra = if (msg.toolCalls.size > 4) " 等${msg.toolCalls.size}步" else ""
            parts += "[操作: $actions$extra]"
        }
        if (msg.toolErrors.isNotEmpty()) {
            val err = msg.toolErrors.first().replace(Regex("\\s+"), " ").trim()
            val errClip = if (err.length > 180) err.take(90) + " … " + err.takeLast(80) else err
            parts += "[报错: $errClip]"
        }
        if (msg.mediaNames.isNotEmpty()) {
            parts += "[附件: ${msg.mediaNames.joinToString(", ")}]"
        }
        if (parts.isEmpty()) return ""
        return "$rolePrefix: ${parts.joinToString(" | ")}"
    }

    fun extractTouchedFiles(messages: List<CompactMessage>, limit: Int = 10): List<String> {
        val seen = LinkedHashSet<String>()
        for (m in messages) {
            for ((_, target) in m.toolCalls) {
                val clean = target.trim()
                if (clean.contains('.') || clean.contains('/')) {
                    seen += clean.substringAfterLast('/')
                }
            }
            for (t in m.textParts) {
                fileTokenRe.findAll(t).forEach { match ->
                    seen += match.value.substringAfterLast('/')
                }
            }
        }
        return seen.take(limit)
    }

    /**
     * Keeps the natural-language part of a user turn for title prompting: stack traces, timestamped
     * log lines, bare paths and code-block placeholders are dropped, because a 1.7B~2B model copies
     * the identifiers it is shown straight into the title.
     */
    fun extractUserIntent(raw: String, limit: Int): String {
        val cleaned = cleanTextL0(raw).replace(codeMarkerRe, " ")
        if (cleaned.isBlank()) return ""
        val lines = cleaned.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ""
        val readable = lines.filterNot { line ->
            stackLineRe.containsMatchIn(line) || logLineRe.containsMatchIn(line) || pathOnlyRe.matches(line)
        }.ifEmpty { lines }
        // Prefer lines that carry prose; a turn written without CJK falls back to the readable set.
        val prose = readable.filter { line -> line.count { it.code in CJK_RANGE } >= 3 }
        return (prose.ifEmpty { readable }).joinToString(" ").take(limit)
    }

    /**
     * L1 budget for fast semantic titles (~600 tokens max).
     *
     * A title names the *topic* of the work in progress, so this deliberately drops the tool-call /
     * error / attachment markers that [compactMessageLine] adds: fed an action log, a 1.7B~2B model
     * answers with an action ("修改 proc.go") instead of a subject. User turns go through
     * [extractUserIntent] so pasted logs and stack traces cannot become the subject either, and only
     * the [TITLE_RECENT_USER_TURNS] most recent user turns survive — pinned to the opening turn, the
     * model kept titling long sessions after their first topic ("初始化项目") instead of current work.
     */
    fun compactForTitle(messages: List<CompactMessage>, maxChars: Int = 900): String {
        fun assistantLine(msg: CompactMessage, limit: Int): String =
            msg.textParts
                .map { cleanTextL0(it) }
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(limit)

        val userLines = messages.filter { it.isUser }
            .mapNotNull { extractUserIntent(it.textParts.joinToString("\n"), 200).takeIf(String::isNotBlank) }
        val picked = LinkedHashSet<String>()
        userLines.takeLast(TITLE_RECENT_USER_TURNS).forEach { picked += "用户: $it" }
        messages.lastOrNull { it.isAssistant }
            ?.let { assistantLine(it, 160) }
            ?.takeIf { it.isNotBlank() }
            ?.let { picked += "助手: $it" }

        val sb = StringBuilder()
        for (line in picked) {
            if (sb.length + line.length + 1 > maxChars && sb.isNotEmpty()) break
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line)
        }
        return sb.toString()
    }

    /**
     * L1+L2 budget for full conversation summary:
     * uses incremental merge when [existingSummary] and [coveredSeq] exist, otherwise Head+Mid+Tail.
     */
    fun compactForSummary(
        messages: List<CompactMessage>,
        existingSummary: String = "",
        coveredSeq: Long = 0L,
        maxChars: Int = 2800,
    ): CompactedSummaryInput {
        val files = extractTouchedFiles(messages)
        val latestSeq = messages.maxOfOrNull { it.seq } ?: 0L
        val delta = if (coveredSeq > 0L && existingSummary.isNotBlank()) {
            messages.filter { it.seq > coveredSeq }
        } else {
            emptyList()
        }

        if (delta.isNotEmpty() && coveredSeq > 0L && existingSummary.isNotBlank()) {
            val incBudget = minOf(maxChars, 2200)
            val sb = StringBuilder()
            sb.append("## 已有历史概要（截至 #").append(coveredSeq).append("）\n")
            sb.append(existingSummary.take(900)).append("\n\n## 新增对话进展\n")
            val deltaLines = delta.mapNotNull { m ->
                compactMessageLine(m, maxTextChars = 320).takeIf { it.isNotBlank() }
            }
            for (line in deltaLines.takeLast(10)) {
                if (sb.length + line.length + 2 > incBudget) break
                sb.append(line).append('\n')
            }
            if (files.isNotEmpty()) {
                sb.append("\n涉及文件: ").append(files.joinToString(", "))
            }
            return CompactedSummaryInput(
                systemPrompt = SUMMARY_SYSTEM_PROMPT,
                userPrompt = "请结合已有概要与新增进展，合并输出更新后的简洁中文总结（严格按四段结构）：\n\n$sb",
                isIncremental = true,
                coveredToSeq = latestSeq,
                touchedFiles = files,
            )
        }

        // Head (first 2 turns) + Mid milestone index (user prompts & errors) + Tail (recent 6 turns)
        val lines = messages.mapNotNull { m ->
            compactMessageLine(m, maxTextChars = 420).takeIf { it.isNotBlank() }?.let { Triple(m, it, m.seq) }
        }
        val sb = StringBuilder()
        if (lines.isNotEmpty()) {
            val headCount = minOf(2, lines.size)
            val tailCount = minOf(6, max(0, lines.size - headCount))
            val headEnd = headCount
            val tailStart = (lines.size - tailCount).coerceAtLeast(headEnd)

            val headBudget = (maxChars * 0.22).toInt()
            val midBudget = (maxChars * 0.23).toInt()

            sb.append("## 初始需求与起点\n")
            var used = sb.length
            for (i in 0 until headEnd) {
                val l = lines[i].second
                if (used + l.length + 1 > headBudget && i > 0) break
                sb.append(l).append('\n')
                used = sb.length
            }

            if (tailStart > headEnd) {
                val midSection = StringBuilder("\n## 中间关键指令与异常\n")
                for (i in headEnd until tailStart) {
                    val (msg, l, _) = lines[i]
                    if (msg.isUser || msg.toolErrors.isNotEmpty()) {
                        val clipped = l.take(180)
                        if (midSection.length + clipped.length + 1 > midBudget) break
                        midSection.append(clipped).append('\n')
                    }
                }
                if (midSection.length > "\n## 中间关键指令与异常\n".length + 4) {
                    sb.append(midSection)
                }
            }

            sb.append("\n## 近期对话与当前进度\n")
            val tailBuf = ArrayList<String>()
            var remaining = (maxChars - sb.length - 160).coerceAtLeast(600)
            for (i in lines.lastIndex downTo tailStart) {
                val l = lines[i].second
                if (l.length + 1 > remaining && tailBuf.isNotEmpty()) break
                tailBuf += l
                remaining -= (l.length + 1)
            }
            for (l in tailBuf.asReversed()) {
                sb.append(l).append('\n')
            }
        }
        if (files.isNotEmpty()) {
            sb.append("\n涉及文件: ").append(files.joinToString(", "))
        }
        return CompactedSummaryInput(
            systemPrompt = SUMMARY_SYSTEM_PROMPT,
            userPrompt = "请根据以下对话轨迹提炼简洁中文概要（严格按四段结构输出）：\n\n$sb",
            isIncremental = false,
            coveredToSeq = latestSeq,
            touchedFiles = files,
        )
    }

    /**
     * Progress line for a session digest: the assistant's own prose, without the `[操作: …]` /
     * `[报错: …]` markers a 1.7B~2B model reads as "the progress" and copies into the briefing.
     */
    fun extractProgressLine(msg: CompactMessage, limit: Int = 180): String {
        val prose = extractUserIntent(msg.textParts.joinToString("\n"), limit)
        if (prose.isNotBlank()) return prose
        return compactMessageLine(msg, limit)
    }

    /** Relative age shown next to a session state, so "近期已完成" can be told apart from last week. */
    fun formatAgeLabel(nowMs: Long, lastActivityMs: Long): String {
        if (lastActivityMs <= 0L) return ""
        val deltaMin = (nowMs - lastActivityMs).coerceAtLeast(0L) / 60_000L
        return when {
            deltaMin < 1 -> "刚刚"
            deltaMin < 60 -> "$deltaMin 分钟前"
            deltaMin < 24 * 60 -> "${deltaMin / 60} 小时前"
            else -> "${deltaMin / (24 * 60)} 天前"
        }
    }

    /** Per-session fingerprint used to tell which briefing rows actually changed. */
    fun briefingEntryFingerprint(e: BriefingSessionDigest): String {
        val raw = "${e.sid}|${e.stateLabel}|${e.title}|${e.digest.take(120)}"
        val bytes = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }

    fun encodeBriefingFingerprints(map: Map<String, String>): String =
        map.entries.joinToString(",") { "${it.key}:${it.value}" }

    fun decodeBriefingFingerprints(raw: String): Map<String, String> =
        raw.split(',')
            .mapNotNull { part ->
                val sep = part.lastIndexOf(':')
                if (sep <= 0) null else part.substring(0, sep) to part.substring(sep + 1)
            }
            .toMap()

    private fun renderBriefingLines(
        indexed: List<Pair<Int, BriefingSessionDigest>>,
        maxChars: Int,
        withDigest: Boolean,
    ): String {
        if (indexed.isEmpty()) return ""
        val sb = StringBuilder()
        val perItemBudget = ((maxChars - 160) / indexed.size.coerceAtLeast(1)).coerceIn(140, 360)
        for ((number, e) in indexed) {
            val repo = e.cwd.trimEnd('/', '\\').substringAfterLast('/').ifBlank { e.cwd }
            val line = buildString {
                // The model cites a session by its title in brackets: a sid is long, unreadable,
                // and it used to end up copied into the briefing instead of the title.
                append("- [").append(e.title.ifBlank { "未命名会话 $number" }.take(40)).append("] ").append(e.tool)
                append(" 状态=").append(e.stateLabel)
                if (e.sinceLabel.isNotBlank()) append(" (").append(e.sinceLabel).append(")")
                if (repo.isNotBlank()) append(" 目录=").append(repo)
                if (withDigest && e.digest.isNotBlank()) {
                    append("\n  摘要: ").append(e.digest.replace(Regex("\\s+"), " ").take((perItemBudget - 70).coerceAtLeast(48)))
                }
            }
            if (sb.length + line.length + 1 > maxChars && sb.isNotEmpty()) break
            sb.append(line).append('\n')
        }
        return sb.toString().trim()
    }

    fun compactForWorkstationBriefing(entries: List<BriefingSessionDigest>, maxChars: Int = 2400): String =
        renderBriefingLines(entries.mapIndexed { i, e -> (i + 1) to e }, maxChars, withDigest = true)

    /**
     * Incremental briefing input. When [previousFingerprints] is available only the sessions that
     * actually changed carry a digest, unchanged sessions are listed as "keep the previous wording"
     * and ended sessions are listed for removal — a 1.7B~2B model no longer has to re-merge every
     * row of a 1000-char briefing from scratch.
     */
    fun compactForWorkstationBriefingIncremental(
        existingBriefing: String,
        entries: List<BriefingSessionDigest>,
        previousFingerprints: Map<String, String> = emptyMap(),
        maxChars: Int = 2200,
    ): String {
        val indexed = entries.mapIndexed { i, e -> (i + 1) to e }
        val existingBlock = existingBriefing.trim().take(1000)
        if (previousFingerprints.isEmpty()) {
            val snapshotBudget = (maxChars - 1050).coerceAtLeast(800)
            return buildString {
                append("## 上次工作站简报\n")
                append(existingBlock)
                append("\n\n## 当前最新会话快照\n")
                append(renderBriefingLines(indexed, snapshotBudget, withDigest = true))
            }.take(maxChars).trim()
        }

        val changed = indexed.filter { (_, e) -> previousFingerprints[e.sid] != briefingEntryFingerprint(e) }
        val unchanged = indexed.filter { (_, e) -> previousFingerprints[e.sid] == briefingEntryFingerprint(e) }
        val ended = previousFingerprints.keys.filter { sid -> entries.none { it.sid == sid } }.sorted()
        val changedBudget = (maxChars - existingBlock.length - 420).coerceAtLeast(600)

        return buildString {
            append("## 上次工作站简报\n")
            append(existingBlock)
            if (unchanged.isNotEmpty()) {
                append("\n\n## 未变化的会话（沿用上次描述，不要重写）\n")
                append(renderBriefingLines(unchanged, 400, withDigest = false))
            }
            append("\n\n## 变化或新增的会话（只更新这些）\n")
            append(renderBriefingLines(changed, changedBudget, withDigest = true).ifBlank { "（无）" })
            if (ended.isNotEmpty()) {
                append("\n\n## 已结束的会话（从简报中移除）\n")
                ended.forEach { append("- sid=").append(it).append('\n') }
            }
        }.take(maxChars).trim()
    }

    fun sanitizeFollowUpQuestion(raw: String, maxChars: Int = FOLLOW_UP_QUESTION_MAX_CHARS): String {
        val cleaned = raw.replace(multiBlankRe, "\n\n").trim()
        if (cleaned.length <= maxChars) return cleaned
        return cleaned.take(maxChars).trimEnd() + "…"
    }

    /**
     * Follow-up answers are stateless: one prompt per question, no conversation reuse. The old
     * prompt hardcoded `take(1800)` briefing + `takeLast(2)` turns + an unbounded question, which
     * truncated useful turns on short questions and let one pasted long question overflow the
     * 4096-token window with no guard at all.
     *
     * The budget is now explicit: the question is capped, the briefing shrinks to leave room for
     * at least one previous turn, and the leftover space is packed newest-first.
     */
    fun buildFollowUpPrompt(
        briefingMarkdown: String,
        priorTurns: List<Pair<String, String>>,
        question: String,
        maxChars: Int = FOLLOW_UP_CONTEXT_MAX_CHARS,
        questionMaxChars: Int = FOLLOW_UP_QUESTION_MAX_CHARS,
        maxPriorTurns: Int = 6,
    ): FollowUpPromptInput {
        val rawQuestion = question.trim()
        val q = sanitizeFollowUpQuestion(rawQuestion, questionMaxChars)
        val briefBudget = (maxChars - q.length - FOLLOW_UP_TURN_RESERVE_CHARS).coerceIn(600, 1800)
        val brief = briefingMarkdown.trim().take(briefBudget)

        val usable = priorTurns
            .filter { it.first.isNotBlank() && it.second.isNotBlank() }
            .takeLast(maxPriorTurns.coerceAtLeast(1))

        fun renderTurn(turn: Pair<String, String>): String = buildString {
            append("用户: ").append(turn.first.replace(Regex("\\s+"), " ").trim().take(180)).append('\n')
            append("助手: ").append(turn.second.replace(Regex("\\s+"), " ").trim().take(360)).append('\n')
        }

        val fixed = buildString {
            append("## 当前工作站简报\n").append(brief).append("\n\n")
            append("## 当前问题\n").append(q)
        }

        val picked = ArrayList<String>()
        var remaining = maxChars - fixed.length - FOLLOW_UP_TURNS_HEADER.length - 2
        for (i in usable.indices.reversed()) {
            val block = renderTurn(usable[i])
            if (block.length > remaining) break
            picked += block
            remaining -= block.length
        }

        val sb = StringBuilder()
        sb.append("## 当前工作站简报\n").append(brief).append("\n\n")
        if (picked.isNotEmpty()) {
            sb.append(FOLLOW_UP_TURNS_HEADER)
            for (block in picked.asReversed()) sb.append(block)
            sb.append('\n')
        }
        sb.append("## 当前问题\n").append(q)
        return FollowUpPromptInput(
            userPrompt = sb.toString(),
            droppedTurns = usable.size - picked.size,
            truncatedQuestion = q.length < rawQuestion.length,
        )
    }

    fun compactToolOutputForChat(raw: String, maxChars: Int = 500): String {
        val cleaned = cleanTextL0(raw, maxCodePreviewChars = 120)
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length <= maxChars) return cleaned
        val head = (maxChars * 0.6).toInt()
        val tail = (maxChars - head - 5).coerceAtLeast(40)
        return cleaned.take(head) + " … " + cleaned.takeLast(tail)
    }

    fun sanitizeSmartTitle(raw: String, maxChars: Int = SMART_TITLE_MAX_CHARS): String {
        var s = thinkBlockRe.replace(raw, " ")
        val openThink = s.indexOf("<think", ignoreCase = true)
        if (openThink >= 0) s = s.substring(0, openThink)

        val firstLine = s.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        var t = firstLine
            .removePrefix("标题：")
            .removePrefix("标题:")
            .removePrefix("主题：")
            .removePrefix("主题:")
            .trim('"', '\'', '“', '”', '「', '」', '`', '*', '#', ' ', '。', '，', '.', '!', '！', '?', '？')
        t = t.replace(listPrefixRe, "").trim()
        val stripped = stripTitleLeadIn(t)
        if (stripped.length >= MIN_TITLE_CHARS) t = stripped
        if (t.length > maxChars) t = clipTitleAtBoundary(t, maxChars)
        return t.trim(' ', '。', '，', '.', '！', '？', ',')
    }

    /**
     * Rejects prose the sanitizer could not turn into a title. Callers keep the previous title
     * instead of persisting a clipped half-sentence.
     */
    fun isUsableSmartTitle(title: String): Boolean {
        if (title.length !in MIN_TITLE_CHARS..SMART_TITLE_MAX_CHARS) return false
        if (title.any { it in TITLE_PUNCT }) return false
        if (TITLE_LEAD_INS.any { title.startsWith(it) }) return false
        if (title.startsWith("用户") || title.startsWith("助手")) return false
        if (title.contains("```") || title.contains("</")) return false
        return true
    }

    private fun stripTitleLeadIn(s: String): String {
        var t = s
        var guard = 0
        while (guard++ < 4) {
            val hit = TITLE_LEAD_INS.firstOrNull { t.startsWith(it) } ?: break
            t = t.removePrefix(hit).trimStart(' ', '：', ':', '，', ',', '、', '-', '—')
        }
        return t
    }

    /** Cuts at punctuation or a connective so a too-long title stays a whole phrase, not a stub. */
    private fun clipTitleAtBoundary(s: String, maxChars: Int): String {
        val window = s.take(maxChars)
        val punct = window.indexOfLast { it in TITLE_PUNCT }
        if (punct >= TITLE_CLIP_FLOOR) return window.take(punct)
        for (i in window.length - 1 downTo TITLE_CLIP_FLOOR) {
            if (window[i] in TITLE_BREAK) return window.take(i)
        }
        return window.trimEnd('的', '与', '和', '中', ' ', '，', '、')
    }

    fun buildTitleUserPrompt(body: String): String = "对话内容：\n$body\n\n只输出标题（写最近几轮对话的主题）："

    const val TITLE_RECENT_USER_TURNS = 3
    const val FOLLOW_UP_QUESTION_MAX_CHARS = 600
    const val FOLLOW_UP_CONTEXT_MAX_CHARS = 2600
    private const val FOLLOW_UP_TURN_RESERVE_CHARS = 700
    private const val FOLLOW_UP_TURNS_HEADER = "## 之前追问记录\n"

    const val SMART_TITLE_MAX_CHARS = 18
    private const val MIN_TITLE_CHARS = 4
    private const val TITLE_CLIP_FLOOR = 6

    const val TITLE_SYSTEM_PROMPT = """你是一个会话标题生成器。根据对话内容输出 1 个中文标题。
规则：
- 4 到 12 个字的名词短语，只写主题，不写操作步骤
- 以最近几轮对话的当前主题为准，不要沿用开场话题
- 不写文件名、函数名、路径
- 不要"用户正在""关于""讨论"这类开头
- 不要标点、引号、编号、解释，只输出一行
示例：
内容：用户要修复聊天页翻页回退，助手改了分页查询
标题：修复聊天翻页回退
内容：给端侧小模型加自动标题功能
标题：端侧模型自动标题
内容：排查 Android 通知图标不更新
标题：通知图标不更新"""

    const val TITLE_RETRY_SYSTEM_PROMPT = """只输出一个中文短语，4 到 10 个字，写会话主题。
禁止：句子、标点、引号、文件名、解释、编号。
示例：修复聊天翻页回退 / 端侧模型自动标题 / 通知图标不更新"""

    private const val SUMMARY_SYSTEM_PROMPT = """你是一个极简、精准的代码与工作会话总结助手。
请用中文按以下 4 个小节输出，不要客套话、不要编造未出现的信息：
### 主题
（1 句话概括核心目标）
### 已完成进展
（3~5 条短要点）
### 当前状态
（明确说明：正在执行什么 / 等待用户审批什么 / 遇到什么报错 / 已收尾）
### 涉及关键文件
（列出核心文件名；若无则写“无明确文件改动”）"""
}
