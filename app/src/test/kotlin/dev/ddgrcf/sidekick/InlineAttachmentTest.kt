package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.TurnWorkStep
import dev.ddgrcf.sidekick.ui.groupMessagesIntoChatTurns
import dev.ddgrcf.sidekick.ui.placeAssistantAttachments
import org.junit.Assert.assertEquals
import org.junit.Test

class InlineAttachmentTest {
    private fun image(path: String) =
        UiPart.Media(path, "image", "image/png", path.substringAfterLast('/'), path = path)

    @Test
    fun galleryPlacesLabelsOnCardsAndKeepsClosingNotes() {
        val cards = (1..6).map { image("/tmp/$it/shot.png") }
        val text = cards.mapIndexed { i, card -> "### $i. 面板布局\n\n![截图](file://${card.path})" }
            .joinToString("\n\n") + "\n\n小结"
        val messages = listOf(MessageEntity("b", "c", 1, "ROLE_ASSISTANT", "a", createdMs = 1, model = null))
        val turn = groupMessagesIntoChatTurns(messages) {
            listOf(UiPart.Text(text)) + cards.reversed()
        }.single() as ChatTurn.Assistant
        val labelled = cards.mapIndexed { i, card -> card.copy(caption = "$i. 面板布局") }
        assertEquals(labelled.map { TurnWorkStep.Media(it) } + TurnWorkStep.Prose("小结"), turn.timeline)
        assertEquals(labelled, turn.mediaParts)
        assertEquals(labelled.map { it.caption } + "小结", turn.textBlocks)
    }

    @Test
    fun imageAltLabelsTheCardWithoutSwallowingAnUnrelatedHeading() {
        val card = image("/tmp/shot.png")
        val parts = listOf(UiPart.Text("## 验证结果\n\n![终端布局](file:///tmp/shot.png)"), card)
        assertEquals(listOf(UiPart.Text("## 验证结果\n\n"), card.copy(caption = "终端布局")),
            placeAssistantAttachments(parts))
        val duplicate = UiPart.Text("### 终端布局\n\n![终端布局](file:///tmp/shot.png)")
        assertEquals(listOf(card.copy(caption = "终端布局")), placeAssistantAttachments(listOf(duplicate, card)))
    }

    @Test
    fun mixedGalleryKeepsFormatAndOriginalNameAlongsideCaptions() {
        for ((kind, name) in listOf("video" to "demo.mp4", "audio" to "test.mp3", "file" to "a.pdf",
            "file" to "index.html", "image" to "logo.svg", "file" to "guide.md")) {
            val card = UiPart.Media(name, kind, "", name, path = "/tmp/$name")
            val parts = listOf(UiPart.Text("![操作示例](file:///tmp/$name)"), card)
            assertEquals(listOf(card.copy(caption = "操作示例")), placeAssistantAttachments(parts))
        }
    }

    @Test
    fun onlyEmbedsMoveCardsAndUnmatchedMarkersSurvive() {
        val card = image("/a/a b.png")
        val orphan = image("/b/other.png")
        val marker = "![图](file:///a/a%20b.png)"
        val before = "`$marker`\n\n~~~\n$marker\n~~~\n\n[下载](file:///a/a%20b.png)\n\n![另一个](/c/a%20b.png)\n\n正文"
        val after = "说明![外部](https://example.com/a%20b.png)"
        assertEquals(
            listOf(UiPart.Text(before), card, UiPart.Text(after), orphan),
            placeAssistantAttachments(listOf(UiPart.Text(before + marker + marker + after), orphan, card)),
        )
    }
}
