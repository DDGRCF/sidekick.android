package dev.ddgrcf.sidekick

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.motion.TouchZone
import dev.ddgrcf.sidekick.motion.behavior.Feeling
import dev.ddgrcf.sidekick.motion.behavior.Temperament
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.proto.v1.Conversation
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.ui.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarSessionTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val robot = AgentIdentity("pi", 27, "Momo")

    @Test fun recreatedActivityCanAdoptOnlyTheConfirmedStartInstance() {
        val store = AgentIdentities(app, "recreate")
        val start = Session(id = "slot", tool = "pi", instance_id = "first")
        val confirmed = start.copy(conversation = Conversation(id = "done"))
        val session = AvatarSession("pi", "done", "slot")
        store.save(session.pending, robot)
        store.trackStart(start)
        val fresh = AgentIdentities(app, "recreate")
        fresh.reconcileStart(confirmed.copy(instance_id = "another"))
        fresh.reconcileStart(confirmed.copy(instance_id = ""))
        fresh.reconcileStart(confirmed.copy(tool = "codex"))
        AgentIdentities(app, "other").reconcileStart(confirmed)
        assertNull(fresh.getOrNull(session.key))
        assertEquals("Momo", fresh.getOrNull(session.pending)?.name)
        fresh.reconcileStart(confirmed)
        assertNull(fresh.getOrNull(session.pending))
        assertEquals("Momo", AgentIdentities.lookup(app, "recreate", "done", "slot", "pi")?.name)
        fresh.save(session.pending, robot.copy(name = "New"))
        fresh.reconcileStart(confirmed)
        assertEquals("New", fresh.getOrNull(session.pending)?.name)
    }

    @Test fun reusingSidAndAgentNeverChangesOtherConversations() {
        val bridge = "test-reuse"
        val store = AgentIdentities(app, bridge)
        val binding = AvatarBinding()
        val first = AvatarSession("pi", "a", "shared")
        val next = AvatarSession("pi", "b", "shared")
        val otherTool = AvatarSession("codex", "a", "shared")
        val pending = AvatarSession("pi", "_pending_shared", "shared")
        binding.attach(store, pending)
        store.save(pending.key, robot)
        binding.attach(store, first)
        assertEquals(first.key, AvatarSession("PI", "a", "reconnected").key)
        assertEquals("Momo", store.getOrNull(first.key)?.name)
        assertNull(store.getOrNull(pending.key))
        // 同一个进程改绑其他正式对话，也不能再次带走原头像。
        binding.attach(store, next)
        assertNull(store.getOrNull(next.key))
        assertNull(store.getOrNull(otherTool.key))
        store.save(next.key, robot.copy(portrait = 1, name = "B"))
        store.learn(next.key, "pi", Activity.BOND)
        store.save(otherTool.key, robot.copy(tool = "codex", portrait = 6))
        val fresh = AgentIdentities(app, bridge)
        assertEquals(27, fresh.getOrNull(first.key)?.portrait)
        assertEquals(0, fresh.getOrNull(first.key)?.motionGrowth?.steps)
        assertEquals(1, fresh.getOrNull(next.key)?.growth?.steps)
        assertEquals(6, AgentIdentities.lookup(app, bridge, "a", "shared", "codex")?.portrait)
        assertEquals(1, AgentIdentities.lookup(app, bridge, "b", "shared", "pi")?.portrait)
        fresh.clear(next.key)
        assertNull(AgentIdentities.lookup(app, bridge, "b", "shared", "pi"))
        assertEquals(27, AgentIdentities.lookup(app, bridge, "a", "other", "pi")?.portrait)
        assertEquals(6, store.getOrNull(otherTool.key)?.portrait)
    }

    @Test fun rawSidDoesNotOverrideAConfirmedConversationOrGetErased() {
        val bridge = "test-collision"
        val store = AgentIdentities(app, bridge)
        val live = AvatarSession("pi", "new", "reused")
        val prior = AvatarSession("pi", "reused", "different")
        store.save("reused", robot)
        store.save(live.pending, robot.copy(name = "Pending"))
        val binding = AvatarBinding()
        binding.attach(store, live)
        assertNull(store.getOrNull(live.key))
        assertNull(AgentIdentities.lookup(app, bridge, "new", "reused", "pi"))
        store.save(live.key, robot.copy(name = "New"))
        store.clear(live.key)
        assertEquals("Pending", store.getOrNull(live.pending)?.name)
        binding.attach(store, prior)
        assertEquals("Momo", store.getOrNull(prior.key)?.name)
        assertNull(store.getOrNull("reused"))
        val another = AvatarSession("codex", "reused", "reused")
        binding.attach(store, another)
        assertNull(store.getOrNull(another.key))
    }

    @Test fun recoveryAndTouchRespectFlightAndSwimming() {
        for ((id, clip) in listOf("dragon" to "soar", "phoenix" to "soar", "koi_fish" to "swim")) {
            val dir = AvatarDirector()
            dir.speciesId = id
            dir.onToolResult(true, 1000L)
            dir.onToolResult(false, 4000L, verified = true)
            assertEquals(clip, dir.resolveAndStep("thinking", nowMs = 4000L))
            val touch = AvatarTouch(Random(11))
            val actions = List(30) { touch.reaction(TouchZone.BASE, id, Temperament(71), Feeling.CALM).action }
            assertTrue(clip in actions)
            assertFalse(actions.any { it == "jump" || it == "bounce" })
        }
    }

    @Test fun repeatedTouchVariesByZoneAndSettlesBackToTheCursor() {
        val touch = AvatarTouch(Random(11))
        val traits = Temperament(71)
        touch.follow(0.9f, 0.2f, 1000L)
        assertEquals(TouchZone.TOP, touch.headerZone(1100L))
        assertEquals(TouchZone.CENTER, touch.headerZone(1600L))
        assertTrue(touch.lookX(1100L, -0.5f) > 0f)
        assertTrue(touch.lookY(1100L, -0.5f) > 0f)
        assertEquals(-0.5f, touch.lookX(1600L, -0.5f), 0f)
        for (zone in TouchZone.entries) {
            val actions = List(15) { touch.reaction(zone, "cat", traits, Feeling.CALM).action }
            assertTrue(actions.windowed(3).all { it.distinct().size == 3 })
            if (zone == TouchZone.BASE) assertFalse("love" in actions)
            if (zone == TouchZone.TOP) assertFalse("jump" in actions)
        }
        repeat(12) {
            val gentle = touch.reaction(TouchZone.BASE, "dragon", traits, Feeling.TIRED)
            assertTrue(gentle.action in setOf("nod", "shy", "stretch", "love"))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30], qualifiers = "zh-rCN-w420dp-h840dp")
class AvatarListTest {
    @get:org.junit.Rule val compose = createComposeRule()

    @Test fun changingOneOfTwoVisibleCodexRowsOnlyUpdatesThatRow() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val list = AgentIdentities(app, "list-test")
        val editor = AgentIdentities(app, "list-test")
        val first = HistoryEntity("list-test", "a", "codex", "/", "第一个", "", System.currentTimeMillis(), null)
        val second = first.copy(convId = "b", title = "第二个", updatedMs = first.updatedMs - 1)
        val a = AvatarSession("codex", "a", "a").key
        val b = AvatarSession("codex", "b", "b").key
        editor.save(a, AgentIdentity("codex", 27, "Momo"))
        editor.save(b, AgentIdentity("codex", 1, "Coco"))
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                CompositionLocalProvider(LocalAgentIdentities provides list) {
                    BridgeContent(
                        bridgeName = "test", sessions = emptyList(), history = listOf(first, second),
                        tools = emptyList(), workspaces = emptyList(), error = null,
                        onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {},
                        onStartNew = { _, _, _ -> },
                    )
                }
            }
        }
        compose.onNodeWithText("全部历史 (2)").performClick()
        fun avatar(name: String) = compose.onNodeWithContentDescription(name, useUnmergedTree = true)
        avatar("Momo").assertIsDisplayed()
        avatar("Coco").assertIsDisplayed()
        compose.runOnIdle { editor.save(a, AgentIdentity("codex", 6, "Kiki")) }
        avatar("Momo").assertDoesNotExist()
        avatar("Kiki").assertIsDisplayed()
        avatar("Coco").assertIsDisplayed()
        compose.runOnIdle { editor.clear(a) }
        avatar("Kiki").assertDoesNotExist()
        avatar("Coco").assertIsDisplayed()
    }
}
