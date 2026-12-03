package dev.ddgrcf.sidekick.core.llm

import kotlin.math.max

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
     * L1 budget for fast semantic titles (~600 tokens max):
     * keeps first user goal + most recent 4 conversational turns.
     */
    fun compactForTitle(messages: List<CompactMessage>, maxChars: Int = 900): String {
        val meaningful = messages
            .filter { it.isUser || it.isAssistant }
            .mapNotNull { m ->
                compactMessageLine(m, maxTextChars = 240).takeIf { it.isNotBlank() }?.let { m.seq to it }
            }
        if (meaningful.isEmpty()) return ""

        val picked = ArrayList<String>()
        val firstUser = messages.firstOrNull { it.isUser }?.let { compactMessageLine(it, 220) }
        if (!firstUser.isNullOrBlank()) {
            picked += firstUser
        }
        val tail = meaningful.takeLast(4).map { it.second }
        for (line in tail) {
            if (picked.none { it == line }) picked += line
        }
        val sb = StringBuilder()
        for (line in picked) {
            if (sb.length + line.length + 1 > maxChars && sb.isNotEmpty()) break
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(line)
        }
        return sb.toString().take(maxChars)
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

    fun compactForWorkstationBriefing(entries: List<BriefingSessionDigest>, maxChars: Int = 2400): String {
        if (entries.isEmpty()) return ""
        val sb = StringBuilder()
        val perItemBudget = ((maxChars - 160) / entries.size.coerceAtLeast(1)).coerceIn(140, 360)
        for (e in entries) {
            val repo = e.cwd.trimEnd('/', '\\').substringAfterLast('/').ifBlank { e.cwd }
            val line = buildString {
                append("- [").append(e.sid).append(" | ").append(e.tool).append("] ")
                append("状态=").append(e.stateLabel)
                if (e.sinceLabel.isNotBlank()) append(" (").append(e.sinceLabel).append(")")
                if (repo.isNotBlank()) append(" 目录=").append(repo)
                append(" 标题=").append(e.title.ifBlank { e.sid }.take(40))
                if (e.digest.isNotBlank()) {
                    append("\n  摘要: ").append(e.digest.replace(Regex("\\s+"), " ").take((perItemBudget - 70).coerceAtLeast(48)))
                }
            }
            if (sb.length + line.length + 1 > maxChars) break
            sb.append(line).append('\n')
        }
        return sb.toString().trim()
    }

    fun compactForWorkstationBriefingIncremental(
        existingBriefing: String,
        entries: List<BriefingSessionDigest>,
        maxChars: Int = 2200,
    ): String {
        val snapshotBudget = (maxChars - 1050).coerceAtLeast(800)
        val snapshot = compactForWorkstationBriefing(entries, maxChars = snapshotBudget)
        return buildString {
            append("## 上次工作站简报\n")
            append(existingBriefing.trim().take(1000))
            append("\n\n## 当前最新会话快照\n")
            append(snapshot)
        }.take(maxChars).trim()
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

    fun sanitizeSmartTitle(raw: String, maxChars: Int = 18): String {
        val firstLine = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith("<think") }
            .orEmpty()
        var s = firstLine
            .removePrefix("标题：")
            .removePrefix("标题:")
            .removePrefix("主题：")
            .removePrefix("主题:")
            .trim('"', '\'', '“', '”', '「', '」', '`', '*', '#', ' ', '。', '，', '.', '!', '！', '?', '？')
        s = s.replace(Regex("^(?:\\d+\\.|[-*•])\\s*"), "").trim()
        if (s.length > maxChars) {
            s = s.take(maxChars).trimEnd('的', '与', '和', '中', ' ', '，', '、')
        }
        return s
    }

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
