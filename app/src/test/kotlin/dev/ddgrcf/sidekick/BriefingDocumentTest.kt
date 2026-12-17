package dev.ddgrcf.sidekick

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.*
import dev.ddgrcf.sidekick.data.BriefingStreamState
import dev.ddgrcf.sidekick.data.BriefingDocument
import dev.ddgrcf.sidekick.ui.BriefingFollowUpTurn
import dev.ddgrcf.sidekick.ui.WorkstationBriefingSheet
import dev.ddgrcf.sidekick.core.llm.BriefingSessionDigest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class BriefingDocumentTest {
    @get:Rule val composeRule = createComposeRule()
    @Test
    fun workstationBriefingStreamsMarkdownAbovePreviousQuestions() {
        val state = androidx.compose.runtime.mutableStateOf(
            BriefingStreamState(streaming = true, markdown = "登录：正在验"),
        )
        composeRule.setContent {
            SidekickTheme(darkTheme = true) {
                WorkstationBriefingSheet(
                    visible = true, bridgeName = "工作站", state = state.value,
                    followUpTurns = listOf(BriefingFollowUpTurn(id = "prior", question = "旧问题", answerMarkdown = "已完成".repeat(500))),
                    onDismiss = {}, onRegenerate = {}, onAskFollowUp = {}, onOpenSession = {}, onOpenSettings = {},
                )
            }
        }
        composeRule.onNodeWithText("登录：正在验", substring = true).assertIsDisplayed()
        composeRule.runOnIdle { state.value = state.value.copy(markdown = "登录：正在验证结果") }
        composeRule.onNodeWithText("登录：正在验证结果", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("internal-id", substring = true).assertDoesNotExist()
        composeRule.runOnIdle { state.value = BriefingStreamState(markdown = "登录：正在验证结果\n\n验证完成") }
        composeRule.onNodeWithText("验证完成", substring = true).assertIsDisplayed()
    }

    @Test
    fun completedBatchesStayFixedAndPartialOutputNeverEntersTheCache() {
        val row = BriefingSessionDigest("b", "s1", "codex", "登录", "工作中", "", "测试", lastSeq = 8)
        val a = listOf(row)
        val b = listOf(row.copy(sid = "s2"))
        val doc = BriefingDocument()
        val first = "- **登录** 测试完成"
        Assert.assertEquals(first, doc.preview(first))
        doc.append(a, first)
        Assert.assertEquals("$first\n\n第二", doc.preview("第二"))
        Assert.assertEquals(first, doc.preview(""))
        Assert.assertEquals(first, doc.markdown)
        val next = "第二段 🐎\n\n还在运行"
        doc.append(b, next)
        val cached = BriefingDocument.blocks(doc.metadata, doc.markdown)
        Assert.assertEquals(listOf(first, next), cached.values.toList())
        Assert.assertNull(cached[BriefingDocument.key(listOf(row.copy(lastSeq = 9)))])
        Assert.assertNull(cached[BriefingDocument.key(listOf(row.copy(conversation = "new")))])
        Assert.assertTrue(BriefingDocument.blocks(doc.metadata, first).isEmpty())
    }
}
