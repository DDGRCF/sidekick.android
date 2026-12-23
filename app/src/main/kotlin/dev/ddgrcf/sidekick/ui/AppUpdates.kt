package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import dev.ddgrcf.sidekick.BuildConfig
import kotlinx.coroutines.*

// Process-scoped so a permission round trip, rotation or navigation cannot lose a download.
internal object AppUpdates {
    val enabled = BuildConfig.OFFICIAL && !BuildConfig.DEBUG
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var nextCheck = 0L
    private var download: Job? = null
    var available by mutableStateOf<AppRelease?>(null)
        private set
    var visible by mutableStateOf(false)
    var message by mutableStateOf("")
    var checking by mutableStateOf(false)
        private set
    var downloading by mutableStateOf(false)
        private set
    var bytes by mutableLongStateOf(0L)
        private set
    var session by mutableStateOf<Int?>(null)
        private set
    var confirmation by mutableStateOf<Intent?>(null)
        private set

    fun check(context: Context, manual: Boolean = false) {
        if (!enabled || checking || downloading || session != null) return
        val now = SystemClock.elapsedRealtime()
        if (!manual && now < nextCheck) return
        val app = context.applicationContext
        checking = true
        message = ""
        scope.launch {
            try {
                available = checkGitHub(app)
                nextCheck = now + 6 * 3600_000L
                if (available == null) message = tr(R.string.docklet_already_up_to_date)
            } catch (e: Exception) {
                nextCheck = now + 5 * 60_000L
                message = if (e is IllegalStateException) e.message.orEmpty() else tr(R.string.docklet_could_not_check_for_updates_check)
            } finally {
                checking = false
            }
        }
    }

    fun start(context: Context) {
        val release = available ?: return
        if (!enabled || downloading || checking || session != null) return
        if (!release.matches(context)) {
            check(context, manual = true)
            return
        }
        message = ""
        bytes = 0
        downloading = true
        val app = context.applicationContext
        download = scope.launch {
            try {
                installRelease(app, release) { bytes = it }
            } catch (e: CancellationException) {
                if (session == null) message = tr(R.string.docklet_download_cancelled)
                throw e
            } catch (e: Exception) {
                finish(if (e is IllegalStateException) e.message.orEmpty() else tr(R.string.docklet_update_failed_check_your_connection_storage))
            } finally {
                downloading = false
            }
        }
    }

    fun awaitInstallation(id: Int) {
        session = id
        message = tr(R.string.docklet_verified_waiting_for_system_confirmation)
        scope.launch {
            delay(30_000)
            if (session == id && confirmation == null) message = tr(R.string.docklet_system_has_not_responded_cancel_and)
        }
    }

    fun result(id: Int, code: Int, intent: Intent?) {
        if (session != id) return
        when (code) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (intent == null) return finish(tr(R.string.docklet_system_confirmation_window_missing_try_again))
                confirmation = intent
                message = tr(R.string.docklet_confirm_the_update_in_the_system)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                available = null
                finish(tr(R.string.docklet_update_complete_reopen_the_app))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> finish(tr(R.string.docklet_installation_cancelled))
            else -> finish(tr(R.string.docklet_system_installation_failed_error_try_again, code))
        }
    }

    private fun finish(text: String) {
        session = null
        confirmation = null
        message = text
    }

    fun cancel(context: Context) {
        val id = session
        if (id == null) download?.cancel()
        else {
            runCatching { context.packageManager.packageInstaller.abandonSession(id) }
            finish(tr(R.string.docklet_installation_cancelled))
        }
    }
}

class AppUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppUpdates.result(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1),
            intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java))
    }
}

@Composable
internal fun AppUpdateHomeBanner(release: AppRelease, onOpen: () -> Unit) {
    Surface(onClick = onOpen, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.SystemUpdate, null)
            Text(tr(R.string.docklet_new_version_available, release.tag), Modifier.weight(1f))
            Text(tr(R.string.docklet_update), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun AppUpdateSettings() {
    val context = LocalContext.current
    SettingsSectionTitle(title = tr(R.string.docklet_app_update))
    SettingsGroupCard {
        SettingsNavigationRow(
            icon = Icons.Rounded.SystemUpdate, title = tr(R.string.docklet_check_for_updates),
            subtitle = tr(R.string.docklet_current_github_releases, BuildConfig.VERSION_NAME),
            trailingBadge = AppUpdates.available?.tag,
            onClick = { AppUpdates.visible = true; AppUpdates.check(context, manual = true) },
        )
    }
}

@Composable
internal fun AppUpdateDialog() {
    val updates = AppUpdates
    if (!updates.visible) return
    val activity = LocalActivity.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (activity.packageManager.canRequestPackageInstalls()) updates.start(activity)
        else updates.message = tr(R.string.docklet_allow_docklet_to_install_apps_to)
    }
    fun install() {
        if (activity.packageManager.canRequestPackageInstalls()) updates.start(activity)
        else runCatching {
            permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
        }.onFailure { updates.message = tr(R.string.docklet_allow_docklet_to_install_unknown_apps) }
    }
    val pending = updates.confirmation
    fun confirm() {
        if (pending != null && updates.confirmation === pending) {
            runCatching { activity.startActivity(pending) }.onFailure { updates.message = tr(R.string.docklet_could_not_open_installation_confirmation_try) }
        }
    }
    LaunchedEffect(pending) {
        if (pending != null) lifecycle.withResumed { confirm() }
    }
    val release = updates.available
    val busy = updates.downloading || updates.session != null
    AlertDialog(
        onDismissRequest = { if (!busy) updates.visible = false },
        title = { Text(if (release == null) tr(R.string.docklet_app_update) else tr(R.string.docklet_update_to, release.tag)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(R.string.docklet_current_version_github, BuildConfig.VERSION_NAME))
                if (release != null) {
                    Text(if (release.splits.isEmpty()) tr(R.string.docklet_update_app_only, humanSize(release.bytes))
                        else tr(R.string.docklet_update_app_and, release.splits.keys.joinToString("、") { it.title }, humanSize(release.bytes)))
                    if (updates.downloading) {
                        TransferProgressDetail(updates.bytes, release.bytes)
                    }
                }
                if (updates.checking) Text(tr(R.string.docklet_checking_for_updates))
                else if (updates.message.isNotBlank()) Text(updates.message)
            }
        },
        confirmButton = {
            when {
                pending != null -> SettingsButton(SettingsAction.Primary, onClick = ::confirm) { Text(tr(R.string.docklet_open_installation_confirmation)) }
                !busy && !updates.checking && release != null -> SettingsButton(SettingsAction.Primary, onClick = ::install) { Text(tr(R.string.docklet_download_and_update)) }
                !busy && !updates.checking -> SettingsButton(SettingsAction.Secondary, onClick = { updates.check(activity, true) }) { Text(tr(R.string.docklet_check_again)) }
            }
        },
        dismissButton = {
            SettingsButton(SettingsAction.Quiet, onClick = { if (busy) updates.cancel(activity) else updates.visible = false }) {
                Text(if (busy) tr(R.string.docklet_cancel) else tr(R.string.docklet_close))
            }
        },
    )
}
