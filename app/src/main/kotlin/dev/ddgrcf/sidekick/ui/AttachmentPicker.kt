package dev.ddgrcf.sidekick.ui

import android.content.Context
import android.content.Intent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import dev.ddgrcf.sidekick.vm.MediaKind

internal val MediaKind.pickerMime: String
    get() = when (this) {
        MediaKind.IMAGE -> "image/*"
        MediaKind.VIDEO -> "video/*"
        MediaKind.AUDIO -> "audio/*"
        MediaKind.FILE -> "*/*"
    }

internal fun documentPickerIntent(kind: MediaKind) =
    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
        .setType(kind.pickerMime).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

// Prepare on the IO dispatcher when the attachment menu opens. On older devices
// AndroidX may need to resolve a backported picker through PackageManager.
internal fun visualPickerIntent(context: Context, kind: MediaKind): Intent {
    val type = when (kind) {
        MediaKind.IMAGE -> ActivityResultContracts.PickVisualMedia.ImageOnly
        MediaKind.VIDEO -> ActivityResultContracts.PickVisualMedia.VideoOnly
        else -> return documentPickerIntent(kind)
    }
    return try {
        ActivityResultContracts.PickMultipleVisualMedia().createIntent(context, PickVisualMediaRequest(type))
    } catch (_: RuntimeException) {
        documentPickerIntent(kind)
    }
}
