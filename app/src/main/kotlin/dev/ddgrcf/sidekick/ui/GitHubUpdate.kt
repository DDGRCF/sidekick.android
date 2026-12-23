package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.core.content.pm.PackageInfoCompat
import dev.ddgrcf.sidekick.BuildConfig
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import org.json.JSONArray

private const val REPO = "DDGRCF/sidekick.android"
private val tagPattern = Regex("""v?(\d{1,6})\.(\d{1,6})\.(\d{1,6})(?:-rc(\d{1,6}))?""")
private val shaPattern = Regex("[0-9a-f]{64}")

internal data class UpdateAsset(val name: String, val size: Long, val sha: String)
internal data class AppRelease(val tag: String, val base: UpdateAsset, val splits: Map<NativeEngine, UpdateAsset>) {
    val bytes get() = base.size + splits.values.sumOf { it.size }
    fun matches(context: Context) = NativeEngine.entries.all { it.installed(context) == (it in splits) }
}

private fun version(value: String): Long? {
    val parts = tagPattern.matchEntire(value)?.groupValues ?: return null
    // Compare components numerically. A final release follows all its candidates.
    val numbers = parts.drop(1).map { it.toLongOrNull() ?: 1_000_000L }
    if (numbers.take(3).any { it > 9999 }) return null
    return ((numbers[0] * 10000 + numbers[1]) * 10000 + numbers[2]) * 1_000_001 + numbers[3]
}

internal fun selectRelease(json: String, current: String, withEngine: Boolean, withVideo: Boolean = false): AppRelease? {
    val installed = checkNotNull(version(current))
    val releases = JSONArray(json)
    val candidate = (0 until releases.length()).map { releases.getJSONObject(it) }
        .filter { item ->
            val tag = item.optString("tag_name")
            tag.startsWith("v") && !item.optBoolean("draft") &&
                ("-rc" in current || (!item.optBoolean("prerelease") && "-rc" !in tag)) &&
                (version(tag) ?: -1L) > installed
        }.maxByOrNull { version(it.getString("tag_name"))!! } ?: return null
    val tag = candidate.getString("tag_name")
    val assets = candidate.getJSONArray("assets")
    fun asset(name: String): UpdateAsset {
        val item = (0 until assets.length()).map { assets.getJSONObject(it) }
            .singleOrNull { it.optString("name") == name && it.optString("state") == "uploaded" }
        checkNotNull(item) { tr(R.string.docklet_the_new_release_file_is_not) }
        val digest = item.optString("digest")
        val size = item.optLong("size")
        check(digest.startsWith("sha256:") && shaPattern.matches(digest.substringAfter(':')) &&
            size in 1..(64L * 1024 * 1024)) { tr(R.string.docklet_update_file_verification_information_is_incomplete) }
        return UpdateAsset(name, size, digest.substringAfter(':'))
    }
    return AppRelease(tag, asset("sidekick-$tag-arm64-v8a-release.apk"),
        buildMap {
            if (withEngine) put(NativeEngine.AI, asset(NativeEngine.AI.file))
            if (withVideo) put(NativeEngine.VIDEO, asset(NativeEngine.VIDEO.file))
        })
}

private suspend fun <T> fetch(url: String, read: suspend (InputStream) -> T): T {
    val connection = URL(url).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.setRequestProperty("User-Agent", "Sidekick-Android/" + BuildConfig.VERSION_NAME)
        connection.useCaches = false
        val code = connection.responseCode
        check(code == 200) { tr(R.string.docklet_github_request_failed_http_try_again, code) }
        return connection.inputStream.use { read(it) }
    } finally {
        connection.disconnect()
    }
}

internal suspend fun checkGitHub(context: Context) = withContext(Dispatchers.IO) {
    val candidates = "-rc" in BuildConfig.VERSION_NAME
    val endpoint = if (candidates) "releases?per_page=30" else "releases/latest"
    fetch("https://api.github.com/repos/$REPO/$endpoint") { input ->
        val raw = input.bufferedReader().use { it.readText() }
        selectRelease(if (candidates) raw else "[$raw]", BuildConfig.VERSION_NAME,
            NativeEngine.AI.installed(context), NativeEngine.VIDEO.installed(context))
    }
}

internal suspend fun copyUpdateAsset(
    input: InputStream, output: OutputStream, asset: UpdateAsset, progress: (Long) -> Unit,
) {
    val buffer = ByteArray(65536)
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        check(total <= asset.size) { tr(R.string.docklet_unexpected_download_file_size) }
        output.write(buffer, 0, n)
        digest.update(buffer, 0, n)
        progress(total)
    }
    check(total == asset.size && digest.digest().joinToString("") { "%02x".format(it) } == asset.sha) {
        tr(R.string.docklet_download_incomplete_or_verification_failed_download)
    }
}

@Suppress("DEPRECATION")
private fun verifyBase(context: Context, file: File, release: AppRelease) {
    val pm = context.packageManager
    val info = pm.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNATURES)
    val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
    check(info != null && info.packageName == context.packageName && info.versionName == release.tag.drop(1) &&
        PackageInfoCompat.getLongVersionCode(info) > PackageInfoCompat.getLongVersionCode(installed) &&
        !info.signatures.isNullOrEmpty() && info.signatures.contentEquals(installed.signatures)) {
        tr(R.string.docklet_package_version_or_signature_mismatch_update)
    }
    if (release.splits.isNotEmpty()) ZipFile(file).use { apk ->
        for ((kind, split) in release.splits) {
            val entry = apk.getEntry("assets/${kind.digest}")
            check(entry != null && entry.size in 64..66 &&
                apk.getInputStream(entry).bufferedReader().use { it.readText().trim() } == split.sha) {
                tr(R.string.docklet_the_new_is_incompatible_with_the, kind.title)
            }
        }
    }
}

// Submit the base and all installed splits together. Never replace an engine installation with a base-only update.
internal suspend fun installRelease(context: Context, release: AppRelease, progress: (Long) -> Unit) =
    withContext(Dispatchers.IO) {
        val url = "https://github.com/$REPO/releases/download/${release.tag}/"
        val base = File.createTempFile("sidekick-update-", ".apk", context.cacheDir)
        try {
            fetch(url + release.base.name) { input ->
                base.outputStream().use { copyUpdateAsset(input, it, release.base, progress) }
            }
            verifyBase(context, base, release)
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            params.setSize(release.bytes)
            val id = installer.createSession(params)
            var committed = false
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0, release.base.size).use { output ->
                        base.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                    var completed = release.base.size
                    for ((kind, engine) in release.splits) {
                        fetch(url + engine.name) { input ->
                            session.openWrite("${kind.split}.apk", 0, engine.size).use { output ->
                                copyUpdateAsset(input, output, engine) { progress(completed + it) }
                                session.fsync(output)
                            }
                        }
                        completed += engine.size
                    }
                    currentCoroutineContext().ensureActive()
                    check(release.matches(context)) { tr(R.string.docklet_engine_status_has_changed_check_for) }
                    val callback = PendingIntent.getBroadcast(context, id,
                        Intent(context, AppUpdateReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    withContext(Dispatchers.Main.immediate) {
                        AppUpdates.awaitInstallation(id)
                        session.commit(callback.intentSender)
                        committed = true
                    }
                }
            } finally {
                if (!committed) runCatching { installer.abandonSession(id) }
            }
        } finally {
            base.delete()
        }
    }
