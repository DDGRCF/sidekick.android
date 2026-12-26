package dev.ddgrcf.sidekick.groups

import androidx.compose.runtime.Composable
import dev.ddgrcf.sidekick.proto.v1.MediaPart

/** 宿主提供与单聊共用的附件控件及传输。群聊模块只接触草稿编号和群内回执。 */
interface GroupAttachments {
    val draftKeys: List<String>
    val selecting: Boolean
    @Composable fun Picker(enabled: Boolean)
    @Composable fun Draft(enabled: Boolean)
    @Composable fun Message(part: MediaPart)
    suspend fun upload(): List<String>
    /** 暂存已失效或已被提交，草稿仍可编辑。 */
    fun invalidateReceipts() {}
    fun clear()
}
