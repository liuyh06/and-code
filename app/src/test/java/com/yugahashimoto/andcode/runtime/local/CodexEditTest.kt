package com.yugahashimoto.andcode.runtime.local

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexEditTest {
    private fun user(text: String) = """{"type":"userMessage","content":[{"type":"text","text":"$text"}]}"""
    private fun turn(id: String, vararg items: String) = """{"id":"$id","items":[${items.joinToString()}]}"""
    private fun page(vararg turns: String, next: String = "null") =
        Json.parseToJsonElement("""{"data":[${turns.joinToString()}],"nextCursor":$next}""").jsonObject

    @Test
    fun firstPromptUsesEmptySession() = runBlocking {
        val result = codexEditPoint("source", 1, "A") { page(turn("b", user("B")), turn("a", user("A"))) }
        assertEquals(CodexEditPoint(null, ""), result)
    }

    @Test
    fun duplicateTextAcrossPagesKeepsOnlyEarlierTurn() = runBlocking {
        val result = codexEditPoint("source", 1, "same") {
            if (it["cursor"] == null) {
                page(turn("c", user("same")), turn("b", user("same")), next = "\"older\"")
            } else {
                assertEquals("older", it.getValue("cursor").jsonPrimitive.content)
                page(turn("a", user("A")))
            }
        }
        assertEquals(CodexEditPoint("a", ""), result)
    }

    @Test
    fun steerKeepsEarlierTextOnly() = runBlocking {
        val result = codexEditPoint("source", 0, "replace") {
            page(
                turn("b", user("before"), """{"type":"agentMessage","text":"reply"}""", user("replace"),
                    """{"type":"agentMessage","text":"after"}"""),
                turn("a", user("A")),
            )
        }
        assertEquals("a", result.previousTurn)
        assertEquals("<prior_context>\nUser: before\n\nAssistant: reply\n</prior_context>\n\n", result.context)
    }

    @Test
    fun changedTranscriptRefusesToSend() = runBlocking {
        val result = runCatching { codexEditPoint("source", 0, "old") { page(turn("a", user("new"))) } }
        assertTrue(result.isFailure)
    }
}
