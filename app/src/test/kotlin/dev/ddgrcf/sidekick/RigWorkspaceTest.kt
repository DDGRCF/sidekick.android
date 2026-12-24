package dev.ddgrcf.sidekick

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.ddgrcf.sidekick.proto.v1.RigCall
import dev.ddgrcf.sidekick.proto.v1.RigLine
import dev.ddgrcf.sidekick.proto.v1.RigModelCatalog
import dev.ddgrcf.sidekick.proto.v1.RigRequest
import dev.ddgrcf.sidekick.proto.v1.RigResponse
import dev.ddgrcf.sidekick.proto.v1.RigSkill
import dev.ddgrcf.sidekick.ui.RigWorkspace
import dev.ddgrcf.sidekick.ui.LocalRigTarget
import dev.ddgrcf.sidekick.ui.rigPlanDraft
import dev.ddgrcf.sidekick.service.RigSignals
import dev.ddgrcf.sidekick.proto.v1.RigAlert
import dev.ddgrcf.sidekick.proto.v1.RigPlan
import dev.ddgrcf.sidekick.proto.v1.RigTask
import java.time.ZonedDateTime
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class RigWorkspaceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun discoveredProfilesNeedPhoneImportAndCanBeRemovedWithoutSending() {
        val actions = mutableListOf<RigRequest>()
        val option = dev.ddgrcf.sidekick.proto.v1.ModelOption(id = "pi:test/vendor/flash", provider = "test", name = "vendor/flash", current = true)
        var imported = false
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("import", listOf("/project"), { _, req ->
                    actions += req
                    if (req.action == "import_model") imported = true
                    if (req.action == "remove_model") imported = false
                    RigResponse(phase = "idle", tool_policy = "read", model_catalog = RigModelCatalog(
                        models = if (imported) listOf(option) else emptyList(),
                        importable_models = if (imported) emptyList() else listOf(option)),
                        model_id = if (imported) option.id else "")
                }, {}, {})
            }
        }
        ui.onNodeWithText("从工作站导入").performClick()
        ui.onNodeWithContentDescription("重新识别").performClick()
        ui.onNodeWithText("vendor/flash").performClick()
        ui.runOnIdle { assertTrue(actions.all { it.action == "state" }) }
        ui.onNodeWithText("导入并使用").performClick()
        ui.onNodeWithContentDescription("更多操作").performClick()
        ui.onNodeWithText("选择模型").performClick()
        ui.onNodeWithContentDescription("移除配置").performClick()
        ui.onNodeWithText("移除配置").performClick()
        ui.onNodeWithText("从工作站导入").assertExists()
        ui.runOnIdle {
            val writes = actions.filter { it.action != "state" }
            assertEquals(listOf("import_model", "remove_model"), writes.map { it.action })
            assertTrue(writes.all { it.model_id == option.id && it.text.isEmpty() })
        }
    }

    @Test fun pickingAWorkstationModelRequiresConfirmationAndKeepsDraft() {
        val actions = mutableListOf<RigRequest>()
        val models = listOf("local", "flash").map { name ->
            dev.ddgrcf.sidekick.proto.v1.ModelOption(id = "pi:gateway/$name", provider = "gateway", name = name)
        }
        var current = models.first().id
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("picker", listOf("/project"), { _, req ->
                    actions += req
                    if (req.action == "select_model") current = req.model_id
                    RigResponse(phase = "idle", turn_id = "turn-0001", tool_policy = "read", model_catalog = RigModelCatalog(models = models), model_id = current)
                }, {}, {})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("保留草稿")
        ui.onNodeWithContentDescription("更多操作").performClick()
        ui.onNodeWithText("选择模型").performClick()
        ui.onNodeWithText("flash").performClick()
        ui.runOnIdle { assertTrue(actions.all { it.action == "state" }) }
        ui.onNodeWithText("切换模型").performClick()
        ui.onNode(hasSetTextAction()).assertTextContains("保留草稿")
        ui.runOnIdle {
            val selected = actions.single { it.action == "select_model" }
            assertEquals("pi:gateway/flash", selected.model_id)
            assertEquals("turn-0001", selected.turn_id)
            assertTrue(selected.text.isEmpty())
        }
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle { assertEquals(current, actions.single { it.action == "send" }.model_id) }
    }

    @Test fun modelNoticesStayDistinctAndRefreshNeverResubmitsTheTask() {
        val actions = mutableListOf<String>()
        var notice = "model_auth"
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("model-status", listOf("/project"), { _, req ->
                    actions += req.action
                    RigResponse(phase = "idle", tool_policy = "review", notice = notice)
                }, {}, {})
            }
        }
        ui.onNodeWithText("模型认证失败", substring = true).assertExists()
        for ((code, label) in listOf(
            "model_config" to "模型配置不可用",
            "model_timeout" to "模型响应超时",
            "model_rate_limit" to "模型调用限制",
            "model_request" to "未接受请求",
            "model_unavailable" to "服务暂时不可用",
            "model_network" to "连接模型服务失败",
            "model_refused" to "模型拒绝",
            "inference_failed" to "回复不完整",
        )) {
            ui.runOnIdle { notice = code }
            ui.onNodeWithText("刷新").performClick()
            ui.onNodeWithText(label, substring = true).assertExists()
        }
        ui.runOnIdle { assertTrue(actions.all { it == "state" }) }
    }

    @Test fun interruptedStateRefreshRecoversWithoutSendingAnotherPrompt() {
        val actions = mutableListOf<String>()
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("interrupted", listOf("/project"), { _, req ->
                    actions += req.action
                    if (actions.size == 1) throw java.io.IOException("offline")
                    RigResponse(phase = "idle", tool_policy = "read", turn_id = "original",
                        lines = listOf(RigLine(role = "assistant", turn_id = "original", text = "恢复原任务结果")))
                }, {}, {})
            }
        }
        ui.onNodeWithText("刷新").performClick()
        ui.onNodeWithText("恢复原任务结果", substring = true).assertExists()
        ui.onNodeWithText("刷新").assertDoesNotExist()
        ui.runOnIdle { assertTrue(actions.size >= 2 && actions.all { it == "state" }) }
    }

    @Test fun foregroundRecoveryClearsOnlyTheFailedStatusRead() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val actions = mutableListOf<String>()
        ui.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                SidekickTheme(darkTheme = false) {
                    RigWorkspace("foreground", listOf("/project"), { _, req ->
                        actions += req.action
                        if (actions.size == 1) throw java.io.IOException("offline")
                        RigResponse(phase = "idle", tool_policy = "read", notice = "model_timeout")
                    }, {}, {})
                }
            }
        }
        ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        ui.onNodeWithText("暂时无法连接 Rig", substring = true).assertExists()
        ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        ui.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        ui.onNodeWithText("暂时无法连接 Rig", substring = true).assertDoesNotExist()
        ui.onNodeWithText("模型响应超时", substring = true).assertExists()
        ui.runOnIdle {
            assertEquals(listOf("state", "state"), actions)
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
        }
    }

    @Test fun replyAndLookupAreDistinctFromExecution() {
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("receipts", listOf("/project"), { _, _ ->
                    RigResponse(phase = "idle", tasks_supported = true,
                        tasks = listOf("done", "checked", "answered").map {
                            RigTask(key = it, status = it, goal = it)
                        })
                }, {}, {})
            }
        }
        ui.onNodeWithContentDescription("任务").performClick()
        for (status in listOf("已回复", "已查询", "已执行")) {
            ui.onNodeWithText(status + " ·", substring = true).assertExists()
        }
    }

    @Test fun planDraftUsesLocalClockAndNeverGrantsWrites() {
        val friday = ZonedDateTime.parse("2026-12-25T17:30:00+08:00[Asia/Hong_Kong]")
        val weekdays = rigPlanDraft("每个工作日早上九点检查构建", "ci", friday)
        assertEquals("weekdays", weekdays.cadence)
        assertEquals("检查构建", weekdays.goal)
        assertEquals("ci", weekdays.skill)
        assertEquals("read", weekdays.policy)
        assertEquals(friday.plusDays(3).withHour(9).withMinute(0).toEpochSecond(), weekdays.next_at)
        val weekly = rigPlanDraft("每周一下午两点半，汇总", "", friday)
        assertEquals(friday.plusDays(3).withHour(14).toEpochSecond(), weekly.next_at)
        assertEquals("weekly", weekly.cadence)
        assertEquals("once", rigPlanDraft("查看构建", "", friday).cadence)
    }

    @Test fun timedMessageOpensPreviewBeforeAnyRemoteWrite() {
        val calls = mutableListOf<RigRequest>()
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("timed", listOf("/a"), { _, req ->
                    calls.add(req)
                    RigResponse(phase = "idle", tool_policy = "review", tasks_supported = true)
                }, {}, {})
            }
        }
        val prompt = "每个工作日早上九点检查构建"
        ui.onNode(hasSetTextAction()).performTextInput(prompt)
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.onNodeWithTag("rig_goal").assertTextContains("检查构建")
        ui.runOnIdle { assertTrue(calls.all { it.action == "state" || it.action == "tasks" }) }
        ui.onNodeWithText("直接发送原消息，不创建计划").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(prompt, calls.single { it.action == "send" }.text)
            assertTrue(calls.none { it.action == "schedule" })
        }
    }

    @Test fun unknownResultsCanOnlyBeCheckedWithReadAccess() {
        val calls = mutableListOf<RigRequest>()
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("recovery", listOf("/a"), { _, req ->
                    calls.add(req)
                    RigResponse(phase = "idle", tool_policy = "review", tasks_supported = true,
                        tasks = listOf(RigTask(key = "old", status = "unknown", goal = "先前任务", steps = listOf("? edit"))))
                }, {}, {})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("另一条草稿")
        ui.onNodeWithContentDescription("任务").performClick()
        ui.onNodeWithText("先前任务").performClick()
        ui.onNodeWithText("只读核对结果").performScrollTo().performClick()
        ui.onNodeWithText("另一条草稿").assertExists()
        ui.runOnIdle {
            val sent = calls.single { it.action == "send" }
            assertEquals("read", sent.tool_policy)
            assertTrue(sent.text.contains("? edit"))
            assertTrue(sent.text != "先前任务")
        }
    }

    @Test fun planIsOnlySentAfterPreviewAndCanBePaused() {
        val calls = mutableListOf<RigRequest>()
        var plans = emptyList<RigPlan>()
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("plans", listOf("/project"), { _, req ->
                    calls.add(req)
                    if (req.action == "schedule") plans = listOf(requireNotNull(req.plan).copy(id = "item", revision = "v1"))
                    if (req.action == "pause") plans = listOf(plans.single().copy(paused = true, revision = "v2"))
                    RigResponse(phase = "idle", tool_policy = "review", tasks_supported = true, plans = plans)
                }, {}, {})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("每天早上九点检查构建")
        ui.onNodeWithContentDescription("任务").performClick()
        ui.onNodeWithText("新建计划").performClick()
        ui.onNodeWithTag("rig_goal").assertTextContains("检查构建")
        ui.runOnIdle { assertTrue(calls.none { it.action == "schedule" || it.action == "send" }) }
        ui.onNodeWithText("确认计划").performScrollTo().performClick()
        ui.onNodeWithText("暂停").performClick()
        ui.onNodeWithText("已暂停").assertExists()
        ui.runOnIdle {
            val create = requireNotNull(calls.single { it.action == "schedule" }.plan)
            assertEquals("daily", create.cadence)
            assertEquals("read", create.policy)
            assertEquals("v1", calls.single { it.action == "pause" }.plan?.revision)
        }
    }

    @Test fun notificationResolvesWorkspaceAndOpensTheMatchingResult() {
        val key = "a".repeat(32)
        val id = "b".repeat(32)
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        assertTrue(RigSignals.valid(RigAlert(key, "turn_completed", id)))
        assertTrue(RigSignals.consume(context, "station", id))
        assertTrue(!RigSignals.consume(context, "station", id))
        assertTrue(RigSignals.consume(context, "other", id))
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.runtime.CompositionLocalProvider(LocalRigTarget provides key) {
                    RigWorkspace("station", listOf("/a", "/b"), { _, req ->
                        if (req.action == "locate") RigResponse(task_cwd = "/b")
                        else {
                            assertEquals("/b", req.cwd)
                            RigResponse(phase = "idle", tasks_supported = true, tasks = listOf(
                                RigTask(key = key, goal = "检查", summary = "测试已通过", status = "done")))
                        }
                    }, {}, {})
                }
            }
        }
        ui.onNodeWithText("测试已通过").assertExists()
    }

    @Test fun selectedSkillBelongsOnlyToOneSuccessfulAutoSend() {
        val sends = mutableListOf<RigRequest>()
        val state = RigResponse(phase = "idle", tool_policy = "review",
            skills = listOf(RigSkill(name = "example", description = "检查示例")))
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("test", listOf("/test"), { _, req ->
                    if (req.action == "send") {
                        sends.add(req)
                        if (sends.size == 1) error("synthetic failure")
                    }
                    state
                }, {}) {}
            }
        }
        ui.onNodeWithContentDescription("本轮技能").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextInput("帮我核对")
        ui.onNodeWithContentDescription("本轮技能").performClick()
        ui.onNodeWithText("检查示例").performClick()
        repeat(2) {
            ui.onNodeWithText("example").assertExists()
            ui.onNodeWithTag("composer_send_button").performClick()
            ui.waitForIdle()
            if (it == 0) ui.onNodeWithText("暂时无法连接 Rig", substring = true).assertExists()
        }
        ui.onNodeWithText("example").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performClick()
        ui.onNodeWithText("自动协作").performClick()
        ui.onNodeWithContentDescription("本轮技能").assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextInput("再来一次")
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle {
            assertEquals(listOf("example", "example", ""), sends.map { it.skill })
            assertEquals("帮我核对", sends.first().text)
            assertEquals("solo", sends.last().mode)
        }
    }

    @Test
    @Config(sdk = [30], qualifiers = "zh-rCN-w320dp-h640dp")
    fun compactSkillPickerSearchAndDraftStayInTheirWorkspace() {
        val skills = (1..9).map { RigSkill(name = "check-$it", description = "检查模块 $it") }
        val sent = mutableListOf<RigRequest>()
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("skill-folders", listOf("/one", "/two"), { _, req ->
                    if (req.action == "send") sent.add(req)
                    RigResponse(phase = "idle", tool_policy = "review", skills = skills)
                }, {}, {})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("检查一下")
        ui.onNodeWithText("逐次确认").assertIsDisplayed()
        ui.onNodeWithContentDescription("本轮技能").assertIsDisplayed().performClick()
        ui.onNodeWithTag("rig_skill_search").performTextInput("不存在")
        ui.onNodeWithText("没有匹配的技能").assertExists()
        ui.onNodeWithContentDescription("清空搜索").performClick()
        ui.onNodeWithTag("rig_skill_search").performTextInput("模块 9")
        ui.onNodeWithText("check-9").performClick()
        ui.onNodeWithText("check-9").assertIsDisplayed()
        ui.onNodeWithContentDescription("更多操作").performClick()
        ui.onNodeWithText("/two").performClick()
        ui.onNodeWithText("check-9").assertDoesNotExist()
        ui.onNodeWithContentDescription("更多操作").performClick()
        ui.onNodeWithText("/one").performClick()
        ui.onNodeWithText("check-9").assertIsDisplayed()
        ui.onNodeWithContentDescription("取消选择").performClick()
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle {
            assertEquals("", sent.single().skill)
            assertEquals("检查一下", sent.single().text)
        }
    }

    @Test fun deletedSkillDoesNotSilentlyBecomeAnAutomaticSend() {
        val sent = mutableListOf<RigRequest>()
        var skills = listOf(RigSkill(name = "deleted"))
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("missing-skill", listOf("/test"), { _, req ->
                    if (req.action == "send") {
                        sent.add(req)
                        if (sent.size == 1) {
                            skills = emptyList()
                            error("synthetic missing skill")
                        }
                    }
                    RigResponse(phase = "idle", tool_policy = "read", skills = skills)
                }, {}, {})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("保留我的问题")
        ui.onNodeWithContentDescription("本轮技能").performClick()
        ui.onNodeWithText("deleted").performClick()
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.onNodeWithText("所选技能已不可用，请取消或重新选择。").assertExists()
        ui.onNodeWithText("保留我的问题").assertExists()
        ui.onNodeWithText("deleted").performClick()
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle { assertEquals(listOf("deleted", ""), sent.map { it.skill }) }
    }

    @Test fun approvalShowsExactChangeAndReturnsItsTurnAndToken() {
        val requests = mutableListOf<RigRequest>()
        var snapshot = RigResponse(turn_id = "turn-test", phase = "approval", tool_policy = "review",
            active_tool = "edit", approval_id = "proposal-1", approval_preview = "note.md\n- old\n+ new")
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("test", listOf("/test"), { _, req ->
                    requests.add(req)
                    if (req.action == "approve") snapshot = RigResponse(phase = "idle", tool_policy = "review")
                    snapshot
                }, {}) {}
            }
        }
        ui.onNodeWithText("查看请求").performClick()
        ui.onNodeWithText(snapshot.approval_preview).assertExists()
        ui.onNodeWithText("仅允许这次").performClick()
        ui.runOnIdle {
            val approval = requests.single { it.action == "approve" }
            assertEquals("turn-test", approval.turn_id)
            assertEquals("proposal-1", approval.approval_id)
        }
        ui.onNode(hasSetTextAction()).performClick()
        ui.onNodeWithText("逐次确认").performClick()
        ui.onNodeWithText("只读").performClick()
        ui.onNodeWithText("只读").assertExists()
        ui.onNode(hasSetTextAction()).performTextInput("查找文件")
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle { assertEquals("read", requests.single { it.action == "send" }.tool_policy) }
        ui.onNode(hasSetTextAction()).performClick()
        ui.onNodeWithText("只读").performClick()
        ui.onNodeWithText("自动编辑").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("编辑文件")
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle { assertEquals("edit", requests.last { it.action == "send" }.tool_policy) }
        ui.onNode(hasSetTextAction()).performClick()
        ui.onNodeWithText("逐次确认").assertExists()
    }

    @Test fun suggestionsAreOptInAndPromotionKeepsBothIds() {
        val requests = mutableListOf<RigRequest>()
        val call = RigCall(turn_id = "turn-123", tool = "pi", session_id = "sid",
            conversation_id = "conv", status = "done", instruction = "核对")
        val snapshot = RigResponse(turn_id = call.turn_id, phase = "idle", calls = listOf(call),
            lines = listOf(RigLine(turn_id = call.turn_id, role = "assistant", text = "已派发"),
                RigLine(turn_id = call.turn_id, role = "tool", text = "read_conversation"),
                RigLine(turn_id = call.turn_id, role = "tool", text = "reflect_memory"),
                RigLine(turn_id = call.turn_id, role = "tool_error", text = "read_artifact"),
                RigLine(turn_id = call.turn_id, role = "memory_candidate", text = "偏好中文")))
        var opened: RigCall? = null
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("test", listOf("/test"), { _, req ->
                    requests.add(req)
                    when (req.action) {
                        "suggest" -> snapshot.copy(suggestions = listOf("模型返回的问题", "下一步", "第三个问题"))
                        "promote" -> snapshot.copy(calls = listOf(call.copy(status = "independent")))
                        else -> snapshot
                    }
                }, {}) { opened = it }
            }
        }
        ui.onNodeWithText("已派发").assertExists()
        ui.onNodeWithText("查阅 Agent 对话").assertExists()
        ui.onNodeWithText("综合项目记忆").assertExists()
        ui.onNodeWithText("读取文本产物").assertExists()
        ui.onNodeWithText("暂不可用").assertExists()
        ui.onNodeWithText("3 步工具调用").performClick()
        ui.onNodeWithText("暂不可用").assertDoesNotExist()
        ui.onNodeWithText("3 步工具调用").performClick()
        ui.onNodeWithText("暂不可用").assertExists()
        ui.runOnIdle { assertTrue(requests.all { it.action == "state" }) }
        ui.onNodeWithText("自动协作").assertDoesNotExist()
        ui.onNodeWithText("模型返回的问题").assertDoesNotExist()
        ui.runOnIdle { assertTrue(requests.none { it.action == "suggest" }) }
        ui.runOnIdle { assertTrue(requests.none { it.action == "remember" }) }
        ui.onNodeWithText("记住").performClick()
        ui.runOnIdle { assertEquals("偏好中文", requests.single { it.action == "remember" }.text) }
        ui.onNodeWithContentDescription("AI 推荐").performClick()
        val first = ui.onNode(hasText("模型返回的问题") and hasClickAction()).assertHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot()
        val second = ui.onNode(hasText("下一步") and hasClickAction()).assertHeightIsEqualTo(48.dp).getUnclippedBoundsInRoot()
        assertEquals(first.top, second.top)
        ui.onNode(hasSetTextAction()).performClick()
        ui.onNodeWithText("自动协作").assertExists()
        ui.onNodeWithText("转为独立会话").performClick()
        ui.onAllNodesWithText("转为独立会话").onLast().performClick()
        ui.runOnIdle {
            val sent = requests.single { it.action == "promote" }
            assertEquals("sid", sent.session_id)
            assertEquals("conv", sent.conversation_id)
            assertEquals(call.turn_id, sent.turn_id)
            assertEquals(call.copy(status = "independent"), opened)
        }
    }

    @Test fun editProfileAndMentionStillUsesToolId() {
        var sent = ""
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("synthetic-persona", listOf("/test"), { _, req ->
                    if (req.action == "send") sent = req.text
                    RigResponse(phase = "idle", tools = listOf("pi", "codex"))
                }, {}, {})
            }
        }
        ui.onNodeWithText("Pi").performClick()
        ui.onNodeWithContentDescription("Rive 机器兔").performClick()
        ui.onNodeWithText("预览动作 · 待机").performClick()
        ui.onNodeWithText("眨眼").performClick()
        ui.onNodeWithText("预览动作 · 眨眼").assertExists()
        ui.onNodeWithContentDescription("像素机器人").performClick()
        ui.onNodeWithText("预览动作 · 待机").performClick()
        ui.onNodeWithText("招手").performClick()
        ui.onNodeWithText("预览动作 · 招手").assertExists()
        ui.onNodeWithContentDescription("形象 3").performClick()
        ui.onNodeWithText("昵称").performTextReplacement("小禾")
        ui.onNodeWithText("保存形象").performClick()
        ui.onNodeWithText("小禾").assertExists()
        ui.onNode(hasSetTextAction()).performTextInput("@小")
        ui.onNodeWithText("小禾 · pi").performClick()
        ui.onNodeWithTag("composer_send_button").performClick()
        ui.runOnIdle { assertEquals("@pi ", sent) }
    }

    @Test fun keepsDraftWhenSwitchingFolders() {
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("folders", listOf("/one", "/two"), { _, _ -> RigResponse(phase = "idle") }, {}, {})
            }
        }
        ui.onNode(hasSetTextAction()).performTextInput("只属于第一个目录")
        ui.onNodeWithText("自动协作").performClick()
        ui.onNodeWithContentDescription("更多操作").performClick()
        ui.onNodeWithText("/two").performClick()
        ui.onNodeWithText("只属于第一个目录").assertDoesNotExist()
        ui.onNodeWithContentDescription("更多操作").performClick()
        ui.onNodeWithText("/one").performClick()
        ui.onNodeWithText("只属于第一个目录").assertExists()
        ui.onNodeWithText("独立回答").assertExists()
    }

    @Test fun scrollingBackPausesFollowingUntilReturnToLatest() {
        var reads = 0
        val updated = CompletableDeferred<RigResponse>()
        val lines = (1..25).map { RigLine(turn_id = "t$it", role = "user", text = "示例消息 $it") }
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("reading", listOf("/test"), { _, _ ->
                    if (reads++ == 0) RigResponse(phase = "working", lines = lines) else updated.await()
                }, {}, {})
            }
        }
        ui.onNodeWithText("示例消息 25").assertIsDisplayed()
        ui.onNodeWithTag("rig_transcript").performTouchInput { swipeDown() }
        ui.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
        updated.complete(RigResponse(phase = "idle", lines = lines + RigLine(turn_id = "t26", role = "user", text = "新的消息")))
        ui.mainClock.advanceTimeBy(1200)
        ui.onNodeWithText("新的消息").assertIsNotDisplayed()
        ui.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed().performClick()
        ui.onNodeWithText("新的消息").assertIsDisplayed()
        ui.onNodeWithTag("scroll_to_bottom_button").assertDoesNotExist()
    }

    @Test fun interruptRequiresConfirmationAndKeepsSession() {
        val call = RigCall(turn_id = "turn-a", tool = "pi", session_id = "sid", conversation_id = "conv",
            status = "working", instruction = "检查")
        val snapshot = RigResponse(phase = "idle", calls = listOf(call),
            lines = listOf(RigLine(turn_id = call.turn_id, role = "assistant", text = "已派发")))
        val sent = mutableListOf<RigRequest>()
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                RigWorkspace("interrupt", listOf("/test"), { _, request ->
                    if (request.action == "interrupt") sent.add(request)
                    snapshot
                }, {}, {})
            }
        }
        ui.onNodeWithContentDescription("中断执行").performClick()
        ui.onNodeWithText("取消").performClick()
        ui.runOnIdle { assertTrue(sent.isEmpty()) }
        ui.onNodeWithContentDescription("中断执行").performClick()
        ui.onNodeWithText("中断执行").performClick()
        ui.runOnIdle {
            assertEquals(call.turn_id, sent.single().turn_id)
            assertEquals(call.session_id, sent.single().session_id)
            assertEquals(call.conversation_id, sent.single().conversation_id)
        }
    }
}
