package dev.ddgrcf.sidekick.data

import android.os.SystemClock
import okio.ByteString

/** 只属于群草稿中的一项。每次复用前先核对本次读到的文件摘要。 */
internal class GroupUploadReceipt(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private data class Entry(
        val bridge: String, val group: String, val digest: ByteString, val id: String, val savedAt: Long,
    )

    private var entry: Entry? = null

    // Bridge 暂存十分钟。给最后一块的往返和提交留出一分钟，复用不续期。
    val valid: Boolean get() = entry?.let { now() - it.savedAt in 0L until 9 * 60_000L } == true

    fun find(bridge: String, group: String, digest: ByteString): String? =
        entry?.takeIf { it.bridge == bridge && it.group == group && it.digest == digest && valid }?.id

    fun save(bridge: String, group: String, digest: ByteString, id: String) {
        entry = Entry(bridge, group, digest, id, now())
    }
}
