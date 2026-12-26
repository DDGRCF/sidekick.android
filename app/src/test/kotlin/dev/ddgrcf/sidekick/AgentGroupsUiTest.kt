package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.runtime.*
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import dev.ddgrcf.sidekick.groups.GroupAttachments
import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import dev.ddgrcf.sidekick.proto.v1.MediaPart
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupMember
import dev.ddgrcf.sidekick.proto.v1.AgentGroupSession
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AgentIdentity
import dev.ddgrcf.sidekick.ui.AvatarSession
import dev.ddgrcf.sidekick.ui.WorkstationGroups
import dev.ddgrcf.sidekick.ui.WorkstationGroupAttachments
import dev.ddgrcf.sidekick.ui.WorkstationGroupAvatars
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h720dp")
class AgentGroupsUiTest {
    @get:Rule val compose = createComposeRule()
    private val sent = mutableListOf<AgentGroupRequest>()
    private var remoteMembers: List<String>? = null
    private var deletedRemotely = false
    private var available: List<String>? = null
    private var beforeSend: () -> Unit = {}
    private var afterSend: suspend () -> Unit = {}

    private fun hostMedia() = WorkstationGroupAttachments(
        sendItem = { _, _, _ -> error("Unexpected upload") },
        fetchItem = { _, _ -> error("Unexpected download") },
    )

    private var opened: AgentGroupSession? = null
    private val task = AgentGroupSession(tool = "pi", session_id = "live-pi", conversation_id = "existing",
        title = "重连测试", model = "demo-small", state = "idle", models = listOf("demo-small", "demo-large"))

    private fun newGroup(dark: Boolean = false, tools: List<String> = listOf("codex", "claude", "pi")) {
        var created: AgentGroup? = null
        val snapshot = AgentGroupResponse(available = tools, profiles_supported = true, sessions = listOf(task))
        compose.setContent {
            SidekickTheme(darkTheme = dark) {
                WorkstationGroups(bridge = "test", openSession = { opened = it }, request = { command ->
                    when (command.action) {
                        "list" -> snapshot
                        "create" -> {
                            sent += command
                            beforeSend()
                            created = AgentGroup(id = command.request_id, name = command.name,
                                members = command.members, profiles = command.profiles, revision = 1, stage = "idle")
                            snapshot.copy(group = created)
                        }
                        "edit" -> {
                            sent += command
                            created = checkNotNull(created).copy(profiles = command.profiles, revision = command.revision + 1)
                            snapshot.copy(group = created)
                        }
                        "get" -> snapshot.copy(group = checkNotNull(created))
                        else -> error("Unexpected request")
                    }
                }) {}
            }
        }
        compose.onNodeWithContentDescription("新建群聊").performClick()
        compose.mainClock.advanceTimeBy(600)
    }

    @Test fun createGroupSelectsOnlyInvitedMembers() {
        newGroup()
        preview("new-empty")
        compose.onNode(hasSetTextAction()).performTextInput("周末计划")
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.onNodeWithText("Claude").performClick().assertIsOn()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
        compose.onNodeWithText("Codex").performClick().assertIsOn()
        compose.onNodeWithText("已选 2 位").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(350)
        preview("new-selected")
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").assertIsDisplayed()
        compose.runOnIdle {
            val request = sent.single()
            assertEquals("周末计划", request.name)
            assertEquals(listOf("claude", "codex"), request.members)
            assertTrue(request.request_id.isNotBlank())
        }
    }

    @Test fun linkAnExistingSessionAndUnlinkWithoutClosingItOrChangingItsModel() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("稳定性排查")
        compose.onNodeWithText("Codex").performClick()
        compose.onNodeWithText("Pi").performClick()
        compose.onNodeWithContentDescription("Codex 的成员设置").performClick()
        compose.onNodeWithText("群内称呼").performTextInput("小林")
        compose.onNodeWithText("职责").performTextInput("审核员")
        compose.onNodeWithText("模型 ID").performTextInput("demo-review")
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithContentDescription("Pi 的成员设置").performClick()
        compose.mainClock.advanceTimeBy(450)
        preview("profile")
        compose.onNodeWithText("重连测试").performScrollTo().performClick()
        compose.onNodeWithText("模型 ID").assertDoesNotExist()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("创建群聊").performClick()
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.runOnIdle {
            val req = sent.single()
            val reviewer = req.profiles.single { it.tool == "codex" }
            assertEquals("小林", reviewer.name)
            assertEquals("审核员", reviewer.role)
            assertEquals("demo-review", reviewer.model)
            val pi = req.profiles.single { it.tool == "pi" }
            assertEquals("existing", pi.conversation_id)
            assertTrue(pi.model.isEmpty())
        }
        compose.onNodeWithContentDescription("Pi 的成员设置").performClick()
        compose.onNodeWithText("重连测试").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(task, opened) }
        compose.onNodeWithText("解除关联，保留原会话").performScrollTo().performClick()
        compose.onNodeWithText("完成").performClick()
        compose.onNodeWithText("保存群聊").performClick()
        compose.runOnIdle {
            assertEquals(listOf("create", "edit"), sent.map { it.action })
            assertTrue(sent.last().profiles.single { it.tool == "pi" }.session_id.isBlank())
        }
    }

    @Test fun groupNameValidationAndRetryKeepTheSelectionAndRequestId() {
        newGroup(dark = true)
        for (tool in listOf("Pi", "Codex", "Claude")) compose.onNodeWithText(tool).performClick()
        val field = compose.onNode(hasSetTextAction())
        val create = compose.onNodeWithText("创建群聊")
        field.performTextReplacement("   ")
        create.assertIsNotEnabled()
        field.performTextReplacement("群".repeat(41))
        compose.onNodeWithText("群名过长", substring = true).assertIsDisplayed()
        create.assertIsNotEnabled()
        field.performTextReplacement("群".repeat(40))
        create.assertIsEnabled()
        compose.onNodeWithContentDescription("清空群名").performClick()
        create.assertIsNotEnabled()
        field.performTextReplacement("  周末计划  ")
        field.performImeAction()
        compose.onNodeWithText("已选 3 位").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(500)
        preview("new-dark")
        beforeSend = { error("No receipt") }
        create.performClick()
        compose.onNodeWithText("操作未确认", substring = true).assertIsDisplayed()
        compose.onAllNodes(isOn()).assertCountEquals(3)
        beforeSend = {}
        create.performClick()
        compose.onNodeWithContentDescription("管理群聊").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, sent.size)
            assertEquals(sent.first(), sent.last())
            assertEquals("周末计划", sent.last().name)
        }
    }

    @Test @Config(qualifiers = "zh-rCN-w320dp-h432dp")
    fun compactGroupSheetKeepsActionsVisibleAndDropsCancelledDrafts() {
        newGroup()
        compose.onNode(hasSetTextAction()).performTextInput("草稿")
        compose.onNodeWithText("Claude").performScrollTo().performClick()
        compose.onNodeWithText("Pi").performScrollTo().performClick()
        compose.onNodeWithText("创建群聊").assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithContentDescription("新建群聊").performClick()
        compose.onAllNodes(isOn()).assertCountEquals(0)
        compose.onNodeWithText("草稿").assertDoesNotExist()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test fun workstationWithOneToolExplainsWhyCreationIsDisabled() {
        newGroup(tools = listOf("pi"))
        compose.onNodeWithText("工作站上至少", substring = true).assertIsDisplayed()
        compose.onNodeWithText("创建群聊").assertIsNotEnabled()
    }

    @Test fun linkedMemberOpensTheOriginalSessionAndSupervisorUsesTheirPublicName() {
        openRoom(false, linked = true)
        compose.mainClock.advanceTimeBy(500)
        compose.onAllNodesWithText("小林").onLast().assertIsDisplayed()
        compose.onNodeWithContentDescription("进入原会话").assertIsDisplayed()
        preview("linked")
        compose.onNodeWithContentDescription("进入原会话").performClick()
        compose.runOnIdle { assertEquals(task, opened) }
        compose.onNode(hasSetTextAction()).performTextInput("请@小林再看看")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(listOf("codex"), sent.single().mentions) }
    }

    private fun openRoom(
        dark: Boolean, media: GroupAttachments? = hostMedia(), silent: String? = null,
        linked: Boolean = false, profilesSupported: Boolean = linked,
    ) {
        var room = AgentGroup(id = "synthetic-001", name = "周末计划", members = listOf("codex", "claude", "pi"),
            revision = 3, stage = "idle", posts = listOf(
                AgentGroupPost(seq = 1, kind = "question", author = "human", text = "周末想出去走走，又怕下雨，有想法吗？"),
                AgentGroupPost(seq = 2, kind = "answer", author = "codex", text = "去江边骑车怎么样？上午人少，骑完刚好去吃午饭。"),
                AgentGroupPost(seq = 3, kind = "answer", author = "claude", text = "江边那家书店也不错，下雨就进去坐坐。开窗能看到江景。"),
                AgentGroupPost(seq = 4, kind = "answer", author = "pi", text = "书店附近有共享单车，到了再看天气决定就行。"),
                AgentGroupPost(seq = 5, kind = "review", author = "codex", text = "那就约在书店门口吧，晴天骑车，雨天看书。"),
            ))
        if (linked) room = room.copy(profiles = listOf(
            AgentGroupMember(tool = "codex", name = "小林", role = "规划师", model = "demo-review"),
            AgentGroupMember(tool = "pi", session_id = task.session_id, conversation_id = task.conversation_id),
        ))
        if (silent != null) room = room.copy(posts = room.posts.filterNot { it.author == silent })
        compose.setContent {
            SidekickTheme(darkTheme = dark) {
                WorkstationGroups(bridge = "test", openSession = { opened = it }, attachments = media?.let { mock -> { _ -> mock } }, request = { command ->
                    when (command.action) {
                        "list" -> AgentGroupResponse(groups = if (deletedRemotely) emptyList() else listOf(room))
                        "get" -> {
                            if (deletedRemotely) throw RpcRemoteException(ErrorCode.ERROR_CODE_NOT_FOUND.name, "missing")
                            remoteMembers?.let { room = room.copy(members = it, revision = room.revision + 1) }
                            AgentGroupResponse(group = room, available = available ?: room.members, attachments_supported = media != null,
                                profiles_supported = profilesSupported, sessions = if (linked) listOf(task) else emptyList())
                        }
                        "send", "stop" -> {
                            sent += command
                            room = if (command.action == "send") {
                                beforeSend()
                                val nextSeq = (room.posts.maxOfOrNull { it.seq } ?: 0L) + 1L
                                val q = AgentGroupPost(
                                    seq = nextSeq, kind = "question", author = "human",
                                    text = command.text, topic_seq = nextSeq,
                                    attachments = command.attachment_ids.map { MediaPart(media_id = it, filename = "合成图.png") },
                                    mentions = command.mentions, request_id = command.request_id,
                                )
                                room.copy(revision = 4, stage = "answer", run_id = command.request_id, posts = room.posts + q)
                            } else room.copy(revision = 5, stage = "stopped", run_id = "")
                            if (command.action == "send") afterSend()
                            AgentGroupResponse(group = room, attachments_supported = media != null)
                        }
                        else -> error("Unexpected request")
                    }
                }) {}
            }
        }
        compose.onNodeWithText("周末计划").performClick()
        compose.onNodeWithTag("group_profile_pi").assertExists()
        compose.onNodeWithTag("group_room_island").assertDoesNotExist()
        compose.onNodeWithTag("room_playfield").assertDoesNotExist()
        compose.onNodeWithContentDescription("伙伴圆盘").assertDoesNotExist()
        compose.onNodeWithContentDescription("伙伴活动").assertDoesNotExist()
        compose.onNodeWithText("汇总与分工").assertDoesNotExist()
    }

    private class DraftMedia(private val transfer: suspend () -> List<String>) : GroupAttachments {
        override var draftKeys by mutableStateOf(emptyList<String>())
        override val selecting = false
        var invalidations = 0
        @Composable override fun Picker(enabled: Boolean) {
            Button({ draftKeys = listOf("local") }, enabled = enabled) { Text("+") }
        }
        @Composable override fun Draft(enabled: Boolean) { if (draftKeys.isNotEmpty()) Text("本地预览") }
        @Composable override fun Message(part: MediaPart) { Text(part.filename) }
        override suspend fun upload() = transfer()
        override fun invalidateReceipts() { invalidations++ }
        override fun clear() { draftKeys = emptyList() }
    }

    @Test fun cancellingUploadKeepsDraftAndCannotCancelCommitOrStartASecondDiscussion() {
        var attempts = 0
        val media = DraftMedia {
            if (++attempts == 1) awaitCancellation()
            listOf("agf-test")
        }
        val committed = CompletableDeferred<Unit>()
        afterSend = {
            committed.await()
            error("synthetic lost response")
        }
        openRoom(false, media)
        compose.onNodeWithText("+").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("合成草稿")
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithContentDescription("取消上传").performClick()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithText("本地预览").assertExists()
        compose.onNode(hasSetTextAction()).assertTextContains("合成草稿")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithContentDescription("取消上传").assertDoesNotExist()
        compose.onNodeWithContentDescription("停止讨论").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").assertIsNotEnabled()
        compose.runOnIdle { committed.complete(Unit) }
        compose.mainClock.advanceTimeBy(4000)
        compose.onNodeWithContentDescription("停止讨论").assertExists()
        compose.onNodeWithText("本地预览").assertDoesNotExist()
        compose.onNodeWithText("合成图.png").assertExists()
        compose.runOnIdle {
            assertEquals(2, attempts)
            assertEquals("send", sent.single().action)
            assertEquals("合成草稿", sent.single().text)
        }
    }

    @Test fun onlyRejectedReceiptsAreInvalidatedOnCommitFailure() {
        val media = DraftMedia { listOf("agf-test") }
        beforeSend = {
            when (sent.size) {
                1 -> throw RpcRemoteException(ErrorCode.ERROR_CODE_UNAVAILABLE.name, "synthetic revision conflict")
                2 -> throw RpcRemoteException(ErrorCode.ERROR_CODE_INVALID_ARGUMENT.name, "synthetic restart")
                else -> Unit
            }
        }
        openRoom(false, media)
        compose.onNodeWithText("+").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(0, media.invalidations) }
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(1, media.invalidations) }
        compose.onNodeWithText("本地预览").assertExists()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertEquals(3, sent.size)
            assertEquals(1, sent.map { it.request_id }.distinct().size)
        }
    }

    @Test fun attachmentOnlySendUsesReceiptsAndRetainsDraftOnFailure() {
        var attempts = 0
        val media = DraftMedia {
            if (++attempts == 1) error("synthetic upload error")
            listOf("agf-test")
        }
        openRoom(false, media)
        compose.onNodeWithText("+").performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("选择发言成员").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("本地预览").assertExists()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.onNodeWithText("本地预览").assertExists()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("合成图.png").assertExists()
        compose.onNodeWithText("本地预览").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(listOf("agf-test"), sent.single().attachment_ids)
            assertEquals(listOf("pi"), sent.single().mentions)
            assertEquals("", sent.single().text)
        }
    }

    @Test fun receivedPhotoLoadsFromGroupReceiptAndOpensInTheSharedPreview() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val directory = java.io.File(context.cacheDir, "sidekick_media").apply { mkdirs() }
        val file = java.io.File(directory, "group-synthetic.png")
        val image = android.graphics.Bitmap.createBitmap(48, 32, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(android.graphics.Color.BLUE)
        file.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        val part = MediaPart(media_id = "agf-synthetic", filename = "test-only.png", mime_type = "image/png",
            kind = dev.ddgrcf.sidekick.proto.v1.MediaKind.MEDIA_KIND_IMAGE, size_bytes = file.length())
        var requests = 0
        val host = WorkstationGroupAttachments(
            sendItem = { _, _, _ -> error("Unexpected upload") },
            fetchItem = { requested, _ ->
                assertEquals(part.media_id, requested.media_id)
                requests++
                file
            },
        )
        compose.setContent { SidekickTheme(darkTheme = false) { host.Message(part) } }
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithContentDescription(part.filename).performClick()
        compose.waitUntil(6000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        compose.runOnIdle { assertEquals(1, requests) }
        file.delete()
    }

    @Test fun olderBridgeOnlyShowsTextAndMentions() {
        openRoom(false, null)
        compose.onNodeWithContentDescription("添加附件").assertDoesNotExist()
        compose.onNodeWithContentDescription("选择发言成员").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("讨论一下")
        compose.onNodeWithText("最多 4 次调用").assertExists()
    }

    @Test fun pickerOffersTheSameMediaKindsAsSessionChat() {
        openRoom(false)
        compose.onNodeWithContentDescription("添加附件").performClick()
        compose.mainClock.advanceTimeBy(300)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf(R.string.docklet_image, R.string.docklet_video, R.string.docklet_audio, R.string.docklet_file).forEach {
            compose.onNodeWithText(context.getString(it)).assertExists()
        }
    }

    @Test fun chooseMemberAndSendToOnlyThatMember() {
        openRoom(false)
        compose.onNodeWithText("@Pi").assertDoesNotExist()
        compose.onNodeWithText("允许接话").assertDoesNotExist()
        compose.onNodeWithContentDescription("发送到群聊").assertIsNotEnabled()
        preview("idle")
        val lastMessage = compose.onNodeWithText("那就约在书店", substring = true)
        val originalHeight = lastMessage.fetchSemanticsNode().boundsInRoot.height
        compose.onNodeWithContentDescription("选择发言成员").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("附近有好吃的吗？")
        compose.onNodeWithText("群内可见").assertExists()
        compose.onNodeWithText("允许接话").assertDoesNotExist()
        assertEquals(originalHeight, lastMessage.fetchSemanticsNode().boundsInRoot.height, 1f)
        preview("mention")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.mainClock.advanceTimeBy(300)
        preview("typing")
        compose.runOnIdle {
            assertEquals(listOf("pi"), sent.single().mentions)
            assertEquals("synthetic-001", sent.single().group_id)
            assertEquals(3L, sent.single().revision)
            assertEquals("附近有好吃的吗？", sent.single().text)
        }
        compose.onNodeWithContentDescription("停止讨论").performClick()
        compose.runOnIdle {
            assertEquals("stop", sent.last().action)
            assertEquals(sent.first().request_id, sent.last().request_id)
        }
    }

    @Test fun compactComposerExpandsWithoutLosingTheDraft() {
        openRoom(true, profilesSupported = true)
        compose.onNode(hasSetTextAction()).performClick().performTextInput("十点见怎么样？")
        compose.onNodeWithText("最多 6 次调用").assertExists()
        preview("expanded")
        compose.onNodeWithText("允许接话").performClick()
        compose.onNodeWithText("最多 3 次调用").assertExists()
        compose.onNode(hasSetTextAction()).assertTextContains("十点见怎么样？")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertTrue(sent.single().brief)
            assertEquals(emptyList<String>(), sent.single().mentions)
        }
    }

    @Test fun companionPreviewIsOnlyOpenedInsideTheMemberEditor() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val privateKey = AvatarSession("pi", "synthetic-001", "").key
        store.save(privateKey, AgentIdentity("pi", 1, "Private"))
        openRoom(false)
        compose.onAllNodesWithTag("group_profile_codex").onFirst().performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithTag("room_playfield").assertDoesNotExist()
        compose.onNodeWithText("伙伴圆盘").performClick()
        compose.onNodeWithText("Private").assertDoesNotExist()
        compose.onNodeWithText("切磋").assertIsEnabled().performClick()
        compose.mainClock.advanceTimeBy(300)
        compose.waitUntil(8000) { compose.onAllNodesWithTag("room_playfield").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("room_playfield").performTouchInput { click(percentOffset(.83f, .85f)) }
        compose.mainClock.advanceTimeBy(350)
        compose.onNodeWithText("返回编辑").performClick()
        compose.onNodeWithText("养成").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertTrue(sent.isEmpty())
            assertTrue(store.getOrNull(AvatarSession.member("synthetic-001", "codex")) != null)
            assertEquals("Private", store.getOrNull(privateKey)?.name)
            assertTrue(store.neighbors(privateKey).isEmpty())
        }
    }

    @Test fun timelineStartsWithTheFirstPostAndHasNoPinnedCompanions() {
        openRoom(false)
        val listing = compose.onNode(hasScrollToIndexAction())
        listing.performScrollToIndex(0)
        val first = compose.onNodeWithText("周末想出去走走", substring = true)
        val gap = first.fetchSemanticsNode().boundsInRoot.top - listing.fetchSemanticsNode().boundsInRoot.top
        assertTrue(gap in 0f..with(compose.density) { 36.dp.toPx() })
        compose.onNode(hasSetTextAction()).performClick()
        listing.performScrollToIndex(4)
        compose.onNodeWithTag("group_room_island").assertDoesNotExist()
        compose.onNodeWithText("那就约在书店", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertTrue(sent.isEmpty()) }
    }

    @Test fun managingTheGroupCanEditASilentMemberWithoutChangingMembership() {
        openRoom(false, silent = "claude")
        compose.onNodeWithTag("group_profile_claude").assertDoesNotExist()
        compose.onNodeWithContentDescription("选择发言成员").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("原来的问题")
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.onAllNodes(isOn()).assertCountEquals(3)
        preview("avatar-members")
        compose.onNodeWithTag("group_profile_claude").performTouchInput { click() }
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.onAllNodes(isOn()).assertCountEquals(3)
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            assertEquals("Claude", store.getOrNull(AvatarSession.member("synthetic-001", "claude"))?.name)
            assertTrue(sent.isEmpty())
        }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNode(hasSetTextAction()).assertTextContains("原来的问题")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(listOf("pi"), sent.single().mentions) }
    }

    @Test fun groupDeletedElsewhereClosesTheStaleComposerAndForgetsOnlyItsMembers() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val removed = AvatarSession.member("synthetic-001", "pi")
        val retained = AvatarSession.member("another", "pi")
        store.save(removed, AgentIdentity("pi", 5, "Momo"))
        store.save(retained, AgentIdentity("pi", 7, "Kiki"))
        openRoom(false)
        compose.runOnIdle { deletedRemotely = true }
        compose.mainClock.advanceTimeBy(4000)
        compose.onNodeWithContentDescription("发送到群聊").assertDoesNotExist()
        compose.onNodeWithContentDescription("新建群聊").assertExists()
        compose.runOnIdle {
            assertEquals(null, store.getOrNull(removed))
            assertEquals("Kiki", store.getOrNull(retained)?.name)
        }
    }

    @Test fun renamingAGroupCannotSilentlyRemoveAnUnavailableTool() {
        available = listOf("codex", "claude")
        openRoom(false)
        compose.onNodeWithContentDescription("管理群聊").performClick()
        compose.onNodeWithText("保存群聊").assertIsNotEnabled()
        compose.onNodeWithText("暂不可用", substring = true).performClick()
        compose.onNodeWithText("保存群聊").assertIsEnabled()
    }

    @Test fun aRemovedSpeakerMustBeExplicitlyDeselectedBeforeSending() {
        openRoom(false)
        compose.onNodeWithContentDescription("选择发言成员").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("先看看")
        compose.runOnIdle { remoteMembers = listOf("codex", "claude") }
        compose.mainClock.advanceTimeBy(4000)
        compose.onNodeWithContentDescription("发送到群聊").assertIsNotEnabled()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNodeWithText("@Codex").performClick()
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle { assertEquals(listOf("codex"), sent.single().mentions) }
    }

    @Test fun messageAvatarEditsOnlyTheChosenCompanion() {
        openRoom(false)
        compose.onNodeWithTag("group_profile_pi").performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            assertEquals("Pi", store.getOrNull(AvatarSession.member("synthetic-001", "pi"))?.name)
            assertEquals(null, store.getOrNull(AvatarSession.member("synthetic-001", "claude")))
            assertTrue(sent.isEmpty())
        }
    }

    @Test fun nicknamesAreScopedToOneMemberAndWorkspace() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = AgentIdentities(context, "test")
        val member = AvatarSession.member("synthetic-001", "pi")
        store.save(member, AgentIdentity("pi", 1, "Sunny"))
        openRoom(false)
        compose.onAllNodesWithText("Sunny").assertCountEquals(1)
        compose.onAllNodesWithText("Claude").assertCountEquals(1)
        compose.onNodeWithTag("group_profile_pi").performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.runOnIdle {
            val avatars = WorkstationGroupAvatars("test", store)
            assertTrue(avatars.name("elsewhere", "pi") != "Sunny")
            assertTrue(avatars.name("synthetic-001", "codex") != "Sunny")
            assertTrue(AgentIdentities(context, "other").getOrNull(member) == null)
            assertTrue(sent.isEmpty())
        }
    }

    // 可选的本地预览仅渲染本测试构造的群消息。
    private fun preview(name: String) {
        val destination = System.getenv("DOCKLET_GROUP_PREVIEW_DIR") ?: return
        compose.runOnIdle {
            val windows = org.robolectric.shadows.ShadowDialog.getShownDialogs()
                .filter { it.isShowing }.map { checkNotNull(it.window).decorView }
            val root = windows.last()
            val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            windows.forEach { it.draw(canvas) }
            java.io.File(destination, "$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
