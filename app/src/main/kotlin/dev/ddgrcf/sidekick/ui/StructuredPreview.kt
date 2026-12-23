package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.util.JsonReader
import android.util.JsonToken
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_CELLS = 12000
private const val MAX_COLUMNS = 64

// Reject oversized or malformed tables as a whole. The unmodified source remains available.
internal fun parseTable(text: String, delimiter: Char): List<List<String>>? {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var closed = false
    var count = 0
    var i = if (text.startsWith('\uFEFF')) 1 else 0
    fun finish(): Boolean {
        if (++count > MAX_CELLS || row.size >= MAX_COLUMNS) return false
        row.add(field.toString())
        field.clear()
        closed = false
        return true
    }
    while (i < text.length) {
        val c = text[i++]
        when {
            quoted && c == '"' -> if (text.getOrNull(i) == '"') {
                field.append('"')
                i++
            } else {
                quoted = false
                closed = true
            }
            quoted -> field.append(c)
            c == delimiter -> if (!finish()) return null
            c == '\r' || c == '\n' -> {
                if (!finish()) return null
                rows.add(row)
                row = mutableListOf()
                if (c == '\r' && text.getOrNull(i) == '\n') i++
            }
            closed -> return null
            c == '"' -> if (field.isEmpty()) quoted = true else return null
            else -> field.append(c)
        }
        if (field.length > 4096) return null
    }
    if (quoted) return null
    if (row.isNotEmpty() || field.isNotEmpty() || closed) {
        if (!finish()) return null
        rows.add(row)
    }
    return rows.takeIf { it.isNotEmpty() }
}

// Stream tokens so duplicate keys and long numbers survive formatting. Cap output expansion too.
internal fun formattedJson(text: String): String? = runCatching {
    val out = StringBuilder()
    JsonReader(text.removePrefix("\uFEFF").reader()).use { reader ->
        var tokens = 0
        fun line(depth: Int) {
            out.append('\n')
            repeat(depth) { out.append("  ") }
        }
        fun value(depth: Int) {
            require(depth <= 40 && ++tokens <= 20000 && out.length <= 512 * 1024)
            when (reader.peek()) {
                JsonToken.BEGIN_ARRAY, JsonToken.BEGIN_OBJECT -> {
                    val obj = reader.peek() == JsonToken.BEGIN_OBJECT
                    if (obj) reader.beginObject() else reader.beginArray()
                    out.append(if (obj) '{' else '[')
                    var first = true
                    while (reader.hasNext()) {
                        if (!first) out.append(',')
                        first = false
                        line(depth + 1)
                        if (obj) out.append(JsonPrimitive(reader.nextName())).append(": ")
                        value(depth + 1)
                    }
                    if (!first) line(depth)
                    if (obj) reader.endObject() else reader.endArray()
                    out.append(if (obj) '}' else ']')
                }
                JsonToken.STRING -> out.append(JsonPrimitive(reader.nextString()))
                JsonToken.NUMBER -> out.append(reader.nextString())
                JsonToken.BOOLEAN -> out.append(reader.nextBoolean())
                JsonToken.NULL -> { reader.nextNull(); out.append("null") }
                else -> error("Invalid JSON")
            }
        }
        value(0)
        require(reader.peek() == JsonToken.END_DOCUMENT && out.length <= 512 * 1024)
    }
    out.toString()
}.getOrNull()

internal fun markdownExcerpt(text: String): AnnotatedString = buildAnnotatedString {
    parseMarkdownBlocks(text.take(800)).take(10).forEach { block ->
        if (length > 0) append('\n')
        when (block) {
            is MdBlock.Heading -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(block.plainText()) }
            is MdBlock.Bullets -> block.items.forEachIndexed { index, item ->
                if (index > 0) append('\n')
                append(when (item.checkbox) { true -> "☑"; false -> "☐"; null -> item.marker })
                append(" ")
                append(item.plainText())
            }
            else -> append(block.plainText())
        }
    }
}

private sealed interface DocumentBody {
    data class Markdown(val blocks: List<MdBlock>) : DocumentBody
    data class Table(val rows: List<List<String>>) : DocumentBody
    data class Json(val data: ByteArray) : DocumentBody
    data object Plain : DocumentBody
}

@Composable
internal fun StructuredPreview(lang: String, code: String) {
    val body by produceState<DocumentBody?>(null, lang, code) {
        value = withContext(Dispatchers.Default) {
            when {
                code.length > 256 * 1024 -> null
                lang == "md" -> DocumentBody.Markdown(parseMarkdownBlocks(code))
                lang == "json" -> formattedJson(code)?.let { DocumentBody.Json(it.encodeToByteArray()) }
                else -> parseTable(code, if (lang == "tsv") '\t' else ',')?.let { DocumentBody.Table(it) }
            } ?: DocumentBody.Plain
        }
    }
    when (val content = body) {
        null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        DocumentBody.Plain -> Column {
            Text(tr(R.string.docklet_content_is_large_or_malformed_showing), Modifier.padding(12.dp), style = MaterialTheme.typography.labelMedium)
            DocumentSource(code)
        }
        is DocumentBody.Json -> WorkspaceCodeContent(false, content.data, "preview.json", Modifier.fillMaxSize())
        is DocumentBody.Markdown -> {
            val clipboard = LocalClipboardManager.current
            val context = LocalContext.current
            val handler = LocalMarkdownLinkHandler.current ?: DefaultMarkdownLinkHandler
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(content.blocks.size) { index ->
                    MarkdownBlocks(listOf(content.blocks[index]), MaterialTheme.colorScheme.onSurface,
                        onCopyCode = { clipboard.setText(AnnotatedString(it)) },
                        onLinkClick = { handler.open(context, it) })
                }
            }
        }
        is DocumentBody.Table -> {
            val width = remember(content) { content.rows.maxOf { it.size } * 148 }
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                LazyColumn(Modifier.width(width.dp).fillMaxHeight()) {
                    items(content.rows.size) { index ->
                        val bg = when {
                            index == 0 -> MaterialTheme.colorScheme.surfaceContainerHigh
                            index % 2 == 0 -> MaterialTheme.colorScheme.surfaceContainerLow
                            else -> MaterialTheme.colorScheme.surface
                        }
                        Row(Modifier.fillMaxWidth().background(bg)) {
                            content.rows[index].forEach { cell ->
                                Text(cell, Modifier.width(148.dp).padding(10.dp), maxLines = 3,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    }
}
