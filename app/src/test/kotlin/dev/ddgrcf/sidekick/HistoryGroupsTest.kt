package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.nav.historyPreview
import dev.ddgrcf.sidekick.ui.historyGroups
import dev.ddgrcf.sidekick.ui.sessionRelations
import dev.ddgrcf.sidekick.ui.historyWithLiveTitles
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.vm.liveConversations
import dev.ddgrcf.sidekick.vm.liveKey
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryGroupsTest {
    private val root = HistoryEntity("b", "p", "pi", "/", "主会话", null, 1L, null)
    private val child = root.copy(convId = "c", parentId = "p", relation = "subagent", resumable = true)

    private val live = SessionEntity("b", "sid", "pi", "/", "实时标题", "p", true, 1, 1)

    @Test fun titleFollowsOnlyTheSameLiveConversation() {
        val other = root.copy(bridgeId = "elsewhere")
        val tool = root.copy(tool = "codex")
        val rows = listOf(root, other, tool, child)
        fun titles(session: SessionEntity) = historyWithLiveTitles(rows, liveConversations(listOf(session)))
        assertEquals(listOf(root.copy(title = live.title), other, tool, child), titles(live))
        assertEquals(rows, titles(live.copy(title = "pi")))
        assertEquals(rows, titles(live.copy(title = " ")))
        assertEquals(rows, titles(live.copy(live = false)))
        assertEquals(rows, titles(live.copy(convId = "new")))
    }

    @Test fun liveParentOutsideHistoryPageStillShowsNestedChildren() {
        val fork = child.copy(convId = "f", parentId = "c", relation = "fork")
        val foreign = child.copy(bridgeId = "other")
        val unrelated = child.copy(tool = "codex")
        val families = sessionRelations(listOf(child, foreign, unrelated, fork), listOf(live))
        val family = requireNotNull(families[live.liveKey()])
        assertEquals(live.title, family.main.title)
        assertEquals(listOf(child, fork), family.related)
        val loop = sessionRelations(listOf(root.copy(relation = "fork", parentId = "c"), child), listOf(live))
        assertEquals(listOf(child), loop.values.single().related)
    }

    @Test
    fun onlyResumableIndependentBranchesOfferRestore() {
        assertEquals(false, historyPreview(child).historyResumable)
        assertEquals(true, historyPreview(child.copy(relation = "fork")).historyResumable)
        assertEquals(false, historyPreview(child.copy(relation = "fork", resumable = false)).historyResumable)
    }

    @Test
    fun missingOrUnrelatedParentDoesNotHideChild() {
        val rows = listOf(root.copy(tool = "codex"), root.copy(bridgeId = "other"), child)
        assertEquals(rows, historyGroups(rows).map { it.main })
    }

    @Test
    fun cyclesAndDeepChainsStayNavigable() {
        val cycle = listOf(root.copy(parentId = "c", relation = "fork"), child)
        assertEquals(listOf(child), historyGroups(cycle).single().related)
        val chain = List(2000) { child.copy(convId = "$it", parentId = (it - 1).toString()) }
        val result = historyGroups(chain.reversed()).single()
        assertEquals(chain.first(), result.main)
        assertEquals(chain.drop(1).reversed(), result.related)
        assertEquals(chain, historyGroups(chain, searching = true).map { it.main })
    }
}
