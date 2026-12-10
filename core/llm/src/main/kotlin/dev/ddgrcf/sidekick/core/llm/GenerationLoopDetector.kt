package dev.ddgrcf.sidekick.core.llm

/**
 * Streaming repetition / runaway-generation detector for small on-device LLMs.
 *
 * Small (1.7B~2B) quantized models under low temperature can drop into greedy
 * repetition loops until they hit `maxOutputTokens`. Calling [inspect] as text
 * accumulates lets the engine cancel inference early via `conv.cancelProcess()`
 * and trim the duplicated tail before returning the answer.
 */
internal object GenerationLoopDetector {

    data class Result(
        val cleanText: String,
        val reason: String,
    )

    private val LIST_PREFIX_RE = Regex("""^\s*(?:[-*•]+|\d+[.)、:：])\s*""")
    private val WHITESPACE_RE = Regex("""\s+""")

    /**
     * Inspects [accumulated] text and returns a non-null [Result] when a loop
     * or runaway output is detected; otherwise returns null.
     */
    fun inspect(
        accumulated: String,
        maxChars: Int = 6000,
    ): Result? {
        if (accumulated.isEmpty()) return null

        // 1. Hard character cap (safety net against degenerate huge tokens).
        if (maxChars > 0 && accumulated.length > maxChars) {
            return Result(
                cleanText = accumulated.take(maxChars).trimEnd(),
                reason = "max_chars_exceeded($maxChars)",
            )
        }

        // 2. Runaway single-character / blank-line repetition at the tail.
        detectRunawayCharTail(accumulated)?.let { return it }

        // 3. Periodic substring loop at the tail (e.g. "已完成。已完成。已完成。").
        detectPeriodicSuffix(accumulated)?.let { return it }

        // 4. Repeated line / numbered-list loop.
        detectRepeatedLines(accumulated)?.let { return it }

        return null
    }

    private fun detectRunawayCharTail(text: String): Result? {
        val last = text.last()
        var run = 1
        var i = text.length - 2
        while (i >= 0 && text[i] == last) {
            run++
            i--
        }
        val threshold = when (last) {
            '\n' -> 10
            ' ', '\t' -> 48
            '-', '=', '_', '*' -> 40 // allow normal Markdown horizontal rules / dividers
            else -> 20
        }
        if (run >= threshold) {
            val keep = if (last == '\n') 1 else 1
            val trimmed = text.substring(0, text.length - run + keep).trimEnd()
            return Result(
                cleanText = trimmed,
                reason = "runaway_char(${last.code},$run)",
            )
        }
        return null
    }

    private fun detectPeriodicSuffix(text: String): Result? {
        val len = text.length
        if (len < 18) return null
        val windowStart = (len - 720).coerceAtLeast(0)
        val windowLen = len - windowStart
        val maxPeriod = (windowLen / 3).coerceAtMost(180)
        if (maxPeriod < 6) return null

        for (period in 6..maxPeriod) {
            val unitStart = len - period
            // Check 3 consecutive identical copies at the tail.
            if (!regionMatches(text, unitStart - period, unitStart, period)) continue
            if (!regionMatches(text, unitStart - 2 * period, unitStart, period)) continue

            val unit = text.substring(unitStart, len)
            if (unit.isBlank()) continue
            // Skip short pure-punctuation / markdown table dividers (e.g. "| --- | --- |").
            if (period <= 12 && unit.all { !it.isLetterOrDigit() }) continue

            // Walk backward to find where this repeating run began, keeping just 1 copy.
            var runStart = unitStart - 2 * period
            while (runStart - period >= 0 && regionMatches(text, runStart - period, unitStart, period)) {
                runStart -= period
            }
            val clean = text.substring(0, runStart + period).trimEnd()
            return Result(
                cleanText = clean,
                reason = "periodic_suffix(period=$period)",
            )
        }
        return null
    }

    private fun detectRepeatedLines(text: String): Result? {
        if (!text.contains('\n')) return null
        val rawLines = text.split('\n')
        // Track (rawLineIndex, normalizedContent) for substantive lines.
        val substantive = ArrayList<Pair<Int, String>>(rawLines.size)
        for (idx in rawLines.indices) {
            val norm = normalizeLine(rawLines[idx])
            if (norm.length >= 6) {
                substantive.add(idx to norm)
            }
        }
        if (substantive.size < 3) return null

        // 4a. 3 consecutive substantive lines with identical normalized body
        // (catches both verbatim repeats and incrementing lists like "1. foo / 2. foo / 3. foo").
        val n = substantive.size
        val lastNorm = substantive[n - 1].second
        if (substantive[n - 2].second == lastNorm && substantive[n - 3].second == lastNorm) {
            // Find the first line in this consecutive run and keep only that one.
            var firstIdxInSub = n - 3
            while (firstIdxInSub > 0 && substantive[firstIdxInSub - 1].second == lastNorm) {
                firstIdxInSub--
            }
            val cutAfterRawIdx = substantive[firstIdxInSub].first
            val clean = rawLines.take(cutAfterRawIdx + 1).joinToString("\n").trimEnd()
            return Result(
                cleanText = clean,
                reason = "consecutive_repeated_lines",
            )
        }

        // 4b. Alternating / multi-line cycle in the last 10 substantive lines:
        // same line appears >= 4 times within the recent 10 lines.
        val recentStart = (n - 10).coerceAtLeast(0)
        val counts = HashMap<String, MutableList<Int>>()
        for (k in recentStart until n) {
            val (rawIdx, norm) = substantive[k]
            val list = counts.getOrPut(norm) { ArrayList() }
            list.add(rawIdx)
            if (list.size >= 4) {
                // Keep everything up to right before the second occurrence of the looping line.
                val cutBeforeRawIdx = list[1]
                val clean = rawLines.take(cutBeforeRawIdx).joinToString("\n").trimEnd()
                return Result(
                    cleanText = clean,
                    reason = "frequent_repeated_line",
                )
            }
        }
        return null
    }

    private fun normalizeLine(line: String): String {
        val stripped = LIST_PREFIX_RE.replaceFirst(line.trim(), "")
        return WHITESPACE_RE.replace(stripped, " ").trim()
    }

    private fun regionMatches(text: String, offsetA: Int, offsetB: Int, length: Int): Boolean {
        if (offsetA < 0 || offsetB < 0 || offsetA + length > text.length || offsetB + length > text.length) {
            return false
        }
        for (i in 0 until length) {
            if (text[offsetA + i] != text[offsetB + i]) return false
        }
        return true
    }
}
