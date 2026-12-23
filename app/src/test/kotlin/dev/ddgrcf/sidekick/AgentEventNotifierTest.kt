package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.SidekickApp
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequest
import dev.ddgrcf.sidekick.proto.v1.RuntimeRequestKind
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class AgentEventNotifierTest {
    @Test
    fun requestTitleShowsStatusWithoutLeakingOrRepeatingSession() {
        assertEquals("待回答 · 排查超时", eventTitle("待回答", "排查超时", "pi", true))
        assertEquals("待审批", eventTitle("待审批", "私密项目", "codex", false))
        assertEquals("已完成", eventTitle("已完成", "Codex", "codex", true))
        assertEquals("已完成 · sidekick.nvim", eventTitle("已完成", "codex · sidekick.nvim", "codex", true))
        assertEquals("排查掉帧", "Pi · 排查掉帧".notificationTitle("pi", "运行中"))
        assertEquals("Codex 登录失败", "Codex 登录失败".notificationTitle("codex", "运行中"))
        assertEquals("Pi · 登录失败", "Pi · 登录失败".notificationTitle("codex", "运行中"))
    }

    @Test
    fun liveNotificationShowsOneTitleAndRespectsPreviewPreference() {
        val row = LiveSessionHeadline("b:s", "b", "s", "pi", "/repo", "修复投屏", "读取文件", SessionActivityState.WORKING, 1)
        val summary = LiveWorkSummary(workingCount = 1, sessions = listOf(row))
        assertEquals("修复投屏" to "读取文件", summary.notificationCopy(true))
        assertEquals("运行中" to "点按查看会话", summary.notificationCopy(false))
        val approval = row.copy(state = SessionActivityState.APPROVAL, statusText = "读取文件")
        assertEquals("2 个任务" to "修复投屏 · 待审批 · 读取文件",
            summary.copy(approvalCount = 1, sessions = listOf(approval, row)).notificationCopy(true))
        assertEquals("", mapOf("b" to "电脑").notificationHost("b"))
        assertEquals("电脑", mapOf("b" to "电脑", "a" to "笔记本").notificationHost("b"))
    }

    @Test
    fun confirmedTurnSurvivesDraftEndAndMetadataButOnlyCompletesOnce() {
        val registry = LiveSessionActivityRegistry()
        val key = "b:s"
        registry.onConfigUpdated(key, true)
        registry.onDraft(key, true, "执行中")
        registry.onDraft(key, false, "")
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value[key]?.state)
        assertFalse(registry.onSessionUpdated(key, Session(id = "s", title = "标题")))
        assertTrue(registry.onConfigUpdated(key, false))
        assertFalse(registry.onSessionUpdated(key, Session(id = "s", activity = SessionActivity.SESSION_ACTIVITY_IDLE)))
    }

    @Test
    fun offlinePreferencesAndWorkLockFollowState() {
        val prefs = SecretPrefs(notifyTurnSilent = true, notifyApprovals = false)
        assertEquals(SidekickApp.CHANNEL_AGENT_TURN_SILENT, prefs.offlineChannel("turn_completed"))
        assertEquals(SidekickApp.CHANNEL_AGENT_ERROR, prefs.offlineChannel("error"))
        assertNull(prefs.offlineChannel("question"))
        assertNull(prefs.offlineChannel("approval"))
        assertNull(prefs.copy(notifyErrors = false).offlineChannel("error"))
        assertNull(prefs.copy(notifyTurnCompleted = false).offlineChannel("turn_completed"))
        assertFalse(needsWorkLock(ConnectionState.CONNECTED, 0))
        assertFalse(needsWorkLock(ConnectionState.OFFLINE, 2))
        assertTrue(needsWorkLock(ConnectionState.CONNECTED, 1))
    }

    @Test
    fun expandedRowsPrioritizeRequestsAndKeepFullCounts() {
        val registry = LiveSessionActivityRegistry()
        repeat(8) { registry.onConfigUpdated("b:s$it", true) }
        registry.onRuntimeRequest("b:s0", RuntimeRequest(request_id = "r", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL))
        val summary = registry.liveWorkSummary()
        assertEquals(4, summary.sessions.size)
        assertEquals(7, summary.workingCount)
        assertEquals("b:s0", summary.primarySession?.key)
    }

    @Test
    fun foregroundCountsAndStaleApprovalsStayScopedToBridge() {
        val registry = LiveSessionActivityRegistry()
        registry.onConfigUpdated("b2:s", true)
        registry.onConfigUpdated("b1:s", true)
        registry.onRuntimeRequest("b1:s", RuntimeRequest(request_id = "r", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL))
        registry.registerApprovalNotif("b1:s", "r", 42, "edit")
        assertEquals("1 待审批 · 1 运行中", registry.liveWorkSummary().countLabel())
        assertEquals(listOf(42), registry.seedFromSessions("b1", emptyList())["b1:s"])
        assertEquals("b2:s", registry.liveWorkSummary().primarySession?.key)
    }

    @Test
    fun sessionUpdatedIdleClearsStuckRunningState() {
        val registry = LiveSessionActivityRegistry()
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(
                    id = "agy:1",
                    tool = "agy",
                    cwd = "/repo/sidekick.nvim",
                    live = true,
                    activity = SessionActivity.SESSION_ACTIVITY_WORKING,
                    status_text = "运行 bash",
                ),
            ),
        )
        assertEquals(
            SessionActivityState.WORKING,
            registry.liveActivities.value["b1:agy:1"]?.state,
        )

        val outcome = registry.onSessionUpdatedRich(
            "b1:agy:1",
            Session(
                id = "agy:1",
                tool = "agy",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_IDLE,
                status_text = "",
                last_reply_preview = "已完成全部单测验证",
            ),
        )
        assertTrue(outcome.turnCompleted)
        assertEquals("已完成全部单测验证", outcome.lastReplyPreview)
        assertEquals("/repo/sidekick.nvim", outcome.cwd)
        val after = registry.liveActivities.value["b1:agy:1"]
        assertEquals(SessionActivityState.IDLE, after?.state)
        assertEquals("", after?.statusText)
    }

    @Test
    fun draftActiveAndInactiveTransitionsUpdateExternalActivityImmediately() {
        val registry = LiveSessionActivityRegistry()
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(
                    id = "claude:1",
                    tool = "claude",
                    live = true,
                    activity = SessionActivity.SESSION_ACTIVITY_IDLE,
                ),
            ),
        )
        assertEquals(
            SessionActivityState.IDLE,
            registry.liveActivities.value["b1:claude:1"]?.state,
        )

        registry.onDraft("b1:claude:1", active = true, status = "正在运行 edit_file…")
        val working = registry.liveActivities.value["b1:claude:1"]
        assertEquals(SessionActivityState.WORKING, working?.state)
        assertEquals("正在运行 edit_file…", working?.statusText)

        registry.onDraft("b1:claude:1", active = false, status = "")
        val idle = registry.liveActivities.value["b1:claude:1"]
        assertEquals(SessionActivityState.IDLE, idle?.state)
        assertEquals("", idle?.statusText)

        assertFalse(
            registry.onSessionUpdated(
                "b1:claude:1",
                Session(id = "claude:1", live = true, activity = SessionActivity.SESSION_ACTIVITY_IDLE),
            ),
        )
    }

    @Test
    fun errorEdgeOnlyFiresAfterSessionInitializedAndSummaryPrioritizesApproval() {
        val registry = LiveSessionActivityRegistry()
        // Initial replay already in ERROR must not trigger a fresh alert edge.
        val initialErr = registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_ERROR,
                status_text = "旧异常",
            ),
        )
        assertFalse(initialErr.enteredError)

        // Transitioning IDLE -> ERROR must emit enteredError.
        registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_WORKING,
            ),
        )
        val freshErr = registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_ERROR,
                status_text = "进程意外退出",
            ),
        )
        assertTrue(freshErr.enteredError)
        assertEquals("进程意外退出", freshErr.errorDetail)

        // Repeated ERROR update must not re-fire.
        val dupErr = registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_ERROR,
                status_text = "进程意外退出",
            ),
        )
        assertFalse(dupErr.enteredError)

        // Two same-tool approvals in another session must resolve together on acceptForSession.
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(id = "codex:1", tool = "codex", live = true, activity = SessionActivity.SESSION_ACTIVITY_ERROR),
                Session(id = "agy:2", tool = "agy", live = true, activity = SessionActivity.SESSION_ACTIVITY_WORKING),
            ),
        )
        val req1 = RuntimeRequest(request_id = "r1", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL, tool_name = "command", title = "Run ls")
        val req2 = RuntimeRequest(request_id = "r2", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL, tool_name = "command", title = "Run pwd")
        registry.onRuntimeRequest("b1:agy:2", req1)
        registry.registerApprovalNotif("b1:agy:2", "r1", 2001, "command")
        registry.onRuntimeRequest("b1:agy:2", req2)
        registry.registerApprovalNotif("b1:agy:2", "r2", 2002, "command")

        val summary = registry.liveWorkSummary()
        assertEquals(1, summary.approvalCount)
        assertEquals(1, summary.errorCount)
        assertEquals("b1:agy:2", summary.primarySession?.key)

        val cancelled = registry.resolveApprovalsByAction("b1:agy:2", "r1", "acceptForSession", "command")
        assertEquals(setOf(2001, 2002), cancelled.toSet())
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value["b1:agy:2"]?.state)
    }

    @Test
    fun offlinePushPayloadParsingHandlesValidAndFallbackInputs() {
        val parsed = UnifiedPushReceiver.parseOfflinePushPayload(
            """{"v":1,"kind":"approval","bridge_id":"b-1","bridge_name":"linux-box","sid":"codex:9","tool":"codex","ts":1760000000,"extra":"ignored"}""",
        )
        assertEquals(1, parsed.v)
        assertEquals("approval", parsed.kind)
        assertEquals("b-1", parsed.bridge_id)
        assertEquals("linux-box", parsed.bridge_name)
        assertEquals("codex:9", parsed.sid)
        assertEquals("codex", parsed.tool)
        assertEquals(1760000000L, parsed.ts)

        val plainText = UnifiedPushReceiver.parseOfflinePushPayload("plain wakeup")
        assertEquals("turn_completed", plainText.kind)
        assertEquals("", plainText.bridge_id)

        val brokenJson = UnifiedPushReceiver.parseOfflinePushPayload("{not valid json")
        assertEquals("turn_completed", brokenJson.kind)
    }

    @Test
    fun ntfyStreamLineYieldsEnvelopeAndSkipsNonMessages() {
        val message = NtfySubscriber.parseNtfyLine(
            """{"id":"ABC123","time":1760000000,"event":"message","topic":"t","message":"{\"v\":1,\"kind\":\"approval\",\"bridge_id\":\"b-1\",\"bridge_name\":\"linux-box\",\"sid\":\"codex:9\",\"tool\":\"codex\",\"ts\":1760000000}"}""",
        )
        assertNotNull(message)
        assertEquals("ABC123", message!!.id)
        assertEquals("approval", message.payload.kind)
        assertEquals("b-1", message.payload.bridge_id)
        assertEquals("codex:9", message.payload.sid)

        // Control events must not raise an alert nor advance the cursor.
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"K1","event":"keepalive","topic":"t"}"""))
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"O1","event":"open","topic":"t"}"""))
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"C1","event":"message_clear","topic":"t","sequence_id":"x"}"""))
        // A hand-published human message on the same topic is not our envelope.
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"M1","event":"message","topic":"t","message":"hello"}"""))
        assertNull(NtfySubscriber.parseNtfyLine("not json"))
    }
}
