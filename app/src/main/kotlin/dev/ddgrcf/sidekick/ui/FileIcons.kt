package dev.ddgrcf.sidekick.ui

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** VS Code file icon themes match exact names before the longest compound extension. */
internal class FileIconTheme(assets: AssetManager) {
    private val rules = mutableMapOf<String, String>()
    private val images = mutableMapOf<String, ByteArray>()
    private val cache = LruCache<String, ImageBitmap>(96)

    init {
        ZipInputStream(assets.open("file-icons.zip").buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == "rules") {
                    zip.readBytes().decodeToString().lineSequence().forEach { line ->
                        val (kind, name, icon) = line.split('\t')
                        rules["$kind/$name"] = icon
                    }
                } else {
                    images[entry.name.removeSuffix(".png")] = zip.readBytes()
                }
            }
        }
    }

    fun resolve(name: String, folder: Boolean, expanded: Boolean, dark: Boolean): String? {
        val lower = name.lowercase()
        fun find(kind: String, value: String): String? {
            val key = "$kind/$value"
            return (if (!dark) rules["light.$key"] else null) ?: rules[key]
        }
        if (folder) {
            if (expanded) find("folderNamesExpanded", lower)?.let { return it }
            return find("folderNames", lower)
        }
        find("fileNames", lower)?.let { return it }
        var dot = lower.indexOf('.', (lower.length - 80).coerceAtLeast(0))
        while (dot >= 0) {
            find("fileExtensions", lower.substring(dot + 1))?.let { return it }
            dot = lower.indexOf('.', dot + 1)
        }
        return null
    }

    fun bitmap(id: String): ImageBitmap? = cache.get(id) ?: images[id]?.let { bytes ->
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()?.also { cache.put(id, it) }
    }
}

private object BuiltInIcons {
    @Volatile private var theme: FileIconTheme? = null
    fun get(assets: AssetManager) = theme ?: synchronized(this) {
        theme ?: FileIconTheme(assets).also { theme = it }
    }
}

@Composable
internal fun FileTypeIcon(
    name: String,
    fallback: ImageVector,
    folder: Boolean = false,
    expanded: Boolean = false,
    highlighted: Boolean = false,
    size: Dp = 22.dp,
) {
    val assets = LocalContext.current.assets
    val dark = SidekickThemeExtras.colors.isDark
    val bitmap by produceState<ImageBitmap?>(null, name, folder, expanded, dark) {
        value = withContext(Dispatchers.IO) {
            val theme = BuiltInIcons.get(assets)
            theme.resolve(name, folder, expanded, dark)?.let(theme::bitmap)
        }
    }
    val image = bitmap
    if (image != null) Image(image, null, Modifier.size(size))
    else Icon(fallback, null, Modifier.size(size),
        tint = if (highlighted || folder) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
}
