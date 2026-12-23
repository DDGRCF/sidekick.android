package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

/**
 * Markdown → view-model adapter on top of `org.jetbrains:markdown` (GFM flavour).
 *
 * The renderer keeps owning every pixel (typography, hairlines, code cards); this file only
 * turns the CommonMark/GFM AST into flat, easy-to-draw blocks. That split is why the app no
 * longer has to hand-roll a parser that silently drops syntax it does not know about.
 *
 * Trade-off worth remembering: the historical renderer parsed Markdown with hand-written
 * string checks, so unsupported syntax leaked through as literal markers (`####`, `1)`, `+`,
 * `___`, `~~~`, CRLF rules, mismatched tables). Everything in this file exists to keep that
 * class of bug impossible.
 */

/** One run of styled text. `linkUrl` doubles as the click target for autolinks. */
internal data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val highlight: Boolean = false,
    val linkUrl: String? = null,
)

internal sealed interface MdBlock {
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Quote(val blocks: List<MdBlock>) : MdBlock
    data class Bullets(val items: List<MdListItem>) : MdBlock
    data class Table(
        val header: List<List<MdSpan>>,
        val rows: List<List<List<MdSpan>>>,
    ) : MdBlock
    data object Divider : MdBlock
    data class Html(val raw: String) : MdBlock
}

/**
 * A single list row. `depth` is 0-based nesting, `marker` keeps the author's literal marker
 * (`•` for bullets, `3.` / `3)` for ordered lists) so numbering never gets renumbered.
 */
internal data class MdListItem(
    val depth: Int,
    val ordered: Boolean,
    val marker: String,
    val checkbox: Boolean?,
    val spans: List<MdSpan>,
)

private val flavour = GFMFlavourDescriptor()
private val parsers = object : ThreadLocal<MarkdownParser>() {
    override fun initialValue() = MarkdownParser(flavour, false, CancellationToken.NonCancellable)
}
private val parser get() = checkNotNull(parsers.get())

/**
 * Parses [source] into blocks. Never throws: malformed or half-streamed Markdown degrades to
 * plain paragraphs instead of an empty bubble.
 */
internal fun parseMarkdownBlocks(source: String): List<MdBlock> {
    val text: CharSequence = source.replace("\r\n", "\n").replace('\r', '\n')
    if (text.isBlank()) return emptyList()
    val root = runCatching { parser.buildMarkdownTreeFromString(text) }.getOrNull()
        ?: return listOf(MdBlock.Paragraph(listOf(MdSpan(text.trimEnd().toString()))))
    val blocks = mutableListOf<MdBlock>()
    emitBlocks(root.children, text, blocks, depth = 0)
    return blocks
}

private fun emitBlocks(nodes: List<ASTNode>, text: CharSequence, out: MutableList<MdBlock>, depth: Int) {
    for (node in nodes) {
        when (node.type) {
            MarkdownTokenTypes.EOL, MarkdownTokenTypes.WHITE_SPACE, MarkdownTokenTypes.HORIZONTAL_RULE -> {
                if (node.type == MarkdownTokenTypes.HORIZONTAL_RULE) out += MdBlock.Divider
            }
            MarkdownElementTypes.PARAGRAPH -> emitParagraph(node, text, out)
            MarkdownElementTypes.MARKDOWN_FILE -> emitBlocks(node.children, text, out, depth)
            MarkdownElementTypes.ATX_1, MarkdownElementTypes.ATX_2, MarkdownElementTypes.ATX_3,
            MarkdownElementTypes.ATX_4, MarkdownElementTypes.ATX_5, MarkdownElementTypes.ATX_6,
            -> {
                val spans = inlineSpans(node, text)
                if (spans.isNotEmpty()) out += MdBlock.Heading(atxLevel(node.type), spans)
            }
            MarkdownElementTypes.SETEXT_1 -> {
                val spans = inlineSpans(node, text)
                if (spans.isNotEmpty()) out += MdBlock.Heading(1, spans)
            }
            MarkdownElementTypes.SETEXT_2 -> {
                val spans = inlineSpans(node, text)
                if (spans.isNotEmpty()) out += MdBlock.Heading(2, spans)
            }
            MarkdownElementTypes.CODE_FENCE -> emitCodeFence(node, text, out)
            MarkdownElementTypes.CODE_BLOCK -> {
                val code = node.children
                    .filter { it.type == MarkdownTokenTypes.CODE_LINE }
                    .joinToString("\n") { it.getTextInNode(text).toString().trimStart(' ', '\t') }
                out += MdBlock.Code(lang = "", code = code.trimEnd('\n'))
            }
            MarkdownElementTypes.BLOCK_QUOTE -> {
                val inner = mutableListOf<MdBlock>()
                emitBlocks(node.children, text, inner, depth)
                if (inner.isNotEmpty()) out += MdBlock.Quote(inner)
            }
            MarkdownElementTypes.UNORDERED_LIST, MarkdownElementTypes.ORDERED_LIST -> {
                val items = mutableListOf<MdListItem>()
                collectListItems(node, text, depth, items)
                if (items.isNotEmpty()) out += MdBlock.Bullets(items)
            }
            GFMElementTypes.ALERT -> {
                val inner = mutableListOf<MdBlock>()
                emitBlocks(node.children, text, inner, depth)
                if (inner.isNotEmpty()) out += MdBlock.Quote(inner)
            }
            GFMElementTypes.BLOCK_MATH -> {
                val code = node.getTextInNode(text).toString().trim().trim('$').trim()
                if (code.isNotEmpty()) out += MdBlock.Code(lang = "math", code = code)
            }
            GFMElementTypes.TABLE -> {
                val table = buildTable(node, text)
                if (table != null) out += table else emitParagraph(node, text, out)
            }
            MarkdownElementTypes.HTML_BLOCK -> {
                val raw = node.getTextInNode(text).toString().trim()
                if (raw.isNotEmpty()) out += MdBlock.Html(raw)
            }
            MarkdownElementTypes.LINK_DEFINITION -> Unit
            else -> {
                if (node.children.isNotEmpty()) {
                    emitBlocks(node.children, text, out, depth)
                } else {
                    val raw = node.getTextInNode(text).toString()
                    if (raw.isNotBlank()) {
                        val spans = inlineSpans(node, text)
                        if (spans.isNotEmpty()) out += MdBlock.Paragraph(spans)
                    }
                }
            }
        }
    }
}

private fun emitParagraph(node: ASTNode, text: CharSequence, out: MutableList<MdBlock>) {
    fallbackPipeTable(node, text)?.let {
        out += it
        return
    }
    val spans = inlineSpans(node, text)
    if (spans.isNotEmpty()) out += MdBlock.Paragraph(spans)
}

private fun emitCodeFence(node: ASTNode, text: CharSequence, out: MutableList<MdBlock>) {
    val langToken = node.children.firstOrNull { it.type == MarkdownTokenTypes.FENCE_LANG }
    val rawLang = langToken?.getTextInNode(text)?.toString()?.trim().orEmpty()
    // "```kotlin val x = 1" puts the first code line into FENCE_LANG; keep it instead of
    // silently dropping the code that used to disappear with the old renderer.
    val lang = rawLang.substringBefore(' ').trim().trim('{', '}')
    val inlineFirstLine = rawLang.substringAfter(' ', "").trim()
    val content = node.children
        .filter { it.type == MarkdownTokenTypes.CODE_FENCE_CONTENT }
        .joinToString("\n") { it.getTextInNode(text).toString() }
    val code = listOf(inlineFirstLine, content).filter { it.isNotEmpty() }.joinToString("\n")
    out += MdBlock.Code(lang = lang, code = code.trimEnd('\n'))
}

private fun collectListItems(node: ASTNode, text: CharSequence, depth: Int, out: MutableList<MdListItem>) {
    val ordered = node.type == MarkdownElementTypes.ORDERED_LIST
    for (child in node.children) {
        when (child.type) {
            MarkdownElementTypes.LIST_ITEM -> {
                val markerToken = child.children.firstOrNull {
                    it.type == MarkdownTokenTypes.LIST_NUMBER || it.type == MarkdownTokenTypes.LIST_BULLET
                }
                val literalMarker = markerToken?.getTextInNode(text)?.toString()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                // Ordered lists keep the author's numbering (`1.`/`1)`); bullets always draw as `•`
                // regardless of whether the author used `-`, `*` or `+`.
                val marker = if (ordered) literalMarker ?: "1." else "•"
                val checkboxToken = child.children.firstOrNull { it.type == GFMTokenTypes.CHECK_BOX }
                val checkbox = checkboxToken?.getTextInNode(text)?.toString()
                    ?.let { it.contains('x') || it.contains('X') }
                val spans = child.children
                    .filter { it.type == MarkdownElementTypes.PARAGRAPH || it.type == MarkdownElementTypes.SETEXT_1 || it.type == MarkdownElementTypes.SETEXT_2 }
                    .flatMap { inlineSpans(it, text) }
                out += MdListItem(
                    depth = depth,
                    ordered = ordered,
                    marker = marker,
                    checkbox = checkbox,
                    spans = spans,
                )
                child.children
                    .filter {
                        it.type == MarkdownElementTypes.UNORDERED_LIST ||
                            it.type == MarkdownElementTypes.ORDERED_LIST
                    }
                    .forEach { nested -> collectListItems(nested, text, depth + 1, out) }
            }
            MarkdownElementTypes.UNORDERED_LIST, MarkdownElementTypes.ORDERED_LIST ->
                collectListItems(child, text, depth + 1, out)
        }
    }
}

private fun buildTable(node: ASTNode, text: CharSequence): MdBlock.Table? {
    val headerNode = node.children.firstOrNull { it.type == GFMElementTypes.HEADER } ?: return null
    val header = tableCells(headerNode, text)
    if (header.isEmpty()) return null
    val rows = node.children
        .filter { it.type == GFMElementTypes.ROW }
        .map { tableCells(it, text) }
        .filter { it.isNotEmpty() }
    val width = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
    return MdBlock.Table(
        header = normalizeRow(header, width),
        rows = rows.map { normalizeRow(it, width) },
    )
}

private fun tableCells(rowNode: ASTNode, text: CharSequence): List<List<MdSpan>> =
    rowNode.children
        .filter { it.type == GFMTokenTypes.CELL }
        .map { cell -> inlineSpans(cell, text) }

private fun normalizeRow(row: List<List<MdSpan>>, width: Int): List<List<MdSpan>> =
    if (row.size >= width) row else row + List(width - row.size) { emptyList<MdSpan>() }

/**
 * GFM only treats pipes as a table when the separator row has exactly as many cells as the
 * header. Agents routinely get that wrong, which used to hand the user a wall of raw pipes, so
 * a paragraph that looks like a table gets rebuilt here instead.
 */
private fun fallbackPipeTable(node: ASTNode, text: CharSequence): MdBlock.Table? {
    val raw = node.getTextInNode(text).toString()
    val lines = raw.lines().filter { it.isNotBlank() }
    if (lines.size < 2) return null
    if (lines.count { it.contains('|') } < lines.size) return null
    val separatorIndex = lines.indexOfFirst { looksLikeTableSeparator(it) }
    if (separatorIndex != 0 && separatorIndex != 1) return null
    val headerLine = lines[maxOf(0, separatorIndex - 1)]
    val header = splitPipeRow(headerLine)
    if (header.size < 2) return null
    val body = lines.drop(separatorIndex + 1).map { splitPipeRow(it) }.filter { it.isNotEmpty() }
    if (body.isEmpty()) return null
    val width = maxOf(header.size, body.maxOfOrNull { it.size } ?: 0)
    return MdBlock.Table(
        header = normalizeRow(header.map { cellSpans(it) }, width),
        rows = body.map { row -> normalizeRow(row.map { cellSpans(it) }, width) },
    )
}

private fun looksLikeTableSeparator(line: String): Boolean {
    val cells = splitPipeRow(line)
    if (cells.isEmpty()) return false
    return cells.all { cell ->
        val trimmed = cell.trim()
        trimmed.length >= 2 && trimmed.all { it == '-' || it == ':' } && trimmed.contains('-')
    }
}

private fun splitPipeRow(line: String): List<String> {
    val trimmed = line.trim().removePrefix("|").removeSuffix("|")
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var i = 0
    while (i < trimmed.length) {
        val c = trimmed[i]
        when {
            c == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|' -> {
                current.append('|')
                i += 2
            }
            c == '|' -> {
                cells += current.toString().trim()
                current.clear()
                i++
            }
            else -> {
                current.append(c)
                i++
            }
        }
    }
    cells += current.toString().trim()
    val result = cells.filter { it.isNotEmpty() || cells.size > 1 }
    return result
}

private fun cellSpans(cell: String): List<MdSpan> {
    if (cell.isBlank()) return emptyList()
    val sub = runCatching {
        parser.parse(MarkdownElementTypes.PARAGRAPH, cell as CharSequence, parseInlines = true, baseOffset = 0)
    }.getOrNull() ?: return listOf(MdSpan(cell))
    return inlineSpans(sub, cell)
}

private fun atxLevel(type: org.intellij.markdown.IElementType): Int = when (type) {
    MarkdownElementTypes.ATX_1 -> 1
    MarkdownElementTypes.ATX_2 -> 2
    MarkdownElementTypes.ATX_3 -> 3
    MarkdownElementTypes.ATX_4 -> 4
    MarkdownElementTypes.ATX_5 -> 5
    else -> 6
}

private data class MdStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val highlight: Boolean = false,
    val linkUrl: String? = null,
)

private fun inlineSpans(node: ASTNode, text: CharSequence): List<MdSpan> {
    val out = mutableListOf<MdSpan>()
    collectInline(node.children, text, MdStyle(), out)
    return trimSpans(out)
}

private fun collectInline(nodes: List<ASTNode>, text: CharSequence, style: MdStyle, out: MutableList<MdSpan>) {
    for (node in nodes) collectInlineNode(node, text, style, out)
}

private fun collectInlineNode(node: ASTNode, text: CharSequence, style: MdStyle, out: MutableList<MdSpan>) {
    val type = node.type
    when {
        type == MarkdownElementTypes.STRONG ->
            collectInline(node.children, text, style.copy(bold = true), out)
        type == MarkdownElementTypes.EMPH ->
            collectInline(node.children, text, style.copy(italic = true), out)
        type == GFMElementTypes.STRIKETHROUGH ->
            collectInline(node.children, text, style.copy(strike = true), out)
        type == GFMElementTypes.HIGHLIGHT ->
            collectInline(node.children, text, style.copy(highlight = true), out)
        type == MarkdownElementTypes.CODE_SPAN || type == GFMElementTypes.INLINE_MATH -> {
            val code = buildString {
                for (child in node.children) {
                    if (child.type == MarkdownTokenTypes.BACKTICK || child.type == GFMTokenTypes.DOLLAR) continue
                    append(child.getTextInNode(text))
                }
            }
            add(out, code, style.copy(code = true, bold = false, italic = false, strike = false))
        }
        type == MarkdownElementTypes.INLINE_LINK -> {
            val destination = node.children
                .firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
                ?.getTextInNode(text)?.toString()?.trim()?.trim('<', '>')
            val label = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
            val linkStyle = style.copy(linkUrl = destination?.takeIf { it.isNotBlank() })
            if (label != null) collectLinkLabel(label, text, linkStyle, out)
        }
        type == MarkdownElementTypes.FULL_REFERENCE_LINK || type == MarkdownElementTypes.SHORT_REFERENCE_LINK -> {
            val label = node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_LABEL }
                ?: node.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
            if (label != null) collectLinkLabel(label, text, style, out)
        }
        type == MarkdownElementTypes.IMAGE -> {
            val link = node.children.firstOrNull { it.type == MarkdownElementTypes.INLINE_LINK } ?: node
            val destination = link.imageDestination(text)
            val alt = link.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
                ?.getTextInNode(text)?.toString()?.removeSurrounding("[", "]")?.trim().orEmpty()
            val local = destination?.takeIf { it.startsWith("file://") || it.startsWith("/") }
            if (local != null) {
                val url = if (local.startsWith("/")) "file://$local" else local
                out += MdSpan(alt.ifBlank { pathBasename(normalizeMediaKey(url)) }, linkUrl = url)
            } else {
                add(out, "[${alt.ifBlank { tr(R.string.docklet_image) }}]", style.copy(italic = true, linkUrl = destination))
            }
        }
        type == MarkdownElementTypes.AUTOLINK || type == GFMTokenTypes.GFM_AUTOLINK -> {
            val target = node.children
                .joinToString("") { it.getTextInNode(text) }
                .trim()
                .trim('<', '>')
                .ifBlank { node.getTextInNode(text).toString().trim() }
            if (target.isNotBlank()) {
                add(out, target, style.copy(linkUrl = if (target.contains("://")) target else "https://$target"))
            }
        }
        type == MarkdownTokenTypes.EOL || type == MarkdownTokenTypes.HARD_LINE_BREAK -> add(out, "\n", style)
        type == MarkdownTokenTypes.HTML_TAG || type == MarkdownTokenTypes.HTML_BLOCK_CONTENT ->
            add(out, node.getTextInNode(text).toString(), style)
        node.children.isNotEmpty() -> collectInline(node.children, text, style, out)
        type in markerTokenTypes -> Unit
        else -> add(out, unescapeMarkdown(node.getTextInNode(text).toString()), style)
    }
}

private fun collectLinkLabel(
    label: ASTNode,
    text: CharSequence,
    style: MdStyle,
    out: MutableList<MdSpan>,
) {
    val children = label.children
    val start = if (children.firstOrNull()?.type == MarkdownTokenTypes.LBRACKET) 1 else 0
    val end = if (children.size > start && children.lastOrNull()?.type == MarkdownTokenTypes.RBRACKET) {
        children.size - 1
    } else {
        children.size
    }
    for (i in start until end) {
        collectInlineNode(children[i], text, style, out)
    }
}

private val markerTokenTypes: Set<org.intellij.markdown.IElementType> = setOf(
    MarkdownTokenTypes.EMPH,
    MarkdownTokenTypes.BACKTICK,
    MarkdownTokenTypes.ESCAPED_BACKTICKS,
    MarkdownTokenTypes.LIST_BULLET,
    MarkdownTokenTypes.LIST_NUMBER,
    MarkdownTokenTypes.ATX_HEADER,
    MarkdownTokenTypes.SETEXT_1,
    MarkdownTokenTypes.SETEXT_2,
    MarkdownTokenTypes.FENCE_LANG,
    MarkdownTokenTypes.CODE_FENCE_START,
    MarkdownTokenTypes.CODE_FENCE_END,
    GFMTokenTypes.TABLE_SEPARATOR,
    MarkdownTokenTypes.BLOCK_QUOTE,
    MarkdownTokenTypes.LINK_ID,
    GFMTokenTypes.CHECK_BOX,
    GFMTokenTypes.TILDE,
    GFMTokenTypes.DOLLAR,
    GFMTokenTypes.EQUALS,
)

private fun add(out: MutableList<MdSpan>, text: String, style: MdStyle) {
    if (text.isEmpty()) return
    val last = out.lastOrNull()
    val next = MdSpan(
        text = text,
        bold = style.bold,
        italic = style.italic,
        strike = style.strike,
        code = style.code,
        highlight = style.highlight,
        linkUrl = style.linkUrl,
    )
    if (last != null &&
        last.bold == next.bold &&
        last.italic == next.italic &&
        last.strike == next.strike &&
        last.code == next.code &&
        last.highlight == next.highlight &&
        last.linkUrl == next.linkUrl
    ) {
        out[out.lastIndex] = last.copy(text = last.text + next.text)
    } else {
        out += next
    }
}

private fun trimSpans(spans: List<MdSpan>): List<MdSpan> {
    if (spans.isEmpty()) return spans
    val copy = spans.toMutableList()
    copy[0] = copy[0].copy(text = copy[0].text.trimStart('\n', ' '))
    val lastIndex = copy.lastIndex
    copy[lastIndex] = copy[lastIndex].copy(text = copy[lastIndex].text.trimEnd('\n', ' '))
    return copy.filter { it.text.isNotEmpty() }
}

private val escapeRegex = Regex("""\\([\\`*_{}\[\]()#+\-.!|~<>=:])""")

/** `\|`, `\*` and friends must reach the screen as the escaped character, never the backslash. */
internal fun unescapeMarkdown(raw: String): String =
    if (raw.indexOf('\\') < 0) raw else escapeRegex.replace(raw, "$1")

/** Plain text of a single list row. */
internal fun MdListItem.plainText(): String = spans.joinToString("") { it.text }

/** Plain text of a block, used by copy/quote actions and by tests. */
internal fun MdBlock.plainText(): String = when (this) {
    is MdBlock.Paragraph -> spans.joinToString("") { it.text }
    is MdBlock.Heading -> spans.joinToString("") { it.text }
    is MdBlock.Code -> code
    is MdBlock.Quote -> blocks.joinToString("\n") { it.plainText() }
    is MdBlock.Bullets -> items.joinToString("\n") { item ->
        val box = when (item.checkbox) { true -> "☑ "; false -> "☐ "; null -> "" }
        "$box${item.spans.joinToString("") { it.text }}"
    }
    is MdBlock.Table -> buildString {
        append(header.joinToString(" | ") { cell -> cell.joinToString("") { it.text } })
        rows.forEach { row ->
            append('\n')
            append(row.joinToString(" | ") { cell -> cell.joinToString("") { it.text } })
        }
    }
    MdBlock.Divider -> "---"
    is MdBlock.Html -> raw
}

private fun ASTNode.imageDestination(source: CharSequence): String? =
    children.firstOrNull { it.type == MarkdownElementTypes.LINK_DESTINATION }
        ?.getTextInNode(source)?.toString()?.trim()?.trim('<', '>')?.takeIf { it.isNotBlank() }

/** Use source offsets so fenced examples, literal links and escaped markers stay untouched. */
internal fun visitAttachmentMarkers(source: CharSequence, visit: (Int, Int, String, String) -> Unit) {
    val root = runCatching { parser.buildMarkdownTreeFromString(source) }.getOrNull() ?: return
    fun walk(node: ASTNode) {
        when (node.type) {
            MarkdownElementTypes.IMAGE -> {
                val link = node.children.firstOrNull { it.type == MarkdownElementTypes.INLINE_LINK } ?: node
                val path = link.imageDestination(source) ?: return
                if (path.startsWith("//") || (linkScheme(path) != null && !path.startsWith("file:///"))) return
                val alt = link.children.firstOrNull { it.type == MarkdownElementTypes.LINK_TEXT }
                    ?.getTextInNode(source)?.toString()?.removeSurrounding("[", "]")?.trim().orEmpty()
                visit(node.startOffset, node.endOffset, path, alt)
            }
            MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.CODE_FENCE,
            MarkdownElementTypes.CODE_SPAN, MarkdownElementTypes.CODE_BLOCK -> Unit
            else -> node.children.forEach { walk(it) }
        }
    }
    walk(root)
}
