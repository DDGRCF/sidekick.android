package dev.ddgrcf.sidekick

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.ui.ChatFileSource
import dev.ddgrcf.sidekick.ui.DiscoveredChatFile
import dev.ddgrcf.sidekick.ui.documentPickerIntent
import dev.ddgrcf.sidekick.ui.scanSafTree
import dev.ddgrcf.sidekick.ui.visualPickerIntent
import dev.ddgrcf.sidekick.vm.MediaKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
class AttachmentPickerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(sdk = [27])
    fun multipleDocumentsFallbackFiltersEachKind() {
        for ((kind, mime) in MediaKind.entries.zip(listOf("image/*", "video/*", "audio/*", "*/*"))) {
            val intent = documentPickerIntent(kind)
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
            assertEquals(mime, intent.type)
            assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
        }
    }

    @Test
    fun preparedMediaIntentsUseSystemPhotoPicker() {
        listOf(MediaKind.IMAGE, MediaKind.VIDEO).forEach { kind ->
            val intent = visualPickerIntent(context, kind)
            assertEquals("android.provider.action.PICK_IMAGES", intent.action)
            assertEquals(if (kind == MediaKind.IMAGE) "image/*" else "video/*", intent.type)
        }
    }

    @Test
    fun readsMetadataOncePerDirectoryAndPublishesRootFirst() = runBlocking {
        var queries = 0
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri): String? = error("unexpected per-file query")
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, where: String?, args: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?) = 0
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                args: Array<out String>?, sort: String?): MatrixCursor {
                queries++
                val parent = DocumentsContract.getDocumentId(uri)
                return MatrixCursor(projection!!).apply {
                    if (parent == "primary:Download") {
                        addRow(arrayOf<Any>("primary:Download/WeiXin", "WeiXin", Document.MIME_TYPE_DIR, 0, 0))
                        repeat(100) { addRow(arrayOf<Any>("$parent/$it", "$it.pdf", "application/pdf", 12, it)) }
                        addRow(arrayOf<Any>("$parent/large", "large.zip", "application/zip", 5000, 0))
                    } else {
                        addRow(arrayOf<Any>("$parent/photo", "photo.png", "image/png", 120, 3))
                    }
                }
            }
        }
        ShadowContentResolver.registerProviderInternal("test.grant", provider)
        val tree = DocumentsContract.buildTreeDocumentUri("test.grant", "primary:Download")
        val rows = linkedMapOf<String, DiscoveredChatFile>()
        val sizes = mutableListOf<Int>()
        scanSafTree(context, tree, 1024, rows) { sizes.add(rows.size) }
        assertEquals(2, queries)
        assertEquals(listOf(100, 101), sizes)
        assertEquals(ChatFileSource.WECHAT, rows.values.last().source)
        assertEquals(MediaKind.IMAGE, rows.values.last().kind)
    }
}
