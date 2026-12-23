package dev.ddgrcf.sidekick

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import dev.ddgrcf.sidekick.ui.LocalSessionNotices
import dev.ddgrcf.sidekick.ui.SessionNoticeLayer
import dev.ddgrcf.sidekick.ui.SessionNotices
import dev.ddgrcf.sidekick.ui.HandoverFeedback
import dev.ddgrcf.sidekick.data.HandoverInbox
import dev.ddgrcf.sidekick.data.HandoverReceipt
import dev.ddgrcf.sidekick.ui.DownloadNotice
import dev.ddgrcf.sidekick.ui.DownloadRow
import dev.ddgrcf.sidekick.ui.ToolIcon
import dev.ddgrcf.sidekick.ui.ToolVisuals
import dev.ddgrcf.sidekick.ui.DownloadRecord
import dev.ddgrcf.sidekick.ui.DownloadRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.ansi.AnsiParser
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelayDevice
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.core.llm.InstalledLocalModel
import dev.ddgrcf.sidekick.core.llm.LocalModelCatalog
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.data.SummaryStreamState
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.proto.v1.Backend
import dev.ddgrcf.sidekick.proto.v1.Conversation
import dev.ddgrcf.sidekick.proto.v1.HostDirEntry
import dev.ddgrcf.sidekick.proto.v1.Key
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.ToolInfo
import dev.ddgrcf.sidekick.proto.v1.Workspace
import dev.ddgrcf.sidekick.service.PushDistributorInfo
import dev.ddgrcf.sidekick.service.UnifiedPushManager
import dev.ddgrcf.sidekick.ui.BridgeContent
import dev.ddgrcf.sidekick.ui.BtwBottomSheet
import dev.ddgrcf.sidekick.ui.ConversationSummarySheet
import dev.ddgrcf.sidekick.ui.DemoPreviewFlow
import dev.ddgrcf.sidekick.ui.DockedUserInputCard
import dev.ddgrcf.sidekick.ui.HomeContent
import dev.ddgrcf.sidekick.ui.LoginContent
import dev.ddgrcf.sidekick.ui.PairContent
import dev.ddgrcf.sidekick.ui.SessionContent
import dev.ddgrcf.sidekick.ui.SessionSettingsBottomSheet
import dev.ddgrcf.sidekick.ui.SettingsContent
import dev.ddgrcf.sidekick.ui.WorkspaceContextSheet
import dev.ddgrcf.sidekick.ui.clampThinkingLevel
import dev.ddgrcf.sidekick.ui.resolveActiveThinkingLevels
import dev.ddgrcf.sidekick.vm.confirmsSelection
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import dev.ddgrcf.sidekick.ui.thinkingEffortAccentColor
import dev.ddgrcf.sidekick.vm.AgentDefaultUi
import dev.ddgrcf.sidekick.vm.BtwSheetState
import dev.ddgrcf.sidekick.vm.BtwTurnUi
import dev.ddgrcf.sidekick.vm.ContextUsageUi
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.ModelOptionUi
import dev.ddgrcf.sidekick.vm.InteractiveDialogOptionUi
import dev.ddgrcf.sidekick.vm.InteractiveDialogState
import dev.ddgrcf.sidekick.vm.NvimHandoverState
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.PendingAttachment
import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import dev.ddgrcf.sidekick.vm.QuotaWindowUi
import dev.ddgrcf.sidekick.vm.QuotedMessage
import dev.ddgrcf.sidekick.vm.RuntimeAnswerInput
import dev.ddgrcf.sidekick.vm.RuntimeModeUi
import dev.ddgrcf.sidekick.vm.RuntimeQuestionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestOptionUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.SlashCommandSourceUi
import dev.ddgrcf.sidekick.vm.SlashCommandSuggestion
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.TranscriptLoadState
import dev.ddgrcf.sidekick.vm.WorkspaceContextUi
import dev.ddgrcf.sidekick.vm.ChangedFileUi
import dev.ddgrcf.sidekick.vm.DiagnosticItemUi
import dev.ddgrcf.sidekick.vm.WorkspaceFileSuggestion
import dev.ddgrcf.sidekick.vm.WorkspacePickerUiState
import dev.ddgrcf.sidekick.vm.coreBuiltinSlashCommands
import dev.ddgrcf.sidekick.vm.findNvimMuxSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AppUiTest {
    @Test
    fun inkThemeKeepsTextAndControlsReadableInBothModes() {
        val dark = androidx.compose.runtime.mutableStateOf(false)
        lateinit var colors: androidx.compose.material3.ColorScheme
        lateinit var extras: dev.ddgrcf.sidekick.ui.theme.SidekickExtendedColors
        composeRule.setContent {
            SidekickTheme(darkTheme = dark.value) {
                colors = androidx.compose.material3.MaterialTheme.colorScheme
                extras = dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras.colors
            }
        }
        for (night in listOf(false, true)) {
            composeRule.runOnIdle { dark.value = night }
            composeRule.runOnIdle {
                assertEquals(night, extras.isDark)
                assertEquals(androidx.compose.ui.graphics.Color(if (night) 0xFF131416 else 0xFFFBFAF7), colors.background)
                val pairs = listOf(
                    colors.onBackground to colors.background,
                    colors.onPrimary to colors.primary,
                    colors.secondary to colors.background,
                    colors.secondary to colors.surfaceContainerLow,
                    colors.secondary to colors.surfaceContainerHigh,
                    colors.secondary to colors.secondaryContainer,
                    colors.onSecondaryContainer to colors.secondaryContainer,
                    colors.onSurfaceVariant to colors.surfaceContainerLow,
                    colors.onErrorContainer to colors.errorContainer,
                    extras.onUserBubble to extras.userBubble,
                    extras.codeText to extras.codeBg,
                )
                for ((text, surface) in pairs) {
                    val a = text.luminance() + 0.05f
                    val b = surface.luminance() + 0.05f
                    assertTrue("$text on $surface", maxOf(a, b) / minOf(a, b) >= 4.5f)
                }
            }
        }
    }

    @Test
    fun chatKeepsOneSummaryLineForTheActiveModel() {
        var opened = false
        val windows = listOf(
            QuotaWindowUi("Claude/GPT 5h", 99, 300, 1900000000L),
            QuotaWindowUi("Gemini 5h", 0, 300, 1890000000L),
            QuotaWindowUi("Gemini 7d", 30, 10080, 1890500000L),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.SessionTitleDetailsOverlay(
                    visible = true, sessionId = "agy", connectionState = ConnectionState.CONNECTED,
                    onOpenUsage = { opened = true },
                    isDemo = false, sessionConfig = SessionConfigUi(model = "gemini", quota = QuotaInfoUi(windows = windows)),
                )
            }
        }
        composeRule.onNodeWithText("5h 剩100% · 7d 剩70%").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(opened) }
        composeRule.onNodeWithText("重置", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Claude/GPT", substring = true).assertDoesNotExist()
    }

    @Test
    fun modelPickerKeepsResetTimesWithTheirWindowsAfterReordering() {
        val now = java.time.Instant.now().epochSecond
        val gemini = listOf(
            QuotaWindowUi("Gemini 5h", 0, 300, now + 18000),
            QuotaWindowUi("Gemini 7d", 94, 10080, now + 259200),
        )
        val other = listOf(
            QuotaWindowUi("Claude/GPT 5h", 20, 300, now + 3600),
            QuotaWindowUi("Claude/GPT 7d", 50, 10080, now + 432000),
        )
        var cfg by mutableStateOf(SessionConfigUi(model = "claude", quota = QuotaInfoUi(windows = other + gemini)))
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(config = cfg, onSelectModel = {}, onSelectThinking = {},
                    onSelectRuntimeMode = {}, onDismiss = {})
            }
        }
        fun checkRow(window: QuotaWindowUi) {
            val label = composeRule.onNodeWithText(window.label, substring = true).fetchSemanticsNode().boundsInRoot
            val reset = dev.ddgrcf.sidekick.ui.formatQuotaResetTime(window.resetsAtUnixSec)
            val time = composeRule.onNodeWithText(reset).fetchSemanticsNode().boundsInRoot
            assertEquals(window.label, label.center.y, time.center.y, 2f)
        }
        (gemini + other).forEach(::checkRow)
        composeRule.runOnIdle {
            cfg = cfg.copy(model = "gemini", quota = QuotaInfoUi(windows = gemini + other.map {
                it.copy(usedPercent = 0, resetsAtUnixSec = 0)
            }))
        }
        gemini.forEach(::checkRow)
        other.forEach {
            composeRule.onNodeWithText(dev.ddgrcf.sidekick.ui.formatQuotaResetTime(it.resetsAtUnixSec)).assertDoesNotExist()
        }
    }

    @Test
    fun csvPreviewRendersCellsAndCopiesTheOriginalSource() {
        val raw = "城市,标签\n广州,\"骑行,路线\""
        var copied = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.HtmlPreviewDialog(
                    lang = "csv", code = raw, onCopy = { copied = raw }, onDismiss = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("广州").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("骑行,路线").assertExists()
        composeRule.onNodeWithContentDescription("复制源码").performClick()
        assertEquals(raw, copied)
        composeRule.onNodeWithText("源码").performClick()
        composeRule.onNodeWithTag("document_source").assertIsDisplayed()
    }

    @Test
    fun switchedModelShowsWindowBeforeFirstUsage() {
        var usage by mutableStateOf<ContextUsageUi?>(null)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.SessionUsageSection(
                    usage = usage, quota = null, isRunning = false,
                    onCompactContext = null, onRefreshUsage = null,
                )
            }
        }
        composeRule.runOnIdle { usage = ContextUsageUi(maxTokens = 200_000L) }
        composeRule.onNodeWithText("— / 200k").assertIsDisplayed()
        composeRule.runOnIdle { usage = ContextUsageUi(20_000L, 200_000L, 10) }
        composeRule.onNodeWithText("20k / 200k (10%)").assertIsDisplayed()
        composeRule.onNodeWithText("— / 200k").assertDoesNotExist()
    }

    @Test
    fun switchingModelUsesConfirmedSessionCapabilities() {
        val models = listOf(
            ModelOptionUi("basic", reasoning = false, current = true),
            ModelOptionUi("advanced", reasoning = false),
        )
        val old = SessionConfigUi(sessionId = "s", model = "basic", availableModels = models)
        val next = old.copy(model = "advanced", availableThinkingLevels = listOf("low", "high"), thinkingLevel = "high")
        assertEquals(emptyList<String>(), resolveActiveThinkingLevels(old))
        assertEquals(listOf("low", "high"), resolveActiveThinkingLevels(next))
        assertEquals(false, old.confirmsSelection("s", "advanced", ""))
        assertEquals(false, next.confirmsSelection("other", "advanced", ""))
        assertEquals(false, next.confirmsSelection("s", "", "low"))
        assertEquals(true, next.confirmsSelection("s", "advanced", "high"))
        assertEquals(emptyList<String>(), resolveActiveThinkingLevels(next.copy(availableThinkingLevels = emptyList())))
    }

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(sdk = [30])
    fun agentMarksRenderAtListSizeWithoutFallingBackToShell() {
        val names = listOf("codex", "openai", "devin", "opencode", "claude", "pi", "agy", "grok", "omp")
        assertEquals(names.size, names.mapNotNull(ToolVisuals::brandResource).distinct().size)
        assertEquals(ToolVisuals.brandResource("agy"), ToolVisuals.brandResource("Antigravity"))
        assertEquals(R.drawable.ic_agent_opencode, ToolVisuals.brandResource(" OpenCode "))
        assertNull(ToolVisuals.brandResource("shell"))
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Row {
                    names.forEach { ToolIcon(it) }
                }
            }
        }
        names.forEach { composeRule.onNodeWithContentDescription(it).assertIsDisplayed() }
    }

    @Test
    @Config(sdk = [30])
    fun workspaceEntryStaysClickableWhenContextIsLate() {
        var clicks = 0
        var workspace by mutableStateOf<dev.ddgrcf.sidekick.vm.WorkspaceContextUi?>(null)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.HeaderWorkspacePill(workspace, null, { clicks++ })
            }
        }
        composeRule.onNodeWithTag("header_workspace_pill").assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(1, clicks)
            workspace = dev.ddgrcf.sidekick.vm.WorkspaceContextUi(cwd = "/project", gitBranch = "main")
        }
        composeRule.onNodeWithText("main").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [30])
    fun quotaPlaceholderChangesWithoutShowingLoadingCopy() {
        var loading by mutableStateOf(true)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.QuotaPlaceholder(loading)
            }
        }
        composeRule.onNodeWithContentDescription("正在查询额度").assertIsDisplayed()
        composeRule.onNodeWithText("查询中…").assertDoesNotExist()
        composeRule.runOnIdle { loading = false }
        composeRule.onNodeWithContentDescription("暂无额度数据").assertIsDisplayed()
        composeRule.onNodeWithText("—", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @Config(sdk = [30])
    fun directoryAloneNeedsNoPlaceholderOrExtraTap() {
        var opens = 0
        val start = System.currentTimeMillis()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.HeaderWorkspacePill(WorkspaceContextUi(cwd = "/tmp/project"), start, { opens++ })
            }
        }
        val pill = composeRule.onNodeWithTag("header_workspace_pill")
        pill.performTouchInput { click(center) }
        composeRule.onNodeWithText("project").assertIsDisplayed()
        composeRule.onNodeWithText("工作区详情").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    @Config(sdk = [30])
    fun workspaceBranchOpensDirectlyWithoutExpanding() {
        var opens = 0
        val workspace = WorkspaceContextUi(cwd = "/workspace/project", gitBranch = "main")
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.HeaderWorkspacePill(workspace, null, { opens++ })
            }
        }
        composeRule.onNodeWithText("main").assertIsDisplayed()
        composeRule.onNodeWithText("project").assertDoesNotExist()
        composeRule.onNodeWithTag("header_workspace_pill").performClick()
        composeRule.onNodeWithText("project").assertDoesNotExist()
        composeRule.onNodeWithText("main").assertIsDisplayed()
        assertEquals(1, opens)
    }

    @Test
    @Config(sdk = [30])
    fun imageCaptionReplacesFilenameAndSizeWithoutBlockingPreview() {
        val media = UiPart.Media("gallery", "image", "image/png", "shell.png", 1024L, caption = "整体三面板布局")
        val path = "/test/gallery-shell.png"
        val key = requireNotNull(dev.ddgrcf.sidekick.ui.mediaBitmapCacheKey(path, null, null, 1080))
        dev.ddgrcf.sidekick.ui.RenderCaches.putBitmap(key, android.graphics.Bitmap.createBitmap(320, 180, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap())
        var opens = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.MediaPartCard(
                    media, path, onAutoFetch = { error("cached") }, onOpenImage = { opens++ }, onOpenVideo = {},
                )
            }
        }
        composeRule.onNodeWithText("shell.png").assertDoesNotExist()
        composeRule.onNodeWithText(dev.ddgrcf.sidekick.ui.formatByteSize(1024L)).assertDoesNotExist()
        composeRule.onNodeWithText("整体三面板布局").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    @Config(sdk = [30])
    fun largeVideoKeepsPlayAndDurationWithoutAutoDownloading() {
        val media = UiPart.Media("movie", "video", "video/mp4", "demo.mp4", 4000000L,
            durationMs = 12000L, caption = "操作演示")
        var opens = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                dev.ddgrcf.sidekick.ui.MediaPartCard(
                    media, null, onAutoFetch = { error("large video") }, onOpenImage = {}, onOpenVideo = { opens++ },
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithText("操作演示").assertIsDisplayed()
        composeRule.onNodeWithText("demo.mp4").assertDoesNotExist()
        composeRule.onNodeWithText(dev.ddgrcf.sidekick.ui.formatDuration(12000L)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("视频预览").performClick()
        composeRule.runOnIdle { assertEquals(1, opens) }
    }

    @Test
    @Config(sdk = [30])
    fun largeDocumentWaitsForTapAndRequestsOnce() {
        val media = dev.ddgrcf.sidekick.data.UiPart.Media(
            "file-doc", "file", "text/html", "gallery.html", 524289L,
        )
        var requests = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.DocumentAttachment(
                    media, "html", null, false, null, { requests++ }, {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { assertEquals(0, requests) }
        composeRule.onNodeWithText("点按查看").performClick()
        composeRule.onNodeWithText("准备好后自动打开").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    @Config(sdk = [30])
    fun documentCardIsBoundedAndCopiesOriginalFromEitherMode() {
        val source = "<svg viewBox='0 0 100 100'><circle r='20'/></svg>"
        val copies = mutableListOf<String>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.MarkdownContent(
                    "```svg\n$source\n```", androidx.compose.ui.graphics.Color.Black, { copies += it },
                )
            }
        }
        val thumbnail = composeRule.onNodeWithTag("document_thumbnail")
        composeRule.onNodeWithText("复制源码").performClick()
        composeRule.onNodeWithText("全屏").assertDoesNotExist()
        thumbnail.assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("html_preview_dialog").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("复制源码").performClick()
        composeRule.onNodeWithText("源码").performClick()
        composeRule.onNodeWithTag("document_source").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("复制源码").performClick()
        assertEquals(listOf(source, source, source), copies.map { it.trimEnd() })
        composeRule.onNodeWithText("预览").performClick()
        composeRule.onNodeWithContentDescription("关闭预览").performClick()
        thumbnail.assertIsDisplayed()
    }

    @Test
    fun markdownThumbnailHasNoNestedCopyAction() {
        var opened = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.DocumentThumbnail("md", "```kt\nval n = 1\n```") { opened = true }
            }
        }
        composeRule.onNodeWithText("复制代码").assertDoesNotExist()
        composeRule.onNodeWithTag("document_thumbnail").performClick()
        assertTrue(opened)
    }

    @Test
    fun loginScreenTriggersGitHubLogin() {
        var clicked = false
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                LoginContent(
                    relayUrl = "https://relay.example.com",
                    loading = false,
                    error = null,
                    onRelayUrlChange = {},
                    onConnect = { clicked = true },
                )
            }
        }
        composeRule.onNodeWithText(if (BuildConfig.OFFICIAL) "Docklet" else "Docklet Rust Lab").assertIsDisplayed()
        composeRule.onNodeWithText("使用 GitHub 登录").performClick()
        assertTrue(clicked)
    }

    @Test
    fun loginScreenDisablesRepeatedConnectionsAndOffersOfflinePreview() {
        var preview = false
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                LoginContent(
                    relayUrl = "https://relay.example.com",
                    loading = true,
                    error = null,
                    onRelayUrlChange = {},
                    onConnect = { error("unexpected connection") },
                    onDemoPreviewClick = { preview = true },
                )
            }
        }
        composeRule.onNodeWithText("正在连接…").assertIsNotEnabled()
        composeRule.onNodeWithText("离线预览界面").performClick()
        assertTrue(preview)
    }

    @Test
    fun lightThemeRendersHomeAndBridgeEmptyStates() {
        val bridge = RelayDevice(id = "b1", kind = "bridge", name = "mac-mini", pubkey = "AAAA", online = true)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                HomeContent(
                    connectionState = ConnectionState.CONNECTED,
                    bridges = listOf(bridge),
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = {},
                    onOpenPair = {},
                    onOpenSettings = {},
                )
            }
        }
        composeRule.onNodeWithText("我的电脑").assertIsDisplayed()
        composeRule.onNodeWithText("已连接").assertIsDisplayed()
        composeRule.onNodeWithText("mac-mini").assertIsDisplayed()
    }

    @Test
    fun homeEmptyStateShowsPairCtaInLightTheme() {
        var pairClicked = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                HomeContent(
                    connectionState = ConnectionState.OFFLINE,
                    bridges = emptyList(),
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = {},
                    onOpenPair = { pairClicked = true },
                    onOpenSettings = {},
                )
            }
        }
        composeRule.onNodeWithText("尚未配对电脑").assertIsDisplayed()
        composeRule.onNodeWithText("扫码添加电脑").performClick()
        assertTrue(pairClicked)
    }

    @Test
    fun sessionRefreshKeepsListAndHeaderInPlaceAcrossSyncAndReordering() {
        fun session(i: Int) = SessionEntity("b", "sid$i", "codex", "/repo", "Task $i", "c$i", true, 1000L, 1000L)
        var sessions by mutableStateOf(List(80, ::session))
        var loading by mutableStateOf(false)
        var syncing by mutableStateOf(false)
        var pulling by mutableStateOf(false)
        var pulls = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(
                    bridgeName = "workstation", sessions = sessions, history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null,
                    loading = loading, syncingHistory = syncing, pullRefreshing = pulling,
                    onBack = {}, onRefresh = { pulls++; pulling = true; loading = true; syncing = true },
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> },
                )
            }
        }
        fun top(label: String) = composeRule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top
        val list = composeRule.onNode(hasScrollToIndexAction())
        val header = top("workstation")
        val first = top("Task 0")
        list.performTouchInput { swipeDown() }
        composeRule.runOnIdle { assertEquals(1, pulls) }
        assertEquals(first, top("Task 0"), 0.1f)
        composeRule.runOnIdle { loading = false; pulling = false }
        assertEquals(first, top("Task 0"), 0.1f)
        composeRule.runOnIdle { sessions = listOf(session(80)) + sessions; syncing = false }
        assertEquals(first, top("Task 80"), 0.1f)
        composeRule.runOnIdle { loading = true }
        assertEquals(first, top("Task 80"), 0.1f)
        composeRule.runOnIdle { loading = false }
        list.performScrollToIndex(22)
        val anchor = top("Task 20")
        composeRule.runOnIdle { sessions = listOf(session(81)) + sessions; syncing = true }
        assertEquals(anchor, top("Task 20"), 0.1f)
        assertEquals(header, top("workstation"), 0.1f)
    }

    @Test
    fun historySyncIndicatorDoesNotMoveTheFirstRow() {
        var syncing by mutableStateOf(false)
        val history = List(40) { HistoryEntity("b", "id$it", "codex", "/repo", "History $it", null, 1000L, null) }
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(
                    bridgeName = "workstation", sessions = emptyList(), history = history,
                    tools = emptyList(), workspaces = emptyList(), error = null, syncingHistory = syncing,
                    onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("全部历史 (40)").performClick()
        fun first() = composeRule.onNodeWithText("History 0").fetchSemanticsNode().boundsInRoot.top
        val baseline = first()
        composeRule.runOnIdle { syncing = true }
        assertEquals(baseline, first(), 0.1f)
        composeRule.runOnIdle { syncing = false }
        assertEquals(baseline, first(), 0.1f)
    }

    @Test
    fun bridgeScreenRendersSessionsAndHistory() {
        val sessions = listOf(
            SessionEntity("b1", "codex 59bb842411d", "codex", "/repo", "Fix bug", "c1", true, 1000L, 1000L),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(
                    bridgeName = "workstation",
                    sessions = sessions,
                    history = emptyList(),
                    tools = emptyList(),
                    workspaces = emptyList(),
                    error = null,
                    onBack = {},
                    onRefresh = {},
                    onClickSession = {},
                    onClickHistory = {},
                    onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("Fix bug").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("空闲").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("搜索会话").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("not-found")
        composeRule.onNodeWithText("会话 (0)").assertIsDisplayed()
        composeRule.onNodeWithText("没有匹配的会话").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("关闭搜索").performClick()
        composeRule.onNodeWithText("Fix bug").assertIsDisplayed()
    }

    @Test
    fun closedPiKeepsTranscriptAndOffersResumeInsteadOfSending() {
        var resumed = false
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "Pi", tool = "pi", structuredHistory = true, live = false,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b", "c", 1, "ROLE_USER", "[]", createdMs = 1L, model = null)),
                    decodeParts = { listOf(UiPart.Text("保留历史")) },
                    screenLines = emptyList(), screenRevision = 0L,
                    toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> error("不应向已关闭会话发送") },
                    onSendKey = {}, onFocusChanged = {},
                    onResumeConversation = { resumed = true },
                )
            }
        }
        composeRule.onNodeWithText("会话已关闭").assertIsDisplayed()
        composeRule.onNodeWithText("保留历史").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("发送").assertDoesNotExist()
        composeRule.onNodeWithText("恢复会话").performClick()
        assertEquals(true, resumed)
    }

    @Test
    fun historyPreviewDoesNotAttachUntilExplicitResume() {
        val entry = HistoryEntity("b", "c", "pi", "/repo", "Pi", null, 1L, "live-sid")
        val route = dev.ddgrcf.sidekick.nav.historyPreview(entry)
        assertEquals(route, dev.ddgrcf.sidekick.nav.historyPreview(entry.copy(liveSid = null)))
        assertEquals(false, route.pendingResume)
        assertEquals(true, route.historyOnly)
        assertEquals("/repo", route.resumeCwd)
        var resumes = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = route.title, tool = route.tool, structuredHistory = route.structuredHistory,
                    historyOnly = route.historyOnly, connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b", "c", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = null)),
                    decodeParts = { listOf(UiPart.Text("历史正文")) },
                    screenLines = emptyList(), screenRevision = 0L,
                    toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> error("只读预览不能发送") },
                    onSendKey = {}, onFocusChanged = {},
                    onResumeConversation = { resumes++ },
                )
            }
        }
        composeRule.onNodeWithText("历史记录").assertIsDisplayed()
        composeRule.onNodeWithText("历史正文").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("复制回复").assertExists()
        composeRule.onNodeWithContentDescription("引用回复").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("发送").assertDoesNotExist()
        assertEquals(0, resumes)
        composeRule.onNodeWithText("恢复会话").performClick()
        assertEquals(1, resumes)
    }

    @Test
    fun staleHistorySessionIsNeverUsedForResume() {
        val entry = HistoryEntity("b", "c", "pi", "/repo", null, null, 1L, "old")
        val old = SessionEntity("b", "old", "pi", "/repo", null, "c", false, 1L, 1L)
        fun target(vararg rows: SessionEntity) =
            dev.ddgrcf.sidekick.vm.liveConversations(rows.toList())[dev.ddgrcf.sidekick.vm.ConversationKey(entry.bridgeId, entry.tool, entry.convId)]
        val resumed = old.copy(live = true, sid = "new")
        assertEquals(null, target(old, resumed.copy(convId = "other"), resumed.copy(tool = "codex"),
            resumed.copy(bridgeId = "another"), resumed.copy(convId = null)))
        assertEquals(resumed, target(old, resumed))
    }

    @Test
    fun sessionInputBarDispatchesInputAndKeysAndHidesChatForAgy() {
        var sentInput: Pair<String, Boolean>? = null
        var sentKey: Key? = null

        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "antigravity",
                    structuredHistory = false,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_USER", "[]", createdMs = 1L, model = null)),
                    decodeParts = { listOf(UiPart.Text("hidden")) },
                    screenLines = AnsiParser.parse("\u001B[32magy ready\u001B[0m"),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { t, s -> sentInput = t to s },
                    onSendKey = { k -> sentKey = k },
                    onFocusChanged = {},
                )
            }
        }

        // Unified Chat-only UI even when structuredHistory=false; no Terminal tab or keycap bar.
        composeRule.onNodeWithText("Chat").assertDoesNotExist()
        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
        composeRule.onNodeWithText("本地正在输入…").assertDoesNotExist()

        // Input field + Send emits InputRequest(submit=true).
        composeRule.onNodeWithText("输入指令…").performTextInput("hello")
        composeRule.onNodeWithContentDescription("发送").performClick()
        assertEquals("hello" to true, sentInput)
    }

    @Test
    fun sessionChatRendersMarkdownCodeBlockAndToolCallInLightTheme() {
        val parts = listOf(
            UiPart.Text("Here is the patch:\n```kotlin\nval x = 1\n```"),
            UiPart.ToolCall("t1", "bash", """{"cmd":"ls"}""", "TOOL_CALL_STATUS_DONE"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = "gpt-5")),
                    decodeParts = { parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
        composeRule.onNodeWithText("kotlin").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("val x = 1").performScrollTo().assertIsDisplayed()
        // Timeline layout: the tool step is a first-class row, so no aggregate summary needs
        // to be tapped open before the command becomes visible.
        composeRule.onNodeWithText("运行命令").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("ls").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sessionChatRendersMarkdownTableQuoteAndCopyCheckmark() {
        val parts = listOf(
            UiPart.Text(
                """
                | 字段 | 说明 |
                | --- | --- |
                | ack_seq | 增量续传游标 |

                > 断线重连后自动从断点恢复
                """.trimIndent(),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = "gpt-5")),
                    decodeParts = { parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithText("ack_seq").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("增量续传游标").assertIsDisplayed()
        composeRule.onNodeWithText("断线重连后自动从断点恢复").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("复制回复").performScrollTo().performClick()
        composeRule.onNodeWithText("已复制").assertIsDisplayed()
    }

    @Test
    fun sessionChatNoLongerLeaksMarkdownMarkers() {
        val md = listOf(
            "#### 四级标题",
            "",
            "+ 加号项目",
            "1) 括号编号",
            "- [x] 已完成事项",
            "",
            "___",
            "",
            "| a | b | c |",
            "|---|---|",
            "| 表格一 | 表格二 | 表格三 |",
        ).joinToString("\n")
        val parts = listOf(UiPart.Text(md))
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = "gpt-5")),
                    decodeParts = { parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("四级标题").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("#### 四级标题").assertDoesNotExist()
        composeRule.onNodeWithText("加号项目").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("括号编号").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("\u2611").assertExists()
        composeRule.onNodeWithText("表格一").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("表格三").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("___", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("|", substring = true).assertDoesNotExist()
    }

    @Test
    fun onlyTopPreviewShowsSessionNotice() {
        var nested by mutableStateOf(true)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val notices = androidx.compose.runtime.remember { SessionNotices(scope) }
                androidx.compose.runtime.CompositionLocalProvider(LocalSessionNotices provides notices) {
                    SessionNoticeLayer {
                        if (nested) SessionNoticeLayer { androidx.compose.material3.Text("预览") }
                    }
                }
                androidx.compose.runtime.LaunchedEffect(notices) { notices.show("已复制源码") }
            }
        }
        composeRule.onAllNodesWithText("已复制源码").assertCountEquals(1)
        composeRule.runOnIdle { nested = false }
        composeRule.onAllNodesWithText("已复制源码").assertCountEquals(1)
    }

    @Test
    fun downloadNoticesOfferOnlyTheRelevantAction() {
        val request = DownloadRequest("b1", "c1", "report.pdf")
        val saved = DownloadRow(DownloadRecord(request, uri = "content://report"),
            dev.ddgrcf.sidekick.vm.FileDownloadUi(), "已保存")
        assertEquals("查看", DownloadNotice(saved).action)
        assertEquals("已保存 report.pdf", DownloadNotice(saved).text)
        val failed = DownloadRow(DownloadRecord(request), saved.progress.copy(error = "timeout"), "")
        assertEquals("重试", DownloadNotice(failed).action)
        assertEquals("report.pdf · 连接超时，请重试", DownloadNotice(failed).text)
        assertEquals(null, DownloadNotice(saved, "没有文件访问权限").action)
    }

    @Test
    fun outsideWorkspaceShowsOneActionableErrorAndDraftOnly() {
        val path = "/tmp/pelican-bike.html"
        val failure = dev.ddgrcf.sidekick.vm.FileDownloadUi(
            relPath = path, name = "pelican-bike.html", error = "path is outside configured workspaces",
        )
        val request = DownloadRequest("b1", "c1", failure.name, path = path)
        val row = DownloadRow(DownloadRecord(request, outsideWorkspace = true), failure, "")
        val notices = kotlinx.coroutines.flow.flowOf(DownloadNotice(row))
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "workspace", tool = "codex", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = null)),
                    decodeParts = { listOf(UiPart.Text("[网页](file://$path)")) },
                    screenLines = emptyList(), screenRevision = 0L, toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> error("must not automatically send") }, onSendKey = {}, onFocusChanged = {},
                    fileDownloads = mapOf(path to failure),
                    downloadNotices = notices,
                )
            }
        }
        composeRule.onAllNodesWithText("pelican-bike.html · 文件不在授权工作区内").assertCountEquals(1)
        composeRule.onNodeWithText("path is outside", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("重试").assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextInput("原文")
        composeRule.onNodeWithText("请重发").performClick()
        composeRule.onNode(hasSetTextAction()).assertTextContains("原文\n请把「pelican-bike.html」放到当前工作区内，以附件卡片重新发送。")
        composeRule.onNodeWithText("请重发").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w420dp-h840dp")
    fun standaloneQuoteKeepsItsLeadingIconInsideTheStrip() {
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "quote", tool = "codex", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b", "c", 1, "ROLE_ASSISTANT", "a", createdMs = 1L, model = "Codex")),
                    decodeParts = { listOf(UiPart.Text("这是需要引用的内容")) },
                    screenLines = emptyList(), screenRevision = 0L,
                    toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("引用回复").performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("继续")
        val strip = composeRule.onNodeWithTag("composer_pending_strip").fetchSemanticsNode().boundsInRoot
        val author = composeRule.onNodeWithText("引用 Codex", useUnmergedTree = true).fetchSemanticsNode()
        val inset = with(composeRule.density) { (author.positionInRoot.x - strip.left).toDp() }
        assertTrue("引用左侧空间不足，实际为 $inset", inset >= 31.dp)
        composeRule.onNodeWithContentDescription("取消引用").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("composer_pending_strip").assertDoesNotExist()
    }

    @Test
    fun quoteAndMixedAttachmentsShareOneStripAndCanBeRemovedIndependently() {
        var files by mutableStateOf(MediaKind.entries.mapIndexed { index, kind ->
            PendingAttachment(id = "p$index", uri = "content://demo/$index", name = "item-$index",
                mimeType = "application/octet-stream", sizeBytes = 20, kind = kind)
        })
        var submitted = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "mixed", tool = "codex", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b", "c", 1, "ROLE_ASSISTANT", "a", createdMs = 1L, model = "Codex")),
                    decodeParts = { listOf(UiPart.Text("这里是引用原文")) },
                    screenLines = emptyList(), screenRevision = 0L,
                    pendingAttachments = files, toast = null, onClearToast = {}, onBack = {},
                    onRemoveAttachment = { id -> files = files.filterNot { it.id == id } },
                    onSendInput = { _, _ -> error("unexpected plain send") },
                    onSendKey = {}, onFocusChanged = {}, onSendAttachments = { submitted = it },
                )
            }
        }
        val strip = composeRule.onNodeWithTag("composer_pending_strip")
        strip.performScrollToNode(hasText("item-3"))
        composeRule.onNodeWithContentDescription("引用回复").performScrollTo().performClick()
        composeRule.onNodeWithText("引用 Codex").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("关闭").performClick()
        assertTrue(strip.fetchSemanticsNode().boundsInRoot.bottom <=
            composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot.top)
        composeRule.onNodeWithContentDescription("取消引用").performClick()
        composeRule.onNodeWithText("4 个附件").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("引用回复").performScrollTo().performClick()
        strip.performScrollToNode(hasText("item-3"))
        composeRule.onAllNodesWithContentDescription("移除附件").onLast().performClick()
        composeRule.runOnIdle { assertEquals(3, files.size) }
        strip.performScrollToIndex(0)
        composeRule.onNodeWithText("引用 Codex").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput("一起看")
        composeRule.onNodeWithContentDescription("发送").performClick()
        assertEquals("> [Codex]: 这里是引用原文\n\n一起看", submitted)
    }

    @Test
    fun historyShowsUploadedFileWithoutPathOrLiveSession() {
        val sent = java.time.LocalDateTime.of(2020, 5, 6, 14, 20)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "history", tool = "codex", structuredHistory = true, historyOnly = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b", "c", 1, "ROLE_USER", "old", createdMs = sent, model = null)),
                    decodeParts = { listOf(UiPart.Text("看看截图\n\n@.sidekick/attachments/0123456789abcdef01234567_截图 1.jpg")) },
                    screenLines = emptyList(), screenRevision = 0L, toast = null,
                    onClearToast = {}, onBack = {}, onSendInput = { _, _ -> },
                    onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithText("2020年5月6日 14:20").assertIsDisplayed()
        composeRule.onNodeWithText("看看截图").assertIsDisplayed()
        composeRule.onNodeWithText("截图 1.jpg").assertIsDisplayed()
        composeRule.onNodeWithText(".sidekick/attachments", substring = true).assertDoesNotExist()
    }

    @Test
    fun sentQuoteShowsBodyAndPreviewsExcerptWhenSourceIsUnavailable() {
        val excerpt = "长引用内容".repeat(24)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "quoted", tool = "codex", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b", "c", 1, "ROLE_USER", "q", createdMs = 1L, model = null)),
                    decodeParts = { listOf(UiPart.Text("> [回复来源]: $excerpt\n\n只显示这段正文")) },
                    screenLines = emptyList(), screenRevision = 0L, toast = null,
                    onClearToast = {}, onBack = {}, onSendInput = { _, _ -> },
                    onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithText("只显示这段正文").assertIsDisplayed()
        composeRule.onNodeWithText("回复来源").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("引用 回复来源").assertIsDisplayed()
        composeRule.onNodeWithText("关闭").performClick()
        composeRule.onNodeWithText("只显示这段正文").assertIsDisplayed()
    }

    @Test
    fun sendingFilesKeepsDraftUntilAcknowledgedAndPreservesNewEdits() {
        val pending = listOf(PendingAttachment(
            id = "p", uri = "content://demo/1", name = "a.txt", mimeType = "text/plain",
            sizeBytes = 10, kind = MediaKind.FILE,
        ))
        var receipt by mutableStateOf<String?>(null)
        var submitted = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "draft", tool = "codex", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED, messages = emptyList(),
                    decodeParts = { emptyList() }, screenLines = emptyList(), screenRevision = 0L,
                    pendingAttachments = pending, toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> error("unexpected plain send") }, onSendKey = {}, onFocusChanged = {},
                    onSendAttachments = { submitted = it }, sentAttachmentText = receipt,
                    consumeAttachmentReceipt = { receipt = null },
                )
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("old")
        composeRule.onNodeWithContentDescription("发送").performClick()
        assertEquals("old", submitted)
        composeRule.onNodeWithText("old").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("next")
        composeRule.runOnIdle { receipt = submitted }
        composeRule.onNodeWithText("next").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.runOnIdle { receipt = submitted }
        composeRule.onNodeWithText("next").assertDoesNotExist()
    }

    @Test
    fun searchOnlyCountsCodeAndRecognizesNumericLineJumps() {
        val lines = listOf("1  #include", "2  return 1").map { androidx.compose.ui.text.AnnotatedString(it) }
        assertEquals(listOf(1), dev.ddgrcf.sidekick.ui.codeSearchHits(lines, "1"))
        assertEquals(listOf(0), dev.ddgrcf.sidekick.ui.codeSearchHits(lines, "#include"))
        assertEquals(listOf(1), dev.ddgrcf.sidekick.ui.codeSearchHits(lines, "#2"))
    }

    @Test
    fun sessionChatRendersMediaCardsAndPendingAttachmentTray() {
        val parts = listOf(
            UiPart.Media("m1", "image", "image/webp", "screenshot.webp", sizeBytes = 320_000L, width = 1280, height = 720),
            UiPart.Media("m2", "video", "video/mp4", "repro.mp4", sizeBytes = 4_200_000L, durationMs = 15_000L),
            UiPart.Media("m3", "audio", "audio/ogg", "voice.ogg", sizeBytes = 90_000L, durationMs = 12_000L),
        )
        val pending = listOf(
            PendingAttachment(
                id = "p1",
                uri = "content://media/video/1",
                name = "clip.mp4",
                mimeType = "video/mp4",
                sizeBytes = 3L * 1024 * 1024,
                kind = MediaKind.VIDEO,
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "claude session",
                    tool = "claude",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_USER", "[]", createdMs = 1L, model = null)),
                    decodeParts = { parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    pendingAttachments = pending,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithText("screenshot.webp").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("repro.mp4").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("voice.ogg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("播放音频").assertIsDisplayed()
        composeRule.onNodeWithText("clip.mp4").assertIsDisplayed()
        composeRule.onNodeWithText("3.0 MiB · 视频").assertIsDisplayed()

        // Tapping video card opens fullscreen VideoPlayerDialog
        composeRule.onNodeWithContentDescription("视频预览").performClick()
        composeRule.onNodeWithContentDescription("关闭视频").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("关闭视频").assertDoesNotExist()
    }

    @Test
    fun demoPreviewFlowNavigatesToSessionAndSendsMessage() {
        var currentTheme = "dark"
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                DemoPreviewFlow(
                    themeModeKey = currentTheme,
                    onSetThemeMode = { currentTheme = it },
                    onExit = {},
                )
            }
        }
        composeRule.onNodeWithText("mac-studio").performClick()
        composeRule.onNodeWithText("Refactor Noise chunking & E2E media").performClick()
        // Unified Chat-only UI: no Chat/Terminal tab row, the chat list itself is the session view.
        composeRule.onNodeWithText("Chat").assertDoesNotExist()
        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
        composeRule.onNodeWithTag("chat_list").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_list").performScrollToNode(hasText("ui_preview_render.png"))
        // Thumbnail decoding happens off the composition thread and can resize the row.
        composeRule.waitUntil(5_000L) { composeRule.onAllNodesWithText("缩略图").fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithContentDescription("ui_preview_render.png").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("关闭预览").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("输入指令…").performTextInput("test demo")
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.onNodeWithText("test demo").assertIsDisplayed()
    }

    @Test
    fun demoPreviewFlowPreservesNavigationAndDraftAcrossStateRestoration() {
        val restorationTester = StateRestorationTester(composeRule)
        restorationTester.setContent {
            SidekickTheme(darkTheme = true) {
                DemoPreviewFlow(
                    themeModeKey = "dark",
                    onSetThemeMode = {},
                    onExit = {},
                )
            }
        }
        composeRule.onNodeWithText("mac-studio").performClick()
        composeRule.onNodeWithText("Refactor Noise chunking & E2E media").performClick()
        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
        composeRule.onNodeWithText("输入指令…").performTextInput("draft kept")

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
        composeRule.onNodeWithText("draft kept").assertIsDisplayed()
    }

    @Test
    fun chatOverflowShowsOnlyOneAttachmentEntryWithCurrentCount() {
        var count by mutableStateOf(0)
        var open by mutableStateOf(false)
        var selected = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.SessionAdaptiveHeader(
                    tool = "codex", sessionId = "chat", structuredHistory = true,
                    expanded = false, showOverflow = open, onToggleExpanded = {}, onBack = {},
                    onOpenOverflow = { open = true }, onDismissOverflow = { open = false },
                    attachmentCount = count, onOpenAttachments = { selected = true },
                    onCopySessionId = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.onNodeWithText("附件").assertIsDisplayed()
        composeRule.onNodeWithText("下载中心").assertDoesNotExist()
        composeRule.onNodeWithText("停止会话").assertDoesNotExist()
        composeRule.onNodeWithText("同步历史").assertDoesNotExist()
        composeRule.runOnIdle { count = 3 }
        composeRule.onNodeWithText("附件 (3)").performClick()
        composeRule.runOnIdle { assertTrue(selected && !open) }
    }

    @Test
    fun tallOverflowMenuStaysBelowButton() {
        val offset = dev.ddgrcf.sidekick.ui.BelowOverflowButton.calculatePosition(
            androidx.compose.ui.unit.IntRect(300, 30, 348, 78),
            androidx.compose.ui.unit.IntSize(360, 300),
            androidx.compose.ui.unit.LayoutDirection.Ltr,
            androidx.compose.ui.unit.IntSize(224, 280),
        )
        assertEquals(78, offset.y)
        assertEquals(124, offset.x)
    }

    @Test
    fun handoverReceiptFollowsTheTargetAndShowsOnlyWhatWasSent() {
        val prompt = "[Sidekick Handover]\nsource_agent: pi\nsource_session_id: source\n" +
            "source_workspace: /tmp/example\n\n[最近上下文，仅供参考]\n[USER] 上一条\n\n[移交指令]\n继续"
        val inbox = HandoverInbox()
        inbox.put("bridge", "new", HandoverReceipt(prompt, true, "继续"))
        assertNull(inbox.take("other", "new"))
        assertNull(inbox.take("bridge", "source"))
        composeRule.setContent {
            SidekickTheme {
                val host = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
                androidx.compose.material3.SnackbarHost(host)
                HandoverFeedback(host) { inbox.take("bridge", "new") }
            }
        }
        composeRule.onNodeWithText("已移交，附带来源和近期上下文").assertIsDisplayed()
        composeRule.onNodeWithText("查看").performClick()
        composeRule.onNodeWithText("实际移交内容").assertIsDisplayed()
        composeRule.onNodeWithText(prompt).assertExists()
        composeRule.onNodeWithText("关闭").performClick()
        assertNull(inbox.take("bridge", "new"))
    }

    @Test
    fun handoverReceiptDistinguishesOldBridgeMissingAndExpiredContext() {
        val note = "继续"
        val old = HandoverReceipt(note, true, note)
        assertEquals("仅发送了指令，未附带来源和近期上下文", old.message)
        assertEquals("已发送近期上下文，未附带来源信息", HandoverReceipt("继续\n\n[USER] 你好", true, note).message)
        val prompt = "[Sidekick Handover]\nsource_agent: pi\nsource_session_id: s\n" +
            "source_workspace: /tmp/example\n\n[移交指令]\n继续"
        assertEquals("已发送来源和指令，未获取到近期上下文", HandoverReceipt(prompt, true, note).message)
        assertEquals("已移交，附带来源和指令", HandoverReceipt(prompt, false, note).message)
        assertEquals("已切换会话，Bridge 未返回移交内容", HandoverReceipt("", false, note).message)
        val inbox = HandoverInbox()
        inbox.put("bridge", "target", old, now = 0)
        assertNull(inbox.take("bridge", "target", now = 61_000_000_000L))
    }

    @Test
    fun demoPreviewFlowSupportsHandoverToAnotherAgentWithNote() {
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                DemoPreviewFlow(
                    themeModeKey = "dark",
                    onSetThemeMode = {},
                    onExit = {},
                )
            }
        }
        composeRule.onNodeWithText("mac-studio").performClick()
        composeRule.onNodeWithText("Refactor Noise chunking & E2E media").performClick()
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.onNodeWithText("移交会话").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("移交给同机其他 Agent").assertIsDisplayed()
        composeRule.onNodeWithText("来源会话").assertIsDisplayed()
        composeRule.onNodeWithText("将移交给").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("移交内容与指令").performTextInput("继续完成剩余单测并回归")
        composeRule.onNodeWithText("移交给 claude").performScrollTo().performClick()
        composeRule.onNodeWithText("移交给 claude").assertDoesNotExist()
        composeRule.onNodeWithText("claude").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_list").performScrollToNode(hasText("继续完成剩余单测并回归", substring = true))
        composeRule.onNodeWithText("source_agent: codex", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("source_session_id: codex-59bb8424", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("继续完成剩余单测并回归", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("已选附带最近对话上下文", substring = true).assertDoesNotExist()
    }

    @Test
    fun sessionComposerSupportsQuoteSlashCommandsWithCompactAndFileMentions() {
        val sentMessages = mutableListOf<String>()
        var lastFileQuery: String? = null
        val files = listOf(
            WorkspaceFileSuggestion("app/android/app/src/main/kotlin/dev/ddgrcf/sidekick/ui/SessionScreen.kt"),
        )
        val commands = coreBuiltinSlashCommands("claude") + listOf(
            SlashCommandSuggestion("unslop", "UI polish skill", "[target]", SlashCommandSourceUi.SKILL),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "claude session",
                    tool = "claude",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity(
                            "b1",
                            "c1",
                            1,
                            "ROLE_ASSISTANT",
                            """[{"type":"text","text":"Check SessionScreen composer logic"}]""",
                            createdMs = 1L,
                            model = "claude-sonnet",
                        ),
                    ),
                    decodeParts = { listOf(UiPart.Text("Check SessionScreen composer logic")) },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    fileSuggestions = files,
                    slashCommands = commands,
                    onSearchFiles = { lastFileQuery = it },
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { t, _ -> sentMessages += t },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }

        // 1. Slash command popup displays /compact + discovered skill via filtering.
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("/")
        composeRule.onNodeWithText("/compact").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("/un")
        composeRule.onNodeWithText("/unslop").assertIsDisplayed()

        // Re-open the popup cleanly (clearing disposes the old list) and pick /compact.
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("/")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/compact").performClick()
        composeRule.onNodeWithText("/compact ").assertIsDisplayed()

        // Clear slash text, quote assistant message, trigger @file mention, and send.
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        composeRule.onNodeWithContentDescription("引用回复").performScrollTo().performClick()
        composeRule.onNodeWithText("引用 claude-sonnet").assertIsDisplayed()

        composeRule.onNode(hasSetTextAction()).performTextReplacement("Inspect @Sess")
        composeRule.waitForIdle()
        assertEquals("Sess", lastFileQuery)
        composeRule.onNodeWithText("SessionScreen.kt").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("发送").performClick()

        val sent = sentMessages.last()
        assertTrue(sent.startsWith("> [claude-sonnet]: Check SessionScreen composer logic"))
        assertTrue(sent.contains("@app/android/app/src/main/kotlin/dev/ddgrcf/sidekick/ui/SessionScreen.kt"))
    }

    @Test
    fun pairContentValidatesManualPairingAndShowsPermissionAction() {
        var manualCalled: Pair<String, String>? = null
        var qrJsonCalled: String? = null
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                PairContent(
                    status = null,
                    isError = false,
                    busy = false,
                    paired = false,
                    onBack = {},
                    onPairQrJson = { qrJsonCalled = it },
                    onPairManualCode = { code, psk -> manualCalled = code to psk },
                )
            }
        }
        composeRule.onNodeWithText("添加电脑").assertIsDisplayed()
        composeRule.onNodeWithText("6 位配对码 (user_code)").performTextInput("123456")
        composeRule.onNodeWithText("一次性 PSK (base64)").performTextInput("AAAA")
        composeRule.onNodeWithText("确认配对").performClick()
        assertEquals("123456" to "AAAA", manualCalled)

        composeRule.onNodeWithText("6 位配对码 (user_code)").performTextReplacement("""{"v":1,"eid":"e1","pk":"pk1","psk":"psk1","relay":"ws://127.0.0.1:18090"}""")
        composeRule.onNodeWithText("确认配对").performClick()
        assertEquals("""{"v":1,"eid":"e1","pk":"pk1","psk":"psk1","relay":"ws://127.0.0.1:18090"}""", qrJsonCalled)
    }

    @Test
    fun sessionAdaptiveHeaderTogglesTitleAndKeepsOfflineVisible() {
        val connState = androidx.compose.runtime.mutableStateOf(ConnectionState.CONNECTED)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "Refactor Noise chunking",
                    tool = "claude",
                    sessionId = "sid-adaptive-99",
                    structuredHistory = true,
                    connectionState = connState.value,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }

        // Initial peek shows only the one-line metadata strip; the title stays in the top bar.
        val expandedCanvasBounds = composeRule.onNodeWithTag("session_canvas").fetchSemanticsNode().boundsInRoot
        composeRule.onNode(hasStateDescription("已展开会话信息")).assertIsDisplayed()
        composeRule.onNodeWithText("Refactor Noise chunking").assertDoesNotExist()
        composeRule.onNodeWithTag("session_details_meta_row").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("已连接").assertIsDisplayed()

        // Tapping the compact tool anchor collapses the overlay without shifting the canvas bounds.
        composeRule.onNode(hasStateDescription("已展开会话信息")).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasStateDescription("已收起会话信息")).assertIsDisplayed()
        composeRule.onNodeWithTag("session_details_meta_row").assertDoesNotExist()
        val collapsedCanvasBounds = composeRule.onNodeWithTag("session_canvas").fetchSemanticsNode().boundsInRoot
        assertEquals(expandedCanvasBounds.top, collapsedCanvasBounds.top)
        assertEquals(expandedCanvasBounds.bottom, collapsedCanvasBounds.bottom)

        // Tapping again re-summons and pins the one-line metadata strip.
        composeRule.onNode(hasStateDescription("已收起会话信息")).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasStateDescription("已展开会话信息")).assertIsDisplayed()
        composeRule.onNodeWithTag("session_details_meta_row").assertIsDisplayed()
        composeRule.onNodeWithText("Refactor Noise chunking").assertDoesNotExist()

        // Offline status keeps the metadata strip visible even after clicking to collapse.
        connState.value = ConnectionState.OFFLINE
        composeRule.waitForIdle()
        composeRule.onNode(hasStateDescription("已展开会话信息")).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("离线").assertIsDisplayed()
        composeRule.onNodeWithText("Refactor Noise chunking").assertDoesNotExist()
    }

    @Config(qualifiers = "w390dp-h844dp")
    @Test
    fun sessionContentTapBlankAreaDismissesPopupAndHeader() {
        val focusChanges = mutableListOf<Boolean>()
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "Tap dismiss session",
                    tool = "claude",
                    sessionId = "sid-tap-dismiss",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity(
                            "b1",
                            "c1",
                            1,
                            "ROLE_ASSISTANT",
                            """[{"type":"text","text":"Hello world"}]""",
                            createdMs = 1L,
                            model = "claude-sonnet",
                        ),
                    ),
                    decodeParts = { listOf(UiPart.Text("Hello world")) },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    slashCommands = coreBuiltinSlashCommands("claude"),
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = { focusChanges += it },
                )
            }
        }

        // The field is always editable; typing "/" opens the command popup.
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("/")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/compact").assertIsDisplayed()
        composeRule.onNodeWithText("Tap dismiss session").assertDoesNotExist()
        composeRule.onNodeWithTag("session_details_meta_row").assertIsDisplayed()

        // Tap blank area inside the conversation canvas -> dismisses popup, header strip, and focus while preserving draft "/".
        val canvasBounds = composeRule.onNodeWithTag("session_canvas").fetchSemanticsNode().boundsInRoot
        assertTrue(canvasBounds.height > 50f)
        composeRule.onNodeWithTag("session_canvas").performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("/compact").assertDoesNotExist()
        composeRule.onNode(hasStateDescription("已收起会话信息")).assertIsDisplayed()
        composeRule.onNode(hasSetTextAction() and hasText("/")).assertIsDisplayed()
        assertTrue(focusChanges.lastOrNull() == false)
    }

    @Test
    fun demoPreviewFlowEnablesChatForAntigravitySession() {
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                DemoPreviewFlow(
                    themeModeKey = "dark",
                    onSetThemeMode = {},
                    onExit = {},
                )
            }
        }
        composeRule.onNodeWithText("mac-studio").performClick()
        composeRule.onNodeWithText("Live TUI & Chat sync").performClick()
        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
    }

    @Test
    fun homeAndSettingsMarkOfflineDeviceRowsDistinctlyAndDisableHomeRow() {
        val bridges = listOf(
            RelayDevice(id = "b-on", kind = "bridge", name = "mac-studio", pubkey = "AAAA", online = true),
            RelayDevice(id = "b-off", kind = "bridge", name = "ubuntu-workstation", pubkey = "BBBB", online = false),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                HomeContent(
                    connectionState = ConnectionState.CONNECTED,
                    bridges = bridges,
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = {},
                    onOpenPair = {},
                    onOpenSettings = {},
                )
            }
        }
        composeRule.onNodeWithText("mac-studio").assertIsDisplayed()
        composeRule.onNodeWithText("ubuntu-workstation").assertIsNotEnabled()
        composeRule.onNodeWithText("离线").assertIsDisplayed()
    }

    @Test
    fun homeSeparatesUnpairedBridgesAndRoutesClickToPair() {
        val bridges = listOf(
            RelayDevice(id = "b-unpaired", kind = "bridge", name = "fedora", pubkey = "AAAA", online = true),
        )
        var pairOpened = false
        var bridgeOpened = false
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                HomeContent(
                    connectionState = ConnectionState.CONNECTED,
                    bridges = bridges,
                    pairedBridgeIds = emptySet(),
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = { bridgeOpened = true },
                    onOpenPair = { pairOpened = true },
                    onOpenSettings = {},
                )
            }
        }
        composeRule.onNodeWithText("账号下待配对电脑").assertIsDisplayed()
        composeRule.onNodeWithText("待配对").assertIsDisplayed()
        composeRule.onNodeWithText("fedora").performClick()
        assertTrue(pairOpened)
        assertTrue(!bridgeOpened)
    }

    @Test
    fun homeWorkstationSwipeLeftRevealsDeleteAndConfirmsRemoval() {
        val deletedIds = mutableListOf<String>()
        val bridges = listOf(
            RelayDevice(id = "b-on", kind = "bridge", name = "mac-studio", pubkey = "AAAA", online = true),
            RelayDevice(id = "b-off", kind = "bridge", name = "ubuntu-workstation", pubkey = "BBBB", online = false),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                HomeContent(
                    connectionState = ConnectionState.CONNECTED,
                    bridges = bridges,
                    pairedBridgeIds = setOf("b-on", "b-off"),
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = {},
                    onOpenPair = {},
                    onOpenSettings = {},
                    onDeleteBridge = { deletedIds += it.id },
                    onUnpairBridge = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("mac-studio").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("swipe_action_删除工作站 b-on").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("删除工作站？").assertIsDisplayed()
        composeRule.onNodeWithText("确认删除").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("ubuntu-workstation").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("swipe_action_删除工作站 b-off").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("删除工作站？").assertIsDisplayed()
        composeRule.onNodeWithText("确认删除").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("b-on", "b-off"), deletedIds)
    }

    @Test
    fun homeWorkstationLongPressOpensOptionsSheetForPairedAndUnpaired() {
        val unpairedIds = mutableListOf<String>()
        val deletedIds = mutableListOf<String>()
        val bridges = listOf(
            RelayDevice(id = "b-on", kind = "bridge", name = "mac-studio", pubkey = "AAAA", online = true),
            RelayDevice(id = "b-off", kind = "bridge", name = "ubuntu-workstation", pubkey = "BBBB", online = false),
            RelayDevice(id = "b-unpaired", kind = "bridge", name = "fedora", pubkey = "CCCC", online = true),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                HomeContent(
                    connectionState = ConnectionState.CONNECTED,
                    bridges = bridges,
                    pairedBridgeIds = setOf("b-on", "b-off"),
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = {},
                    onOpenPair = {},
                    onOpenSettings = {},
                    onDeleteBridge = { deletedIds += it.id },
                    onUnpairBridge = { unpairedIds += it.id },
                )
            }
        }
        composeRule.waitForIdle()

        // Paired & online workstation shows enter, copy ID/fingerprint, unpair, and delete.
        composeRule.onNodeWithText("mac-studio").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("进入工作站").assertIsDisplayed()
        composeRule.onNodeWithText("复制设备 ID").assertIsDisplayed()
        composeRule.onNodeWithText("复制公钥指纹").assertIsDisplayed()
        composeRule.onNodeWithText("取消本机配对").assertIsDisplayed()
        composeRule.onNodeWithText("删除工作站").assertIsDisplayed()
        composeRule.onNodeWithText("取消本机配对").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("取消本机配对？").assertIsDisplayed()
        composeRule.onNodeWithText("取消配对").performClick()
        composeRule.waitForIdle()

        // Paired & offline workstation omits enter, keeps unpair and delete.
        composeRule.onNodeWithText("ubuntu-workstation").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("进入工作站").assertDoesNotExist()
        composeRule.onNodeWithText("取消本机配对").assertIsDisplayed()
        composeRule.onNodeWithText("删除工作站").assertIsDisplayed()
        composeRule.onNodeWithText("删除工作站").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("删除工作站？").assertIsDisplayed()
        composeRule.onNodeWithText("确认删除").performClick()
        composeRule.waitForIdle()

        // Unpaired workstation shows scan-to-pair & delete (no unpair action).
        composeRule.onNodeWithText("fedora").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("扫码配对").assertIsDisplayed()
        composeRule.onNodeWithText("取消本机配对").assertDoesNotExist()
        composeRule.onNodeWithText("删除工作站").assertIsDisplayed()

        assertEquals(listOf("b-on"), unpairedIds)
        assertEquals(listOf("b-off"), deletedIds)
    }

    @Test
    fun settingsActionsShareTouchHeightAndRespectDisabledState() {
        var clicks = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    dev.ddgrcf.sidekick.ui.SettingsAction.entries.forEach { action ->
                        dev.ddgrcf.sidekick.ui.SettingsButton(
                            action, onClick = { clicks++ },
                            enabled = action != dev.ddgrcf.sidekick.ui.SettingsAction.Destructive,
                        ) { androidx.compose.material3.Text(action.name) }
                    }
                }
            }
        }
        val heights = dev.ddgrcf.sidekick.ui.SettingsAction.entries.map {
            composeRule.onNodeWithText(it.name).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.height
        }
        assertEquals(1, heights.distinct().size)
        composeRule.onNodeWithText("Destructive").assertIsNotEnabled()
        composeRule.onNodeWithText("Primary").performClick()
        composeRule.runOnIdle { assertEquals(1, clicks) }
    }

    @Test
    fun settingsChatDiagnosticsShowAndClearRecentReceipts() {
        val trace = dev.ddgrcf.sidekick.util.ChatTrace
        trace.clear()
        trace.i("input.ack", "req=123")
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SettingsContent(
                    themeModeKey = "dark",
                    relayUrl = "http://127.0.0.1:8080",
                    deviceId = "p1",
                    devices = emptyList(),
                    otpauthUri = null,
                    recoveryCodes = emptyList(),
                    message = null,
                    onBack = {},
                    onSetThemeMode = {},
                    onEnrollTotp = {},
                    onConfirmTotp = {},
                    onDismissRecoveryCodes = {},
                    onRevokeDevice = {},
                    onLogout = {},
                )
            }
        }
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("会话诊断"))
        composeRule.onNodeWithText("会话诊断").performClick()
        composeRule.onNodeWithText("req=123", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("清除").performClick()
        composeRule.waitForIdle()
        assertEquals("", trace.snapshot())
    }

    @Test
    fun settingsContentShowsOfflineTagOnOfflineDevices() {
        val devices = listOf(
            RelayDevice(id = "p1", kind = "phone", name = "Pixel", pubkey = "AAAA", online = true),
            RelayDevice(id = "b-off", kind = "bridge", name = "ubuntu-workstation", pubkey = "BBBB", online = false),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SettingsContent(
                    themeModeKey = "dark",
                    relayUrl = "http://127.0.0.1:8080",
                    deviceId = "p1",
                    devices = devices,
                    otpauthUri = null,
                    recoveryCodes = emptyList(),
                    message = null,
                    onBack = {},
                    onSetThemeMode = {},
                    onEnrollTotp = {},
                    onConfirmTotp = {},
                    onDismissRecoveryCodes = {},
                    onRevokeDevice = {},
                    onLogout = {},
                )
            }
        }
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("已注册设备"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已注册设备").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("bridge · 离线").assertIsDisplayed()
    }

    @Test
    fun sessionChatRendersOptimisticUserAndLiveStreamingDraft() {
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    optimisticUserMessages = listOf(
                        OptimisticUserMessage(id = "opt-1", text = "Explain streaming draft", afterSeq = 0L),
                    ),
                    streamingDraft = StreamingMessageState(
                        active = true,
                        text = "",
                        model = "gpt-5.1-codex",
                    ),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithText("Explain streaming draft").assertIsDisplayed()
        // A draft with no token must not paint a model header over an empty body: that empty shell
        // was indistinguishable from a hung turn. The wait is shown as one quiet placeholder line.
        composeRule.onNodeWithText("gpt-5.1-codex").assertDoesNotExist()
        composeRule.onNodeWithTag("awaiting_model_line").assertIsDisplayed()
        composeRule.onNodeWithText("等待模型响应", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("正在连接模型", substring = true).assertIsDisplayed()
        // Synthetic thinking label removed: the loading spinner alone covers activity.
        composeRule.onNodeWithText("思考中…").assertDoesNotExist()
    }

    @Test
    fun emptySessionTabOffersMatchingHistory() {
        val child = HistoryEntity("b", "c", "codex", "/", "samplefinder", null, 1L, null)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(
                    bridgeName = "test", sessions = emptyList(), history = listOf(child),
                    tools = emptyList(), workspaces = emptyList(), error = null,
                    onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {},
                    onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithContentDescription("搜索会话").performClick()
        composeRule.onNode(hasSetTextAction()).assertIsFocused().performTextInput("sample")
        composeRule.onNodeWithText("暂无运行中会话").assertDoesNotExist()
        composeRule.onNodeWithText("查看全部历史 (1)").performClick()
        composeRule.onNodeWithText("samplefinder").assertIsDisplayed()
    }

    @Test
    fun chatSearchKeepsHeaderHeightAcrossTransition() {
        var searching by mutableStateOf(false)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    dev.ddgrcf.sidekick.ui.SearchBarTransition(searching) { show ->
                        if (show) dev.ddgrcf.sidekick.ui.ConversationSearch(emptyList(), null, {}, {})
                        else dev.ddgrcf.sidekick.ui.SessionAdaptiveHeader(
                            tool = "codex", sessionId = "s", structuredHistory = true,
                            expanded = false, showOverflow = false, onToggleExpanded = {}, onBack = {},
                            onOpenOverflow = {}, onDismissOverflow = {}, onCopySessionId = {},
                        )
                    }
                    androidx.compose.material3.Text("timeline")
                }
            }
        }
        fun top() = composeRule.onNodeWithText("timeline").fetchSemanticsNode().boundsInRoot.top
        val baseline = top()
        composeRule.mainClock.autoAdvance = false
        try {
            for (show in listOf(true, false)) {
                composeRule.runOnIdle { searching = show }
                for (step in listOf(32L, 64L, 120L)) {
                    composeRule.mainClock.advanceTimeBy(step)
                    assertEquals(baseline, top(), 1f)
                }
            }
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun conversationSearchStartsAtLatestAndNavigatesBothWays() {
        val target = mutableStateOf<String?>(null)
        val turns = listOf(1L, 2L).map {
            dev.ddgrcf.sidekick.ui.ChatTurn.User("user-$it", it, listOf(UiPart.Text("hello $it")), emptyList())
        }
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.ConversationSearch(turns, target.value, { target.value = it }, {})
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("hello")
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.waitUntil(5_000L) { target.value == "user-2" }
        composeRule.onNodeWithText("2/2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("上一条").performClick()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("下一条").performClick()
        composeRule.onNodeWithText("2/2").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performImeAction()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("清空搜索").performClick()
        composeRule.runOnIdle { assertEquals(null, target.value) }
    }

    @Test
    fun sessionChatStreamsMarkdownDraftProgressively() {
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "claude session",
                    tool = "claude",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    streamingDraft = StreamingMessageState(
                        active = true,
                        text = "----working-----\nPatch applied cleanly.",
                        status = "运行工具…",
                        model = "claude-sonnet-4",
                    ),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1500)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("assistant_header_progress").assertIsDisplayed()
        composeRule.onNodeWithText("运行工具…", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("streaming_assistant_turn").assertIsDisplayed()
        composeRule.onNodeWithText("claude-sonnet-4").assertIsDisplayed()
        composeRule.onNodeWithText("Patch applied cleanly. ▍").assertIsDisplayed()
    }

    @Test
    fun sessionChatRendersInteractiveQuestionCardAndDispatchesOptionKeys() {
        var sentKeys: List<Key> = emptyList()
        val qJson = """{"questions":[{"header":"意图","question":"你想让我做什么？","options":[{"label":"生成图片","description":"画一张图"},{"label":"写一段文字","description":"创作文案"}]}]}"""
        val parts = listOf(
            UiPart.Text("请先选择方向："),
            UiPart.ToolCall("q1", "ask_user_question", qJson, "TOOL_CALL_STATUS_COMPLETED"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = "deepseek-v4")),
                    decodeParts = { parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onSendKeys = { sentKeys = it },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("interactive_question_card").assertExists()
        composeRule.onNodeWithText("你想让我做什么？").assertExists()
        // The card renders the listed options, an "其他（自行输入）" escape hatch and a confirm
        // button that stays disabled until something is picked. Synthesised taps on this node are
        // swallowed by the lazy item's animation wrapper under Robolectric, so the assertion stops
        // at the rendered structure; `sessionRpcInteractiveQuestionCardRoutesOptionClick…` covers
        // the real pick-and-confirm path through the docked card.
        composeRule.onNodeWithTag("interactive_question_option_0").assertExists()
        composeRule.onNodeWithTag("interactive_question_option_custom").assertExists()
        composeRule.onNodeWithTag("interactive_question_confirm").assertExists().assertIsNotEnabled()
    }

    @Test
    fun sessionChatRendersLiveThinkingAndInteractiveModelDialogOverlay() {
        var sentKeys: List<Key> = emptyList()
        var dismissed = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    streamingDraft = StreamingMessageState(
                        active = true,
                        thinking = "先检查可用模型列表",
                        text = "实时输出正文",
                        status = "正在生成回复…",
                        model = "deepseek/deepseek-v4.1-flash",
                    ),
                    interactiveDialog = InteractiveDialogState(
                        open = true,
                        kind = "model",
                        title = "选择模型",
                        subtitle = "(1/2)",
                        searchable = true,
                        selectedIndex = 0,
                        options = listOf(
                            InteractiveDialogOptionUi("deepseek/deepseek-v4.1-flash", "[commandcode] · default", selected = true, current = true),
                            InteractiveDialogOptionUi("claude-sonnet-4", "[anthropic]", selected = false, current = false),
                        ),
                    ),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onSendKeys = { sentKeys = it },
                    onDismissDialog = { dismissed = true },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("streaming_assistant_turn").assertIsDisplayed()
        composeRule.onNodeWithText("实时输出正文 ▍").assertIsDisplayed()
        composeRule.onNodeWithTag("interactive_dialog_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("选择模型").assertIsDisplayed()
        composeRule.onNodeWithText("claude-sonnet-4").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(Key.KEY_DOWN, Key.KEY_ENTER), sentKeys)
        composeRule.onNodeWithText("取消 (Esc)").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun sessionChatMergesLiveStreamingIntoActiveAssistantTurnWithoutDuplicateHeader() {
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("排查构建失败原因")),
            "a1" to listOf(
                UiPart.Thinking("先运行单元测试"),
                UiPart.Text("我先执行测试定位问题。"),
                UiPart.ToolCall("c1", "bash", """{"command":"go test ./..."}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t1" to listOf(UiPart.ToolResult("c1", "PASS", isError = false, truncated = false)),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
                        MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "deepseek/deepseek-v4.1-flash"),
                        MessageEntity("b1", "c1", 3, "ROLE_TOOL", "t1", createdMs = 3L, model = null),
                    ),
                    streamingDraft = StreamingMessageState(
                        active = true,
                        thinking = "正在总结测试结果",
                        text = "结论已整理完成",
                        status = "正在生成回复…",
                        model = "deepseek/deepseek-v4.1-flash",
                    ),
                    decodeParts = { partsByKey[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        // Live streaming merges into the single active Assistant turn — no duplicate header or second bubble.
        composeRule.onAllNodesWithText("deepseek/deepseek-v4.1-flash").assertCountEquals(1)
        composeRule.onNodeWithTag("streaming_assistant_turn").assertDoesNotExist()
        // Live reasoning arrives as a streaming anchor row; prose keeps the typewriter cursor.
        composeRule.onNodeWithText("正在思考").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("结论已整理完成 ▍").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun agyQueuedInputKeepsCurrentThinkingOnItsAssistant() {
        var queued by mutableStateOf(false)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "Agy", tool = "antigravity", structuredHistory = true, live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b", "c", 1, "ROLE_USER", "u", createdMs = 1L, model = null),
                        MessageEntity("b", "c", 2, "ROLE_ASSISTANT", "a", createdMs = 2L, model = "test-agent"),
                    ),
                    optimisticUserMessages = if (queued) listOf(OptimisticUserMessage("next", "第二条", 2L, queued = true)) else emptyList(),
                    streamingDraft = StreamingMessageState(active = true, thinking = "当前轮的思考", model = "test-agent", ownerSeq = 1),
                    decodeParts = { listOf(UiPart.Text(if (it == "u") "开始" else "第一步")) },
                    screenLines = emptyList(), screenRevision = 1L, toast = null, onClearToast = {},
                    onBack = {}, onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timeline_thinking_row").performScrollTo().performClick()
        composeRule.onNodeWithTag("timeline_thinking_body").assertExists()
        composeRule.runOnIdle { queued = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("排队中").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_assistant_turn").assertDoesNotExist()
        composeRule.onNodeWithTag("timeline_thinking_body").assertExists()
    }

    @Test
    fun sessionSlashModelItemImmediatelySubmitsBareModelCommand() {
        var sentInput: Pair<String, Boolean>? = null
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { t, submit -> sentInput = t to submit },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("/")
        composeRule.onNodeWithText("/model").assertIsDisplayed().performClick()
        assertEquals("/model" to true, sentInput)
    }

    @Test
    fun sessionComposerConfigPillSwitchesModelAndThinkingWhileTypingAndStreaming() {
        var pickedModel: String? = null
        var pickedThinking: String? = null
        val cfg = SessionConfigUi(
            sessionId = "pi-rpc-1",
            model = "deepseek/deepseek-v4.1-flash",
            thinkingLevel = "high",
            runtimeMode = RuntimeModeUi.APPROVAL_REQUIRED,
            availableModels = listOf(
                ModelOptionUi(
                    id = "deepseek/deepseek-v4.1-flash",
                    provider = "commandcode",
                    name = "DeepSeek V4.1 Flash",
                    reasoning = true,
                    thinkingLevels = listOf("off", "medium", "high", "xhigh"),
                    current = true,
                ),
                ModelOptionUi(
                    id = "gpt-5.6-luna",
                    provider = "openai-codex",
                    name = "GPT-5.6 Luna",
                    reasoning = true,
                    thinkingLevels = listOf("off", "medium", "high", "xhigh"),
                ),
            ),
            availableThinkingLevels = listOf("off", "medium", "high", "xhigh"),
            supportedRuntimeModes = listOf(RuntimeModeUi.APPROVAL_REQUIRED, RuntimeModeUi.AUTO_ACCEPT_EDITS),
            isRunning = true,
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi rpc",
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    streamingDraft = StreamingMessageState(
                        active = true,
                        thinking = "分析依赖",
                        text = "正在生成部分内容",
                        model = "deepseek/deepseek-v4.1-flash",
                    ),
                    sessionConfig = cfg,
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onSelectModel = { pickedModel = it },
                    onSelectThinkingLevel = { pickedThinking = it },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(1200)
        composeRule.waitForIdle()
        // Native RPC session does not expose a broken Terminal tab.
        composeRule.onNodeWithText("Terminal").assertDoesNotExist()
        // Type a partial prompt in the composer first.
        composeRule.onNode(hasSetTextAction()).performTextInput("正在输入一半的问题")
        composeRule.onNodeWithTag("composer_config_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_settings_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("session_settings_sheet").performScrollToNode(hasText("xhigh"))
        composeRule.onNodeWithText("xhigh").performClick()
        assertEquals("xhigh", pickedThinking)
        composeRule.onNodeWithTag("session_settings_sheet").performScrollToNode(hasText("GPT-5.6 Luna"))
        composeRule.onNodeWithText("GPT-5.6 Luna").performClick()
        assertEquals("gpt-5.6-luna", pickedModel)
        composeRule.onNodeWithContentDescription("关闭设置").performClick()
        composeRule.waitForIdle()
        // Partial typed text remains completely undisturbed.
        composeRule.onNodeWithText("正在输入一半的问题").assertIsDisplayed()
    }

    @Test
    fun sessionDockedApprovalCardHandlesDecisionsAndReplyToRedirect() {
        val calls = mutableListOf<Triple<String, String, String>>()
        val approval = RuntimeRequestUi(
            requestId = "req-app-1",
            kind = RuntimeRequestKindUi.APPROVAL,
            title = "允许执行 bash？",
            detail = "rm -rf build && ./gradlew test",
            approvalOptions = listOf(
                RuntimeRequestOptionUi("accept", "允许一次"),
                RuntimeRequestOptionUi("acceptForSession", "本会话允许"),
                RuntimeRequestOptionUi("decline", "拒绝"),
            ),
            toolName = "bash",
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    pendingRuntimeRequests = listOf(approval),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onRespondApproval = { id, dec, fb -> calls += Triple(id, dec, fb) },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithTag("pending_approval_card").assertIsDisplayed()
        composeRule.onNodeWithText("输入反馈以拒绝并引导 Agent…").assertIsDisplayed()
        composeRule.onNodeWithTag("session_agent_icon", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("本会话允许").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("更多授权范围").performClick()
        composeRule.onNodeWithText("本会话允许").performClick()
        assertEquals(Triple("req-app-1", "acceptForSession", ""), calls.last())

        // Sending composer text while an approval is pending declines and redirects the agent.
        composeRule.onNode(hasSetTextAction()).performTextInput("改用单测命令")
        composeRule.onNodeWithContentDescription("发送").performClick()
        assertEquals(Triple("req-app-1", "decline", "改用单测命令"), calls.last())
    }

    @Test
    fun alwaysApprovalNeedsConfirmationAndCanBeCancelled() {
        var decision = ""
        val request = RuntimeRequestUi(
            requestId = "persistent", kind = RuntimeRequestKindUi.APPROVAL, title = "测试授权",
            approvalOptions = listOf(RuntimeRequestOptionUi("acceptAlways", "始终允许")),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.DockedApprovalCard(request, onDecision = { decision = it })
            }
        }
        composeRule.onNodeWithContentDescription("更多授权范围").performClick()
        composeRule.onNodeWithText("始终允许").performClick()
        composeRule.onNodeWithText("取消").performClick()
        assertEquals("", decision)
        composeRule.onNodeWithContentDescription("更多授权范围").performClick()
        composeRule.onNodeWithText("始终允许").performClick()
        composeRule.onNodeWithText("确认始终允许？").assertIsDisplayed()
        composeRule.onNodeWithText("始终允许").performClick()
        assertEquals("acceptAlways", decision)
    }

    @Test
    fun missingOptionsNeverGrantApproval() {
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.DockedApprovalCard(
                    request = RuntimeRequestUi(
                        requestId = "empty", kind = RuntimeRequestKindUi.APPROVAL, title = "请求权限",
                    ),
                    onDecision = { error("unexpected decision") },
                )
            }
        }
        composeRule.onNodeWithText("允许一次").assertDoesNotExist()
        composeRule.onNodeWithText("本会话允许").assertDoesNotExist()
    }

    @Test
    fun permissionCardHonorsTurnOnlyApproval() {
        var decision = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.DockedApprovalCard(
                    request = RuntimeRequestUi(
                        requestId = "perm", kind = RuntimeRequestKindUi.APPROVAL, title = "请求额外权限",
                        approvalOptions = listOf(RuntimeRequestOptionUi("accept", "允许本轮"), RuntimeRequestOptionUi("decline", "拒绝")),
                    ),
                    onDecision = { decision = it },
                )
            }
        }
        composeRule.onNodeWithText("本会话允许").assertDoesNotExist()
        composeRule.onNodeWithText("允许本轮").performClick()
        assertEquals("accept", decision)
    }

    @Test
    fun liveEditKeepsSummaryAndManualExpansionOnCompletion() {
        var disclosure by mutableStateOf(dev.ddgrcf.sidekick.ui.WorkLogDisclosure())
        var running by mutableStateOf(true)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                val edit = dev.ddgrcf.sidekick.ui.TranslatedToolActivity(
                    "call", dev.ddgrcf.sidekick.data.ToolActivityKind.EDIT, "修改文件", "Main.kt",
                    if (running) "执行中" else "完成", running, false, detailOutput = "edit result",
                )
                dev.ddgrcf.sidekick.ui.AssistantTimeline(
                    steps = listOf(dev.ddgrcf.sidekick.ui.TurnWorkStep.Activity(edit)),
                    liveDraft = null, lastEventMs = 0, disclosure = disclosure, onDisclosureChange = { disclosure = it },
                    onCopyText = { _, _ -> }, onLongPress = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("edit result").assertDoesNotExist()
        composeRule.onNodeWithTag("timeline_tool_row").performClick()
        composeRule.onNodeWithText("edit result").assertIsDisplayed()
        composeRule.runOnIdle { running = false }
        composeRule.onNodeWithText("修改文件").assertIsDisplayed()
        composeRule.onNodeWithText("edit result").assertIsDisplayed()
    }

    @Test
    fun sessionDockedUserInputCardSupportsSelectionCollapseAndSubmit() {
        var submitted: Triple<String, List<RuntimeAnswerInput>, Boolean>? = null
        val userReq = RuntimeRequestUi(
            requestId = "req-ui-1",
            kind = RuntimeRequestKindUi.USER_INPUT,
            title = "请确认实现细节",
            questions = listOf(
                RuntimeQuestionUi(
                    id = "q1",
                    header = "架构",
                    question = "选择运行时通道",
                    options = listOf(
                        RuntimeRequestOptionUi("rpc", "Native RPC", "直接结构化流"),
                        RuntimeRequestOptionUi("tmux", "Legacy Tmux"),
                    ),
                    multiSelect = false,
                    allowCustomAnswer = true,
                ),
                RuntimeQuestionUi(
                    id = "q2",
                    header = "范围",
                    question = "覆盖哪些端",
                    options = listOf(
                        RuntimeRequestOptionUi("go", "Go Bridge"),
                        RuntimeRequestOptionUi("android", "Android App"),
                    ),
                    multiSelect = true,
                    allowCustomAnswer = false,
                ),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "claude rpc",
                    tool = "claude",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    pendingRuntimeRequests = listOf(userReq),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onRespondUserInput = { id, ans, c -> submitted = Triple(id, ans, c) },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithTag("pending_user_input_card").assertIsDisplayed()
        // Collapse to pill and expand back.
        composeRule.onNodeWithContentDescription("收起提问卡片").performClick()
        composeRule.onNodeWithTag("pending_user_input_pill").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("pending_user_input_card").assertIsDisplayed()

        composeRule.onNodeWithTag("user_input_questions_list").performScrollToNode(hasText("Native RPC"))
        composeRule.onNodeWithText("Native RPC").performClick()
        composeRule.onNodeWithText("下一步").performClick()
        composeRule.onNodeWithText("上一步").performClick()
        composeRule.onNodeWithText("下一步").assertIsEnabled().performClick()
        assertEquals(null, submitted)
        composeRule.onNodeWithTag("user_input_questions_list").performScrollToNode(hasText("Go Bridge"))
        composeRule.onNodeWithText("Go Bridge").performClick()
        composeRule.onNodeWithTag("user_input_questions_list").performScrollToNode(hasText("Android App"))
        composeRule.onNodeWithText("Android App").performClick()
        composeRule.onNodeWithText("提交回答").performClick()

        val res = submitted!!
        assertEquals("req-ui-1", res.first)
        assertEquals(false, res.third)
        assertEquals(listOf("rpc"), res.second[0].selectedValues)
        assertEquals(listOf("go", "android"), res.second[1].selectedValues)
    }

    @Test
    fun sessionStreamingShowsStopButtonWhenComposerEmpty() {
        var interrupted = false
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "pi rpc",
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    streamingDraft = StreamingMessageState(active = true, text = "生成中"),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onInterruptTurn = { interrupted = true },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("停止生成").assertIsDisplayed().performClick()
        assertTrue(interrupted)
    }

    @Test
    fun liveToolOutputStaysCollapsedUntilExplicitTap() {
        val runningParts = mapOf(
            "u1" to listOf(UiPart.Text("跑构建")),
            "a1" to listOf(
                UiPart.Thinking("先检查测试输出"),
                UiPart.ToolCall("c1", "bash", """{"command":"./scripts/test"}""", "TOOL_CALL_STATUS_RUNNING"),
            ),
            "t1" to listOf(UiPart.ToolResult("c1", "running test case 1\nstreaming live line", isError = false, truncated = false)),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
                        MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "gpt-6.1-terra"),
                        MessageEntity("b1", "c1", 3, "ROLE_TOOL", "t1", createdMs = 3L, model = null),
                    ),
                    streamingDraft = StreamingMessageState(
                        active = true,
                        thinking = "正在分析命令结果",
                        status = "运行 ./scripts/test",
                        model = "gpt-6.1-terra",
                    ),
                    decodeParts = { runningParts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        // Expanding the reasoning must not open tool output.
        composeRule.onAllNodesWithTag("timeline_thinking_row").onFirst()
            .performScrollTo()
            .performClick()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("先检查测试输出").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("running test case 1", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("timeline_tool_row").performScrollTo().performClick()
        composeRule.onNodeWithText("running test case 1", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun completedTurnWorkLogExpandsThinkingDirectlyOnSingleTap() {
        val doneParts = mapOf(
            "u1" to listOf(UiPart.Text("总结情况")),
            "a1" to listOf(
                UiPart.Thinking("已完成全部推理过程"),
                UiPart.ToolCall("c1", "read_file", """{"Path":"/repo/Main.kt"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.Text("处理完成。"),
            ),
            "t1" to listOf(UiPart.ToolResult("c1", "ok", isError = false, truncated = false)),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi rpc",
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
                        MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "deepseek-v4.1"),
                        MessageEntity("b1", "c1", 3, "ROLE_TOOL", "t1", createdMs = 3L, model = null),
                    ),
                    streamingDraft = StreamingMessageState(active = false),
                    decodeParts = { doneParts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        // The adaptive title overlay covers the top of the canvas for its first 2.4s and would
        // swallow taps aimed at rows underneath, so let it collapse before interacting.
        composeRule.mainClock.advanceTimeBy(2600)
        composeRule.waitForIdle()
        // Thinking stays behind a single-line anchor; tapping it reveals the reasoning.
        composeRule.onNodeWithText("已完成全部推理过程").assertDoesNotExist()
        composeRule.onNodeWithTag("timeline_thinking_body").assertDoesNotExist()
        // Invoke the click action directly: hit-testing a lazily laid-out row is flaky here.
        composeRule.onAllNodesWithTag("timeline_thinking_row").onFirst().performClick()
        composeRule.mainClock.advanceTimeBy(1000)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timeline_thinking_body").assertExists()
        composeRule.onNodeWithText("已完成全部推理过程").assertIsDisplayed()
    }

    @Test
    fun sidekickContextBarShowsGitDiffNvimContextAndOpenInNvim() {
        var openedInNvim = false
        var sentPayload = ""
        val wc = WorkspaceContextUi(
            cwd = "/repo/sidekick.nvim",
            gitBranch = "feat-deep-bind",
            changedFiles = listOf(ChangedFileUi("lua/sidekick/init.lua", "M", added = 5, removed = 1)),
            gitDiff = "diff --git a/lua/sidekick/init.lua b/lua/sidekick/init.lua\n+setup()",
            nvimConnected = true,
            nvimServer = "/run/user/1000/nvim.1.0",
            nvimFile = "lua/sidekick/init.lua",
            nvimLine = 18,
            diagnostics = listOf(DiagnosticItemUi("lua/sidekick/init.lua", 18, 3, "error", "undefined field", "lua_ls")),
            openBuffers = listOf("lua/sidekick/init.lua"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    sessionId = "codex 1234 abcd",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    workspaceContext = wc,
                    turnStartedMs = 1000L,
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { txt, _ -> sentPayload = txt },
                    onSendKey = {},
                    onOpenInNvim = { openedInNvim = true },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithTag("sidekick_context_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("header_workspace_pill").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("workspace_sheet_tab_files").assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_diff_sheet").assertDoesNotExist()
        composeRule.onNodeWithTag("workspace_sheet_tab_nvim").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("nvim_context_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("插入当前文件").performClick()
        composeRule.onNodeWithContentDescription("发送").performClick()
        assertEquals("@lua/sidekick/init.lua:18 ", sentPayload)

        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.onNodeWithText("Neovim 打开").performClick()
        assertTrue(openedInNvim)
    }

    @Test
    fun resumeCommandFallbackDialogCopiesAndDismisses() {
        var dismissed = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    sessionId = "codex 1234 abcd",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    lastResumeCommand = """cd "/repo/sidekick.nvim" && codex resume "thr-123"""",
                    onDismissResumeCommand = { dismissed = true },
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithText("在本地终端接续会话").assertIsDisplayed()
        composeRule.onNodeWithText("""cd "/repo/sidekick.nvim" && codex resume "thr-123"""").assertIsDisplayed()
        composeRule.onNodeWithText("复制命令").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun attachmentMenuLaunchesEachPickerOnceAndRecoversAfterCancel() {
        val launched = mutableListOf<android.content.Intent>()
        val owner = object : androidx.activity.result.ActivityResultRegistryOwner {
            override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>,
                    input: I, options: androidx.core.app.ActivityOptionsCompat?,
                ) {
                    launched.add(contract.createIntent(org.robolectric.RuntimeEnvironment.getApplication(), input))
                    dispatchResult(requestCode, android.app.Activity.RESULT_CANCELED, null)
                }
            }
        }
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.activity.compose.LocalActivityResultRegistryOwner provides owner,
            ) {
                SidekickTheme(darkTheme = false) {
                    SessionContent(
                        title = "附件", tool = "codex", sessionId = "picker-launch",
                        structuredHistory = true, live = true, connectionState = ConnectionState.CONNECTED,
                        messages = emptyList(), decodeParts = { emptyList() }, screenLines = emptyList(),
                        screenRevision = 0L, toast = null, onClearToast = {}, onBack = {},
                        onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                    )
                }
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("保留草稿")
        for ((index, label) in listOf("图片", "视频", "音频", "本地文件").withIndex()) {
            composeRule.onNodeWithContentDescription("添加附件").performClick()
            composeRule.onNodeWithText(label).performClick()
            // Compose 空闲时，IO 线程上的媒体选择器可能仍在准备。
            composeRule.waitUntil(timeoutMillis = 5_000L) { launched.size >= index + 1 }
            composeRule.waitForIdle()
            composeRule.onNodeWithText("保留草稿").assertIsDisplayed()
        }
        assertEquals(listOf("image/*", "video/*", "audio/*", "*/*"), launched.map { it.type })
    }

    @Test
    fun sessionComposerClearsFocusAfterSendingMessage() {
        val sent = mutableListOf<String>()
        val focusChanges = mutableListOf<Boolean>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    sessionId = "codex 1234 abcd",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { txt, submit ->
                        if (submit) sent += txt
                    },
                    onSendKey = {},
                    onFocusChanged = { focusChanges += it },
                )
            }
        }
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("hello agent")
        composeRule.waitForIdle()
        assertTrue(focusChanges.lastOrNull() == true)

        val send = composeRule.onNodeWithContentDescription("发送").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!
        composeRule.runOnIdle {
            send()
            send()
        }
        composeRule.waitForIdle()
        assertEquals(listOf("hello agent"), sent)
        assertTrue(focusChanges.lastOrNull() == false)
    }

    @Test
    fun sessionComposerDisablesEmptySendInRpcChatAndPersistsDraftPerSession() {
        var sentCount = 0
        val enterKeys = mutableListOf<Key>()
        val activeSid = androidx.compose.runtime.mutableStateOf("codex s1")
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    sessionId = activeSid.value,
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> sentCount++ },
                    onSendKey = { enterKeys += it },
                    onFocusChanged = {},
                )
            }
        }

        // In RPC Chat mode, empty send must not dispatch KEY_ENTER or message.
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.waitForIdle()
        assertEquals(0, sentCount)
        assertTrue(enterKeys.isEmpty())

        // Type draft in session s1, switch to s2 (clean), then switch back to s1 (restored).
        composeRule.onNode(hasSetTextAction()).performTextInput("draft in s1")
        composeRule.waitForIdle()
        composeRule.runOnIdle { activeSid.value = "codex s2" }
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction() and hasText("")).assertIsDisplayed()

        composeRule.runOnIdle { activeSid.value = "codex s1" }
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction() and hasText("draft in s1")).assertIsDisplayed()
    }

    @Test
    fun accessRequiresConfirmationAndWaitsForNativeState() {
        var cfg by mutableStateOf(SessionConfigUi(
            sessionId = "codex 1",
            runtimeMode = RuntimeModeUi.APPROVAL_REQUIRED,
            supportedRuntimeModes = listOf(RuntimeModeUi.APPROVAL_REQUIRED, RuntimeModeUi.FULL_ACCESS),
        ))
        val requests = mutableListOf<RuntimeModeUi>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(
                    config = cfg,
                    accessTool = "codex",
                    onSelectModel = {},
                    onSelectThinking = {},
                    onSelectRuntimeMode = { requests.add(it) },
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("session_settings_sheet").performScrollToNode(hasText("完全访问"))
        val full = composeRule.onNodeWithText("完全访问")
        full.performClick()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.runOnIdle { assertEquals(0, requests.size) }
        full.performClick()
        composeRule.onNodeWithText("允许完全访问").performClick()
        full.assertIsEnabled()
        composeRule.runOnIdle {
            assertEquals(listOf(RuntimeModeUi.FULL_ACCESS), requests)
            cfg = cfg.copy(runtimeMode = RuntimeModeUi.FULL_ACCESS)
        }
        full.assertIsNotEnabled()
        composeRule.runOnIdle { cfg = cfg.copy(isRunning = true) }
        composeRule.onNodeWithText("只读审批").assertIsNotEnabled()
    }

    @Test
    fun sessionSettingsSheetPinsCurrentModelFirstAndRanksSearchMatches() {
        val cfg = SessionConfigUi(
            sessionId = "codex 1",
            model = "claude-opus-4",
            thinkingLevel = "high",
            runtimeMode = RuntimeModeUi.AUTO_ACCEPT_EDITS,
            availableModels = listOf(
                ModelOptionUi(id = "gpt-5", provider = "openai", name = "GPT-5", reasoning = true),
                ModelOptionUi(id = "claude-sonnet-4", provider = "anthropic", name = "Claude Sonnet 4", reasoning = true),
                ModelOptionUi(id = "claude-opus-4", provider = "anthropic", name = "Claude Opus 4", reasoning = true, current = true),
            ),
            availableThinkingLevels = listOf("low", "medium", "high"),
            supportedRuntimeModes = listOf(RuntimeModeUi.AUTO_ACCEPT_EDITS, RuntimeModeUi.FULL_ACCESS),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(
                    config = cfg,
                    onSelectModel = {},
                    onSelectThinking = {},
                    onSelectRuntimeMode = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("settings_sheet_model_item")[0].assertTextContains("Claude Opus 4")

        composeRule.onNodeWithTag("settings_sheet_model_search").performTextInput("gpt")
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("settings_sheet_model_item").assertCountEquals(1)
        composeRule.onAllNodesWithTag("settings_sheet_model_item")[0].assertTextContains("GPT-5")

        composeRule.onNodeWithContentDescription("清空搜索").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("模型选择 (3)").assertIsDisplayed()
        composeRule.onAllNodesWithTag("settings_sheet_model_item")[0].assertTextContains("Claude Opus 4")
    }

    @Test
    fun sessionSettingsAgentDefaultButtonTransitionsAcrossAllThreeStates() {
        var cfg by mutableStateOf(
            SessionConfigUi(
                sessionId = "pi 1",
                model = "gpt-5",
                thinkingLevel = "high",
                availableModels = listOf(ModelOptionUi(id = "gpt-5", name = "GPT-5")),
                availableThinkingLevels = listOf("low", "medium", "high"),
            ),
        )
        var pick by mutableStateOf<AgentDefaultUi?>(null)
        var busy by mutableStateOf(false)
        var saves = 0
        var clears = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(
                    config = cfg,
                    defaultPick = pick,
                    defaultBusy = busy,
                    onSaveAgentDefault = {
                        saves++
                        pick = AgentDefaultUi("pi", cfg.model, cfg.thinkingLevel)
                    },
                    onClearAgentDefault = {
                        clears++
                        pick = null
                    },
                    onSelectModel = {},
                    onSelectThinking = {},
                    onSelectRuntimeMode = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        // No saved pair: the action creates one from the visible model + effort.
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertContentDescriptionEquals("设为默认").performClick()
        composeRule.waitForIdle()
        assertEquals(1, saves)
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertContentDescriptionEquals("已默认")

        // Changing only the current session makes the saved pair stale, but does not auto-save.
        composeRule.runOnIdle { cfg = cfg.copy(thinkingLevel = "low") }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertContentDescriptionEquals("更新默认")
        assertEquals(1, saves)

        // Busy blocks a second write and is visible without explanatory copy.
        composeRule.runOnIdle { busy = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertIsNotEnabled()
        composeRule.runOnIdle { busy = false }
        composeRule.waitForIdle()

        // Updating replaces the pair; tapping the matching state asks before clearing it.
        composeRule.onNodeWithTag("settings_sheet_agent_default").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("更新默认？").assertIsDisplayed()
        composeRule.onNodeWithText("更新为当前").performClick()
        composeRule.waitForIdle()
        assertEquals(2, saves)
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertContentDescriptionEquals("已默认").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("取消默认？").assertIsDisplayed()
        composeRule.onNodeWithText("取消默认").performClick()
        composeRule.waitForIdle()
        assertEquals(1, clears)
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertContentDescriptionEquals("设为默认")

        // A stale default can also be cleared from the update dialog, without first restoring it.
        composeRule.onNodeWithTag("settings_sheet_agent_default").performClick()
        composeRule.waitForIdle()
        assertEquals(3, saves)
        composeRule.runOnIdle { cfg = cfg.copy(thinkingLevel = "high") }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_sheet_agent_default").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("更新默认？").assertIsDisplayed()
        composeRule.onNodeWithText("取消默认").performClick()
        composeRule.waitForIdle()
        assertEquals(2, clears)
        composeRule.onNodeWithTag("settings_sheet_agent_default").assertContentDescriptionEquals("设为默认")
    }

    @Test
    fun sessionSettingsThinkingSliderSelectsLevelsAndMapsAiPrismSpectrum() {
        val selected = mutableListOf<String>()
        val highCapLevels = listOf("off", "low", "medium", "high")
        val cfg = SessionConfigUi(
            sessionId = "codex 1",
            model = "gpt-5.4",
            thinkingLevel = "medium",
            runtimeMode = RuntimeModeUi.FULL_ACCESS,
            availableModels = listOf(
                ModelOptionUi(
                    id = "gpt-5.6-luna",
                    provider = "openai-codex",
                    name = "GPT-5.6 Luna",
                    reasoning = true,
                    thinkingLevels = listOf("off", "low", "medium", "high", "xhigh"),
                    current = true,
                ),
                ModelOptionUi(
                    id = "gpt-5.4",
                    provider = "openai",
                    name = "GPT-5.4",
                    reasoning = true,
                    thinkingLevels = highCapLevels,
                ),
            ),
            availableThinkingLevels = highCapLevels,
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionSettingsBottomSheet(
                    config = cfg,
                    onSelectModel = {},
                    onSelectThinking = { selected += it },
                    onSelectRuntimeMode = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_sheet_thinking_slider").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sheet_thinking_badge").assertTextContains("medium")
        // Active model gpt-5.4 caps at high, so xhigh from another model must not appear.
        composeRule.onAllNodesWithText("xhigh").assertCountEquals(0)

        // Touch drag right edge snaps to high cleanly and commits.
        composeRule.onNodeWithTag("settings_sheet_thinking_slider").performTouchInput {
            down(center)
            moveTo(Offset(right - 10f, centerY))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("thinking_level_off").performClick()
        assertEquals(listOf("high", "off"), selected)

        assertEquals("high", clampThinkingLevel("xhigh", highCapLevels))
        assertEquals("high", clampThinkingLevel("medium", listOf("off", "high")))
        val colors = highCapLevels.map { thinkingEffortAccentColor(it, highCapLevels, isDark = true) }
        assertEquals(highCapLevels.size, colors.toSet().size)
    }

    @Test
    fun sessionComposerShowsEnterActionForNonRpcChatAndInteractiveDialogConfirmsEnter() {
        val sentKeys = mutableListOf<Key>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex tui",
                    tool = "codex",
                    sessionId = "codex 1",
                    structuredHistory = true,
                    isRpcSession = false,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    interactiveDialog = InteractiveDialogState(
                        open = true,
                        kind = "confirm",
                        title = "Trust directory?",
                        options = listOf(InteractiveDialogOptionUi(label = "Yes, proceed")),
                    ),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = { sentKeys += it },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("发送回车").assertDoesNotExist()
        composeRule.onNodeWithText("回车确认").assertIsDisplayed().performClick()
        assertEquals(listOf(Key.KEY_ENTER), sentKeys)
    }

    @Test
    fun bridgeScreenSupportsLongPressAndDeleteForSessionsAndHistory() {
        val deletedSessions = mutableListOf<String>()
        val deletedHistory = mutableListOf<String>()
        var restoredCount = 0
        var opened = ""
        var summary = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(
                    bridgeName = "workstation",
                    sessions = listOf(
                        SessionEntity("b1", "live-1", "codex", "/repo/a", "Live task", null, true, 100L, 100L),
                    ),
                    history = listOf(
                        HistoryEntity("b1", "conv-1", "codex", "/repo/a", "Old task", "preview", 100L, null),
                    ),
                    tools = emptyList(),
                    workspaces = emptyList(),
                    error = null,
                    hiddenHistoryCount = 1,
                    onBack = {},
                    onRefresh = {},
                    onClickSession = { opened = it.sid },
                    onOpenSessionSummary = { summary = it.sid },
                    onClickHistory = {},
                    onStartNew = { _, _ -> },
                    onDeleteSession = { deletedSessions += it.sid },
                    onDeleteHistory = { deletedHistory += it.convId },
                    onRestoreHiddenHistory = { restoredCount++ },
                )
            }
        }
        composeRule.onNodeWithText("Live task").performClick()
        assertEquals("live-1", opened)
        composeRule.onNodeWithContentDescription("查看对话概要").performClick()
        assertEquals("live-1", summary)
        composeRule.onNodeWithText("Live task").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("停止").assertDoesNotExist()
        composeRule.onNodeWithTag("swipe_action_停止会话 live-1").assertWidthIsEqualTo(64.dp)
        composeRule.onNodeWithContentDescription("停止会话 live-1").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("停止并移除会话？").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertTrue(deletedSessions.isEmpty())

        // Long-press live session -> bottom sheet -> stop & remove -> confirmation dialog
        composeRule.onNodeWithText("Live task").performTouchInput { longClick() }
        composeRule.onNodeWithText("进入会话").assertDoesNotExist()
        composeRule.onNodeWithText("查看对话概要").assertDoesNotExist()
        composeRule.onNodeWithText("复制会话 ID").assertIsDisplayed()
        composeRule.onNodeWithText("停止并移除会话").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("停止并移除会话？").assertIsDisplayed()
        composeRule.onNodeWithText("停止并移除").performClick()
        assertEquals(listOf("live-1"), deletedSessions)

        // Switch to history tab -> verify restore banner + long-press remove
        composeRule.onNodeWithText("全部历史 (1)").performClick()
        composeRule.onNodeWithText("已隐藏 1 条历史").assertIsDisplayed()
        composeRule.onNodeWithText("恢复全部").performClick()
        assertEquals(1, restoredCount)

        composeRule.onNodeWithText("Old task").performTouchInput { longClick() }
        composeRule.onNodeWithText("从列表移除").assertIsDisplayed().performClick()
        assertEquals(listOf("conv-1"), deletedHistory)
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp")
    fun workspaceDiffSheetExpandsPerFileDiffAndOpensFullscreenPreview() {
        val rawDiff = """
            diff --git a/lua/one.lua b/lua/one.lua
            --- a/lua/one.lua
            +++ b/lua/one.lua
            @@ -1,2 +1,2 @@
             local a = 1
            -return 1
            +return 2
            diff --git a/new_untracked.lua b/new_untracked.lua
            new file mode 100644
            --- /dev/null
            +++ b/new_untracked.lua
            @@ -0,0 +1,1 @@
            +print("hello")
        """.trimIndent()
        val wc = WorkspaceContextUi(
            cwd = "/repo/sidekick.nvim",
            gitBranch = "feat-diff",
            changedFiles = listOf(
                ChangedFileUi("lua/one.lua", "M", added = 1, removed = 1),
                ChangedFileUi("new_untracked.lua", "??", added = 1, removed = 0),
            ),
            gitDiff = rawDiff,
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                WorkspaceContextSheet(
                    workspaceContext = wc,
                    loading = false,
                    initialTab = "diff",
                    onRefresh = { _ -> },
                    onAttachDiffSummary = {},
                    onInsertNvimSnippet = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithTag("workspace_diff_sheet").assertIsDisplayed()
        // Multi-file list starts collapsed; tap second file row to inspect untracked diff
        composeRule.onNodeWithText("+print(\"hello\")").assertDoesNotExist()
        composeRule.onNodeWithTag("diff_file_row_new_untracked.lua").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("workspace_diff_sheet").performScrollToNode(hasText("+print(\"hello\")"))
        composeRule.onNodeWithText("+print(\"hello\")").assertIsDisplayed()

        // Open fullscreen preview dialog and close it
        composeRule.onNodeWithContentDescription("全屏查看 Diff").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fullscreen_diff_dialog").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("关闭全屏 Diff").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("fullscreen_diff_dialog").assertDoesNotExist()
    }

    @Test
    fun userBubbleLongPressShowsCopyQuoteAndReeditActions() {
        var sentPayload = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    sessionId = "codex 1",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_USER", """[{"type":"text","text":"explain main loop"}]""", createdMs = 1L, model = null),
                    ),
                    decodeParts = { listOf(UiPart.Text("explain main loop")) },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { txt, submit -> if (submit) sentPayload = txt },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        // Wait for the initial 2.4s SessionTitleDetailsOverlay peek to auto-collapse so the top bubble is unobstructed.
        composeRule.mainClock.advanceTimeBy(2600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("explain main loop").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("复制消息").assertIsDisplayed()
        composeRule.onNodeWithText("引用回复").assertIsDisplayed()
        composeRule.onNodeWithText("填入输入框重编").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("发送").performClick()
        assertEquals("explain main loop", sentPayload)
    }

    @Test
    fun findNvimMuxSessionMatchesConversationOrNewMuxSession() {
        val oldMux = Session(
            id = "codex 1111 existing",
            tool = "codex",
            cwd = "/repo/sidekick.nvim",
            backend = Backend.BACKEND_TMUX,
            live = true,
            last_activity_unix_ms = 100L,
        )
        val sameConvMux = Session(
            id = "codex 1111 new-conv",
            tool = "codex",
            cwd = "/repo/sidekick.nvim",
            backend = Backend.BACKEND_TMUX,
            live = true,
            conversation = Conversation(id = "conv-123", provider = "codex", resumable = true),
            last_activity_unix_ms = 200L,
        )
        val rpcTwin = Session(
            id = "codex 1111 rpc-new",
            tool = "codex",
            cwd = "/repo/sidekick.nvim",
            backend = Backend.BACKEND_RPC,
            live = true,
            conversation = Conversation(id = "conv-123", provider = "codex", resumable = true),
            last_activity_unix_ms = 300L,
        )
        val matchedByConv = findNvimMuxSession(
            sessions = listOf(oldMux, rpcTwin, sameConvMux),
            previousSid = "codex 1111 rpc-prev",
            existingSidsBeforeHandover = setOf(oldMux.id, "codex 1111 rpc-prev"),
            tool = "codex",
            cwd = "/repo/sidekick.nvim",
            convId = "conv-123",
        )
        assertEquals(sameConvMux.id, matchedByConv?.id)

        val freshAnonMux = Session(
            id = "codex 1111 anon",
            tool = "codex",
            cwd = "/repo/sidekick.nvim/",
            backend = Backend.BACKEND_ZELLIJ,
            live = true,
            last_activity_unix_ms = 250L,
        )
        val matchedByNewMux = findNvimMuxSession(
            sessions = listOf(oldMux, freshAnonMux),
            previousSid = "codex 1111 rpc-prev",
            existingSidsBeforeHandover = setOf(oldMux.id, "codex 1111 rpc-prev"),
            tool = "codex",
            cwd = "/repo/sidekick.nvim",
            convId = "conv-999",
        )
        assertEquals(freshAnonMux.id, matchedByNewMux?.id)

        val noMatch = findNvimMuxSession(
            sessions = listOf(oldMux, rpcTwin),
            previousSid = "codex 1111 rpc-prev",
            existingSidsBeforeHandover = setOf(oldMux.id, "codex 1111 rpc-prev"),
            tool = "codex",
            cwd = "/repo/sidekick.nvim",
            convId = "conv-other",
        )
        assertNull(noMatch)
    }

    @Test
    fun sessionContentShowsNvimHandoverBannerWithTakeoverAndBackActions() {
        var tookOver = false
        var wentBack = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    sessionId = "codex 1",
                    convId = "conv-1",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    nvimHandover = NvimHandoverState(
                        active = true,
                        switching = false,
                        message = "会话已移交至本地 Neovim（开启 cli.mux 可双端实时同步）",
                        canTakeOverBack = true,
                    ),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = { wentBack = true },
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onTakeOverAsRpc = { tookOver = true },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithTag("nvim_handover_banner").assertIsDisplayed()
        composeRule.onNodeWithText("会话已移交至本地 Neovim（开启 cli.mux 可双端实时同步）").assertIsDisplayed()
        composeRule.onNodeWithText("切换流式").assertIsDisplayed().performClick()
        assertTrue(tookOver)
        composeRule.onNodeWithText("返回列表").assertIsDisplayed().performClick()
        assertTrue(wentBack)
    }

    @Test
    fun assistantWorkLogLongPressCollapsesCurrentAndAllChains() {
        val parts = mapOf(
            "a1" to listOf(
                UiPart.Thinking("第1轮思考"),
                UiPart.ToolCall("c1", "read_file", """{"Path":"/repo/A.kt"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolCall("c2", "read_file", """{"Path":"/repo/B.kt"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolCall("c3", "read_file", """{"Path":"/repo/C.kt"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolCall("c4", "bash", """{"command":"echo ok"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.Text("第1轮完成"),
            ),
            "t1" to listOf(
                UiPart.ToolResult("c1", "A", isError = false, truncated = false),
                UiPart.ToolResult("c2", "B", isError = false, truncated = false),
                UiPart.ToolResult("c3", "C", isError = false, truncated = false),
                UiPart.ToolResult("c4", "ok", isError = false, truncated = false),
            ),
            "u2" to listOf(UiPart.Text("继续检查")),
            "a2" to listOf(
                UiPart.Thinking("第2轮思考"),
                UiPart.ToolCall("c5", "bash", """{"command":"git status"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.Text("第2轮完成"),
            ),
            "t2" to listOf(
                UiPart.ToolResult("c5", "clean", isError = false, truncated = false),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi rpc",
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "a1", createdMs = 1L, model = "deepseek-v4.1"),
                        MessageEntity("b1", "c1", 2, "ROLE_TOOL", "t1", createdMs = 2L, model = null),
                        MessageEntity("b1", "c1", 3, "ROLE_USER", "u2", createdMs = 3L, model = null),
                        MessageEntity("b1", "c1", 4, "ROLE_ASSISTANT", "a2", createdMs = 4L, model = "deepseek-v4.1"),
                        MessageEntity("b1", "c1", 5, "ROLE_TOOL", "t2", createdMs = 5L, model = null),
                    ),
                    streamingDraft = StreamingMessageState(active = false),
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600L)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(2600L)
        composeRule.waitForIdle()

        // Timeline layout: each turn's reasoning is its own collapsible row, and the assistant
        // turn's long-press menu still offers chain-wide collapse for long tool sequences.
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("第1轮思考").assertDoesNotExist()
        val n = composeRule.onAllNodesWithTag("timeline_thinking_row").onFirst().fetchSemanticsNode()
        println("DEBUG nodeActions=" + n.config.map { it.key.name }.joinToString(","))
        composeRule.onAllNodesWithTag("timeline_thinking_row").onFirst().performClick()
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("第1轮思考").performScrollTo().assertIsDisplayed()

        // A finished turn starts collapsed, so the tool row shows one line until it is opened.
        composeRule.onAllNodesWithTag("timeline_tool_row").onFirst()
            .performScrollTo()
            .assertIsDisplayed()

        // Long-press a tool row to reach the turn menu; with everything still collapsed the menu
        // offers the expand action, not the collapse one.
        composeRule.onAllNodesWithTag("timeline_tool_row").onFirst()
            .performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.waitForIdle()
        // The menu is a bottom sheet outside the scrolling list, so no scroll is needed.
        composeRule.onNodeWithText("展开当前调用链路").assertIsDisplayed()
        composeRule.onNodeWithText("收拢全部调用链路").assertIsDisplayed()
        composeRule.onNodeWithText("展开当前调用链路").performClick()
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()

        // Turn 2 reasoning opens independently of turn 1.
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(2)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("timeline_thinking_row").onLast().performClick()
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("第2轮思考").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sessionPendingUserInputJumpBannerHeadersPreviewsAndComposerRouting() {
        var submittedInput: Triple<String, List<RuntimeAnswerInput>, Boolean>? = null
        var sentRawInput: Pair<String, Boolean>? = null
        val qJson = """{"questions":[{"header":"Scope","question":"选择目标模块？","options":[{"label":"Server","description":"Go 后端"}]}]}"""
        val messages = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = "gpt-5"),
        )
        val parts = listOf(
            UiPart.ToolCall("tc-q1", "ask_user_question", qJson, "TOOL_CALL_STATUS_RUNNING"),
        )
        val req = RuntimeRequestUi(
            requestId = "req-rpiv-1",
            kind = RuntimeRequestKindUi.USER_INPUT,
            title = "选择目标模块？",
            questions = listOf(
                RuntimeQuestionUi(
                    id = "q1",
                    header = "Scope",
                    question = "选择目标模块？",
                    options = listOf(
                        RuntimeRequestOptionUi("1. Server — Go 后端", "Server", "Go 后端", preview = "go runtime"),
                        RuntimeRequestOptionUi("2. Android — 移动端", "Android", "Compose UI"),
                    ),
                    multiSelect = false,
                    allowCustomAnswer = true,
                ),
                RuntimeQuestionUi(
                    id = "q2",
                    header = "Note",
                    question = "补充说明",
                    options = emptyList(),
                    multiSelect = false,
                    allowCustomAnswer = true,
                ),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "pi rpc",
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = messages,
                    pendingRuntimeRequests = listOf(req),
                    decodeParts = { parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { txt, sub -> sentRawInput = txt to sub },
                    onSendKey = {},
                    onRespondUserInput = { id, ans, c -> submittedInput = Triple(id, ans, c) },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        // Jump banner exists at top, plus question header, option preview, multi-question counter & disabled guard.
        composeRule.onNodeWithTag("pending_request_jump_banner").assertExists()
        composeRule.onAllNodesWithText("Scope")[0].assertExists()
        composeRule.onNodeWithText("go runtime").assertExists()
        composeRule.onNodeWithText("1 / 2").assertExists()
        composeRule.onNodeWithText("下一步").assertIsNotEnabled()

        // Collapse card -> jump banner is prominently displayed -> tap it to re-expand card.
        composeRule.onNodeWithContentDescription("收起提问卡片").performClick()
        composeRule.onNodeWithTag("pending_user_input_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("pending_request_jump_banner").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("pending_user_input_card").assertIsDisplayed()

        // One of two answers must not enable partial submission.
        composeRule.onNodeWithTag("user_input_questions_list").performScrollToNode(hasText("Android"))
        composeRule.onNodeWithText("Android").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("下一步").performClick()
        composeRule.onNodeWithText("2 / 2").assertExists()
        composeRule.onNodeWithText("提交回答").assertIsNotEnabled()

        // Collapse card, then type into the bottom composer and hit send -> routes to onRespondUserInput instead of raw prompt.
        composeRule.onNodeWithContentDescription("收起提问卡片").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("输入文字直接回复当前提问…").assertExists()
        composeRule.onNode(hasSetTextAction()).performTextInput("自定义答复内容")
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.waitForIdle()

        assertEquals(null, sentRawInput)
        val res = submittedInput!!
        assertEquals("req-rpiv-1", res.first)
        assertEquals(false, res.third)
        assertEquals("q1", res.second[0].questionId)
        assertEquals(listOf("2. Android — 移动端"), res.second[0].selectedValues)
        assertEquals("q2", res.second[1].questionId)
        assertEquals("自定义答复内容", res.second[1].customText)
    }

    @Test
    fun optionalQuestionLeavesComposerAvailableAndRecoveryRequiresExplicitSend() {
        val optional = RuntimeRequestUi(
            requestId = "async",
            kind = RuntimeRequestKindUi.USER_INPUT,
            questions = listOf(RuntimeQuestionUi("note", question = "补充说明")),
            blocking = false,
        )
        val pending = androidx.compose.runtime.mutableStateOf(listOf(optional))
        val sent = mutableListOf<String>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "Codex", tool = "codex", structuredHistory = true, isRpcSession = true,
                    live = true, connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(), pendingRuntimeRequests = pending.value,
                    recoveredAnswer = if (pending.value.isEmpty()) "待补充" else "",
                    decodeParts = { emptyList() }, screenLines = emptyList(), screenRevision = 1L,
                    toast = null, onClearToast = {}, onBack = {}, onFocusChanged = {}, onSendKey = {},
                    onSendInput = { text, _ -> sent.add(text) },
                    onRespondUserInput = { _, _, _ -> error("普通消息不应提交到可选提问") },
                )
            }
        }
        composeRule.onNodeWithText("可稍后回答").assertExists()
        composeRule.onNodeWithContentDescription("收起提问卡片").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("普通消息")
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.runOnIdle { pending.value = emptyList() }
        composeRule.onNodeWithText("取回草稿").performClick()
        composeRule.onNodeWithText("待补充").assertExists()
        assertEquals(listOf("普通消息"), sent)
    }

    @Test
    fun sessionRpcInteractiveQuestionCardRoutesOptionClickToRespondUserInput() {
        var sentKeys: List<Key> = emptyList()
        var submittedInput: Triple<String, List<RuntimeAnswerInput>, Boolean>? = null
        val qJson = """{"questions":[{"header":"方向","question":"选择检查项？","options":[{"label":"单元测试","description":"快速验证"},{"label":"全量回归","description":"完整测试"}]}]}"""
        val parts = listOf(
            UiPart.ToolCall("q-rpc", "ask_user_question", qJson, "TOOL_CALL_STATUS_RUNNING"),
        )
        val req = RuntimeRequestUi(
            requestId = "req-rpc-q1",
            kind = RuntimeRequestKindUi.USER_INPUT,
            title = "选择检查项？",
            questions = listOf(
                RuntimeQuestionUi(
                    id = "q-rpc-id",
                    header = "方向",
                    question = "选择检查项？",
                    options = listOf(
                        RuntimeRequestOptionUi("opt-1-raw", "单元测试", "快速验证"),
                        RuntimeRequestOptionUi("opt-2-raw", "全量回归", "完整测试"),
                    ),
                ),
            ),
        )
        var pending by mutableStateOf(listOf(req))
        var answered by mutableStateOf(false)
        val replay = listOf(
            UiPart.ToolCall("select-1", "request_user_input",
                """{"questions":[{"id":"select-1","question":"[方向] 选择检查项？","options":["1. 单元测试 — 快速验证","2. 全量回归 — 完整测试"]}]}""",
                "TOOL_CALL_STATUS_COMPLETED"),
            UiPart.ToolResult("select-1", "2. 全量回归 — 完整测试", isError = false, truncated = false),
        )
        composeRule.setContent {
            val rows = if (answered) listOf(
                MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "select", createdMs = 2L, model = "gpt-5"),
            ) else emptyList()

            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi rpc",
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "[]", createdMs = 1L, model = "gpt-5")) + rows,
                    pendingRuntimeRequests = pending,
                    decodeParts = { if (it == "select") replay else parts },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onSendKeys = { sentKeys = it },
                    onRespondUserInput = { id, ans, c -> submittedInput = Triple(id, ans, c) },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        // The live request is answered by the docked card; the transcript must not render a second
        // copy of the same question that disagrees with it.
        composeRule.onNodeWithTag("interactive_question_card").assertDoesNotExist()

        // Picking an option only marks it: nothing is submitted until "提交回答" is pressed.
        composeRule.onNodeWithTag("docked_question_option_1").performClick()
        composeRule.waitForIdle()
        assertNull(submittedInput)
        composeRule.onNodeWithText("提交回答").performClick()
        composeRule.waitForIdle()

        assertEquals(emptyList<Key>(), sentKeys)
        val res = submittedInput!!
        assertEquals("req-rpc-q1", res.first)
        assertEquals(false, res.third)
        assertEquals("q-rpc-id", res.second[0].questionId)
        assertEquals(listOf("opt-2-raw"), res.second[0].selectedValues)
        composeRule.runOnIdle { pending = emptyList() }
        composeRule.onNodeWithTag("readonly_question_row").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("interactive_question_card").assertDoesNotExist()
        composeRule.runOnIdle { answered = true }
        composeRule.mainClock.advanceTimeBy(46_000)
        composeRule.onNodeWithTag("readonly_question_row").assertDoesNotExist()
        composeRule.onNodeWithText("等待你的选择").assertDoesNotExist()
        composeRule.onNodeWithTag("answered_question_row").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("收起问题详情").assertExists()
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun sessionComposerSupportsRunningStopAndMidTurnSteerButton() {
        var interrupted = false
        var sentSteer: Pair<String, Boolean>? = null
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "pi rpc",
                    sessionConfig = SessionConfigUi(
                        model = "provider/long-model-name-preview-2026",
                        thinkingLevel = "high", availableThinkingLevels = listOf("low", "high"), isRunning = true,
                    ),
                    tool = "pi",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    streamingDraft = StreamingMessageState(active = true, status = "思考中…", text = "正在分析…"),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { txt, sub -> sentSteer = txt to sub },
                    onSendKey = {},
                    onInterruptTurn = { interrupted = true },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        // Empty composer while running shows Stop; typing reveals Steer button beside Stop.
        composeRule.onNodeWithContentDescription("停止生成").assertIsDisplayed()
        composeRule.onNodeWithTag("composer_steer_button").assertDoesNotExist()
        composeRule.onNodeWithText("继续补充要求…").assertExists()

        composeRule.onNode(hasSetTextAction()).performTextInput("改用方案B\n补充测试")
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("停止生成").assertIsDisplayed()
        val model = composeRule.onNodeWithTag("composer_config_pill").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val stop = composeRule.onNodeWithTag("composer_stop_button").fetchSemanticsNode().boundsInRoot
        assertTrue("long model name must not displace stop", model.right <= stop.left + 1f)
        val steer = composeRule.onNodeWithTag("composer_steer_button").fetchSemanticsNode().boundsInRoot
        val stopFace = composeRule.onNodeWithTag("composer_stop_face", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val steerFace = composeRule.onNodeWithTag("composer_steer_face", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(stop.height, steer.height, 1f)
        assertEquals(stopFace.top, steerFace.top, 1f)
        assertEquals(stopFace.bottom, steerFace.bottom, 1f)
        assertTrue(stop.height > stopFace.height)
        assertTrue(stop.right <= steer.left + 1f)
        composeRule.onNodeWithTag("composer_steer_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("改用方案B\n补充测试" to true, sentSteer)
        composeRule.onNodeWithContentDescription("停止生成").performClick()
        assertTrue(interrupted)
    }

    @Test
    fun sessionComposerClearsFieldAfterSendAndKeepsSendBelowTheField() {
        val sent = mutableListOf<String>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { text, submit -> if (submit) sent += text },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Idle composer is a single line: field + send, no action row to waste vertical space.
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("发送").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("添加附件").assertIsDisplayed()
        val idleField = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val idleSend = composeRule.onNodeWithTag("composer_send_button").fetchSemanticsNode().boundsInRoot
        assertTrue("idle send rides the field row", kotlin.math.abs(idleSend.top - idleField.top) < 24f)

        // Typing expands a bottom action row; the send affordance moves below the field so a
        // four-line prompt can never lift it into the air.
        composeRule.onNode(hasSetTextAction()).performTextInput("发送后必须清空")
        composeRule.waitForIdle()
        val typedField = composeRule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val typedSend = composeRule.onNodeWithTag("composer_send_button").fetchSemanticsNode().boundsInRoot
        val attach = composeRule.onNodeWithContentDescription("添加附件").fetchSemanticsNode().boundsInRoot
        assertTrue("expanded send must sit below the field", typedSend.top >= typedField.bottom - 1f)
        assertTrue("expanded send shares the action row", kotlin.math.abs(typedSend.top - attach.top) < 24f)

        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("发送后必须清空"), sent)
        composeRule.onNode(hasSetTextAction() and hasText("")).assertIsDisplayed()
    }

    @Test
    fun chatFileExplorerClassifiesWechatQqFeishuAndFiltersRegularFiles() {
        assertEquals(dev.ddgrcf.sidekick.ui.ChatFileSource.WECHAT, dev.ddgrcf.sidekick.ui.classifyChatFileSource("/storage/emulated/0/Download/WeiXin/需求.pdf"))
        assertEquals(dev.ddgrcf.sidekick.ui.ChatFileSource.QQ, dev.ddgrcf.sidekick.ui.classifyChatFileSource("/storage/emulated/0/Android/data/com.tencent.mobileqq/Tencent/QQfile_recv/log.zip"))
        assertEquals(dev.ddgrcf.sidekick.ui.ChatFileSource.FEISHU, dev.ddgrcf.sidekick.ui.classifyChatFileSource("/storage/emulated/0/Download/Lark/design.md"))
        assertEquals(MediaKind.FILE, dev.ddgrcf.sidekick.ui.inferMediaKind("application/pdf", "需求.pdf"))

        var picked = emptyList<PendingAttachment>()
        val scanResult = dev.ddgrcf.sidekick.ui.ChatFileScanResult(
            files = listOf(
                dev.ddgrcf.sidekick.ui.DiscoveredChatFile(
                    id = "1",
                    name = "微信方案.pdf",
                    uri = "/sdcard/Download/WeiXin/微信方案.pdf",
                    sizeBytes = 2048L,
                    lastModifiedMs = 1700000000000L,
                    mimeType = "application/pdf",
                    kind = MediaKind.FILE,
                    source = dev.ddgrcf.sidekick.ui.ChatFileSource.WECHAT,
                    dirHint = "WeiXin",
                ),
                dev.ddgrcf.sidekick.ui.DiscoveredChatFile(
                    id = "2",
                    name = "飞书周报.md",
                    uri = "/sdcard/Download/Lark/飞书周报.md",
                    sizeBytes = 512L,
                    lastModifiedMs = 1700000001000L,
                    mimeType = "text/markdown",
                    kind = MediaKind.FILE,
                    source = dev.ddgrcf.sidekick.ui.ChatFileSource.FEISHU,
                    dirHint = "Lark",
                ),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.ChatAppFileExplorerSheet(
                    onDismiss = {},
                    onSelectFiles = { picked = it },
                    onOpenSystemPicker = {},
                    initialFilesForTest = scanResult,
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("微信方案.pdf").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("飞书周报.md").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_file_source_feishu").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("微信方案.pdf").assertDoesNotExist()
        composeRule.onNodeWithText("飞书周报.md").assertIsDisplayed().performClick()
        assertEquals(0, picked.size)
        composeRule.onNodeWithText("添加 (2)").performClick()
        assertEquals(setOf("飞书周报.md", "微信方案.pdf"), picked.map { it.name }.toSet())
        assertEquals(2, picked.size)
        assertEquals(MediaKind.FILE, picked.first().kind)
    }

    @Test
    fun sessionComposerSendButtonStaysVisibleWithLongModelLabel() {
        val cfg = SessionConfigUi(
            sessionId = "pi-rpc-long",
            model = "openrouter/anthropic/claude-sonnet-4.5-with-extremely-long-suffix",
            thinkingLevel = "xhigh",
            runtimeMode = RuntimeModeUi.APPROVAL_REQUIRED,
            availableThinkingLevels = listOf("off", "medium", "high", "xhigh"),
            supportedRuntimeModes = listOf(RuntimeModeUi.APPROVAL_REQUIRED),
            isRunning = false,
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                // Constrain to a narrow-phone width: the overflow only bites when
                // fixed children (three icon buttons + send) plus the pill exceed
                // the row, which a wide test surface would never reproduce.
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.width(360.dp),
                ) {
                    SessionContent(
                        title = "pi rpc",
                        tool = "pi",
                        structuredHistory = true,
                        isRpcSession = true,
                        live = true,
                        connectionState = ConnectionState.CONNECTED,
                        messages = emptyList(),
                        streamingDraft = StreamingMessageState(),
                        sessionConfig = cfg,
                        decodeParts = { emptyList() },
                        screenLines = emptyList(),
                        screenRevision = 1L,
                        toast = null,
                        onClearToast = {},
                        onBack = {},
                        onSendInput = { _, _ -> },
                        onSendKey = {},
                        onFocusChanged = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // Both rows reserve the full send target, even when the active model has a long name.
        composeRule.onNodeWithContentDescription("发送").assertIsDisplayed().assertWidthIsEqualTo(48.dp)
        composeRule.onNode(hasSetTextAction()).performTextInput("hello")
        composeRule.onNodeWithTag("composer_config_pill").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("发送").assertIsDisplayed().assertWidthIsEqualTo(48.dp)
    }

    @Test
    fun sessionChatRendersAnsweredQuestionInTimelineCollapsedAndExpandable() {
        val qJson = """{"questions":[{"header":"方案","question":"选择去重实现？","options":[{"label":"方案 A"},{"label":"方案 B"}]}]}"""
        val partsByKey = mapOf(
            "a1" to listOf(
                UiPart.Text("先检查现有代码。"),
                UiPart.ToolCall("q1", "ask_user_question", qJson, "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t1" to listOf(UiPart.ToolResult("q1", "方案 A", isError = false, truncated = false)),
            "a2" to listOf(UiPart.Text("已按方案 A 完成修改。")),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "claude session",
                    tool = "claude",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "a1", createdMs = 1L, model = "claude-sonnet-4"),
                        MessageEntity("b1", "c1", 2, "ROLE_TOOL", "t1", createdMs = 2L, model = null),
                        MessageEntity("b1", "c1", 3, "ROLE_ASSISTANT", "a2", createdMs = 3L, model = "claude-sonnet-4"),
                    ),
                    decodeParts = { partsByKey[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        // Answered question collapses into a compact inline row (not the full interactive card)
        // and sits above the final summary prose in chronological order.
        composeRule.onNodeWithTag("interactive_question_card").assertDoesNotExist()
        val rowNode = composeRule.onNodeWithTag("answered_question_row").assertIsDisplayed()
        val finalProse = composeRule.onNodeWithText("已按方案 A 完成修改。").assertIsDisplayed()
        val rowTop = rowNode.fetchSemanticsNode().boundsInRoot.top
        val proseTop = finalProse.fetchSemanticsNode().boundsInRoot.top
        assertTrue("answered question ($rowTop) should appear above final prose ($proseTop)", rowTop < proseTop)

        // Tap row to expand options.
        rowNode.performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("选择去重实现？").assertIsDisplayed()
        composeRule.onNodeWithText("方案 B").assertIsDisplayed()
    }

    @Test
    fun bridgeScreenRendersSessionActivityStatesAcrossTabs() {
        val now = System.currentTimeMillis()
        val sessions = listOf(
            SessionEntity("b1", "s-approval", "codex", "/repo/a", "Approval task", "c-ap", true, now, now),
            SessionEntity("b1", "s-input", "claude", "/repo/b", "Input task", "c-in", true, now, now),
            SessionEntity("b1", "s-working", "pi", "/repo/c", "Working task", "c-wk", true, now, now),
            SessionEntity("b1", "s-error", "devin", "/repo/d", "Error task", "c-er", true, now, now),
            SessionEntity("b1", "s-idle", "antigravity", "/repo/e", "Idle task", "c-id", true, now, now),
        )
        val activities = mapOf(
            "s-approval" to SessionLiveActivity(SessionActivityState.APPROVAL, "申请执行 git reset"),
            "s-input" to SessionLiveActivity(SessionActivityState.INPUT, "2 个问题等待你的选择"),
            "s-working" to SessionLiveActivity(SessionActivityState.WORKING, "运行 go test", sinceMs = now - 5_000L),
            "s-error" to SessionLiveActivity(SessionActivityState.ERROR, "上次运行异常中断"),
            "s-idle" to SessionLiveActivity(SessionActivityState.IDLE),
        )
        val history = listOf(
            HistoryEntity("b1", "c-wk", "pi", "/repo/c", "Working task", "running", now, "s-working"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(
                    bridgeName = "workstation",
                    sessions = sessions,
                    history = history,
                    sessionActivities = activities,
                    tools = emptyList(),
                    workspaces = emptyList(),
                    error = null,
                    onBack = {},
                    onRefresh = {},
                    onClickSession = {},
                    onClickHistory = {},
                    onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()
        for (label in listOf("等待审批", "等你回答", "工作中", "异常中断", "空闲")) {
            composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasContentDescription(label))
            composeRule.onNodeWithContentDescription(label).assertIsDisplayed()
            composeRule.onNodeWithText(label, substring = true).assertDoesNotExist()
        }
        composeRule.onNodeWithText("申请执行 git reset").assertDoesNotExist()

        composeRule.onNodeWithText("全部历史 (1)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Working task").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("工作中").assertIsDisplayed()
        composeRule.onNodeWithText("工作中", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Working task").performTouchInput { longClick() }
        composeRule.onNodeWithText("运行 go test", substring = true).assertIsDisplayed()
    }

    @Test
    fun dockedQuestionOptionLongPressOpensHoverPreviewAndSelects() {
        val longOption = "完整方案说明：保留本地缓存并在后台增量补拉最新历史消息，同时通过压缩通道减少弱网传输体积以避免长时间白屏。"
        val submitted = mutableListOf<List<RuntimeAnswerInput>>()
        val req = RuntimeRequestUi(
            requestId = "req-long-1",
            kind = RuntimeRequestKindUi.USER_INPUT,
            title = "选择同步策略",
            questions = listOf(
                RuntimeQuestionUi(
                    id = "q-sync",
                    header = "同步策略",
                    question = "当本地暂无缓存时，应该采用哪种 **首屏同步** 方案？",
                    options = listOf(
                        RuntimeRequestOptionUi(id = "opt-a", label = longOption, description = "推荐方案，兼顾首屏速度与流量"),
                        RuntimeRequestOptionUi(id = "opt-b", label = "全量同步"),
                    ),
                ),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                DockedUserInputCard(
                    request = req,
                    onSubmit = { answers, _ -> submitted += answers },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("docked_question_option_0").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("question_hover_preview_dialog").assertIsDisplayed()
        composeRule.onAllNodesWithText("推荐方案，兼顾首屏速度与流量").onLast().assertIsDisplayed()
        composeRule.onNodeWithText("选择此项").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("question_hover_preview_dialog").assertDoesNotExist()
        composeRule.onNodeWithText("提交回答").assertIsEnabled().performClick()
        assertEquals(1, submitted.size)
        assertEquals(listOf("opt-a"), submitted.first().first().selectedValues)
    }

    @Test
    fun sessionContentRendersConnectingAndSyncingStatesWithoutFalseConnectedEmptyPage() {
        val loadState = androidx.compose.runtime.mutableStateOf(TranscriptLoadState.CONNECTING)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTING,
                    transcriptLoadState = loadState.value,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 0L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("正在连接 pi 会话…").assertIsDisplayed()
        composeRule.onAllNodesWithText("已连接到 pi 会话").assertCountEquals(0)

        loadState.value = TranscriptLoadState.SYNCING
        composeRule.waitForIdle()
        composeRule.onNodeWithText("正在同步对话内容…").assertIsDisplayed()
        composeRule.onAllNodesWithText("已连接到 pi 会话").assertCountEquals(0)
    }

    @Test
    fun longPressCollapseCurrentAndAllWorkLogChainsActuallyCollapsesAndExpands() {
        val messages = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "gemini-3-pro"),
            MessageEntity("b1", "c1", 3, "ROLE_USER", "u2", createdMs = 3L, model = null),
            MessageEntity("b1", "c1", 4, "ROLE_ASSISTANT", "a2", createdMs = 4L, model = "gemini-3-pro"),
        )
        val parts = mapOf(
            "u1" to listOf(UiPart.Text("第1轮问题")),
            "a1" to listOf(
                UiPart.ToolCall("tc1", "run_command", """{"command":"echo step1"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolResult("tc1", "step1", isError = false, truncated = false),
            ),
            "u2" to listOf(UiPart.Text("第2轮问题")),
            "a2" to listOf(
                UiPart.ToolCall("tc2", "run_command", """{"command":"echo step2"}""", "TOOL_CALL_STATUS_RUNNING"),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("timeline_tool_row").assertCountEquals(2)

        // Collapse Turn 2 (running command) via long-press -> 收拢当前调用链路.
        composeRule.onAllNodesWithTag("timeline_tool_row").onLast().performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("收拢当前调用链路").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("timeline_collapsed_summary").assertCountEquals(1)
        composeRule.onAllNodesWithTag("timeline_tool_row").assertCountEquals(1)

        // Long-press collapsed summary to expand Turn 2 back -> 展开当前调用链路.
        composeRule.onNodeWithTag("timeline_collapsed_summary").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("展开当前调用链路").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("timeline_collapsed_summary").assertCountEquals(0)
        composeRule.onAllNodesWithTag("timeline_tool_row").assertCountEquals(2)

        // Long-press Turn 1 and collapse ALL chains -> 收拢全部调用链路.
        composeRule.onAllNodesWithTag("timeline_tool_row").onFirst().performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("收拢全部调用链路").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("timeline_collapsed_summary").assertCountEquals(2)
        composeRule.onAllNodesWithTag("timeline_tool_row").assertCountEquals(0)
    }

    @Test
    fun apkFileCardDoesNotAutoFetchAndShowsDownloadProgressAndInstallStates() {
        var autoFetchCalls = 0
        var openCalls = 0
        var cancelledId: String? = null
        val progressState = androidx.compose.runtime.mutableStateOf<Map<String, Pair<Long, Long>>>(emptyMap())
        val fetchedState = androidx.compose.runtime.mutableStateOf<Map<String, String>>(emptyMap())

        val apkMedia = UiPart.Media(
            mediaId = "apk-sha-1",
            kind = "file",
            mimeType = "application/vnd.android.package-archive",
            name = "app-release.apk",
            sizeBytes = 3_565_158L,
        )
        val parts = mapOf(
            "a1" to listOf(
                UiPart.Text("构建完成。"),
                apkMedia,
            ),
        )
        val messages = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "a1", createdMs = 10L, model = "gemini-3-pro"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    fetchedMediaPaths = fetchedState.value,
                    mediaDownloadProgress = progressState.value,
                    onRequestMedia = { autoFetchCalls++ },
                    onOpenFile = { openCalls++ },
                    onCancelFileDownload = { cancelledId = it },
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, autoFetchCalls)
        composeRule.onNodeWithTag("media_file_card").assertIsDisplayed()
        composeRule.onNodeWithText("app-release.apk").assertIsDisplayed()
        composeRule.onNodeWithText("下载安装").assertIsDisplayed()

        composeRule.onNodeWithTag("media_file_card").performClick()
        assertEquals(1, openCalls)

        progressState.value = mapOf("apk-sha-1" to (1_782_579L to 3_565_158L))
        composeRule.waitForIdle()
        // Media progress lives on the card only (the composer transfer bar no longer
        // mirrors media downloads), so exactly one 50% exists.
        composeRule.onAllNodesWithText("50%", substring = true).assertCountEquals(1)
        composeRule
            .onNode(hasParent(hasTestTag("media_file_card")) and hasText("50%", substring = true), useUnmergedTree = true)
            .assertExists()
        composeRule.onNodeWithTag("media_file_cancel").performClick()
        assertEquals("apk-sha-1", cancelledId)

        progressState.value = emptyMap()
        fetchedState.value = mapOf("apk-sha-1" to "/tmp/app-release.apk")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("安装").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [27])
    fun toolRowLongPressOnlyTriggersOnTitleNotExpandedOutput() {
        val messages = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "gemini-3-pro"),
        )
        val parts = mapOf(
            "u1" to listOf(UiPart.Text("检查测试输出")),
            "a1" to listOf(
                UiPart.Thinking("第1轮思考详情内容"),
                UiPart.ToolCall("tc1", "run_command", """{"command":"echo step1"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolResult("tc1", "step1 output line 1\nstep1 output line 2", isError = false, truncated = false),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Expand both thinking body and tool output body.
        composeRule.onNodeWithTag("timeline_thinking_row").performClick()
        composeRule.onNodeWithTag("timeline_tool_row").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timeline_thinking_body").assertIsDisplayed()
        composeRule.onNodeWithTag("timeline_tool_output").assertIsDisplayed()

        // Long-pressing expanded output or thinking text must NOT open the chain-collapse menu.
        composeRule.onNodeWithTag("timeline_tool_output").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("收拢当前调用链路").assertCountEquals(0)
        composeRule.onAllNodesWithText("收拢全部调用链路").assertCountEquals(0)

        composeRule.onNodeWithTag("timeline_thinking_body").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("收拢当前调用链路").assertCountEquals(0)
        composeRule.onAllNodesWithText("收拢全部调用链路").assertCountEquals(0)

        // Long-pressing the tool title row DOES open the menu.
        composeRule.onNodeWithTag("timeline_tool_row").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("收拢当前调用链路").assertIsDisplayed()
        composeRule.onNodeWithText("收拢全部调用链路").assertIsDisplayed()

        // Collapse and re-expand to dismiss the menu, then verify long-pressing the thinking title row also opens it.
        composeRule.onNodeWithText("收拢当前调用链路").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timeline_collapsed_summary").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("展开当前调用链路").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("timeline_thinking_row").performTouchInput { longClick() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("收拢当前调用链路").assertIsDisplayed()
        composeRule.onNodeWithText("收拢全部调用链路").assertIsDisplayed()
    }

    @Test
    fun scrollToBottomButtonAppearsWhenScrolledUpAndReturnsToLatestMessageOnTap() {
        val messages = (1..20).flatMap { idx ->
            listOf(
                MessageEntity("b1", "c1", idx * 2 - 1L, "ROLE_USER", "u$idx", createdMs = idx * 2L, model = null),
                MessageEntity("b1", "c1", idx * 2L, "ROLE_ASSISTANT", "a$idx", createdMs = idx * 2L + 1L, model = "gemini-3-pro"),
            )
        }
        val parts = (1..20).associate { idx -> "u$idx" to listOf(UiPart.Text("用户问题 $idx\n" + "内容行 ".repeat(12))) } +
            (1..20).associate { idx -> "a$idx" to listOf(UiPart.Text("助手回复 $idx\n" + "详细说明 ".repeat(16))) }

        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Scroll up to the very first message so the scroll-to-bottom button appears.
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()

        // Tapping the full 48dp button smoothly scrolls back to the bottom and hides the button.
        composeRule.onNodeWithTag("scroll_to_bottom_button").performClick()
        composeRule.mainClock.advanceTimeBy(1_500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("助手回复 20", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)
    }

    @Test
    fun quotaPlanWithoutWindowsRemainsVisible() {
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(
                    config = SessionConfigUi(quota = QuotaInfoUi(plan = " pro ")),
                    requestedUsage = "quota",
                    onSelectModel = {}, onSelectThinking = {}, onSelectRuntimeMode = {}, onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithText("订阅套餐").assertIsDisplayed()
        composeRule.onNodeWithText("PRO").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("暂无额度数据").assertDoesNotExist()
    }

    @Test
    fun rpcQuotaCommandOpensUsageWithoutSendingChatText() {
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "OpenCode", tool = "opencode", isRpcSession = true, live = true, structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED, messages = emptyList(), decodeParts = { emptyList() },
                    screenLines = emptyList(), screenRevision = 1L, toast = null, sessionConfig = SessionConfigUi(model = "test"),
                    onClearToast = {}, onBack = {}, onSendInput = { _, _ -> error("unexpected prompt") },
                    onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        composeRule.onNode(hasSetTextAction()).performTextInput("/quo")
        composeRule.onNodeWithText("终端实时 >_").assertDoesNotExist()
        composeRule.onNodeWithText("/quota").performClick()
        composeRule.onNodeWithContentDescription("暂无额度数据").assertIsDisplayed()
    }

    @Test
    fun typingThinkingSlashCommandOpensNativeSettingsSheetWhenConfigAvailable() {
        var sentInput: Pair<String, Boolean>? = null
        val cfg = SessionConfigUi(
            sessionId = "pi-rpc-2",
            model = "deepseek/deepseek-v4.1-flash",
            thinkingLevel = "high",
            runtimeMode = RuntimeModeUi.FULL_ACCESS,
            availableModels = listOf(
                ModelOptionUi(
                    id = "deepseek/deepseek-v4.1-flash",
                    provider = "commandcode",
                    name = "DeepSeek V4.1 Flash",
                    reasoning = true,
                    thinkingLevels = listOf("off", "low", "medium", "high"),
                    current = true,
                ),
            ),
            availableThinkingLevels = listOf("off", "low", "medium", "high"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "pi session",
                    tool = "pi",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    sessionConfig = cfg,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { text, submit -> sentInput = text to submit },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("/thinking")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("composer_send_button").performClick()
        composeRule.waitForIdle()

        assertNull(sentInput)
        composeRule.onNodeWithTag("session_settings_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("模型与思考控制").assertIsDisplayed()
    }

    @Test
    fun scrollToBottomButtonScrollsTallLastTurnToBottomWithoutBouncingUp() {
        val longReply = (1..80).joinToString("\n\n") { idx ->
            "第 $idx 段超长回复内容，用于验证最后一条高消息顶部已在视口内时点击回到底部按钮不会先反弹回该条消息顶部。"
        }
        val messages = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "gemini-3-pro"),
        )
        val parts = mapOf(
            "u1" to listOf(UiPart.Text("总结全部细节")),
            "a1" to listOf(UiPart.Text("$longReply\n\n最终收尾总结行")),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Scroll back to top of the single tall assistant turn (lastIndex is already visible at index 1!).
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()

        // Tapping ↓ must smoothly scroll directly down to the bottom of the tall turn.
        composeRule.onNodeWithTag("scroll_to_bottom_button").performClick()
        composeRule.mainClock.advanceTimeBy(1_500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("最终收尾总结行", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)
    }

    @Test
    fun liveTurnStatusRowShowsAgyPhaseEvenWhileRunningToolExists() {
        val parts = mapOf(
            "u1" to listOf(UiPart.Text("开始排查")),
            "a1" to listOf(
                UiPart.ToolCall("tc1", "read_file", """{"Path":"/repo/SessionScreen.kt"}""", "TOOL_CALL_STATUS_RUNNING"),
            ),
        )
        val messages = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "gemini-4-neon"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages,
                    decodeParts = { parts[it].orEmpty() },
                    streamingDraft = StreamingMessageState(
                        active = true,
                        status = "Writing response...",
                        model = "gemini-4-neon",
                    ),
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("timeline_live_status_row").assertIsDisplayed()
        composeRule.onNodeWithTag("assistant_header_progress").assertIsDisplayed()
        composeRule.onNodeWithText("Writing response...").assertIsDisplayed()
    }

    @Test
    fun chatKeepsReadingPositionBetweenDraftClearAndCommit() {
        checkDraftHandoff(merged = false)
    }

    @Test
    fun chatKeepsReadingPositionWhenDraftWasMergedIntoAssistantTurn() {
        checkDraftHandoff(merged = true)
    }

    @Test
    fun chatDoesNotKeepCancelledDraftWhenNoCommitArrives() {
        checkDraftHandoff(merged = false, cancelled = true)
    }

    private fun checkDraftHandoff(merged: Boolean, cancelled: Boolean = false) {
        val history = (1..(if (merged) 10 else 9)).map { n ->
            MessageEntity("reading", "handoff", n.toLong(), if (n % 2 == 1) "ROLE_USER" else "ROLE_ASSISTANT", "row$n", createdMs = n.toLong(), model = null)
        }
        val answer = (1..56).joinToString("\n\n") { "回答第 $it 段" }
        val draft = kotlinx.coroutines.flow.MutableStateFlow(StreamingMessageState(active = true, text = answer))
        var messages by mutableStateOf(history)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "reading", tool = "codex", structuredHistory = true, live = true,
                    connectionState = ConnectionState.CONNECTED, transcriptLoadState = TranscriptLoadState.READY,
                    messages = messages, streamingDraftFlow = draft,
                    decodeParts = { listOf(UiPart.Text(if (it == "final") answer else "阅读位置 $it")) },
                    screenLines = emptyList(), screenRevision = 1L, toast = null,
                    onClearToast = {}, onBack = {}, onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                )
            }
        }
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(7)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
        fun anchor() = composeRule.onNodeWithText("阅读位置 row9").fetchSemanticsNode().boundsInRoot.top
        val start = anchor()
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.runOnIdle { draft.value = StreamingMessageState() }
            composeRule.mainClock.advanceTimeBy(96)
            assertEquals(start, anchor(), 1f)
            if (cancelled) {
                composeRule.mainClock.advanceTimeBy(1200)
                composeRule.onNodeWithTag("streaming_assistant_turn").assertDoesNotExist()
                return
            }
            composeRule.runOnIdle {
                messages = history + MessageEntity("reading", "handoff", history.size + 1L, "ROLE_ASSISTANT", "final", createdMs = 11L, model = null)
            }
            composeRule.mainClock.advanceTimeBy(160)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        composeRule.waitForIdle()
        assertEquals(start, anchor(), 1f)
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
    }

    @Test
    fun chatTimelineAutoFollowsGrowingAssistantTurnWithoutShowingJumpToBottom() {
        val partsState = androidx.compose.runtime.mutableStateOf<Map<String, List<UiPart>>>(
            mapOf(
                "u1" to listOf(UiPart.Text("开始排查工作流")),
                "a1" to listOf(
                    UiPart.ToolCall("tc1", "read_file", """{"Path":"/repo/A.kt"}""", "TOOL_CALL_STATUS_COMPLETED"),
                    UiPart.ToolResult("tc1", "ok", isError = false, truncated = false),
                ),
            ),
        )
        val messagesState = androidx.compose.runtime.mutableStateOf(
            listOf(
                MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
                MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "gemini-4-neon"),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messagesState.value,
                    decodeParts = { partsState.value[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)

        // Append many steps & tall prose into the SAME assistant turn (turns count stays 2)
        // so the last item grows taller than the viewport.
        val longTail = (1..60).joinToString("\n\n") { "第 $it 步分析结论：验证底部自动跟随。" }
        partsState.value = partsState.value + (
            "a2" to listOf(
                UiPart.ToolCall("tc2", "run_command", """{"CommandLine":"go test ./..."}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolResult("tc2", "PASS", isError = false, truncated = false),
                UiPart.Text("$longTail\n\n最新实时尾行标记"),
            )
            )
        messagesState.value = messagesState.value +
            MessageEntity("b1", "c1", 3, "ROLE_ASSISTANT", "a2", createdMs = 3L, model = "gemini-4-neon")

        composeRule.waitForIdle()
        composeRule.onNodeWithText("最新实时尾行标记", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)

        // Scrolling up pauses auto-follow and surfaces the jump-to-bottom button;
        // appending further content to the same assistant turn must NOT yank back down.
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()

        partsState.value = partsState.value + (
            "a3" to listOf(
                UiPart.Text("追加的新阶段总结\n\n用户上滑后不应自动拉回的尾行"),
            )
            )
        messagesState.value = messagesState.value +
            MessageEntity("b1", "c1", 4, "ROLE_ASSISTANT", "a3", createdMs = 4L, model = "gemini-4-neon")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
        composeRule.onNodeWithText("开始排查工作流").assertIsDisplayed()

        // Tapping jump-to-bottom scrolls down, hides the button, and resumes auto-follow.
        composeRule.onNodeWithTag("scroll_to_bottom_button").performClick()
        composeRule.mainClock.advanceTimeBy(1_500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("用户上滑后不应自动拉回的尾行", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)

        partsState.value = partsState.value + (
            "a4" to listOf(
                UiPart.Text("恢复跟随后的最新尾行标记"),
            )
            )
        messagesState.value = messagesState.value +
            MessageEntity("b1", "c1", 5, "ROLE_ASSISTANT", "a4", createdMs = 5L, model = "gemini-4-neon")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("恢复跟随后的最新尾行标记", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)
    }

    @Test
    fun homeWorkstationSwipeRightDoesNotRevealDeleteButton() {
        val bridges = listOf(
            RelayDevice(id = "b-on", kind = "bridge", name = "mac-studio", pubkey = "AAAA", online = true),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                HomeContent(
                    connectionState = ConnectionState.CONNECTED,
                    bridges = bridges,
                    pairedBridgeIds = setOf("b-on"),
                    refreshing = false,
                    error = null,
                    onRefresh = {},
                    onOpenBridge = {},
                    onOpenPair = {},
                    onOpenSettings = {},
                    onDeleteBridge = {},
                    onUnpairBridge = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("mac-studio").performTouchInput { swipeRight() }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("swipe_action_删除工作站 b-on").assertCountEquals(0)
    }

    @Test
    fun prependingOlderMessagesDoesNotSnapBackToBottomWhenLastTurnIsUser() {
        val messagesState = androidx.compose.runtime.mutableStateOf(
            (10..30).flatMap { idx ->
                listOf(
                    MessageEntity("b1", "c1", idx * 2 - 1L, "ROLE_USER", "u$idx", createdMs = idx * 2L, model = null),
                    MessageEntity("b1", "c1", idx * 2L, "ROLE_ASSISTANT", "a$idx", createdMs = idx * 2L + 1L, model = "gemini-3-pro"),
                )
            } + MessageEntity("b1", "c1", 61L, "ROLE_USER", "u_last", createdMs = 62L, model = null),
        )
        val parts = (9..30).associate { idx -> "u$idx" to listOf(UiPart.Text("用户问题 $idx\n" + "内容行 ".repeat(8))) } +
            (9..30).associate { idx -> "a$idx" to listOf(UiPart.Text("助手回复 $idx\n" + "详细说明 ".repeat(10))) } +
            mapOf("u_last" to listOf(UiPart.Text("最后一条用户提问标记")))

        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "agy",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = messagesState.value,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("用户问题 10", substring = true).assertIsDisplayed()

        // Prepend older turn while user is reading top; must NOT snap back to bottom.
        messagesState.value = listOf(
            MessageEntity("b1", "c1", 17L, "ROLE_USER", "u9", createdMs = 17L, model = null),
            MessageEntity("b1", "c1", 18L, "ROLE_ASSISTANT", "a9", createdMs = 18L, model = "gemini-3-pro"),
        ) + messagesState.value
        composeRule.waitForIdle()
        composeRule.onNodeWithText("用户问题 10", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("最后一条用户提问标记").assertDoesNotExist()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("用户问题 9", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("scroll_to_bottom_button").assertIsDisplayed()
    }

    @Test
    fun highlightCodeAvoidsPerCharacterDefaultSpansWhileStylingKeywords() {
        val code = "val foo = bar_baz + 123\n// comment here\nreturn foo"
        val highlighted = dev.ddgrcf.sidekick.ui.highlightCode(code, "kotlin", isDark = true)
        assertEquals(code, highlighted.text)
        // Only keyword ("val", "return"), number ("123"), and comment should emit SpanStyle ranges;
        // spaces, punctuation, "+", and lowercase identifiers ("foo", "bar_baz") emit zero spans.
        assertTrue(
            "expected minimal SpanStyles instead of per-character spans, got ${highlighted.spanStyles.size}",
            highlighted.spanStyles.size <= 4,
        )
    }

    @Test
    fun desktopPreviewOnlyOpensOnExplicitTrayTap() {
        var opened = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "Codex", tool = "codex", sessionId = "summary-test", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(), decodeParts = { emptyList() },
                    screenLines = emptyList(), screenRevision = 1L,
                    toast = null, onClearToast = {}, onBack = {}, onFocusChanged = {},
                    onSendInput = { _, _ -> }, onSendKey = {}, onOpenPreview = { opened++ },
                )
            }
        }
        composeRule.runOnIdle { assertEquals(0, opened) }
        composeRule.onNodeWithContentDescription("查看对话概要").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("屏幕预览").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, opened) }
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.onNodeWithText("复制 ID").assertExists()
        composeRule.onNodeWithText("对话概要").assertDoesNotExist()
    }

    @Test
    fun forkMenuWaitsForConfirmation() {
        var forks = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "Codex", tool = "codex", structuredHistory = true, isRpcSession = true,
                    live = true, connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(), decodeParts = { emptyList() },
                    screenLines = emptyList(), screenRevision = 1L,
                    toast = null, onClearToast = {}, onBack = {}, onFocusChanged = {}, onSendKey = {},
                    onSendInput = { _, _ -> }, onFork = { forks++ },
                )
            }
        }
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.onNodeWithText("创建分支").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(0, forks) }
        composeRule.onNodeWithText("创建并打开").performClick()
        composeRule.runOnIdle { assertEquals(1, forks) }
    }

    @Test
    fun bundledIconsPreferNamesThenCompoundExtensionsAndExpandedFolders() {
        val theme = dev.ddgrcf.sidekick.ui.FileIconTheme(org.robolectric.RuntimeEnvironment.getApplication().assets)
        assertEquals("docker", theme.resolve("Dockerfile", false, false, true))
        assertEquals("test-ts", theme.resolve("client.test.ts", false, false, true))
        assertEquals("rust", theme.resolve("main.rs", false, false, true))
        assertEquals("folder-src-open", theme.resolve("src", true, true, true))
        assertEquals("folder-src", theme.resolve("src", true, false, true))
        assertEquals(null, theme.resolve("unknown.noext123", false, false, false))
        val statuses = dev.ddgrcf.sidekick.ui.gitTreeStatus(listOf(
            dev.ddgrcf.sidekick.vm.ChangedFileUi("src/main.rs", "M"),
            dev.ddgrcf.sidekick.vm.ChangedFileUi("src/bin/new.rs", "??"),
        ))
        assertEquals("2 项", statuses["src"])
        assertEquals("1 项", statuses["src/bin"])
        assertEquals("??", statuses["src/bin/new.rs"])
    }

    @Test
    fun folderRowAndFileRowKeepSeparateActions() {
        val name = "src-very-long-directory-name-for-a-narrow-screen"
        val dir = dev.ddgrcf.sidekick.vm.WorkspaceTreeNode(name, "src", true, depth = 1, isGitRepo = true)
        val file = dev.ddgrcf.sidekick.vm.WorkspaceTreeNode("notes.md", "notes.md", false, depth = 1)
        val root = dir.copy(name = "/", relPath = "", depth = 0, expanded = true, children = listOf(dir, file))
        var opened = ""
        var toggled = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.WorkspaceFileBrowser(
                    dev.ddgrcf.sidekick.vm.WorkspaceFileBrowserUi(root = root),
                    { toggled = it }, { opened = it }, {}, {}, { false }, {},
                    modifier = androidx.compose.ui.Modifier.width(288.dp),
                    changedFiles = listOf(dev.ddgrcf.sidekick.vm.ChangedFileUi("src/file.kt", "A")),
                )
            }
        }
        composeRule.onNodeWithText("Git").assertIsDisplayed()
        composeRule.onNodeWithText("1 项").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("展开").assertIsDisplayed()
        composeRule.onNodeWithText(name).performClick()
        composeRule.onNodeWithText("notes.md").performClick()
        composeRule.runOnIdle {
            assertEquals("src", toggled)
            assertEquals("notes.md", opened)
        }
    }

    @Test
    fun taskPanelOpensReadOnlyChild() {
        val child = HistoryEntity("b", "child", "codex", "/", "审查目录", null, 1L, null)
        var opened: HistoryEntity? = null
        var running by mutableStateOf(true)
        val start = System.currentTimeMillis()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                val activity = dev.ddgrcf.sidekick.ui.TranslatedToolActivity(
                    "job", dev.ddgrcf.sidekick.data.ToolActivityKind.AGENT, "", "检查文件", "", running, false, startedMs = start,
                )
                val turn = dev.ddgrcf.sidekick.ui.ChatTurn.Assistant(
                    "assistant", 1L, null, emptyList(), listOf(activity), textBlocks = emptyList(), mediaParts = emptyList(),
                )
                SessionContent(
                    title = "测试", tool = "codex", structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED, messages = emptyList(),
                    decodeParts = { emptyList() }, screenLines = emptyList(), screenRevision = 1L,
                    toast = null, onClearToast = {}, onBack = {}, onSendInput = { _, _ -> },
                    onSendKey = {}, onFocusChanged = {}, precomputedTurns = listOf(turn),
                    sessionConfig = dev.ddgrcf.sidekick.vm.SessionConfigUi(isRunning = running),
                    childTasks = listOf(child), onOpenTask = { opened = it },
                    workspaceContext = WorkspaceContextUi(cwd = "/tmp/project", gitBranch = "main"),
                )
            }
        }
        composeRule.onNodeWithText("1/1").assertIsDisplayed()
        composeRule.onNodeWithTag("task_time_bar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.runOnIdle { running = false }
        composeRule.onNodeWithTag("task_time_bar", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("1 已完成").assertIsDisplayed()
        composeRule.onNodeWithTag("header_workspace_pill").performTouchInput { click(center) }
        composeRule.onNodeWithText("本轮任务 · 1").assertIsDisplayed()
        composeRule.onNodeWithText("历史任务 · 1").assertIsDisplayed()
        composeRule.onNodeWithText("审查目录").performClick()
        composeRule.runOnIdle { assertEquals(child, opened) }
        composeRule.onNodeWithText("main").assertIsDisplayed()
    }

    @Test
    fun historyRowsAlignTimeAndKeepSummaryOnLongPress() {
        val day = java.time.LocalDate.now()
        fun timestamp(hour: Int) = day.atTime(hour, 10).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val root = HistoryEntity("b", "p", "codex", "/", "父会话", "[下载](https://example.org/file)", timestamp(10), null)
        val child = root.copy(convId = "c", relation = "subagent", parentId = "p")
        val other = root.copy(convId = "other", title = "另一条", updatedMs = timestamp(11), preview = "无关联")
        var summary = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(
                    bridgeName = "test", sessions = emptyList(), history = listOf(other, root, child),
                    tools = emptyList(), workspaces = emptyList(), error = null,
                    onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {},
                    onOpenHistorySummary = { summary = it.convId }, onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("全部历史 (2)").performClick()
        composeRule.onNodeWithContentDescription("查看对话概要").assertDoesNotExist()
        composeRule.onNodeWithText("下载").assertIsDisplayed()
        composeRule.onNodeWithText(ToolVisuals.label("codex"), useUnmergedTree = true).assertDoesNotExist()
        fun bounds(label: String) = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(bounds("10:10").right, bounds("11:10").right, 1f)
        val related = composeRule.onNodeWithContentDescription("查看 1 条关联会话").fetchSemanticsNode().boundsInRoot
        assertEquals(bounds("10:10").center.y, bounds("父会话").center.y, 1f)
        assertTrue("child count sits below time", related.center.y > bounds("10:10").center.y)
        val gap = bounds("下载").top - bounds("父会话").bottom
        assertTrue("preview follows the title without an agent row", gap >= 0f && gap < bounds("下载").height)
        composeRule.onNodeWithText("父会话").performTouchInput { longClick() }
        composeRule.onNodeWithText("查看对话概要").performClick()
        composeRule.runOnIdle { assertEquals("p", summary) }
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun historyAlwaysShowsTwoLinesAndKeepsRowsStableWhenPreviewsArrive() {
        val title = "检查跨设备恢复后很长的会话标题和列表排版"
        val first = HistoryEntity("b", "a", "codex", "/projects/sidekick/", title, title, 3L, null)
        val next = first.copy(convId = "b", title = "发布检查", cwd = "", preview = "file:///private/file", updatedMs = 2L)
        var preview by mutableStateOf(first.preview)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(
                    bridgeName = "test", sessions = emptyList(), history = listOf(first.copy(preview = preview), next),
                    tools = emptyList(), workspaces = emptyList(), error = null,
                    onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("全部历史 (2)").performClick()
        fun bounds(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val secondTop = bounds("发布检查").top
        val folder = bounds("sidekick")
        assertTrue(folder.top >= bounds(title).bottom)
        assertTrue(bounds("暂无消息预览").top >= bounds("发布检查").bottom)
        composeRule.runOnIdle { preview = "检查完成，可以发布" }
        assertEquals(folder.center.y, bounds("检查完成，可以发布").center.y, 1f)
        assertEquals(secondTop, bounds("发布检查").top, 1f)
        composeRule.onNodeWithText("sidekick", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun relatedHistorySheetKeepsPrimaryClickAndSearchDirect() {
        val root = HistoryEntity("b", "p", "codex", "/", "主会话", null, 1L, null)
        val child = root.copy(convId = "c", title = "uniquechild", relation = "subagent", parentId = "p")
        val fork = child.copy(convId = "f", title = "独立分支", relation = "fork", resumable = true)
        var opened = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(
                    bridgeName = "test", sessions = listOf(SessionEntity("b", "live", "codex", "/", "主会话", "p", true, 1L, 1L)), history = listOf(child, root, fork),
                    tools = emptyList(), workspaces = emptyList(), error = null,
                    onBack = {}, onRefresh = {}, onClickSession = { opened = it.sid }, onClickHistory = { opened = it.convId },
                    onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("全部历史 (1)").performClick()
        composeRule.onNodeWithText("uniquechild").assertDoesNotExist()
        val title = composeRule.onNodeWithText("主会话", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val count = composeRule.onNodeWithContentDescription("查看 2 条关联会话", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val folder = composeRule.onNodeWithText("根目录", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(folder.top >= title.bottom)
        assertEquals(folder.center.y, count.center.y, 1f)
        composeRule.onNodeWithText("主会话").performClick()
        composeRule.runOnIdle { assertEquals("live", opened) }
        composeRule.onNodeWithContentDescription("查看 2 条关联会话").performClick()
        composeRule.onNodeWithText("关联会话").assertIsDisplayed()
        composeRule.onNodeWithText("独立分支").assertIsDisplayed()
        composeRule.onNodeWithText("uniquechild").performClick()
        composeRule.runOnIdle { assertEquals("c", opened) }
        composeRule.onNodeWithText("关联会话").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("查看 2 条关联会话").performClick()
        composeRule.onNodeWithText("独立分支").performClick()
        composeRule.runOnIdle { assertEquals("f", opened) }
        composeRule.onNodeWithContentDescription("搜索会话").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("unique")
        composeRule.onNodeWithText("主会话").assertDoesNotExist()
        composeRule.onNodeWithText("uniquechild").assertIsDisplayed()
        composeRule.onNodeWithText("独立分支").assertDoesNotExist()
    }

    @Test
    fun historyChildOpensParentAndForkCanResume() {
        var relation by mutableStateOf("subagent")
        var parents = 0
        var resumed = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "Codex", tool = "codex", structuredHistory = true, historyOnly = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(), decodeParts = { emptyList() }, screenLines = emptyList(),
                    screenRevision = 0L, toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                    historyRelation = relation, sourceTitle = "主会话",
                    onViewSource = { parents++ }, onResumeConversation = { resumed = true },
                )
            }
        }
        composeRule.onNodeWithText("恢复会话").assertDoesNotExist()
        composeRule.onNodeWithText("查看上级会话").performClick()
        composeRule.runOnIdle { relation = "fork" }
        composeRule.onNodeWithText("派生自 主会话").performClick()
        composeRule.onNodeWithText("恢复会话").performClick()
        composeRule.runOnIdle {
            assertEquals(2, parents)
            assertEquals(true, resumed)
        }
    }

    @Test
    fun restoredConversationStaysInBothTabs() {
        val entry = HistoryEntity("b", "c", "pi", "/repo", "历史甲", null, 1L, null)
        val live = SessionEntity("b", "s", "pi", "/repo", "已恢复甲", "c", true, 1L, 1L)
        var active by mutableStateOf(emptyList<SessionEntity>())
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(
                    bridgeName = "test", sessions = active,
                    history = listOf(entry, entry.copy(convId = "d", title = "历史乙")),
                    tools = emptyList(), workspaces = emptyList(), error = null,
                    onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("全部历史 (2)").performClick()
        composeRule.onNodeWithText("历史甲").assertIsDisplayed()
        composeRule.runOnIdle { active = listOf(live) }
        composeRule.onNodeWithText("全部历史 (2)").assertIsDisplayed()
        composeRule.onNodeWithText("历史甲").assertIsDisplayed()
        composeRule.onNodeWithText("历史乙").assertIsDisplayed()
        composeRule.runOnIdle { active = emptyList() }
        composeRule.onNodeWithText("历史甲").assertIsDisplayed()
    }

    @Test
    fun historyPreviewOffersEntryWhenAlreadyRestored() {
        var entered = false
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionContent(
                    title = "Pi", tool = "pi", structuredHistory = true, historyOnly = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(), decodeParts = { emptyList() }, screenLines = emptyList(),
                    screenRevision = 0L, toast = null, onClearToast = {}, onBack = {},
                    onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                    onResumeConversation = { error("不可重复恢复") },
                    onEnterActive = { entered = true },
                )
            }
        }
        composeRule.onNodeWithText("恢复会话").assertDoesNotExist()
        composeRule.onNodeWithText("进入会话").performClick()
        assertEquals(true, entered)
    }

    @Test
    fun bridgeScreenPendingHistoryClickDelegatesImmediately() {
        var openedHistoryId = ""
        val h1 = HistoryEntity(
            bridgeId = "b1",
            convId = "conv-fast-1",
            tool = "codex",
            cwd = "/repo",
            title = "Fast Resume Item",
            preview = "cached preview",
            updatedMs = 1_000L,
            liveSid = null,
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(
                    bridgeName = "mac-mini",
                    sessions = emptyList(),
                    history = listOf(h1),
                    tools = emptyList(),
                    workspaces = emptyList(),
                    error = null,
                    onBack = {},
                    onRefresh = {},
                    onClickSession = {},
                    onClickHistory = { h -> openedHistoryId = h.convId },
                    onStartNew = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("全部历史 (1)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Fast Resume Item").performClick()
        assertEquals("conv-fast-1", openedHistoryId)
    }

    @Test
    fun conversationSummarySheetRendersAndOpensSessionWithoutCrash() {
        var openedSession = false
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                ConversationSummarySheet(
                    visible = true,
                    tool = "pi",
                    fallbackTitle = "fallback",
                    cwd = "/home/r/repo",
                    state = SummaryStreamState(
                        smartTitle = "修复登录态",
                        markdown = "### 主题\n修复登录态刷新",
                        touchedFiles = listOf("Auth.kt"),
                    ),
                    showOpenSessionButton = true,
                    onDismiss = {},
                    onRefreshSummary = {},
                    onOpenSession = { openedSession = true },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("修复登录态").assertIsDisplayed()
        composeRule.onNodeWithText("进入会话").performClick()
        assertTrue(openedSession)
    }

    @Test
    fun settingsLocalModelDropdownDetailsAndDeleteConfirmWork() {
        val selectedModelState = androidx.compose.runtime.mutableStateOf(LocalModelCatalog.ID_MINICPM5_2B)
        val enabledState = androidx.compose.runtime.mutableStateOf(false)
        var deletedId = ""
        val lfmSpec = LocalModelCatalog.byId(LocalModelCatalog.ID_LFM3_1_7B)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SettingsContent(
                    themeModeKey = "dark",
                    relayUrl = "https://relay.example.com",
                    deviceId = "dev-1",
                    devices = emptyList(),
                    otpauthUri = null,
                    recoveryCodes = emptyList(),
                    message = null,
                    onBack = {},
                    onSetThemeMode = {},
                    onEnrollTotp = {},
                    onConfirmTotp = {},
                    onDismissRecoveryCodes = {},
                    onRevokeDevice = {},
                    onLogout = {},
                    localLlmEnabled = enabledState.value,
                    localLlmModelId = selectedModelState.value,
                    installedLocalModels = listOf(
                        InstalledLocalModel(
                            spec = lfmSpec,
                            file = java.io.File("/tmp/LFM3-1.7B_mixed_int4_ekv4096.litertlm"),
                            sizeBytes = 1_440_000_000L,
                        ),
                    ),
                    modelsDirPath = "/sdcard/Android/data/dev.ddgrcf.sidekick/files/models",
                    onUpdateLocalLlmPrefs = { en, mId, _, _, _, _, _, _, _ ->
                        if (en != null) enabledState.value = en
                        if (mId != null) selectedModelState.value = mId
                    },
                    onDeleteLocalModel = { deletedId = it },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("端侧小模型"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("端侧小模型").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("选择端侧模型").assertDoesNotExist()

        composeRule.onNodeWithText("启用端侧摘要与智能标题").performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("选择端侧模型"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("选择端侧模型").assertIsDisplayed()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("下载模型"))
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("LFM3-1.7B (mixed int4)", substring = true).onFirst().performClick()
        composeRule.waitForIdle()
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, selectedModelState.value)

        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("详情管理"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("详情管理").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Liquid AI 1.7B 三混合架构").assertIsDisplayed()
        composeRule.onNodeWithText("删除模型").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("确认删除").performClick()
        assertEquals(LocalModelCatalog.ID_LFM3_1_7B, deletedId)
    }

    @Test
    fun conversationSummarySheetIncrementalUpdateUsesIncrementalCallback() {
        var incClicks = 0
        var fullClicks = 0
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                ConversationSummarySheet(
                    visible = true,
                    tool = "pi",
                    fallbackTitle = "fallback",
                    cwd = "/home/r/repo",
                    state = SummaryStreamState(
                        cachedUsed = true,
                        hasPendingNewMessages = true,
                        newMessageCount = 3,
                        updatedMs = 1_700_000_000_000L,
                        smartTitle = "端侧优化",
                        markdown = "### 主题\n历史概要内容",
                    ),
                    showOpenSessionButton = false,
                    onDismiss = {},
                    onIncrementalUpdate = { incClicks++ },
                    onRefreshSummary = { fullClicks++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("另有 3 条新消息", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("增量更新").performClick()
        assertEquals(1, incClicks)
        assertEquals(0, fullClicks)
    }

    @Test
    fun settingsLocalBackendSegmentedButtonsShowAutoGpuCpuAndSelectGpu() {
        val backendState = androidx.compose.runtime.mutableStateOf("auto")
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SettingsContent(
                    themeModeKey = "dark",
                    relayUrl = "https://relay.example.com",
                    deviceId = "dev-1",
                    devices = emptyList(),
                    otpauthUri = null,
                    recoveryCodes = emptyList(),
                    message = null,
                    onBack = {},
                    onSetThemeMode = {},
                    onEnrollTotp = {},
                    onConfirmTotp = {},
                    onDismissRecoveryCodes = {},
                    onRevokeDevice = {},
                    onLogout = {},
                    localLlmEnabled = true,
                    localLlmModelId = LocalModelCatalog.ID_MINICPM5_2B,
                    localLlmBackend = backendState.value,
                    onUpdateLocalLlmPrefs = { _, _, backend, _, _, _, _, _, _ ->
                        if (backend != null) backendState.value = backend
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("端侧小模型"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("端侧小模型").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("高级与功耗设置"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("高级与功耗设置").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("用完即卸"))
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("推理后端偏好"))
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("自动").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("CPU").assertIsDisplayed()
        composeRule.onNodeWithText("GPU").performClick()
        assertEquals("gpu", backendState.value)
    }

    @Test
    fun settingsLocalModelListsQwen35AndAllowsSelectingContextLength() {
        val selectedModel = androidx.compose.runtime.mutableStateOf(LocalModelCatalog.ID_MINICPM5_2B)
        val maxTokensState = androidx.compose.runtime.mutableIntStateOf(0)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SettingsContent(
                    themeModeKey = "dark",
                    relayUrl = "https://relay.example.com",
                    deviceId = "dev-1",
                    devices = emptyList(),
                    otpauthUri = null,
                    recoveryCodes = emptyList(),
                    message = null,
                    onBack = {},
                    onSetThemeMode = {},
                    onEnrollTotp = {},
                    onConfirmTotp = {},
                    onDismissRecoveryCodes = {},
                    onRevokeDevice = {},
                    onLogout = {},
                    localLlmEnabled = true,
                    localLlmModelId = selectedModel.value,
                    localLlmMaxTokens = maxTokensState.intValue,
                    onUpdateLocalLlmPrefs = { _, mId, _, _, _, _, _, _, maxTok ->
                        if (mId != null) selectedModel.value = mId
                        if (maxTok != null) maxTokensState.intValue = maxTok
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("端侧小模型"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("端侧小模型").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Qwen3.5-2B (int8)").assertIsDisplayed()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("高级与功耗设置"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("高级与功耗设置").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("8K"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("8K").performClick()
        assertEquals(8192, maxTokensState.intValue)
    }

    @Test
    fun sessionBtwBypassesPendingApprovalAndApprovalCardShortcutAttachesQuote() {
        val approvalCalls = mutableListOf<Triple<String, String, String>>()
        val btwCalls = mutableListOf<Pair<QuotedMessage?, String?>>()
        val approval = RuntimeRequestUi(
            requestId = "req-app-btw",
            kind = RuntimeRequestKindUi.APPROVAL,
            title = "允许执行 bash？",
            detail = "rm -rf build && ./gradlew test",
            toolName = "bash",
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex rpc",
                    tool = "codex",
                    structuredHistory = true,
                    isRpcSession = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    pendingRuntimeRequests = listOf(approval),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onRespondApproval = { id, dec, fb -> approvalCalls += Triple(id, dec, fb) },
                    onOpenBtw = { q, auto -> btwCalls += q to auto },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("/btw 这个命令安全吗")
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.waitForIdle()
        assertTrue("expected approval not declined by /btw", approvalCalls.isEmpty())
        assertEquals(listOf<Pair<QuotedMessage?, String?>>(null to "这个命令安全吗"), btwCalls)

        composeRule.onNodeWithTag("approval_btw_button").performClick()
        composeRule.waitForIdle()
        val cardCall = btwCalls.last()
        assertTrue(cardCall.first?.author?.contains("bash") == true)
        assertTrue(cardCall.first?.excerpt?.contains("rm -rf build") == true)
        assertNull(cardCall.second)
    }

    @Test
    fun sessionLongPressBtwActionOpensSheetWithStructuredQuote() {
        val btwCalls = mutableListOf<Pair<QuotedMessage?, String?>>()
        val sentInputs = mutableListOf<String>()
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "claude session",
                    tool = "claude",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "a1", createdMs = 10L, model = "claude-sonnet"),
                    ),
                    decodeParts = { listOf(UiPart.Text("主线程已采用 SQLite 存储")) },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { t, _ -> sentInputs += t },
                    onSendKey = {},
                    onOpenBtw = { q, auto -> btwCalls += q to auto },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(2600L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("claude-sonnet").performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("旁白追问").performClick()
        composeRule.waitForIdle()

        assertEquals(1, btwCalls.size)
        assertEquals("claude-sonnet", btwCalls[0].first?.author)
        assertTrue(btwCalls[0].first?.excerpt?.contains("SQLite") == true)
        assertNull(btwCalls[0].second)
        assertTrue(sentInputs.isEmpty())
    }

    @Test
    @Config(qualifiers = "w320dp-h720dp")
    fun btwSuggestionsStayInOneRowAndSendOriginalQuestions() {
        val sent = mutableListOf<String>()
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                BtwBottomSheet(
                    tool = "codex", state = BtwSheetState(visible = true),
                    onDismiss = {}, onSendQuestion = { sent += it },
                    onCancelQuery = {}, onRetryTurn = {}, onClearQuote = {},
                    onClearHistory = {}, onCopyText = { _, _ -> },
                )
            }
        }
        val tops = listOf("看进展", "查改动", "下一步").map { label ->
            val node = composeRule.onNodeWithText(label).assertIsDisplayed()
            val top = node.fetchSemanticsNode().boundsInRoot.top
            node.performClick()
            top
        }
        assertEquals(1, tops.distinct().size)
        assertEquals(listOf("总结目前进展", "刚才改了哪些文件？", "下一步需要注意什么？"), sent)
        composeRule.onNodeWithTag("btw_input_field").assertIsDisplayed()
    }

    @Test
    fun btwBottomSheetSupportsQuickChipsLoadingCancelRetryAndMarkdown() {
        val state = androidx.compose.runtime.mutableStateOf(
            BtwSheetState(
                visible = true,
                pendingQuote = QuotedMessage("claude-sonnet", "限流逻辑在这里"),
            ),
        )
        val sentQuestions = mutableListOf<String>()
        var cancelClicks = 0
        val retriedIds = mutableListOf<String>()
        val insertedToMain = mutableListOf<String>()
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BtwBottomSheet(
                    tool = "codex",
                    state = state.value,
                    onDismiss = {},
                    onSendQuestion = { sentQuestions += it },
                    onCancelQuery = { cancelClicks++ },
                    onRetryTurn = { retriedIds += it },
                    onClearQuote = { state.value = state.value.copy(pendingQuote = null) },
                    onClearHistory = {},
                    onCopyText = { _, _ -> },
                    onInsertToMainComposer = { insertedToMain += it },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("旁白追问").assertIsDisplayed()
        composeRule.onNodeWithText("解释").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("解释这段内容").performClick()
        assertEquals(listOf("解释这段内容"), sentQuestions)

        state.value = state.value.copy(
            turns = listOf(BtwTurnUi(id = "t1", question = "解释这段内容", isLoading = true)),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("正在思考…").assertIsDisplayed()
        composeRule.onNodeWithTag("btw_stop_button").performClick()
        assertEquals(1, cancelClicks)

        state.value = state.value.copy(
            turns = listOf(BtwTurnUi(id = "t1", question = "解释这段内容", isLoading = false, error = "超时")),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("重试").performClick()
        assertEquals(listOf("t1"), retriedIds)

        state.value = state.value.copy(
            turns = listOf(
                BtwTurnUi(
                    id = "t1",
                    question = "解释这段内容",
                    answer = "这里使用令牌桶限制并发。",
                    model = "gpt-5.4",
                    isLoading = false,
                ),
            ),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("这里使用令牌桶限制并发。", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("复制").assertIsDisplayed()
        composeRule.onNodeWithTag("btw_insert_main_button").performClick()
        assertEquals(listOf("这里使用令牌桶限制并发。"), insertedToMain)
    }

    @Test
    fun sessionSystemEventDividersAndCompactFocusCommandWorkCleanly() {
        val compacting = androidx.compose.runtime.mutableStateOf(true)
        val compactCalls = mutableListOf<String>()
        val sentInputs = mutableListOf<String>()
        val parts = mapOf(
            "s1" to listOf(UiPart.SystemEvent("compact_started", "正在压缩上下文…", "保留接口改动", false)),
            "s2" to listOf(UiPart.SystemEvent("compact_completed", "上下文已压缩", "84k → 18k", false)),
            "s3" to listOf(UiPart.SystemEvent("compact_failed", "上下文压缩失败", "nothing to compact", true)),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = listOf(
                        MessageEntity("b1", "c1", 1, "ROLE_SYSTEM", "s2", createdMs = 10L, model = "gpt-5.4"),
                        MessageEntity("b1", "c1", 2, "ROLE_SYSTEM", "s3", createdMs = 20L, model = "gpt-5.4"),
                        MessageEntity("b1", "c1", 3, "ROLE_SYSTEM", "s1", createdMs = 30L, model = "gpt-5.4"),
                    ),
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { t, _ -> sentInputs += t },
                    onSendKey = {},
                    isCompacting = compacting.value,
                    onCompactSession = { compactCalls += it },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("system_event_row_compact_started").assertIsDisplayed()
        composeRule.onNodeWithTag("system_event_row_compact_completed").assertIsDisplayed()
        composeRule.onNodeWithTag("system_event_row_compact_failed").assertIsDisplayed()
        val titleLeft = composeRule.onNodeWithText("上下文压缩失败", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        val detailLeft = composeRule.onNodeWithText("nothing to compact", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
        assertEquals(titleLeft, detailLeft, 1f)
        composeRule.onNodeWithText("84k → 18k").assertIsDisplayed()
        compacting.value = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("system_event_row_compact_started").assertDoesNotExist()
        composeRule.onNodeWithText("压缩结果未确认").assertIsDisplayed()

        composeRule.onNode(hasSetTextAction()).performTextInput("/compact 保留接口改动")
        composeRule.onNodeWithContentDescription("发送").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("保留接口改动"), compactCalls)
        assertTrue(sentInputs.isEmpty())
    }

    @Test
    fun sessionSettingsSheetAutoRefreshesOnOpen() {
        val refreshCalls = mutableListOf<Boolean>()
        val cfg = SessionConfigUi(
            sessionId = "s1",
            model = "gpt-5.4",
            thinkingLevel = "medium",
            availableThinkingLevels = listOf("low", "medium", "high"),
            contextUsage = ContextUsageUi(usedTokens = 40_000L, maxTokens = 200_000L, percent = 20),
            quota = QuotaInfoUi(
                plan = "pro",
                windows = listOf(QuotaWindowUi(label = "5h", usedPercent = 30)),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    sessionConfig = cfg,
                    sessionConfigRefreshing = false,
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onRefreshSessionConfig = { refreshCalls += it },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        // Focus/type to expand composer action row revealing composer_config_pill.
        composeRule.onNode(hasSetTextAction()).performTextInput("hi")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("composer_config_pill").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_settings_sheet").assertIsDisplayed()
        assertEquals(listOf(false), refreshCalls)

        composeRule.onNodeWithTag("settings_refresh_usage_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(false, true), refreshCalls)
    }

    @Test
    fun sessionSettingsUsageRefreshAndCompactStates() {
        var refreshClicks = 0
        var compactClicks = 0
        val cfgState = androidx.compose.runtime.mutableStateOf(
            SessionConfigUi(
                sessionId = "s1",
                model = "gpt-5.4",
                isRunning = false,
                contextUsage = ContextUsageUi(usedTokens = 90_000L, maxTokens = 200_000L, percent = 45),
                quota = QuotaInfoUi(
                    plan = "pro",
                    windows = listOf(QuotaWindowUi(label = "5h", usedPercent = 25)),
                ),
            ),
        )
        val refreshingState = androidx.compose.runtime.mutableStateOf(false)
        val compactingState = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(
                    config = cfgState.value,
                    onSelectModel = {},
                    onSelectThinking = {},
                    onSelectRuntimeMode = {},
                    onCompactContext = { compactClicks++ },
                    isCompacting = compactingState.value,
                    onRefreshUsage = { refreshClicks++ },
                    refreshingUsage = refreshingState.value,
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_refresh_usage_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertContentDescriptionEquals("刷新额度与用量")
            .performClick()
        assertEquals(1, refreshClicks)
        composeRule.onNodeWithText("刷新").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_compact_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertContentDescriptionEquals("压缩上下文")
            .performClick()
        assertEquals(1, compactClicks)
        composeRule.onNodeWithText("压缩").assertDoesNotExist()

        refreshingState.value = true
        cfgState.value = cfgState.value.copy(isRunning = true)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_refresh_usage_button")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertContentDescriptionEquals("正在刷新额度与用量")
        composeRule.onNodeWithText("刷新中").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_compact_button")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertContentDescriptionEquals("当前正在运行，暂不可压缩")

        cfgState.value = cfgState.value.copy(isRunning = false)
        compactingState.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_compact_button")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertContentDescriptionEquals("正在压缩上下文…")

        compactingState.value = false
        refreshingState.value = false
        composeRule.waitForIdle()

        // Usage only (no quota): inline refresh action stays visible and clickable.
        cfgState.value = cfgState.value.copy(isRunning = false, quota = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_refresh_usage_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(2, refreshClicks)

        // Neither context usage nor quota: header refresh action remains reachable.
        cfgState.value = cfgState.value.copy(contextUsage = null, quota = null)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_refresh_usage_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        assertEquals(3, refreshClicks)
    }

    @Test
    fun sessionComposerStopButtonShowsInterruptingIndicatorAndRemainsTappable() {
        var interruptClicks = 0
        val interruptingState = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "antigravity",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    streamingDraft = StreamingMessageState(active = true, status = "思考中…"),
                    interruptingTurn = interruptingState.value,
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onInterruptTurn = { interruptClicks++ },
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("composer_stop_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, interruptClicks)

        interruptingState.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("composer_stop_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("composer_stop_button")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(2, interruptClicks)
    }

    @Test
    fun chatRestoresByTurnAcrossPrependNewMessagesAndReentry() {
        val open = androidx.compose.runtime.mutableStateOf(true)
        val bridge = androidx.compose.runtime.mutableStateOf("reading-bridge")
        val range = androidx.compose.runtime.mutableStateOf(10..45)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                if (open.value) {
                    val rows = range.value.map { n ->
                        MessageEntity(bridge.value, "reading-chat", n.toLong(), "ROLE_USER",
                            "第 ${n} 条记录", createdMs = n.toLong(), model = null)
                    }
                    SessionContent(
                        title = "阅读位置", tool = "codex", structuredHistory = true,
                        connectionState = ConnectionState.CONNECTED, messages = rows,
                        decodeParts = { listOf(UiPart.Text(it)) }, screenLines = emptyList(),
                        screenRevision = 1L, toast = null, onClearToast = {}, onBack = {},
                        onSendInput = { _, _ -> }, onSendKey = {}, onFocusChanged = {},
                    )
                }
            }
        }
        fun reopen() {
            open.value = false
            composeRule.waitForIdle()
            open.value = true
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithText("第 45 条记录").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(5)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_list").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.ScrollBy,
        ) { it(0f, 16f) }
        composeRule.waitForIdle()
        fun anchorY() = composeRule.onNodeWithText("第 15 条记录").assertIsDisplayed()
            .fetchSemanticsNode().positionInRoot.y
        val top = anchorY()
        open.value = false
        composeRule.waitForIdle()
        range.value = 1..47
        open.value = true
        composeRule.waitForIdle()
        assertEquals(top, anchorY(), 1f)
        range.value = 1..48
        composeRule.waitForIdle()
        assertEquals(top, anchorY(), 1f)
        bridge.value = "other-bridge"
        composeRule.waitForIdle()
        composeRule.onNodeWithText("第 48 条记录").assertIsDisplayed()
        bridge.value = "reading-bridge"
        composeRule.waitForIdle()
        assertEquals(top, anchorY(), 1f)
        composeRule.onNodeWithTag("scroll_to_bottom_button").performClick()
        composeRule.mainClock.advanceTimeBy(1500L)
        composeRule.waitForIdle()
        reopen()
        composeRule.onNodeWithText("第 48 条记录").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(3)
        composeRule.waitForIdle()
        open.value = false
        composeRule.waitForIdle()
        range.value = 20..50
        open.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("第 50 条记录").assertIsDisplayed()
    }

    @Test
    fun sessionChatStartsAtBottomWithoutSpuriousLoadOlderAndBackfillsOnScrollUp() {
        var loadOlderCalls = 0
        val msgs = (1..20).flatMap { idx ->
            listOf(
                MessageEntity("b1", "c1", idx * 2 - 1L, "ROLE_USER", "u$idx", createdMs = idx * 2L, model = null),
                MessageEntity("b1", "c1", idx * 2L, "ROLE_ASSISTANT", "a$idx", createdMs = idx * 2L + 1L, model = "gemini-4-neon"),
            )
        }
        val longTail = (1..50).joinToString("\n\n") { "第 $it 段详情：验证长会话首屏直接定位到底部且文字不重叠。" }
        val parts = (1..20).associate { idx ->
            "u$idx" to listOf(UiPart.Text("用户问题 $idx"))
        } + (1..19).associate { idx ->
            "a$idx" to listOf(UiPart.Text("助手回复 $idx\n" + "内容行 ".repeat(6)))
        } + mapOf(
            "a20" to listOf(UiPart.Text("$longTail\n\n长对话首屏尾行标记")),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy session",
                    tool = "antigravity",
                    structuredHistory = true,
                    live = true,
                    connectionState = ConnectionState.CONNECTED,
                    transcriptLoadState = TranscriptLoadState.READY,
                    messages = msgs,
                    decodeParts = { parts[it].orEmpty() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onLoadOlder = { loadOlderCalls++ },
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("长对话首屏尾行标记", substring = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("scroll_to_bottom_button").assertCountEquals(0)
        assertEquals(0, loadOlderCalls)

        composeRule.onNodeWithTag("chat_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        assertTrue("expected backfill when user scrolls to top", loadOlderCalls >= 1)
        composeRule.onNodeWithText("用户问题 1", substring = true).assertIsDisplayed()
    }

    @Test
    fun sessionTitleDetailsMetaRowStaysSingleLineWithCompactSidAndLongQuota() {
        val connState = androidx.compose.runtime.mutableStateOf(ConnectionState.CONNECTED)
        val cfg = SessionConfigUi(
            sessionId = "antigravity 59bb8 d556c567",
            model = "gemini-3.1-pro",
            contextUsage = dev.ddgrcf.sidekick.vm.ContextUsageUi(
                usedTokens = 84_000L,
                maxTokens = 200_000L,
                percent = 42,
            ),
            quota = dev.ddgrcf.sidekick.vm.QuotaInfoUi(
                windows = listOf(
                    dev.ddgrcf.sidekick.vm.QuotaWindowUi(
                        label = "Gemini 3.1 Pro Ultra Preview",
                        usedPercent = 20,
                    ),
                ),
            ),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    title = "agy 标题单行验证",
                    tool = "antigravity",
                    sessionId = "antigravity 59bb8 d556c567",
                    structuredHistory = true,
                    live = true,
                    connectionState = connState.value,
                    messages = emptyList(),
                    sessionConfig = cfg,
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 1L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("session_details_meta_row").assertIsDisplayed()
        composeRule.onNodeWithText("agy 标题单行验证").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("已连接").assertIsDisplayed()
        composeRule.onNodeWithText("Ctx 42%").assertIsDisplayed()
        composeRule.onNodeWithText("#d556c5").assertIsDisplayed()
        composeRule.onNodeWithText("antigravity 59", substring = true).assertDoesNotExist()

        val ctxBounds = composeRule.onNodeWithText("Ctx 42%").fetchSemanticsNode().boundsInRoot
        val sidBounds = composeRule.onNodeWithText("#d556c5").fetchSemanticsNode().boundsInRoot
        val centerDiff = kotlin.math.abs(ctxBounds.center.y - sidBounds.center.y)
        assertTrue("expected Ctx and compact sid on one line, centerDiff=$centerDiff", centerDiff <= 4f)

        connState.value = ConnectionState.OFFLINE
        composeRule.waitForIdle()
        composeRule.onNodeWithText("离线").assertIsDisplayed()
    }

    @Test
    fun startSessionSheetOpensDirectoryPickerNavigatesAndCreatesWorkspace() {
        val workspacesState = androidx.compose.runtime.mutableStateOf<List<Workspace>>(emptyList())
        val pickerState = androidx.compose.runtime.mutableStateOf(WorkspacePickerUiState())
        var started: Pair<String, String>? = null

        val homeDirs = listOf(
            HostDirEntry(name = "Scripts", path = "/home/r/Scripts", is_workspace = false, is_git_repo = true),
        )

        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(
                    bridgeName = "workstation",
                    sessions = emptyList(),
                    history = emptyList(),
                    tools = listOf(ToolInfo(name = "codex", installed = true, structured_history = true)),
                    workspaces = workspacesState.value,
                    error = null,
                    onBack = {},
                    onRefresh = {},
                    onClickSession = {},
                    onClickHistory = {},
                    onStartNew = { tool, cwd -> started = tool to cwd },
                    workspacePicker = pickerState.value,
                    onOpenWorkspacePicker = {
                        pickerState.value = WorkspacePickerUiState(
                            visible = true,
                            currentPath = "/home/r",
                            parentPath = "",
                            homePath = "/home/r",
                            dirs = homeDirs,
                        )
                    },
                    onCloseWorkspacePicker = {
                        pickerState.value = pickerState.value.copy(visible = false)
                    },
                    onBrowseWorkspaceDir = { path ->
                        pickerState.value = when (path) {
                            "/home/r/Scripts" -> pickerState.value.copy(
                                currentPath = "/home/r/Scripts",
                                parentPath = "/home/r",
                                dirs = emptyList(),
                            )
                            "/home/r" -> pickerState.value.copy(
                                currentPath = "/home/r",
                                parentPath = "",
                                dirs = homeDirs,
                            )
                            else -> pickerState.value
                        }
                    },
                    onCreateWorkspaceFolder = { folderName, registerAsWorkspace, onSelected ->
                        val createdPath = pickerState.value.currentPath.trimEnd('/') + "/" + folderName
                        if (registerAsWorkspace) {
                            workspacesState.value = workspacesState.value + Workspace(cwd = createdPath, name = folderName)
                            pickerState.value = WorkspacePickerUiState()
                            onSelected(createdPath)
                        } else {
                            pickerState.value = pickerState.value.copy(
                                currentPath = createdPath,
                                parentPath = pickerState.value.currentPath,
                                dirs = emptyList(),
                            )
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // Even with 0 existing workspaces, users can start a session by creating/picking a workspace.
        composeRule.onNodeWithText("新建会话").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("选择或新建工作区").assertIsDisplayed()
        composeRule.onNodeWithText("启动会话").assertIsNotEnabled()

        // Open host directory picker at $HOME, drill into Scripts, then create-only "sandbox".
        composeRule.onNodeWithText("选择或新建工作区").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("选择工作区目录").assertIsDisplayed()
        composeRule.onNodeWithText("Git").assertIsDisplayed()
        composeRule.onNodeWithText("Scripts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("上级").assertIsDisplayed()
        composeRule.onNodeWithText("在此新建文件夹").performClick()
        composeRule.waitForIdle()

        // Invalid path separator shows inline error and keeps buttons disabled.
        composeRule.onNode(hasSetTextAction()).performTextInput("bad/name")
        composeRule.onNodeWithText("名称不能包含斜杠或空字符").assertIsDisplayed()
        composeRule.onNodeWithText("创建并选为工作区").assertIsNotEnabled()

        // Valid folder creation: "仅创建并进入" enters /home/r/Scripts/sandbox.
        composeRule.onNode(hasSetTextAction()).performTextReplacement("sandbox")
        composeRule.onNodeWithText("仅创建并进入").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("当前目录：/home/r/Scripts/sandbox").assertIsDisplayed()

        // Inside sandbox, create "fresh-repo" with "创建并选为工作区", auto-selecting it back in the sheet.
        composeRule.onNodeWithText("在此新建文件夹").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasSetTextAction()).performTextInput("fresh-repo")
        composeRule.onNodeWithText("创建并选为工作区").assertIsEnabled().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("fresh-repo").assertIsDisplayed()
        composeRule.onNodeWithText("/home/r/Scripts/sandbox/fresh-repo").assertIsDisplayed()
        composeRule.onNodeWithText("启动会话").assertIsEnabled().performClick()
        assertEquals("codex" to "/home/r/Scripts/sandbox/fresh-repo", started)
    }

    @Test
    fun settingsOfflinePushSupportsUnifiedPushAndNtfyDirectModes() {
        val pushEnabled = androidx.compose.runtime.mutableStateOf(false)
        val pushMode = androidx.compose.runtime.mutableStateOf(UnifiedPushManager.MODE_UNIFIED_PUSH)
        val pushDistributor = androidx.compose.runtime.mutableStateOf("")
        val pushEndpoint = androidx.compose.runtime.mutableStateOf("")
        var enabledDistributor: String? = null
        var savedNtfyUrl: String? = null
        var testPushCount = 0
        var disableCount = 0

        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SettingsContent(
                    themeModeKey = "dark",
                    relayUrl = "https://relay.example.com",
                    deviceId = "phone-1",
                    devices = emptyList(),
                    otpauthUri = null,
                    recoveryCodes = emptyList(),
                    message = null,
                    onBack = {},
                    onSetThemeMode = {},
                    onEnrollTotp = {},
                    onConfirmTotp = {},
                    onDismissRecoveryCodes = {},
                    onRevokeDevice = {},
                    onLogout = {},
                    pushEnabled = pushEnabled.value,
                    pushMode = pushMode.value,
                    pushDistributor = pushDistributor.value,
                    pushEndpoint = pushEndpoint.value,
                    pushDistributors = listOf(
                        PushDistributorInfo(packageName = "io.heckel.ntfy", label = "ntfy"),
                    ),
                    onEnableUnifiedPush = { pkg ->
                        enabledDistributor = pkg
                        pushEnabled.value = true
                        pushMode.value = UnifiedPushManager.MODE_UNIFIED_PUSH
                        pushDistributor.value = pkg
                        pushEndpoint.value = "https://ntfy.sh/up-secret-token"
                    },
                    onSaveDirectNtfyUrl = { url ->
                        savedNtfyUrl = url
                        pushEnabled.value = true
                        pushMode.value = UnifiedPushManager.MODE_NTFY
                        pushDistributor.value = ""
                        pushEndpoint.value = url
                    },
                    onDisableOfflinePush = {
                        disableCount++
                        pushEnabled.value = false
                        pushDistributor.value = ""
                        pushEndpoint.value = ""
                    },
                    onSendTestPush = { testPushCount++ },
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate from the compact Settings home into the dedicated Offline Push sub-page.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("后台离线推送"))
        composeRule.onNodeWithText("后台离线推送").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Select installed UnifiedPush distributor.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("ntfy"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ntfy").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("io.heckel.ntfy", enabledDistributor)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("https://ntfy.sh/up-secret-token"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("https://ntfy.sh/up-secret-token").assertIsDisplayed()

        // Test push and disable actions work when endpoint is active.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("测试推送"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("测试推送").performClick()
        assertEquals(1, testPushCount)

        composeRule.onNodeWithText("关闭推送").performClick()
        composeRule.waitForIdle()
        assertEquals(1, disableCount)

        // Switch to direct ntfy topic URL mode and validate https:// gating + save.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("ntfy 直连"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ntfy 直连").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("保存启用"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存启用").assertIsNotEnabled()
        composeRule.onNode(hasSetTextAction()).performTextInput("https://ntfy.sh/my-private-topic-99")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存启用").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals("https://ntfy.sh/my-private-topic-99", savedNtfyUrl)
        composeRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("已启用 · ntfy 直连"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已启用 · ntfy 直连").assertIsDisplayed()
    }

    @Test
    fun workspaceSheetFallsBackToDiffWhenEditorDisconnects() {
        val connected = androidx.compose.runtime.mutableStateOf(true)
        val wc = WorkspaceContextUi(
            cwd = "/repo/sidekick.nvim",
            gitBranch = "main",
            nvimFile = "previous.kt",
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                WorkspaceContextSheet(
                    workspaceContext = wc.copy(nvimConnected = connected.value),
                    loading = false,
                    initialTab = "nvim",
                    onRefresh = {},
                    onDismiss = {},
                    onAttachDiffSummary = {},
                    onInsertNvimSnippet = {},
                    onOpenInNvim = {},
                )
            }
        }
        composeRule.onNodeWithTag("workspace_sheet_tab_nvim").assertIsDisplayed()
        composeRule.runOnIdle { connected.value = false }
        composeRule.onNodeWithTag("workspace_diff_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_sheet_tab_nvim").assertDoesNotExist()
        composeRule.onNodeWithTag("workspace_sheet_tab_diff").assertIsDisplayed()
        composeRule.onNodeWithTag("workspace_sheet_tab_files").assertIsDisplayed()
        composeRule.onNodeWithTag("nvim_context_sheet").assertDoesNotExist()
        composeRule.onNodeWithText("在 Neovim 打开当前会话").assertDoesNotExist()
    }

    @Suppress("DEPRECATION")
    @Test
    fun terminalBlankSelectionPreservesClipboard() {
        lateinit var clipboard: androidx.compose.ui.platform.ClipboardManager
        var feedback = ""
        composeRule.setContent {
            dev.ddgrcf.sidekick.ui.TerminalSelectionTheme(onFeedback = { feedback = it }) {
                clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            }
        }
        composeRule.runOnIdle {
            clipboard.setText(androidx.compose.ui.text.AnnotatedString("echo hello"))
            assertEquals("已复制终端选中内容", feedback)
            clipboard.setText(androidx.compose.ui.text.AnnotatedString("  "))
            assertEquals("没有选中文字，请拖动手柄选择", feedback)
            assertEquals("echo hello", clipboard.getText()?.text)
        }
    }

    @Test
    fun sessionDualViewDefaultsToChatAndTogglesNativeTerminalWithAntiConflictFit() {
        val viewModeState = androidx.compose.runtime.mutableStateOf(dev.ddgrcf.sidekick.vm.SessionViewMode.CHAT)
        val isRpcState = androidx.compose.runtime.mutableStateOf(false)
        val terminalState = androidx.compose.runtime.mutableStateOf(
            dev.ddgrcf.sidekick.vm.NativeTerminalState(
                remoteCols = 140,
                remoteRows = 42,
                attachedLocally = true,
                forceFitPhone = false,
                streamConnected = true,
            ),
        )
        var toggleFitClicks = 0
        var switchToTerminalClicks = 0
        var takeOverClicks = 0
        val sentBytes = mutableListOf<ByteArray>()

        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                SessionContent(
                    sessionId = "codex-term-1",
                    title = "codex session",
                    tool = "codex",
                    structuredHistory = true,
                    isRpcSession = isRpcState.value,
                    connectionState = ConnectionState.CONNECTED,
                    messages = emptyList(),
                    decodeParts = { emptyList() },
                    screenLines = emptyList(),
                    screenRevision = 0L,
                    toast = null,
                    onClearToast = {},
                    onBack = {},
                    onSendInput = { _, _ -> },
                    onSendKey = {},
                    onFocusChanged = {},
                    viewMode = viewModeState.value,
                    nativeTerminal = terminalState.value,
                    onSetViewMode = { viewModeState.value = it },
                    onSendPtyBytes = { sentBytes += it },
                    onToggleTerminalForceFit = { _, _ ->
                        toggleFitClicks++
                        terminalState.value = terminalState.value.copy(forceFitPhone = !terminalState.value.forceFitPhone)
                    },
                    onTakeOverAsRpc = { takeOverClicks++ },
                    onSwitchToNativeTerminal = { _, _ -> switchToTerminalClicks++ },
                )
            }
        }
        composeRule.waitForIdle()

        // Default is Chat view; overflow menu must strictly show "切换终端" and never "切换流式".
        composeRule.onNodeWithTag("session_canvas").assertIsDisplayed()
        composeRule.onNodeWithTag("session_terminal_host").assertDoesNotExist()
        composeRule.onNodeWithTag("session_view_mode_toggle").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_take_over_rpc").assertDoesNotExist()
        composeRule.onNodeWithTag("session_view_mode_toggle")
            .assertTextContains("切换终端")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // Mux session enters Native Terminal with status strip, anti-conflict toggle, and extra keys bar.
        composeRule.onNodeWithTag("session_terminal_host").assertIsDisplayed()
        composeRule.onNodeWithTag("session_canvas").assertDoesNotExist()
        composeRule.onNodeWithTag("terminal_status_strip").assertIsDisplayed()
        composeRule.onNodeWithTag("terminal_extra_keys_bar").assertIsDisplayed()
        composeRule.onNodeWithText("桌面宽").assertIsDisplayed()
        composeRule.onNodeWithTag("terminal_fit_toggle").performClick()
        composeRule.waitForIdle()
        assertEquals(1, toggleFitClicks)
        composeRule.onNodeWithText("手机宽").assertIsDisplayed()

        // Tapping ESC in extra-keys bar emits raw 0x1B byte.
        composeRule.onNodeWithText("ESC").performClick()
        composeRule.waitForIdle()
        assertEquals(1, sentBytes.size)
        assertEquals(0x1B.toByte(), sentBytes.first().first())

        // In Terminal view, overflow menu must strictly show "切换流式" and never "切换终端".
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_view_mode_toggle").assertDoesNotExist()
        composeRule.onNodeWithTag("session_take_over_rpc")
            .assertTextContains("切换流式")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, takeOverClicks)

        // Returning to Chat recreates the canvas that Terminal mode unloaded.
        viewModeState.value = dev.ddgrcf.sidekick.vm.SessionViewMode.CHAT
        isRpcState.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_canvas").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("更多操作").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session_take_over_rpc").assertDoesNotExist()
        composeRule.onNodeWithText("切换终端").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, switchToTerminalClicks)
        composeRule.onNodeWithTag("rpc_to_terminal_prompt").assertDoesNotExist()
        composeRule.onNodeWithTag("session_terminal_host").assertDoesNotExist()
    }

    @Test
    fun sessionSettingsTerminalModeShowsModelSummaryAndSwitchActionsWithoutFakeRuntimeModes() {
        var switchedToRpc = 0
        var openedTerminalModel = 0
        val cfg = SessionConfigUi(
            sessionId = "agy-tmux-1",
            model = "gemini-4-neon",
            thinkingLevel = "high",
            availableModels = emptyList(),
            availableThinkingLevels = emptyList(),
            supportedRuntimeModes = emptyList(),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                SessionSettingsBottomSheet(
                    terminalMode = true,
                    config = cfg,
                    onSelectModel = {},
                    onSelectThinking = {},
                    onSelectRuntimeMode = {},
                    onTakeOverAsRpc = { switchedToRpc++ },
                    onOpenTerminalModelPicker = { openedTerminalModel++ },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_sheet_modes").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_sheet_terminal_model_card").assertIsDisplayed()
        composeRule.onNodeWithText("gemini-4-neon · high").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_sheet_switch_rpc_btn").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_sheet_terminal_model_btn").assertIsDisplayed().performClick()
        assertEquals(1, switchedToRpc)
        assertEquals(1, openedTerminalModel)
    }

}
