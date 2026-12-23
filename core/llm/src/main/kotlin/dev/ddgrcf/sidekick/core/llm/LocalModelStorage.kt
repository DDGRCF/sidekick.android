package dev.ddgrcf.sidekick.core.llm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import java.io.DataInputStream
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

    suspend fun importDocument(
        modelId: String, uri: Uri, onProgress: (Long, Long) -> Unit,
    ): InstalledLocalModel = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { (if (java.util.Locale.getDefault().language == "zh") "请从系统文件管理器选择模型" else "Select a model from the system file manager") }
        val resolver = context.contentResolver
        val spec = LocalModelCatalog.byId(modelId)
        val (name, size) = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null)?.use { cursor ->
            check(cursor.moveToFirst()) { (if (java.util.Locale.getDefault().language == "zh") "无法读取模型信息" else "Unable to read model information") }
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)).orEmpty() to
                if (sizeIndex < 0 || cursor.isNull(sizeIndex)) 0L else cursor.getLong(sizeIndex)
        } ?: error((if (java.util.Locale.getDefault().language == "zh") "无法读取所选文件" else "Cannot read the selected file"))
        require(LocalModelCatalog.matchFilename(name)?.id == spec.id) {
            (if (java.util.Locale.getDefault().language == "zh") "请选择与 ${spec.displayName} 匹配的文件，例如 ${spec.filename}" else "Select a file matching ${spec.displayName}, such as ${spec.filename}")
        }
        checkNotNull(resolver.openInputStream(uri)) { (if (java.util.Locale.getDefault().language == "zh") "无法打开模型文件" else "Unable to open model file") }.use { input ->
            importModelFile(modelsDir(), spec, input, size, onProgress)
        }
    }

    suspend fun downloadFromUrl(
        modelId: String,
        url: String,
        onProgress: (writtenBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): InstalledLocalModel = withContext(Dispatchers.IO) {
        val spec = LocalModelCatalog.byId(modelId)
        val cleanUrl = url.trim().ifBlank { spec.defaultDownloadUrl }
        require(cleanUrl.startsWith("https://", ignoreCase = true)) { (if (java.util.Locale.getDefault().language == "zh") "仅支持 HTTPS 下载地址（HuggingFace / 镜像）" else "Only HTTPS download URLs are supported (HuggingFace / mirrors)") }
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
                    check(part.renameTo(target)) { (if (java.util.Locale.getDefault().language == "zh") "保存模型文件失败" else "Failed to save model file") }
                    onProgress(existing, existing)
                    return@use InstalledLocalModel(spec, target, target.length())
                }
                part.delete()
                return@withContext downloadFromUrl(modelId, cleanUrl, onProgress)
            }
            if (!resp.isSuccessful) {
                error((if (java.util.Locale.getDefault().language == "zh") "下载失败 (HTTP ${resp.code})" else "Download failed (HTTP ${resp.code})"))
            }
            val body = resp.body
            val contentLen = body.contentLength()
            val total = when {
                append && contentLen > 0L -> existing + contentLen
                contentLen > 0L -> contentLen
                else -> 0L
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
                            if (written - lastReport >= 2 * 1024 * 1024L || (total > 0 && written >= total)) {
                                lastReport = written
                                onProgress(written, total)
                            }
                        }
                    }
                    out.fd.sync()
                }
            }
            check(written > 0L) { (if (java.util.Locale.getDefault().language == "zh") "下载到的模型文件为空" else "Downloaded model file is empty") }
            if (target.exists()) target.delete()
            check(part.renameTo(target)) { (if (java.util.Locale.getDefault().language == "zh") "保存模型文件失败" else "Failed to save model file") }
            onProgress(written, written)
            InstalledLocalModel(spec, target, target.length())
        }
    }
}

// 导入和断点续传使用不同临时文件，失败时原模型及下载进度都保留。
internal suspend fun importModelFile(
    dir: File, spec: LocalModelSpec, input: InputStream, size: Long, progress: (Long, Long) -> Unit,
): InstalledLocalModel {
    val target = File(dir, spec.filename)
    val temp = File.createTempFile("model-", ".import", dir)
    try {
        val header = ByteArray(8)
        DataInputStream(input).readFully(header)
        require(header.contentEquals("LITERTLM".toByteArray())) { (if (java.util.Locale.getDefault().language == "zh") "文件不是有效的 LiteRT-LM 模型" else "File is not a valid LiteRT-LM model") }
        var written = header.size.toLong()
        progress(0L, size)
        FileOutputStream(temp).use { out ->
            out.write(header)
            val buffer = ByteArray(256 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                written += n
                progress(written, size)
            }
            out.fd.sync()
        }
        coroutineContext.ensureActive()
        check(written > header.size && (size <= 0 || size == written)) { (if (java.util.Locale.getDefault().language == "zh") "模型文件不完整，请重新选择" else "Model file is incomplete. Select it again.") }
        check(temp.renameTo(target)) { (if (java.util.Locale.getDefault().language == "zh") "保存模型文件失败" else "Failed to save model file") }
        File(dir, "${spec.filename}.part").delete()
        return InstalledLocalModel(spec, target, written)
    } finally {
        temp.delete()
    }
}
