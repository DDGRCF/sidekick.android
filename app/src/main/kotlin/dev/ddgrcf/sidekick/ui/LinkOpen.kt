package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.staticCompositionLocalOf
import dev.ddgrcf.sidekick.data.UiPart
import java.net.URI

/**
 * Schemes an agent-written link is allowed to hand to another app.
 *
 * Everything else is dropped on purpose. Compose's default `UriHandler` turns any click target
 * into `Intent(ACTION_VIEW, Uri.parse(url))`, so a `file:///…` link in prose (agents write them all
 * the time when they mention a build artifact) crashed the app with `FileUriExposedException`, and
 * `javascript:` / `intent:` / `data:` targets would be handed to whatever app claims them. A
 * workspace file is not a system intent — it goes back through the bridge's read-only file viewer.
 */
private val EXTERNAL_LINK_SCHEMES = setOf("http", "https", "mailto", "tel")

/** Lowercased scheme of [rawUrl], or `null` when the link is relative / has no scheme. */
internal fun linkScheme(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    val colon = trimmed.indexOf(':')
    if (colon <= 0) return null
    val scheme = trimmed.substring(0, colon)
    // `C:\path` and `foo/bar:baz` are not schemes; no real scheme is a single letter.
    if (scheme.length < 2) return null
    if (!scheme.first().isLetter()) return null
    if (scheme.any { !(it.isLetterOrDigit() || it == '+' || it == '-' || it == '.') }) return null
    return scheme.lowercase()
}

internal fun isExternalLinkScheme(scheme: String?): Boolean = scheme in EXTERNAL_LINK_SCHEMES

/**
 * Absolute path behind a `file://` link. Percent-escapes are decoded so a file called
 * `build log.txt` resolves; a raw (unparseable) URL is used as-is.
 */
internal fun fileLinkPath(rawUrl: String): String {
    val fromUri = runCatching { URI(rawUrl.trim()).path }.getOrNull()
    if (!fromUri.isNullOrBlank()) return fromUri
    val rest = rawUrl.trim().removePrefix("file://")
    return if (rest.startsWith("/")) rest else "/$rest"
}

/**
 * Path of [rawUrl] relative to the session workspace root, or `null` when it points outside it.
 * The bridge reads files by workspace-relative path, so this is what makes a `file://` link
 * openable on the phone at all.
 */
internal fun workspaceRelativeLinkPath(rawUrl: String, workspaceCwd: String): String? {
    return (classifyPath(fileLinkPath(rawUrl), workspaceCwd) as? LinkKind.WorkspaceFile)?.relPath
}

internal fun toastShort(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

/** Classification of a prose link, decided at render time so dead ends never become links. */
internal sealed interface LinkKind {
    data object Web : LinkKind
    data class WorkspaceFile(val relPath: String) : LinkKind
    data class AbsoluteFile(val absPath: String) : LinkKind
    data object UnresolvableLocal : LinkKind
    data class InternalMedia(val mediaId: String) : LinkKind
    data object Other : LinkKind
}

internal fun classifyLink(rawUrl: String, workspaceCwd: String): LinkKind {
    val url = rawUrl.trim()
    if (url.isEmpty()) return LinkKind.Other
    return when (linkScheme(url)) {
        "sidekick-media" -> {
            val id = url.removePrefix("sidekick-media://").substringBefore('/').trim()
            if (id.isEmpty()) LinkKind.Other else LinkKind.InternalMedia(id)
        }
        "http", "https", "mailto", "tel" -> LinkKind.Web
        "file" -> classifyPath(fileLinkPath(url), workspaceCwd)
        null -> {
            val decoded = runCatching { URI(url).path }.getOrNull() ?: url
            when {
                url.startsWith("//") && !url.startsWith("///") -> LinkKind.Web
                url.startsWith("www.", ignoreCase = true) -> LinkKind.Web
                decoded.startsWith("/") -> classifyPath(decoded, workspaceCwd)
                '\\' in decoded || ':' in decoded.substringBefore('/') ||
                    decoded.split('/').any { it == ".." } -> LinkKind.UnresolvableLocal
                decoded.isBlank() || decoded == "." -> LinkKind.Other
                else -> LinkKind.WorkspaceFile(decoded.removePrefix("./"))
            }
        }
        else -> LinkKind.Other
    }
}

private fun classifyPath(path: String, workspaceCwd: String): LinkKind {
    val root = workspaceCwd.trim().trimEnd('/')
    return when {
        path.isBlank() -> LinkKind.UnresolvableLocal
        root.isNotEmpty() && path == root -> LinkKind.WorkspaceFile("")
        root.isNotEmpty() && path.startsWith("$root/") -> LinkKind.WorkspaceFile(path.removePrefix("$root/"))
        else -> LinkKind.AbsoluteFile(path)
    }
}

/** Canonical key for comparing a link target with a file the turn already renders. */
internal fun normalizeMediaKey(raw: String): String =
    fileLinkPath(raw).replace('\\', '/').trim().trimEnd('/')

internal fun pathBasename(path: String): String =
    path.replace('\\', '/').trimEnd('/').substringAfterLast('/')

/**
 * basename -> mediaId for the turn's media parts whose name is unique within the turn.
 * Same-named parts are excluded: guessing which file a path means would misroute the jump.
 */
internal fun mediaLinkTargetsFor(mediaParts: List<UiPart.Media>): Map<String, String> {
    val targets = mutableMapOf<String, String>()
    // Full bridge paths match prose links exactly, even when basenames collide.
    for (part in mediaParts) {
        val full = part.path.trim()
        if (full.isNotBlank()) targets[normalizeMediaKey(full)] = part.mediaId
    }
    // Basename fallback only for names unique across the conversation.
    for ((name, parts) in mediaParts.groupBy { it.name }) {
        if (name.isNotBlank() && parts.size == 1 && name !in targets) {
            targets[name] = parts.single().mediaId
        }
    }
    return targets
}

/**
 * Opens a link found in agent prose: workspace files through the bridge file viewer, http(s) and
 * mail/tel through another app, `sidekick-media://` through [onOpenMediaLink], nothing else.
 */
internal class MarkdownLinkHandler(
    private val onNotice: ((String) -> Unit)? = null,
    private val workspaceCwd: String = "",
    private val onOpenWorkspaceFile: ((relPath: String) -> Unit)? = null,
    private val onOpenMediaLink: ((mediaId: String) -> Unit)? = null,
) {
    private fun notifyUser(context: Context, text: String) = onNotice?.invoke(text) ?: toastShort(context, text)

    fun open(context: Context, rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isEmpty()) return
        when (val target = classifyLink(url, workspaceCwd)) {
            is LinkKind.InternalMedia -> onOpenMediaLink?.invoke(target.mediaId)
                ?: notifyUser(context, tr(R.string.docklet_unable_to_locate_this_file))
            is LinkKind.WorkspaceFile -> openWorkspaceFile(context, target.relPath)
            is LinkKind.AbsoluteFile -> openWorkspaceFile(context, target.absPath)
            LinkKind.Web -> openExternal(context, when {
                url.startsWith("//") -> "https:$url"
                linkScheme(url) == null -> "https://$url"
                else -> url
            })
            LinkKind.UnresolvableLocal -> notifyUser(context, tr(R.string.docklet_unable_to_locate_workspace_file))
            LinkKind.Other -> notifyUser(context, tr(R.string.docklet_unable_to_open_this_link_on))
        }
    }

    private fun openWorkspaceFile(context: Context, path: String) {
        when {
            path.isEmpty() || path.endsWith('/') -> notifyUser(context, tr(R.string.docklet_this_is_a_workspace_directory_browse))
            onOpenWorkspaceFile == null -> notifyUser(context, tr(R.string.docklet_open_workspace_files_in_a_session))
            else -> onOpenWorkspaceFile(path)
        }
    }

    private fun openExternal(context: Context, url: String) {
        openWithFallback(context, Uri.parse(url))?.let { notifyUser(context, it) }
    }
}

/** 精确匹配优先。找不到处理程序时，只有用户选择后才向第三方交付内容。 */
internal fun openWithFallback(context: Context, uri: Uri, mime: String? = null, chooseApp: Boolean = false): String? {
    val file = uri.scheme == "content"
    if (!file && !isExternalLinkScheme(uri.scheme?.lowercase())) return tr(R.string.docklet_unsupported_link)
    val view = Intent(Intent.ACTION_VIEW, uri)
    if (file) {
        view.setDataAndType(uri, mime?.takeIf { it.isNotBlank() } ?: "*/*")
        view.clipData = ClipData.newRawUri(null, uri)
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val apk = mime == APK_MIME_TYPE
    val generic = file && (view.type == "*/*" || view.type == "application/octet-stream")
    try {
        val showChooser = chooseApp && file && !apk
        if (!generic && !showChooser) {
            try {
                context.startActivity(view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return null
            } catch (_: ActivityNotFoundException) {
                if (apk) return tr(R.string.docklet_system_installer_not_found)
            }
        }

        val share = Intent(Intent.ACTION_SEND)
        val fallback = when {
            file -> {
                share.type = view.type
                share.putExtra(Intent.EXTRA_STREAM, uri)
                share.clipData = view.clipData
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // 分享和打开都只授予本次选择的应用对这一个文件的读取权。
                if (showChooser && !generic) view else Intent(view).setDataAndType(uri, "*/*")
            }
            uri.scheme.equals("tel", true) -> Intent(Intent.ACTION_DIAL, uri)
            uri.scheme.equals("mailto", true) -> Intent(Intent.ACTION_SENDTO, uri)
            else -> {
                share.setType("text/plain").putExtra(Intent.EXTRA_TEXT, uri.toString())
                view
            }
        }
        val chooser = Intent.createChooser(fallback, tr(R.string.docklet_open_with)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (share.type != null) {
            val alternatives = if (showChooser && !generic) {
                arrayOf(Intent(view).setDataAndType(uri, "*/*"), share)
            } else arrayOf(share)
            chooser.putExtra(Intent.EXTRA_ALTERNATE_INTENTS, alternatives)
        }
        context.startActivity(chooser)
        return null
    } catch (_: ActivityNotFoundException) {
        return if (file) tr(R.string.docklet_no_app_can_open_this_file) else tr(R.string.docklet_no_app_can_handle_this_link)
    } catch (_: SecurityException) {
        return if (apk) tr(R.string.docklet_the_system_refused_to_open_the) else tr(R.string.docklet_access_denied)
    } catch (_: RuntimeException) {
        return if (file) tr(R.string.docklet_unable_to_open_file) else tr(R.string.docklet_unable_to_open_link)
    }
}

/** The handler used by [MarkdownContent] unless a screen provides a workspace-aware one. */
internal val DefaultMarkdownLinkHandler = MarkdownLinkHandler()

internal val LocalMarkdownLinkHandler = staticCompositionLocalOf<MarkdownLinkHandler?> { null }
