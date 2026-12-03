package dev.ddgrcf.sidekick.core.llm

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class InstalledLocalModel(
    val spec: LocalModelSpec,
    val file: File,
    val sizeBytes: Long,
)

class LocalModelStorage(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) {
    /**
     * Stores `.litertlm` files inside app-private external storage
     * (`/sdcard/Android/data/<pkg>/files/models/`) to avoid Android 16 scoped storage denial.
     */
    fun modelsDir(): File {
        val base = context.getExternalFilesDir("models") ?: File(context.filesDir, "models")
        if (!base.exists()) base.mkdirs()
        return base
    }

    fun cacheDir(): File {
        val dir = File(context.cacheDir, "litert_lm_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun resolveInstalled(modelId: String): InstalledLocalModel? {
        val spec = LocalModelCatalog.byId(modelId)
        val dir = modelsDir()
        val exact = File(dir, spec.filename)
        if (exact.isFile && exact.length() > 0L) {
            return InstalledLocalModel(spec, exact, exact.length())
        }
        val matched = dir.listFiles().orEmpty()
            .firstOrNull { f ->
                f.isFile && f.length() > 0L && LocalModelCatalog.matchFilename(f.name)?.id == spec.id
            }
        return matched?.let { InstalledLocalModel(spec, it, it.length()) }
    }

    fun listInstalled(): List<InstalledLocalModel> =
        LocalModelCatalog.specs.mapNotNull { resolveInstalled(it.id) }

    fun delete(modelId: String): Boolean {
        val spec = LocalModelCatalog.byId(modelId)
        val dir = modelsDir()
        var deleted = false
        for (f in dir.listFiles().orEmpty()) {
            if (!f.isFile) continue
            val isTarget = f.name == spec.filename ||
                f.name == "${spec.filename}.part" ||
                LocalModelCatalog.matchFilename(f.name)?.id == spec.id
            if (isTarget && f.delete()) {
                deleted = true
            }
        }
        return deleted
    }

    suspend fun downloadFromUrl(
        modelId: String,
        url: String,
        onProgress: (writtenBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): InstalledLocalModel = withContext(Dispatchers.IO) {
        val spec = LocalModelCatalog.byId(modelId)
        val cleanUrl = url.trim().ifBlank { spec.defaultDownloadUrl }
        require(cleanUrl.startsWith("https://", ignoreCase = true)) { "仅支持 HTTPS 下载地址（HuggingFace / 镜像）" }
        val dir = modelsDir()
        val target = File(dir, spec.filename)
        val part = File(dir, "${spec.filename}.part")
        val existing = if (part.isFile) part.length() else 0L

        val reqBuilder = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", "Sidekick-Android/1.0")
        if (existing > 0L) {
            reqBuilder.header("Range", "bytes=$existing-")
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            val append = resp.code == 206 && existing > 0L
            if (resp.code == 416 && existing > 0L) {
                val contentRange = resp.header("Content-Range").orEmpty()
                val remoteTotal = contentRange.substringAfter('/', "").trim().toLongOrNull()
                if (remoteTotal != null && remoteTotal == existing) {
                    if (target.exists()) target.delete()
                    check(part.renameTo(target)) { "保存模型文件失败" }
                    onProgress(existing, existing)
                    return@use InstalledLocalModel(spec, target, target.length())
                }
                part.delete()
                return@withContext downloadFromUrl(modelId, cleanUrl, onProgress)
            }
            if (!resp.isSuccessful) {
                error("下载失败 (HTTP ${resp.code})")
            }
            val body = resp.body
            val contentLen = body.contentLength()
            val total = when {
                append && contentLen > 0L -> existing + contentLen
                contentLen > 0L -> contentLen
                else -> spec.approxSizeBytes
            }
            var written = if (append) existing else 0L
            onProgress(written, total)
            body.byteStream().use { input ->
                FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var lastReport = written
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n > 0) {
                            out.write(buf, 0, n)
                            written += n
                            if (written - lastReport >= 2 * 1024 * 1024L || written >= total) {
                                lastReport = written
                                onProgress(written, total)
                            }
                        }
                    }
                    out.fd.sync()
                }
            }
            check(written > 0L) { "下载到的模型文件为空" }
            if (target.exists()) target.delete()
            check(part.renameTo(target)) { "保存模型文件失败" }
            onProgress(written, written)
            InstalledLocalModel(spec, target, target.length())
        }
    }
}
