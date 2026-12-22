// 2026-12-22 历史查找只摘录用户可见的正文。
package dev.ddgrcf.sidekick.data

/** 轻量结果只保留跳转依据与一个片段，不缓存整条消息。 */
internal data class HistoryHit(val seq: Long, val id: String, val excerpt: String)

/** 在真实文本中复核匹配，避免工具参数、序列化字段或思考内容泄漏到预览。 */
internal fun historyExcerpt(parts: List<UiPart>, term: String): String? {
    if (term.isBlank()) return null
    for (part in parts) {
        if (part !is UiPart.Text) continue
        val at = part.text.indexOf(term, ignoreCase = true)
        if (at < 0) continue
        val start = (at - 14).coerceAtLeast(0)
        val end = (at + term.length + 42).coerceAtMost(part.text.length)
        return (if (start > 0) "…" else "") + part.text.substring(start, end).replace('\n', ' ') +
            if (end < part.text.length) "…" else ""
    }
    return null
}
