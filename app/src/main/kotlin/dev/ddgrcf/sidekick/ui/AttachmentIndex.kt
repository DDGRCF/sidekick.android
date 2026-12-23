package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.data.UiPart

/** One index per collection. Completed turns retain identity until history is rewritten. */
internal class AttachmentIndex {
    private var previous = emptyList<ChatTurn>()
    private var entries = emptyList<SessionAttachmentEntry>()
    private var sender = ""

    fun update(turns: List<ChatTurn>, label: String): List<SessionAttachmentEntry> {
        var shared = 0
        if (sender == label) {
            val common = minOf(previous.size, turns.size)
            while (shared < common && previous[shared] === turns[shared]) shared++
        }
        val newEntries = collectSessionAttachments(turns.subList(shared, turns.size), label)
        val kept = entries.takeWhile { it.turnIndex < shared }
        entries = if (shared == 0) newEntries else kept + newEntries.map { it.copy(turnIndex = it.turnIndex + shared) }
        sender = label
        previous = turns
        return entries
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
                        senderLabel = tr(R.string.docklet_me),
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
