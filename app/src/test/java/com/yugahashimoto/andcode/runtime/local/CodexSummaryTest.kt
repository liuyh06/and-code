package com.yugahashimoto.andcode.runtime.local

import com.yugahashimoto.andcode.core.api.OpenCodeMessage
import com.yugahashimoto.andcode.core.api.OpenCodeMessageInfo
import com.yugahashimoto.andcode.core.api.OpenCodePart
import org.junit.Assert.*
import org.junit.Test

class CodexSummaryTest {
    @Test fun firstThenEveryFive() {
        assertFalse(SummaryOptions().active)
        assertEquals(listOf(1, 6, 11), (1..15).filter { summaryDue(it, 5) })
        assertTrue(summaryDue(2, 1))
    }

    @Test fun onlyTextAndMeaningfulPreview() {
        fun user(text: String) = OpenCodeMessage(
            OpenCodeMessageInfo("u", "session", "user"),
            listOf(OpenCodePart(type = "text", text = text), OpenCodePart(type = "tool", text = "tool output")),
        )
        val messages = listOf(
            user("<forked_context>ignore</forked_context>修复会话预览\n[Attached file available in the workspace: /tmp/foo]"),
            user("继续"), user("？"),
        )
        assertEquals("修复会话预览", chatPreview(messages))
        val input = summaryInput(messages)
        for (excluded in listOf("ignore", "/tmp/foo", "tool output")) assertFalse(input.contains(excluded))
        assertEquals(12, summaryInput(List(50) { user("message") }).lines().size)
    }

    @Test fun capsUnicodeAndRejectsIncompleteOutput() {
        val value = "😀".repeat(50)
        val result = parseDigest("""{"title":"$value","summary":"$value"}""")
        assertEquals("😀".repeat(15), result.title)
        assertEquals("😀".repeat(40), result.summary)
        assertTrue(runCatching { parseDigest("""{"title":"only"}""") }.isFailure)
    }
}
