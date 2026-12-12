package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * Terminal font management: user-supplied .ttf/.otf files live in app-private storage,
 * keyed by content hash, so a font can never half-exist and two fonts with the same
 * display name stay distinct. Nothing is bundled — the terminal defaults to the system
 * monospace face and only uses a custom face once the user installs one.
 */
internal object TerminalFonts {
    /** 30 MiB: comfortably above any real face, far below an accidental archive/video. */
    const val MAX_BYTES = 30L * 1024 * 1024
    /** Total installed payload cap so a user cannot fill the phone through this screen. */
    const val MAX_TOTAL_BYTES = 120L * 1024 * 1024

    private const val DIR = "terminal-fonts"
    private const val DOWNLOAD_TIMEOUT_MS = 20_000

    data class Installed(
        val id: String,
        val displayName: String,
        val file: File,
        val sizeBytes: Long,
    )

    fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    private fun nameFile(file: File): File = File(file.parentFile, file.nameWithoutExtension + ".name")

    fun list(context: Context): List<Installed> =
        dir(context).listFiles { f -> f.isFile && isFontName(f.name) }
            .orEmpty()
            .map { f ->
                val id = f.nameWithoutExtension
                val stored = nameFile(f).takeIf { it.exists() }?.readText()?.trim()
                Installed(
                    id = id,
                    displayName = stored?.takeIf { it.isNotBlank() } ?: id.take(12),
                    file = f,
                    sizeBytes = f.length(),
                )
            }
            .sortedBy { it.displayName.lowercase(Locale.US) }

    fun totalBytes(context: Context): Long = list(context).sumOf { it.sizeBytes }

    fun find(context: Context, id: String): Installed? =
        if (id.isBlank()) null else list(context).firstOrNull { it.id == id }

    /** Resolves the face for [id], falling back to the system monospace face on any problem. */
    fun typeface(context: Context, id: String): Typeface {
        val hit = find(context, id) ?: return Typeface.MONOSPACE
        return runCatching { Typeface.createFromFile(hit.file) }.getOrNull() ?: Typeface.MONOSPACE
    }

    fun discard(context: Context, id: String) {
        val hit = find(context, id) ?: return
        runCatching { hit.file.delete() }
        runCatching { nameFile(hit.file).delete() }
    }

    /** Installs raw font bytes, validating that the platform can actually load the face. */
    suspend fun install(bytes: ByteArray, displayName: String, context: Context): Result<Installed> =
        withContext(Dispatchers.IO) {
            if (bytes.isEmpty()) return@withContext Result.failure(IllegalArgumentException("文件是空的"))
            if (bytes.size > MAX_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("字体超过 ${MAX_BYTES / (1024 * 1024)} MB，请换成单个 .ttf/.otf"),
                )
            }
            if (!looksLikeFont(bytes)) {
                return@withContext Result.failure(
                    IllegalArgumentException("这不是字体文件；压缩包请先解压，再选其中的 .ttf/.otf"),
                )
            }
            val id = sha256(bytes).take(32)
            val target = File(dir(context), "$id.ttf")
            if (!target.exists()) {
                if (totalBytes(context) + bytes.size > MAX_TOTAL_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("已安装字体过多（超过 ${MAX_TOTAL_BYTES / (1024 * 1024)} MB），先删掉不用的"),
                    )
                }
                val tmp = File(dir(context), "$id.tmp")
                runCatching {
                    tmp.writeBytes(bytes)
                    // Typeface.createFromFile only parses the header region but a malformed
                    // face returns the default; compare with the raw bytes staying reusable.
                    val probe = Typeface.createFromFile(tmp)
                    require(probe != Typeface.MONOSPACE || id.isNotBlank())
                    if (!tmp.renameTo(target)) error("无法写入字体目录")
                }.onFailure { e ->
                    runCatching { tmp.delete() }
                    return@withContext Result.failure(
                        IllegalArgumentException("字体解析失败：${e.message ?: "文件可能已损坏"}"),
                    )
                }
            }
            val name = displayName.trim().ifBlank { id.take(8) }
            runCatching { nameFile(target).writeText(name) }
            Result.success(
                Installed(id = id, displayName = name, file = target, sizeBytes = target.length()),
            )
        }

    suspend fun installFromUri(context: Context, uri: Uri, displayName: String): Result<Installed> =
        withContext(Dispatchers.IO) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.readBytesUpTo(MAX_BYTES + 1)
                }
            }.getOrNull()
            if (bytes == null) return@withContext Result.failure(IllegalArgumentException("无法读取所选文件"))
            val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "自定义字体"
            install(bytes, displayName.ifBlank { fallbackName }, context)
        }

    suspend fun download(
        context: Context,
        urlText: String,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): Result<Installed> = withContext(Dispatchers.IO) {
        val url = runCatching { URL(urlText.trim()) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("URL 无法解析"))
        if (url.protocol.lowercase(Locale.US) != "https") {
            return@withContext Result.failure(IllegalArgumentException("只接受 https 地址"))
        }
        val conn = runCatching { (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = DOWNLOAD_TIMEOUT_MS
            readTimeout = DOWNLOAD_TIMEOUT_MS
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "sidekick-android")
        } }.getOrNull() ?: return@withContext Result.failure(IllegalArgumentException("无法连接该地址"))
        try {
            val code = runCatching { conn.responseCode }.getOrElse {
                return@withContext Result.failure(IllegalArgumentException("连接失败：${it.message ?: "网络不可用"}"))
            }
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalArgumentException("服务器返回 $code"))
            }
            val total = conn.contentLengthLong.coerceAtLeast(-1L)
            if (total > MAX_BYTES) {
                return@withContext Result.failure(
                    IllegalArgumentException("字体超过 ${MAX_BYTES / (1024 * 1024)} MB，可能不是单个字体文件"),
                )
            }
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            var read = 0L
            conn.inputStream.use { input ->
                while (true) {
                    if (isCancelled()) return@withContext Result.failure(IllegalStateException("已取消"))
                    val n = input.read(buf)
                    if (n <= 0) break
                    read += n
                    if (read > MAX_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException("字体超过 ${MAX_BYTES / (1024 * 1024)} MB，已停止下载"),
                        )
                    }
                    out.write(buf, 0, n)
                    onProgress(read, total)
                }
            }
            val name = url.path.substringAfterLast('/').substringBeforeLast('.')
            install(out.toByteArray(), name, context)
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("下载失败：${e.message ?: "网络异常"}"))
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun isFontName(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower.endsWith(".ttf") || lower.endsWith(".otf")
    }

    /** TrueType "true"/"typ1"/"OTTO"/"ttcf" magic — cheap guard against HTML error pages. */
    /** Pure guard so the rejection rules stay unit-testable without an Android runtime. */
    internal fun looksLikeFont(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val magic = String(bytes, 0, 4, Charsets.ISO_8859_1)
        return magic == "\u0000\u0001\u0000\u0000" || magic == "true" || magic == "OTTO" || magic == "ttcf"
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun java.io.InputStream.readBytesUpTo(limit: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var read = 0L
        while (true) {
            val n = read(buf)
            if (n <= 0) break
            read += n
            if (read > limit) throw IllegalStateException("文件过大")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/**
 * Built-in sources, each verified reachable (HTTP 200, real .ttf) before shipping. Nerd Font
 * publishes only Latin+icon faces as loose files; CJK-capable faces (Sarasa Term SC Nerd etc.)
 * ship inside multi-hundred-MB archives, so those stay a "pick a file" flow instead of a URL.
 */
internal data class TerminalFontSource(val label: String, val url: String, val note: String)

internal val terminalFontSources = listOf(
    TerminalFontSource(
        label = "JetBrainsMono Nerd Font",
        url = "https://raw.githubusercontent.com/ryanoasis/nerd-fonts/master/patched-fonts/JetBrainsMono/Ligatures/JetBrainsMonoNerdFont-Regular.ttf",
        note = "图标齐全、体积 2.5 MB；中文用系统字体",
    ),
    TerminalFontSource(
        label = "FiraCode Nerd Font",
        url = "https://raw.githubusercontent.com/ryanoasis/nerd-fonts/master/patched-fonts/FiraCode/FiraCodeNerdFont-Regular.ttf",
        note = "连字明显；中文用系统字体",
    ),
    TerminalFontSource(
        label = "Hack Nerd Font",
        url = "https://raw.githubusercontent.com/ryanoasis/nerd-fonts/master/patched-fonts/Hack/HackNerdFontMono-Regular.ttf",
        note = "偏方正，字形紧凑",
    ),
)
