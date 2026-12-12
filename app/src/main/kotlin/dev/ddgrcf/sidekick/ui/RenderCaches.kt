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
    // Estimate retained strings and parsed objects from source length, with a floor
    // per entry so thousands of tiny rows cannot crowd out the rest of the heap.
    private class TextCache<V : Any>(budgetKiB: Int, val minKiB: Int) : LruCache<String, V>(budgetKiB) {
        override fun sizeOf(key: String, value: V): Int =
            ((key.length * 6 + 1023) / 1024).coerceAtLeast(minKiB)
    }

    private val partsLock = Any()
    private val partsCache = TextCache<List<UiPart>>(4096, 4)

    private val mdLock = Any()
    private val markdownCache = TextCache<List<MdBlock>>(2048, 8)

    private val codeLock = Any()
    private val codeHighlightCache = TextCache<AnnotatedString>(1024, 4)

    private val bitmapLock = Any()
    // 依据解码后的像素预算，避免按张数缓存几十张原图。
    private val bitmapBudgetKiB = (Runtime.getRuntime().maxMemory() / 1024 / 10)
        .coerceIn(4096L, 32768L).toInt()
    private val bitmapCache = object : LruCache<String, ImageBitmap>(bitmapBudgetKiB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width.toLong() * value.height * 4 + 1023) / 1024).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
    }

    fun trim(backgroundOnly: Boolean) {
        // LruCache is synchronized internally. Shrink contents without changing future capacity.
        bitmapCache.trimToSize(if (backgroundOnly) bitmapBudgetKiB / 8 else 0)
        partsCache.trimToSize(if (backgroundOnly) 1024 else 0)
        markdownCache.trimToSize(if (backgroundOnly) 512 else 0)
        codeHighlightCache.trimToSize(if (backgroundOnly) 256 else 0)
    }

    fun clearImages() = synchronized(bitmapLock) { bitmapCache.evictAll() }

    fun getOrDecodeParts(partsJson: String, decode: (String) -> List<UiPart>): List<UiPart> {
        if (partsJson.length > 131072) return decode(partsJson)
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
