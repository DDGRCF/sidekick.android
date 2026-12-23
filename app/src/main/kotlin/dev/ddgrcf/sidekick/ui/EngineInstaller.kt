package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import dev.ddgrcf.sidekick.BuildConfig
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

internal enum class NativeEngine(val split: String, val file: String, val digest: String, private val titleId: Int) {
    AI("config.litert", "sidekick-engine.apk", "engine.sha256", R.string.docklet_local_inference_engine),
    VIDEO("config.webrtc", "sidekick-video.apk", "video.sha256", R.string.docklet_screen_preview_engine);

    val title: String get() = tr(titleId)


    fun installed(context: Context) = context.applicationInfo.splitNames?.contains(split) == true
}

private const val SIZE_LIMIT = 32L * 1024 * 1024

internal suspend fun copyEngine(input: InputStream, output: OutputStream, expected: String, progress: (Long) -> Unit) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        require(total <= SIZE_LIMIT) { tr(R.string.docklet_file_exceeds_engine_size_limit) }
        output.write(buffer, 0, n)
        digest.update(buffer, 0, n)
        progress(total)
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    require(total > 0 && actual == expected) { tr(R.string.docklet_engine_does_not_match_this_app) }
}

private suspend fun installEngine(context: Context, engine: NativeEngine, uri: Uri?, progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
    require(uri == null || engine == NativeEngine.VIDEO) { tr(R.string.docklet_the_local_inference_engine_only_supports) }
    val log = EngineLog(context)
    log.record(tr(R.string.docklet_reading_built_in_checksum))
    val expected = context.assets.open(engine.digest).bufferedReader().use { it.readText().trim() }
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_INHERIT_EXISTING)
    params.setAppPackageName(context.packageName)
    log.record(tr(R.string.docklet_creating_installation_session))
    val id = installer.createSession(params)
    log.record(tr(R.string.docklet_opening_installation_session, id))
    var committed = false
    try {
        installer.openSession(id).use { session ->
            session.openWrite("${engine.split}.apk", 0, -1).use { output ->
                if (uri != null) {
                    if (uri.scheme != "content") log.record(tr(R.string.docklet_unsupported_file_uri_type))
                    require(uri.scheme == "content") { tr(R.string.docklet_select_the_engine_file_in_the) }
                    log.record(tr(R.string.docklet_opening_selected_file))
                    val descriptor = checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r"))
                    descriptor.use { file ->
                        val size = file.length
                        file.createInputStream().use { input ->
                            copyEngine(input, output, expected) { progress(it, size) }
                        }
                    }
                } else {
                    val url = URL("https://github.com/DDGRCF/sidekick.android/releases/download/v${BuildConfig.VERSION_NAME}/${engine.file}")
                    val connection = url.openConnection() as HttpsURLConnection
                    try {
                        connection.connectTimeout = 15000
                        connection.readTimeout = 30000
                        val code = connection.responseCode
                        log.record(tr(R.string.docklet_download_response_http, code))
                        check(code == 200) { tr(R.string.docklet_the_engine_for_this_version_is) }
                        val size = connection.contentLengthLong
                        connection.inputStream.use { input ->
                            copyEngine(input, output, expected) { progress(it, size) }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
                log.record(tr(R.string.docklet_sha_256_verified_writing_engine))
                session.fsync(output)
            }
            currentCoroutineContext().ensureActive()
            // PackageInstaller checks the base package name, version and signing certificate.
            val callback = PendingIntent.getBroadcast(context, id,
                Intent(context, EngineInstallReceiver::class.java).setAction(engine.split), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            // The system may call back before commit returns.
            engineStatus = InstallStatus(id, tr(R.string.docklet_file_verified_waiting_for_system_response), engine = engine)
            log.record(tr(R.string.docklet_submitting_installation_session, id))
            session.commit(callback.intentSender)
            committed = true
        }
    } finally {
        if (!committed) runCatching { installer.abandonSession(id) }
    }
}

internal data class InstallStatus(
    val session: Int,
    val message: String,
    val confirmation: Intent? = null,
    val waiting: Boolean = true,
    val engine: NativeEngine = NativeEngine.AI,
)

// Keep the system intent in memory across activity recreation. Only the foreground
// installer UI should open it, never the background receiver.
internal var engineStatus by mutableStateOf<InstallStatus?>(null)
    private set

class EngineInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val log = EngineLog(context)
        val engine = NativeEngine.entries.firstOrNull { it.split == intent.action } ?: NativeEngine.AI
        val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        log.record(tr(R.string.docklet_system_installation_callback_status, id, code))
        if (id < 0 || engineStatus?.session?.let { it != id } == true) return
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            if (confirmation != null) {
                engineStatus = InstallStatus(id, tr(R.string.docklet_confirm_installation_in_the_system_dialog), confirmation, engine = engine)
                return
            }
        }
        val message = when (code) {
            PackageInstaller.STATUS_SUCCESS -> tr(R.string.docklet_installed_reopen_the_app, engine.title)
            PackageInstaller.STATUS_FAILURE_ABORTED -> tr(R.string.docklet_engine_installation_cancelled)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> tr(R.string.docklet_system_blocked_installation_check_docklet_s)
            PackageInstaller.STATUS_FAILURE_STORAGE -> tr(R.string.docklet_not_enough_storage_free_up_space)
            PackageInstaller.STATUS_FAILURE_INVALID, PackageInstaller.STATUS_FAILURE_CONFLICT ->
                tr(R.string.docklet_system_rejected_the_engine_package_check, code)
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> tr(R.string.docklet_this_device_is_incompatible_with_the)
            PackageInstaller.STATUS_PENDING_USER_ACTION -> tr(R.string.docklet_system_did_not_return_an_installation)
            else -> tr(R.string.docklet_engine_installation_failed_error_try_again, code)
        }
        log.record(message)
        engineStatus = InstallStatus(id, message, waiting = false, engine = engine)
    }
}

@Composable
internal fun EngineInstaller(engine: NativeEngine = NativeEngine.AI) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var hint by rememberSaveable { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var bytes by remember { mutableLongStateOf(0L) }
    var total by remember { mutableLongStateOf(0L) }
    var pendingImport by rememberSaveable { mutableStateOf(false) }
    val status = engineStatus?.takeIf { it.engine == engine }
    val log = remember(context) { EngineLog(context) }
    var picking by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        if (picking) log.record(tr(R.string.docklet_page_resumed_file_selection_callback_not))
        onPauseOrDispose { if (picking) log.record(tr(R.string.docklet_page_paused_during_file_selection)) }
    }
    DisposableEffect(Unit) {
        onDispose { if (picking) log.record(tr(R.string.docklet_import_page_destroyed_while_waiting_for)) }
    }
    fun start(uri: Uri?) {
        if (job != null) {
            log.record(tr(R.string.docklet_task_already_in_progress_ignoring_duplicate))
            return
        }
        bytes = 0
        total = 0
        hint = if (uri == null) tr(R.string.docklet_downloading_engine) else tr(R.string.docklet_reading_and_verifying_engine)
        job = scope.launch {
            try {
                var next = 1L
                installEngine(context.applicationContext, engine, uri) { it, size ->
                    total = size
                    bytes = it
                    if (it >= next) {
                        log.record(tr(R.string.docklet_read_bytes, it))
                        next = (it / 4194304 + 1) * 4194304
                    }
                }
                hint = ""
            } catch (cancelled: CancellationException) {
                log.record(tr(R.string.docklet_reading_cancelled_after_bytes, bytes))
                hint = tr(R.string.docklet_operation_cancelled)
                throw cancelled
            } catch (e: Exception) {
                log.failure(tr(R.string.docklet_installation_failed_after_reading_bytes, bytes), e)
                engineStatus = null
                hint = when (e) {
                    is SecurityException -> tr(R.string.docklet_permission_denied_check_file_access_and)
                    is IllegalArgumentException, is IllegalStateException -> e.message ?: tr(R.string.docklet_could_not_install_engine_try_again)
                    else -> tr(R.string.docklet_could_not_read_engine_check_network)
                }
            } finally {
                job = null
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        picking = false
        log.record(if (uri == null) tr(R.string.docklet_file_selection_callback_was_empty_or) else tr(R.string.docklet_file_selection_callback_received))
        if (uri != null) start(uri) else hint = tr(R.string.docklet_no_engine_file_selected)
    }
    fun proceed(import: Boolean) {
        if (!import || engine != NativeEngine.VIDEO) return start(null)
        hint = tr(R.string.docklet_select_the_engine_file_matching_the)
        picking = true
        log.record(tr(R.string.docklet_requesting_system_file_picker))
        runCatching { picker.launch(arrayOf("*/*")) }
            .onFailure {
                picking = false
                log.failure(tr(R.string.docklet_failed_to_open_file_picker), it)
                hint = tr(R.string.docklet_could_not_open_system_file_picker)
            }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val allowed = context.packageManager.canRequestPackageInstalls()
        log.record(if (allowed) tr(R.string.docklet_returned_from_settings_installation_allowed) else tr(R.string.docklet_returned_from_settings_installation_not_allowed))
        if (allowed) proceed(pendingImport)
        else hint = tr(R.string.docklet_installation_permission_not_granted_allow_docklet)
    }
    fun request(import: Boolean) {
        if (engineStatus?.waiting == true) {
            hint = tr(R.string.docklet_finish_the_current_engine_installation_first)
            return
        }
        engineStatus = null
        log.record(if (import) tr(R.string.docklet_starting_manual_import) else tr(R.string.docklet_starting_online_download))
        if (context.packageManager.canRequestPackageInstalls()) return proceed(import)
        log.record(tr(R.string.docklet_requesting_installation_permission))
        pendingImport = import
        hint = tr(R.string.docklet_allow_docklet_to_install_unknown_apps_2)
        runCatching {
            permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }.onFailure { log.failure(tr(R.string.docklet_failed_to_open_permission_settings), it)
            hint = tr(R.string.docklet_could_not_open_permission_settings_allow) }
    }

    var opened by rememberSaveable { mutableIntStateOf(-1) }
    fun confirm(current: InstallStatus) {
        val intent = current.confirmation ?: return
        if (engineStatus !== current) return
        opened = current.session
        log.record(tr(R.string.docklet_open_system_installation_confirmation))
        runCatching { checkNotNull(activity).startActivity(intent) }.onFailure {
            log.failure(tr(R.string.docklet_failed_to_open_confirmation), it)
            engineStatus = current.copy(message = tr(R.string.docklet_unable_to_open_the_system_installer), waiting = false)
        }
    }
    LaunchedEffect(status) {
        if (status == null || !status.waiting) return@LaunchedEffect
        if (status.confirmation != null) {
            lifecycle.withResumed { if (opened != status.session) confirm(status) }
        } else {
            delay(30_000)
            if (engineStatus === status) {
                log.record(tr(R.string.docklet_timed_out_waiting_for_the_system))
                engineStatus = status.copy(message = tr(R.string.docklet_the_system_has_not_responded_check), waiting = false)
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(engine.title, style = MaterialTheme.typography.titleMedium)
        Text(if (engine == NativeEngine.VIDEO) tr(R.string.docklet_first_use_requires_a_download_of)
            else tr(R.string.docklet_required_only_for_on_device_summaries),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val message = status?.message ?: hint
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
        when {
            status?.confirmation != null -> Row(horizontalArrangement = Arrangement.spacedBy(SettingsTokens.ActionRowSpacing)) {
                SettingsButton(SettingsAction.Primary, onClick = { confirm(status) }) { Text(tr(R.string.docklet_open_installation_confirmation)) }
                SettingsButton(SettingsAction.Quiet, onClick = {
                    log.record(tr(R.string.docklet_installation_cancelled_manually))
                    runCatching { context.packageManager.packageInstaller.abandonSession(status.session) }
                    engineStatus = null
                    hint = tr(R.string.docklet_operation_cancelled)
                }) { Text(tr(R.string.docklet_cancel)) }
            }
            status?.waiting == true -> LinearProgressIndicator(Modifier.fillMaxWidth())
            job != null -> {
                TransferProgressDetail(bytes, total)
                SettingsButton(SettingsAction.Quiet, onClick = { job?.cancel() }) { Text(tr(R.string.docklet_cancel)) }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsButton(SettingsAction.Primary, onClick = { request(false) }) { Text(tr(R.string.docklet_download_and_install)) }
                if (engine == NativeEngine.VIDEO) {
                    SettingsButton(SettingsAction.Secondary, onClick = { request(true) }) { Text(tr(R.string.docklet_import_engine)) }
                }
            }
        }
    }
}
