package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val CLIP_HINTS = "clipboard"
private const val SCREENSHOT_HINTS = "screenshots"
private const val OFFERED_SHOTS = "screenshot_offer_shown"
private const val RECENT_MS = 90_000L
private const val SHOW_MS = 12_000L
private fun Context.pastePrefs() = getSharedPreferences("paste_suggestions", Context.MODE_PRIVATE)

private fun imagePermissions() = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun Context.canSeeImages() = imagePermissions().any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

@Composable
internal fun PasteSuggestionSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.pastePrefs() }
    var clips by remember { mutableStateOf(prefs.getBoolean(CLIP_HINTS, true)) }
    var shots by remember { mutableStateOf(prefs.getBoolean(SCREENSHOT_HINTS, false)) }
    val state by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var access by remember(state) { mutableStateOf(context.canSeeImages()) }
    var denied by remember { mutableStateOf(false) }
    fun setShots(enabled: Boolean) {
        shots = enabled
        prefs.edit().putBoolean(SCREENSHOT_HINTS, enabled).apply()
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = context.canSeeImages()
        denied = !access
        setShots(access)
    }
    SettingsSwitchRow(
        title = tr(R.string.docklet_paste_suggestions), icon = Icons.Rounded.ContentPaste,
        subtitle = tr(R.string.docklet_suggest_recently_copied_text_or_images),
        checked = clips,
    ) {
        clips = it
        prefs.edit().putBoolean(CLIP_HINTS, it).apply()
    }
    SettingsRowDivider(insetWithIcon = true)
    SettingsSwitchRow(
        title = tr(R.string.docklet_recent_screenshot_suggestions), icon = Icons.Rounded.Image,
        subtitle = when {
            !access && (denied || shots) -> tr(R.string.docklet_photo_permission_required_enable_it_in)
            access && Build.VERSION.SDK_INT >= 34 && context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED ->
                tr(R.string.docklet_only_authorized_images_are_visible_new)
            else -> tr(R.string.docklet_find_screenshots_from_the_last_90)
        },
        checked = shots && access,
    ) { enabled ->
        if (enabled && !context.canSeeImages()) permissions.launch(imagePermissions()) else setShots(enabled)
    }
}

internal enum class PasteKind { TEXT, IMAGE, SCREENSHOT }
internal data class PasteCandidate(val kind: PasteKind, val time: Long, val mediaId: Long = 0L)

internal fun clipCandidate(time: Long, sensitive: Boolean, image: Boolean, text: Boolean): PasteCandidate? = when {
    sensitive || time <= 0L -> null
    image -> PasteCandidate(PasteKind.IMAGE, time)
    text -> PasteCandidate(PasteKind.TEXT, time)
    else -> null
}

internal fun recentPaste(now: Long, dismissed: Long, vararg candidates: PasteCandidate?): PasteCandidate? =
    candidates.filterNotNull().filter { it.time > dismissed && now - it.time in 0L until RECENT_MS }
        .maxByOrNull { it.time }

internal fun TextFieldValue.insertPaste(value: String) = TextFieldValue(
    text.replaceRange(selection.min, selection.max, value), TextRange(selection.min + value.length),
)

internal fun screenshotName(name: String, album: String): Boolean {
    fun matches(raw: String): Boolean {
        val value = raw.trim().replace(Regex("[ _-]+"), "")
        return value.startsWith("screenshot", ignoreCase = true) ||
            value.startsWith("screencapture", ignoreCase = true) ||
            value.startsWith("截屏") || value.startsWith("截图") || value.startsWith("屏幕截图") ||
            value.startsWith("螢幕截圖") || value.startsWith("螢幕快照") || value.startsWith("截圖")
    }
    return matches(name) || matches(album)
}

private fun ClipDescription.candidate() = clipCandidate(
    timestamp,
    extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true,
    hasMimeType("image/*"),
    hasMimeType("text/plain") || hasMimeType("text/html"),
)

private val images get() = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

private fun Context.recentScreenshot(): PasteCandidate? {
    if (!canSeeImages()) return null
    val cutoff = (System.currentTimeMillis() - RECENT_MS) / 1000
    val columns = arrayOf("_id", "date_added", "_display_name", "bucket_display_name")
    contentResolver.query(images, columns, "date_added >= ?", arrayOf(cutoff.toString()), "date_added DESC, _id DESC")
        ?.use { cursor ->
            while (cursor.moveToNext() && cursor.position < 32) {
                if (screenshotName(cursor.getString(2).orEmpty(), cursor.getString(3).orEmpty())) {
                    return PasteCandidate(PasteKind.SCREENSHOT, cursor.getLong(1) * 1000, cursor.getLong(0))
                }
            }
        }
    return null
}

// Across chats remember only the time, never clip content or a photo URI.
private var dismissedThrough = 0L

@Composable
internal fun RecentPasteHint(
    draft: String,
    focused: Boolean,
    onText: (String) -> Unit,
    onImage: (Uri) -> Unit,
    onUnavailable: () -> Unit,
) {
    // 保持权限回调跨越系统对话框造成的窗口失焦。
    val context = LocalContext.current
    val prefs = remember(context) { context.pastePrefs() }
    var offer by remember { mutableStateOf(!prefs.contains(SCREENSHOT_HINTS) && !prefs.contains(OFFERED_SHOTS)) }
    var permissionVersion by remember { mutableIntStateOf(0) }
    fun enableShots() {
        val access = context.canSeeImages()
        prefs.edit().putBoolean(SCREENSHOT_HINTS, access).apply()
        permissionVersion++
        val message = when {
            !access -> tr(R.string.docklet_photo_permission_not_granted_enable_it)
            context.checkSelfPermission(imagePermissions().first()) != PackageManager.PERMISSION_GRANTED ->
                tr(R.string.docklet_only_selected_photos_are_visible_new)
            else -> tr(R.string.docklet_recent_screenshot_suggestions_enabled)
        }
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { enableShots() }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    if (lifecycle != Lifecycle.State.RESUMED || !LocalWindowInfo.current.isWindowFocused) return
    val clipboard = remember(context) {
        if (prefs.getBoolean(CLIP_HINTS, true)) context.getSystemService(ClipboardManager::class.java) else null
    }
    val shots = remember(context, permissionVersion) { prefs.getBoolean(SCREENSHOT_HINTS, false) && context.canSeeImages() }
    if (clipboard == null && !shots && !offer) return

    var version by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf<PasteCandidate?>(null) }
    fun dismiss(candidate: PasteCandidate) {
        dismissedThrough = maxOf(dismissedThrough, candidate.time)
        hint = null
    }
    DisposableEffect(clipboard, shots, context) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { version++ }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { version++ }
        }
        if (clipboard != null) runCatching { clipboard.addPrimaryClipChangedListener(listener) }
        if (shots) runCatching { context.contentResolver.registerContentObserver(images, true, observer) }
        onDispose {
            if (clipboard != null) runCatching { clipboard.removePrimaryClipChangedListener(listener) }
            if (shots) runCatching { context.contentResolver.unregisterContentObserver(observer) }
        }
    }

    val currentDraft by rememberUpdatedState(draft)
    LaunchedEffect(version, focused, shots) {
        if (!focused && draft.isNotBlank()) {
            hint = null
            return@LaunchedEffect
        }
        delay(250)
        val clip = runCatching { clipboard?.primaryClipDescription?.candidate() }.getOrNull()
        val shot = if (shots) withContext(Dispatchers.IO) {
            runCatching { context.recentScreenshot() }.getOrNull()
        } else null
        val candidate = recentPaste(System.currentTimeMillis(), dismissedThrough, clip, shot)
        if (draft != currentDraft && candidate != null) dismiss(candidate) else hint = candidate
    }
    LaunchedEffect(draft) { hint?.let { dismiss(it) } }
    if (hint == null && offer && focused && draft.isBlank() && !shots) {
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(600)
            if (prefs.contains(OFFERED_SHOTS)) return@LaunchedEffect
            visible = true
            prefs.edit().putBoolean(OFFERED_SHOTS, true).apply()
        }
        if (visible) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tr(R.string.docklet_allow_photo_access_to_suggest_recent),
                    modifier = Modifier.weight(1f, fill = false).clickable {
                        offer = false
                        if (context.canSeeImages()) enableShots() else request.launch(imagePermissions())
                    }.padding(horizontal = 10.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )
                IconButton(onClick = { offer = false }) {
                    Icon(Icons.Rounded.Close, tr(R.string.docklet_dismiss_screenshot_suggestion_settings), Modifier.size(16.dp))
                }
            }
        }
    }
    val candidate = hint ?: return
    LaunchedEffect(candidate, focused) {
        delay(minOf(SHOW_MS, candidate.time + RECENT_MS - System.currentTimeMillis()))
        if (focused) dismiss(candidate) else hint = null
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.clickable {
                dismiss(candidate)
                if (candidate.kind == PasteKind.SCREENSHOT) {
                    onImage(ContentUris.withAppendedId(images, candidate.mediaId))
                } else {
                    // Read only on tap. Reject a replaced clip, including a newly sensitive one.
                    val item = runCatching {
                        if (clipboard?.primaryClipDescription?.candidate() != candidate) return@runCatching null
                        clipboard.primaryClip?.takeIf { it.itemCount == 1 && it.description.candidate() == candidate }
                            ?.getItemAt(0)
                    }.getOrNull()
                    val uri = item?.uri
                    val text = item?.text?.toString()
                    when {
                        candidate.kind == PasteKind.IMAGE && uri != null && uri.scheme == "content" -> onImage(uri)
                        candidate.kind == PasteKind.TEXT && !text.isNullOrBlank() -> onText(text)
                        else -> onUnavailable()
                    }
                }
            }.heightIn(min = 44.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val color = MaterialTheme.colorScheme.secondary
            Icon(if (candidate.kind == PasteKind.TEXT) Icons.Rounded.ContentPaste else Icons.Rounded.Image,
                null, Modifier.size(16.dp), tint = color)
            Text(when (candidate.kind) {
                PasteKind.TEXT -> tr(R.string.docklet_text_recently_copied_tap_to_paste)
                PasteKind.IMAGE -> tr(R.string.docklet_image_recently_copied_tap_to_add)
                PasteKind.SCREENSHOT -> tr(R.string.docklet_screenshot_taken_tap_to_add)
            }, style = MaterialTheme.typography.labelLarge, color = color)
        }
        IconButton(onClick = { dismiss(candidate) }) {
            Icon(Icons.Rounded.Close, tr(R.string.docklet_dismiss_this_suggestion), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
