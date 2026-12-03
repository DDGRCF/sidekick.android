package dev.ddgrcf.sidekick.ui

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.AnnotatedString
import dev.ddgrcf.sidekick.data.UiPart

/**
 * Process-wide bounded caches shared across screen entries so navigating out and back
 * into a conversation paints cached messages, AST blocks, code highlights, and media
 * thumbnails instantaneously without re-decoding or re-parsing on the main thread.
 */
object RenderCaches {
    private val partsLock = Any()
    private val partsCache = LruCache<String, List<UiPart>>(1024)

    private val mdLock = Any()
    private val markdownCache = LruCache<String, List<MdBlock>>(256)

    private val codeLock = Any()
    private val codeHighlightCache = LruCache<String, AnnotatedString>(256)

    private val bitmapLock = Any()
    private val bitmapCache = LruCache<String, ImageBitmap>(48)

    fun getOrDecodeParts(partsJson: String, decode: (String) -> List<UiPart>): List<UiPart> {
        synchronized(partsLock) {
            partsCache.get(partsJson)?.let { return it }
        }
        val parsed = decode(partsJson)
        synchronized(partsLock) {
            partsCache.put(partsJson, parsed)
        }
        return parsed
    }

    internal fun getOrParseMarkdown(source: String): List<MdBlock> {
        if (source.length > 65_536) {
            return parseMarkdownBlocks(source)
        }
        synchronized(mdLock) {
            markdownCache.get(source)?.let { return it }
        }
        val parsed = parseMarkdownBlocks(source)
        synchronized(mdLock) {
            markdownCache.put(source, parsed)
        }
        return parsed
    }

    fun getOrHighlightCode(
        code: String,
        lang: String,
        isDark: Boolean,
        build: () -> AnnotatedString,
    ): AnnotatedString {
        if (code.length > 32_768) {
            return build()
        }
        val key = "${if (isDark) 'D' else 'L'}:$lang:$code"
        synchronized(codeLock) {
            codeHighlightCache.get(key)?.let { return it }
        }
        val built = build()
        synchronized(codeLock) {
            codeHighlightCache.put(key, built)
        }
        return built
    }

    fun getBitmap(key: String): ImageBitmap? = synchronized(bitmapLock) {
        bitmapCache.get(key)
    }

    fun putBitmap(key: String, bmp: ImageBitmap) {
        synchronized(bitmapLock) {
            bitmapCache.put(key, bmp)
        }
    }
}
