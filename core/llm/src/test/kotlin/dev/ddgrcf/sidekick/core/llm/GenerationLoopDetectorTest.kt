package dev.ddgrcf.sidekick.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationLoopDetectorTest {

    @Test
    fun normalBriefingWithMarkdownAndCodeDoesNotTrigger() {
        val text = """
            ### 工作站简报
            1. 会话 A：已完成 Release 打包，无报错。
            2. 会话 B：正在等待用户确认测试结果。
            3. 会话 C：修改了 `ChatComposer.kt` 与 `LocalAiSheets.kt`。

            | 会话 | 状态 |
            | --- | --- |
            | A | 完成 |
            | B | 等待 |

            ```kotlin
            fun ok() {
                return
            }
            ```
        """.trimIndent()
        assertNull(GenerationLoopDetector.inspect(text))
    }

    @Test
    fun detectsPeriodicSuffixLoopAndKeepsSingleCopy() {
        val repeated = "当前会话已完成构建，等待你确认。"
        val text = "总结：$repeated$repeated$repeated"
        val result = GenerationLoopDetector.inspect(text)
        assertNotNull(result)
        assertTrue(result!!.reason.startsWith("periodic_suffix"))
        assertEquals("总结：$repeated", result.cleanText)
    }

    @Test
    fun detectsIncrementingNumberedListRepetition() {
        val text = """
            结论如下：
            1. 需要重启 bridge 服务才能生效
            2. 需要重启 bridge 服务才能生效
            3. 需要重启 bridge 服务才能生效
        """.trimIndent()
        val result = GenerationLoopDetector.inspect(text)
        assertNotNull(result)
        assertEquals("consecutive_repeated_lines", result!!.reason)
        assertEquals("结论如下：\n1. 需要重启 bridge 服务才能生效", result.cleanText)
    }

    @Test
    fun detectsAlternatingMultiLineCycle() {
        val text = """
            概览：
            1. 检查终端日志输出
            2. 确认网络连接正常
            3. 检查终端日志输出
            4. 确认网络连接正常
            5. 检查终端日志输出
            6. 确认网络连接正常
            7. 检查终端日志输出
        """.trimIndent()
        val result = GenerationLoopDetector.inspect(text)
        assertNotNull(result)
        assertEquals("frequent_repeated_line", result!!.reason)
        assertEquals("概览：\n1. 检查终端日志输出\n2. 确认网络连接正常", result.cleanText)
    }

    @Test
    fun detectsRunawayPunctuationAndNewlines() {
        val dots = "已完成" + "。".repeat(25)
        val dotResult = GenerationLoopDetector.inspect(dots)
        assertNotNull(dotResult)
        assertTrue(dotResult!!.reason.startsWith("runaway_char"))
        assertEquals("已完成。", dotResult.cleanText)

        val newlines = "总结完成" + "\n".repeat(12)
        val nlResult = GenerationLoopDetector.inspect(newlines)
        assertNotNull(nlResult)
        assertEquals("总结完成", nlResult!!.cleanText)
    }

    @Test
    fun enforcesMaxCharsCap() {
        val longText = "a".repeat(50) + "b".repeat(50) + "c".repeat(50)
        // Use varied content so periodic/runaway checks don't fire before maxChars.
        val varied = (1..200).joinToString(" ") { "item$it" }
        val result = GenerationLoopDetector.inspect(varied, maxChars = 120)
        assertNotNull(result)
        assertTrue(result!!.reason.startsWith("max_chars_exceeded"))
        assertTrue(result.cleanText.length <= 120)
        assertTrue(longText.isNotEmpty())
    }
}
