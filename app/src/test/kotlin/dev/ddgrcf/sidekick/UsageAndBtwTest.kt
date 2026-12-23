package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.formatCompactTokens
import dev.ddgrcf.sidekick.ui.parseBtwAsideMessage
import dev.ddgrcf.sidekick.vm.BtwSheetState
import dev.ddgrcf.sidekick.vm.BtwTurnUi
import dev.ddgrcf.sidekick.vm.QuotaWindowUi
import dev.ddgrcf.sidekick.vm.coreBuiltinSlashCommands
import dev.ddgrcf.sidekick.vm.rpcPrompt
import dev.ddgrcf.sidekick.vm.rpcSlashCommands
import dev.ddgrcf.sidekick.vm.SlashCommandSuggestion
import dev.ddgrcf.sidekick.vm.SlashCommandSourceUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class UsageAndBtwTest {
    @Test
    fun rpcMenuKeepsNativeCommandsAndSeparatesTemplates() {
        val skill = SlashCommandSuggestion("audit", source = SlashCommandSourceUi.SKILL)
        val native = SlashCommandSuggestion("review", "Agent review", source = SlashCommandSourceUi.PLUGIN)
        val template = native.copy(description = "Sidekick: 代码审查当前目标")
        for (tool in listOf("opencode", "claude", "pi", "omp", "codex", "grok", "devin", "antigravity")) {
            val menu = rpcSlashCommands(coreBuiltinSlashCommands(tool) + native)
            assertTrue(menu.none { it.name == "clear" || it.name == "tree" })
            assertTrue(menu.map { it.name }.containsAll(listOf("quota", "context", "diff", "compact")))
        }
        assertEquals("/review file", rpcPrompt("opencode", "/review file", listOf(native)))
        assertTrue(rpcPrompt("codex", "/review file", listOf(template)).endsWith("\nfile"))
        assertEquals("\$audit file", rpcPrompt("codex", "/audit file", listOf(skill)))
    }

    @Test
    fun parseBtwAsideRecognizesFormattedReplies() {
        val quoted = parseBtwAsideMessage("> **[旁白 /btw]** 为什么选 SQLite\n\n因为零运维且单文件。")
        assertNotNull(quoted)
        assertEquals("为什么选 SQLite", quoted!!.first)
        assertEquals("因为零运维且单文件。", quoted.second)

        val plain = parseBtwAsideMessage("[旁白 /btw] 用法：/btw <问题>")
        assertNotNull(plain)
        assertEquals("", plain!!.first)
        assertEquals("用法：/btw <问题>", plain.second)

        assertNull(parseBtwAsideMessage("这是一条普通回复"))
    }

    @Test
    fun formatCompactTokensFormatsUnitsCleanly() {
        assertEquals("512", formatCompactTokens(512))
        assertEquals("84k", formatCompactTokens(84_000))
        assertEquals("1.5k", formatCompactTokens(1_500))
        assertEquals("1M", formatCompactTokens(1_000_000))
    }

    @Test
    fun quotaWindowComputesClampedRemainingPercent() {
        assertEquals(62, QuotaWindowUi(label = "5h", usedPercent = 38).remainingPercent)
        assertEquals(0, QuotaWindowUi(label = "5h", usedPercent = 120).remainingPercent)
        assertEquals(100, QuotaWindowUi(label = "5h", usedPercent = -5).remainingPercent)
    }

    @Test
    fun coreSlashCommandsExposeBtwAcrossTools() {
        for (tool in listOf("pi", "claude", "codex", "antigravity")) {
            val names = coreBuiltinSlashCommands(tool).map { it.name }
            assertTrue("expected /btw for $tool, got $names", "btw" in names)
        }
    }

    @Test
    fun btwSheetStateTracksBusyAcrossTurns() {
        val empty = BtwSheetState()
        assertFalse(empty.isBusy)

        val loading = empty.copy(
            visible = true,
            turns = listOf(BtwTurnUi(id = "t1", question = "why?", isLoading = true)),
        )
        assertTrue(loading.isBusy)

        val settled = loading.copy(
            turns = listOf(BtwTurnUi(id = "t1", question = "why?", answer = "because", isLoading = false)),
        )
        assertFalse(settled.isBusy)

        val cancelled = loading.copy(
            turns = listOf(BtwTurnUi(id = "t1", question = "why?", isLoading = false, error = "已取消")),
        )
        assertFalse(cancelled.isBusy)
    }
}
