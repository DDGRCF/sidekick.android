package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.nav.historyPreview
import dev.ddgrcf.sidekick.ui.historyGroups
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryGroupsTest {
    private val root = HistoryEntity("b", "p", "pi", "/", "主会话", null, 1L, null)
    private val child = root.copy(convId = "c", parentId = "p", relation = "subagent", resumable = true)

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
